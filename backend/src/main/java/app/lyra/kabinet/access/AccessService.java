package app.lyra.kabinet.access;

import app.lyra.kabinet.config.AppProperties;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

/** Magic links: generation, hashing, verification. */
@Service
public class AccessService {
    /** 32 bytes → 43 characters of url-safe base64. Brute force is infeasible, so no attempt limits are needed. */
    static final int TOKEN_BYTES = 32;

    public record Issued(ClientAccess access, String token) {}

    private final ClientAccessRepository repo;
    private final AppProperties props;
    private final SecureRandom random = new SecureRandom();

    public AccessService(ClientAccessRepository repo, AppProperties props) {
        this.repo = repo;
        this.props = props;
    }

    public static String hash(String token) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(d);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public Issued issue(Long therapistId, Long clientId, Integer ttlDays) {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        var a = new ClientAccess();
        a.setTherapistId(therapistId);
        a.setClientId(clientId);
        a.setTokenHash(hash(token));
        a.setExpiresAt(Instant.now().plus(Duration.ofDays(ttlDays == null ? props.accessTtlDays() : ttlDays)));
        return new Issued(repo.save(a), token);
    }

    /** A valid access or nothing. One path for every refusal — so the response does not hint at which one it was. */
    public Optional<ClientAccess> resolve(String token) {
        if (token == null || token.isBlank() || token.length() > 128) return Optional.empty();
        return repo.findByTokenHash(hash(token)).filter(a -> a.getRevokedAt() == null && a.getExpiresAt().isAfter(Instant.now()))
                .map(a -> {
                    // last_used_at — no more often than once every 5 min: the portal makes dozens of GETs per visit, and this would be a DB write on each one
                    if (a.getLastUsedAt() == null || a.getLastUsedAt().isBefore(Instant.now().minus(Duration.ofMinutes(5)))) {
                        a.setLastUsedAt(Instant.now());
                        return repo.save(a);
                    }
                    return a;
                });
    }

    /** Whether this card still has a link that works — a switcher must say "ended", not go quiet. */
    public boolean hasLive(Long clientId) {
        var now = java.time.Instant.now();
        return repo.findAllByClientIdOrderByCreatedAtDescIdDesc(clientId).stream()
                .anyMatch(a -> a.getRevokedAt() == null && a.getExpiresAt().isAfter(now));
    }
}

package app.lyra.kabinet.person;

import app.lyra.kabinet.access.AccessService;
import app.lyra.kabinet.client.ClientRepository;
import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.message.MessageService;
import app.lyra.kabinet.settings.SettingsService;
import app.lyra.kabinet.therapist.TherapistRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * Linking a person's cards together.
 *
 * What this deliberately does not do is let one token read another card. The invariant that a card
 * belongs to exactly one therapist — and that reaching for someone else's returns 404, not 403 — is
 * what keeps two practices two practices. So the server only ever says *that* a sibling card exists
 * and whose it is; anyone wanting to open it holds that card's own link in their own browser.
 *
 * Proving the link is a one-time six-digit code, shown inside a card's own session and typed into the
 * other. A pasted magic link would have proved possession of a mailbox, which is not the same as
 * being the person — and a link that has travelled through mail and browser history is exactly the
 * thing that should not become a permanent key to everything else.
 */
@Service
@Transactional
public class PersonService {
    private static final Duration CODE_TTL = Duration.ofMinutes(10);
    private static final SecureRandom RANDOM = new SecureRandom();
    /**
     * Crockford's base32 without the characters people confuse: no I, L, O or U. Eight of them is
     * 10^12 codes, which is what a six-digit code was not — a review swept 45% of a million-wide space
     * inside one ten-minute window from a single laptop.
     */
    private static final char[] ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ".toCharArray();
    private static final int CODE_LEN = 8;
    /** Guesses a single code survives before it is dead whatever the next one says. */
    private static final int MAX_ATTEMPTS = 5;
    /** How many codes one card may have alive at once, so nobody can flood the table. */
    private static final int MAX_LIVE = 3;

    private final PersonRepository people;
    private final PersonLinkRepository links;
    private final MergeCodeRepository codes;
    private final ClientRepository clients;
    private final TherapistRepository therapists;
    private final SettingsService settings;
    private final MessageService messages;
    private final AccessService access;
    private final MergeAttempts attempts;

    public PersonService(PersonRepository people, PersonLinkRepository links, MergeCodeRepository codes, ClientRepository clients,
                         TherapistRepository therapists, SettingsService settings,
                         MessageService messages, AccessService access, MergeAttempts attempts) {
        this.people = people;
        this.links = links;
        this.codes = codes;
        this.clients = clients;
        this.therapists = therapists;
        this.settings = settings;
        this.messages = messages;
        this.access = access;
        this.attempts = attempts;
    }

    static String hash(String code) {
        try {
            var md = MessageDigest.getInstance("SHA-256");
            var bytes = md.digest(code.getBytes(StandardCharsets.UTF_8));
            var sb = new StringBuilder();
            for (byte b : bytes) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** A code this card will accept from another. Eight characters, ten minutes, one use. */
    public Map<String, Object> newCode(Long clientId) {
        var now = Instant.now();
        var live = codes.findAllByClientIdAndUsedAtIsNullAndExpiresAtAfter(clientId, now);
        // a card with three codes in the air already has one it can read out; more would only be a way
        // to fill the table, which is exactly what a review did at six hundred rows a second
        if (live.size() >= MAX_LIVE) throw ApiException.unprocessable("code: too many live codes");

        var sb = new StringBuilder(CODE_LEN);
        for (int i = 0; i < CODE_LEN; i++) sb.append(ALPHABET[RANDOM.nextInt(ALPHABET.length)]);
        String code = sb.toString();
        var row = new MergeCode();
        row.setClientId(clientId);
        row.setCodeHash(hash(code));
        row.setExpiresAt(now.plus(CODE_TTL));
        codes.save(row);
        // shown in groups of four, typed however the person likes: `normalise` puts it back together
        return Map.of("code", code.substring(0, 4) + "-" + code.substring(4), "expires_at", row.getExpiresAt());
    }

    /** What a person actually types: any case, with or without the dash and the spaces. */
    private static String normalise(String raw) {
        if (raw == null) return "";
        var sb = new StringBuilder();
        for (char c : raw.toUpperCase().toCharArray()) {
            if (Character.isLetterOrDigit(c)) sb.append(c);
        }
        return sb.toString();
    }

    /** Joining this card to whichever person owns the card that produced the code. */
    public Map<String, Object> merge(Long clientId, String code) {
        var now = Instant.now();
        String guess = normalise(code).isEmpty() ? "-" : hash(normalise(code));
        // wear the named code down before anything else happens, so that a refusal below — "same card",
        // "already used" — cannot roll the count back with it
        attempts.countOne(guess);
        // and spend it in the same breath. Finding it now and marking it used at the end of the method
        // let two callers hold the same live code at once, and a code that says "one use" linked three
        // cards. Rolling back is still right: a refusal below leaves the code unspent, because the
        // person who owns it has not used it — somebody else typed it into the wrong card.
        if (codes.consume(guess, now, MAX_ATTEMPTS) != 1) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "code: unknown, used or expired");
        }
        var row = codes.findFirstByCodeHashOrderByIdDesc(guess)
                .orElseThrow(() -> new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "code: unknown, used or expired"));
        if (row.getClientId().equals(clientId)) throw ApiException.unprocessable("code: same card");

        Long a = personOf(clientId), b = personOf(row.getClientId());
        Long target;
        if (a == null && b == null) {
            target = people.save(new Person()).getId();
            attach(clientId, target);
            attach(row.getClientId(), target);
        } else if (a == null) {
            target = b;
            attach(clientId, target);
        } else if (b == null) {
            target = a;
            attach(row.getClientId(), target);
        } else if (a.equals(b)) {
            target = a;
        } else {
            // two people turn out to be one: the older person keeps its identity, the other's cards move
            target = Math.min(a, b);
            Long other = Math.max(a, b);
            // both rows are held, lowest id first, so two callers merging overlapping groups queue
            // instead of interleaving. Without it one transaction could reparent a link *onto* the row
            // the other was about to delete, and `on delete cascade` took that card's link with it —
            // the card then simply vanished from the switcher, with no row and no error.
            people.lockForMerge(target);
            people.lockForMerge(other);
            links.findAllByPersonId(other).forEach(l -> { l.setPersonId(target); links.save(l); });
            links.flush();      // the links move first, or the cascade takes them with the person
            people.deleteById(other);
        }
        return Map.of("person_id", target);
    }

    /**
     * Which person a card belongs to. `person_links` is the only place this is written down: a second
     * copy on the client row meant two sources of truth for one fact, kept in step by hand in three
     * different methods, and any drift showed as "linked, with nobody".
     */
    public Long personOf(Long clientId) {
        return links.findByClientId(clientId).filter(l -> l.getRevokedAt() == null).map(PersonLink::getPersonId).orElse(null);
    }

    private void attach(Long clientId, Long personId) {
        var link = links.findByClientId(clientId).orElseGet(PersonLink::new);
        link.setClientId(clientId);
        link.setPersonId(personId);
        link.setRevokedAt(null);
        links.save(link);
    }

    /** Letting go of one card without touching the others. */
    public void unlink(Long clientId) {
        links.findByClientId(clientId).ifPresent(l -> {
            l.setRevokedAt(Instant.now());
            links.save(l);
            // a person nobody is linked to any more is nobody: it goes, rather than lingering
            if (links.findAllByPersonIdAndRevokedAtIsNull(l.getPersonId()).isEmpty()) {
                links.findAllByPersonId(l.getPersonId()).forEach(links::delete);
                links.flush();
                people.deleteById(l.getPersonId());
            }
        });
    }

    /**
     * Who else this person works with. Names and counts only — never anyone's content, and never
     * anyone's link: the browser opens a sibling with the token it already holds for it.
     */
    public List<Map<String, Object>> siblings(Long clientId) {
        Long person = personOf(clientId);
        if (person == null) return List.of();
        var out = new ArrayList<Map<String, Object>>();
        for (var link : links.findAllByPersonIdAndRevokedAtIsNull(person)) {
            if (link.getClientId().equals(clientId)) continue;
            var client = clients.findById(link.getClientId()).orElse(null);
            if (client == null) continue;
            var therapist = therapists.findById(client.getTherapistId()).orElse(null);
            if (therapist == null) continue;
            String display = String.valueOf(settings.read(therapist).getOrDefault("portal_display_name", ""));
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("client_id", client.getId());
            m.put("therapist", display.isBlank() ? therapist.getName() : display);
            m.put("unread", messages.unreadFromTherapist(client.getId()));
            m.put("live", access.hasLive(client.getId()));
            m.put("closed", client.getClosedAt() != null);
            out.add(m);
        }
        return out;
    }
}

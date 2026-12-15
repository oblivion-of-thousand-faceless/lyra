package app.lyra.kabinet.therapist;

import app.lyra.kabinet.access.AccessService;
import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.config.AppProperties;
import app.lyra.kabinet.mail.MailService;
import app.lyra.kabinet.therapist.AuthDtos.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Login without forms: JSON → a session cookie (HttpOnly, SameSite=Lax) plus a CSRF cookie.
 * 2FA (TOTP): after the password the session is only "pre-authenticated", full login comes after the code.
 * Password reset is a one-time token sent by email (valid for one hour).
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {
    static final String PREAUTH = "lyra.preauth";
    private static final SecureRandom RANDOM = new SecureRandom();

    public record TotpCode(@NotBlank @Size(min = 6, max = 6) String code) {}
    /** The message is `field: reason`, which is the shape the frontend can put into somebody's own
     *  language — Hibernate's own "size must be between 10 and 200" reached the screen in English. */
    public record PasswordChange(@NotBlank String current,
                                 @NotBlank @Size(min = 10, max = 200, message = "at_least_10_characters") String password) {}
    public record Forgot(@NotBlank String email) {}
    public record Reset(@NotBlank String token,
                        @NotBlank @Size(min = 10, max = 200, message = "at_least_10_characters") String password) {}

    private final TherapistRepository repo;
    private final PasswordResetRepository resets;
    private final PasswordEncoder encoder;
    private final AuthenticationManager authManager;
    private final SecurityContextRepository contextRepository;
    private final LoginThrottle throttle;
    private final CurrentTherapist current;
    private final AppProperties props;
    private final MailService mail;
    private final SessionBook sessions;
    private final TotpRecoveryRepository recovery;
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(AuthController.class);

    public AuthController(TherapistRepository repo, PasswordResetRepository resets, PasswordEncoder encoder,
                          AuthenticationManager authManager, SecurityContextRepository contextRepository,
                          LoginThrottle throttle, CurrentTherapist current, AppProperties props, MailService mail,
                          SessionBook sessions, TotpRecoveryRepository recovery) {
        this.sessions = sessions;
        this.recovery = recovery;
        this.repo = repo;
        this.resets = resets;
        this.encoder = encoder;
        this.authManager = authManager;
        this.contextRepository = contextRepository;
        this.throttle = throttle;
        this.current = current;
        this.props = props;
        this.mail = mail;
    }

    /** Returns the CSRF token and sets the XSRF-TOKEN cookie — for the first request from a clean browser. */
    @GetMapping("/csrf")
    Map<String, String> csrf(HttpServletRequest req) {
        CsrfToken token = (CsrfToken) req.getAttribute(CsrfToken.class.getName());
        return Map.of("token", token.getToken(), "header", token.getHeaderName());
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    TherapistOut register(@Valid @RequestBody RegisterRequest in, HttpServletRequest req, HttpServletResponse res) {
        if (!props.registrationOpen()) throw new ApiException(HttpStatus.FORBIDDEN, "registration is closed");
        String email = in.email().strip().toLowerCase(Locale.ROOT);
        if (repo.findByEmailIgnoreCase(email).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "email already registered");
        }
        var t = new Therapist();
        t.setEmail(email);
        t.setPasswordHash(encoder.encode(in.password()));
        // A practice with no name is a blank line wherever a person is addressed: the greeting on the
        // home screen, and — worse — the therapist's own name in every client's portal, where it came
        // out as an empty row with a dot for an avatar. The address gives a reasonable first guess,
        // and Settings is one field away.
        String given = in.name() == null ? "" : in.name().strip();
        t.setName(given.isBlank() ? nameFrom(email) : given);
        t.setLang(in.lang() == null ? "uk" : in.lang());
        t.setLastLoginAt(Instant.now());
        repo.save(t);
        establishSession(email, in.password(), req, res);
        return TherapistOut.of(t);
    }

    /** Returns the profile, or {"totp_required": true} if 2FA is enabled. */
    @PostMapping("/login")
    @Transactional
    Map<String, Object> login(@Valid @RequestBody LoginRequest in, HttpServletRequest req, HttpServletResponse res) {
        String email = in.email().strip().toLowerCase(Locale.ROOT);
        String key = email + "|" + req.getRemoteAddr();
        // both keys: the address, which the caller controls, and the account, which they do not
        if (throttle.isBlocked(key) || throttle.isAccountBlocked(email)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "too many attempts, try later");
        }
        Authentication auth;
        try {
            auth = authManager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(email, in.password()));
        } catch (AuthenticationException e) {
            throttle.recordFailure(key, email);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "invalid credentials");
        }
        throttle.reset(key);
        var t = repo.findByEmailIgnoreCase(email).orElseThrow();
        if (t.isTotpEnabled()) {
            // the password is correct, but the session is not authenticated yet: we are waiting for the code
            req.getSession(true).setAttribute(PREAUTH, t.getId());
            return Map.of("totp_required", true);
        }
        storeContext(auth, req, res);
        t.setLastLoginAt(Instant.now());
        return profile(t);
    }

    @PostMapping("/totp/verify")
    @Transactional
    Map<String, Object> verifyTotp(@Valid @RequestBody SecondFactor in, HttpServletRequest req, HttpServletResponse res) {
        HttpSession session = req.getSession(false);
        Object id = session == null ? null : session.getAttribute(PREAUTH);
        if (id == null) throw new ApiException(HttpStatus.UNAUTHORIZED, "no pending login");
        var t = repo.findById((Long) id).orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "no pending login"));
        String key = t.getEmail() + "|totp|" + req.getRemoteAddr();
        // Somebody guessing here already has the password — that is what the second factor is for — so
        // the per-address half of the key is worth nothing: they rotate the address and start again.
        // Six digits with a ±1 step window is three live codes in a million; a ceiling per account is
        // the only thing that makes a million tries cost a million windows.
        if (throttle.isBlocked(key) || throttle.isAccountBlocked("totp|" + t.getEmail())) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "too many attempts, try later");
        }
        // Either the app's six digits, or one line off the sheet of recovery codes. The second is spent
        // in a single statement, so the same line cannot let two people in.
        boolean byApp = Totp.verify(t.getTotpSecret(), in.code(), Instant.now());
        boolean byPaper = !byApp && spendRecoveryCode(t.getId(), normalise(in.code()));
        if (!byApp && !byPaper) {
            throttle.recordFailure(key, "totp|" + t.getEmail());
            throw new ApiException(HttpStatus.UNAUTHORIZED, "code: wrong");
        }
        throttle.reset(key);
        if (byPaper) log.info("therapist {} signed in with a recovery code, {} left", t.getId(),
                recovery.countByTherapistIdAndUsedAtIsNull(t.getId()));
        session.removeAttribute(PREAUTH);
        var principal = new TherapistPrincipal(t.getId(), t.getEmail(), t.getPasswordHash());
        storeContext(UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()), req, res);
        t.setLastLoginAt(Instant.now());
        return profile(t);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(HttpServletRequest req) {
        HttpSession session = req.getSession(false);
        if (session != null) session.invalidate();
        SecurityContextHolder.clearContext();
    }

    @GetMapping("/me")
    Map<String, Object> me() {
        return profile(current.get());
    }

    @PatchMapping("/me")
    @Transactional
    Map<String, Object> patchMe(@Valid @RequestBody MePatch in) {
        var t = current.get();
        if (in.name() != null) t.setName(in.name().strip());
        if (in.lang() != null) t.setLang(in.lang());
        return profile(t);
    }

    @PostMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    void changePassword(@Valid @RequestBody PasswordChange in, HttpServletRequest req) {
        var t = current.get();
        if (!encoder.matches(in.current(), t.getPasswordHash())) throw new ApiException(HttpStatus.UNAUTHORIZED, "current_password: wrong");
        t.setPasswordHash(encoder.encode(in.password()));
        // and every other session ends. A new password is the one action a person takes to stop somebody
        // else being signed in as them; it used to change the hash and leave those sessions untouched.
        var here = req.getSession(false);
        int ended = sessions.endOthers(t.getId(), here == null ? "" : here.getId());
        if (ended > 0) log.info("password changed: {} other sessions ended", ended);
    }

    /**
     * What the login screen may send as a second factor: the app's six digits, or one line off the sheet
     * of recovery codes. `TotpCode` is exactly six characters, which refused a recovery code before the
     * handler ever saw it — with a message about sizes.
     */
    public record SecondFactor(@NotBlank @Size(max = 32) String code) {}

    // --- 2FA ---------------------------------------------------------------------

    /** Generates the secret (not enabled yet) and returns the otpauth URI for the QR code. */
    @PostMapping("/totp/setup")
    @Transactional
    Map<String, String> totpSetup() {
        var t = current.get();
        if (t.isTotpEnabled()) throw new ApiException(HttpStatus.CONFLICT, "2FA already enabled");
        String secret = Totp.newSecret();
        t.setTotpSecret(secret);
        return Map.of("secret", secret, "uri", Totp.otpauthUri(secret, t.getEmail(), "LYRA"));
    }

    /**
     * Turns 2FA on and hands over the recovery codes — the only time they are readable.
     *
     * Without them, enabling this and then losing the phone meant losing access to every client record
     * with no way back at all. They are shown once, on the screen that switched the lock on, because that
     * is the moment a person is willing to write something down.
     */
    @PostMapping("/totp/enable")
    @Transactional
    Map<String, Object> totpEnable(@Valid @RequestBody TotpCode in) {
        var t = current.get();
        if (t.getTotpSecret() == null) throw ApiException.unprocessable("run setup first");
        if (!Totp.verify(t.getTotpSecret(), in.code(), Instant.now())) throw ApiException.unprocessable("code: wrong");
        t.setTotpEnabledAt(Instant.now());
        // the codes first: `profile` counts what is left, and counting before issuing reported zero
        var codes = issueRecoveryCodes(t.getId());
        var out = new LinkedHashMap<String, Object>(profile(t));
        out.put("recovery_codes", codes);
        return out;
    }

    /** A fresh sheet, the old one void: for somebody who has spent a few and wants ten again. */
    @PostMapping("/totp/recovery")
    @Transactional
    Map<String, Object> newRecoveryCodes(@Valid @RequestBody SecondFactor in) {
        var t = current.get();
        if (!secondFactorOk(t, in.code())) throw ApiException.unprocessable("code: wrong");
        return Map.of("recovery_codes", issueRecoveryCodes(t.getId()));
    }

    /**
     * The app's six digits, or one line off the sheet — for the two actions that get a person *out*.
     *
     * Both used to insist on the authenticator, so somebody who had lost their phone could sign in with
     * paper codes and then neither turn 2FA off nor draw a new sheet: after the tenth code the account
     * was unreachable for good. That is the exact disaster the codes were added to prevent. A code is
     * spent when it is used here, like anywhere else.
     */
    private boolean secondFactorOk(Therapist t, String code) {
        if (!t.isTotpEnabled()) return false;
        if (Totp.verify(t.getTotpSecret(), code, Instant.now())) return true;
        return spendRecoveryCode(t.getId(), normalise(code));
    }

    /**
     * True when this is one of the therapist's unspent codes, and spends it.
     *
     * The hash is salted, so there is nothing to look the code up by: every unspent row is checked. The
     * loop runs to the end even after a match, so the time it takes says nothing about which line of the
     * sheet was used — or whether any was.
     */
    private boolean spendRecoveryCode(Long therapistId, String typed) {
        TotpRecoveryCode found = null;
        for (var row : recovery.findAllByTherapistIdAndUsedAtIsNull(therapistId)) {
            if (encoder.matches(typed, row.getCodeHash()) && found == null) found = row;
        }
        return found != null && recovery.consume(found.getId(), Instant.now()) == 1;
    }

    private List<String> issueRecoveryCodes(Long therapistId) {
        recovery.deleteAllByTherapistId(therapistId);
        var codes = new ArrayList<String>();
        for (int i = 0; i < RECOVERY_COUNT; i++) {
            String code = recoveryCode();
            codes.add(code);
            var row = new TotpRecoveryCode();
            row.setTherapistId(therapistId);
            row.setCodeHash(encoder.encode(code));   // salted, like a password: fifty bits needs it
            recovery.save(row);
        }
        return codes;
    }

    /** Ten characters of Crockford base32 in two groups: no 0/O or 1/I to mistype off a piece of paper. */
    private static String recoveryCode() {
        var sb = new StringBuilder();
        for (int i = 0; i < 10; i++) {
            if (i == 5) sb.append('-');
            sb.append(RECOVERY_ALPHABET[RECOVERY_RANDOM.nextInt(RECOVERY_ALPHABET.length)]);
        }
        return sb.toString();
    }

    /** However it comes off paper: lower case, spaces, a missing dash. A code is typed by a person. */
    private static String normalise(String code) {
        String bare = code == null ? "" : code.toUpperCase(Locale.ROOT).replaceAll("[^0-9A-Z]", "");
        return bare.length() == 10 ? bare.substring(0, 5) + "-" + bare.substring(5) : bare;
    }

    private static final int RECOVERY_COUNT = 10;
    private static final char[] RECOVERY_ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ".toCharArray();
    private static final java.security.SecureRandom RECOVERY_RANDOM = new java.security.SecureRandom();

    @PostMapping("/totp/disable")
    @Transactional
    Map<String, Object> totpDisable(@Valid @RequestBody SecondFactor in) {
        var t = current.get();
        if (!secondFactorOk(t, in.code())) throw ApiException.unprocessable("code: wrong");
        t.setTotpSecret(null);
        t.setTotpEnabledAt(null);
        recovery.deleteAllByTherapistId(t.getId());   // a code for a lock that is gone is only a risk
        return profile(t);
    }

    // --- password reset ----------------------------------------------------------

    /** Always 204: we do not confirm whether the email exists. The message is only sent to an existing one. */
    @PostMapping("/forgot")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    void forgot(@Valid @RequestBody Forgot in, HttpServletRequest req) {
        String email = in.email().strip().toLowerCase(Locale.ROOT);
        String key = "forgot|" + req.getRemoteAddr();
        if (throttle.isBlocked(key)) return;
        throttle.recordFailure(key);   // we count the successful ones too: 10 emails per IP per 15 min is the ceiling
        repo.findByEmailIgnoreCase(email).ifPresent(t -> {
            byte[] raw = new byte[32];
            RANDOM.nextBytes(raw);
            String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
            var r = new PasswordReset();
            r.setTherapistId(t.getId());
            r.setTokenHash(AccessService.hash(token));
            r.setExpiresAt(Instant.now().plus(Duration.ofHours(1)));
            resets.save(r);
            String base = props.publicBaseUrl() == null || props.publicBaseUrl().isBlank()
                    ? ServletUriComponentsBuilder.fromRequestUri(req).replacePath(null).build().toUriString()
                    : props.publicBaseUrl().replaceAll("/+$", "");
            String link = base + "/reset/" + token;
            boolean uk = !"en".equals(t.getLang());
            mail.enqueue(t.getId(), t.getEmail(),
                    uk ? "LYRA — скидання пароля" : "LYRA — password reset",
                    uk ? "Щоб задати новий пароль, відкрий посилання (діє 1 годину):\n" + link
                       : "To set a new password open this link (valid for 1 hour):\n" + link,
                    "password_reset");
        });
    }

    @PostMapping("/reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    void reset(@Valid @RequestBody Reset in) {
        var r = resets.findByTokenHash(AccessService.hash(in.token()))
                .filter(x -> x.getUsedAt() == null && x.getExpiresAt().isAfter(Instant.now()))
                .orElseThrow(() -> ApiException.unprocessable("link is not valid"));
        var t = repo.findById(r.getTherapistId()).orElseThrow(() -> ApiException.unprocessable("link is not valid"));
        t.setPasswordHash(encoder.encode(in.password()));
        // Every session, everywhere: somebody resetting a password they lost has no session here to keep,
        // and the whole point is to end whoever else is signed in.
        int ended = sessions.endOthers(t.getId(), "");
        // and every other link that was asked for: two «Забули пароль?» clicks used to leave two valid
        // links, so the one that was not used stayed a way in for its full hour
        var now = Instant.now();
        resets.findAllByTherapistIdAndUsedAtIsNull(t.getId()).forEach(other -> other.setUsedAt(now));
        r.setUsedAt(now);
        if (ended > 0) log.info("password reset: {} sessions ended", ended);
    }

    // --- helpers -----------------------------------------------------------------

    /** The profile as the frontend reads it. Instance, not static: it counts the recovery codes left. */
    Map<String, Object> profile(Therapist t) {
        var m = new java.util.LinkedHashMap<String, Object>();
        m.put("id", t.getId());
        m.put("email", t.getEmail());
        m.put("name", t.getName());
        m.put("lang", t.getLang());
        m.put("totp_enabled", t.isTotpEnabled());
        m.put("recovery_codes_left", t.isTotpEnabled() ? recovery.countByTherapistIdAndUsedAtIsNull(t.getId()) : 0);
        m.put("created_at", t.getCreatedAt());
        return m;
    }

    /** "maria.kovalenko@clinic.ua" -> "Maria Kovalenko": a first guess, never a claim. */
    public static String nameFrom(String email) {
        String local = email.contains("@") ? email.substring(0, email.indexOf('@')) : email;
        var words = new java.util.ArrayList<String>();
        for (String w : local.split("[._+-]+")) {
            if (w.isBlank() || w.chars().allMatch(Character::isDigit)) continue;
            words.add(Character.toUpperCase(w.charAt(0)) + w.substring(1));
            if (words.size() == 2) break;
        }
        return words.isEmpty() ? local : String.join(" ", words);
    }

    private void establishSession(String email, String password, HttpServletRequest req, HttpServletResponse res) {
        Authentication auth = authManager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(email, password));
        storeContext(auth, req, res);
    }

    /** Rotates the session id (against session fixation) and stores the context in the session explicitly. */
    private void storeContext(Authentication auth, HttpServletRequest req, HttpServletResponse res) {
        if (req.getSession(false) != null) req.changeSessionId();
        SecurityContext ctx = SecurityContextHolder.createEmptyContext();
        ctx.setAuthentication(auth);
        SecurityContextHolder.setContext(ctx);
        contextRepository.saveContext(ctx, req, res);
        // written down, so a new password can end this session from another device
        if (auth.getPrincipal() instanceof TherapistPrincipal p) sessions.opened(p.id(), req.getSession());
    }
}

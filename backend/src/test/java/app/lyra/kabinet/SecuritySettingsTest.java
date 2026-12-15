package app.lyra.kabinet;

import app.lyra.kabinet.mail.EmailOutboxRepository;
import app.lyra.kabinet.therapist.TherapistRepository;
import app.lyra.kabinet.therapist.Totp;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpSession;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class SecuritySettingsTest extends IntegrationTest {
    @Autowired TherapistRepository therapists;
    @Autowired EmailOutboxRepository outbox;

    @Test
    void settings_have_defaults_merge_and_validate() throws Exception {
        Res s = get("/api/settings");
        assertThat(s.at("default_session_min").asInt()).isEqualTo(50);
        assertThat(s.str("default_template")).isEqualTo("protocol");
        Res u = put("/api/settings", Map.of("default_session_min", 45, "theme", "dark", "unknown_key", "x"));
        assertThat(u.at("default_session_min").asInt()).isEqualTo(45);
        assertThat(u.str("theme")).isEqualTo("dark");
        assertThat(u.body().has("unknown_key")).isFalse();
        assertThat(get("/api/settings").str("default_template")).isEqualTo("protocol");   // merge, not replace
        assertThat(put("/api/settings", Map.of("theme", "neon")).status()).isEqualTo(422);
        assertThat(put("/api/settings", Map.of("default_template", "nope")).status()).isEqualTo(422);
        // the settings take effect on a newly created session
        put("/api/settings", Map.of("default_template", "soap"));
        long c = client("A");
        Res sess = created("/api/clients/" + c + "/sessions", Map.of());
        assertThat(sess.str("template")).isEqualTo("soap");
        assertThat(sess.at("duration_min").asInt()).isEqualTo(45);
    }

    @Test
    void password_change_requires_current() throws Exception {
        assertThat(post("/api/auth/password", Map.of("current", "wrong-wrong-wrong", "password", "new-password-123")).status()).isEqualTo(401);
        assertThat(post("/api/auth/password", Map.of("current", PASSWORD, "password", "short")).status()).isEqualTo(422);
        assertThat(post("/api/auth/password", Map.of("current", PASSWORD, "password", "new-password-123")).status()).isEqualTo(204);
        var s = new MockHttpSession();
        assertThat(call(HttpMethod.POST, "/api/auth/login", Map.of("email", email, "password", "new-password-123"), s).status()).isEqualTo(200);
    }

    @Test
    void totp_setup_enable_login_flow_and_disable() throws Exception {
        Res setup = post("/api/auth/totp/setup");
        assertThat(setup.status()).isEqualTo(200);
        String secret = setup.str("secret");
        assertThat(setup.str("uri")).startsWith("otpauth://totp/LYRA:");
        assertThat(post("/api/auth/totp/enable", Map.of("code", "000000")).status()).isEqualTo(422);
        String code = Totp.generate(secret, Instant.now().getEpochSecond() / 30);
        Res enabled = post("/api/auth/totp/enable", Map.of("code", code));
        assertThat(enabled.at("totp_enabled").asBoolean()).isTrue();

        // login: password → totp_required → code → profile
        var s = new MockHttpSession();
        Res step1 = call(HttpMethod.POST, "/api/auth/login", Map.of("email", email, "password", PASSWORD), s);
        assertThat(step1.status()).isEqualTo(200);
        assertThat(step1.at("totp_required").asBoolean()).isTrue();
        assertThat(call(HttpMethod.GET, "/api/auth/me", null, s).status()).isEqualTo(401);
        assertThat(call(HttpMethod.POST, "/api/auth/totp/verify", Map.of("code", "123456"), s).status()).isEqualTo(401);
        Res step2 = call(HttpMethod.POST, "/api/auth/totp/verify", Map.of("code", Totp.generate(secret, Instant.now().getEpochSecond() / 30)), s);
        assertThat(step2.status()).as(step2.text()).isEqualTo(200);
        assertThat(call(HttpMethod.GET, "/api/auth/me", null, s).status()).isEqualTo(200);
        // without the pre-authorization step the code is not accepted
        assertThat(call(HttpMethod.POST, "/api/auth/totp/verify", Map.of("code", code), new MockHttpSession()).status()).isEqualTo(401);

        // The sheet of recovery codes: ten of them, handed over once, each good for one login. Without
        // this, turning 2FA on and losing the phone meant losing every client record with no way back.
        var codes = enabled.at("recovery_codes");
        assertThat(codes).as("codes come with the lock").hasSize(10);
        String paper = codes.get(0).asString();
        assertThat(paper).matches("[0-9A-Z]{5}-[0-9A-Z]{5}");
        assertThat(enabled.at("recovery_codes_left").asInt()).isEqualTo(10);

        // one of them signs in, typed the way a person types off paper
        var s3 = new MockHttpSession();
        assertThat(call(HttpMethod.POST, "/api/auth/login", Map.of("email", email, "password", PASSWORD), s3)
                .at("totp_required").asBoolean()).isTrue();
        Res byPaper = call(HttpMethod.POST, "/api/auth/totp/verify",
                Map.of("code", paper.toLowerCase().replace("-", " ")), s3);
        assertThat(byPaper.status()).as(byPaper.text()).isEqualTo(200);
        assertThat(byPaper.at("recovery_codes_left").asInt()).as("the one just used is spent").isEqualTo(9);

        // and the same line never works twice
        var s4 = new MockHttpSession();
        call(HttpMethod.POST, "/api/auth/login", Map.of("email", email, "password", PASSWORD), s4);
        assertThat(call(HttpMethod.POST, "/api/auth/totp/verify", Map.of("code", paper), s4).status()).isEqualTo(401);

        // a fresh sheet voids the old one
        Res again = post("/api/auth/totp/recovery", Map.of("code", Totp.generate(secret, Instant.now().getEpochSecond() / 30)));
        assertThat(again.at("recovery_codes")).hasSize(10);
        var s5 = new MockHttpSession();
        call(HttpMethod.POST, "/api/auth/login", Map.of("email", email, "password", PASSWORD), s5);
        assertThat(call(HttpMethod.POST, "/api/auth/totp/verify", Map.of("code", codes.get(1).asString()), s5).status())
                .as("a code from the old sheet").isEqualTo(401);

        // A code off the sheet also turns 2FA *off* and draws a new sheet. Both used to insist on the
        // authenticator, so somebody who had lost their phone could get in on paper and then never get
        // out: after the tenth code the account was unreachable for good — the exact disaster the codes
        // exist to prevent.
        Res freshByPaper = post("/api/auth/totp/recovery", Map.of("code", again.at("recovery_codes").get(0).asString()));
        assertThat(freshByPaper.status()).as(freshByPaper.text()).isEqualTo(200);
        assertThat(freshByPaper.at("recovery_codes")).hasSize(10);
        String lastResort = freshByPaper.at("recovery_codes").get(3).asString();

        Res disabled = post("/api/auth/totp/disable", Map.of("code", lastResort));
        assertThat(disabled.at("totp_enabled").asBoolean()).isFalse();
    }

    @Test
    void totp_math_matches_rfc_vector() {
        // RFC 6238 test vector (SHA1, secret "12345678901234567890"): T=59 → 287082 (8 digits 94287082)
        String secret = Totp.base32("12345678901234567890".getBytes());
        assertThat(Totp.generate(secret, 59 / 30)).isEqualTo("287082");
        assertThat(Totp.verify(secret, "287082", Instant.ofEpochSecond(59))).isTrue();
        assertThat(Totp.verify(secret, "000000", Instant.ofEpochSecond(59))).isFalse();
    }

    @Test
    void forgot_password_writes_link_to_outbox_and_reset_works_once() throws Exception {
        assertThat(call(HttpMethod.POST, "/api/auth/forgot", Map.of("email", "nobody@example.com"), null).status()).isEqualTo(204);
        assertThat(call(HttpMethod.POST, "/api/auth/forgot", Map.of("email", email), null).status()).isEqualTo(204);
        var mails = outbox.findAllByToEmailOrderByCreatedAtDesc(email);
        assertThat(mails).hasSize(1);
        assertThat(mails.getFirst().getStatus()).isEqualTo("logged");
        Matcher m = Pattern.compile("/reset/([A-Za-z0-9_-]+)").matcher(mails.getFirst().getBody());
        assertThat(m.find()).isTrue();
        String token = m.group(1);
        assertThat(call(HttpMethod.POST, "/api/auth/reset", Map.of("token", "bad", "password", "brand-new-pass-1"), null).status()).isEqualTo(422);
        assertThat(call(HttpMethod.POST, "/api/auth/reset", Map.of("token", token, "password", "brand-new-pass-1"), null).status()).isEqualTo(204);
        assertThat(call(HttpMethod.POST, "/api/auth/reset", Map.of("token", token, "password", "another-pass-12"), null).status()).isEqualTo(422);
        assertThat(call(HttpMethod.POST, "/api/auth/login", Map.of("email", email, "password", "brand-new-pass-1"), new MockHttpSession()).status()).isEqualTo(200);
    }

    @Test
    void account_export_and_delete_with_password() throws Exception {
        long c = client("Оксана");
        created("/api/notes", Map.of("text", "нотатка", "client_id", c));
        Res ex = get("/api/account/export");
        assertThat(ex.status()).isEqualTo(200);
        assertThat(ex.at("therapist").get("email").asString()).isEqualTo(email);
        assertThat(ex.at("clients")).hasSize(1);
        assertThat(ex.at("clients").get(0).get("notes")).hasSize(1);
        assertThat(call(HttpMethod.DELETE, "/api/account", Map.of("password", "wrong-wrong-wrong"), session).status()).isEqualTo(401);
        assertThat(call(HttpMethod.DELETE, "/api/account", Map.of("password", PASSWORD), session).status()).isEqualTo(204);
        assertThat(therapists.findByEmailIgnoreCase(email)).isEmpty();
        assertThat(call(HttpMethod.POST, "/api/auth/login", Map.of("email", email, "password", PASSWORD), new MockHttpSession()).status()).isEqualTo(401);
    }

    @Test
    void audit_log_is_visible_to_therapist() throws Exception {
        long c = client("A");
        get("/api/clients/" + c);
        get("/api/clients/" + c + "/export");
        Res audit = get("/api/clients/" + c + "/audit");
        assertThat(audit.body().valueStream().map(a -> a.get("action").asString()).toList()).contains("view_client", "export_client");
        assertThat(List.of("ip", "at")).allSatisfy(k -> assertThat(audit.body().get(0).has(k)).isTrue());
    }

    /**
     * Validation arrived after the rows did. A practice whose stored `timezone` or `work_start` was
     * written before it existed still had to be readable — otherwise one bad string answered 500 on
     * every one of that therapist's client portals, on the schedule, and in the reminder job.
     */
    @Test
    void a_setting_stored_before_the_rules_existed_does_not_break_the_screens() throws Exception {
        long c = client("Ніна");
        String url = post("/api/clients/" + c + "/access", Map.of()).str("url");
        String token = url.substring(url.lastIndexOf("/c/") + 3);

        // straight into the column, the way a row written a year ago would look
        var t = therapists.findByEmailIgnoreCase(email).orElseThrow();
        t.setSettings("{\"timezone\":\"Not/AZone\",\"work_start\":\"99:99\"}");
        therapists.save(t);

        var portal = call(HttpMethod.GET, "/api/portal/" + token, null, null);
        assertThat(portal.status()).as(portal.text()).isEqualTo(200);
        var read = get("/api/settings");
        assertThat(read.str("timezone")).isEqualTo("Europe/Kyiv");
        assertThat(read.str("work_start")).isEqualTo("09:00");

        // and a patch of something unrelated is not refused because of a field nobody sent
        assertThat(call(HttpMethod.PUT, "/api/settings", Map.of("reminder_hours", 48), session).status()).isEqualTo(200);
    }
}

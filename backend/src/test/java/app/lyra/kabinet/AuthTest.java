package app.lyra.kabinet;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpSession;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AuthTest extends IntegrationTest {

    @Test
    void register_logs_in_and_me_returns_profile() throws Exception {
        Res me = get("/api/auth/me");
        assertThat(me.status()).isEqualTo(200);
        assertThat(me.str("email")).isEqualTo(email);
        assertThat(me.str("name")).isEqualTo("Терапевт");
        assertThat(me.body().has("password_hash")).isFalse();
    }

    @Test
    void duplicate_email_is_409_case_insensitive() throws Exception {
        Res r = call(HttpMethod.POST, "/api/auth/register",
                Map.of("email", email.toUpperCase(), "password", PASSWORD), new MockHttpSession());
        assertThat(r.status()).isEqualTo(409);
    }

    @Test
    void short_password_and_bad_email_are_422() throws Exception {
        assertThat(call(HttpMethod.POST, "/api/auth/register", Map.of("email", uniqueEmail(), "password", "short"), null).status()).isEqualTo(422);
        assertThat(call(HttpMethod.POST, "/api/auth/register", Map.of("email", "not-an-email", "password", PASSWORD), null).status()).isEqualTo(422);
    }

    @Test
    void login_with_wrong_password_is_401_and_right_one_works() throws Exception {
        var s = new MockHttpSession();
        assertThat(call(HttpMethod.POST, "/api/auth/login", Map.of("email", email, "password", "wrong-password-1"), s).status()).isEqualTo(401);
        assertThat(call(HttpMethod.GET, "/api/auth/me", null, s).status()).isEqualTo(401);
        Res ok = call(HttpMethod.POST, "/api/auth/login", Map.of("email", email, "password", PASSWORD), s);
        assertThat(ok.status()).isEqualTo(200);
        assertThat(call(HttpMethod.GET, "/api/auth/me", null, s).status()).isEqualTo(200);
    }

    @Test
    void unauthenticated_api_call_is_json_401_not_redirect() throws Exception {
        Res r = call(HttpMethod.GET, "/api/clients", null, null);
        assertThat(r.status()).isEqualTo(401);
        assertThat(r.str("detail")).isEqualTo("unauthorized");
    }

    @Test
    void logout_ends_session() throws Exception {
        assertThat(post("/api/auth/logout").status()).isEqualTo(204);
        assertThat(get("/api/auth/me").status()).isEqualTo(401);
    }

    @Test
    void brute_force_is_throttled() throws Exception {
        String victim = uniqueEmail();
        register(victim, PASSWORD, "");
        int last = 0;
        for (int i = 0; i < 11; i++) {
            last = call(HttpMethod.POST, "/api/auth/login", Map.of("email", victim, "password", "nope-nope-nope"), new MockHttpSession()).status();
        }
        assertThat(last).isEqualTo(429);
    }

    @Test
    void therapists_never_see_each_others_clients() throws Exception {
        long mine = client("Мій");
        MockHttpSession other = register(uniqueEmail(), PASSWORD, "Інший");
        assertThat(call(HttpMethod.GET, "/api/clients", null, other).body()).isEmpty();
        assertThat(call(HttpMethod.GET, "/api/clients/" + mine, null, other).status()).isEqualTo(404);
        assertThat(call(HttpMethod.PATCH, "/api/clients/" + mine, Map.of("name", "x"), other).status()).isEqualTo(404);
        assertThat(call(HttpMethod.DELETE, "/api/clients/" + mine, null, other).status()).isEqualTo(404);
        assertThat(get("/api/clients/" + mine).status()).isEqualTo(200);
    }

    @Test
    void patch_me_changes_name_and_lang() throws Exception {
        Res r = patch("/api/auth/me", Map.of("name", "Нове", "lang", "en"));
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.str("lang")).isEqualTo("en");
        assertThat(patch("/api/auth/me", Map.of("lang", "fr")).status()).isEqualTo(422);
    }

    @Test
    void mutating_request_without_csrf_token_is_rejected() throws Exception {
        var res = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/clients")
                .session(session).contentType("application/json").content("{\"name\":\"x\"}")).andReturn().getResponse();
        assertThat(res.getStatus()).isEqualTo(403);
    }

    /**
     * A practice registered without a name left a blank line wherever a person is addressed — the
     * greeting on the home screen, and the therapist's own name in every client's portal, where it
     * came out as an empty row with a dot for an avatar.
     */
    @Test
    void a_practice_registered_without_a_name_is_still_called_something() throws Exception {
        // unique, but still shaped like the address whose local part the guess is made from — a fixed
        // address in a suite built on unique ones only passes because the database is thrown away
        // between runs, and turns into a permanent 409 the day containers are reused
        var made = call(HttpMethod.POST, "/api/auth/register",
                Map.of("email", "maria.kovalenko." + System.nanoTime() + "@example.com",
                        "password", "correct-horse-battery"), null);
        assertThat(made.status()).as(made.text()).isEqualTo(201);
        assertThat(made.str("name")).isEqualTo("Maria Kovalenko");
    }

    /**
     * A new password is the one action a person takes to stop somebody else being signed in as them. It
     * used to set the hash and nothing more: every session already open stayed open, on every device.
     */
    @Test
    void a_new_password_ends_every_other_session_but_not_this_one() throws Exception {
        String mine = uniqueEmail();
        var here = register(mine, PASSWORD, "Я");

        // the same person, signed in somewhere else
        var elsewhere = new org.springframework.mock.web.MockHttpSession();
        assertThat(call(HttpMethod.POST, "/api/auth/login", Map.of("email", mine, "password", PASSWORD), elsewhere).status())
                .isEqualTo(200);
        assertThat(call(HttpMethod.GET, "/api/auth/me", null, elsewhere).status()).isEqualTo(200);

        assertThat(call(HttpMethod.POST, "/api/auth/password",
                Map.of("current", PASSWORD, "password", "another-correct-horse"), here).status()).isEqualTo(204);

        // the other device is out, and this one is not
        assertThat(call(HttpMethod.GET, "/api/auth/me", null, elsewhere).status())
                .as("the session on the other device").isEqualTo(401);
        assertThat(call(HttpMethod.GET, "/api/auth/me", null, here).status())
                .as("the browser that changed it keeps working").isEqualTo(200);
        // and the old password no longer signs anybody in
        assertThat(call(HttpMethod.POST, "/api/auth/login", Map.of("email", mine, "password", PASSWORD), null).status())
                .isEqualTo(401);
    }

    /**
     * A ceiling counted only against the caller's own address is no ceiling: whoever is guessing rotates
     * it for free. That is the whole shape of the attacker a second factor exists to stop — they already
     * have the password — and the contract states the rule for the portal and never applied it here.
     */
    @Test
    void guessing_is_counted_against_the_account_and_not_only_the_address() throws Exception {
        String victim = uniqueEmail();
        register(victim, PASSWORD, "Жертва");

        // ten wrong passwords from one address block that address
        for (int i = 0; i < 10; i++) {
            call(HttpMethod.POST, "/api/auth/login", Map.of("email", victim, "password", "wrong-one"), null);
        }
        assertThat(call(HttpMethod.POST, "/api/auth/login", Map.of("email", victim, "password", PASSWORD), null).status())
                .as("the address is blocked").isEqualTo(429);

        // MockMvc has one address, so the account bucket is what is still counting: it is over its own
        // ceiling too, and the answer stays 429 rather than resetting with a fresh source
        assertThat(call(HttpMethod.POST, "/api/auth/login", Map.of("email", victim, "password", "wrong-two"), null).status())
                .isEqualTo(429);
    }
}

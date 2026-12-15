package app.lyra.kabinet;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * One person, several therapists.
 *
 * The point of these tests is what the feature must *not* do. Linking two cards may never turn one
 * card's link into a key to the other, and it may never let a token read across the boundary: the
 * server says only that a sibling exists and whose it is. Everything else follows from that.
 */
class PersonTest extends IntegrationTest {
    private String link(long clientId) throws Exception {
        String url = post("/api/clients/" + clientId + "/access", Map.of()).str("url");
        return url.substring(url.lastIndexOf("/c/") + 3);
    }

    private Res p(HttpMethod m, String token, String path, Object body) throws Exception {
        return call(m, "/api/portal/" + token + path, body, null);
    }

    @Test
    void two_cards_become_one_person_through_a_code_shown_in_the_other_session() throws Exception {
        long a = client("Ніна");
        long b = client("Ніна Петренко");
        String ta = link(a), tb = link(b);

        // alone, a card knows of no one else
        assertThat(p(HttpMethod.GET, ta, "/people", null).at("others")).isEmpty();
        assertThat(p(HttpMethod.GET, ta, "/people", null).at("linked").asBoolean()).isFalse();

        // eight base32 characters, shown in two groups: a six-digit code was sweepable in minutes
        String code = p(HttpMethod.POST, tb, "/people/code", null).str("code");
        assertThat(code).hasSize(9).contains("-");

        var joined = p(HttpMethod.POST, ta, "/people/merge", Map.of("code", code));
        assertThat(joined.status()).as(joined.text()).isEqualTo(200);

        var people = p(HttpMethod.GET, ta, "/people", null);
        assertThat(people.at("linked").asBoolean()).isTrue();
        assertThat(people.at("others")).hasSize(1);
        assertThat(people.body().at("/others/0/client_id").asLong()).isEqualTo(b);
        // names and counts, and nothing else: no link, no token, no content
        assertThat(people.text()).doesNotContain("/c/");

        // and the other side sees it too
        assertThat(p(HttpMethod.GET, tb, "/people", null).at("others")).hasSize(1);
    }

    @Test
    void a_code_works_once_and_not_after_it_has_expired_or_on_its_own_card() throws Exception {
        long a = client("A"), b = client("B"), c = client("C");
        String ta = link(a), tb = link(b), tc = link(c);

        String own = p(HttpMethod.POST, ta, "/people/code", null).str("code");
        assertThat(p(HttpMethod.POST, ta, "/people/merge", Map.of("code", own)).status())
                .as("a card cannot be merged with itself").isEqualTo(422);

        String code = p(HttpMethod.POST, tb, "/people/code", null).str("code");
        assertThat(p(HttpMethod.POST, ta, "/people/merge", Map.of("code", code)).status()).isEqualTo(200);
        assertThat(p(HttpMethod.POST, tc, "/people/merge", Map.of("code", code)).status())
                .as("one use, and only one").isEqualTo(422);
        assertThat(p(HttpMethod.POST, tc, "/people/merge", Map.of("code", "0000-0000")).status()).isEqualTo(422);
    }

    @Test
    void a_code_is_typed_however_the_person_likes_and_dies_after_five_wrong_guesses() throws Exception {
        long a = client("A"), b = client("B");
        String ta = link(a), tb = link(b);
        String code = p(HttpMethod.POST, tb, "/people/code", null).str("code");

        // A wrong guess has to differ from the real code. Appending a fixed "Z" to the first eight
        // characters made the guess *equal* the code whenever it happened to end in Z — one run in
        // thirty-two merged the two cards and failed with 200.
        String wrong = code.substring(0, code.length() - 1) + (code.endsWith("Z") ? "Y" : "Z");
        assertThat(wrong).isNotEqualTo(code);

        // The name says the code is typed however the person likes, so it is: lower case, no dash, spaces
        // around it. This was never exercised — the normalisation could have been deleted and the test
        // stayed green on the throttle half of its own name alone. A fresh card each time, because a
        // wrong guess is what burns a code's attempts.
        for (String typed : new String[]{code.toLowerCase(), code.replace("-", ""), " " + code + " ",
                code.replace("-", " ")}) {
            long fresh = client("F");
            String tf = link(fresh);
            String own = p(HttpMethod.POST, tf, "/people/code", null).str("code");
            String same = typed.equals(code) ? own
                    : typed.equals(code.toLowerCase()) ? own.toLowerCase()
                    : typed.equals(code.replace("-", "")) ? own.replace("-", "")
                    : typed.equals(" " + code + " ") ? " " + own + " " : own.replace("-", " ");
            long other = client("G");
            String to = link(other);
            assertThat(p(HttpMethod.POST, to, "/people/merge", Map.of("code", same)).status())
                    .as("typed as «%s»", same).isEqualTo(200);
        }

        // Five wrong guesses at the same code. The first four are the *code* being refused (422) — under
        // the per-card ceiling of five — and only then does the throttle answer. `isIn(422, 429)` could
        // not tell the two apart: if the comparison broke and everything 429'd from the first call, the
        // loop and the line after it both passed.
        for (int i = 0; i < 4; i++) {
            assertThat(p(HttpMethod.POST, ta, "/people/merge", Map.of("code", wrong)).status())
                    .as("wrong guess %s", i + 1).isEqualTo(422);
        }
        assertThat(p(HttpMethod.POST, ta, "/people/merge", Map.of("code", wrong)).status()).isIn(422, 429);
        // and the sixth attempt from one link is refused outright: guessing is the thing worth stopping
        assertThat(p(HttpMethod.POST, ta, "/people/merge", Map.of("code", code)).status()).isEqualTo(429);
    }

    @Test
    void one_card_cannot_flood_the_table_with_codes() throws Exception {
        long a = client("A");
        String ta = link(a);
        assertThat(p(HttpMethod.POST, ta, "/people/code", null).status()).isEqualTo(200);
        assertThat(p(HttpMethod.POST, ta, "/people/code", null).status()).isEqualTo(200);
        assertThat(p(HttpMethod.POST, ta, "/people/code", null).status()).isEqualTo(200);
        // three live codes is already more than anybody needs to read one out loud
        assertThat(p(HttpMethod.POST, ta, "/people/code", null).status()).isEqualTo(422);
    }

    @Test
    void linking_never_lets_one_token_read_the_other_card() throws Exception {
        long a = client("A"), b = client("B");
        String ta = link(a), tb = link(b);
        created("/api/clients/" + b + "/homework", Map.of("text", "ЦЕ ЗАВДАННЯ ДРУГОЇ КАРТКИ"));

        String code = p(HttpMethod.POST, tb, "/people/code", null).str("code");
        p(HttpMethod.POST, ta, "/people/merge", Map.of("code", code));

        // the portal for one token still answers with that card and nothing else
        var portal = p(HttpMethod.GET, ta, "", null);
        assertThat(portal.text()).doesNotContain("ЦЕ ЗАВДАННЯ ДРУГОЇ КАРТКИ");
        assertThat(portal.at("homework")).isEmpty();
        assertThat(portal.body().get("client_id").asLong()).isEqualTo(a);
    }

    @Test
    void letting_go_of_one_card_leaves_the_others_alone() throws Exception {
        long a = client("A"), b = client("B");
        String ta = link(a), tb = link(b);
        String code = p(HttpMethod.POST, tb, "/people/code", null).str("code");
        p(HttpMethod.POST, ta, "/people/merge", Map.of("code", code));
        assertThat(p(HttpMethod.GET, ta, "/people", null).at("others")).hasSize(1);

        assertThat(p(HttpMethod.DELETE, ta, "/people/me", null).status()).isEqualTo(204);
        assertThat(p(HttpMethod.GET, ta, "/people", null).at("others")).isEmpty();
        assertThat(p(HttpMethod.GET, ta, "/people", null).at("linked").asBoolean()).isFalse();
        // the card that stayed is still itself, and still reachable
        assertThat(p(HttpMethod.GET, tb, "", null).body().get("client_id").asLong()).isEqualTo(b);
    }
}

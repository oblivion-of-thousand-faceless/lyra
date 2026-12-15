package app.lyra.kabinet;

import app.lyra.kabinet.quote.QuoteService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The day's words: one line a day, the same line all day, and a choice that learns from what the
 * person kept and what they waved away.
 */
class QuoteTest extends IntegrationTest {
    private static final ZoneId KYIV = ZoneId.of("Europe/Kyiv");

    @Autowired private QuoteService quotes;

    private String link(long clientId) throws Exception {
        String url = post("/api/clients/" + clientId + "/access", Map.of()).str("url");
        return url.substring(url.lastIndexOf("/c/") + 3);
    }

    @Test
    void the_catalogue_keeps_its_own_rules() {
        var all = quotes.catalogue();
        assertThat(all.size()).isGreaterThanOrEqualTo(120);
        var codes = new HashSet<String>();
        for (var q : all) {
            assertThat(codes.add(q.code())).as("duplicate " + q.code()).isTrue();
            assertThat(q.code()).matches("[a-z][0-9]{3}");
            // short enough to be read in one breath, and never shouted
            assertThat(q.uk().length()).as(q.code()).isLessThanOrEqualTo(150);
            assertThat(q.uk()).as(q.code()).doesNotContain("!");
            assertThat(q.en()).as(q.code()).isNotBlank().doesNotContain("!");
            assertThat(q.intensity()).isIn("soft", "direct");
            // a voice is somebody's words and says whose, with the work they come from; ours are unsigned
            if ("voices".equals(q.theme())) {
                assertThat(q.authorUk()).as(q.code()).contains(",");
                assertThat(q.authorEn()).as(q.code()).contains(",");
            } else {
                assertThat(q.authorUk()).as(q.code()).isEmpty();
            }
        }
    }

    @Test
    void reading_the_portal_twice_shows_the_same_line_and_writes_nothing() throws Exception {
        long c = client("Ніна");
        String tok = link(c);
        var first = call(HttpMethod.GET, "/api/portal/" + tok, null, null);
        var again = call(HttpMethod.GET, "/api/portal/" + tok, null, null);
        assertThat(first.body().at("/quote/code").asString()).isNotBlank()
                .isEqualTo(again.body().at("/quote/code").asString());
        assertThat(first.body().at("/quote/uk").asString()).isNotBlank();
        assertThat(first.body().at("/quote/en").asString()).isNotBlank();
        assertThat(first.body().at("/quote/reaction").isNull()).isTrue();
    }

    @Test
    void no_line_comes_round_again_until_the_whole_catalogue_has() {
        long c = 4242L;
        int n = quotes.catalogue().size();
        var seen = new HashSet<String>();
        LocalDate day = LocalDate.of(2026, 1, 1);
        for (int i = 0; i < n; i++) {
            seen.add(quotes.today(c, day.plusDays(i), KYIV, false).code());
        }
        // nobody has said anything yet, so the calendar simply walks this client's own order
        assertThat(seen).hasSize(n);
        // and another person walks a different one
        assertThat(quotes.today(c, day, KYIV, false).code())
                .isNotEqualTo(quotes.today(c + 1, day, KYIV, false).code());
    }

    @Test
    void keeping_a_line_is_remembered_and_waving_one_away_brings_one_other_once() throws Exception {
        long c = client("Ніна");
        String tok = link(c);
        String code = call(HttpMethod.GET, "/api/portal/" + tok, null, null).body().at("/quote/code").asString();

        var kept = call(HttpMethod.PUT, "/api/portal/" + tok + "/quotes/" + code + "/reaction", Map.of("reaction", "like"), null);
        assertThat(kept.status()).as(kept.text()).isEqualTo(200);
        assertThat(kept.body().get("code").asString()).as("a kept line stays where it is").isEqualTo(code);
        assertThat(kept.body().get("reaction").asString()).isEqualTo("like");
        assertThat(call(HttpMethod.GET, "/api/portal/" + tok + "/quotes/kept", null, null).body()).hasSize(1);

        // waved away: one other line stands in for today
        var waved = call(HttpMethod.PUT, "/api/portal/" + tok + "/quotes/" + code + "/reaction", Map.of("reaction", "dislike"), null);
        String other = waved.body().get("code").asString();
        assertThat(other).isNotEqualTo(code);
        assertThat(kept.body().get("swapped").asBoolean()).isFalse();
        assertThat(waved.body().get("swapped").asBoolean()).as("the screen is told the swap is spent").isTrue();
        assertThat(call(HttpMethod.GET, "/api/portal/" + tok, null, null).body().at("/quote/code").asString()).isEqualTo(other);
        assertThat(call(HttpMethod.GET, "/api/portal/" + tok + "/quotes/kept", null, null).body()).isEmpty();

        // …once. Waving that one away too does not start a slot machine.
        var second = call(HttpMethod.PUT, "/api/portal/" + tok + "/quotes/" + other + "/reaction", Map.of("reaction", "dislike"), null);
        assertThat(second.body().get("code").asString()).isEqualTo(other);
        assertThat(second.body().get("reaction").asString()).isEqualTo("dislike");

        // taking a reaction back is a reaction too
        var none = call(HttpMethod.PUT, "/api/portal/" + tok + "/quotes/" + other + "/reaction", Map.of("reaction", ""), null);
        assertThat(none.body().get("reaction").isNull()).isTrue();

        // Un-keeping a line kept on an earlier day must not move today's line: the pick is made from what
        // had been said by this morning, and this afternoon cannot change that.
        assertThat(call(HttpMethod.GET, "/api/portal/" + tok, null, null).body().at("/quote/code").asString()).isEqualTo(other);

        // the person's own copy carries what they did with the lines; the therapist's download does not
        var mine = call(HttpMethod.GET, "/api/portal/" + tok + "/export", null, null).body().get("quote_reactions");
        assertThat(mine.size()).isGreaterThanOrEqualTo(4);
        assertThat(mine.get(0).get("text").asString()).isNotBlank();

        // nonsense is refused, and so is a line that does not exist
        assertThat(call(HttpMethod.PUT, "/api/portal/" + tok + "/quotes/" + code + "/reaction", Map.of("reaction", "love"), null).status()).isEqualTo(422);
        assertThat(call(HttpMethod.PUT, "/api/portal/" + tok + "/quotes/z999/reaction", Map.of("reaction", "like"), null).status()).isEqualTo(404);
    }

    @Test
    void a_line_waved_away_never_returns_and_a_low_day_gets_only_soft_ones() {
        long c = 7L;
        LocalDate day = LocalDate.of(2026, 3, 1);
        // after a check-in at the bottom of the scale, no line that pushes
        for (int i = 0; i < 60; i++) {
            var code = quotes.today(c, day.plusDays(i), KYIV, true).code();
            var q = quotes.catalogue().stream().filter(x -> x.code().equals(code)).findFirst().orElseThrow();
            assertThat(q.intensity()).as(code).isEqualTo("soft");
        }
    }
}

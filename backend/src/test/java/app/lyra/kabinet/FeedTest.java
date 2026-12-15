package app.lyra.kabinet;

import app.lyra.kabinet.feed.RegionEvent;
import app.lyra.kabinet.feed.RegionEventRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The day's feed: one three-layered card per client, and the order
 * in which the therapist ought to see them.
 */
class FeedTest extends IntegrationTest {
    /** The practice plans and counts by this calendar; the JVM's disagrees for an hour or two each night. */
    private static final java.time.ZoneId KYIV = java.time.ZoneId.of("Europe/Kyiv");
    @Autowired RegionEventRepository events;

    private List<String> names() throws Exception {
        return get("/api/feed").at("clients").valueStream().map(c -> c.get("name").asString()).toList();
    }

    private tools.jackson.databind.JsonNode row(String name) throws Exception {
        return get("/api/feed").at("clients").valueStream()
                .filter(c -> c.get("name").asString().equals(name)).findFirst().orElseThrow();
    }

    private void event(String region, String title) {
        var e = new RegionEvent();
        e.setSource("alerts");
        e.setExternalId("test-" + region + "-" + title);
        e.setRegionCode(region);
        e.setCountryCode("UA");
        e.setKind("air_raid");
        e.setTitle(title);
        e.setSeverity("high");
        e.setStartedAt(Instant.now().minus(Duration.ofHours(1)));
        events.save(e);
    }

    @Test
    void region_event_flags_only_clients_in_that_region() throws Exception {
        created("/api/clients", Map.of("name", "Харківʼянка", "city", "Харків"));
        created("/api/clients", Map.of("name", "Львівʼянин", "city", "Львів"));
        created("/api/clients", Map.of("name", "Без міста"));
        event("UA-63", "Харківська область");

        assertThat(row("Харківʼянка").get("flag").asBoolean()).isTrue();
        assertThat(row("Харківʼянка").get("reasons").valueStream().map(r -> r.get("code").asString()).toList())
                .contains("region_event");
        assertThat(row("Львівʼянин").get("flag").asBoolean()).isFalse();
        assertThat(row("Без міста").get("flag").asBoolean()).isFalse();

        // the event can be switched off in the settings
        put("/api/settings", Map.of("attention_events_enabled", false));
        assertThat(row("Харківʼянка").get("flag").asBoolean()).isFalse();
    }

    @Test
    void a_client_abroad_is_matched_by_country_because_we_have_no_regions_there() throws Exception {
        created("/api/clients", Map.of("name", "Іспанка", "city", "Барселона", "country_code", "ES"));
        created("/api/clients", Map.of("name", "Полтавка", "city", "Полтава"));
        var e = new RegionEvent();
        e.setSource("gdacs");
        e.setExternalId("gdacs-es-1");
        e.setCountryCode("ES");          // GDACS carries no oblast, only the country
        e.setKind("flood");
        e.setTitle("Orange Flood alert in Spain");
        e.setSeverity("medium");
        e.setStartedAt(Instant.now().minus(Duration.ofHours(2)));
        events.save(e);

        assertThat(row("Іспанка").get("flag").asBoolean()).isTrue();
        assertThat(row("Іспанка").get("reasons").get(0).get("detail").asString()).startsWith("flood|");
        // an event in Spain has nothing to do with a client living in Poltava
        assertThat(row("Полтавка").get("flag").asBoolean()).isFalse();
    }

    @Test
    void clients_are_ordered_by_what_needs_looking_at_first() throws Exception {
        long flagged = created("/api/clients", Map.of("name", "Ярина", "risk_level", "high")).id();
        long withNew = client("Богдан");
        client("Аліна");   // nothing happened here, but the name comes first alphabetically

        // the second client did something in the portal after their last session
        session(withNew, Map.of("held_on", LocalDate.now(KYIV).minusDays(3).toString()));
        String url = post("/api/clients/" + withNew + "/access", Map.of()).str("url");
        String token = url.substring(url.lastIndexOf("/c/") + 3);
        call(HttpMethod.POST, "/api/portal/" + token + "/checkins", Map.of("mood", 4), null);

        var order = names();
        assertThat(order.indexOf("Ярина")).isLessThan(order.indexOf("Богдан"));
        assertThat(order.indexOf("Богдан")).isLessThan(order.indexOf("Аліна"));
        assertThat(row("Ярина").get("client_id").asLong()).isEqualTo(flagged);
        assertThat(row("Богдан").get("has_new").asBoolean()).isTrue();
        assertThat(row("Аліна").get("has_new").asBoolean()).isFalse();
    }

    @Test
    void since_last_session_holds_only_what_happened_after_it() throws Exception {
        long c = client("Оксана");
        String url = post("/api/clients/" + c + "/access", Map.of()).str("url");
        String token = url.substring(url.lastIndexOf("/c/") + 3);
        long old = created("/api/clients/" + c + "/homework", Map.of("text", "СТАРЕ ЗАВДАННЯ")).id();
        call(HttpMethod.POST, "/api/portal/" + token + "/homework/" + old + "/toggle", Map.of("reflection", "давно"), null);

        // the session draws the line: everything before it has already been discussed
        session(c, Map.of("held_on", LocalDate.now(KYIV).toString()));
        long fresh = created("/api/clients/" + c + "/homework", Map.of("text", "НОВЕ ЗАВДАННЯ")).id();
        call(HttpMethod.POST, "/api/portal/" + token + "/homework/" + fresh + "/toggle", Map.of("reflection", "вийшло двічі"), null);

        var since = row("Оксана").get("since_last_session");
        var texts = since.get("homework").valueStream().map(h -> h.get("text").asString()).toList();
        assertThat(texts).contains("НОВЕ ЗАВДАННЯ").doesNotContain("СТАРЕ ЗАВДАННЯ");
        assertThat(since.get("homework").get(0).get("reflection").asString()).isEqualTo("вийшло двічі");
    }

    @Test
    void before_session_shows_the_plan_from_the_last_note_and_memos() throws Exception {
        long c = client("Андрій");
        long s = session(c, Map.of("held_on", LocalDate.now(KYIV).minusDays(7).toString()));
        patch("/api/sessions/" + s, Map.of("protocol", Map.of("next_steps", "Експозиція: три зупинки метро")));
        long memo = created("/api/notes", Map.of("text", "спитати про день народження сестри", "kind", "memo", "client_id", c)).id();

        var before = row("Андрій").get("before_session");
        assertThat(before.get("last_plan").get("text").asString()).contains("три зупинки");
        assertThat(before.get("last_plan").get("session_id").asLong()).isEqualTo(s);
        assertThat(before.get("memos").get(0).get("id").asLong()).isEqualTo(memo);
        assertThat(before.get("memos").get(0).get("text").asString()).contains("сестри");
    }

    @Test
    void habit_rate_counts_each_habit_once() throws Exception {
        long c = client("Марія");
        long habit = created("/api/clients/" + c + "/habits", Map.of("title", "Прогулянка", "days_per_week", 7)).id();
        String url = post("/api/clients/" + c + "/access", Map.of()).str("url");
        String token = url.substring(url.lastIndexOf("/c/") + 3);
        // seven check-offs over seven consecutive days against a target of every day is a high percentage,
        // not that figure divided by the number of check-offs (a join easily multiplies what you expect)
        for (int d = 0; d < 7; d++) {
            call(HttpMethod.POST, "/api/portal/" + token + "/habits/" + habit + "/check",
                    Map.of("day", LocalDate.now(KYIV).minusDays(d).toString()), null);
        }
        assertThat(row("Марія").get("since_last_session").get("habits_rate").asInt()).isBetween(20, 30);
    }

    @Test
    void feed_shows_no_clients_of_other_therapists() throws Exception {
        client("Мій клієнт");
        var other = register(uniqueEmail(), PASSWORD, "Інший терапевт");
        Res r = call(HttpMethod.GET, "/api/feed", null, other);
        assertThat(r.status()).isEqualTo(200);
        assertThat(r.at("clients")).isEmpty();
    }
}

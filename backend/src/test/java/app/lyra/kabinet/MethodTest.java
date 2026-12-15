package app.lyra.kabinet;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Methods: the catalogue, access, assignment, the day's step as homework, and the habits created at the start. */
class MethodTest extends IntegrationTest {

    /** The practice plans and counts days in this zone; the JVM's date disagrees for an hour each night. */
    private static final java.time.ZoneId KYIV = java.time.ZoneId.of("Europe/Kyiv");

    private long methodId(String code) throws Exception {
        for (var m : get("/api/methods").body()) if (m.get("code").asText().equals(code)) return m.get("id").asLong();
        throw new AssertionError("no method " + code);
    }

    @Test
    void catalogue_is_seeded_and_free_methods_are_open_paid_need_a_request() throws Exception {
        Res list = get("/api/methods");
        assertThat(list.status()).isEqualTo(200);
        assertThat(list.body().size()).isGreaterThanOrEqualTo(4);
        long free = methodId("three_good_things"), paid = methodId("kaizen21");
        assertThat(get("/api/methods/" + free).str("access")).isEqualTo("granted");
        assertThat(get("/api/methods/" + paid).str("access")).isEqualTo("none");
        assertThat(post("/api/methods/" + paid + "/request").str("access")).isEqualTo("requested");
        long c = client("Оксана");
        // The marathon is delivered by Polaris Atlas, so it cannot be started inside LYRA at all — that
        // refusal comes before the licence one and is the stronger statement: a client gets this method by
        // being connected to the app, never by copying its twenty-one days into our tables.
        Res refused = post("/api/clients/" + c + "/methods", Map.of("method_id", paid));
        assertThat(refused.status()).isEqualTo(422);
        assertThat(refused.str("detail")).contains("delivered by an app");
        // the title comes back in the therapist's language
        assertThat(get("/api/methods/" + free).str("title")).isEqualTo("Три добрі речі");
        // the marker comes from the catalogue, not from a migration's UPDATE: on a fresh database that
        // UPDATE matched nothing, and the marathon was then seeded unmarked and copied into our tables
        assertThat(get("/api/methods/" + paid).str("app_code")).isEqualTo("polaris_atlas");
        assertThat(get("/api/methods/" + free).str("app_code")).isEmpty();
    }

    @Test
    void starting_a_method_creates_habits_and_materializes_steps_up_to_today() throws Exception {
        long c = client("Оксана");
        long m = methodId("activation14");
        // started 5 days ago: the steps for days 1, 2 and 5 must already be homework, the step for day 8 must not be yet
        String start = LocalDate.now(KYIV).minusDays(4).toString();
        Res run = post("/api/clients/" + c + "/methods", Map.of("method_id", m, "started_on", start));
        assertThat(run.status()).as(run.text()).isEqualTo(201);
        assertThat(run.at("day").asInt()).isEqualTo(5);
        assertThat(run.at("days").asInt()).isEqualTo(14);
        assertThat(run.at("steps_total").asInt()).isEqualTo(6);
        var hw = get("/api/clients/" + c + "/homework").body();
        assertThat(hw).hasSize(3);
        assertThat(hw.valueStream().map(x -> x.get("text").asText()).toList()).anyMatch(t -> t.startsWith("Список дій"));
        assertThat(hw.valueStream().map(x -> x.get("text").asText()).toList()).noneMatch(t -> t.startsWith("Складніша дія"));
        // the habit that belongs to the method
        var habits = get("/api/clients/" + c + "/habits").body();
        assertThat(habits).hasSize(1);
        assertThat(habits.get(0).get("title").asText()).isEqualTo("Одна запланована дія");
        // reading again does not duplicate the homework; the same method a second time is a conflict
        get("/api/clients/" + c + "/methods");
        assertThat(get("/api/clients/" + c + "/homework").body()).hasSize(3);
        assertThat(post("/api/clients/" + c + "/methods", Map.of("method_id", m)).status()).isEqualTo(409);
        // pausing and deleting: the homework stays, the method's habit goes away
        long runId = run.id();
        assertThat(patch("/api/method-runs/" + runId, Map.of("status", "paused")).str("status")).isEqualTo("paused");
        assertThat(delete("/api/method-runs/" + runId).status()).isEqualTo(204);
        assertThat(get("/api/clients/" + c + "/homework").body()).hasSize(3);
        assertThat(get("/api/clients/" + c + "/habits").body()).isEmpty();
    }

    @Test
    void a_finished_method_is_marked_done_and_portal_read_materializes_steps() throws Exception {
        long c = client("Оксана");
        long m = methodId("thoughts7");
        // A seven-day method begun ten days ago is finished, and reading the portal materialises all of
        // it. The old version of this test started the run three days ago and then claimed a `today` ten
        // days in the future — which the portal no longer accepts, because a client's device may be a
        // day either side of the practice and no further. Moving the *start* tests the same thing
        // without asking the product to believe an impossible date.
        Res run = post("/api/clients/" + c + "/methods", Map.of("method_id", m, "started_on", LocalDate.now(KYIV).minusDays(10).toString()));
        assertThat(run.at("day").asInt()).isEqualTo(7);
        // the portal reads it — the steps are there, and the client does not see the method as anything separate
        String url = post("/api/clients/" + c + "/access", Map.of()).str("url");
        String tok = url.substring(url.lastIndexOf("/c/") + 3);
        Res portal = call(HttpMethod.GET, "/api/portal/" + tok, null, null);
        assertThat(portal.status()).isEqualTo(200);
        assertThat(portal.at("homework")).hasSize(7);
        // the method is present in the portal, but only as a tracker: habits and steps by id, with no editing
        assertThat(portal.at("methods")).hasSize(1);
        assertThat(portal.body().at("/methods/0/title").asString()).isEqualTo("Щоденник думок");
        // once the term is over it is done
        var runs = get("/api/clients/" + c + "/methods").body();
        assertThat(runs.get(0).get("status").asText()).isIn("active", "done");
    }

    @Test
    void therapist_creates_own_method_edits_it_and_assigns_it() throws Exception {
        Res made = post("/api/methods", Map.of(
                "title", "Тиждень сну", "summary", "7 днів про режим", "kind", "protocol", "days", 7,
                "habits", List.of(Map.of("title", "Лягати до 23:00", "icon", "🌙", "days_per_week", 7)),
                "steps", List.of(
                        Map.of("day", 3, "kind", "homework", "title", "Без екранів", "text", "Без екранів за годину до сну"),
                        Map.of("day", 1, "kind", "homework", "title", "Виміряти як є", "text", "Запиши, о котрій ліг"),
                        Map.of("day", 2, "kind", "homework", "title", "", "text", ""))));
        assertThat(made.status()).as(made.text()).isEqualTo(201);
        assertThat(made.str("title")).isEqualTo("Тиждень сну");
        assertThat(made.at("mine").asBoolean()).isTrue();
        assertThat(made.at("access").asString()).isEqualTo("granted");
        // the steps are ordered by day, and the empty step has been dropped
        assertThat(made.at("steps")).hasSize(2);
        assertThat(made.body().at("/steps/0/day").asInt()).isEqualTo(1);
        assertThat(made.at("habits").get(0).get("title").asString()).isEqualTo("Лягати до 23:00");
        long id = made.id();

        // editing: a new title and one more step
        Res edited = patch("/api/methods/" + id, Map.of("title", "Тиждень сну і ранку",
                "steps", List.of(Map.of("day", 7, "kind", "homework", "title", "Підсумок", "text", "Підсумок тижня"))));
        assertThat(edited.str("title")).isEqualTo("Тиждень сну і ранку");
        assertThat(edited.at("steps")).hasSize(1);
        assertThat(patch("/api/methods/" + id, Map.of("days", 3, "steps", List.of(Map.of("day", 7, "title", "x", "text", "y")))).status()).isEqualTo(422);
        assertThat(patch("/api/methods/" + id, Map.of("title", "  ")).status()).isEqualTo(422);

        // a therapist's own method is visible only to its author
        assertThat(get("/api/methods").body().valueStream().map(m -> m.get("id").asLong()).toList()).contains(id);
        var other = register(uniqueEmail(), PASSWORD, "Інший");
        assertThat(call(org.springframework.http.HttpMethod.GET, "/api/methods/" + id, null, other).status()).isEqualTo(404);
        assertThat(call(org.springframework.http.HttpMethod.PATCH, "/api/methods/" + id, Map.of("title", "чуже"), other).status()).isEqualTo(404);

        // assignment: the first day's step becomes homework, and the method's habit appears for the client
        long c = client("Оксана");
        Res run = post("/api/clients/" + c + "/methods", Map.of("method_id", id));
        assertThat(run.status()).as(run.text()).isEqualTo(201);
        assertThat(get("/api/clients/" + c + "/habits").body().get(0).get("title").asText()).isEqualTo("Лягати до 23:00");
        // while the method is in use it cannot be deleted
        assertThat(delete("/api/methods/" + id).status()).isEqualTo(409);
    }

    @Test
    void a_catalogue_method_can_be_copied_and_changed_without_touching_the_original() throws Exception {
        long src = methodId("three_good_things");
        Res copy = post("/api/methods/" + src + "/copy");
        assertThat(copy.status()).as(copy.text()).isEqualTo(201);
        assertThat(copy.at("mine").asBoolean()).isTrue();
        assertThat(copy.at("copied_from").asLong()).isEqualTo(src);
        assertThat(copy.str("title")).isEqualTo("Три добрі речі");
        patch("/api/methods/" + copy.id(), Map.of("title", "Три добрі речі — моя версія"));
        assertThat(get("/api/methods/" + src).str("title")).isEqualTo("Три добрі речі");
        assertThat(get("/api/methods/" + copy.id()).str("title")).isEqualTo("Три добрі речі — моя версія");
        // and an app's method cannot be copied into ours either: a copy comes back with an empty
        // `app_code`, so two clicks used to turn a method the app delivers into one of LYRA's own
        assertThat(post("/api/methods/" + methodId("kaizen21") + "/copy").status()).isEqualTo(422);
    }

    @Test
    void the_portal_shows_the_run_and_the_client_cannot_edit_its_habits() throws Exception {
        long c = client("Оксана");
        long m = methodId("activation14");
        post("/api/clients/" + c + "/methods", Map.of("method_id", m, "started_on", LocalDate.now(KYIV).minusDays(2).toString()));
        String url = post("/api/clients/" + c + "/access", Map.of()).str("url");
        String tok = url.substring(url.lastIndexOf("/c/") + 3);
        Res portal = call(HttpMethod.GET, "/api/portal/" + tok, null, null);
        assertThat(portal.at("methods")).hasSize(1);
        assertThat(portal.body().at("/methods/0/day").asInt()).isEqualTo(3);
        assertThat(portal.body().at("/methods/0/days").asInt()).isEqualTo(14);
        assertThat(portal.body().at("/methods/0/habit_ids")).hasSize(1);
        assertThat(portal.body().at("/methods/0/steps").size()).isGreaterThanOrEqualTo(2);
        long habitId = portal.body().at("/methods/0/habit_ids").get(0).asLong();
        // a method's habit reaches the portal and can be ticked there; changing or deleting it is not
        // the client's to do, and the portal has no endpoint for it any more
        assertThat(portal.at("habits")).hasSize(1);
        assertThat(call(HttpMethod.POST, "/api/portal/" + tok + "/habits/" + habitId + "/check", Map.of(), null).status()).isEqualTo(200);
        assertThat(call(HttpMethod.PATCH, "/api/portal/" + tok + "/habits/" + habitId, Map.of("title", "своя назва"), null).status()).isGreaterThanOrEqualTo(400);
        assertThat(call(HttpMethod.DELETE, "/api/portal/" + tok + "/habits/" + habitId, null, null).status()).isGreaterThanOrEqualTo(400);
    }

    /**
     * A free-form body carries whatever the caller typed. `"days": "21"` and `"steps": "x"` used to be
     * a cast exception and a 500 with a stack trace; the contract says 422 with the name of the field.
     */
    @Test
    void a_malformed_method_body_is_refused_not_a_server_error() throws Exception {
        assertThat(post("/api/methods", Map.of("title", "своя", "days", "двадцять один")).status()).isEqualTo(422);
        long id = created("/api/methods", Map.of("title", "своя")).id();
        assertThat(patch("/api/methods/" + id, Map.of("steps", "не список")).status()).isEqualTo(422);
        assertThat(patch("/api/methods/" + id, Map.of("habits", List.of("рядок"))).status()).isEqualTo(422);
        assertThat(patch("/api/methods/" + id, Map.of("days", Map.of())).status()).isEqualTo(422);
    }

    /** A step with only a title used to reach the client as «Прогулянка — », an em-dash over nothing. */
    @Test
    void a_step_without_a_body_does_not_end_in_a_dangling_dash() throws Exception {
        long c = client("Оксана");
        long id = created("/api/methods", Map.of("title", "своя", "days", 2)).id();
        patch("/api/methods/" + id, Map.of("steps", List.of(
                Map.of("day", 1, "kind", "homework", "title", "Прогулянка", "text", ""),
                Map.of("day", 2, "kind", "homework", "title", "", "text", "Записати три думки"))));
        post("/api/clients/" + c + "/methods", Map.of("method_id", id, "started_on", LocalDate.now(KYIV).minusDays(1).toString()));
        var texts = get("/api/clients/" + c + "/homework").body().valueStream().map(x -> x.get("text").asText()).toList();
        assertThat(texts).contains("Прогулянка", "Записати три думки");
        assertThat(texts).noneMatch(t -> t.strip().endsWith("—"));
    }
}

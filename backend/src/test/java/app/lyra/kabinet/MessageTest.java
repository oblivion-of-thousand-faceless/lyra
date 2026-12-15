package app.lyra.kabinet;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Messages: the conversation, unread counts, the inbox, the portal; someone else's client gives a 404. */
class MessageTest extends IntegrationTest {
    private String link(long clientId) throws Exception {
        String url = post("/api/clients/" + clientId + "/access", Map.of()).str("url");
        return url.substring(url.lastIndexOf("/c/") + 3);
    }

    @Test
    void therapist_and_client_exchange_messages_and_unread_counts_follow_reading() throws Exception {
        long c = client("Оксана");
        client("Тихий");
        String tok = link(c);
        Res sent = post("/api/clients/" + c + "/messages", Map.of("body", "Як минув тиждень?"));
        assertThat(sent.status()).as(sent.text()).isEqualTo(201);
        assertThat(sent.str("sender")).isEqualTo("therapist");
        assertThat(post("/api/clients/" + c + "/messages", Map.of("body", "   ")).status()).isEqualTo(422);

        // the client sees the unread count, reads the message so the count drops, and replies
        Res portal = call(HttpMethod.GET, "/api/portal/" + tok, null, null);
        assertThat(portal.at("messages_unread").asInt()).isEqualTo(1);
        assertThat(portal.str("reply_hours")).isEqualTo("09:00–19:00");
        Res thread = call(HttpMethod.GET, "/api/portal/" + tok + "/messages", null, null);
        assertThat(thread.body()).hasSize(1);
        assertThat(call(HttpMethod.GET, "/api/portal/" + tok, null, null).at("messages_unread").asInt()).isZero();
        assertThat(call(HttpMethod.POST, "/api/portal/" + tok + "/messages", Map.of("body", "Важко, але тримаюсь"), null).status()).isEqualTo(201);

        // therapist: the unread count shows on the home screen and in the inbox, and drops to zero once the conversation is opened
        assertThat(get("/api/today").at("unread_messages").asInt()).isEqualTo(1);
        var inbox = get("/api/messages").body();
        assertThat(inbox).hasSize(2);
        assertThat(inbox.get(0).get("client_name").asText()).isEqualTo("Оксана");
        assertThat(inbox.get(0).get("unread").asInt()).isEqualTo(1);
        assertThat(inbox.get(0).at("/last/body").asText()).isEqualTo("Важко, але тримаюсь");
        assertThat(inbox.get(1).get("last").isNull()).isTrue();
        var t = get("/api/clients/" + c + "/messages").body();
        assertThat(t).hasSize(2);
        assertThat(t.get(1).get("read_at").isNull()).isFalse();
        assertThat(get("/api/today").at("unread_messages").asInt()).isZero();
        // only what is new after a known id
        long lastId = t.get(1).get("id").asLong();
        assertThat(get("/api/clients/" + c + "/messages?after=" + lastId).body()).isEmpty();
    }

    /**
     * The conversation is the one portal write that had no ceiling: its three paths resolved the token
     * themselves instead of going through `PortalThrottle`, so anyone still holding an old link could
     * insert rows until the disk filled, each one lighting the therapist's inbox.
     */
    @Test
    void the_portal_conversation_is_bounded_like_every_other_portal_write() throws Exception {
        long c = client("Оксана");
        String tok = link(c);
        int last = 201;
        for (int i = 0; i < 130 && last == 201; i++) {
            last = call(HttpMethod.POST, "/api/portal/" + tok + "/messages", Map.of("body", "x" + i), null).status();
        }
        assertThat(last).isEqualTo(429);
    }

    @Test
    void messages_of_another_therapist_are_not_found() throws Exception {
        long c = client("Оксана");
        post("/api/clients/" + c + "/messages", Map.of("body", "привіт"));
        var other = register(uniqueEmail(), PASSWORD, "Інший");
        assertThat(call(HttpMethod.GET, "/api/clients/" + c + "/messages", null, other).status()).isEqualTo(404);
        assertThat(call(HttpMethod.POST, "/api/clients/" + c + "/messages", Map.of("body", "x"), other).status()).isEqualTo(404);
    }
}

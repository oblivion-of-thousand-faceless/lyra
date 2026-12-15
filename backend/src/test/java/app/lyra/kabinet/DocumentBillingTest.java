package app.lyra.kabinet;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DocumentBillingTest extends IntegrationTest {
    /** The practice plans and counts by this calendar; the JVM's disagrees for an hour or two each night. */
    private static final java.time.ZoneId KYIV = java.time.ZoneId.of("Europe/Kyiv");
    @org.springframework.beans.factory.annotation.Autowired app.lyra.kabinet.document.DocumentRepository documentRepo;
    @org.springframework.beans.factory.annotation.Autowired app.lyra.kabinet.document.StorageService storage;

    /** The "Delete client" button removes more than the rows (the database cascades) — it also removes the files from disk. */
    @Test
    void deleting_client_removes_files_from_disk() throws Exception {
        long c = client("A");
        assertThat(upload(c, "план.pdf", "application/pdf", "%PDF-1.4 demo".getBytes(), false).status()).isEqualTo(201);
        var path = storage.path(documentRepo.findAllByClientId(c).getFirst().getStorageKey());
        assertThat(java.nio.file.Files.exists(path)).isTrue();
        assertThat(call(org.springframework.http.HttpMethod.DELETE, "/api/clients/" + c, null, session).status()).isEqualTo(204);
        assertThat(documentRepo.findAllByClientId(c)).isEmpty();
        assertThat(java.nio.file.Files.exists(path)).isFalse();
    }

    private Res upload(long clientId, String name, String mime, byte[] bytes, boolean shared) throws Exception {
        var file = new MockMultipartFile("file", name, mime, bytes);
        var res = mvc.perform(MockMvcRequestBuilders.multipart("/api/clients/" + clientId + "/documents").file(file)
                .param("shared", String.valueOf(shared)).session(session)
                .cookie(new Cookie("XSRF-TOKEN", xsrf)).header("X-XSRF-TOKEN", xsrf)).andReturn().getResponse();
        String text = res.getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        return new Res(res.getStatus(), text.isBlank() ? null : json.readTree(text), text);
    }

    @Test
    void upload_download_share_and_portal_visibility() throws Exception {
        long c = client("A");
        Res d = upload(c, "план.pdf", "application/pdf", "%PDF-1.4 demo".getBytes(), false);
        assertThat(d.status()).as(d.text()).isEqualTo(201);
        assertThat(d.str("filename")).isEqualTo("план.pdf");
        assertThat(upload(c, "evil.exe", "application/x-msdownload", new byte[]{1}, false).status()).isEqualTo(422);
        // and the same file wearing an allowed type: the multipart header is whatever the caller wrote
        // in it, so the bytes have to agree with it before anything is stored under that name
        assertThat(upload(c, "evil.pdf", "application/pdf", new byte[]{0x4d, 0x5a, 0x00, 0x01}, false).status()).isEqualTo(422);

        var dl = mvc.perform(MockMvcRequestBuilders.get("/api/documents/" + d.id() + "/download").session(session)).andReturn().getResponse();
        assertThat(dl.getStatus()).isEqualTo(200);
        assertThat(dl.getContentAsString()).isEqualTo("%PDF-1.4 demo");
        assertThat(dl.getHeader("Content-Disposition")).contains("filename*=UTF-8''");

        String url = post("/api/clients/" + c + "/access", Map.of()).str("url");
        String token = url.substring(url.lastIndexOf("/c/") + 3);
        assertThat(call(HttpMethod.GET, "/api/portal/" + token, null, null).at("documents")).isEmpty();
        assertThat(mvc.perform(MockMvcRequestBuilders.get("/api/portal/" + token + "/documents/" + d.id())).andReturn().getResponse().getStatus()).isEqualTo(404);
        patch("/api/documents/" + d.id(), Map.of("shared_with_client", true));
        assertThat(call(HttpMethod.GET, "/api/portal/" + token, null, null).at("documents")).hasSize(1);
        assertThat(mvc.perform(MockMvcRequestBuilders.get("/api/portal/" + token + "/documents/" + d.id())).andReturn().getResponse().getStatus()).isEqualTo(200);

        assertThat(delete("/api/documents/" + d.id()).status()).isEqualTo(204);
        assertThat(get("/api/clients/" + c + "/documents").body()).isEmpty();
    }

    @Test
    void payment_closes_session_and_summary_counts() throws Exception {
        long c = created("/api/clients", Map.of("name", "A", "fee_default", 1500)).id();
        long s1 = session(c, Map.of("held_on", LocalDate.now(KYIV).toString()));
        long s2 = session(c, Map.of("held_on", LocalDate.now(KYIV).minusDays(7).toString()));
        assertThat(get("/api/sessions/" + s1).at("fee").decimalValue().intValue()).isEqualTo(1500);

        Res sum0 = get("/api/billing/summary");
        assertThat(sum0.at("outstanding").decimalValue().intValue()).isEqualTo(3000);
        assertThat(sum0.at("unpaid_sessions")).hasSize(2);

        Res p = created("/api/clients/" + c + "/payments", Map.of("amount", 1500, "method", "card", "session_id", s1, "paid_on", LocalDate.now(KYIV).toString()));
        assertThat(p.str("currency")).isEqualTo("UAH");
        assertThat(get("/api/sessions/" + s1).str("paid_at")).isNotNull();
        Res sum = get("/api/billing/summary");
        assertThat(sum.at("received").decimalValue().intValue()).isEqualTo(1500);
        assertThat(sum.at("outstanding").decimalValue().intValue()).isEqualTo(1500);
        assertThat(sum.at("unpaid_sessions").get(0).get("session_id").asLong()).isEqualTo(s2);

        assertThat(post("/api/clients/" + c + "/payments", Map.of("amount", -5)).status()).isEqualTo(422);
        assertThat(post("/api/clients/" + c + "/payments", Map.of("amount", 1, "method", "crypto")).status()).isEqualTo(422);
        assertThat(delete("/api/payments/" + p.id()).status()).isEqualTo(204);
        assertThat(get("/api/sessions/" + s1).at("paid_at").isNull()).isTrue();
    }

    /**
     * Money in two currencies is not one number. `received` and `outstanding` are the practice's own
     * currency, named in the payload; a client billed in euros shows up in `by_currency` instead of
     * being quietly added to the hryvnia total. And a month that does not parse is 422, not a 500.
     */
    @Test
    void the_summary_never_adds_two_currencies_into_one_figure() throws Exception {
        long uah = created("/api/clients", Map.of("name", "UAH", "fee_default", 1000)).id();
        long eur = created("/api/clients", Map.of("name", "EUR", "fee_default", 100, "currency", "EUR")).id();
        session(uah, Map.of("held_on", LocalDate.now(KYIV).toString()));
        session(eur, Map.of("held_on", LocalDate.now(KYIV).toString()));
        created("/api/clients/" + eur + "/payments", Map.of("amount", 100, "method", "card", "paid_on", LocalDate.now(KYIV).toString()));

        Res sum = get("/api/billing/summary");
        assertThat(sum.str("currency")).isEqualTo("UAH");
        assertThat(sum.at("received").decimalValue().intValue()).isZero();          // the euro payment is not hryvnia
        assertThat(sum.at("outstanding").decimalValue().intValue()).isEqualTo(1000);
        var byCurrency = sum.at("by_currency");
        assertThat(byCurrency).hasSize(2);
        assertThat(byCurrency.valueStream().map(x -> x.get("currency").asText()).toList()).contains("UAH", "EUR");

        assertThat(get("/api/billing/summary?month=не-місяць").status()).isEqualTo(422);
    }
}

package app.lyra.kabinet;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration tests against a real Postgres (Testcontainers). Every test
 * registers its own therapist: the data is isolated by multi-tenancy rather than
 * by wiping the database — which incidentally exercises that isolation too.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ActiveProfiles("test")
public abstract class IntegrationTest {
    protected static final String PASSWORD = "correct-horse-battery";
    private static final AtomicInteger SEQ = new AtomicInteger();

    @Autowired protected MockMvc mvc;
    @Autowired protected ObjectMapper json;

    protected MockHttpSession session;
    protected String email;
    /** The real CSRF flow: the XSRF-TOKEN cookie from the first GET → the X-XSRF-TOKEN header. */
    protected String xsrf;

    public record Res(int status, JsonNode body, String text) {
        public JsonNode at(String field) { return body.get(field); }
        public long id() { return body.get("id").asLong(); }
        public String str(String field) { JsonNode n = body.get(field); return n == null || n.isNull() ? null : n.asString(); }
    }

    @org.springframework.beans.factory.annotation.Autowired
    protected app.lyra.kabinet.access.PortalThrottle throttle;

    @BeforeEach
    void signUp() throws Exception {
        // every test is a different person as far as the product is concerned, but they all arrive
        // from one address, so the portal's hourly brake would otherwise be shared between them
        throttle.reset();
        xsrf = fetchCsrf();
        email = uniqueEmail();
        session = register(email, PASSWORD, "Терапевт");
    }

    protected String fetchCsrf() throws Exception {
        var res = mvc.perform(MockMvcRequestBuilders.get("/api/auth/csrf")).andReturn().getResponse();
        String setCookie = res.getHeaders("Set-Cookie").stream().filter(h -> h.startsWith("XSRF-TOKEN=")).findFirst()
                .orElseThrow(() -> new AssertionError("no XSRF-TOKEN cookie: " + res.getHeaders("Set-Cookie")));
        return setCookie.substring("XSRF-TOKEN=".length(), setCookie.indexOf(';'));
    }

    protected static String uniqueEmail() {
        return "t" + SEQ.incrementAndGet() + "-" + System.nanoTime() + "@example.com";
    }

    protected MockHttpSession register(String email, String password, String name) throws Exception {
        var s = new MockHttpSession();
        Res r = call(HttpMethod.POST, "/api/auth/register",
                Map.of("email", email, "password", password, "name", name), s);
        assertThat(r.status()).as(r.text()).isEqualTo(201);
        return s;
    }

    protected Res call(HttpMethod method, String path, Object body, MockHttpSession s) throws Exception {
        MockHttpServletRequestBuilder req = MockMvcRequestBuilders.request(method, path)
                .cookie(new Cookie("XSRF-TOKEN", xsrf)).header("X-XSRF-TOKEN", xsrf);
        if (s != null) req.session(s);
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        MockHttpServletResponse res = mvc.perform(req).andReturn().getResponse();
        String text = res.getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        JsonNode node = null;
        if (!text.isBlank() && res.getContentType() != null && res.getContentType().contains("json")) {
            node = json.readTree(text);
        }
        return new Res(res.getStatus(), node, text);
    }

    protected Res get(String path) throws Exception { return call(HttpMethod.GET, path, null, session); }
    protected Res post(String path, Object body) throws Exception { return call(HttpMethod.POST, path, body, session); }
    protected Res post(String path) throws Exception { return call(HttpMethod.POST, path, null, session); }
    protected Res put(String path, Object body) throws Exception { return call(HttpMethod.PUT, path, body, session); }
    protected Res patch(String path, Object body) throws Exception { return call(HttpMethod.PATCH, path, body, session); }
    protected Res delete(String path) throws Exception { return call(HttpMethod.DELETE, path, null, session); }

    protected Res created(String path, Object body) throws Exception {
        Res r = post(path, body);
        assertThat(r.status()).as(r.text()).isEqualTo(201);
        return r;
    }

    protected long client(String name) throws Exception {
        return created("/api/clients", Map.of("name", name)).id();
    }

    protected long session(long clientId, Map<String, Object> body) throws Exception {
        return created("/api/clients/" + clientId + "/sessions", body == null ? Map.of() : body).id();
    }

    /** Map.of forbids null values — hence a separate helper for bodies that contain nulls. */
    protected static Map<String, Object> obj(Object... kv) {
        var m = new java.util.LinkedHashMap<String, Object>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }
}

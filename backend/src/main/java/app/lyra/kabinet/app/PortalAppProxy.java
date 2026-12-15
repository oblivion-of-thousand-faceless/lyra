package app.lyra.kabinet.app;

import app.lyra.kabinet.access.AccessService;
import app.lyra.kabinet.common.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.time.Instant;

/**
 * A companion app, served through LYRA's own origin.
 *
 * The client opens the app as a tab of their portal, not as another website: the frame points at
 * /api/portal/{token}/app/{code}/… and this proxy passes it on to the app. That is what every host
 * platform does (Shopify, Teams, Forge, Canvas), and it buys two things — the browser never sees the
 * space token, because we add it here as a header; and the page keeps LYRA's own content security policy
 * instead of having to open a hole for another origin. It does *not* carry the app's session cookie
 * across, in either direction: nothing needs it, because the signed claim below is the whole credential.
 * That is worth stating, because this comment used to claim the cookie as the main win.
 */
@RestController
@RequestMapping("/api/portal/{token}/app/{code}")
public class PortalAppProxy {
    private final AccessService access;
    private final AppsService apps;
    private final ClientAppRepository links;
    private final AppForwarder forwarder;
    private final app.lyra.kabinet.access.PortalThrottle throttle;

    public PortalAppProxy(AccessService access, AppsService apps, ClientAppRepository links,
                          AppForwarder forwarder, app.lyra.kabinet.access.PortalThrottle throttle) {
        this.access = access; this.apps = apps; this.links = links;
        this.forwarder = forwarder; this.throttle = throttle;
    }

    @RequestMapping("/**")
    ResponseEntity<byte[]> proxy(@PathVariable String token, @PathVariable String code,
                                 HttpServletRequest request) throws IOException {
        var a = access.resolve(token).orElseThrow(() -> ApiException.notFound("link"));
        // Bounded like every other path a magic link can reach — and this one is the widest of them: any
        // verb, any body, forwarded to the app under a full-authority claim, each call holding a request
        // thread for up to fifteen seconds. The sweep that bounded the conversation missed it, because it
        // looked for `resolve(token, kind)` and this file resolves the token itself.
        throttle.check("GET".equals(request.getMethod()) ? "app" : "app_write", a.getClientId());
        var app = apps.app(code).filter(AppProperties -> AppProperties.ready()).orElseThrow(() -> ApiException.notFound("app"));
        // Also during the grace days. The portal keeps the tab and the banner that says the space is
        // the client's for three more days — and this proxy answered 404 from the moment access was
        // revoked, so at exactly the moment therapy ended the person was promised their programme and
        // shown a frame that never loaded.
        // The live connection; failing that, whatever is still theirs — a space they kept (for good: a
        // person reaches an app through LYRA whether or not a therapist stands behind them) or one inside
        // the days they were given. The proxy used to answer 404 from the moment access was revoked, so at
        // exactly the moment therapy ended the person was promised their programme and shown a frame
        // that never loaded.
        // (the same order as the portal's own list: `AppsService.rank`)
        var link = links.findByClientIdAndAppCodeAndRevokedAtIsNull(a.getClientId(), code)
                .or(() -> links.findFirstByClientIdAndAppCodeAndRevokedAtIsNotNullOrderByCreatedAtDesc(a.getClientId(), code)
                        .filter(l -> l.getKeptAt() == null && apps.stillTheirs(l)))
                .or(() -> links.findFirstByClientIdAndAppCodeAndKeptAtIsNotNullOrderByKeptAtDesc(a.getClientId(), code))
                .orElseThrow(() -> ApiException.notFound("app"));

        // Read after the token and the ceiling, and never more than the cap.
        //
        // As a `@RequestBody byte[]` this was resolved by Spring *before* the method ran, so a gigabyte
        // of JSON was copied into the heap and only then answered 413 — and an invalid token cost exactly
        // the same. Nothing else bounds it: `spring.servlet.multipart.max-request-size` covers form
        // uploads, and Tomcat's `maxPostSize` covers `x-www-form-urlencoded`.
        byte[] body = AppForwarder.readBounded(request);

        // the path inside the app, and the prefix a redirect comes back through
        String raw = AppForwarder.after(request.getRequestURI(), "/app/");
        var answer = forwarder.forward(app, link.getSpace(), raw, "/api/portal/" + token + "/app/" + code + "/", request, body);
        // the app's own «keep» call went through: from now on the space is the client's
        // — and only of a space whose access is closed: while the work is going on there is nothing to keep
        if (link.getRevokedAt() != null && link.getKeptAt() == null && "POST".equals(request.getMethod())
                && answer.getStatusCode().is2xxSuccessful()
                && AppForwarder.decodePath(raw).equals(apps.keepPath(app))) {
            apps.noteKept(link);
        }
        return answer;
    }
}

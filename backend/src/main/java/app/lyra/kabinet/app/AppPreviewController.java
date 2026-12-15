package app.lyra.kabinet.app;

import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.therapist.CurrentTherapist;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpSessionBindingEvent;
import jakarta.servlet.http.HttpSessionBindingListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.Map;

/**
 * What the client will see — before a therapist gives it to them.
 *
 * A therapist deciding whether to connect an app had one sentence of description and nothing else:
 * no screens, no idea what the first day looks like, no way to open it themselves. They were
 * prescribing a twenty-one-day behavioural intervention to somebody in therapy, blind. Every
 * marketplace that handles anything consequential shows the practitioner the thing before they hand
 * it over, and here the machinery to do it already existed — the app makes spaces, and LYRA already
 * knows how to serve one through its own origin.
 *
 * <p>So the preview is a real space with a lived-in past in it, created for the therapist and not for
 * any client, and served through the same forwarder the portal uses — the same block list, the same
 * five-minute claim, the same refusal to hand the service API through. It is identified by the
 * therapist's own session, which is also its life.
 *
 * <p>And it is cleaned up three times over, because the first version relied on a sweep that does not
 * exist. Closing the dialog revokes it. The session ending revokes it — through a binding listener,
 * because a closed tab, a crashed browser and a host restart all skip the close. And the app marks
 * such a space as a demonstration when it is created and collects it after two days on its own,
 * which is the only one of the three that survives this process dying.
 */
@RestController
@RequestMapping("/api/apps/{code}/preview")
public class AppPreviewController {
    private static final Logger log = LoggerFactory.getLogger(AppPreviewController.class);
    /** Enough history for every screen to have something on it, and less than a programme's length. */
    private static final int DAYS = 18;

    private final AppsService apps;
    private final AppForwarder forwarder;
    private final CurrentTherapist current;

    public AppPreviewController(AppsService apps, AppForwarder forwarder, CurrentTherapist current) {
        this.apps = apps;
        this.forwarder = forwarder;
        this.current = current;
    }

    private static String key(String code) {
        return "app.preview." + code;
    }

    /**
     * A preview space that closes itself when the session holding it goes away.
     *
     * The servlet container calls `valueUnbound` on expiry, on invalidation and on removal — which
     * covers the closed tab, the crashed browser and the sign-out that the dialog's own cleanup does
     * not. It cannot cover this process dying; that is what the app's own two-day sweep is for.
     */
    private record Preview(String code, String space, AppsService apps) implements HttpSessionBindingListener {
        @Override public void valueUnbound(HttpSessionBindingEvent event) {
            apps.app(code).filter(x -> x.ready()).ifPresent(a -> {
                try { apps.revokeSpace(a, space); }
                catch (Exception e) { LoggerFactory.getLogger(Preview.class).warn("preview {} not closed: {}", space, e.toString()); }
            });
        }
    }

    /** Opens a preview space, or hands back the one this session already has. */
    @PostMapping
    Map<String, Object> open(@PathVariable String code, HttpSession session) {
        var a = apps.app(code).filter(x -> x.ready()).orElseThrow(() -> ApiException.notFound("app"));
        if (session.getAttribute(key(code)) != null) return Map.of("ready", true);

        // labelled so that whoever looks at the app's registry can tell a demonstration from a person
        var space = apps.preview(a, "Перегляд · " + current.get().getName(), DAYS);
        session.setAttribute(key(code), new Preview(code, space, apps));
        return Map.of("ready", true);
    }

    /** Closes it. Removing the attribute is what revokes the space — see `Preview`. */
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void close(@PathVariable String code, HttpSession session) {
        session.removeAttribute(key(code));
    }

    /**
     * The app itself, through our own origin — to be looked at, not operated.
     *
     * Reading only, and the refusal is the point rather than a shortcut. The portal's door is exempt
     * from CSRF because a magic link carries no session to forge against; this one is a therapist's
     * signed-in session, so exempting it would be opening a hole in a wall for a demonstration. A
     * therapist wants to see what a client will see, and seeing it needs no verb but GET.
     *
     * No throttle either, for the same reason the portal has one: there the whole credential is a
     * link anybody could be holding, here it is a session that ends.
     */
    @RequestMapping("/view/**")
    ResponseEntity<byte[]> view(@PathVariable String code, HttpSession session,
                                HttpServletRequest request) throws IOException {
        var a = apps.app(code).filter(x -> x.ready()).orElseThrow(() -> ApiException.notFound("app"));
        var open = (Preview) session.getAttribute(key(code));
        if (open == null) throw ApiException.notFound("preview");
        String space = open.space();
        if (!"GET".equals(request.getMethod()) && !"HEAD".equals(request.getMethod())) {
            throw new ApiException(HttpStatus.METHOD_NOT_ALLOWED, "a preview is read-only");
        }
        String raw = AppForwarder.after(request.getRequestURI(), "/preview/");
        return forwarder.forward(a, space, raw, "/api/apps/" + code + "/preview/view/", request, null);
    }
}

package app.lyra.kabinet.message;

import app.lyra.kabinet.access.AccessService;
import app.lyra.kabinet.access.ClientAccess;
import app.lyra.kabinet.access.PortalThrottle;
import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.message.MessageService.MessageOut;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

/** The conversation from the client's side: only with a portal token, like the rest of the portal. */
@RestController
@RequestMapping("/api/portal/{token}/messages")
public class PortalMessageController {
    public record SendIn(@NotBlank String body) {}

    private final AccessService access;
    private final MessageService service;
    private final MessageHub hub;
    private final PortalThrottle throttle;

    public PortalMessageController(AccessService access, MessageService service, MessageHub hub, PortalThrottle throttle) {
        this.access = access; this.service = service; this.hub = hub; this.throttle = throttle;
    }

    /**
     * A link is the whole credential here too, so the conversation is bounded like the rest of the
     * portal: these three paths lived outside {@code PortalThrottle} and were the only writes in the
     * product that anyone holding an old link could repeat without limit — every one of them lighting
     * the therapist's inbox, and the stream holding a Tomcat async request for twenty-five minutes.
     */
    private ClientAccess resolve(String token, String kind) {
        var a = access.resolve(token).orElseThrow(() -> ApiException.notFound("link"));
        throttle.check(kind, a.getClientId());
        return a;
    }

    @GetMapping
    List<MessageOut> thread(@PathVariable String token, @RequestParam(required = false) Long after) {
        var a = resolve(token, "portal");
        return service.thread(a.getClientId(), "client", after);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    MessageOut send(@PathVariable String token, @Valid @RequestBody SendIn in) {
        var a = resolve(token, "write");
        return MessageOut.of(service.send(a.getTherapistId(), a.getClientId(), "client", in.body()));
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter stream(@PathVariable String token) {
        var a = resolve(token, "read");
        return hub.subscribeClient(a.getClientId());
    }
}

package app.lyra.kabinet.message;

import app.lyra.kabinet.client.Client;
import app.lyra.kabinet.client.ClientRepository;
import app.lyra.kabinet.client.ClientService;
import app.lyra.kabinet.message.MessageService.MessageOut;
import app.lyra.kabinet.therapist.CurrentTherapist;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.*;
import java.util.stream.Collectors;

/** Messages from the therapist's side: the inbox, a conversation, sending, the live stream. */
@RestController
@RequestMapping("/api")
public class MessageController {
    public record SendIn(@NotBlank String body) {}
    public record InboxRow(Long clientId, String clientName, MessageOut last, long unread) {}

    private final MessageService service;
    private final MessageRepository repo;
    private final MessageHub hub;
    private final ClientService clients;
    private final ClientRepository clientRepo;
    private final CurrentTherapist current;

    public MessageController(MessageService service, MessageRepository repo, MessageHub hub, ClientService clients,
                             ClientRepository clientRepo, CurrentTherapist current) {
        this.service = service; this.repo = repo; this.hub = hub; this.clients = clients; this.clientRepo = clientRepo; this.current = current;
    }

    /** The inbox: one row per conversation — name, last message, unread. Active clients without a conversation are there too. */
    @GetMapping("/messages")
    @Transactional(readOnly = true)
    List<InboxRow> inbox() {
        Long tid = current.id();
        var active = clientRepo.findAllByTherapistIdAndArchivedAtIsNull(tid);
        Map<Long, Client> byId = active.stream().collect(Collectors.toMap(Client::getId, c -> c));
        var last = repo.lastPerClient(tid).stream().filter(m -> byId.containsKey(m.getClientId())).collect(Collectors.toMap(Message::getClientId, m -> m));
        var unread = service.unreadByClient(tid);
        var rows = new ArrayList<InboxRow>();
        for (Client c : active) {
            Message m = last.get(c.getId());
            // A finished client with no conversation is not a row in an inbox. Every client of the
            // practice was listed here, so one real thread sat under eight «ще без повідомлень» — one of
            // them a person whose work had ended in September. A thread that exists stays, whatever the
            // client's status: it is a conversation that happened.
            if (m == null && !"active".equals(c.getStatus())) continue;
            rows.add(new InboxRow(c.getId(), c.getName(), m == null ? null : MessageOut.of(m), unread.getOrDefault(c.getId(), 0L)));
        }
        // unread first, then by recency, and those without a conversation — at the end, by name
        rows.sort(Comparator.<InboxRow>comparingLong(r -> -r.unread())
                .thenComparing(r -> r.last() == null ? java.time.Instant.EPOCH : r.last().sentAt(), Comparator.reverseOrder())
                .thenComparing(InboxRow::clientName));
        return rows;
    }

    @GetMapping("/clients/{clientId}/messages")
    List<MessageOut> thread(@PathVariable Long clientId, @RequestParam(required = false) Long after) {
        clients.getOwned(current.id(), clientId);
        return service.thread(clientId, "therapist", after);
    }

    @PostMapping("/clients/{clientId}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    MessageOut send(@PathVariable Long clientId, @Valid @RequestBody SendIn in) {
        clients.getOwned(current.id(), clientId);
        return MessageOut.of(service.send(current.id(), clientId, "therapist", in.body()));
    }

    @GetMapping(value = "/messages/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter stream() {
        return hub.subscribeTherapist(current.id());
    }
}

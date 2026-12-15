package app.lyra.kabinet.message;

import app.lyra.kabinet.common.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** A conversation is only the text of both sides. Notes, protocols and payments never end up here. */
@Service
@Transactional
public class MessageService {
    public record MessageOut(Long id, Long clientId, String sender, String body, Instant sentAt, Instant readAt) {
        public static MessageOut of(Message m) { return new MessageOut(m.getId(), m.getClientId(), m.getSender(), m.getBody(), m.getSentAt(), m.getReadAt()); }

        /** The same message with no read receipt on it: see `thread`. */
        public MessageOut withoutReceipt() { return new MessageOut(id, clientId, sender, body, sentAt, null); }
    }

    private final MessageRepository repo;
    private final MessageHub hub;

    public MessageService(MessageRepository repo, MessageHub hub) { this.repo = repo; this.hub = hub; }

    public Message send(Long therapistId, Long clientId, String sender, String body) {
        String text = body == null ? "" : body.strip();
        if (text.isEmpty()) throw ApiException.unprocessable("body must not be blank");
        if (text.length() > 4000) throw ApiException.unprocessable("body is too long");
        var m = new Message();
        m.setTherapistId(therapistId); m.setClientId(clientId); m.setSender(sender); m.setBody(text);
        m = repo.save(m);
        // After the commit, not inside it. `SseEmitter.send` writes to a Tomcat async response in blocking
        // mode, so one subscriber whose socket is not draining held this transaction — and the pooled
        // connection with it — for as long as its TCP window stayed full: the same rule the companion app
        // and the mail queue obey. It also stopped a rollback from having already announced a message id
        // that no longer exists.
        var out = MessageOut.of(m);
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override public void afterCommit() { hub.publish(therapistId, clientId, out); }
                    });
        } else {
            hub.publish(therapistId, clientId, out);
        }
        return m;
    }

    /**
     * The conversation (the last 200, oldest to newest) and marking the other side's messages as read.
     *
     * A reader never learns when the other side read *them*. `read_at` survives only on the messages
     * the other person sent, where it is the reader's own "new from here" line; on their own messages
     * it is stripped before it leaves the server. "Read three hours ago" with no answer under it is an
     * abandonment cue between sessions, and a field that reaches the browser is a field that comes
     * back — the rule is kept at the source, not in the markup.
     */
    public List<MessageOut> thread(Long clientId, String reader, Long afterId) {
        return thread(clientId, reader, afterId, true);
    }

    /**
     * `markRead = false` for a read that is not somebody opening the conversation.
     *
     * Downloading your own copy of your data marked the whole thread read, which is both a write on a
     * read path and a person losing the badge that told them there was something new.
     */
    public List<MessageOut> thread(Long clientId, String reader, Long afterId, boolean markRead) {
        String other = "therapist".equals(reader) ? "client" : "therapist";
        if (markRead) repo.markRead(clientId, other, Instant.now());
        var rows = afterId == null ? repo.findTop200ByClientIdOrderBySentAtDescIdDesc(clientId).reversed()
                : repo.findAllByClientIdAndIdGreaterThanOrderBySentAtAscIdAsc(clientId, afterId);
        return rows.stream().map(MessageOut::of).map(m -> reader.equals(m.sender()) ? m.withoutReceipt() : m).toList();
    }

    public long unreadFromClients(Long therapistId) { return repo.countByTherapistIdAndSenderAndReadAtIsNull(therapistId, "client"); }
    public long unreadFromTherapist(Long clientId) { return repo.countByClientIdAndSenderAndReadAtIsNull(clientId, "therapist"); }

    public Map<Long, Long> unreadByClient(Long therapistId) {
        var out = new java.util.HashMap<Long, Long>();
        repo.unreadByClient(therapistId).forEach(r -> out.put((Long) r[0], (Long) r[1]));
        return out;
    }
}

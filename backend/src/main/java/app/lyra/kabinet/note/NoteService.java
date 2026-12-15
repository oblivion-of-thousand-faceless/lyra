package app.lyra.kabinet.note;

import app.lyra.kabinet.client.ClientService;
import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.note.NoteDtos.NoteIn;
import app.lyra.kabinet.session.SessionRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class NoteService {
    private final NoteRepository repo;
    private final ClientService clients;
    private final SessionRepository sessions;

    public NoteService(NoteRepository repo, ClientService clients, SessionRepository sessions) {
        this.repo = repo;
        this.clients = clients;
        this.sessions = sessions;
    }

    public Note getOwned(Long therapistId, Long noteId) {
        return repo.findByIdAndTherapistId(noteId, therapistId).orElseThrow(() -> ApiException.notFound("note"));
    }

    public List<Note> list(Long therapistId, boolean unattached, Long clientId, String q) {
        return list(therapistId, unattached, clientId, q, null);
    }

    /** kind=null means every kind; otherwise only note or memo (the notes(client_id, kind) index). */
    public List<Note> list(Long therapistId, boolean unattached, Long clientId, String q, String kind) {
        List<Note> rows;
        if (clientId != null) {
            clients.getOwned(therapistId, clientId);
            rows = kind == null
                    ? repo.findAllByTherapistIdAndClientIdOrderByCapturedAtDescIdDesc(therapistId, clientId)
                    : repo.findAllByTherapistIdAndClientIdAndKindOrderByCapturedAtDescIdDesc(therapistId, clientId, kind);
        } else if (unattached) {
            rows = kind == null
                    ? repo.findAllByTherapistIdAndClientIdIsNullOrderByCapturedAtDescIdDesc(therapistId)
                    : repo.findAllByTherapistIdAndClientIdIsNullAndKindOrderByCapturedAtDescIdDesc(therapistId, kind);
        } else {
            rows = kind == null
                    ? repo.findAllByTherapistIdOrderByCapturedAtDescIdDesc(therapistId)
                    : repo.findAllByTherapistIdAndKindOrderByCapturedAtDescIdDesc(therapistId, kind);
        }
        String needle = q == null ? "" : q.strip().toLowerCase(Locale.ROOT);
        if (!needle.isEmpty()) {
            rows = rows.stream().filter(n -> n.getText().toLowerCase(Locale.ROOT).contains(needle)).toList();
        }
        return rows;
    }

    /** Idempotent creation: the same client_uuid → the same row. */
    public Note upsert(Long therapistId, NoteIn in) {
        String uuid = in.clientUuid() == null || in.clientUuid().isBlank() ? UUID.randomUUID().toString() : in.clientUuid();
        var existing = repo.findByTherapistIdAndClientUuid(therapistId, uuid);
        if (existing.isPresent()) return existing.get();
        if (in.text() == null || in.text().isBlank()) throw ApiException.unprocessable("text must not be blank");
        if (in.clientId() != null) clients.getOwned(therapistId, in.clientId());
        var n = new Note();
        n.setTherapistId(therapistId);
        n.setClientUuid(uuid);
        n.setText(in.text().stripTrailing());
        n.setKind(in.kind() == null || in.kind().isBlank() ? "note" : in.kind());
        n.setCapturedAt(in.capturedAt() == null ? Instant.now() : in.capturedAt());
        n.setClientId(in.clientId());
        n.setAttachedAt(in.clientId() == null ? null : Instant.now());
        return repo.save(n);
    }

    /** One tap: attach to a client (and, optionally, to a session). client_id=null detaches it again. */
    public Note attach(Long therapistId, Note n, Long clientId, Long sessionId) {
        if (clientId == null) {
            n.setClientId(null);
            n.setAttachedAt(null);
            n.setSessionId(null);
            return repo.save(n);
        }
        clients.getOwned(therapistId, clientId);
        n.setClientId(clientId);
        n.setAttachedAt(Instant.now());
        if (sessionId == null) {
            n.setSessionId(null);
        } else {
            var s = sessions.findByIdAndTherapistId(sessionId, therapistId).orElseThrow(() -> ApiException.notFound("session"));
            if (!s.getClientId().equals(clientId)) throw ApiException.unprocessable("session belongs to another client");
            n.setSessionId(sessionId);
        }
        return repo.save(n);
    }
}

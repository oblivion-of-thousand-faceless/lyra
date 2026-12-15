package app.lyra.kabinet.session;

import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.common.Json;
import app.lyra.kabinet.session.SessionDtos.SessionOut;
import org.springframework.stereotype.Service;

import java.util.Map;

/** JSON ↔ note sections. The only place that knows this is a jsonb string in the database. */
@Service
public class SessionService {
    private final SessionRepository repo;
    private final Json json;

    public SessionService(SessionRepository repo, Json json) {
        this.repo = repo;
        this.json = json;
    }

    public TherapySession getOwned(Long therapistId, Long sessionId) {
        return repo.findByIdAndTherapistId(sessionId, therapistId).orElseThrow(() -> ApiException.notFound("session"));
    }

    /**
     * Whether anything at all was written down after the session — raw notes or note sections. There is no signature and no lock
     * (Taras, 2026-09-16): in private practice the note is for the therapist, not for a payer.
     * What gets lost is not an "unsigned" note but a session after which nothing was written down.
     */
    public boolean hasNote(TherapySession s) {
        return !s.getRawNotes().isBlank() || !NoteTemplates.isBlank(readProtocol(s.getTemplate(), s.getProtocol()));
    }

    public Map<String, String> readProtocol(String template, String stored) {
        if (stored == null || stored.isBlank()) return null;
        return NoteTemplates.normalize(template, json.read(stored, Json.MAP, Map.of()));
    }

    public String writeProtocol(String template, Map<String, ?> protocol) {
        return protocol == null ? null : json.write(NoteTemplates.normalize(template, protocol));
    }

    public SessionOut toOut(TherapySession s) {
        return new SessionOut(s.getId(), s.getClientId(), s.getHeldOn(), s.getDurationMin(), s.getRawNotes(),
                s.getTemplate(), NoteTemplates.keys(s.getTemplate()),
                readProtocol(s.getTemplate(), s.getProtocol()), readProtocol(s.getTemplate(), s.getProtocolGenerated()),
                s.getProtocolSource(), s.getRiskLevel(), s.getRiskNote(), hasNote(s),
                s.getFee(), s.getPaidAt(), s.getPaidAmount(), s.getStartedAt(), s.getCreatedAt(), s.getUpdatedAt());
    }

    /** In one line: what was discussed last time — context for the next session and for the AI. */
    public String brief(TherapySession s) {
        var p = readProtocol(s.getTemplate(), s.getProtocol());
        if (p == null || NoteTemplates.isBlank(p)) {
            return s.getRawNotes().isBlank() ? "" : s.getRawNotes().strip();
        }
        var sb = new StringBuilder();
        p.forEach((k, v) -> { if (!v.isBlank() && !k.equals("homework_draft")) sb.append(k).append(": ").append(v).append("\n"); });
        return sb.toString().strip();
    }
}

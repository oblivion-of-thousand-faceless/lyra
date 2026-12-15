package app.lyra.kabinet.note;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface NoteRepository extends JpaRepository<Note, Long> {
    List<Note> findAllByTherapistIdOrderByCapturedAtDescIdDesc(Long therapistId);
    List<Note> findAllByTherapistIdAndClientIdIsNullOrderByCapturedAtDescIdDesc(Long therapistId);
    List<Note> findAllByTherapistIdAndClientIdOrderByCapturedAtDescIdDesc(Long therapistId, Long clientId);
    List<Note> findAllBySessionIdOrderByCapturedAtAsc(Long sessionId);
    List<Note> findAllBySessionIdAndKindOrderByCapturedAtAsc(Long sessionId, String kind);
    List<Note> findAllByTherapistIdAndClientIdAndKindOrderByCapturedAtDescIdDesc(Long therapistId, Long clientId, String kind);
    List<Note> findAllByTherapistIdAndClientIdIsNullAndKindOrderByCapturedAtDescIdDesc(Long therapistId, String kind);
    List<Note> findAllByTherapistIdAndKindOrderByCapturedAtDescIdDesc(Long therapistId, String kind);
    /** Memos for a named set of clients, and only recent ones: this used to read every memo ever written. */
    List<Note> findAllByClientIdInAndKindAndCapturedAtGreaterThanEqualOrderByCapturedAtDescIdDesc(
            java.util.Collection<Long> clientIds, String kind, java.time.Instant since);
    Optional<Note> findByTherapistIdAndClientUuid(Long therapistId, String clientUuid);
    Optional<Note> findByIdAndTherapistId(Long id, Long therapistId);
}

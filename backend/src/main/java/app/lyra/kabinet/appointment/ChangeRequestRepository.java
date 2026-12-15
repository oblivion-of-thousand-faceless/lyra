package app.lyra.kabinet.appointment;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ChangeRequestRepository extends JpaRepository<ChangeRequest, Long> {
    Optional<ChangeRequest> findByAppointmentIdAndStatus(Long appointmentId, String status);
    List<ChangeRequest> findAllByClientIdOrderByCreatedAtDesc(Long clientId);

    /** The client's own last move of this meeting — the one an undo would be putting back. */
    Optional<ChangeRequest> findFirstByAppointmentIdAndSelfServiceTrueOrderByCreatedAtDesc(Long appointmentId);
    List<ChangeRequest> findAllByTherapistIdAndStatusOrderByCreatedAtAsc(Long therapistId, String status);
    Optional<ChangeRequest> findByIdAndTherapistId(Long id, Long therapistId);
    List<ChangeRequest> findAllByAppointmentIdInAndStatus(java.util.Collection<Long> appointmentIds, String status);

    /** What the policy answered for the therapist and they have not looked at yet. */
    List<ChangeRequest> findAllByTherapistIdAndSelfServiceTrueAndSeenByTherapistAtIsNullOrderByDecidedAtDesc(Long therapistId);
}

package app.lyra.kabinet.appointment;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {
    List<Appointment> findAllByTherapistIdAndStartsAtBetweenOrderByStartsAt(Long therapistId, Instant from, Instant to);
    List<Appointment> findAllByClientIdOrderByStartsAtDesc(Long clientId);

    /** The meeting a session was started from, if it was started from one. */
    java.util.Optional<Appointment> findBySessionId(Long sessionId);
    Optional<Appointment> findByIdAndTherapistId(Long id, Long therapistId);
    List<Appointment> findAllBySeriesIdAndTherapistIdAndStartsAtGreaterThanEqual(Long seriesId, Long therapistId, Instant from);

    @Query("select a from Appointment a where a.status = 'planned' and a.reminderSentAt is null and a.startsAt between :from and :to")
    List<Appointment> dueForReminder(Instant from, Instant to);

    @Query("select a from Appointment a where a.clientId = :clientId and a.status = 'planned' and a.startsAt >= :now order by a.startsAt asc")
    List<Appointment> upcomingForClient(Long clientId, Instant now);
    Optional<Appointment> findFirstByClientIdAndStatusAndStartsAtGreaterThanEqualOrderByStartsAtAsc(Long clientId, String status, Instant now);
    /**
     * The nearest planned appointment with an active client — the main block of the day screen.
     * The limit lives in the query rather than in memory: a therapist with recurring series has
     * hundreds of future appointments, and only one of them is needed.
     */
    @Query("select a from Appointment a where a.therapistId = :therapistId and a.status = 'planned' "
            + "and a.startsAt >= :from and a.clientId in :clientIds order by a.startsAt asc")
    List<Appointment> nextPlanned(Long therapistId, Instant from, java.util.Collection<Long> clientIds,
                                  org.springframework.data.domain.Limit limit);

    @Query("select a.clientId, min(a.startsAt) from Appointment a where a.clientId in :ids and a.status = 'planned' and a.startsAt >= :now group by a.clientId")
    List<Object[]> nextPlannedByClient(java.util.Collection<Long> ids, Instant now);

    /**
     * How many sessions of a package have actually been used. Counted, never stored: a package is paid
     * before the meetings exist, and a stored counter drifts the first time one is moved or cancelled.
     * A no-show counts — the hour was held.
     */
    @Query("select count(a) from Appointment a where a.sessionPackageId = :packageId and a.status in ('held', 'no_show')")
    int countUsedInPackage(Long packageId);
}

package app.lyra.kabinet.session;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface SessionRepository extends JpaRepository<TherapySession, Long> {
    List<TherapySession> findAllByClientIdOrderByHeldOnDescIdDesc(Long clientId);
    Optional<TherapySession> findByIdAndTherapistId(Long id, Long therapistId);
    List<TherapySession> findAllByTherapistIdAndFeeIsNotNullAndPaidAtIsNullOrderByHeldOnDesc(Long therapistId);
    List<TherapySession> findAllByTherapistIdOrderByHeldOnDescIdDesc(Long therapistId);
    /**
     * The session before this one.
     *
     * It used to fetch the client's single most recent session and then discard it when that turned
     * out to be the newer one — with no fallback to the next older row. So «Минулого разу» appeared
     * on the newest session of each client and nowhere else: open the fifth session of six and the
     * document said «перша сесія». The date belongs in the query.
     */
    Optional<TherapySession> findFirstByClientIdAndHeldOnLessThanEqualAndIdNotOrderByHeldOnDescIdDesc(
            Long clientId, java.time.LocalDate heldOn, Long excludeId);
    Optional<TherapySession> findFirstByClientIdOrderByHeldOnDescIdDesc(Long clientId);
    long countByClientId(Long clientId);
    /** The last date and the session count for a set of clients — one query for the whole list. */
    @Query("select s.clientId, max(s.heldOn), count(s) from TherapySession s where s.clientId in :ids group by s.clientId")
    List<Object[]> statsByClient(Collection<Long> ids);

    /**
     * Sessions with no raw notes: candidates for "session without a note", the oldest on top — that is the one
     * most at risk of getting lost. The note sections are checked by the backend in Java (a jsonb with
     * empty strings is an empty note too). Today's sessions do not show up here: the note is
     * written after the appointment, and the session is already in the day's list. Archived clients do not either.
     */
    @Query("select s from TherapySession s where s.therapistId = :therapistId and s.rawNotes = '' "
            + "and s.clientId in :clientIds and s.heldOn < :before order by s.heldOn asc, s.id asc")
    List<TherapySession> withoutRawNotes(Long therapistId, Collection<Long> clientIds, java.time.LocalDate before);

    /** The whole latest session of every client — for the "plan from the last note" in the feed. */
    @Query(value = "select distinct on (client_id) * from sessions where client_id in (:ids) order by client_id, held_on desc, id desc", nativeQuery = true)
    List<TherapySession> lastByClient(Collection<Long> ids);
}

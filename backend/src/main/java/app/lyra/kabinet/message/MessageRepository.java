package app.lyra.kabinet.message;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface MessageRepository extends JpaRepository<Message, Long> {
    List<Message> findTop200ByClientIdOrderBySentAtDescIdDesc(Long clientId);
    List<Message> findAllByClientIdAndIdGreaterThanOrderBySentAtAscIdAsc(Long clientId, Long afterId);
    long countByClientIdAndSenderAndReadAtIsNull(Long clientId, String sender);
    long countByTherapistIdAndSenderAndReadAtIsNull(Long therapistId, String sender);

    /** The last message of each of the therapist's conversations — for the inbox, in one query. */
    @Query(value = "select distinct on (client_id) * from messages where therapist_id = :therapistId order by client_id, sent_at desc, id desc", nativeQuery = true)
    List<Message> lastPerClient(Long therapistId);

    /** Unread messages from clients per conversation — in one query. */
    @Query("select m.clientId, count(m) from Message m where m.therapistId = :therapistId and m.sender = 'client' and m.readAt is null group by m.clientId")
    List<Object[]> unreadByClient(Long therapistId);

    @Modifying
    @Query("update Message m set m.readAt = :at where m.clientId = :clientId and m.sender = :sender and m.readAt is null")
    int markRead(Long clientId, String sender, Instant at);

}

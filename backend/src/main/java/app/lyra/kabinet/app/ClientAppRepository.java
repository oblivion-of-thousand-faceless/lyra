package app.lyra.kabinet.app;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ClientAppRepository extends JpaRepository<ClientApp, Long> {
    List<ClientApp> findAllByClientIdAndRevokedAtIsNullOrderByCreatedAtAsc(Long clientId);
    /** Every connection the client ever had, revoked ones included — for their copy of their own data. */
    List<ClientApp> findAllByClientIdOrderByCreatedAtAsc(Long clientId);
    Optional<ClientApp> findByIdAndTherapistId(Long id, Long therapistId);
    Optional<ClientApp> findByClientIdAndAppCodeAndRevokedAtIsNull(Long clientId, String appCode);

    /**
     * Live connections, the longest-unchecked first — what the background refresh walks.
     *
     * Ordered and capped on purpose. Every refresh is a network call with a six-second ceiling, so a
     * practice with five hundred clients and an app that is down would spend fifty minutes inside a
     * job that runs every twenty. Whatever is not reached this time is at the front of the queue the
     * next time, which is the only property that matters: nothing is starved.
     */
    @Query(value = "select * from client_apps where revoked_at is null order by checked_at asc nulls first limit :cap",
            nativeQuery = true)
    List<ClientApp> oldestChecked(int cap);



    /** A space the client kept for themselves: served for as long as they want it, with or without a therapist. */
    Optional<ClientApp> findFirstByClientIdAndAppCodeAndKeptAtIsNotNullOrderByKeptAtDesc(Long clientId, String appCode);

    /** The most recently revoked connection: grant access again and the client carries on from the very same day. */
    Optional<ClientApp> findFirstByClientIdAndAppCodeAndRevokedAtIsNotNullOrderByCreatedAtDesc(Long clientId, String appCode);

    // ---- Writes name the columns they mean to change.
    //
    // A `save(link)` writes the whole row back as it was when it was loaded, and the rows here are
    // loaded long before they are written: the background refresh reads three hundred of them and then
    // spends up to six seconds on each, the proxy holds one across a fifteen-second forward. A therapist
    // who revoked access in that window had `revoked_at` quietly written back to null — LYRA said
    // «connected» while the app counted down to locking. So nothing here saves an entity it has been
    // holding; each write touches its own columns and states the condition it depends on.

    @Modifying(clearAutomatically = true) @Transactional
    @Query("update ClientApp c set c.progress = :progress, c.checkedAt = :at where c.id = :id")
    int writeProgress(Long id, String progress, java.time.Instant at);

    @Modifying(clearAutomatically = true) @Transactional
    @Query("update ClientApp c set c.checkedAt = :at where c.id = :id")
    int touch(Long id, java.time.Instant at);

    @Modifying(clearAutomatically = true) @Transactional
    @Query("update ClientApp c set c.revokedAt = :at where c.id = :id and c.revokedAt is null")
    int markRevoked(Long id, java.time.Instant at);

    /** Only a space whose access has been closed can be kept — and only once. */
    @Modifying(clearAutomatically = true) @Transactional
    @Query("update ClientApp c set c.keptAt = :at where c.id = :id and c.keptAt is null and c.revokedAt is not null")
    int markKept(Long id, java.time.Instant at);

    @Modifying(clearAutomatically = true) @Transactional
    @Query("update ClientApp c set c.revokedAt = null, c.progress = :progress, c.checkedAt = :at where c.id = :id and c.keptAt is null")
    int markReopened(Long id, String progress, java.time.Instant at);

    /** Closed recently and not kept, the longest-unasked first so none is starved: asked once more, in case the client kept the space while we were not looking. */
    @Query(value = "select * from client_apps where revoked_at > :since and kept_at is null order by checked_at asc nulls first limit :cap",
            nativeQuery = true)
    List<ClientApp> undecided(java.time.Instant since, int cap);
}

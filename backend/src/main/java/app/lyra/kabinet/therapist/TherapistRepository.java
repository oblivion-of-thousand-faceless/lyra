package app.lyra.kabinet.therapist;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface TherapistRepository extends JpaRepository<Therapist, Long> {
    /** Is anybody else still holding demo data? The shared feed rows stay while one of them is. */
    boolean existsByDemoSeededAtIsNotNullAndIdNot(Long id);

    /**
     * The therapist's own row, locked for the length of a client-initiated change to their calendar.
     *
     * Checking "is this hour free" and then taking it is two statements, and under READ COMMITTED two
     * clients run them interleaved and both take the hour — reproduced on the first attempt. This
     * serialises the pair without constraining what the therapist may do themselves, which is the part
     * that must stay free: double-booking on purpose is a thing practices do.
     */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select t from Therapist t where t.id = :id")
    java.util.Optional<Therapist> lockForSchedule(Long id);

    Optional<Therapist> findByEmailIgnoreCase(String email);
}

package app.lyra.kabinet.person;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface PersonRepository extends JpaRepository<Person, Long> {
    /**
     * The row, held for the rest of the transaction. Merging two groups moves one group's links onto
     * the other and then deletes the empty person; two callers doing that at once over overlapping
     * groups could drop a card between them. Callers take the lowest id first, so they queue.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Person p where p.id = :id")
    Optional<Person> lockForMerge(Long id);
}

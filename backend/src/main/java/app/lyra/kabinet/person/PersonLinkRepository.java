package app.lyra.kabinet.person;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PersonLinkRepository extends JpaRepository<PersonLink, Long> {
    Optional<PersonLink> findByClientId(Long clientId);
    List<PersonLink> findAllByPersonIdAndRevokedAtIsNull(Long personId);
    List<PersonLink> findAllByPersonId(Long personId);
}

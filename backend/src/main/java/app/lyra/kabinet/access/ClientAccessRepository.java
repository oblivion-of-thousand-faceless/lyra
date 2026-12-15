package app.lyra.kabinet.access;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ClientAccessRepository extends JpaRepository<ClientAccess, Long> {
    List<ClientAccess> findAllByClientIdOrderByCreatedAtDescIdDesc(Long clientId);
    /** The links that still open this client's portal — what «Нове посилання» retires. */
    List<ClientAccess> findAllByClientIdAndRevokedAtIsNull(Long clientId);
    Optional<ClientAccess> findByTokenHash(String tokenHash);
    Optional<ClientAccess> findByIdAndTherapistId(Long id, Long therapistId);
}

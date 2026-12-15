package app.lyra.kabinet.therapist;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PasswordResetRepository extends JpaRepository<PasswordReset, Long> {
    Optional<PasswordReset> findByTokenHash(String tokenHash);

    /** Every link still outstanding for this therapist: using one spends them all. */
    List<PasswordReset> findAllByTherapistIdAndUsedAtIsNull(Long therapistId);
}

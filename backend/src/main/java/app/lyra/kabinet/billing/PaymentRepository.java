package app.lyra.kabinet.billing;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, Long> {
    List<Payment> findAllByClientIdOrderByPaidOnDescIdDesc(Long clientId);
    List<Payment> findAllByTherapistIdAndPaidOnBetweenOrderByPaidOnDesc(Long therapistId, LocalDate from, LocalDate to);
    Optional<Payment> findByIdAndTherapistId(Long id, Long therapistId);
}

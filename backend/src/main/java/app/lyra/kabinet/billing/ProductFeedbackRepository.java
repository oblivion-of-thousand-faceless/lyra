package app.lyra.kabinet.billing;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ProductFeedbackRepository extends JpaRepository<ProductFeedback, Long> {
    /** For a person's copy of their own data: what they wrote to us about the product. */
    List<ProductFeedback> findAllByClientIdOrderByIdDesc(Long clientId);
}

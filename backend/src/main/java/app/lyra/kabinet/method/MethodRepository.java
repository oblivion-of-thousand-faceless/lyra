package app.lyra.kabinet.method;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface MethodRepository extends JpaRepository<Method, Long> {
    /** The LYRA catalogue plus this therapist's own methods — everything that is visible to them. */
    @Query("select m from Method m where m.published = true and (m.therapistId is null or m.therapistId = :therapistId) "
            + "order by case when m.therapistId is null then 1 else 0 end, m.priceCents asc, m.id asc")
    List<Method> visibleTo(Long therapistId);
    Optional<Method> findByCodeAndTherapistIdIsNull(String code);
    Optional<Method> findByIdAndTherapistId(Long id, Long therapistId);
    /** The catalogue methods a companion app delivers — what a licence for that app is a licence to. */
    List<Method> findAllByAppCodeAndTherapistIdIsNull(String appCode);
}

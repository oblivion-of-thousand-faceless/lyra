package app.lyra.kabinet.document;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DocumentRepository extends JpaRepository<Document, Long> {
    List<Document> findAllByClientIdOrderByUploadedAtDesc(Long clientId);
    List<Document> findAllByClientIdAndSharedWithClientTrueOrderByUploadedAtDesc(Long clientId);
    Optional<Document> findByIdAndTherapistId(Long id, Long therapistId);
    Optional<Document> findByIdAndClientIdAndSharedWithClientTrue(Long id, Long clientId);
    List<Document> findAllByClientId(Long clientId);
    List<Document> findAllByTherapistId(Long therapistId);
}

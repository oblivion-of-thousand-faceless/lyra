package app.lyra.kabinet.document;

import app.lyra.kabinet.audit.AuditService;
import app.lyra.kabinet.client.ClientService;
import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.therapist.CurrentTherapist;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api")
@Transactional
public class DocumentController {
    public record DocumentOut(Long id, Long clientId, String filename, String mime, long size, boolean sharedWithClient, Instant uploadedAt) {
        public static DocumentOut of(Document d) {
            return new DocumentOut(d.getId(), d.getClientId(), d.getFilename(), d.getMime(), d.getSize(), d.isSharedWithClient(), d.getUploadedAt());
        }
    }

    /** Allowed types: what a therapist actually sends a client. Executables are not allowed. */
    static final Set<String> ALLOWED = Set.of("application/pdf", "image/png", "image/jpeg", "image/webp", "image/gif",
            "text/plain", "application/msword", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "audio/mpeg", "audio/mp4", "audio/x-m4a", "audio/webm");

    private final DocumentRepository repo;
    private final StorageService storage;
    private final ClientService clients;
    private final CurrentTherapist current;
    private final AuditService audit;

    public DocumentController(DocumentRepository repo, StorageService storage, ClientService clients,
                              CurrentTherapist current, AuditService audit) {
        this.repo = repo;
        this.storage = storage;
        this.clients = clients;
        this.current = current;
        this.audit = audit;
    }

    Document owned(Long id) {
        return repo.findByIdAndTherapistId(id, current.id()).orElseThrow(() -> ApiException.notFound("document"));
    }

    @GetMapping("/clients/{clientId}/documents")
    List<DocumentOut> list(@PathVariable Long clientId) {
        clients.getOwned(current.id(), clientId);
        return repo.findAllByClientIdOrderByUploadedAtDesc(clientId).stream().map(DocumentOut::of).toList();
    }

    @PostMapping(value = "/clients/{clientId}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    DocumentOut upload(@PathVariable Long clientId, @RequestParam("file") MultipartFile file,
                       @RequestParam(name = "shared", defaultValue = "false") boolean shared) throws IOException {
        clients.getOwned(current.id(), clientId);
        if (file.isEmpty()) throw ApiException.unprocessable("empty file");
        String mime = file.getContentType() == null ? "" : file.getContentType();
        if (!ALLOWED.contains(mime)) throw ApiException.unprocessable("file type not allowed");
        // and the bytes have to agree with the header. The multipart content type is whatever the
        // caller wrote in it: an executable declared as `application/pdf` was stored as a PDF and
        // served back with that type. The file is later handed to the client's browser, so what it
        // actually is matters more than what it said it was.
        if (!looksLike(mime, file.getInputStream())) throw ApiException.unprocessable("file type does not match its contents");
        var d = new Document();
        d.setTherapistId(current.id());
        d.setClientId(clientId);
        d.setFilename(safeName(file.getOriginalFilename()));
        d.setMime(mime);
        d.setSize(file.getSize());
        d.setStorageKey(storage.store(file.getInputStream()));
        d.setSharedWithClient(shared);
        return DocumentOut.of(repo.save(d));
    }

    /** The first bytes of the formats the allowlist admits. A type nobody can sniff is let through. */
    static boolean looksLike(String mime, java.io.InputStream in) throws IOException {
        byte[] head;
        try (in) {
            head = in.readNBytes(12);
        }
        String hex = java.util.HexFormat.of().formatHex(head);
        return switch (mime) {
            case "application/pdf" -> hex.startsWith("25504446");                       // %PDF
            case "image/png" -> hex.startsWith("89504e470d0a1a0a");
            case "image/jpeg" -> hex.startsWith("ffd8ff");
            case "image/gif" -> hex.startsWith("474946383761") || hex.startsWith("474946383961");
            // `startsWith(s, offset)` rather than `substring(16)`: a four-byte file spelling "RIFF" is
            // shorter than the offset, and substring threw out of here as a 500
            case "image/webp" -> hex.startsWith("52494646") && hex.startsWith("57454250", 16);
            // zip-based office formats: docx, xlsx, pptx, odt all start with PK
            case "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                 "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                 "application/vnd.oasis.opendocument.text" -> hex.startsWith("504b0304");
            default -> true;                                                            // text/plain and friends
        };
    }

    static String safeName(String name) {
        String n = name == null ? "file" : name.replaceAll("[\\\\/\\r\\n\\t]", "_").strip();
        return n.isEmpty() ? "file" : n.substring(0, Math.min(255, n.length()));
    }

    public static ResponseEntity<Resource> download(StorageService storage, Document d) {
        String encoded = URLEncoder.encode(d.getFilename(), StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encoded)
                .contentType(MediaType.parseMediaType(d.getMime().isBlank() ? "application/octet-stream" : d.getMime()))
                .body(new FileSystemResource(storage.path(d.getStorageKey())));
    }

    @GetMapping("/documents/{id}/download")
    ResponseEntity<Resource> get(@PathVariable Long id, HttpServletRequest req) {
        var d = owned(id);
        audit.log(current.id(), d.getClientId(), "download_document", req);
        return download(storage, d);
    }

    @PatchMapping("/documents/{id}")
    DocumentOut patch(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        var d = owned(id);
        if (body.containsKey("shared_with_client")) d.setSharedWithClient(Boolean.TRUE.equals(body.get("shared_with_client")));
        if (body.containsKey("filename")) d.setFilename(safeName(String.valueOf(body.get("filename"))));
        return DocumentOut.of(repo.save(d));
    }

    @DeleteMapping("/documents/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable Long id) {
        var d = owned(id);
        storage.delete(d.getStorageKey());
        repo.delete(d);
    }
}

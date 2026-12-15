package app.lyra.kabinet.document;

import jakarta.persistence.*;

import java.time.Instant;

/** A file in a client's record. The content lives on disk (app.storage-dir) under storage_key, the database holds only metadata. */
@Entity
@Table(name = "documents")
public class Document {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "therapist_id", nullable = false)
    private Long therapistId;
    @Column(name = "client_id", nullable = false)
    private Long clientId;
    @Column(nullable = false, length = 255)
    private String filename;
    @Column(nullable = false, length = 120)
    private String mime = "";
    @Column(nullable = false)
    private long size;
    @Column(name = "storage_key", nullable = false, length = 80)
    private String storageKey;
    @Column(name = "shared_with_client", nullable = false)
    private boolean sharedWithClient;
    @Column(name = "uploaded_at", nullable = false)
    private Instant uploadedAt = Instant.now();

    public Long getId() { return id; }
    public Long getTherapistId() { return therapistId; }
    public void setTherapistId(Long v) { therapistId = v; }
    public Long getClientId() { return clientId; }
    public void setClientId(Long v) { clientId = v; }
    public String getFilename() { return filename; }
    public void setFilename(String v) { filename = v; }
    public String getMime() { return mime; }
    public void setMime(String v) { mime = v; }
    public long getSize() { return size; }
    public void setSize(long v) { size = v; }
    public String getStorageKey() { return storageKey; }
    public void setStorageKey(String v) { storageKey = v; }
    public boolean isSharedWithClient() { return sharedWithClient; }
    public void setSharedWithClient(boolean v) { sharedWithClient = v; }
    public Instant getUploadedAt() { return uploadedAt; }
}

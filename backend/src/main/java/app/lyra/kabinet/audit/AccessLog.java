package app.lyra.kabinet.audit;

import jakarta.persistence.*;

import java.time.Instant;

/** Who looked at a client's record and when (legal framework: the access log). */
@Entity
@Table(name = "access_log")
public class AccessLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "therapist_id", nullable = false)
    private Long therapistId;
    @Column(name = "client_id", nullable = false)
    private Long clientId;
    @Column(nullable = false, length = 40)
    private String action;
    @Column(nullable = false, length = 64)
    private String ip = "";
    @Column(nullable = false)
    private Instant at = Instant.now();

    public AccessLog() {}

    public AccessLog(Long therapistId, Long clientId, String action, String ip) {
        this.therapistId = therapistId;
        this.clientId = clientId;
        this.action = action;
        this.ip = ip == null ? "" : ip;
    }

    public Long getId() { return id; }
    public Long getTherapistId() { return therapistId; }
    public Long getClientId() { return clientId; }
    public String getAction() { return action; }
    public String getIp() { return ip; }
    public Instant getAt() { return at; }
}

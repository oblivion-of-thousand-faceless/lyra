package app.lyra.kabinet.message;

import jakarta.persistence.*;

import java.time.Instant;

/** A message between the therapist and the client. sender is therapist | client. */
@Entity
@Table(name = "messages")
public class Message {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "therapist_id", nullable = false)
    private Long therapistId;
    @Column(name = "client_id", nullable = false)
    private Long clientId;
    @Column(nullable = false, length = 20)
    private String sender;
    @Column(nullable = false)
    private String body;
    @Column(name = "sent_at", nullable = false)
    private Instant sentAt = Instant.now();
    @Column(name = "read_at")
    private Instant readAt;

    public Long getId() { return id; }
    public Long getTherapistId() { return therapistId; }
    public void setTherapistId(Long v) { therapistId = v; }
    public Long getClientId() { return clientId; }
    public void setClientId(Long v) { clientId = v; }
    public String getSender() { return sender; }
    public void setSender(String v) { sender = v; }
    public String getBody() { return body; }
    public void setBody(String v) { body = v; }
    public Instant getSentAt() { return sentAt; }
    public Instant getReadAt() { return readAt; }
    public void setReadAt(Instant v) { readAt = v; }
    /** Only a seeded history sets this; a real message is sent when it is sent. */
    public void setSentAt(Instant v) { sentAt = v; }
}

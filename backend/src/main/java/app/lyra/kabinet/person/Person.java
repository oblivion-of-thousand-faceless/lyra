package app.lyra.kabinet.person;

import jakarta.persistence.*;

import java.time.Instant;

/** One human being, however many therapists they work with. It holds nothing but its own existence. */
@Entity
@Table(name = "people")
public class Person {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public Long getId() { return id; }
}

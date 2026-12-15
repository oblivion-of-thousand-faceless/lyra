package app.lyra.kabinet.feed;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface NewsItemRepository extends JpaRepository<NewsItem, Long> {

    /** News is shared by everyone, so the demo items carry a tag and are cleaned up separately. */
    @org.springframework.data.jpa.repository.Modifying
    @Query(value = "delete from news_items where tags @> '[\"demo\"]'::jsonb", nativeQuery = true)
    int deleteDemo();
    /** How many of the demo's own items are there — the shared table also holds whatever was collected. */
    @Query(value = "select count(*) from news_items where tags @> '[\"demo\"]'::jsonb", nativeQuery = true)
    long countDemo();
    boolean existsByUrl(String url);
    List<NewsItem> findAllByPickedOnOrderByScoreDesc(LocalDate pickedOn);
    /** The latest picks: up to twelve, so the feed has something to scroll through instead of three cards. */
    List<NewsItem> findTop12ByPickedOnIsNotNullOrderByPickedOnDescScoreDesc();

    /** The queue: collected but not yet shown, and still fresh — the material for the pick of the day. */
    @Query("select n from NewsItem n where n.pickedOn is null and n.publishedAt >= :since order by n.score desc, n.publishedAt desc")
    List<NewsItem> queued(Instant since);
}

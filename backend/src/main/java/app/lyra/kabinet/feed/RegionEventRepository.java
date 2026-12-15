package app.lyra.kabinet.feed;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RegionEventRepository extends JpaRepository<RegionEvent, Long> {
    Optional<RegionEvent> findBySourceAndExternalId(String source, String externalId);
    /** The demo rows live in the shared table, so they have to be removed together with the demo account. */
    long deleteBySource(String source);
    List<RegionEvent> findAllBySourceAndEndedAtIsNull(String source);

    /** Active or just-ended events for a set of regions — one query for the whole feed. */
    @Query("select e from RegionEvent e where e.regionCode in :regions and (e.endedAt is null or e.endedAt >= :since) order by e.startedAt desc")
    List<RegionEvent> activeFor(Collection<String> regions, Instant since);

    /**
     * Country-scale events (GDACS has no oblast) — for clients abroad,
     * where we do not know the administrative subdivisions but do know the country.
     */
    @Query("select e from RegionEvent e where e.regionCode is null and e.countryCode in :countries and (e.endedAt is null or e.endedAt >= :since) order by e.startedAt desc")
    List<RegionEvent> activeForCountries(Collection<String> countries, Instant since);
}

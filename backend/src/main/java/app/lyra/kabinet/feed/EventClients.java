package app.lyra.kabinet.feed;

import app.lyra.kabinet.client.RegionLookup;
import app.lyra.kabinet.common.Json;
import app.lyra.kabinet.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Clients for the external event sources. Both are deliberately tolerant of the format:
 * a source may change, and that must break neither the job nor the app.
 * Neither of them receives any client data — we only read what is happening in the regions.
 */
@Component
public class EventClients {
    private static final Logger log = LoggerFactory.getLogger(EventClients.class);

    /** Intermediate shape: whatever we manage to extract from any of the sources. */
    public record Event(String source, String externalId, String regionCode, String countryCode,
                        String kind, String title, String severity, Instant startedAt) {}

    private final AppProperties.Feed cfg;
    private final Json json;
    // some publishers (Cochrane, APA, WUNU) answer with a redirect; without this the source just stays silent
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NORMAL).build();

    public EventClients(AppProperties props, Json json) {
        this.cfg = props.feed();
        this.json = json;
    }

    /**
     * Air raid alerts across the oblasts of Ukraine. Without an API key the source is disabled.
     * null means "the source did not answer" and is different from an empty list —
     * an empty list is a real answer, "there are no alerts right now", and it means the open ones must be closed.
     */
    public List<Event> alerts() {
        if (!cfg.alerts()) return null;
        String body = fetch(cfg.alertsUrl(), cfg.alertsApiKey());
        return body == null ? null : parseAlerts(body);
    }

    public List<Event> parseAlerts(String body) {
        var out = new ArrayList<Event>();
        var root = json.read(body, Json.MAP, Map.of());
        Object alerts = root.get("alerts");
        if (!(alerts instanceof List<?> list)) return out;
        for (Object o : list) {
            if (!(o instanceof Map<?, ?> m)) continue;
            String title = str(m, "location_title");
            // for raion- and hromada-level alerts location_title holds something like "Nikopolskyi raion",
            // while the oblast sits in a separate field — otherwise the event would end up with no region
            String region = RegionLookup.regionOfOblast(str(m, "location_oblast"));
            if (region == null) region = RegionLookup.regionOfOblast(title);
            if (region == null) region = RegionLookup.regionOf(title, "UA");
            String id = str(m, "id");
            if (id.isBlank()) id = (region == null ? title : region) + "|" + str(m, "started_at");
            out.add(new Event("alerts", id, region, "UA",
                    str(m, "alert_type").isBlank() ? "air_raid" : str(m, "alert_type"),
                    title, "high", SyndicationParser.date(str(m, "started_at"))));
        }
        return out;
    }

    /** Natural disasters worldwide (GDACS): only the countries where we actually have clients. null — the source did not answer. */
    public List<Event> disasters() {
        if (!cfg.gdacs()) return null;
        String body = fetch(cfg.gdacsUrl(), null);
        return body == null ? null : parseDisasters(body);
    }

    public List<Event> parseDisasters(String xml) {
        var out = new ArrayList<Event>();
        for (var e : SyndicationParser.parse(xml)) {
            String country = countryOf(e.title() + " " + e.description());
            // the country was not recognised — the event concerns none of our clients,
            // and storing it with a default of "UA" would poison the matching by country
            if (country.isEmpty()) continue;
            out.add(new Event("gdacs", e.link(), null, country, kindOf(e.title()),
                    e.title(), severityOf(e.title()), e.published()));
        }
        return out;
    }

    private static String kindOf(String title) {
        String t = title.toLowerCase(Locale.ROOT);
        if (t.contains("earthquake")) return "earthquake";
        if (t.contains("flood")) return "flood";
        if (t.contains("cyclone") || t.contains("storm")) return "storm";
        if (t.contains("wildfire") || t.contains("fire")) return "wildfire";
        return "disaster";
    }

    private static String severityOf(String title) {
        String t = title.toLowerCase(Locale.ROOT);
        return t.contains("red") ? "high" : t.contains("orange") ? "medium" : "low";
    }

    /** GDACS gives no country codes in its RSS, so we only recognise the ones where we do have clients. */
    private static final Map<String, String> COUNTRIES = Map.of(
            "ukraine", "UA", "poland", "PL", "germany", "DE", "czech", "CZ",
            "spain", "ES", "portugal", "PT", "united kingdom", "GB", "canada", "CA", "israel", "IL");

    static String countryOf(String text) {
        String t = text.toLowerCase(Locale.ROOT);
        return COUNTRIES.entrySet().stream().filter(e -> t.contains(e.getKey())).map(Map.Entry::getValue)
                .findFirst().orElse("");
    }

    private static final int MAX_BODY = 4 * 1024 * 1024;

    private String fetch(String url, String bearer) {
        try {
            var b = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10)).GET()
                    .header("User-Agent", "LYRA/1.0 (therapist cabinet)");
            if (bearer != null && !bearer.isBlank()) b.header("Authorization", "Bearer " + bearer);
            // Bounded on purpose. The addresses fetched here come out of a syndication feed, so what is
            // on the far end is not ours: an unbounded `ofString` lets one hostile or broken source put
            // as much into this heap as it likes. Four megabytes is more than any feed or article page.
            HttpResponse<byte[]> r = http.send(b.build(), HttpResponse.BodyHandlers.ofByteArray());
            if (r.statusCode() / 100 != 2) {
                log.warn("feed source {} returned {}", url, r.statusCode());
                return null;
            }
            if (r.body().length > MAX_BODY) {
                log.warn("feed source {} sent {} bytes, ignored", url, r.body().length);
                return null;
            }
            return new String(r.body(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.warn("feed source {} failed: {}", url, e.toString());
            return null;
        }
    }

    /** Text of the news feeds; a failure of one source does not stop the rest. */
    public String fetchText(String url) {
        return fetch(url, null);
    }

    private static String str(Map<?, ?> m, String key) {
        Object v = m.get(key);
        return v == null ? "" : String.valueOf(v);
    }
}

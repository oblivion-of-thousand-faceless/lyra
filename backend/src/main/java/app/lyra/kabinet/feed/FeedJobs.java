package app.lyra.kabinet.feed;

import app.lyra.kabinet.common.Json;
import app.lyra.kabinet.config.AppProperties;
import app.lyra.kabinet.session.AiUsage;
import app.lyra.kabinet.session.AiUsageRepository;
import app.lyra.kabinet.session.ProtocolService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.*;
import java.util.*;

/**
 * Collecting the feed. Two jobs with different rhythms: location events are needed quickly,
 * professional news once a day, because that is a single translation for the whole product.
 * No source is mandatory: one that is disabled or unreachable simply yields no rows.
 */
@Component
@ConditionalOnProperty(name = "app.jobs-enabled", havingValue = "true", matchIfMissing = true)
public class FeedJobs {
    private static final Logger log = LoggerFactory.getLogger(FeedJobs.class);
    private static final ZoneId KYIV = ZoneId.of("Europe/Kyiv");
    /** Words that make a news item count as relevant to a therapist; the minus words drop the noise. */
    static final List<String> PLUS = List.of("психотерап", "когнітив", "поведінков", "кпт", "emdr", "птср", "депрес",
            "тривож", "psychotherap", "cognitive behav", "cbt", "ptsd", "depress", "anxiet", "mental health",
            "randomized", "randomised", "meta-analysis", "guideline", "мета-аналіз", "настанов");
    static final List<String> MINUS = List.of("case report", "in mice", "in rats", "animal model", "fmri only");

    private final EventClients clients;
    private final RegionEventRepository events;
    private final NewsItemRepository news;
    private final NewsSummarizer summarizer;
    private final AiUsageRepository usage;
    private final AppProperties.Feed cfg;
    private final Json json;
    private final TransactionTemplate tx;

    public FeedJobs(EventClients clients, RegionEventRepository events, NewsItemRepository news,
                    NewsSummarizer summarizer, AiUsageRepository usage, AppProperties props, Json json,
                    PlatformTransactionManager txManager) {
        this.clients = clients;
        this.events = events;
        this.news = news;
        this.summarizer = summarizer;
        this.usage = usage;
        this.cfg = props.feed();
        this.json = json;
        this.tx = new TransactionTemplate(txManager);
    }

    // ---- location events ----

    @Scheduled(fixedDelayString = "PT10M", initialDelayString = "PT30S")
    public void pullEvents() {
        try {
            sync("alerts", clients.alerts());
            sync("gdacs", clients.disasters());
        } catch (Exception e) {
            log.warn("event pull failed: {}", e.toString());
        }
    }

    /**
     * The source's active events: whatever is missing from the response has ended.
     * null means "the source did not answer": then we touch nothing, because silence from the network
     * is no proof of silence in the sky. An empty list is a real answer, and it does close
     * the open events; otherwise after a quiet night the flags would hang forever.
     */
    public void sync(String source, List<EventClients.Event> incoming) {
        if (incoming == null) return;
        tx.executeWithoutResult(status -> write(source, incoming));
    }

    private void write(String source, List<EventClients.Event> incoming) {
        var seen = new HashSet<String>();
        for (EventClients.Event e : incoming) {
            seen.add(e.externalId());
            var row = events.findBySourceAndExternalId(source, e.externalId()).orElseGet(RegionEvent::new);
            row.setSource(source);
            row.setExternalId(e.externalId());
            row.setRegionCode(e.regionCode());
            row.setCountryCode(e.countryCode() == null || e.countryCode().isBlank() ? "UA" : e.countryCode());
            row.setKind(e.kind());
            row.setTitle(e.title());
            row.setSeverity(e.severity());
            row.setStartedAt(e.startedAt());
            row.setEndedAt(null);
            row.setFetchedAt(Instant.now());
            events.save(row);
        }
        for (RegionEvent open : events.findAllBySourceAndEndedAtIsNull(source)) {
            if (!seen.contains(open.getExternalId())) {
                open.setEndedAt(Instant.now());
                events.save(open);
            }
        }
    }

    // ---- professional news ----

    @Scheduled(cron = "0 0 6 * * *", zone = "Europe/Kyiv")
    public void pullNews() {
        if (!cfg.newsEnabled()) return;
        try {
            collect();
            pick(LocalDate.now(KYIV));
        } catch (Exception e) {
            log.warn("news pull failed: {}", e.toString());
        }
    }

    /**
     * News items left without a summary (the feed gave only a headline and the page did not answer at the time)
     * pick up an excerpt from the page. In small batches, so as not to hog the network.
     */
    @Scheduled(fixedDelayString = "PT30M", initialDelayString = "PT20S")
    public void enrichNews() {
        if (!cfg.newsEnabled()) return;
        try {
            var thin = news.queued(Instant.now().minus(Duration.ofDays(14)));
            var picked = news.findTop12ByPickedOnIsNotNullOrderByPickedOnDescScoreDesc();
            int done = 0;
            for (NewsItem n : java.util.stream.Stream.concat(picked.stream(), thin.stream()).toList()) {
                if (done >= 10) break;
                if (NewsSummarizer.looksLikeText(n.getSummaryUk()) && !n.getSummaryUk().equals(n.getTitle())) continue;
                String text = SyndicationParser.articleText(clients.fetchText(n.getUrl()));
                if (text.length() < 40) continue;
                String summary = NewsSummarizer.fallback(n.getTitle(), text);
                tx.executeWithoutResult(status -> news.findById(n.getId()).ifPresent(row -> {
                    row.setSummaryUk(summary);
                    if (row.getSummaryEn() == null || row.getSummaryEn().length() < 40) row.setSummaryEn(summary);
                    news.save(row);
                }));
                done++;
            }
        } catch (Exception e) {
            log.warn("news enrich failed: {}", e.toString());
        }
    }

    /** A source as written in the config: "name|url|lang|weight". */
    public record Source(String name, String url, String lang, double weight) {
        public static Source parse(String raw) {
            String[] p = raw.split("\\|");
            return new Source(p[0], p[1], p.length > 2 ? p[2] : "en", p.length > 3 ? Double.parseDouble(p[3]) : 0.5);
        }
    }

    /** Each source on its own: eleven requests of 10 s each must not hold a single transaction open. */
    public void collect() {
        for (String raw : cfg.sources()) {
            Source src;
            try { src = Source.parse(raw); } catch (Exception e) { log.warn("bad news source: {}", raw); continue; }
            String xml = clients.fetchText(src.url());
            if (xml == null) continue;
            try {
                var entries = SyndicationParser.parse(xml);
                // hoisted on purpose: written inside the lambda, `bodies(entries)` is evaluated when the
                // template runs it — that is, inside the transaction, which is exactly what it must not be
                var pages = bodies(entries);
                tx.executeWithoutResult(status -> store(src, entries, pages));
            } catch (Exception e) {
                log.warn("news source {} failed: {}", src.name(), e.toString());
            }
        }
    }

    /**
     * The article pages, fetched before the transaction opens.
     *
     * The line above `collect` has always said that a ten-second request must not hold a transaction
     * open — and `store` was making one per entry whose feed gave nothing but a headline, from inside
     * that very transaction. Twenty such entries in a batch held a pooled connection for minutes.
     */
    private Map<String, String> bodies(List<SyndicationParser.Entry> entries) {
        var out = new HashMap<String, String>();
        for (var e : entries) {
            if (NewsSummarizer.looksLikeText(e.description())) continue;
            String url = SyndicationParser.canonical(e.link());
            if (out.containsKey(url) || news.existsByUrl(url)) continue;
            out.put(url, SyndicationParser.articleText(clients.fetchText(url)));
        }
        return out;
    }

    public void store(Source src, List<SyndicationParser.Entry> entries) {
        store(src, entries, Map.of());
    }

    public void store(Source src, List<SyndicationParser.Entry> entries, Map<String, String> bodies) {
        for (var e : entries) {
            String url = SyndicationParser.canonical(e.link());
            if (news.existsByUrl(url)) continue;
            if (isDuplicate(e.title(), url, e.description())) continue;
            var item = new NewsItem();
            item.setSource(src.name());
            item.setUrl(url);
            item.setTitle(e.title());
            item.setPublishedAt(e.published());
            item.setScore(score(src, e));
            // the feed often gives only a headline: then the excerpt comes from the article page,
            // fetched by `bodies` before this transaction was opened
            String description = NewsSummarizer.looksLikeText(e.description()) ? e.description()
                    : bodies.getOrDefault(url, "");
            item.setSummaryUk(NewsSummarizer.fallback(e.title(), description));
            item.setSummaryEn(item.getSummaryUk());
            String doi = SyndicationParser.doiOf(url, e.description());
            item.setTags(json.write(doi == null ? List.of(src.lang()) : List.of(src.lang(), "doi:" + doi)));
            news.save(item);
        }
    }

    /** The same paper across several publishers: DOI first, then title similarity. */
    boolean isDuplicate(String title, String url, String description) {
        String doi = SyndicationParser.doiOf(url, description);
        var fresh = news.queued(Instant.now().minus(Duration.ofDays(14)));
        var tokens = SyndicationParser.tokens(title);
        for (NewsItem other : fresh) {
            if (doi != null && (json.read(other.getTags(), Json.STRINGS, List.of()).contains("doi:" + doi)
                    || doi.equals(SyndicationParser.doiOf(other.getUrl())))) return true;
            if (SyndicationParser.jaccard(tokens, SyndicationParser.tokens(other.getTitle())) >= 0.6) return true;
        }
        return false;
    }

    /** Source weight × freshness × relevance, in hundredths — so it can be stored as an integer. */
    public static int score(Source src, SyndicationParser.Entry e) {
        long days = Duration.between(e.published(), Instant.now()).toDays();
        double freshness = days <= 3 ? 1.0 : days <= 14 ? 0.5 : 0.0;
        String text = (e.title() + " " + e.description()).toLowerCase(Locale.ROOT);
        double relevance = MINUS.stream().anyMatch(text::contains) ? 0.0
                : PLUS.stream().anyMatch(text::contains) ? 1.0 : 0.5;
        return (int) Math.round(src.weight() * freshness * relevance * 100);
    }

    /**
     * The pick of the day: 3–5 news items, at least one Ukrainian, no more than two from one source,
     * no more than one popular-press one. Any shortfall is topped up from the queue, up to 30 days back.
     */
    public List<NewsItem> pick(LocalDate day) {
        // Three transactions, not one, because the middle step talks to a model.
        //
        // `choose` used to run whole inside `tx.execute`, and the loop at the end of it makes up to five
        // Anthropic calls with the SDK's own timeouts — the same rule the feed collector breaks two methods
        // up, and for the same reason: a pooled connection is not something to hold across the network.
        var already = tx.execute(status -> news.findAllByPickedOnOrderByScoreDesc(day));
        if (already != null && !already.isEmpty()) return already;
        var picked = tx.execute(status -> choose(day));
        if (picked == null || picked.isEmpty()) return List.of();
        summarizeAndStamp(picked, day);
        return picked;
    }

    private List<NewsItem> choose(LocalDate day) {
        var already = news.findAllByPickedOnOrderByScoreDesc(day);
        if (!already.isEmpty()) return already;
        var queue = new ArrayList<>(news.queued(Instant.now().minus(Duration.ofDays(30))));
        queue.removeIf(n -> n.getScore() <= 0);
        var picked = new ArrayList<NewsItem>();
        var perSource = new HashMap<String, Integer>();
        boolean hasUkrainian = false;
        int popular = 0;
        for (NewsItem n : queue) {
            if (picked.size() >= 5) break;
            if (perSource.getOrDefault(n.getSource(), 0) >= 2) continue;
            boolean isPopular = "PsyPost".equals(n.getSource());
            if (isPopular && popular >= 1) continue;
            boolean uk = json.read(n.getTags(), Json.STRINGS, List.of()).contains("uk");
            perSource.merge(n.getSource(), 1, Integer::sum);   // count only what we actually took
            picked.add(n);
            if (uk) hasUkrainian = true;
            if (isPopular) popular++;
        }
        // quota: if no Ukrainian item made the top, pull in the freshest Ukrainian one
        if (!hasUkrainian) {
            // the quota item obeys the same two rules as the rest: it used to bypass them, so on the days
            // it fired a therapist could open the feed and find three items from one journal
            queue.stream().filter(n -> json.read(n.getTags(), Json.STRINGS, List.of()).contains("uk"))
                    .filter(n -> !picked.contains(n))
                    .filter(n -> perSource.getOrDefault(n.getSource(), 0) < 2)
                    .filter(n -> !("PsyPost".equals(n.getSource()) && popularCount(picked) >= 1))
                    .findFirst()
                    .ifPresent(n -> { if (picked.size() >= 5) picked.removeLast(); picked.add(n); });
        }
        return picked;
    }

    private static int popularCount(List<NewsItem> picked) {
        return (int) picked.stream().filter(n -> "PsyPost".equals(n.getSource())).count();
    }

    /** One transaction per item, on the far side of its own model call. See `pick`. */
    private void summarizeAndStamp(List<NewsItem> picked, LocalDate day) {
        for (NewsItem n : picked) {
            var r = summarizer.summarize(n.getTitle(), n.getSummaryUk());
            n.setSummaryUk(r.summary().uk());
            n.setSummaryEn(r.summary().en());
            n.setPickedOn(day);
            tx.executeWithoutResult(status -> {
                news.save(n);
                if (r.fromModel() && r.inputTokens() > 0) {
                    var u = new AiUsage(null, null, r.model(), r.inputTokens(), r.outputTokens(),
                            ProtocolService.estimateCost(r.model(), r.inputTokens(), r.outputTokens()));
                    u.setScope("system");
                    usage.save(u);
                }
            });
        }
    }
}

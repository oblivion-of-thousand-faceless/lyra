package app.lyra.kabinet;

import app.lyra.kabinet.common.Json;
import app.lyra.kabinet.config.AppProperties;
import app.lyra.kabinet.feed.*;
import app.lyra.kabinet.session.AiUsageRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The collection jobs. Under test `jobs-enabled: false`, so the bean is never created —
 * we assemble it by hand, to exercise the logic itself rather than the schedule.
 */
class FeedJobsTest extends IntegrationTest {
    /** The practice plans and counts by this calendar; the JVM's disagrees for an hour or two each night. */
    private static final java.time.ZoneId KYIV = java.time.ZoneId.of("Europe/Kyiv");
    @Autowired EventClients clients;
    @Autowired RegionEventRepository events;
    @Autowired NewsItemRepository news;
    @Autowired NewsSummarizer summarizer;
    @Autowired AiUsageRepository usage;
    @Autowired AppProperties props;
    @Autowired Json json;
    @Autowired PlatformTransactionManager txManager;

    private FeedJobs jobs;

    @BeforeEach
    void jobs() {
        jobs = new FeedJobs(clients, events, news, summarizer, usage, props, json, txManager);
        news.deleteAll();
        events.deleteAll();
    }

    /** These two tables are shared by the whole run — leaving rows in them is leaving them for somebody else. */
    @org.junit.jupiter.api.AfterEach
    void clearSharedTables() {
        news.deleteAll();
        events.deleteAll();
    }

    private EventClients.Event alert(String id, String region) {
        return new EventClients.Event("alerts", id, region, "UA", "air_raid", region, "high", Instant.now());
    }

    @Test
    void quiet_sky_closes_open_alerts_but_a_silent_source_changes_nothing() {
        jobs.sync("alerts", List.of(alert("a1", "UA-63"), alert("a2", "UA-59")));
        assertThat(events.findAllBySourceAndEndedAtIsNull("alerts")).hasSize(2);

        // the source did not answer: silence on the network is no proof of silence in the sky
        jobs.sync("alerts", null);
        assertThat(events.findAllBySourceAndEndedAtIsNull("alerts")).hasSize(2);

        // the source answered "no alerts" — this is exactly what a quiet night looks like
        jobs.sync("alerts", List.of());
        assertThat(events.findAllBySourceAndEndedAtIsNull("alerts")).isEmpty();
        assertThat(events.findBySourceAndExternalId("alerts", "a1").orElseThrow().getEndedAt()).isNotNull();
    }

    @Test
    void a_returning_alert_reopens_the_same_row() {
        jobs.sync("alerts", List.of(alert("a1", "UA-63")));
        jobs.sync("alerts", List.of());
        jobs.sync("alerts", List.of(alert("a1", "UA-63")));

        var all = events.findAll().stream().filter(e -> "a1".equals(e.getExternalId())).toList();
        assertThat(all).hasSize(1);
        assertThat(all.getFirst().getEndedAt()).isNull();
    }

    @Test
    void the_daily_pick_holds_its_quotas() {
        // the queue is deliberately skewed: plenty of English from a single outlet, with the popular items on top
        for (int i = 0; i < 4; i++) queued("PsyPost", "en", 90, "Popular story " + i);
        for (int i = 0; i < 4; i++) queued("JAMA Psychiatry", "en", 80, "Trial number " + i);
        queued("НПА", "uk", 40, "Українська новина про КПТ");

        var picked = jobs.pick(LocalDate.now(KYIV));

        assertThat(picked).hasSizeLessThanOrEqualTo(5);
        assertThat(picked.stream().filter(n -> "PsyPost".equals(n.getSource())).count()).isEqualTo(1);
        assertThat(picked.stream().filter(n -> "JAMA Psychiatry".equals(n.getSource())).count()).isEqualTo(2);
        assertThat(picked.stream().map(NewsItem::getSource)).contains("НПА");
        assertThat(picked).allMatch(n -> n.getPickedOn() != null);
        // calling it again on the same day does not assemble the selection from scratch
        assertThat(jobs.pick(LocalDate.now(KYIV))).hasSameSizeAs(picked);
    }

    @Test
    void the_same_study_in_two_journals_is_stored_once() {
        var src = new FeedJobs.Source("JAMA Psychiatry", "u", "en", 0.9);
        var now = Instant.now();
        jobs.store(src, List.of(new SyndicationParser.Entry(
                "Randomized trial of cognitive behavioral therapy for depression",
                "https://jamanetwork.com/a?utm_source=rss", "doi:10.1001/jamapsychiatry.2026.0001", now)));
        // the same study in another journal: a different URL, the same DOI
        jobs.store(new FeedJobs.Source("Psychotherapy Research", "u", "en", 0.85), List.of(
                new SyndicationParser.Entry("Randomized trial of CBT for depression in adults",
                        "https://tandfonline.com/b", "doi:10.1001/jamapsychiatry.2026.0001", now)));

        assertThat(news.queued(now.minus(Duration.ofDays(1)))).hasSize(1);
        // tracking parameters are stripped from the URL before it is stored
        assertThat(news.existsByUrl("https://jamanetwork.com/a")).isTrue();
    }

    @Test
    void jobs_run_clean_when_every_source_is_off() {
        // under test the sources are switched off by empty URLs and a missing key: the job must run through without throwing
        jobs.pullNews();
        jobs.pullEvents();
        assertThat(news.count()).isZero();
        assertThat(events.count()).isZero();
    }

    private void queued(String source, String lang, int score, String title) {
        var n = new NewsItem();
        n.setSource(source);
        n.setUrl("https://example.org/" + Math.abs(title.hashCode()) + score);
        n.setTitle(title);
        n.setSummaryUk(title);
        n.setSummaryEn(title);
        n.setPublishedAt(Instant.now().minus(Duration.ofDays(1)));
        n.setScore(score);
        n.setTags(json.write(List.of(lang)));
        news.save(n);
    }
}

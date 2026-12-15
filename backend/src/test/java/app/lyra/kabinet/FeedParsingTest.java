package app.lyra.kabinet;

import app.lyra.kabinet.feed.EventClients;
import app.lyra.kabinet.feed.FeedJobs;
import app.lyra.kabinet.feed.NewsSummarizer;
import app.lyra.kabinet.feed.SyndicationParser;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The feed parsers against saved fixtures: the formats differ (RSS 2.0, RDF, Atom),
 * and none of them may bring down the collection of the remaining sources.
 */
class FeedParsingTest extends IntegrationTest {
    @Autowired EventClients clients;

    private String fixture(String name) throws Exception {
        try (var in = getClass().getResourceAsStream("/feed/" + name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void alerts_map_oblast_titles_to_region_codes() throws Exception {
        var events = clients.parseAlerts(fixture("alerts.json"));
        assertThat(events).hasSize(3);
        assertThat(events.get(0).regionCode()).isEqualTo("UA-63");
        // a district-level alert: the title names only the district, and the oblast appears in a separate field
        assertThat(events.get(1).regionCode()).isEqualTo("UA-12");
        assertThat(events.get(1).title()).isEqualTo("Нікопольський район");
        // a made-up oblast has no code, but it does not break the parsing of the rest either
        assertThat(events.get(2).regionCode()).isNull();
        assertThat(events.get(0).kind()).isEqualTo("air_raid");
        assertThat(events.get(0).startedAt()).isBefore(Instant.now());
    }

    @Test
    void gdacs_rss_gives_country_kind_and_severity() throws Exception {
        var events = clients.parseDisasters(fixture("gdacs.xml"));
        assertThat(events).hasSize(2);
        assertThat(events.get(0).countryCode()).isEqualTo("ES");
        assertThat(events.get(0).kind()).isEqualTo("earthquake");
        assertThat(events.get(0).severity()).isEqualTo("medium");
        assertThat(events.get(1).countryCode()).isEqualTo("PL");
        assertThat(events.get(1).kind()).isEqualTo("flood");
    }

    @Test
    void three_syndication_formats_parse_the_same_way() throws Exception {
        var rss = SyndicationParser.parse(fixture("rss2.xml"));
        assertThat(rss).hasSize(2);
        assertThat(rss.getFirst().title()).startsWith("Нове дослідження");
        // markup tags and entities are stripped out of the description
        assertThat(rss.getFirst().description()).doesNotContain("<p>").contains("Рандомізоване");

        var rdf = SyndicationParser.parse(fixture("rdf.xml"));
        assertThat(rdf).hasSize(1);
        assertThat(rdf.getFirst().published()).isBefore(Instant.now());

        var atom = SyndicationParser.parse(fixture("atom.xml"));
        assertThat(atom).hasSize(1);
        assertThat(atom.getFirst().link()).isEqualTo("https://www.cochrane.org/evidence/CD000000");

        // a malformed feed yields an empty list rather than an exception
        assertThat(SyndicationParser.parse("<rss><item><title>обрив")).isEmpty();
    }

    @Test
    void article_text_takes_real_paragraphs_and_skips_chrome() {
        String html = "<html><head><script>var x=1;</script><style>p{}</style></head><body>"
                + "<nav><p>Головна · Про нас · Контакти · ще багато посилань у навігації, які не є текстом статті</p></nav>"
                + "<p>Прийняти cookie? Ми використовуємо файли cookie, щоб покращити ваш досвід на сайті.</p>"
                + "<p>Коротко.</p>"
                + "<p>Рандомізоване дослідження за участю 240 дорослих показало, що вісім сесій поведінкової активації "
                + "дали таке саме зниження симптомів депресії, як шістнадцять сесій когнітивно-поведінкової терапії.</p>"
                + "<p>Автори зазначають, що <b>коротший</b> формат може зробити допомогу доступнішою там, де терапевтів бракує.</p>"
                + "<footer><p>© 2026 Видання. Усі права захищені. Політика конфіденційності та умови використання сайту.</p></footer>"
                + "</body></html>";
        String text = SyndicationParser.articleText(html);
        assertThat(text).startsWith("Рандомізоване дослідження").contains("коротший формат");
        assertThat(text).doesNotContain("cookie").doesNotContain("Контакти").doesNotContain("права захищені").doesNotContain("<b>");
        assertThat(SyndicationParser.articleText("")).isEmpty();
    }

    @Test
    void canonical_url_drops_trackers_and_doi_is_extracted() {
        assertThat(SyndicationParser.canonical("https://x.org/a?utm_source=rss&utm_medium=feed"))
                .isEqualTo("https://x.org/a");
        assertThat(SyndicationParser.canonical("https://x.org/a?id=7&fc=none")).isEqualTo("https://x.org/a?id=7");
        assertThat(SyndicationParser.doiOf("doi:10.1080/10503307.2026.1234567."))
                .isEqualTo("10.1080/10503307.2026.1234567");
        assertThat(SyndicationParser.doiOf("без ідентифікатора")).isNull();
    }

    @Test
    void similar_titles_are_treated_as_one_story() {
        var a = SyndicationParser.tokens("Randomized trial of psychotherapy for depression");
        var b = SyndicationParser.tokens("Randomized trial of psychotherapy for depression in adults");
        var c = SyndicationParser.tokens("Вебінар про роботу з горем");
        assertThat(SyndicationParser.jaccard(a, b)).isGreaterThanOrEqualTo(0.6);
        assertThat(SyndicationParser.jaccard(a, c)).isLessThan(0.6);
    }

    @Test
    void scoring_prefers_fresh_relevant_items_from_strong_sources() {
        var strong = new FeedJobs.Source("НПА", "u", "uk", 1.0);
        var weak = new FeedJobs.Source("PsyPost", "u", "en", 0.3);
        var fresh = new SyndicationParser.Entry("Дослідження КПТ при депресії", "l", "рандомізоване", Instant.now());
        var old = new SyndicationParser.Entry("Дослідження КПТ при депресії", "l", "рандомізоване",
                Instant.now().minus(java.time.Duration.ofDays(40)));
        var irrelevant = new SyndicationParser.Entry("Новини бухгалтерії", "l", "звітність", Instant.now());
        var animal = new SyndicationParser.Entry("CBT study in mice", "l", "animal model", Instant.now());

        assertThat(FeedJobs.score(strong, fresh)).isGreaterThan(FeedJobs.score(weak, fresh));
        assertThat(FeedJobs.score(strong, old)).isZero();
        assertThat(FeedJobs.score(strong, irrelevant)).isLessThan(FeedJobs.score(strong, fresh));
        assertThat(FeedJobs.score(strong, animal)).isZero();
    }

    @Test
    void summarizer_without_key_returns_original_text_not_invention() {
        var r = new NewsSummarizer(props()).summarize("Заголовок",
                "Перше речення опису. Друге речення опису. Третє речення, яке вже не потрібне.");
        assertThat(r.fromModel()).isFalse();
        assertThat(r.summary().uk()).contains("Перше речення").doesNotContain("Третє речення");
        assertThat(NewsSummarizer.fallback("Лише заголовок", "")).isEqualTo("Лише заголовок");
    }

    @Autowired app.lyra.kabinet.config.AppProperties properties;

    private app.lyra.kabinet.config.AppProperties props() {
        return properties;
    }

    @Test
    void source_without_a_key_is_off_not_silent_about_it() {
        // there is no alerts key under test: the source is switched off and returns null —
        // that means "nothing is known", not "there are no alerts", or else the job would be closing events it knows nothing about
        assertThat(clients.alerts()).isNull();
    }
}

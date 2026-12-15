package app.lyra.kabinet.feed;

import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.StringReader;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * One parser for every feed we need: RSS 2.0, RSS 1.0 (RDF, dc:date) and Atom.
 * The dates vary too: RFC 1123, ISO 8601 and Cochrane's own format "Fri, 2026-09-04 • 11:30".
 * No external libraries: a DOM with external entities disabled is enough.
 */
public final class SyndicationParser {
    private SyndicationParser() {}

    public record Entry(String title, String link, String description, Instant published) {}

    private static final Pattern DOI = Pattern.compile("10\\.\\d{4,}/\\S+");
    private static final List<DateTimeFormatter> DATES = List.of(
            DateTimeFormatter.RFC_1123_DATE_TIME,
            DateTimeFormatter.ISO_OFFSET_DATE_TIME,
            DateTimeFormatter.ISO_INSTANT,
            DateTimeFormatter.ofPattern("EEE, yyyy-MM-dd' • 'HH:mm", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ENGLISH),
            DateTimeFormatter.ISO_LOCAL_DATE);

    public static List<Entry> parse(String xml) {
        var out = new ArrayList<Entry>();
        if (xml == null || xml.isBlank()) return out;
        try {
            var f = DocumentBuilderFactory.newInstance();
            f.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            f.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setNamespaceAware(false);
            var doc = f.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
            collect(out, doc.getElementsByTagName("item"));
            collect(out, doc.getElementsByTagName("entry"));
        } catch (Exception e) {
            return out;   // a malformed feed must not break the collection from the remaining sources
        }
        return out;
    }

    private static void collect(List<Entry> out, NodeList nodes) {
        for (int i = 0; i < nodes.getLength(); i++) {
            if (!(nodes.item(i) instanceof Element el)) continue;
            String title = text(el, "title");
            String link = text(el, "link");
            if (link.isBlank()) link = attr(el, "link", "href");
            if (link.isBlank()) link = text(el, "guid");
            String desc = firstNonBlank(text(el, "content:encoded"), text(el, "description"),
                    text(el, "summary"), text(el, "content"));
            Instant published = date(firstNonBlank(text(el, "pubDate"), text(el, "dc:date"),
                    text(el, "published"), text(el, "updated")));
            if (!title.isBlank() && !link.isBlank() && published != null) {
                out.add(new Entry(clean(title), link.strip(), clean(desc), published));
            }
        }
    }

    private static final Pattern PARAGRAPH = Pattern.compile("(?is)<p[^>]*>(.*?)</p>");
    private static final Pattern NOISE = Pattern.compile("(?is)<(script|style|nav|header|footer|aside|noscript)[^>]*>.*?</\\1>");

    /**
     * The first paragraphs of the article from its page — for when the feed gave only a headline. Without a library:
     * we strip the scripts and the navigation and take paragraphs longer than 80 characters until we have about 600.
     * This is not a summary but an honest excerpt; the summary is the model's job, if there is an API key.
     */
    public static String articleText(String html) {
        if (html == null || html.isBlank()) return "";
        String body = NOISE.matcher(html).replaceAll(" ");
        var sb = new StringBuilder();
        var m = PARAGRAPH.matcher(body);
        while (m.find() && sb.length() < 600) {
            String para = clean(m.group(1));
            if (para.length() < 80) continue;                       // captions, buttons, cookie banners
            if (para.toLowerCase(Locale.ROOT).contains("cookie")) continue;
            sb.append(sb.isEmpty() ? "" : " ").append(para);
        }
        return sb.toString();
    }

    /** The canonical URL: without the trackers that PubMed and the newsletters attach to every link. */
    public static String canonical(String url) {
        int q = url.indexOf('?');
        if (q < 0) return url;
        var kept = new ArrayList<String>();
        for (String part : url.substring(q + 1).split("&")) {
            String key = part.contains("=") ? part.substring(0, part.indexOf('=')) : part;
            if (!key.startsWith("utm_") && !key.equals("fc") && !key.equals("ff") && !key.equals("ncid")) kept.add(part);
        }
        return kept.isEmpty() ? url.substring(0, q) : url.substring(0, q) + "?" + String.join("&", kept);
    }

    /** A DOI identifies a study unambiguously: the same paper in three publications is one record. */
    public static String doiOf(String... texts) {
        for (String t : texts) {
            if (t == null) continue;
            var m = DOI.matcher(t);
            if (m.find()) return m.group().replaceAll("[.,;)\\]]+$", "");
        }
        return null;
    }

    /** The headline without markup and filler words — for comparing similarity. */
    public static List<String> tokens(String title) {
        return List.of(title.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{Nd}\\s]", " ").split("\\s+")).stream()
                .filter(w -> w.length() > 3).distinct().toList();
    }

    public static double jaccard(List<String> a, List<String> b) {
        if (a.isEmpty() || b.isEmpty()) return 0;
        long common = a.stream().filter(b::contains).count();
        return (double) common / (a.size() + b.size() - common);
    }

    static String text(Element el, String tag) {
        NodeList n = el.getElementsByTagName(tag);
        for (int i = 0; i < n.getLength(); i++) {
            if (n.item(i).getParentNode() == el) return value(n.item(i));
        }
        return n.getLength() > 0 ? value(n.item(0)) : "";
    }

    private static String value(Node n) {
        String s = n.getTextContent();
        return s == null ? "" : s.strip();
    }

    private static String attr(Element el, String tag, String name) {
        NodeList n = el.getElementsByTagName(tag);
        return n.getLength() > 0 && n.item(0) instanceof Element e ? e.getAttribute(name).strip() : "";
    }

    private static String firstNonBlank(String... vals) {
        for (String v : vals) if (v != null && !v.isBlank()) return v;
        return "";
    }

    /** Tags, entities and excess whitespace: in feeds the descriptions often arrive as HTML. */
    static String clean(String s) {
        return s.replaceAll("<[^>]+>", " ").replace("&nbsp;", " ").replace("&amp;", "&")
                .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replaceAll("\\s+", " ").strip();
    }

    /**
     * The entry's date, or null when no format we know fits.
     *
     * It used to fall back to "now", and `FeedJobs.score` then gave that item the top freshness mark:
     * a two-year-old paper from a feed whose date format had changed was scored as the newest thing
     * in the queue, picked for the digest, and shown to every therapist with today's date on it. An
     * item whose date we cannot read is skipped instead — a source that goes quiet is a visible
     * problem, an old paper presented as this morning's is not.
     */
    static Instant date(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String s = raw.strip();
        for (var f : DATES) {
            try {
                return f == DateTimeFormatter.ISO_LOCAL_DATE
                        ? LocalDateTime.parse(s + "T00:00").toInstant(ZoneOffset.UTC)
                        : Instant.from(f.parse(s));
            } catch (Exception ignored) {
                try {
                    return LocalDateTime.parse(s, f).toInstant(ZoneOffset.UTC);
                } catch (Exception ignored2) { /* try the next format */ }
            }
        }
        return null;
    }
}

package app.lyra.kabinet.client;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;

/**
 * City → region code. Needed in order to link a client to events by location:
 * external sources (air raid alerts, natural disasters) speak in regions, while the therapist writes down a city.
 * The lookup table is static and deliberately short: regional capitals and large cities.
 * An unknown city yields null — that is fine, the client simply does not show up in location-based events.
 */
public final class RegionLookup {
    private RegionLookup() {}

    /** Ukrainian region codes, as used by the public air raid alert sources (UA-xx per ISO 3166-2). */
    private static final Map<String, String> UA = Map.ofEntries(
            Map.entry("київ", "UA-30"), Map.entry("kyiv", "UA-30"), Map.entry("kiev", "UA-30"),
            Map.entry("харків", "UA-63"), Map.entry("kharkiv", "UA-63"),
            Map.entry("одеса", "UA-51"), Map.entry("odesa", "UA-51"),
            Map.entry("дніпро", "UA-12"), Map.entry("dnipro", "UA-12"), Map.entry("кривий ріг", "UA-12"),
            Map.entry("львів", "UA-46"), Map.entry("lviv", "UA-46"),
            Map.entry("запоріжжя", "UA-23"), Map.entry("zaporizhzhia", "UA-23"),
            Map.entry("вінниця", "UA-05"), Map.entry("житомир", "UA-18"),
            Map.entry("івано-франківськ", "UA-26"), Map.entry("луцьк", "UA-07"),
            Map.entry("ужгород", "UA-21"), Map.entry("мукачево", "UA-21"),
            Map.entry("кропивницький", "UA-35"), Map.entry("миколаїв", "UA-48"),
            Map.entry("полтава", "UA-53"), Map.entry("кременчук", "UA-53"),
            Map.entry("рівне", "UA-56"), Map.entry("суми", "UA-59"),
            Map.entry("тернопіль", "UA-61"), Map.entry("херсон", "UA-65"),
            Map.entry("хмельницький", "UA-68"), Map.entry("черкаси", "UA-71"),
            Map.entry("чернівці", "UA-77"), Map.entry("чернігів", "UA-74"),
            Map.entry("донецьк", "UA-14"), Map.entry("маріуполь", "UA-14"), Map.entry("краматорськ", "UA-14"),
            Map.entry("луганськ", "UA-09"), Map.entry("сєвєродонецьк", "UA-09"),
            Map.entry("сімферополь", "UA-43"), Map.entry("севастополь", "UA-40"),
            Map.entry("біла церква", "UA-32"), Map.entry("бровари", "UA-32"), Map.entry("ірпінь", "UA-32"),
            Map.entry("буча", "UA-32"), Map.entry("бориспіль", "UA-32"));

    /** Region name → code. The alert sources speak in regions, not in cities. */
    private static final Map<String, String> OBLAST = Map.ofEntries(
            Map.entry("вінницька", "UA-05"), Map.entry("волинська", "UA-07"), Map.entry("дніпропетровська", "UA-12"),
            Map.entry("донецька", "UA-14"), Map.entry("житомирська", "UA-18"), Map.entry("закарпатська", "UA-21"),
            Map.entry("запорізька", "UA-23"), Map.entry("івано-франківська", "UA-26"), Map.entry("київська", "UA-32"),
            Map.entry("м. київ", "UA-30"), Map.entry("київ", "UA-30"), Map.entry("кіровоградська", "UA-35"),
            Map.entry("луганська", "UA-09"), Map.entry("львівська", "UA-46"), Map.entry("миколаївська", "UA-48"),
            Map.entry("одеська", "UA-51"), Map.entry("полтавська", "UA-53"), Map.entry("рівненська", "UA-56"),
            Map.entry("сумська", "UA-59"), Map.entry("тернопільська", "UA-61"), Map.entry("харківська", "UA-63"),
            Map.entry("херсонська", "UA-65"), Map.entry("хмельницька", "UA-68"), Map.entry("черкаська", "UA-71"),
            Map.entry("чернівецька", "UA-77"), Map.entry("чернігівська", "UA-74"),
            Map.entry("автономна республіка крим", "UA-43"), Map.entry("м. севастополь", "UA-40"));

    /** "Харківська область" → UA-63. An unknown name → null. */
    public static String regionOfOblast(String title) {
        if (title == null || title.isBlank()) return null;
        String n = normalize(title).replace(" область", "").replace(" обл.", "").strip();
        return OBLAST.get(n);
    }

    /** Empty or unknown → null. Case, apostrophes and extra whitespace do not matter. */
    public static String regionOf(String city, String countryCode) {
        if (city == null || city.isBlank() || !"UA".equalsIgnoreCase(countryCode)) return null;
        return UA.get(normalize(city));
    }

    static String normalize(String s) {
        String n = Normalizer.normalize(s.strip().toLowerCase(Locale.ROOT), Normalizer.Form.NFC);
        return n.replace('ʼ', '\'').replace('’', '\'').replaceAll("\\s+", " ");
    }
}

package app.lyra.kabinet.settings;

import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.common.Json;
import app.lyra.kabinet.therapist.Therapist;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * The therapist's settings in a single jsonb. The keys are an allowlist: unknown ones are ignored,
 * so the frontend can send the whole object without cluttering up the server.
 */
@Service
public class SettingsService {
    static final Set<String> KEYS = Set.of(
            "default_session_min", "default_fee", "currency", "default_template",
            "work_start", "work_end", "work_days", "reminder_hours", "retention_months",
            "theme", "portal_display_name", "ai_enabled", "timezone",
            "attention_score_delta", "attention_low_mood_count", "attention_low_mood_max",
            "attention_low_mood_days", "attention_no_session_days", "attention_quiet_days",
            "attention_quiet_enabled", "attention_events_enabled",
            "portal_self_change", "portal_change_window_hours");

    public static final Map<String, Object> DEFAULTS = Map.ofEntries(
            Map.entry("default_session_min", 50), Map.entry("default_fee", 0),
            Map.entry("currency", "UAH"), Map.entry("default_template", "protocol"),
            Map.entry("work_start", "09:00"), Map.entry("work_end", "19:00"),
            Map.entry("work_days", java.util.List.of(1, 2, 3, 4, 5)), Map.entry("reminder_hours", 24),
            Map.entry("retention_months", 36), Map.entry("theme", "system"),
            Map.entry("portal_display_name", ""), Map.entry("ai_enabled", true), Map.entry("timezone", "Europe/Kyiv"),
            // thresholds for the attention rules: the defaults are evidence-based (5 points is a reliable change on the PHQ-9/GAD-7 measures)
            Map.entry("attention_score_delta", 5), Map.entry("attention_low_mood_count", 3),
            Map.entry("attention_low_mood_max", 2), Map.entry("attention_low_mood_days", 5),
            Map.entry("attention_no_session_days", 30), Map.entry("attention_quiet_days", 14),
            Map.entry("attention_quiet_enabled", true), Map.entry("attention_events_enabled", true),
            // the client's own side of the schedule: whether they may move a meeting themselves, and
            // how long before it the door closes (Jane's range is 24 hours to a week)
            Map.entry("portal_self_change", true), Map.entry("portal_change_window_hours", 24));

    private final Json json;

    /**
     * Today, in the practice's own calendar.
     *
     * `LocalDate.now()` is the server's calendar, and for an hour or two every night the two disagree: a
     * session created at 00:30 in Kyiv from a server in Lisbon was filed under the previous day, and so
     * was the payment recorded with it. Anything dated «today» goes through here.
     */
    public java.time.LocalDate today(Therapist t) {
        try {
            return java.time.LocalDate.now(java.time.ZoneId.of(String.valueOf(read(t).getOrDefault("timezone", "Europe/Kyiv"))));
        } catch (Exception e) {
            return java.time.LocalDate.now(java.time.ZoneId.of("Europe/Kyiv"));
        }
    }

    public SettingsService(Json json) {
        this.json = json;
    }

    /**
     * Validation arrived with V15; rows written before it did not go back and fix themselves. A stored
     * `"99:99"` or `"Not/AZone"` is parsed on the portal's read path, on the schedule's, and in the
     * reminder job — one bad row and every client portal of that practice answered 500. A setting we
     * cannot read is a setting that is not there: the default stands, and the therapist can put it
     * right from the screen instead of the screen refusing to open.
     */
    public Map<String, Object> read(Therapist t) {
        var out = new LinkedHashMap<String, Object>(DEFAULTS);
        out.putAll(json.read(t.getSettings(), Json.MAP, Map.of()));
        sane(out, "timezone", v -> java.time.ZoneId.of(String.valueOf(v)));
        sane(out, "work_start", v -> java.time.LocalTime.parse(String.valueOf(v)));
        sane(out, "work_end", v -> java.time.LocalTime.parse(String.valueOf(v)));
        var open = java.time.LocalTime.parse(String.valueOf(out.get("work_start")));
        var close = java.time.LocalTime.parse(String.valueOf(out.get("work_end")));
        if (!open.isBefore(close)) {
            out.put("work_start", DEFAULTS.get("work_start"));
            out.put("work_end", DEFAULTS.get("work_end"));
        }
        return out;
    }

    private static void sane(Map<String, Object> out, String key, java.util.function.Consumer<Object> parse) {
        try { parse.accept(out.get(key)); }
        catch (RuntimeException e) { out.put(key, DEFAULTS.get(key)); }
    }

    public Map<String, Object> merge(Therapist t, Map<String, Object> patch) {
        var current = new LinkedHashMap<>(json.read(t.getSettings(), Json.MAP, Map.of()));
        for (var e : patch.entrySet()) {
            if (!KEYS.contains(e.getKey())) continue;
            validate(e.getKey(), e.getValue());
            current.put(e.getKey(), e.getValue());
        }
        // and the two of them have to make sense together, not only one at a time. Read through the
        // sanitised view, so a therapist patching an unrelated key is not refused because of a stored
        // value they never sent — an error naming a field they did not touch is not an error they can act on
        var view = read(t);
        view.putAll(current);
        sane(view, "work_start", v -> java.time.LocalTime.parse(String.valueOf(v)));
        sane(view, "work_end", v -> java.time.LocalTime.parse(String.valueOf(v)));
        var open = java.time.LocalTime.parse(String.valueOf(view.get("work_start")));
        var close = java.time.LocalTime.parse(String.valueOf(view.get("work_end")));
        if (!open.isBefore(close)) throw ApiException.unprocessable("work_end: must be after work_start");
        t.setSettings(json.write(current));
        return read(t);
    }

    private static void validate(String key, Object v) {
        switch (key) {
            case "default_session_min" -> { if (!(v instanceof Number n) || n.intValue() < 5 || n.intValue() > 600) throw ApiException.unprocessable(key); }
            case "reminder_hours" -> { if (!(v instanceof Number n) || n.intValue() < 1 || n.intValue() > 168) throw ApiException.unprocessable(key); }
            case "retention_months" -> { if (!(v instanceof Number n) || n.intValue() < 1 || n.intValue() > 240) throw ApiException.unprocessable(key); }
            case "default_template" -> { if (!app.lyra.kabinet.session.NoteTemplates.known(String.valueOf(v))) throw ApiException.unprocessable(key); }
            // Every look the product offers, not only the three modes. A skin *is* a theme here — the
            // contract says so — and this list was never widened when the skins arrived, so choosing one
            // answered 422 and the therapist was told their appearance was an invalid value. The choice
            // then lived only in that browser's storage and never followed them to another device.
            case "theme" -> {
                if (!String.valueOf(v).matches("light|dark|system|night|cyber|forest|paws")) {
                    throw ApiException.unprocessable(key + ": invalid_value");
                }
            }
            case "currency" -> { if (!String.valueOf(v).matches("[A-Z]{3}")) throw ApiException.unprocessable(key); }
            // A setting that cannot be parsed later is not a setting, it is a time bomb: an unchecked
            // zone or a "99:99" saved here used to make every one of this therapist's client portals
            // answer 500, with nothing anywhere to say why.
            case "work_start", "work_end" -> {
                try { java.time.LocalTime.parse(String.valueOf(v)); }
                catch (RuntimeException e) { throw ApiException.unprocessable(key + ": HH:MM"); }
            }
            case "timezone" -> {
                if (!java.time.ZoneId.getAvailableZoneIds().contains(String.valueOf(v))) {
                    throw ApiException.unprocessable(key + ": unknown zone");
                }
            }
            case "work_days" -> {
                if (!(v instanceof java.util.List<?> list) || list.isEmpty()) throw ApiException.unprocessable(key);
                for (Object d : list) {
                    if (!(d instanceof Number n) || n.intValue() < 1 || n.intValue() > 7) throw ApiException.unprocessable(key);
                }
            }
            case "attention_score_delta" -> range(key, v, 1, 27);
            case "attention_low_mood_count" -> range(key, v, 2, 7);
            case "attention_low_mood_max" -> range(key, v, 1, 3);
            case "attention_low_mood_days" -> range(key, v, 1, 30);
            case "attention_no_session_days" -> range(key, v, 7, 180);
            case "attention_quiet_days" -> range(key, v, 3, 90);
            case "attention_quiet_enabled", "attention_events_enabled", "ai_enabled", "portal_self_change" -> {
                if (!(v instanceof Boolean)) throw ApiException.unprocessable(key);
            }
            case "portal_change_window_hours" -> range(key, v, 24, 168);
            // this one is interpolated into the reminder emails a client receives, so it is bounded
            // like any other text the product sends on somebody's behalf
            case "portal_display_name" -> {
                if (String.valueOf(v).length() > 80) throw ApiException.unprocessable(key + ": too long");
            }
            case "default_fee" -> {
                if (!(v instanceof Number n) || n.doubleValue() < 0 || n.doubleValue() > 1_000_000) throw ApiException.unprocessable(key);
            }
            default -> { }
        }
    }

    private static void range(String key, Object v, int min, int max) {
        if (!(v instanceof Number n) || n.doubleValue() != n.intValue()
                || n.intValue() < min || n.intValue() > max) throw ApiException.unprocessable(key);
    }

    public boolean boolOf(Map<String, Object> s, String key) {
        Object v = s.get(key);
        return v instanceof Boolean b ? b : Boolean.TRUE.equals(DEFAULTS.get(key));
    }

    public int intOf(Map<String, Object> s, String key) {
        Object v = s.get(key);
        return v instanceof Number n ? n.intValue() : ((Number) DEFAULTS.get(key)).intValue();
    }
}

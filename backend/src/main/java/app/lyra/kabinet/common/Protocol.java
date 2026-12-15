package app.lyra.kabinet.common;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The six sections of the protocol. Stored as a JSON map rather than as six columns:
 * the set of sections will still change after the interviews, and we do not want a migration for every change.
 */
public final class Protocol {
    public static final List<String> KEYS = List.of(
            "discussed", "state", "changes", "hypotheses", "next_steps", "homework_draft");

    private Protocol() {}

    public static Map<String, String> empty() {
        var m = new LinkedHashMap<String, String>();
        KEYS.forEach(k -> m.put(k, ""));
        return m;
    }

    /** Known keys only, trimmed strings only — whatever comes back from the model or from a form. */
    public static Map<String, String> normalize(Map<String, ?> raw) {
        var out = empty();
        if (raw == null) return out;
        for (String k : KEYS) {
            Object v = raw.get(k);
            if (v instanceof List<?> list) {
                v = String.join("\n", list.stream().map(String::valueOf).toList());
            }
            out.put(k, v == null ? "" : String.valueOf(v).strip());
        }
        return out;
    }

    public static boolean isBlank(Map<String, String> p) {
        return p == null || p.values().stream().allMatch(v -> v == null || v.isBlank());
    }
}

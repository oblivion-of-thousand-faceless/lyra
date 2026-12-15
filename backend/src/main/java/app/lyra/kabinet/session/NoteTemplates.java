package app.lyra.kabinet.session;

import app.lyra.kabinet.common.ApiException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Session note templates. Our own "Protocol" (from the vault) plus the industry-standard SOAP / DAP / BIRP
 * that therapists know from TherapyNotes/Upheal. A template = an ordered list
 * of section keys; the display names live in the frontend (i18n), only the keys are here.
 */
public final class NoteTemplates {
    private NoteTemplates() {}

    public static final Map<String, List<String>> TEMPLATES = Map.of(
            "protocol", List.of("discussed", "state", "changes", "hypotheses", "next_steps", "homework_draft"),
            "soap", List.of("subjective", "objective", "assessment", "plan", "homework_draft"),
            "dap", List.of("data", "assessment", "plan", "homework_draft"),
            "birp", List.of("behavior", "intervention", "response", "plan", "homework_draft"));

    /** Each template's "what next" section: the only one that looks forward, and the one that is needed before a session. */
    public static String planKey(String template) {
        return "protocol".equals(template == null ? "protocol" : template) ? "next_steps" : "plan";
    }

    public static List<String> keys(String template) {
        List<String> keys = TEMPLATES.get(template == null ? "protocol" : template);
        if (keys == null) throw ApiException.unprocessable("unknown note template");
        return keys;
    }

    public static boolean known(String template) {
        return template != null && TEMPLATES.containsKey(template);
    }

    public static Map<String, String> empty(String template) {
        var m = new LinkedHashMap<String, String>();
        keys(template).forEach(k -> m.put(k, ""));
        return m;
    }

    /** Template keys only, trimmed strings only — whatever comes back from the model or from a form. */
    public static Map<String, String> normalize(String template, Map<String, ?> raw) {
        var out = empty(template);
        if (raw == null) return out;
        for (String k : keys(template)) {
            Object v = raw.get(k);
            if (v instanceof List<?> list) v = String.join("\n", list.stream().map(String::valueOf).toList());
            out.put(k, v == null ? "" : String.valueOf(v).strip());
        }
        return out;
    }

    public static boolean isBlank(Map<String, String> sections) {
        return sections == null || sections.values().stream().allMatch(v -> v == null || v.isBlank());
    }
}

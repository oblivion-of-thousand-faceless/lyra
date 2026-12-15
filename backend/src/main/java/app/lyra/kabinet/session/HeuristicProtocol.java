package app.lyra.kabinet.session;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The fallback without AI: it sorts the raw notes by markers at the start of a line
 * ("стан:", "гіпотеза:", "домашка —"), and everything else goes into the template's first section.
 * Worse than the model, but the product stays usable: the therapist edits the note by hand anyway.
 * For SOAP/DAP/BIRP the markers map onto the corresponding sections.
 */
public final class HeuristicProtocol {
    private HeuristicProtocol() {}

    private record Cue(String key, Pattern pattern) {}

    private static final int F = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    // Order matters: the first match wins.
    private static final List<Cue> CUES = List.of(
            new Cue("homework_draft", Pattern.compile("^(домаш|дз\\b|homework|завданн|task)", F)),
            new Cue("next_steps", Pattern.compile("^(далі|наступн|план|next|наступного разу|перевірити)", F)),
            new Cue("hypotheses", Pattern.compile("^(гіпотез|припущ|можливо|схоже|hypothes|maybe|seems)", F)),
            new Cue("changes", Pattern.compile("^(змін|з минулого|порівняно|прогрес|краще|гірше|change|since last|progress)", F)),
            new Cue("state", Pattern.compile("^(стан|настрій|емоц|тривог|сон|state|mood|anxious|sleep)", F)),
            new Cue("intervention", Pattern.compile("^(інтервенц|техніка|застосув|intervention|technique)", F)),
            new Cue("response", Pattern.compile("^(реакц|відповід|response|reaction)", F)));
    private static final Pattern SPLIT = Pattern.compile("[\\n;]+|(?<=[.!?])\\s+(?=[\\p{Lu}])");
    private static final Pattern PREFIX = Pattern.compile("^[^:—\\-]*[:—\\-]\\s*");
    private static final Pattern HAS_SEP = Pattern.compile("[:—\\-]");

    /** Where a semantic protocol category goes in each template. */
    private static final Map<String, Map<String, String>> MAP = Map.of(
            "protocol", Map.of(),
            "soap", Map.of("discussed", "subjective", "state", "objective", "changes", "assessment", "hypotheses", "assessment",
                    "next_steps", "plan", "intervention", "plan", "response", "objective"),
            "dap", Map.of("discussed", "data", "state", "data", "changes", "assessment", "hypotheses", "assessment",
                    "next_steps", "plan", "intervention", "plan", "response", "data"),
            "birp", Map.of("discussed", "behavior", "state", "behavior", "changes", "response", "hypotheses", "response",
                    "next_steps", "plan", "intervention", "intervention", "response", "response"));

    public static Map<String, String> structure(String raw) {
        return structure("protocol", raw);
    }

    public static Map<String, String> structure(String template, String raw) {
        List<String> keys = NoteTemplates.keys(template);
        Map<String, String> remap = MAP.getOrDefault(template, Map.of());
        Map<String, List<String>> buckets = new LinkedHashMap<>();
        keys.forEach(k -> buckets.put(k, new ArrayList<>()));
        for (String piece : SPLIT.split(raw == null ? "" : raw)) {
            String line = piece.strip().replaceAll("^[-•*\\s]+", "").strip();
            if (line.isEmpty()) continue;
            String key = "discussed";
            String value = line;
            for (Cue cue : CUES) {
                if (cue.pattern().matcher(line).find()) {
                    key = cue.key();
                    String head = line.substring(0, Math.min(25, line.length()));
                    if (HAS_SEP.matcher(head).find()) {
                        String cleaned = PREFIX.matcher(line).replaceFirst("").strip();
                        value = cleaned.isEmpty() ? line : cleaned;
                    }
                    break;
                }
            }
            String target = keys.contains(key) ? key : remap.getOrDefault(key, keys.getFirst());
            if (!keys.contains(target)) target = keys.getFirst();
            buckets.get(target).add(value);
        }
        var out = new LinkedHashMap<String, String>();
        buckets.forEach((k, v) -> out.put(k, String.join("\n", v)));
        return out;
    }
}

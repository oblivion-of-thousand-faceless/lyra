package app.lyra.kabinet.session;

import java.util.Map;

/** A provider of the structured note (LLM). Swapped out in tests. */
public interface ProtocolGenerator {
    record Result(Map<String, String> protocol, String model, int inputTokens, int outputTokens) {}

    /** The "golden thread" context: the previous session, the active goals, the latest measures. Empty strings are fine. */
    record Context(String previousSession, String goals, String measures) {}

    boolean enabled();

    /** Throws on any failure — the orchestrator then switches to the heuristic. */
    Result generate(String template, String rawNotes, String lang, Context context);
}

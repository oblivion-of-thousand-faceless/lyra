package app.lyra.kabinet.session;

import app.lyra.kabinet.common.ApiException;
import app.lyra.kabinet.config.AppProperties;
import app.lyra.kabinet.therapist.Therapist;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;

/**
 * Orchestration: the LLM if there is a key and the monthly limit is not exhausted; otherwise the heuristic.
 * Any failure of the model also leads to the heuristic: generation must not break the session.
 */
@Service
public class ProtocolService {
    private static final Logger log = LoggerFactory.getLogger(ProtocolService.class);

    /** Prices per 1M tokens (input, output). An unknown model is counted as the most expensive one — so the limit kicks in earlier. */
    static final Map<String, double[]> PRICES = Map.of(
            "claude-haiku-4-5", new double[]{1.0, 5.0},
            "claude-sonnet-5", new double[]{2.0, 10.0},
            "claude-opus-5", new double[]{5.0, 25.0});
    static final double[] MAX_PRICE = {5.0, 25.0};

    public record Generated(Map<String, String> protocol, String source, String reason) {}

    private final ProtocolGenerator generator;
    private final AiUsageRepository usage;
    private final AppProperties.Ai ai;

    public ProtocolService(ProtocolGenerator generator, AiUsageRepository usage, AppProperties props) {
        this.generator = generator;
        this.usage = usage;
        this.ai = props.ai();
    }

    public static double estimateCost(String model, int in, int out) {
        double[] p = MAX_PRICE;
        for (var e : PRICES.entrySet()) {
            if (model.startsWith(e.getKey())) p = e.getValue();
        }
        return in / 1e6 * p[0] + out / 1e6 * p[1];
    }

    public double monthSpend(Long therapistId) {
        var start = LocalDate.now(ZoneOffset.UTC).withDayOfMonth(1).atStartOfDay(ZoneOffset.UTC).toInstant();
        return usage.spentSince(therapistId, start);
    }

    public Generated generate(Therapist therapist, TherapySession session, String raw, ProtocolGenerator.Context ctx, boolean aiAllowed) {
        String template = session.getTemplate();
        if (raw.length() > ai.maxInputChars()) throw ApiException.unprocessable("notes too long");
        // the therapist's own choice is the reason, before ours: "you switched this off" is the true answer
        // when they did, and it is also the only way a test can tell the two apart — with no key configured
        // the old order answered `no_key` always, so the `ai_enabled` branch was unobservable
        if (!aiAllowed) return new Generated(HeuristicProtocol.structure(template, raw), "heuristic", "ai_disabled");
        if (!generator.enabled()) return new Generated(HeuristicProtocol.structure(template, raw), "heuristic", "no_key");
        if (monthSpend(therapist.getId()) >= ai.monthlyCapUsd()) {
            return new Generated(HeuristicProtocol.structure(template, raw), "heuristic", "cap_reached");
        }
        ProtocolGenerator.Result r;
        try {
            r = generator.generate(template, raw, therapist.getLang(), ctx);
        } catch (Exception e) {
            log.warn("llm protocol failed: {}", e.toString());
            return new Generated(HeuristicProtocol.structure(template, raw), "heuristic", "llm_failed");
        }
        usage.save(new AiUsage(therapist.getId(), session.getId(), r.model(), r.inputTokens(), r.outputTokens(),
                estimateCost(r.model(), r.inputTokens(), r.outputTokens())));
        return new Generated(NoteTemplates.normalize(template, r.protocol()), "llm", "");
    }
}

package app.lyra.kabinet.session;

import app.lyra.kabinet.config.AppProperties;
import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.StructuredMessage;
import com.anthropic.models.messages.StructuredMessageCreateParams;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The note comes from the official Anthropic SDK with structured output: the schema is derived
 * from the template's record class, so there is no text to parse.
 *
 * What makes this different from competitors' "AI notes" (single-session, formulaic):
 * the prompt carries the "golden thread" context — a short summary of the previous session,
 * the active goals and the latest measures. The model sees the arc of treatment, not one episode.
 * Only what the THERAPIST wrote goes in; the client's voice never reaches this.
 */
@Component
public class AnthropicProtocolGenerator implements ProtocolGenerator {
    static final Map<String, String> SYSTEM = Map.of(
            "uk", "Ти асистент психотерапевта. На вхід — сирі нотатки ТЕРАПЕВТА після сесії (тези, диктовка) "
                    + "і контекст лікування (попередня сесія, цілі, шкали), якщо він є. Склади структуровану нотатку сесії "
                    + "у заданому форматі. Пиши стисло, тезами, українською, від імені терапевта, нічого не вигадуй: "
                    + "якщо для розділу немає матеріалу — лиши порожній рядок. Де доречно, повʼязуй з цілями. "
                    + "homework_draft — чернетка домашнього завдання для клієнта, простою мовою, 1–3 пункти, кожен з нового рядка.",
            "en", "You assist a psychotherapist. Input: the THERAPIST's raw post-session notes (bullet points, dictation) "
                    + "plus treatment context (previous session, goals, measures) when available. Produce a structured session note "
                    + "in the requested format. Be concise, bullet-style, in English, in the therapist's voice, invent nothing: "
                    + "leave a section empty when there is no material. Link to goals where relevant. "
                    + "homework_draft is a plain-language draft of the client's homework, 1–3 items, one per line.");

    public record ProtocolDto(@JsonProperty("discussed") String discussed, @JsonProperty("state") String state,
                              @JsonProperty("changes") String changes, @JsonProperty("hypotheses") String hypotheses,
                              @JsonProperty("next_steps") String nextSteps, @JsonProperty("homework_draft") String homeworkDraft) {}

    public record SoapDto(@JsonProperty("subjective") String subjective, @JsonProperty("objective") String objective,
                          @JsonProperty("assessment") String assessment, @JsonProperty("plan") String plan,
                          @JsonProperty("homework_draft") String homeworkDraft) {}

    public record DapDto(@JsonProperty("data") String data, @JsonProperty("assessment") String assessment,
                         @JsonProperty("plan") String plan, @JsonProperty("homework_draft") String homeworkDraft) {}

    public record BirpDto(@JsonProperty("behavior") String behavior, @JsonProperty("intervention") String intervention,
                          @JsonProperty("response") String response, @JsonProperty("plan") String plan,
                          @JsonProperty("homework_draft") String homeworkDraft) {}

    private final AppProperties.Ai ai;
    private volatile AnthropicClient client;

    public AnthropicProtocolGenerator(AppProperties props) {
        this.ai = props.ai();
    }

    @Override
    public boolean enabled() {
        return ai.enabled();
    }

    private AnthropicClient client() {
        // a timeout, because the SDK's default is generous and two retries multiply it: a therapist
        // waiting on the model must fail over to the local structuring, not sit there
        if (client == null) {
            client = AnthropicOkHttpClient.builder().apiKey(ai.apiKey()).maxRetries(2)
                    .timeout(java.time.Duration.ofSeconds(45)).build();
        }
        return client;
    }

    static String userMessage(String rawNotes, Context ctx, String lang) {
        boolean uk = !"en".equals(lang);
        var sb = new StringBuilder();
        if (ctx != null) {
            if (!blank(ctx.previousSession())) sb.append(uk ? "## Попередня сесія\n" : "## Previous session\n").append(ctx.previousSession()).append("\n\n");
            if (!blank(ctx.goals())) sb.append(uk ? "## Цілі лікування\n" : "## Treatment goals\n").append(ctx.goals()).append("\n\n");
            if (!blank(ctx.measures())) sb.append(uk ? "## Останні шкали\n" : "## Recent measures\n").append(ctx.measures()).append("\n\n");
        }
        sb.append(uk ? "## Нотатки терапевта після цієї сесії\n" : "## Therapist's notes after this session\n").append(rawNotes);
        return sb.toString();
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    @Override
    public Result generate(String template, String rawNotes, String lang, Context context) {
        Class<?> dto = switch (template) {
            case "soap" -> SoapDto.class;
            case "dap" -> DapDto.class;
            case "birp" -> BirpDto.class;
            default -> ProtocolDto.class;
        };
        return call(dto, template, rawNotes, lang, context);
    }

    private <T> Result call(Class<T> dto, String template, String rawNotes, String lang, Context context) {
        StructuredMessageCreateParams<T> params = MessageCreateParams.builder()
                .model(ai.model())
                .maxTokens(2000L)
                .system(SYSTEM.getOrDefault(lang, SYSTEM.get("uk")))
                .outputConfig(dto)
                .addUserMessage(userMessage(rawNotes, context, lang))
                .build();
        StructuredMessage<T> response = client().messages().create(params);
        if (response.stopReason().map(r -> r.equals(StopReason.REFUSAL)).orElse(false)) {
            throw new IllegalStateException("model refused");
        }
        T parsed = response.content().stream().flatMap(cb -> cb.text().stream()).map(t -> t.text()).findFirst()
                .orElseThrow(() -> new IllegalStateException("no text block"));
        return new Result(NoteTemplates.normalize(template, toMap(parsed)), response.model().toString(),
                (int) response.usage().inputTokens(), (int) response.usage().outputTokens());
    }

    static Map<String, String> toMap(Object dto) {
        var m = new LinkedHashMap<String, String>();
        for (var c : dto.getClass().getRecordComponents()) {
            JsonProperty jp = c.getAccessor().getAnnotation(JsonProperty.class);
            String key = jp == null ? c.getName() : jp.value();
            try {
                Object v = c.getAccessor().invoke(dto);
                m.put(key, v == null ? "" : String.valueOf(v));
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }
        return m;
    }
}

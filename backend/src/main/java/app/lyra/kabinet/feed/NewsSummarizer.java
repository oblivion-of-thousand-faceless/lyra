package app.lyra.kabinet.feed;

import app.lyra.kabinet.config.AppProperties;
import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.models.messages.MessageCreateParams;
import com.anthropic.models.messages.StructuredMessage;
import com.anthropic.models.messages.StructuredMessageCreateParams;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Two sentences about a news item, in Ukrainian and in English. The feed is shared by all therapists,
 * so this is one call a day for the whole product rather than one per therapist: the $2 per-therapist limit is left untouched.
 * Without an API key the fallback takes over — the first sentence of the original, nothing invented.
 */
@Component
public class NewsSummarizer {
    private static final Logger log = LoggerFactory.getLogger(NewsSummarizer.class);
    private static final String SYSTEM = """
            Ти редактор стрічки новин для психотерапевтів. На вхід — заголовок і опис публікації.
            Поверни два стислі перекази по два речення: uk українською, en англійською.
            Тільки те, що є в тексті: жодних припущень, оцінок і порад. Якщо це дослідження —
            скажи, що саме досліджували і що знайшли. Без вступів на кшталт «у статті йдеться».""";

    public record Summary(@JsonProperty("uk") String uk, @JsonProperty("en") String en) {}

    private final AppProperties.Ai ai;
    private volatile AnthropicClient client;

    public NewsSummarizer(AppProperties props) {
        this.ai = props.ai();
    }

    public boolean enabled() {
        return ai.enabled();
    }

    /** The result together with its cost, so the job can record it in ai_usage with scope=system. */
    public record Result(Summary summary, String model, int inputTokens, int outputTokens, boolean fromModel) {}

    public Result summarize(String title, String description) {
        String fallbackText = fallback(title, description);
        if (!enabled()) return new Result(new Summary(fallbackText, fallbackText), "", 0, 0, false);
        try {
            StructuredMessageCreateParams<Summary> params = MessageCreateParams.builder()
                    .model(ai.model())
                    .maxTokens(400L)
                    .system(SYSTEM)
                    .outputConfig(Summary.class)
                    .addUserMessage(title + "\n\n" + description)
                    .build();
            StructuredMessage<Summary> r = client().messages().create(params);
            Summary s = r.content().stream().flatMap(cb -> cb.text().stream()).map(t -> t.text()).findFirst()
                    .orElseThrow(() -> new IllegalStateException("no text block"));
            return new Result(s, r.model().toString(), (int) r.usage().inputTokens(), (int) r.usage().outputTokens(), true);
        } catch (Exception e) {
            log.warn("news summarizer failed: {}", e.toString());
            return new Result(new Summary(fallbackText, fallbackText), "", 0, 0, false);
        }
    }

    /**
     * Whether this is really text and not a publisher's boilerplate line ("Volume 36, Issue 7, Page 1193-1206").
     * At least eight words, and it must not start with a volume number.
     */
    public static boolean looksLikeText(String s) {
        if (s == null) return false;
        String t = s.strip();
        if (t.length() < 40 || t.split("\\s+").length < 8) return false;
        return !t.matches("(?is)^(volume|vol\\.|issue|no\\.)\\s*\\d.*");
    }

    /** Without the model: the first two sentences of the description, no longer than 320 characters. We invent nothing. */
    public static String fallback(String title, String description) {
        // a "." or a couple of words in place of a description do show up in publishers' feeds — that is not text but a placeholder
        String text = looksLikeText(description) ? description : title;
        var sb = new StringBuilder();
        int taken = 0;
        for (String sentence : text.split("(?<=[.!?])\\s+")) {
            String s = sentence.strip();
            if (s.isEmpty()) continue;
            if (taken == 2 || (taken > 0 && sb.length() + s.length() > 320)) break;
            sb.append(sb.isEmpty() ? "" : " ").append(s);
            taken++;
        }
        return sb.isEmpty() ? title : sb.toString();
    }

    private AnthropicClient client() {
        if (client == null) client = AnthropicOkHttpClient.builder().apiKey(ai.apiKey()).maxRetries(1).build();
        return client;
    }
}

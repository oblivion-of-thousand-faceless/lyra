package app.lyra.kabinet;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The two languages must not drift apart: a key added to uk and forgotten in en
 * is only visible on that one screen, in that one language — which in practice means never.
 */
class I18nParityTest {
    static final Path DIR = Path.of("..", "frontend", "src", "i18n");
    static final Pattern PLACEHOLDER = Pattern.compile("\\{[a-z]+}");

    private static JsonNode read(String lang) throws Exception {
        return JsonMapper.builder().build().readTree(Files.readString(DIR.resolve(lang + ".json")));
    }

    @Test
    void uk_and_en_have_the_same_keys_and_no_empty_values() throws Exception {
        JsonNode uk = read("uk"), en = read("en");
        Set<String> ukKeys = new HashSet<>(), enKeys = new HashSet<>();
        uk.propertyNames().forEach(ukKeys::add);
        en.propertyNames().forEach(enKeys::add);
        assertThat(ukKeys).isNotEmpty();
        assertThat(enKeys).containsExactlyInAnyOrderElementsOf(ukKeys);
        for (String k : ukKeys) {
            assertThat(uk.get(k).asString()).as("uk." + k).isNotBlank();
            assertThat(en.get(k).asString()).as("en." + k).isNotBlank();
        }
    }

    @Test
    void placeholders_survive_translation() throws Exception {
        JsonNode uk = read("uk"), en = read("en");
        for (String k : (Iterable<String>) uk.propertyNames()::iterator) {
            assertThat(placeholders(en.get(k).asString())).as(k).isEqualTo(placeholders(uk.get(k).asString()));
        }
    }

    private static Set<String> placeholders(String s) {
        Matcher m = PLACEHOLDER.matcher(s);
        var out = new HashSet<String>();
        while (m.find()) out.add(m.group());
        return out;
    }
}

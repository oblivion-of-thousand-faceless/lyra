package app.lyra.kabinet;

import app.lyra.kabinet.session.AiUsage;
import app.lyra.kabinet.session.AiUsageRepository;
import app.lyra.kabinet.session.ProtocolGenerator;
import app.lyra.kabinet.therapist.TherapistRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** The LLM path with a stubbed generator: spend accounting, the limit, and a refusal falling back to the heuristic. */
class LlmProtocolTest extends IntegrationTest {
    @MockitoBean ProtocolGenerator generator;
    @Autowired AiUsageRepository usage;
    @Autowired TherapistRepository therapists;

    @Test
    void llm_path_records_usage_with_estimated_cost() throws Exception {
        when(generator.enabled()).thenReturn(true);
        when(generator.generate(anyString(), anyString(), anyString(), any())).thenReturn(new ProtocolGenerator.Result(
                Map.of("discussed", "робота", "state", "спокійна", "changes", "", "hypotheses", "вигорання",
                        "next_steps", "", "homework_draft", "1. сон о 23:00"),
                "claude-sonnet-5", 1500, 600));
        long c = client("A");
        long s = session(c, Map.of("raw_notes", "говорили про роботу"));
        Res r = post("/api/sessions/" + s + "/protocol/generate");
        assertThat(r.str("source")).isEqualTo("llm");
        assertThat(r.at("session").get("protocol").get("hypotheses").asString()).isEqualTo("вигорання");
        verify(generator).generate(eq("protocol"), eq("говорили про роботу"), eq("uk"), any());

        long therapistId = therapists.findByEmailIgnoreCase(email).orElseThrow().getId();
        var rows = usage.findAll().stream().filter(u -> u.getTherapistId().equals(therapistId)).toList();
        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst().getInputTokens()).isEqualTo(1500);
        assertThat(rows.getFirst().getCostUsd()).isCloseTo(1500 / 1e6 * 2 + 600 / 1e6 * 10, within(1e-9));
    }

    @Test
    void llm_failure_falls_back_to_heuristic() throws Exception {
        when(generator.enabled()).thenReturn(true);
        when(generator.generate(anyString(), anyString(), anyString(), any())).thenThrow(new RuntimeException("boom"));
        long c = client("A");
        long s = session(c, Map.of("raw_notes", "Гіпотеза: втома"));
        Res r = post("/api/sessions/" + s + "/protocol/generate");
        assertThat(r.str("source")).isEqualTo("heuristic");
        assertThat(r.str("reason")).isEqualTo("llm_failed");
        assertThat(r.at("session").get("protocol").get("hypotheses").asString()).contains("втома");
    }

    @Test
    void monthly_cap_switches_to_heuristic_without_calling_model() throws Exception {
        when(generator.enabled()).thenReturn(true);
        long therapistId = therapists.findByEmailIgnoreCase(email).orElseThrow().getId();
        usage.save(new AiUsage(therapistId, null, "claude-sonnet-5", 0, 0, 2.0));
        long c = client("A");
        long s = session(c, Map.of("raw_notes", "x"));
        Res r = post("/api/sessions/" + s + "/protocol/generate");
        assertThat(r.str("source")).isEqualTo("heuristic");
        assertThat(r.str("reason")).isEqualTo("cap_reached");
        verify(generator, never()).generate(anyString(), anyString(), anyString(), any());
    }
}

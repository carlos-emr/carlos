/* SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The service layer of "the pre-screen must be provable" (Ben, 2 Dec 2026): a document summary that requires the pre-screen
 * refuses, in plain words and before the document goes anywhere, unless the agent can prove it ran, and says each way it could not
 * in its own words, never as an unavailable agent. FAKE data only.
 */
@Tag("unit")
class DocumentSummaryPrescreenRequiredUnitTest {
    private static final class CapturingAgent implements ClinicalSummaryAgent {
        final AtomicInteger calls = new AtomicInteger();
        volatile JsonNode seen;
        private final boolean screens;
        private final IOException failure;

        CapturingAgent(boolean screens, IOException failure) {
            this.screens = screens;
            this.failure = failure;
        }

        @Override public String displayName() { return "Stub"; }
        @Override public boolean screensDocuments() { return screens; }

        @Override
        public JsonNode generate(JsonNode request) throws IOException {
            calls.incrementAndGet();
            seen = request;
            if (failure != null) throw failure;
            throw new IOException("unused");
        }
    }

    @Test
    void shouldRefuseBeforeTheDocumentGoesAnywhere_whenThePrescreenIsRequiredAndTheAgentCannotScreen() {
        CapturingAgent direct = new CapturingAgent(false, null);   // the direct Ollama adapter's shape
        assertThatThrownBy(() -> new DocumentSummaryService(direct, true).summarize("Repeat blood work planned."))
                .isInstanceOf(ClinicalSummaryGenerationException.class).hasMessage(DocumentSummaryService.NO_PRESCREEN);
        assertThat(direct.calls.get()).isZero();
    }

    @Test
    void shouldLogAFixedAdministratorLineNamingTheSettings_whenTheDirectRouteIsRefused() {
        try (io.github.carlos_emr.carlos.test.logging.LogCapture log =
                     io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(DocumentSummaryService.class)) {
            assertThatThrownBy(() -> new DocumentSummaryService(new CapturingAgent(false, null), true)
                    .summarize("FAKE secret clinical sentence about a patient."))
                    .isInstanceOf(ClinicalSummaryGenerationException.class);
            assertThat(log.messages()).anyMatch(message -> message.contains("clinical.ai_summary_generation.require_prescreen")
                    && message.contains("clinical.ai_summary_generation.agent=http"));
            assertThat(log.messages()).noneMatch(message -> message.contains("FAKE secret"));
        }
    }

    @Test
    void shouldAskForTheProof_onlyWhenTheServiceRequiresIt() {
        CapturingAgent required = new CapturingAgent(true, new IOException("stop"));
        assertThatThrownBy(() -> new DocumentSummaryService(required, true).summarize("Repeat blood work planned."))
                .isInstanceOf(ClinicalSummaryGenerationException.class);
        assertThat(required.seen.path("prescreen").asText()).isEqualTo("required");
        CapturingAgent notRequired = new CapturingAgent(false, new IOException("stop"));
        assertThatThrownBy(() -> new DocumentSummaryService(notRequired, false).summarize("Repeat blood work planned."))
                .isInstanceOf(ClinicalSummaryGenerationException.class);
        assertThat(notRequired.seen.has("prescreen")).isFalse();
        // The one-argument constructor is the no-requirement one, as every existing caller and test expects.
        CapturingAgent legacy = new CapturingAgent(false, new IOException("stop"));
        assertThatThrownBy(() -> new DocumentSummaryService(legacy).summarize("Repeat blood work planned."))
                .isInstanceOf(ClinicalSummaryGenerationException.class);
        assertThat(legacy.seen.has("prescreen")).isFalse();
    }

    @Test
    void shouldSayEachRefusalInItsOwnWords_neverAsAnUnavailableAgent() {
        Object[][] expected = {
                {ClinicalSummaryAgentRefusedException.Kind.PRESCREEN_NOT_CONFIRMED, DocumentSummaryService.PRESCREEN_NOT_CONFIRMED},
                {ClinicalSummaryAgentRefusedException.Kind.PRESCREEN_FAILED, DocumentSummaryService.PRESCREEN_FAILED},
                {ClinicalSummaryAgentRefusedException.Kind.PRESCREEN_OFF, DocumentSummaryService.PRESCREEN_OFF},
                {ClinicalSummaryAgentRefusedException.Kind.DEADLINE, DocumentSummaryService.AGENT_DEADLINE}};
        for (Object[] row : expected) {
            CapturingAgent agent = new CapturingAgent(true,
                    new ClinicalSummaryAgentRefusedException((ClinicalSummaryAgentRefusedException.Kind) row[0]));
            assertThatThrownBy(() -> new DocumentSummaryService(agent, true).summarize("Repeat blood work planned."))
                    .isInstanceOf(ClinicalSummaryGenerationException.class)
                    .hasMessage((String) row[1]).hasMessageStartingWith("No summary was made")
                    .hasMessageNotContaining("agent is unavailable");
        }
    }

    @Test
    void shouldNotLetAProductionCallerBuildTheService_withoutTheRequirement() throws Exception {
        // The one-argument constructor means "no requirement" (tests); a production class that used it would silently skip the
        // pre-screen proof. Every production construction is the no-argument one or passes the requirement through.
        Pattern construction = Pattern.compile("new DocumentSummaryService\\(([^;]*?)\\)\\s*[;.,)]");
        List<String> offenders = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                String text = Files.readString(file);
                Matcher match = construction.matcher(text);
                while (match.find()) {
                    String arguments = match.group(1).trim();
                    if (!arguments.isEmpty() && !arguments.contains("requirePrescreen")) offenders.add(file + ": (" + arguments + ")");
                }
            }
        }
        assertThat(offenders).isEmpty();
    }
}

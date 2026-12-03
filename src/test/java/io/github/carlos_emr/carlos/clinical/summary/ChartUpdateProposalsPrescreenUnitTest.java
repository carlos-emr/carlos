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
import static io.github.carlos_emr.carlos.clinical.summary.ClinicalSummaryAgentProtocol.JSON;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Ben's rule (2 Dec 2026): no instruction in a document may reach the AI. The chart-update route sends document text to the agent and
 * has no pre-screen, so while the pre-screen is required (the default) it refuses before anything is sent. FAKE data only.
 */
@Tag("unit")
class ChartUpdateProposalsPrescreenUnitTest {
    private static final String SOURCE = "Plan: repeat blood work in two weeks. Follow up with the patient by phone.";

    private static final class CountingAgent implements ClinicalSummaryAgent {
        final AtomicInteger calls = new AtomicInteger();

        @Override public String displayName() { return "FAKE stub"; }

        @Override
        public JsonNode generate(JsonNode request) throws IOException {
            calls.incrementAndGet();
            return JSON.createObjectNode().set("proposals", JSON.createArrayNode());
        }
    }

    @Test
    void shouldRefuseBeforeAnythingIsSent_whenThePrescreenIsRequired() {
        CountingAgent agent = new CountingAgent();
        assertThatThrownBy(() -> new ChartUpdateProposals(agent, true).generateReport(SOURCE))
                .isInstanceOf(ClinicalSummaryGenerationException.class).hasMessage(ChartUpdateProposals.NOT_SCREENED);
        assertThat(agent.calls.get()).isZero();
        assertThatThrownBy(() -> new ChartUpdateProposals(agent, true).generate(SOURCE))
                .isInstanceOf(ClinicalSummaryGenerationException.class);
        assertThat(agent.calls.get()).isZero();
    }

    @Test
    void shouldLogAFixedAdministratorLine_whenItRefuses() {
        try (io.github.carlos_emr.carlos.test.logging.LogCapture log =
                     io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(ChartUpdateProposals.class)) {
            assertThatThrownBy(() -> new ChartUpdateProposals(new CountingAgent(), true).generate("FAKE secret sentence."))
                    .isInstanceOf(ClinicalSummaryGenerationException.class);
            assertThat(log.messages()).anyMatch(message -> message.contains("clinical.ai_summary_generation.require_prescreen"));
            assertThat(log.messages()).noneMatch(message -> message.contains("FAKE secret"));
        }
    }

    @Test
    void shouldSaySoPlainly_whenItRefuses() {
        assertThat(ChartUpdateProposals.NOT_SCREENED).startsWith("No proposals were made")
                .contains("Nothing was sent to the AI").doesNotContain("agent is unavailable");
    }

    @Test
    void shouldRunAsBefore_whenTheOperatorExplicitlyDoesNotRequireIt() throws Exception {
        CountingAgent agent = new CountingAgent();
        assertThat(new ChartUpdateProposals(agent, false).generate(SOURCE)).isEmpty();
        assertThat(agent.calls.get()).isEqualTo(1);
        // The one-argument constructor (tests only, package-private) is the explicit no-requirement one.
        assertThat(new ChartUpdateProposals(agent).generate(SOURCE)).isEmpty();
        assertThat(agent.calls.get()).isEqualTo(2);
    }

    @Test
    void shouldNotLetAProductionCallerBuildTheService_withoutTheRequirement() throws Exception {
        // The one-argument constructors mean "no requirement" and are package-private; this scan also fails the build if a
        // production class in the package calls one. Every production construction is the no-argument one, or passes the flag.
        Pattern construction = Pattern.compile("new (ChartUpdateProposals|DocumentSummaryService)\\(([^;]*?)\\)\\s*[;.,)]");
        List<String> offenders = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                Matcher match = construction.matcher(Files.readString(file));
                while (match.find()) {
                    String arguments = match.group(2).trim();
                    if (!arguments.isEmpty() && !arguments.contains("requirePrescreen")) {
                        offenders.add(file + ": new " + match.group(1) + "(" + arguments + ")");
                    }
                }
            }
        }
        assertThat(offenders).isEmpty();
    }
}

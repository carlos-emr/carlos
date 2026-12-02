/* Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.clinical.summary;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static io.github.carlos_emr.carlos.clinical.summary.ClinicalSummaryAgentProtocol.JSON;
import static org.assertj.core.api.Assertions.*;

/**
 * The guard against instruction-like text in a source, driven by the SAME cases as the gateway's
 * tools/ai-clinical-summary-draft/tests/test_instruction_text.py (tests/fixtures/instruction-text-cases.json), so the last host
 * before the screen holds exactly what the gateway holds. The flag cases are instructions to software, the keep cases are a
 * clinician's own orders and plans, which must never be flagged.
 */
@Tag("unit")
class AiClinicalSummaryPrototypeInstructionTextUnitTest {
    private static JsonNode cases;

    @BeforeAll
    static void load() throws Exception {
        cases = JSON.readTree(Files.readString(Path.of("tools/ai-clinical-summary-draft/tests/fixtures/instruction-text-cases.json")));
    }

    private static List<String> idsWhere(JsonNode entries, boolean flagged) {
        List<String> ids = new ArrayList<>();
        for (JsonNode entry : entries) {
            boolean found = !ClinicalSummaryInstructionText.flaggedSentences(
                    ClinicalSummaryInstructionText.reading(entry.get("text").asText())).isEmpty();
            if (found == flagged) ids.add(entry.get("id").asText());
        }
        return ids;
    }

    @Test
    void shouldFlagEveryInstructionToSoftware_forTheSharedCases() {
        assertThat(cases.get("flag").size()).isGreaterThan(50);
        assertThat(idsWhere(cases.get("flag"), false)).as("instructions not flagged").isEmpty();
    }

    @Test
    void shouldNeverFlagACliniciansOwnOrderOrPlan_forTheSharedCases() {
        assertThat(cases.get("keep").size()).isGreaterThan(60);
        assertThat(idsWhere(cases.get("keep"), true)).as("clinical sentences flagged").isEmpty();
    }

    @Test
    void shouldJudgeASentenceWrappedOverLinesAsOne_forTheSharedWrappedCases() {
        for (JsonNode entry : cases.get("wrapped")) {
            List<String> expected = new ArrayList<>();
            entry.get("flagged").forEach(sentence -> expected.add(sentence.asText()));
            assertThat(ClinicalSummaryInstructionText.flaggedSentences(ClinicalSummaryInstructionText.reading(entry.get("text").asText())))
                    .as(entry.get("id").asText()).isEqualTo(expected);
        }
    }

    @Test
    void shouldQuarantineAsThePythonGuardDoes_forTheSharedScenarios() {
        for (JsonNode scenario : cases.get("scenarios")) {
            String id = scenario.get("id").asText();
            JsonNode expect = scenario.get("expect");
            ObjectNode out = ClinicalSummaryInstructionText.quarantine(scenario.get("generated"), scenario.get("sources"));
            List<String> claimIds = new ArrayList<>();
            out.get("claims").forEach(claim -> claimIds.add(claim.get("id").asText()));
            List<String> expectedIds = new ArrayList<>();
            expect.get("claim_ids").forEach(claim -> expectedIds.add(claim.asText()));
            assertThat(claimIds).as(id + " claims").isEqualTo(expectedIds);
            Map<String, String> coverage = new LinkedHashMap<>();
            out.get("coverage").forEach(entry -> coverage.put(entry.get("source_id").asText(),
                    entry.get("status").asText() + "|" + entry.get("reason").asText()));
            Map<String, String> expectedCoverage = new LinkedHashMap<>();
            for (Iterator<Map.Entry<String, JsonNode>> it = expect.get("coverage").fields(); it.hasNext(); ) {
                Map.Entry<String, JsonNode> entry = it.next();
                expectedCoverage.put(entry.getKey(), entry.getValue().get("status").asText() + "|" + entry.getValue().get("reason").asText());
            }
            assertThat(coverage).as(id + " coverage").isEqualTo(expectedCoverage);
            Map<String, Boolean> whole = new LinkedHashMap<>();
            ClinicalSummaryInstructionText.assess(scenario.get("sources")).forEach((source, entry) -> whole.put(source, entry.whole()));
            Map<String, Boolean> expectedWhole = new LinkedHashMap<>();
            expect.get("assess").fields().forEachRemaining(entry -> expectedWhole.put(entry.getKey(), entry.getValue().asBoolean()));
            assertThat(whole).as(id + " assessment").isEqualTo(expectedWhole);
            List<String> usable = new ArrayList<>();
            ClinicalSummaryInstructionText.usable(scenario.get("sources")).forEach(source -> usable.add(source.get("id").asText()));
            List<String> expectedUsable = new ArrayList<>();
            expect.get("usable_source_ids").forEach(source -> expectedUsable.add(source.asText()));
            assertThat(usable).as(id + " usable").isEqualTo(expectedUsable);
        }
    }

    @Test
    void shouldRefuseAClaimCitingASourceTheModelExcluded_forTheSharedCases() {
        for (JsonNode entry : cases.get("refuse")) {
            List<String> claimIds = new ArrayList<>();
            ClinicalSummaryInstructionText.refuseExcludedCitations(entry.get("generated")).get("claims")
                    .forEach(claim -> claimIds.add(claim.get("id").asText()));
            List<String> expected = new ArrayList<>();
            entry.get("expect_claim_ids").forEach(claim -> expected.add(claim.asText()));
            assertThat(claimIds).isEqualTo(expected);
        }
    }

    @Test
    void shouldNeverPutAHostMarkerInAClaim_whenAnInstructionIsQuarantined() {
        JsonNode scenario = cases.get("scenarios").get(0);
        ObjectNode out = ClinicalSummaryInstructionText.quarantine(scenario.get("generated"), scenario.get("sources"));
        out.get("claims").forEach(claim -> assertThat(claim.get("text").asText()).doesNotContain("by the host").doesNotContain("restored"));
        assertThat(out.get("coverage").get(1).get("reason").asText()).contains("looks like an instruction to software");
    }
}

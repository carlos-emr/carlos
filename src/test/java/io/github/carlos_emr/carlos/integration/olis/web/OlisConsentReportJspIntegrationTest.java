/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.integration.olis.model.OlisConsentOverrideLog;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The page where an auditor reads which consent overrides were tried and what became of them. */
@Tag("integration")
@Tag("olis")
@DisplayName("OLIS consent override report")
class OlisConsentReportJspIntegrationTest {

    private static final String PAGE = "/WEB-INF/jsp/admin/olis/consentReport.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(PAGE).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"en-CA", "fr-CA", "es", "pl", "pt-BR"})
    void shouldSayInWordsWhatBecameOfAnHl7Override_inEveryLanguage(String tag) throws Exception {
        OlisConsentOverrideLog.Hl7Result[] results = OlisConsentOverrideLog.Hl7Result.values();
        List<OlisConsentOverrideLog> rows = Stream.concat(Arrays.stream(results).map(Enum::name),
                Stream.of("OVERRIDE_REPORTED", "<b>FAKE</b>")).map(OlisConsentReportJspIntegrationTest::row).toList();

        Document page = server.request(PAGE).header("Accept-Language", tag)
                .render(request -> request.setAttribute("olisConsentRows", rows)).assertOk().document();

        List<String> shown = page.select("#olisConsentReportTable tbody td:last-child").eachText();
        assertThat(shown).hasSameSizeAs(rows).doesNotHaveDuplicates()
                .endsWith("OVERRIDE_REPORTED", "<b>FAKE</b>");
        assertThat(shown.subList(0, results.length)).allSatisfy(words -> assertThat(words)
                .contains("OLIS").contains(" ").doesNotContain("HL7_", "???"));
        assertThat(page.select("main").text()).doesNotContain("???", "PCOI");
    }

    @ParameterizedTest
    @ValueSource(strings = {"en-CA", "fr-CA", "es", "pl", "pt-BR"})
    void shouldSayAtTheField_thatThisIsNoPatientNumber(String tag) throws Exception {
        Document page = server.request(PAGE).header("Accept-Language", tag).render(request -> {
            request.setAttribute("olisDemoFilter", "FAKE<12>");
            request.setAttribute("olisDemoFilterInvalid", true);
        }).assertOk().document();

        Element field = page.selectFirst("#olisConsentDemographicNo");
        assertThat(field.val()).isEqualTo("FAKE<12>");
        assertThat(field.hasClass("is-invalid")).isTrue();
        assertThat(page.getElementById(field.attr("aria-describedby")).text()).isNotBlank().doesNotContain("???");
        assertThat(page.select("tbody tr")).as("nothing was looked for, so the page does not say that there is nothing").isEmpty();
        assertThat(server.request(PAGE).render(_ -> { }).assertOk().document().select(".is-invalid, .invalid-feedback")).isEmpty();
    }

    private static OlisConsentOverrideLog row(String outcome) {
        OlisConsentOverrideLog row = new OlisConsentOverrideLog();
        row.setCreatedAt(Instant.parse("2026-12-25T12:00:00Z"));
        row.setProviderNo("999998");
        row.setDemographicNo(1);
        row.setTransport("HL7_SOAP");
        row.setBlockType("HL7_BLOCKED");
        row.setDecision("CONTINUE");
        row.setConsentBasis("PATIENT_EXPRESS");
        row.setReasonText("FAKE reason");
        row.setPcoiOutcomeCode(outcome);
        return row;
    }
}

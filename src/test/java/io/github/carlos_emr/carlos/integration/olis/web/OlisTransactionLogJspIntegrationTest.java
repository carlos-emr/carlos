/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.olis.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The page where an auditor reads for whom OLIS was asked, and under which number OLIS knows the message.
 *
 * @since 2026-12-25
 */
@Tag("integration")
@Tag("olis")
@DisplayName("OLIS transaction log page")
class OlisTransactionLogJspIntegrationTest {

    private static final String PAGE = "/WEB-INF/jsp/admin/olis/transactionLog.jsp";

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
    void shouldShowTheRequesterAndTheNumbersOfOlis_inEveryLanguage(String tag) throws Exception {
        ResourceBundle labels = ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(tag));
        OlisTransactionLog polled = entry("SYSTEM");
        polled.setRequestingPractitioner("MDL:<FAKE1>");
        polled.setXCorrelationId("FAKE-CORRELATION");
        polled.setXGtwyTxId("FAKE-GATEWAY");
        polled.setXLobTxId("FAKE-LOB");

        Document page = render(tag, polled);

        assertThat(cell(page, 0, labels.getString("olis.transactionLog.col.providerNo")).text()).isEqualTo("SYSTEM");
        assertThat(cell(page, 0, labels.getString("olis.transactionLog.col.requestingPractitioner")).text())
                .isEqualTo("MDL:<FAKE1>");
        assertThat(cell(page, 0, labels.getString("olis.transactionLog.col.olisTransactionId")).select("div").eachText())
                .containsExactly("X-Correlation-Id: FAKE-CORRELATION", "X-GtwyTxId: FAKE-GATEWAY", "X-LobTxId: FAKE-LOB");
        assertThat(page.select("main").text()).doesNotContain("???");
    }

    @Test
    void shouldLeaveTheCellsEmpty_forAnEntryFromBeforeTheyWereShown() throws Exception {
        Document page = render("en-CA", entry("999998"));

        assertThat(cell(page, 0, "Requesting Practitioner").text()).isEmpty();
        assertThat(cell(page, 0, "OLIS Transaction ID").text()).isEmpty();
        assertThat(cell(page, 0, "X-Request-Id").text()).isEqualTo("FAKE-REQUEST");
    }

    @Test
    void shouldSpanEveryColumn_whenTheLogIsEmpty() throws Exception {
        Document page = render("en-CA");

        assertThat(page.select("#olisTxTable tbody td")).singleElement().satisfies(cell ->
                assertThat(cell.attr("colspan")).isEqualTo("" + page.select("#olisTxTable thead th").size()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"en-CA", "fr-CA", "es", "pl", "pt-BR"})
    void shouldSayAtTheField_thatThisIsNoPatientNumber(String tag) throws Exception {
        Document page = server.request(PAGE).header("Accept-Language", tag).render(request -> {
            request.setAttribute("olisDemoFilter", "FAKE<12>");
            request.setAttribute("olisDemoFilterInvalid", true);
        }).assertOk().document();

        Element field = page.selectFirst("#olisTxDemographicNo");
        assertThat(field.val()).isEqualTo("FAKE<12>");
        assertThat(field.hasClass("is-invalid")).isTrue();
        assertThat(page.getElementById(field.attr("aria-describedby")).text()).isNotBlank().doesNotContain("???");
        assertThat(page.select("tbody tr")).as("nothing was looked for, so the page does not say that there is nothing").isEmpty();
        assertThat(server.request(PAGE).render(_ -> { }).assertOk().document().select(".is-invalid, .invalid-feedback")).isEmpty();
    }

    /** The cell below the heading, so that a heading and its values cannot drift apart. */
    private static Element cell(Document page, int row, String heading) {
        List<String> headings = page.select("#olisTxTable thead th").eachText();
        assertThat(headings).contains(heading);
        Element line = page.select("#olisTxTable tbody tr").get(row);
        assertThat(line.select("td")).hasSameSizeAs(headings);
        return line.select("td").get(headings.indexOf(heading));
    }

    private static OlisTransactionLog entry(String providerNo) {
        OlisTransactionLog entry = new OlisTransactionLog();
        entry.setCreatedAt(Instant.parse("2026-12-25T12:00:00Z"));
        entry.setProviderNo(providerNo);
        entry.setTransport(OlisTransactionLog.Transport.HL7_SOAP.name());
        entry.setQueryProfile("Z04");
        entry.setOutcome(OlisTransactionLog.Outcome.SUCCESS.name());
        entry.setXRequestId("FAKE-REQUEST");
        return entry;
    }

    private static Document render(String tag, OlisTransactionLog... entries) throws Exception {
        return server.request(PAGE).header("Accept-Language", tag)
                .render(request -> request.setAttribute("olisTransactions", List.of(entries))).assertOk().document();
    }
}

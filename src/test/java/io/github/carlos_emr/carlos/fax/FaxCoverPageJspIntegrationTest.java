/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.fax;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.file.Path;
import java.util.List;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Renders the fax cover page, the {@code preview} result of {@code fax/faxAction}'s prepareFax,
 * with the request attributes FaxController sets for an eForm fax.
 *
 * <p>CoverPage.jsp has no {@code pageEncoding} and web.xml sets none, so Jasper reads it as
 * ISO-8859-1. The "Loading preview" status used to end in a literal U+2026 (an ellipsis), which
 * that reading turned into three characters and the page served as mojibake. 72fedd972c (#6305)
 * wrote it as the numeric entity {@code &#8230;}, which is ASCII in the template and an ellipsis in
 * the browser. The preview script replaces the status text once the page count arrives, so the
 * served HTML is the only place the changed text can be seen; this asserts it there. Before #6336
 * only {@code JspPageEncodingRegressionTest} read the JSP's source text for it.</p>
 */
@Tag("integration")
@Tag("fax")
class FaxCoverPageJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/fax/CoverPage.jsp";
    private static final String SERVED_STATUS = "<div id=\"previewStatus\" class=\"text-muted\">Loading preview&#8230;</div>";
    /** How U+2026 read as ISO-8859-1 comes back out of a UTF-8 response, and how a Windows-1252 reader shows it. */
    private static final List<String> ELLIPSIS_MOJIBAKE = List.of("\u00E2\u0080\u00A6", "\u00E2\u20AC\u00A6");

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static io.github.carlos_emr.carlos.app.CsrfGuardFixture csrf;

    @BeforeAll
    static void startServer() throws Exception {
        csrf = io.github.carlos_emr.carlos.app.CsrfGuardFixture.loadShippedConfiguration();
        server = JspRenderServer.builder(directory)
                .jsp(PAGE)
                .grantRole("doctor", "x")
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
        if (csrf != null) csrf.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr-CA"})
    void shouldServeTheLoadingPreviewStatusWithAnEllipsis_beforeThePreviewScriptRuns(String language) throws Exception {
        JspRenderServer.RenderedPage page = server.request(PAGE)
                .header("Accept-Language", language)
                .render(request -> prepareFax(request, "EFORM"))
                .assertOk();

        assertThat(page.body()).contains(SERVED_STATUS);
        Document html = page.document();
        Element status = html.getElementById("previewStatus");
        assertThat(status.wholeText()).isEqualTo("Loading preview\u2026");
        assertThat(html.select("#preview-panel #previewStatus")).hasSize(1);
        assertThat(html.select("#preview-panel #previewPdfLink")).hasSize(1);
        assertThat(html.getElementById("previewImages").children()).isEmpty();
        // Only what the reader sees: the page still has a literal U+2026 in a script comment, which
        // is served garbled but never shown.
        String panel = html.getElementById("preview-panel").outerHtml();
        assertThat(html.text()).doesNotContain("\uFFFD");
        assertThat(panel).doesNotContain("\uFFFD");
        for (String mojibake : ELLIPSIS_MOJIBAKE) {
            assertThat(html.text()).doesNotContain(mojibake);
            assertThat(panel).doesNotContain(mojibake);
        }
    }

    @Test
    void shouldLeaveOutThePreviewPanel_forAConsultationFax() throws Exception {
        JspRenderServer.RenderedPage page = server.render(PAGE, request -> prepareFax(request, "CONSULTATION"))
                .assertOk();

        assertThat(page.document().getElementById("previewStatus")).isNull();
        assertThat(page.document().getElementById("preview-panel")).isNull();
        assertThat(page.body()).doesNotContain("Loading preview");
    }

    @ParameterizedTest
    @CsvSource({
            "EFORM,        /fax/faxAction, /fax/faxAction",
            "DOCUMENT,     /fax/faxAction, /fax/faxAction",
            "CONSULTATION, /encounter/oscarConsultationRequest/ConsultationFormFaxQueue, "
                    + "/encounter/oscarConsultationRequest/ConsultationFormFaxCancel"})
    void shouldSendAndCancel_atTheAddressesOfTheKind(String type, String send, String cancel) throws Exception {
        var form = server.render(PAGE, request -> prepareFax(request, type)).assertOk().document().getElementById("coverPageForm");

        assertThat(form.attr("method")).isEqualTo("post");
        assertThat(form.attr("action")).endsWith(send);
        assertThat(form.selectFirst("#btnSend").hasAttr("formaction")).as("Send goes to the address of the form").isFalse();
        assertThat(form.selectFirst("#btnCancel").attr("formaction")).endsWith(cancel);
    }

    @ParameterizedTest
    @ValueSource(strings = {"EFORM", "CONSULTATION"})
    void shouldUseTheNativeSubmitterForSendAndCancel(String type) throws Exception {
        var page = server.render(PAGE, request -> prepareFax(request, type)).assertOk();
        var form = page.document().getElementById("coverPageForm");
        assertThat(form.selectFirst("input[name=CSRF-TOKEN]").val()).isNotBlank();
        assertThat(form.select("input[name=method]")).isEmpty();
        assertThat(form.selectFirst("#btnSend").attr("name")).isEqualTo("method");
        assertThat(form.selectFirst("#btnSend").val()).isEqualTo("queue");
        assertThat(form.selectFirst("#btnCancel").attr("name")).isEqualTo("method");
        assertThat(form.selectFirst("#btnCancel").val()).isEqualTo("cancel");
    }

    @Test
    void shouldMatchAFormattedLetterhead_withoutReplacingAnUnavailableExplicitChoice() throws Exception {
        for (boolean explicit : List.of(false, true)) {
            var page = server.render(PAGE, request -> {
                prepareFax(request, "EFORM");
                var first = new FaxConfig();
                first.setFaxNumber("6045550101");
                var second = new FaxConfig();
                second.setFaxNumber("6045550102");
                request.setAttribute("accounts", List.of(first, second));
                request.setAttribute("letterheadFax", "604-555-0102 ext. 2");
                if (explicit) request.setAttribute("faxAccount", "6045550199");
            }).assertOk().document();
            assertThat(page.selectFirst("#senderFaxAccount option[selected]").val())
                    .isEqualTo(explicit ? "" : "6045550102");
        }
    }

    @Test
    void shouldRenderEscapedEditableValues_forACorrectableRefusal() throws Exception {
        String name = "Clinic \"West\" & North";
        String invalid = "555-0102";
        String comments = "<desk> & follow-up";
        var page = server.request(PAGE).parameter("comments", comments).parameter("coverpage", "true").render(request -> {
            prepareFax(request, "EFORM");
            request.setAttribute("faxCorrection", "Correct the copy number.");
            request.setAttribute("faxAccount", "5550000001");
            request.setAttribute("correctionCopies", List.of(
                    new io.github.carlos_emr.carlos.fax.core.FaxRecipient(name, invalid),
                    new io.github.carlos_emr.carlos.fax.core.FaxRecipient("", "604-555-0103 x22")));
        }).assertOk().document();
        assertThat(page.selectFirst("[role=alert]").text()).isEqualTo("Correct the copy number.");
        assertThat(page.select("input[name=additionalRecipient_name]").eachAttr("value")).containsExactly(name, "");
        assertThat(page.select("input[name=additionalRecipient_fax]").eachAttr("value")).containsExactly(invalid, "604-555-0103 x22");
        assertThat(page.selectFirst("#commentsTextArea").val()).isEqualTo(comments);
        assertThat(page.selectFirst("#coverpageyes").hasAttr("checked")).isTrue();
        assertThat(page.selectFirst("#senderFaxAccount option[selected]").val()).isEqualTo("5550000001");
    }

    @Test
    void shouldPreserveTheWholeTypedValue_inBothCopyRecipientFields() throws Exception {
        String raw = "604-555-0101 x22";
        String name = "Clinic \"West\" & partners";
        var page = server.render(PAGE, request -> {
            prepareFax(request, "CONSULTATION");
            request.setAttribute("copyToRecipients", List.of(new io.github.carlos_emr.carlos.fax.core.FaxRecipient(name, raw)));
        }).assertOk();
        for (String field : List.of("faxRecipients", "copyToRecipients")) {
            String members = page.document().selectFirst("input[name=" + field + "]").val();
            var copy = new com.fasterxml.jackson.databind.ObjectMapper().readTree("{" + members + "}");
            assertThat(copy.path("name").asText()).isEqualTo(name);
            assertThat(copy.path("fax").asText()).isEqualTo(raw);
        }
    }

    /**
     * "Update And Fax" saves the consultation and forwards here. When the save could not apply the
     * signature, the letter about to be faxed is unsigned or still carries the signature the
     * provider meant to replace, so the page must say so above the Send button.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldWarnAboveSend_whenTheConsultationSaveDidNotApplyTheSignature(boolean notApplied) throws Exception {
        Document page = server.request(PAGE)
                .header("Accept-Language", "en")
                .render(request -> {
                    prepareFax(request, "CONSULTATION");
                    if (notApplied) request.setAttribute("signatureNotApplied", Boolean.TRUE);
                })
                .assertOk()
                .document();

        Element warning = page.getElementById("signatureNotAppliedWarning");
        if (!notApplied) {
            assertThat(warning).isNull();
            return;
        }
        assertThat(warning).isNotNull();
        assertThat(warning.attr("role")).isEqualTo("alert");
        assertThat(warning.text()).isEqualTo(java.util.ResourceBundle.getBundle("oscarResources", java.util.Locale.ENGLISH)
                .getString("encounter.oscarConsultationRequest.ConfirmConsultationRequest.signatureNotApplied"));
        // Shown before the form that holds Send, not after it.
        assertThat(page.select("#signatureNotAppliedWarning ~ form#coverPageForm #btnSend")).hasSize(1);
    }

    /** What FaxController.prepareFax leaves for its {@code preview} result once the PDF is staged. */
    private static void prepareFax(HttpServletRequest request, String transactionType) {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "999998");
        FaxConfig account = new FaxConfig();
        account.setAccountName("FAKE Clinic Fax");
        account.setFaxNumber("5550000001");
        Path pdf = Path.of("FAKE-fax-4242.pdf");
        request.setAttribute("accounts", List.of(account));
        request.setAttribute("demographicNo", 1001);
        request.setAttribute("documents", List.of(pdf));
        request.setAttribute("transactionType", transactionType);
        request.setAttribute("transactionId", 4242L);
        request.setAttribute("faxFilePath", pdf);
        request.setAttribute("letterheadFax", "5550000001");
        request.setAttribute("professionalSpecialistName", "FAKE Specialist");
        request.setAttribute("fax", "5550000002");
    }
}

/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.billings.ca.on.dto.BillingClaimsErrorReportRecordDto;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnCorrectionViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnHistorySpecialistViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnHistoryViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnStatusViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnThirdPartyInvoiceViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnRaErrorViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnRaViewModel;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Renders the six Ontario billing pages whose partial-result warning 72fedd972c50 (#6305) changed,
 * with the request each action leaves when its loader failed and when it did not.
 *
 * <p>None of these pages declares a page encoding, so Jasper reads them as ISO-8859-1. Each
 * banner's dash used to be the raw UTF-8 bytes of an em dash, which that reading turned into
 * U+00E2 U+0080 U+0094 in the served text; the fix writes {@code &#8212;}. The raw response
 * therefore holds the ASCII entity, and the em dash (U+2014) exists once the browser, here Jsoup,
 * parses the page, so that is where it is asserted: in the error state the banner shows the
 * sentence with a real em dash, not the misread sequence, a replacement character or a visible
 * {@code &#8212;}; in the normal state there is no banner and the page still renders. Before #6336
 * only {@code JspPageEncodingRegressionTest} read the JSP sources; nothing rendered a banner.</p>
 */
@Tag("integration")
@Tag("billing")
class BillingOnPartialResultBannersJspIntegrationTest {
    private static final String PAGES = "/WEB-INF/jsp/billing/CA/ON/";
    /** What the ISO-8859-1 reading made of the em dash's UTF-8 bytes (E2 80 94). */
    private static final String MISREAD_EM_DASH = "\u00E2\u0080\u0094";
    private static final String REPLACEMENT_CHARACTER = "\uFFFD";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory)
                .jsp(PAGES + "billingON3rdInv.jsp", PAGES + "billingONHistory.jsp", PAGES + "billingONHistorySpec.jsp",
                        PAGES + "billingONStatus.jsp", PAGES + "onGenRA.jsp", PAGES + "onGenRAError.jsp",
                        PAGES + "billingEAreport.jsp", PAGES + "billingONCorrection.jsp")
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    static Stream<Arguments> bannerPages() {
        return Stream.of(
                Arguments.of(new BannerPage(PAGES + "billingON3rdInv.jsp", "AMOUNT UNREADABLE",
                        "AMOUNT UNREADABLE \u2014 DO NOT REMIT.", "input#invoiceNo",
                        request -> request.setAttribute("invoiceModel", invoice(true)),
                        request -> request.setAttribute("invoiceModel", invoice(false)))),
                Arguments.of(new BannerPage(PAGES + "billingONHistory.jsp", "A loader error truncated this list",
                        "A loader error truncated this list \u2014 please refresh or contact admin before",
                        "table#billingHistoryTable",
                        request -> request.setAttribute("historyModel", history(true)),
                        request -> request.setAttribute("historyModel", history(false)))),
                Arguments.of(new BannerPage(PAGES + "billingONHistorySpec.jsp", "A loader error truncated this list",
                        "A loader error truncated this list \u2014 please refresh or contact admin.",
                        "form[name=titlesearch]",
                        request -> request.setAttribute("historySpecModel", historySpecialist(true)),
                        request -> request.setAttribute("historySpecModel", historySpecialist(false)))),
                Arguments.of(new BannerPage(PAGES + "billingONStatus.jsp", "had unreadable amounts",
                        "3 row(s) had unreadable amounts and were skipped \u2014 refresh, or contact admin if persistent.",
                        "form[name=serviceform]",
                        request -> request.setAttribute("statusModel", status(3)),
                        request -> request.setAttribute("statusModel", status(0)))),
                Arguments.of(new BannerPage(PAGES + "onGenRA.jsp", "RA import failed",
                        "RA import failed \u2014 see server log for details.", "table.report-print-table",
                        request -> {
                            request.setAttribute("onGenRAModel", OnRaViewModel.builder().build());
                            // What ViewGenRa2Action sets when OnRaImportService reports a failed import.
                            request.setAttribute("raImportFailed", Boolean.TRUE);
                        },
                        request -> request.setAttribute("onGenRAModel", OnRaViewModel.builder().build()))),
                Arguments.of(new BannerPage(PAGES + "onGenRAError.jsp", "A loader error truncated this list",
                        "A loader error truncated this list \u2014 refresh, or contact admin if persistent.",
                        "select[name=proNo]",
                        request -> request.setAttribute("onGenRAErrorModel", raError(true)),
                        request -> request.setAttribute("onGenRAErrorModel", raError(false)))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("bannerPages")
    void shouldShowTheBannerWithARealEmDash_whenTheLoaderReportedAnIncompleteResult(BannerPage view)
            throws Exception {
        JspRenderServer.RenderedPage page = server.render(view.jsp(), view.failed()).assertOk();

        assertThat(page.header("Content-Type").orElse(""))
                .startsWith("text/html")
                .containsIgnoringCase("charset=UTF-8");
        Document html = page.document();
        List<Element> banners = bannersMentioning(html, view.marker());
        assertThat(banners).hasSize(1);
        assertThat(banners.get(0).ownText())
                .contains(view.sentence())
                .doesNotContain(MISREAD_EM_DASH, REPLACEMENT_CHARACTER, "&#8212;");
        assertThat(page.body()).contains("&#8212;").doesNotContain(MISREAD_EM_DASH, REPLACEMENT_CHARACTER);
        // The banner sits above the page's own content, which must still render after it.
        assertThat(html.select(view.landmark())).hasSize(1);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("bannerPages")
    void shouldLeaveTheBannerOut_whenTheResultIsComplete(BannerPage view) throws Exception {
        Document html = server.render(view.jsp(), view.normal()).assertOk().document();

        assertThat(bannersMentioning(html, view.marker())).isEmpty();
        assertThat(html.body().text()).doesNotContain(view.marker());
        assertThat(html.select(view.landmark())).hasSize(1);
    }

    /** The divs whose own text carries the banner's opening words, which hold no dash. */
    private static List<Element> bannersMentioning(Document html, String marker) {
        return html.select("div").stream().filter(div -> div.ownText().contains(marker)).toList();
    }

    private static BillingOnThirdPartyInvoiceViewModel invoice(boolean amountsUnreadable) {
        return BillingOnThirdPartyInvoiceViewModel.builder()
                .invoiceNoStr("4242")
                .invoiceLoaded(true)
                .clinicName("FAKE Clinic")
                .patientName("FAKE, Patient")
                .amountsUnreadable(amountsUnreadable)
                .build();
    }

    @Test
    void shouldPostTheDisplayedPatientWithTheInvoice_whenUnbillingFromHistory() throws Exception {
        String page = server.render(PAGES + "billingONHistory.jsp",
                request -> request.setAttribute("historyModel", history(false))).assertOk().body();

        assertThat(page).contains("billing_no: billingNo, demographic_no: '1001'");
    }

    private static BillingOnHistoryViewModel history(boolean partial) {
        return BillingOnHistoryViewModel.builder()
                .demographicNo("1001")
                .patientDisplayName("FAKE, Patient")
                .partial(partial)
                .build();
    }

    private static BillingOnHistorySpecialistViewModel historySpecialist(boolean partial) {
        return BillingOnHistorySpecialistViewModel.builder()
                .demographicNo("1001")
                .demoName("FAKE, Patient")
                .partial(partial)
                .build();
    }

    /** {@code partialTotal} is derived: it is true when any total row was unreadable. */
    private static BillingOnStatusViewModel status(int unreadableTotalRows) {
        return BillingOnStatusViewModel.builder().unreadableTotalRowCount(unreadableTotalRows).build();
    }

    @Test
    void shouldShowRemovedPaymentTypeLabel_whenPaymentTypeWasRemoved() throws Exception {
        var model = BillingOnThirdPartyInvoiceViewModel.builder()
                .invoiceNoStr("4242")
                .invoiceLoaded(true)
                .clinicName("FAKE Clinic")
                .patientName("FAKE, Patient")
                .paymentMethodRemoved(true)
                .build();

        var html = server.render(PAGES + "billingON3rdInv.jsp", request -> request.setAttribute("invoiceModel", model))
                .assertOk().document();

        assertThat(html.body().text()).contains("(Payment type no longer available)");
    }

    @Test
    void shouldRenderUsablePatientAndInvoiceLinks_whenTheStatusReportListsABill() throws Exception {
        var bill = new BillingOnStatusViewModel.BillRow("1", "", "42&v=2", "Synthetic & Co", "", "", "", "",
                "", "", "", "", "", "107/2", "ERR", "", "", "1.5", "", "", "", "", false, false, "");
        var model = BillingOnStatusViewModel.builder().billRows(List.of(bill)).build();
        var html = server.render(PAGES + "billingONStatus.jsp", request -> request.setAttribute("statusModel", model))
                .assertOk().document();
        var links = html.select("#bListTable tbody tr td a");

        String invoiceUrl = "/carlos/billing/CA/ON/BillingONCorrection?billing_no=107%2F2";
        assertThat(links.eachAttr("href")).containsExactly(
                "/carlos/demographic/DemographicEdit?demographic_no=42%26v%3D2", invoiceUrl, invoiceUrl);
        // The CSV exporter reads the full cell text, including the Edit link and the adjacent code.
        assertThat(links).extracting(link -> link.parent().wholeText())
                .containsExactly("Synthetic & Co", "107/2", "Edit ERR");
        assertThat(html.select("#bListTable tbody td[data-export-number='1.5']"))
                .singleElement().satisfies(cell -> assertThat(cell.text()).isEqualTo("1.5"));
    }

    @Test
    void shouldLeaveAllUnchecked_whenSearchCoversSomeBillTypes() throws Exception {
        var model = BillingOnStatusViewModel.builder().billTypes(List.of("PAT")).build();
        var html = server.render(PAGES + "billingONStatus.jsp", request -> request.setAttribute("statusModel", model))
                .assertOk().document();

        assertThat(html.select("#ALL")).hasSize(1);
        assertThat(html.select("#ALL").first().hasAttr("checked")).isFalse();
    }

    @Test
    void shouldCheckAll_whenEveryBillTypeSelected() throws Exception {
        var model = BillingOnStatusViewModel.builder()
                .billTypes(BillingOnStatusViewModel.DEFAULT_BILL_TYPES).build();
        var html = server.render(PAGES + "billingONStatus.jsp", request -> request.setAttribute("statusModel", model))
                .assertOk().document();

        assertThat(html.select("#ALL").first().hasAttr("checked")).isTrue();
    }

    @Test
    void shouldPostInvoiceListPrint_whenStatusPageRenders() throws Exception {
        var html = server.render(PAGES + "billingONStatus.jsp", request -> request.setAttribute("statusModel", status(0)))
                .assertOk().document();
        var form = html.select("form[name=invoiceForm]");

        // A GET list print stamped a "Printed" comment on every bill (#7154 F8): the form posts,
        // and carries the per-print limit and the refusal text for its own client-side check (F6).
        assertThat(form).hasSize(1);
        assertThat(form.attr("method")).isEqualTo("post");
        assertThat(form.attr("action")).isEqualTo("/carlos/BillingInvoiceListPrint");
        assertThat(form.attr("data-max-invoices")).isEqualTo("100");
        // fmt:message renders ???key??? when no bundle defines the key.
        assertThat(form.attr("data-too-many-message")).isNotBlank().doesNotContain("???");
    }

    @Test
    void shouldShowTheAlreadyImportedBanner_withTheStoredFileNameEncoded() throws Exception {
        JspRenderServer.RenderedPage page = server.render(PAGES + "onGenRA.jsp", request -> {
            request.setAttribute("onGenRAModel", OnRaViewModel.builder().build());
            // What OnRaImportService sets when the service refuses a renamed copy of an imported RA.
            request.setAttribute("raAlreadyImported", Boolean.TRUE);
            request.setAttribute("raAlreadyImportedFile", "<img src=x>.001");
            request.setAttribute("raAlreadyImportedPaymentDate", "20261115");
            request.setAttribute("raAlreadyImportedTotal", "123.45");
        }).assertOk();

        Document html = page.document();
        List<Element> banners = bannersMentioning(html, "Remittance advice not imported");
        assertThat(banners).hasSize(1);
        assertThat(page.body()).contains("&lt;img src=x&gt;.001");
        assertThat(html.select("img[src=x]")).isEmpty();
        assertThat(banners.get(0).text())
                .contains("payment date 20261115, total 123.45")
                .contains("from the file <img src=x>.001")
                .contains("Nothing was changed.");
        assertThat(bannersMentioning(html, "RA import failed")).isEmpty();
        assertThat(html.select("table.report-print-table")).hasSize(1);
    }

    @Test
    void shouldLeaveTheAlreadyImportedBannerOut_whenNothingWasRefused() throws Exception {
        Document html = server.render(PAGES + "onGenRA.jsp",
                request -> request.setAttribute("onGenRAModel", OnRaViewModel.builder().build()))
                .assertOk().document();

        assertThat(bannersMentioning(html, "Remittance advice not imported")).isEmpty();
        assertThat(html.select("table.report-print-table")).hasSize(1);
    }

    @Test
    void shouldRequestFileVerification_whenTheDuplicateMatchIsUnconfirmed() throws Exception {
        Document html = server.render(PAGES + "onGenRA.jsp", request -> {
            request.setAttribute("onGenRAModel", OnRaViewModel.builder().build());
            request.setAttribute("raAlreadyImported", Boolean.TRUE);
            request.setAttribute("raPossiblyAlreadyImported", Boolean.TRUE);
            request.setAttribute("raAlreadyImportedFile", "PA0001.001");
            request.setAttribute("raAlreadyImportedPaymentDate", "20261115");
            request.setAttribute("raAlreadyImportedTotal", "123.45");
        }).assertOk().document();

        assertThat(bannersMentioning(html, "Remittance advice not imported")).singleElement().satisfies(banner ->
                assertThat(banner.text()).contains("CARLOS found a possible duplicate", "PA0001.001",
                        "Nothing was changed.", "Compare the two files before recording the remittance."));
        assertThat(bannersMentioning(html, "RA import failed")).isEmpty();
    }

    @Test
    void shouldEncodeTheStoredName_whenTheInboxAlreadyHeldADifferentReport() throws Exception {
        JspRenderServer.RenderedPage page = server.render(PAGES + "billingEAreport.jsp", request -> {
            request.setAttribute("ReportName", "Claim File Rejection Report");
            // What BillingDocumentErrorReportUpload2Action sets when the inbox name held another file.
            request.setAttribute("reportInboxNameTaken", "<img src=x>X1234.001");
        }).assertOk();

        Document html = page.document();
        assertThat(page.body()).contains("&lt;img src=x&gt;X1234.001");
        assertThat(html.select("img[src=x]")).isEmpty();
        assertThat(html.body().text())
                .contains("This report was not copied to the MOH inbox: the inbox already holds a different file "
                        + "named <img src=x>X1234.001.")
                .contains("Claim File Rejection Report");
    }

    @Test
    void shouldLeaveTheInboxWarningOut_whenTheReportReachedTheInbox() throws Exception {
        Document html = server.render(PAGES + "billingEAreport.jsp",
                request -> request.setAttribute("ReportName", "Claim File Rejection Report"))
                .assertOk().document();

        assertThat(html.body().text())
                .contains("Claim File Rejection Report")
                .doesNotContain("This report was not copied to the MOH inbox");
    }

    private static OnRaErrorViewModel raError(boolean partial) {
        return OnRaErrorViewModel.builder().raNo("77").partial(partial).build();
    }

    /**
     * One page: the dash-free opening words that find its banner, the sentence the banner must
     * show, an element of the page's own content, and the request in each state.
     */
    record BannerPage(String jsp, String marker, String sentence, String landmark,
            JspRenderServer.RequestSetup failed, JspRenderServer.RequestSetup normal) {
        @Override
        public String toString() {
            return jsp.substring(jsp.lastIndexOf('/') + 1);
        }
    }

    @Test
    void shouldShowStandaloneRejectionAndRepeatNextHeader_whenClaimHasMultipleServices() throws Exception {
        var rejected = new BillingClaimsErrorReportRecordDto();
        rejected.setHin("          ");
        rejected.setAccount("00011111");
        rejected.setHeCode1("E01");
        var first = new BillingClaimsErrorReportRecordDto();
        first.setHin("9999999990");
        first.setAccount("00022222");
        first.setServicecode("A001A");
        var next = new BillingClaimsErrorReportRecordDto();
        next.setServicecode("A007A");

        Document html = server.render(PAGES + "billingEAreport.jsp", request ->
                request.setAttribute("claimsErrors", java.util.Map.of("claimsErrorReportRecords",
                        List.of(rejected, first, next)))).assertOk().document();

        assertThat(html.body().text()).containsSubsequence("00011111", "E01",
                "00022222", "A001A", "00022222", "A007A");
    }

    @ParameterizedTest
    @ValueSource(strings = {"NL", "NF", "AB", "ON", "OT"})
    void shouldSelectStoredProvinceAndDisplayFullDiagnosis_whenCorrectingInvoice(String province) throws Exception {
        var model = BillingOnCorrectionViewModel.builder().billingNo("42").billLoaded(true)
                .multiSiteProvider(true).canEditBilling(true).hcType(province)
                .billItems(List.of(new BillingOnCorrectionViewModel.BillItemEntry("A007A", "Visit", "30.00", "250", "1", ""),
                        new BillingOnCorrectionViewModel.BillItemEntry("K005A", "Other", "50.00", "7159", "1", "")))
                .build();
        Document html = server.render(PAGES + "billingONCorrection.jsp",
                request -> request.setAttribute("correctionModel", model)).assertOk().document();

        assertThat(html.select("select[name=hc_type] option[selected]").eachAttr("value")).containsExactly(province);
        assertThat(html.select("input[name=xml_diagnostic_detail]").val()).isEqualTo("7159");
        assertThat(html.text()).contains("Changing this code updates all service lines.");
    }
}

/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import java.io.OutputStream;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import io.github.carlos_emr.carlos.app.mvc.form.Forms;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ReportBusyNotice;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.ReportCapacityException;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

import jakarta.servlet.http.HttpServletRequest;

@Tag("unit")
@Tag("web")
class BcCsvDownloadUnitTest extends CarlosWebTestBase {
    @Test
    void shouldNameTheProviderOfTheAccount_inTheRejectionReport() throws Exception {
        var bill = new io.github.carlos_emr.carlos.entities.MSPBill();
        bill.billingtype = "MSP";
        bill.amount = "23.00";
        try (var reads = mockConstruction(MSPReconcile.class, (reader, context) -> {
            var search = reader.new BillSearch();
            search.list = new java.util.ArrayList<>(java.util.List.of(bill));
            when(reader.getBillsByType(any(), any(), any(), any(), any(), anyBoolean(), anyBoolean(),
                    anyBoolean(), anyBoolean(), any())).thenReturn(search);
            when(reader.getProvider("FAKE-account", 0)).thenReturn(provider("Accountholder"));
            when(reader.getProvider("ALL", 1)).thenReturn(provider("Payeeperson"));
        })) {
            var form = Map.<String, Object>of("docFormat", "pdf", "repType", "REP_REJ",
                    "selAccount", "FAKE-account", "selPayee", "ALL", "selProv", "ALL");

            assertThat(executeAction(newController(CreateBillingReportController.class),
                    Forms.of(CreateBillingReportForm.class, form))).isEqualTo("none");

            try (var pdf = org.apache.pdfbox.Loader.loadPDF(getMockResponse().getContentAsByteArray())) {
                assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(pdf))
                        .contains("Accountholder").doesNotContain("Payeeperson");
            }
        }
    }

    private static io.github.carlos_emr.carlos.entities.Provider provider(String lastName) {
        var provider = new io.github.carlos_emr.carlos.entities.Provider();
        provider.setFirstName("FAKE");
        provider.setLastName(lastName);
        return provider;
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "REP_PAYREF,Pri,NaN,NaN,NaN",
            "REP_PAYREF_SUM,Pri,NaN,Known amounts only,12.50",
            "REP_PAYREF_SUM,MSP,0.00,Known amounts only,12.50",
            "REP_PAYREF,MSP,Unparsed Teleplan amount: 12.3,Unparsed,12.3",
            "REP_PAYREF_SUM,MSP,Unparsed Teleplan amount: 12.3,Known amounts only,12.50"})
    void shouldRenderKnownOnlyPaymentPdf_whenAnAmountCannotBeParsed(
            String reportType, String insurer, String source, String expectedText, String expectedVisibleAmount) throws Exception {
        var unknown = new io.github.carlos_emr.carlos.entities.MSPBill();
        unknown.billingtype = insurer;
        unknown.amount = source;
        unknown.paymentMethod = "1";
        unknown.paymentDate = "20261101";
        unknown.serviceDate = "20261101";
        unknown.recordUnparsedAmount();
        var known = new io.github.carlos_emr.carlos.entities.MSPBill();
        known.billingtype = "Pri";
        known.amount = "12.50";
        known.paymentMethod = "1";
        known.paymentDate = "20261101";
        known.serviceDate = "20261101";
        try (var reads = mockConstruction(MSPReconcile.class, (reader, context) -> {
            var search = reader.new BillSearch();
            search.list = new java.util.ArrayList<>(java.util.List.of(unknown, known));
            when(reader.getPayments(any(), any(), any(), any(), any(), anyBoolean(), anyBoolean(),
                    anyBoolean(), anyBoolean(), any())).thenReturn(search);
            when(reader.getProvider(any(), anyInt())).thenReturn(new io.github.carlos_emr.carlos.entities.Provider());
        })) {
            var action = newController(CreateBillingReportController.class);
            Map<String, Object> form = new HashMap<>();
            form.put("docFormat", "pdf");
            form.put("repType", reportType);
            form.put("selAccount", "ALL");
            form.put("selPayee", "ALL");
            form.put("selProv", "ALL");
            assertThat(executeAction(action, Forms.of(CreateBillingReportForm.class, form))).isEqualTo("none");
            assertThat(getMockResponse().getStatus()).isEqualTo(200);
            try (var pdf = org.apache.pdfbox.Loader.loadPDF(getMockResponse().getContentAsByteArray())) {
                String text = new org.apache.pdfbox.text.PDFTextStripper().getText(pdf);
                assertThat(text).as(reportType).contains("12.50", expectedText, "Unparsed amount fields excluded: 1")
                        .doesNotContain("$NaN", "$12.30");
                assertThat(text.replaceAll("\\s+", "")).contains(expectedVisibleAmount);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"12.5", "+123", "00012A"})
    void shouldDownloadRemittancePdf_whenOneStoredPaidAmountIsMalformed(String malformed) throws Exception {
        // One such row used to throw from the template and answer HTTP 500 for the whole remittance.
        var rows = java.util.List.of(
                new io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillingRows.RemittanceRow("00100", "FAKE", "Provider",
                        "91234", "S01", "20261015", "20261016", "00001", "FAKE,BC", 9855, "0001234", null, null, null, null, null, null, "0000001"),
                new io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillingRows.RemittanceRow("00100", "FAKE", "Provider",
                        "91234", "S01", "20261015", "20261016", "00001", "FAKE,BC", 9855, malformed, null, null, null, null, null, null, "0000002"));
        try (var reads = mockConstruction(MSPReconcile.class, (reader, context) -> {
            when(reader.getMSPRemittanceQuery(any(), any())).thenReturn(rows);
            when(reader.getProvider(any(), anyInt())).thenReturn(new io.github.carlos_emr.carlos.entities.Provider());
        })) {
            var action = newController(CreateBillingReportController.class);
            Map<String, Object> form = new HashMap<>();
            form.put("docFormat", "pdf");
            form.put("repType", "REP_MSPREM");
            form.put("selPayee", "81234");
            getMockRequest().setParameter("rano", "7");
            assertThat(executeAction(action, Forms.of(CreateBillingReportForm.class, form))).isEqualTo("none");
            assertThat(getMockResponse().getStatus()).isEqualTo(200);
            assertThat(getMockResponse().getContentType()).isEqualTo("application/pdf");
            try (var pdf = org.apache.pdfbox.Loader.loadPDF(getMockResponse().getContentAsByteArray())) {
                String text = new org.apache.pdfbox.text.PDFTextStripper().getText(pdf).replaceAll("\\s+", " ");
                assertThat(text).contains("0000001", "0000002", "12.34", "Unparsed Teleplan amount: " + malformed,
                        "Known amounts only. Unparsed amount fields excluded: 1");
            }
        }
    }

    @BeforeEach
    void prepareSecurity() {
        replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);
        setSessionAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", mockLoggedInInfo);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("r"), isNull())).thenReturn(true);
    }

    @Test
    void shouldDiscardPartialFile_whenGenerationFails() throws Exception {
        var action = new CreateBillingReportController() {
            @Override protected void writeCsv(HttpServletRequest request, CreateBillingReportForm form, OutputStream output) throws Exception {
                output.write("partial synthetic data".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                throw new java.io.IOException("synthetic sensitive error");
            }
        };
        Map<String, Object> form = new HashMap<>();
        form.put("docFormat", "csv"); form.put("repType", "REP_WO");
        try (LogCapture logs = LogCapture.forLogger(CreateBillingReportController.class)) {
            assertThat(executeAction(action, Forms.of(CreateBillingReportForm.class, form))).isEqualTo("none");
            assertThat(getMockResponse().getStatus()).isEqualTo(500);
            assertThat(getMockResponse().getContentAsByteArray()).isEmpty();
            assertThat(getMockResponse().getHeader("Content-Disposition")).isNull();
            assertThat(logs.events()).isNotEmpty()
                    .allSatisfy(event -> assertThat(event.getThrown()).isNull());
            assertThat(logs.messages())
                    .allSatisfy(message -> assertThat(message).doesNotContain("synthetic sensitive error"))
                    .anySatisfy(message -> assertThat(message).contains(java.io.IOException.class.getName()));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"csv", "pdf"})
    void shouldSayTheServerIsBusy_whenEveryReportSessionIsInUse(String format) throws Exception {
        try (var reads = mockConstruction(MSPReconcile.class, (reader, context) -> {
                 when(reader.getS21Record(any())).thenReturn(new io.github.carlos_emr.carlos.entities.S21());
                 when(reader.getProvider(any(), anyInt())).thenReturn(new io.github.carlos_emr.carlos.entities.Provider());
             });
             var jdbc = mockStatic(LegacyJdbcQuery.class);
             var logs = LogCapture.forLogger(CreateBillingReportController.class)) {
            jdbc.when(() -> LegacyJdbcQuery.openReportConnection(anyLong())).thenThrow(new ReportCapacityException());
            var action = newController(CreateBillingReportController.class);
            Map<String, Object> form = new HashMap<>();
            form.put("docFormat", format);
            form.put("repType", "REP_MSPREMSUM");
            form.put("selProv", "ALL");
            getMockRequest().setParameter("rano", "7");
            assertThat(executeAction(action, Forms.of(CreateBillingReportForm.class, form))).isEqualTo("none");
            jdbc.verify(() -> LegacyJdbcQuery.openReportConnection(anyLong()));
            assertThat(logs.events()).isEmpty();
        }
        assertThat(getMockResponse().getStatus()).isEqualTo(503);
        assertThat(getMockResponse().getContentAsByteArray()).isEmpty();
        assertThat(getMockResponse().getHeader("Content-Disposition")).isNull();
        assertThat(getMockRequest().getAttribute(ReportBusyNotice.ATTRIBUTE)).isEqualTo(true);
    }

    @Test
    void shouldSendCompleteFile_whenGenerationSucceeds() throws Exception {
        var action = new CreateBillingReportController() {
            @Override protected void writeCsv(HttpServletRequest request, CreateBillingReportForm form, OutputStream output) throws Exception {
                assertThat(getMockResponse().getHeader("Content-Disposition")).isNull();
                output.write("\"Header\"\n\"Synthetic\"\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
        };
        Map<String, Object> form = new HashMap<>();
        form.put("docFormat", "csv"); form.put("repType", "REP_WO");
        assertThat(executeAction(action, Forms.of(CreateBillingReportForm.class, form))).isEqualTo("none");
        assertThat(getMockResponse().getStatus()).isEqualTo(200);
        assertThat(getMockResponse().getContentAsString()).isEqualTo("\"Header\"\n\"Synthetic\"\n");
        assertThat(getMockResponse().getHeader("Content-Disposition")).isEqualTo("attachment; filename=\"REP_WO.csv\"");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "00000000", "20260230", "not a date"})
    void shouldDownloadUnagedClaim_whenServiceDateIsUnavailable(String serviceDate) throws Exception {
        var action = new CreateBillingReportController() {
            @Override protected void writeCsv(HttpServletRequest request, CreateBillingReportForm form, OutputStream output) throws Exception {
                var bill = new io.github.carlos_emr.carlos.entities.MSPBill();
                bill.setServiceDate(serviceDate);
                bill.setAmount("23.45");
                bill.setAmtOwing("23.45");
                io.github.carlos_emr.carlos.report.export.BcBillingCsv.write(output, "REP_ACCOUNT_REC", java.util.List.of(bill));
            }
        };
        Map<String, Object> form = new HashMap<>();
        form.put("docFormat", "csv"); form.put("repType", "REP_ACCOUNT_REC");
        assertThat(executeAction(action, Forms.of(CreateBillingReportForm.class, form))).isEqualTo("none");
        assertThat(getMockResponse().getStatus()).isEqualTo(200);
        assertThat(getMockResponse().getContentAsString()).contains("\"Unknown age\"", ",\"23.45\"\n");
        assertThat(getMockResponse().getHeader("Content-Disposition")).isEqualTo("attachment; filename=\"REP_ACCOUNT_REC.csv\"");
    }

    @Test
    void shouldDenyExport_whenBillingPrivilegeIsMissing() {
        when(mockSecurityInfoManager.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(false);
        var action = newController(CreateBillingReportController.class);
        Map<String, Object> form = new HashMap<>();
        form.put("docFormat", "csv"); form.put("repType", "REP_WO");
        assertThatThrownBy(() -> executeAction(action, Forms.of(CreateBillingReportForm.class, form))).isInstanceOf(SecurityException.class);
        assertThat(getMockResponse().getContentAsByteArray()).isEmpty();
    }
    @Test
    void shouldDiscardPartialPdf_whenRenderingFails() throws Exception {
        var action = new CreateBillingReportController() {
            @Override protected void renderPdf(HttpServletRequest request, CreateBillingReportForm form, OutputStream output) throws java.io.IOException {
                output.write("%PDF-partial synthetic content".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                throw new java.io.IOException("synthetic sensitive failure");
            }
        };
        Map<String, Object> form = new HashMap<>();
        form.put("docFormat", "pdf"); form.put("repType", "REP_INVOICE");
        try (LogCapture logs = LogCapture.forLogger(CreateBillingReportController.class)) {
            assertThat(executeAction(action, Forms.of(CreateBillingReportForm.class, form))).isEqualTo("none");
            assertThat(getMockResponse().getStatus()).isEqualTo(500);
            assertThat(getMockResponse().getContentAsByteArray()).isEmpty();
            assertThat(getMockResponse().getHeader("Content-Disposition")).isNull();
            assertThat(logs.events()).isNotEmpty().allSatisfy(event -> assertThat(event.getThrown()).isNull());
            assertThat(logs.messages()).allSatisfy(message -> assertThat(message).doesNotContain("synthetic sensitive failure"));
        }
    }

    @Test
    void shouldRefuseNonPdfOutput_whenRendererReturnsNormally() throws Exception {
        var action = new CreateBillingReportController() {
            @Override protected void renderPdf(HttpServletRequest request, CreateBillingReportForm form, OutputStream output) throws java.io.IOException {
                output.write("not a PDF".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            }
        };
        Map<String, Object> form = new HashMap<>();
        form.put("docFormat", "pdf"); form.put("repType", "REP_INVOICE");
        assertThat(executeAction(action, Forms.of(CreateBillingReportForm.class, form))).isEqualTo("none");
        assertThat(getMockResponse().getStatus()).isEqualTo(500);
        assertThat(getMockResponse().getContentAsByteArray()).isEmpty();
        assertThat(getMockResponse().getHeader("Content-Disposition")).isNull();
    }

    @Test
    void shouldRefuseTruncatedPdf_whenItsSignatureIsPresentButTrailerIsMissing() throws Exception {
        var action = new CreateBillingReportController() {
            @Override protected void renderPdf(HttpServletRequest request, CreateBillingReportForm form, OutputStream output) throws java.io.IOException {
                output.write("%PDF-1.7\ntruncated document".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
            }
        };
        Map<String, Object> form = new HashMap<>();
        form.put("docFormat", "pdf"); form.put("repType", "REP_INVOICE");
        assertThat(executeAction(action, Forms.of(CreateBillingReportForm.class, form))).isEqualTo("none");
        assertThat(getMockResponse().getStatus()).isEqualTo(500);
        assertThat(getMockResponse().getContentAsByteArray()).isEmpty();
        assertThat(getMockResponse().getHeader("Content-Disposition")).isNull();
    }

    @Test
    void shouldSendCompletePdf_whenGenerationSucceeds() throws Exception {
        byte[] expected = "%PDF-1.7\nsynthetic complete document\n%%EOF\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        var action = new CreateBillingReportController() {
            @Override protected void renderPdf(HttpServletRequest request, CreateBillingReportForm form, OutputStream output) throws java.io.IOException {
                assertThat(getMockResponse().getHeader("Content-Disposition")).isNull();
                output.write(expected);
            }
        };
        Map<String, Object> form = new HashMap<>();
        form.put("docFormat", "pdf"); form.put("repType", "REP_INVOICE");
        assertThat(executeAction(action, Forms.of(CreateBillingReportForm.class, form))).isEqualTo("none");
        assertThat(getMockResponse().getStatus()).isEqualTo(200);
        assertThat(getMockResponse().getContentType()).isEqualTo("application/pdf");
        assertThat(getMockResponse().getHeader("Content-Disposition")).isEqualTo("attachment; filename=\"REP_INVOICE.pdf\"");
        assertThat(getMockResponse().getContentAsByteArray()).isEqualTo(expected);
    }

    @Test
    void shouldReturnBadRequest_whenProviderHasNoPractitionerNumber() throws Exception {
        var action = new CreateBillingReportController() {
            @Override protected void renderPdf(HttpServletRequest request, CreateBillingReportForm form, OutputStream output) {
                throw new io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO.MissingBcPaymentProviderException();
            }
        };
        Map<String, Object> form = new HashMap<>();
        form.put("docFormat", "pdf"); form.put("repType", "REP_PAYREF");
        assertThat(executeAction(action, Forms.of(CreateBillingReportForm.class, form))).isEqualTo("none");
        assertThat(getMockResponse().getStatus()).isEqualTo(400);
        assertThat(getMockResponse().getContentAsByteArray()).isEmpty();
        assertThat(getMockResponse().getHeader("Content-Disposition")).isNull();
    }

}

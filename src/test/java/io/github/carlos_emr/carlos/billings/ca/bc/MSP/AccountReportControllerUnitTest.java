/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */

package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.stubbing.Stubber;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO.MissingBcPaymentProviderException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ReportBusyNotice;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;
import io.github.carlos_emr.carlos.utility.ReportCapacityException;

/** @since 2026-10-15 */
@DisplayName("Files of the accounting reports of British Columbia")
@Tag("unit")
@Tag("billing")
class AccountReportControllerUnitTest {

    private static final String ADDRESS = "/billing/CA/BC/createBillingReportAction";
    private static final String PDF = "%PDF-1.7\nFAKE document\n%%EOF\n";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final AccountReportComposer reports = mock(AccountReportComposer.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, AccountReportController.class,
            () -> new AccountReportController(reports));
    private final ClinicSettings settings = new ClinicSettings().set("billregion", "BC");

    @BeforeEach
    void allow() {
        when(rights.hasPrivilege(any(), eq("_billing"), eq("r"), isNull())).thenReturn(true);
    }

    @AfterEach
    void close() {
        settings.close();
        pages.close();
    }

    private MockHttpServletResponse ask(String format, String type) throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", ADDRESS);
        request.setParameter("docFormat", format);
        request.setParameter("repType", type);
        return pages.send(request);
    }

    private static Stubber writing(String text) {
        return doAnswer(call -> {
            ((OutputStream) call.getArgument(1)).write(text.getBytes(StandardCharsets.UTF_8));
            return null;
        });
    }

    private static Stubber failingAfter(String text) {
        return doAnswer(call -> {
            ((OutputStream) call.getArgument(1)).write(text.getBytes(StandardCharsets.UTF_8));
            throw new IOException("synthetic sensitive failure");
        });
    }

    private static void assertNoFile(MockHttpServletResponse response, int status) throws Exception {
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(response.getContentAsString()).doesNotContain("FAKE", "synthetic");
    }

    @Test
    void shouldSendTheWholePdf_underTheNameOfTheReport() throws Exception {
        writing(PDF).when(reports).writePdf(any(), any());

        MockHttpServletResponse response = ask("pdf", "REP_INVOICE");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/pdf");
        assertThat(response.getHeader("Content-Disposition")).isEqualTo("attachment; filename=\"REP_INVOICE.pdf\"");
        assertThat(response.getContentAsString()).isEqualTo(PDF);
    }

    @Test
    void shouldSendTheWholeTable_underTheNameOfTheReport() throws Exception {
        writing("\"Header\"\n\"FAKE\"\n").when(reports).writeCsv(any(), any());

        MockHttpServletResponse response = ask("csv", "REP_WO");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/csv");
        assertThat(response.getHeader("Content-Disposition")).isEqualTo("attachment; filename=\"REP_WO.csv\"");
        assertThat(response.getContentLength()).isEqualTo(response.getContentAsByteArray().length);
        assertThat(response.getContentAsString()).isEqualTo("\"Header\"\n\"FAKE\"\n");
    }

    @Test
    void shouldAskForWhatTheFormSays_andForNoInsurerWithoutItsTick() throws Exception {
        writing(PDF).when(reports).writePdf(any(), any());
        MockHttpServletRequest request = pages.signedIn("POST", ADDRESS);
        request.setParameter("docFormat", "pdf");
        request.setParameter("repType", "REP_PAYREF");
        request.setParameter("selAccount", "999998");
        request.setParameter("selPayee", "81234");
        request.setParameter("selProv", "ALL");
        request.setParameter("xml_vdate", "20261101");
        request.setParameter("xml_appointment_date", "20261130");
        request.setParameter("showMSP", "true");

        assertThat(pages.send(request).getStatus()).isEqualTo(200);

        verify(reports).writePdf(eq(new AccountReportForm("pdf", "REP_PAYREF", "999998", "81234", "ALL", "20261101",
                "20261130", false, true, false, false, null)), any());
    }

    @ParameterizedTest
    @CsvSource({"pdf, REP_MSPREM", "csv, REP_MSPREM", "pdf, REP_MSPREMSUM", "csv, REP_MSPREMSUM"})
    void shouldSendTheReportOfARemittance_fromALink(String format, String type) throws Exception {
        writing(PDF).when(reports).writePdf(any(), any());
        MockHttpServletRequest request = pages.signedIn("GET", ADDRESS);
        request.setParameter("docFormat", format);
        request.setParameter("repType", type);
        request.setParameter("rano", "7");
        request.setParameter("selPayee", "81234");

        assertThat(pages.send(request).getStatus()).isEqualTo(200);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {"-, REP_WO, -, -", "xls, REP_WO, -, -", "pdf, -, -, -", "csv, REP_NONE, -, -",
            "pdf, REP_MSPREM, -, 81234", "csv, REP_MSPREM, 7x, 81234", "pdf, REP_MSPREM, 7, -", "csv, REP_MSPREM, 7, ' '",
            "pdf, REP_MSPREMSUM, -, -", "csv, REP_MSPREMSUM, seven, -"})
    void shouldAnswerBadRequest_whenThereIsNoSuchReport(String format, String type, String remittance, String payee)
            throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", ADDRESS);
        if (format != null) request.setParameter("docFormat", format);
        if (type != null) request.setParameter("repType", type);
        if (remittance != null) request.setParameter("rano", remittance);
        if (payee != null) request.setParameter("selPayee", payee);

        assertNoFile(pages.send(request), 400);
        verifyNoInteractions(reports);
    }

    @Test
    void shouldSendNoTable_whenItsWriterFailsInTheMiddle() throws Exception {
        failingAfter("FAKE part").when(reports).writeCsv(any(), any());

        assertNoFile(ask("csv", "REP_WO"), 500);
    }

    @Test
    void shouldSendNoPdf_whenItsWriterFailsInTheMiddle() throws Exception {
        failingAfter("%PDF-FAKE part").when(reports).writePdf(any(), any());

        assertNoFile(ask("pdf", "REP_INVOICE"), 500);
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAKE text", "%PDF-1.7\nFAKE document without its end"})
    void shouldSendNoPdf_whenItIsNotAWholeOne(String written) throws Exception {
        writing(written).when(reports).writePdf(any(), any());

        assertNoFile(ask("pdf", "REP_INVOICE"), 500);
    }

    @ParameterizedTest
    @ValueSource(strings = {"csv", "pdf"})
    void shouldSayThatTheServerIsBusy_whenEveryReportSessionIsInUse(String format) throws Exception {
        IllegalStateException refused = new IllegalStateException(new ReportCapacityException());
        doThrow(refused).when(reports).writePdf(any(), any());
        doThrow(refused).when(reports).writeCsv(any(), any());
        MockHttpServletRequest request = pages.signedIn("POST", ADDRESS);
        request.setParameter("docFormat", format);
        request.setParameter("repType", "REP_PAYREF");

        assertNoFile(pages.send(request), 503);
        assertThat(request.getAttribute(ReportBusyNotice.ATTRIBUTE)).isEqualTo(true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"csv", "pdf"})
    void shouldAnswerBadRequest_whenTheProviderHasNoBillingNumber(String format) throws Exception {
        doThrow(new MissingBcPaymentProviderException()).when(reports).writePdf(any(), any());
        doThrow(new MissingBcPaymentProviderException()).when(reports).writeCsv(any(), any());

        assertNoFile(ask(format, "REP_PAYREF"), 400);
    }

    @Test
    void shouldReadNothing_whenTheRightForBillingIsMissing() throws Exception {
        when(rights.hasPrivilege(any(), eq("_billing"), eq("r"), isNull())).thenReturn(false);

        assertNoFile(ask("csv", "REP_WO"), 403);
        verifyNoInteractions(reports);
    }
}

/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingOnConstants;
import io.github.carlos_emr.carlos.commn.service.BillingInvoicePdfService;
import io.github.carlos_emr.carlos.commn.service.PdfRecordPrinter;
import io.github.carlos_emr.carlos.managers.BillingONManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/** @since 2026-04-17 */
@DisplayName("BillingInvoiceController")
@Tag("unit")
@Tag("billing")
class BillingInvoiceControllerUnitTest {

    private static final byte[] PDF = "%PDF-1.4 FAKE".getBytes(StandardCharsets.US_ASCII);

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final BillingInvoicePdfService pdfs = mock(BillingInvoicePdfService.class);
    private final BillingONManager invoices = mock(BillingONManager.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, BillingInvoiceController.class,
            () -> new BillingInvoiceController(pdfs, invoices));

    @BeforeEach
    void setUp() throws Exception {
        when(rights.hasPrivilege(any(), eq("_billing"), eq("r"), any())).thenReturn(true);
        when(pdfs.invoice(anyInt(), eq(Locale.CANADA))).thenReturn(PDF);
        when(pdfs.invoices(anyList(), eq(Locale.CANADA))).thenReturn(PDF);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    private MockHttpServletResponse send(String method, String address, String field, String... values) throws Exception {
        MockHttpServletRequest request = pages.signedIn(method, address);
        request.addPreferredLocale(Locale.CANADA);
        if (values.length > 0) {
            request.addParameter(field, values);
        }
        return pages.send(request);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/BillingInvoicePrint", "/BillingInvoice"})
    void shouldSendTheInvoice_andNoteThePrint(String address) throws Exception {
        MockHttpServletResponse response = send("POST", address, "invoiceNo", "17");

        assertThat(response.getContentAsByteArray()).isEqualTo(PDF);
        assertThat(response.getContentType()).startsWith("application/pdf");
        assertThat(response.getHeader("Content-Disposition")).matches("attachment; filename=\"BillingInvoice17_[-0-9.]+\\.pdf\"");
        verify(invoices).addPrintedBillingComment(17, Locale.CANADA);
    }

    @Test
    void shouldSendTheTickedInvoices_andNoteEachPrint() throws Exception {
        MockHttpServletResponse response = send("POST", "/BillingInvoiceListPrint", "invoiceAction", "17", "18");

        verify(pdfs).invoices(List.of(17, 18), Locale.CANADA);
        assertThat(response.getContentAsByteArray()).isEqualTo(PDF);
        assertThat(response.getHeader("Content-Disposition")).matches("attachment; filename=\"BillingInvoices_[-0-9.]+\\.pdf\"");
        verify(invoices).addPrintedBillingComment(17, Locale.CANADA);
        verify(invoices).addPrintedBillingComment(18, Locale.CANADA);
    }

    @Test
    void shouldStillSendThePdf_whenThePrintCannotBeNoted() throws Exception {
        doThrow(new IllegalStateException("FAKE failure")).when(invoices).addPrintedBillingComment(17, Locale.CANADA);

        MockHttpServletResponse response = send("POST", "/BillingInvoiceListPrint", "invoiceAction", "17", "18");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsByteArray()).isEqualTo(PDF);
        verify(invoices).addPrintedBillingComment(18, Locale.CANADA);
    }

    @Test
    void shouldAnswerAnErrorWithoutAFile_whenThereIsNoPdf() throws Exception {
        when(pdfs.invoice(17, Locale.CANADA)).thenThrow(new IllegalStateException("FAKE failure"));

        MockHttpServletResponse response = send("POST", "/BillingInvoicePrint", "invoiceNo", "17");

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getHeader("Content-Disposition")).isNull();
        verifyNoInteractions(invoices);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/BillingInvoicePrint", "/BillingInvoice"})
    void shouldAnswerNotFoundWithoutAFile_whenAnInvoiceIsMissing(String address) throws Exception {
        when(pdfs.invoice(999, Locale.CANADA)).thenThrow(new PdfRecordPrinter.InvoiceNotFoundException());

        MockHttpServletResponse response = send("POST", address, "invoiceNo", "999");

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getHeader("Content-Disposition")).isNull();
        verifyNoInteractions(invoices);
    }

    @Test
    void shouldAnswerNotFoundWithoutAFile_whenAListedInvoiceIsMissing() throws Exception {
        when(pdfs.invoices(List.of(17, 999), Locale.CANADA))
                .thenThrow(new PdfRecordPrinter.InvoiceNotFoundException());

        MockHttpServletResponse response = send("POST", "/BillingInvoiceListPrint", "invoiceAction", "17", "999");

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getHeader("Content-Disposition")).isNull();
        verifyNoInteractions(invoices);
    }

    @Test
    void shouldPrintAsManyAsTheListAllows_andRefuseMore() throws Exception {
        String[] allowed = numbers(BillingOnConstants.MAX_INVOICES_PER_LIST_PRINT);
        assertThat(send("POST", "/BillingInvoiceListPrint", "invoiceAction", allowed).getStatus()).isEqualTo(200);
        verify(pdfs).invoices(anyList(), eq(Locale.CANADA));

        MockHttpServletResponse refused = send("POST", "/BillingInvoiceListPrint", "invoiceAction",
                numbers(BillingOnConstants.MAX_INVOICES_PER_LIST_PRINT + 1));

        assertThat(refused.getStatus()).isEqualTo(400);
        assertThat(refused.getErrorMessage()).isEqualTo("Too many invoices selected for one print");
        verify(pdfs).invoices(anyList(), eq(Locale.CANADA));
    }

    private static String[] numbers(int count) {
        return IntStream.rangeClosed(1, count).mapToObj(String::valueOf).toArray(String[]::new);
    }

    /** Mail is not sent any more, and a print in its place would be noted. */
    @Test
    void shouldPrintNothing_whenAnInvoiceIsToBeMailed() throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", "/BillingInvoice");
        request.addParameter("invoiceNo", "17");
        request.addParameter("method", "sendEmail");

        assertThat(pages.send(request).getStatus()).isEqualTo(400);
        verifyNoInteractions(pdfs, invoices);
    }

    @ParameterizedTest
    @CsvSource({"/BillingInvoicePrint, invoiceNo", "/BillingInvoiceListPrint, invoiceAction"})
    void shouldPrintNothing_whenTheRequestIsNotThatOfThePage(String address, String field) throws Exception {
        assertThat(send("POST", address, field).getStatus()).isEqualTo(400);
        assertThat(send("POST", address, field, "FAKE").getStatus()).isEqualTo(400);
        assertThat(send("GET", address, field, "17").getStatus()).isEqualTo(405);
        assertThat(send("HEAD", address, field, "17").getStatus()).isEqualTo(405);
        when(rights.hasPrivilege(any(), eq("_billing"), eq("r"), any())).thenReturn(false);
        assertThat(send("POST", address, field, "17").getStatus()).isEqualTo(403);
        verifyNoInteractions(pdfs, invoices);
    }
}

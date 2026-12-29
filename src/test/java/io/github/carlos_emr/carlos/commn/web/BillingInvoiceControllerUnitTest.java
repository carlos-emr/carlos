/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.commn.web;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingOnConstants;
import io.github.carlos_emr.carlos.commn.service.PdfRecordPrinter;
import io.github.carlos_emr.carlos.managers.BillingONManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.util.ConcatPDF;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.RefusalNotice;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@DisplayName("BillingInvoiceController")
@Tag("unit")
@Tag("billing")
class BillingInvoiceControllerUnitTest extends CarlosUnitTestBase {

    private static final byte[] PDF_BYTES = "%PDF-1.4\n%CARLOS test PDF\n".getBytes(StandardCharsets.US_ASCII);

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager securityInfoManager;
    private BillingONManager billingManager;
    private LoggedInInfo loggedInInfo;
    private String previousInvoiceDir;

    @TempDir
    private Path tempDir;

    @BeforeEach
    void registerActionDependencies() {
        request = new MockHttpServletRequest();
        // The print routes are POST-only (#7154 F8): every print stamps a "Printed" comment.
        request.setMethod("POST");
        response = new MockHttpServletResponse();
        request.addPreferredLocale(Locale.CANADA);

        securityInfoManager = mock(SecurityInfoManager.class);
        billingManager = mock(BillingONManager.class);
        loggedInInfo = mock(LoggedInInfo.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(BillingONManager.class, billingManager);

        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("r"), isNull()))
                .thenReturn(true);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);

        previousInvoiceDir = CarlosProperties.getInstance().getProperty("INVOICE_DIR");
        CarlosProperties.getInstance().setProperty("INVOICE_DIR", tempDir.toString());
    }

    @AfterEach
    void closeStaticMocks() {
        if (previousInvoiceDir == null) {
            CarlosProperties.getInstance().remove("INVOICE_DIR");
        } else {
            CarlosProperties.getInstance().setProperty("INVOICE_DIR", previousInvoiceDir);
        }
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"sendEmail", "sendListEmail"})
    void shouldPrintNothing_whenInvoicesAreToBeEmailed(String method) {
        request.setParameter("method", method);
        request.setParameter("invoiceNo", "1");

        assertThatThrownBy(() -> newController(BillingInvoiceController.class).execute(request, response))
                .isInstanceOf(UnsupportedOperationException.class);

        verifyNoInteractions(billingManager);
    }

    @Test
    void shouldReturnNoResult_whenSingleInvoicePdfIsStreamed() throws Exception {
        request.setParameter("invoiceNo", "1");

        try (MockedConstruction<PdfRecordPrinter> printers = mockPdfPrinterWriting(PDF_BYTES)) {
            String result = newController(BillingInvoiceController.class).getPrintPDF(request, response);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getContentType()).isEqualTo("application/pdf");
            assertThat(response.getHeader("Content-Disposition"))
                    .startsWith("attachment; filename=\"BillingInvoice1_")
                    .endsWith(".pdf\"");
            assertThat(response.getContentAsByteArray()).startsWith(PDF_BYTES);
            assertThat(printers.constructed()).hasSize(1);
            verify(printers.constructed().get(0)).printBillingInvoice(eq(1), eq(Locale.CANADA));
            verify(billingManager).addPrintedBillingComment(eq(1), eq(Locale.CANADA));
        }
    }

    @Test
    void shouldReturnNoResult_whenDedicatedSingleInvoicePrintActionIsSubmitted() throws Exception {
        request.setParameter("invoiceNo", "1");

        try (MockedConstruction<PdfRecordPrinter> printers = mockPdfPrinterWriting(PDF_BYTES)) {
            String result = newController(BillingInvoicePrintController.class).execute(request, response);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getContentType()).isEqualTo("application/pdf");
            assertThat(response.getContentAsByteArray()).startsWith(PDF_BYTES);
            assertThat(printers.constructed()).hasSize(1);
            verify(printers.constructed().get(0)).printBillingInvoice(eq(1), eq(Locale.CANADA));
        }
    }

    @Test
    void shouldReturnNoResultWithHttpError_whenSingleInvoicePrinterWritesNoPdfBytes() throws Exception {
        request.setParameter("invoiceNo", "1");

        try (MockedConstruction<PdfRecordPrinter> printers = mockConstruction(PdfRecordPrinter.class)) {
            String result = newController(BillingInvoiceController.class).getPrintPDF(request, response);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getErrorMessage()).isEqualTo("Unable to generate billing invoice PDF");
            assertThat(response.getContentType()).isNull();
            assertThat(response.getHeader("Content-Disposition")).isNull();
            assertThat(response.getContentAsByteArray()).isEmpty();
            assertThat(printers.constructed()).hasSize(1);
            verify(printers.constructed().get(0)).printBillingInvoice(eq(1), eq(Locale.CANADA));
            verify(billingManager, never()).addPrintedBillingComment(eq(1), eq(Locale.CANADA));
        }
    }

    @Test
    void shouldReturnNoResultWithHttpError_whenSingleInvoicePrinterThrowsBeforeWritingPdf() {
        request.setParameter("invoiceNo", "1");

        try (MockedConstruction<PdfRecordPrinter> printers = mockConstruction(PdfRecordPrinter.class, (mock, context) ->
                doThrow(new IllegalStateException("printer failed"))
                        .when(mock).printBillingInvoice(eq(1), eq(Locale.CANADA)))) {

            assertThatCode(() -> {
                String result = newController(BillingInvoiceController.class).getPrintPDF(request, response);
                assertThat(result).isEqualTo(PageSupport.NONE);
            }).doesNotThrowAnyException();

            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getErrorMessage()).isEqualTo("Unable to generate billing invoice PDF");
            assertThat(response.getContentType()).isNull();
            assertThat(response.getHeader("Content-Disposition")).isNull();
            assertThat(response.getContentAsByteArray()).isEmpty();
            assertThat(printers.constructed()).hasSize(1);
            verify(billingManager, never()).addPrintedBillingComment(eq(1), eq(Locale.CANADA));
        }
    }

    @Test
    void shouldReturnNoResultWithHttpError_whenSingleInvoicePdfExporterDependencyIsMissing() {
        request.setParameter("invoiceNo", "1");

        try (MockedConstruction<PdfRecordPrinter> printers = mockConstruction(PdfRecordPrinter.class, (mock, context) ->
                doThrow(new NoClassDefFoundError("com/lowagie/text/SplitCharacter"))
                        .when(mock).printBillingInvoice(eq(1), eq(Locale.CANADA)))) {

            assertThatCode(() -> {
                String result = newController(BillingInvoiceController.class).getPrintPDF(request, response);
                assertThat(result).isEqualTo(PageSupport.NONE);
            }).doesNotThrowAnyException();

            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getErrorMessage()).isEqualTo("Unable to generate billing invoice PDF");
            assertThat(response.getContentType()).isNull();
            assertThat(response.getHeader("Content-Disposition")).isNull();
            assertThat(response.getContentAsByteArray()).isEmpty();
            assertThat(printers.constructed()).hasSize(1);
            verify(billingManager, never()).addPrintedBillingComment(eq(1), eq(Locale.CANADA));
        }
    }

    @Test
    void shouldReturnNoResultWithHttpError_whenSingleInvoiceNumberHasNoDigits() throws Exception {
        request.setParameter("invoiceNo", "abc");

        try (MockedConstruction<PdfRecordPrinter> printers = mockConstruction(PdfRecordPrinter.class)) {
            String result = newController(BillingInvoiceController.class).getPrintPDF(request, response);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getErrorMessage()).isEqualTo("Unable to generate billing invoice PDF");
            assertThat(response.getContentType()).isNull();
            assertThat(response.getContentAsByteArray()).isEmpty();
            assertThat(printers.constructed()).isEmpty();
            verify(billingManager, never()).addPrintedBillingComment(any(Integer.class), any(Locale.class));
        }
    }

    @Test
    void shouldReturnNoResult_whenSingleInvoicePrintedCommentCannotBeRecorded() throws Exception {
        request.setParameter("invoiceNo", "1");
        doThrow(new RuntimeException("comment failed"))
                .when(billingManager).addPrintedBillingComment(eq(1), eq(Locale.CANADA));

        try (MockedConstruction<PdfRecordPrinter> printers = mockPdfPrinterWriting(PDF_BYTES)) {
            String result = newController(BillingInvoiceController.class).getPrintPDF(request, response);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getContentType()).isEqualTo("application/pdf");
            assertThat(response.getHeader("Content-Disposition"))
                    .startsWith("attachment; filename=\"BillingInvoice1_")
                    .endsWith(".pdf\"");
            assertThat(response.getContentAsByteArray()).startsWith(PDF_BYTES);
            assertThat(printers.constructed()).hasSize(1);
            verify(printers.constructed().get(0)).printBillingInvoice(eq(1), eq(Locale.CANADA));
            verify(billingManager).addPrintedBillingComment(eq(1), eq(Locale.CANADA));
        }
    }

    @Test
    void shouldReturnNoResultWithHttpError_whenSingleInvoiceResponseStreamCannotBeOpened() throws Exception {
        request.setParameter("invoiceNo", "1");
        HttpServletResponse failingResponse = mock(HttpServletResponse.class);
        when(failingResponse.isCommitted()).thenReturn(false);
        doThrow(new IllegalStateException("writer already used")).when(failingResponse).getOutputStream();

        try (MockedConstruction<PdfRecordPrinter> printers = mockPdfPrinterWriting(PDF_BYTES)) {
            assertThatCode(() -> {
                String result = newController(BillingInvoiceController.class).getPrintPDF(request, failingResponse);

                assertThat(result).isEqualTo(PageSupport.NONE);
            }).doesNotThrowAnyException();

            verify(failingResponse).sendError(500, "Unable to generate billing invoice PDF");
            assertThat(printers.constructed()).hasSize(1);
            verify(printers.constructed().get(0)).printBillingInvoice(eq(1), eq(Locale.CANADA));
            verify(billingManager, never()).addPrintedBillingComment(eq(1), eq(Locale.CANADA));
        }
    }

    @Test
    void shouldReturnNoResult_whenInvoiceListPdfIsStreamed() throws Exception {
        request.setParameter("invoiceAction", "1", "8");

        try (MockedConstruction<PdfRecordPrinter> printers = mockPdfPrinterWriting(PDF_BYTES);
             MockedStatic<ConcatPDF> concatPdfMock = mockStatic(ConcatPDF.class)) {
            concatPdfMock.when(() -> ConcatPDF.concat(any(ArrayList.class), any(OutputStream.class)))
                    .thenAnswer(invocation -> {
                        ((OutputStream) invocation.getArgument(1)).write(PDF_BYTES);
                        return null;
                    });

            String result = newController(BillingInvoiceController.class).getListPrintPDF(request, response);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getContentType()).isEqualTo("application/pdf");
            assertThat(response.getHeader("Content-Disposition"))
                    .startsWith("attachment; filename=\"BillingInvoices_")
                    .endsWith(".pdf\"");
            assertThat(response.getContentAsByteArray()).startsWith(PDF_BYTES);
            assertThat(printers.constructed()).hasSize(2);
            verify(printers.constructed().get(0)).printBillingInvoice(eq(1), eq(Locale.CANADA));
            verify(printers.constructed().get(1)).printBillingInvoice(eq(8), eq(Locale.CANADA));
            verify(billingManager).addPrintedBillingComment(eq(1), eq(Locale.CANADA));
            verify(billingManager).addPrintedBillingComment(eq(8), eq(Locale.CANADA));
            concatPdfMock.verify(() -> ConcatPDF.concat(any(ArrayList.class), any(OutputStream.class)));
        }
    }

    @Test
    void shouldReturnNoResult_whenDedicatedInvoiceListPrintActionIsSubmitted() throws Exception {
        request.setParameter("invoiceAction", "1", "8");

        try (MockedConstruction<PdfRecordPrinter> printers = mockPdfPrinterWriting(PDF_BYTES);
             MockedStatic<ConcatPDF> concatPdfMock = mockStatic(ConcatPDF.class)) {
            concatPdfMock.when(() -> ConcatPDF.concat(any(ArrayList.class), any(OutputStream.class)))
                    .thenAnswer(invocation -> {
                        ((OutputStream) invocation.getArgument(1)).write(PDF_BYTES);
                        return null;
                    });

            String result = newController(BillingInvoiceListPrintController.class).execute(request, response);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getContentType()).isEqualTo("application/pdf");
            assertThat(response.getContentAsByteArray()).startsWith(PDF_BYTES);
            assertThat(printers.constructed()).hasSize(2);
            verify(printers.constructed().get(0)).printBillingInvoice(eq(1), eq(Locale.CANADA));
            verify(printers.constructed().get(1)).printBillingInvoice(eq(8), eq(Locale.CANADA));
        }
    }

    @Test
    void shouldReturnNoResultWithHttpError_whenInvoiceListMergeWritesNoPdfBytes() throws Exception {
        request.setParameter("invoiceAction", "1", "8");

        try (MockedConstruction<PdfRecordPrinter> printers = mockPdfPrinterWriting(PDF_BYTES);
             MockedStatic<ConcatPDF> concatPdfMock = mockStatic(ConcatPDF.class)) {

            String result = newController(BillingInvoiceController.class).getListPrintPDF(request, response);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getErrorMessage()).isEqualTo("Unable to generate billing invoice PDF");
            assertThat(response.getContentType()).isNull();
            assertThat(response.getHeader("Content-Disposition")).isNull();
            assertThat(response.getContentAsByteArray()).isEmpty();
            assertThat(printers.constructed()).hasSize(2);
            concatPdfMock.verify(() -> ConcatPDF.concat(any(ArrayList.class), any(OutputStream.class)));
            verify(billingManager, never()).addPrintedBillingComment(eq(1), eq(Locale.CANADA));
            verify(billingManager, never()).addPrintedBillingComment(eq(8), eq(Locale.CANADA));
        }
    }

    @Test
    void shouldRefuseTheEntireInvoiceList_whenTheSecondStagingFileCannotBeCreated() throws Exception {
        request.setParameter("invoiceAction", "1", "8");
        byte[] invoice;
        try (var document = new PDDocument(); var bytes = new ByteArrayOutputStream()) {
            document.addPage(new PDPage());
            document.save(bytes);
            invoice = bytes.toByteArray();
        }
        Path firstStage = Files.createTempFile(tempDir, "merge-", ".pdf");
        try (MockedConstruction<PdfRecordPrinter> printers = mockPdfPrinterWriting(invoice);
             var paths = mockStatic(PathValidationUtils.class, CALLS_REAL_METHODS)) {
            paths.when(() -> PathValidationUtils.createSecureTempFile("pdf-merge-source-", ".pdf"))
                    .thenReturn(firstStage.toFile())
                    .thenThrow(new IOException("FAKE merger staging unavailable"));

            assertThat(newController(BillingInvoiceController.class).getListPrintPDF(request, response)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getContentAsByteArray()).isEmpty();
            assertThat(printers.constructed()).hasSize(2);
            verify(billingManager, never()).addPrintedBillingComment(any(Integer.class), any(Locale.class));
        }
        assertThat(firstStage).doesNotExist();
    }

    @Test
    void shouldRejectGet_beforePrintingSingleInvoice() throws Exception {
        request.setMethod("GET");
        request.setParameter("invoiceNo", "1");

        try (MockedConstruction<PdfRecordPrinter> printers = mockPdfPrinterWriting(PDF_BYTES)) {
            String result = PageRequests.answer(newController(BillingInvoicePrintController.class), securityInfoManager, request, response);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            assertThat(response.getContentAsByteArray()).isEmpty();
            assertThat(printers.constructed()).isEmpty();
            verify(billingManager, never()).addPrintedBillingComment(any(Integer.class), any(Locale.class));
        }
    }

    @Test
    void shouldRejectHead_beforePrintingInvoiceList() throws Exception {
        request.setMethod("HEAD");
        request.setParameter("invoiceAction", "1");

        try (MockedConstruction<PdfRecordPrinter> printers = mockPdfPrinterWriting(PDF_BYTES);
             MockedStatic<ConcatPDF> concatPdfMock = mockStatic(ConcatPDF.class)) {
            String result = PageRequests.answer(newController(BillingInvoiceListPrintController.class), securityInfoManager, request, response);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            assertThat(printers.constructed()).isEmpty();
            assertThat(listInvoiceDir()).isEmpty();
            concatPdfMock.verifyNoInteractions();
            verify(billingManager, never()).addPrintedBillingComment(any(Integer.class), any(Locale.class));
        }
    }

    @Test
    void shouldRejectGet_whenDedicatedListPrintRouteIsOpenedByLink() throws Exception {
        request.setMethod("GET");
        request.setParameter("invoiceAction", "1");

        try (MockedConstruction<PdfRecordPrinter> printers = mockPdfPrinterWriting(PDF_BYTES)) {
            DeclaredMethods.refuse(newController(BillingInvoiceListPrintController.class), "execute", request, response);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            assertThat(printers.constructed()).isEmpty();
            verify(billingManager, never()).addPrintedBillingComment(any(Integer.class), any(Locale.class));
        }
    }

    @Test
    void shouldPrintList_whenExactlyLimitInvoicesSelected() throws Exception {
        request.setParameter("invoiceAction", invoiceNumbers(BillingOnConstants.MAX_INVOICES_PER_LIST_PRINT));

        try (MockedConstruction<PdfRecordPrinter> printers = mockPdfPrinterWriting(PDF_BYTES);
             MockedStatic<ConcatPDF> concatPdfMock = mockStatic(ConcatPDF.class)) {
            concatPdfMock.when(() -> ConcatPDF.concat(any(ArrayList.class), any(OutputStream.class)))
                    .thenAnswer(invocation -> {
                        ((OutputStream) invocation.getArgument(1)).write(PDF_BYTES);
                        return null;
                    });

            String result = newController(BillingInvoiceController.class).getListPrintPDF(request, response);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentType()).isEqualTo("application/pdf");
            assertThat(printers.constructed()).hasSize(100);
            verify(billingManager, times(100)).addPrintedBillingComment(any(Integer.class), eq(Locale.CANADA));
            verify(billingManager).addPrintedBillingComment(eq(100), eq(Locale.CANADA));
        }
    }

    @Test
    void shouldRefuseListPrint_whenMoreThanLimitInvoicesSelected() throws Exception {
        request.setParameter("invoiceAction", invoiceNumbers(BillingOnConstants.MAX_INVOICES_PER_LIST_PRINT + 1));

        try (MockedConstruction<PdfRecordPrinter> printers = mockPdfPrinterWriting(PDF_BYTES);
             MockedStatic<ConcatPDF> concatPdfMock = mockStatic(ConcatPDF.class)) {
            String result = newController(BillingInvoiceController.class).getListPrintPDF(request, response);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE))
                    .isEqualTo("error.refusal.billingInvoiceListTooLarge");
            assertThat(response.getContentType()).isNull();
            assertThat(response.getContentAsByteArray()).isEmpty();
            assertThat(printers.constructed()).isEmpty();
            assertThat(listInvoiceDir()).isEmpty();
            concatPdfMock.verifyNoInteractions();
            verify(billingManager, never()).addPrintedBillingComment(any(Integer.class), any(Locale.class));
        }
    }

    @Test
    void shouldRefuseWholeList_whenOneInvoiceFailsToRender() throws Exception {
        request.setParameter("invoiceAction", "1", "8");

        try (MockedConstruction<PdfRecordPrinter> printers = mockConstruction(PdfRecordPrinter.class, (mock, context) -> {
                if (context.getCount() == 2) {
                    doThrow(new IllegalStateException("FAKE render failure"))
                            .when(mock).printBillingInvoice(any(Integer.class), any(Locale.class));
                } else {
                    doAnswer(invocation -> {
                        ((OutputStream) context.arguments().get(0)).write(PDF_BYTES);
                        return null;
                    }).when(mock).printBillingInvoice(any(Integer.class), any(Locale.class));
                }
            });
             MockedStatic<ConcatPDF> concatPdfMock = mockStatic(ConcatPDF.class)) {
            String result = newController(BillingInvoiceController.class).getListPrintPDF(request, response);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getErrorMessage()).isEqualTo("Unable to generate billing invoice PDF");
            assertThat(response.getContentType()).isNull();
            assertThat(response.getContentAsByteArray()).isEmpty();
            assertThat(printers.constructed()).hasSize(2);
            concatPdfMock.verifyNoInteractions();
            verify(billingManager, never()).addPrintedBillingComment(any(Integer.class), any(Locale.class));
        }
    }

    @Test
    void shouldRefuseWholeList_whenOneInvoiceNumberIsNotANumber() throws Exception {
        request.setParameter("invoiceAction", "1", "FAKE");

        try (MockedConstruction<PdfRecordPrinter> printers = mockPdfPrinterWriting(PDF_BYTES);
             MockedStatic<ConcatPDF> concatPdfMock = mockStatic(ConcatPDF.class)) {
            String result = newController(BillingInvoiceController.class).getListPrintPDF(request, response);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getErrorMessage()).isEqualTo("Unable to generate billing invoice PDF");
            assertThat(response.getContentAsByteArray()).isEmpty();
            assertThat(printers.constructed()).hasSize(1);
            concatPdfMock.verifyNoInteractions();
            verify(billingManager, never()).addPrintedBillingComment(any(Integer.class), any(Locale.class));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "<html>FAKE Jasper error page</html>"})
    void shouldRefuseWholeList_whenOneInvoiceRendersNoPdf(String secondInvoiceOutput) throws Exception {
        // PdfRecordPrinter swallows Jasper fill/export and logo failures and leaves no PDF behind.
        request.setParameter("invoiceAction", "1", "8");
        byte[] notPdf = secondInvoiceOutput.getBytes(StandardCharsets.US_ASCII);

        try (MockedConstruction<PdfRecordPrinter> printers = mockConstruction(PdfRecordPrinter.class, (mock, context) ->
                doAnswer(invocation -> {
                    ((OutputStream) context.arguments().get(0)).write(context.getCount() == 2 ? notPdf : PDF_BYTES);
                    return null;
                }).when(mock).printBillingInvoice(any(Integer.class), any(Locale.class)));
             MockedStatic<ConcatPDF> concatPdfMock = mockStatic(ConcatPDF.class)) {
            String result = newController(BillingInvoiceController.class).getListPrintPDF(request, response);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getErrorMessage()).isEqualTo("Unable to generate billing invoice PDF");
            assertThat(response.getContentType()).isNull();
            assertThat(response.getContentAsByteArray()).isEmpty();
            assertThat(printers.constructed()).hasSize(2);
            concatPdfMock.verifyNoInteractions();
            verify(billingManager, never()).addPrintedBillingComment(any(Integer.class), any(Locale.class));
            // The first invoice's copy stays in INVOICE_DIR as before; the failed one leaves no empty copy.
            assertThat(listInvoiceDir()).singleElement()
                    .satisfies(copy -> assertThat(copy.getFileName().toString()).startsWith("BillingInvoice1_"));
        }
    }

    @Test
    void shouldRefuseWholeList_whenMergeLeavesOutAnInvoice() throws Exception {
        request.setParameter("invoiceAction", "1", "8");

        try (MockedConstruction<PdfRecordPrinter> printers = mockPdfPrinterWriting(PDF_BYTES);
             MockedStatic<ConcatPDF> concatPdfMock = mockStatic(ConcatPDF.class)) {
            concatPdfMock.when(() -> ConcatPDF.concat(any(ArrayList.class), any(OutputStream.class)))
                    .thenAnswer(invocation -> {
                        // A damaged copy is skipped by the lenient merge, which still writes a PDF.
                        ((OutputStream) invocation.getArgument(1)).write(PDF_BYTES);
                        return 1;
                    });

            String result = newController(BillingInvoiceController.class).getListPrintPDF(request, response);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getErrorMessage()).isEqualTo("Unable to generate billing invoice PDF");
            assertThat(response.getContentType()).isNull();
            assertThat(response.getContentAsByteArray()).isEmpty();
            assertThat(printers.constructed()).hasSize(2);
            verify(billingManager, never()).addPrintedBillingComment(any(Integer.class), any(Locale.class));
            assertThat(listInvoiceDir()).hasSize(2);
        }
    }

    @Test
    void shouldReturnNoResultWithHttpError_whenSingleInvoicePrinterWritesNonPdfBytes() throws Exception {
        request.setParameter("invoiceNo", "1");

        try (MockedConstruction<PdfRecordPrinter> printers =
                     mockPdfPrinterWriting("<html>FAKE Jasper error page</html>".getBytes(StandardCharsets.US_ASCII))) {
            String result = newController(BillingInvoiceController.class).getPrintPDF(request, response);

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getErrorMessage()).isEqualTo("Unable to generate billing invoice PDF");
            assertThat(response.getContentType()).isNull();
            assertThat(response.getContentAsByteArray()).isEmpty();
            assertThat(printers.constructed()).hasSize(1);
            verify(billingManager, never()).addPrintedBillingComment(any(Integer.class), any(Locale.class));
        }
    }

    private static String[] invoiceNumbers(int count) {
        return IntStream.rangeClosed(1, count).mapToObj(String::valueOf).toArray(String[]::new);
    }

    private List<Path> listInvoiceDir() throws IOException {
        try (Stream<Path> files = Files.list(tempDir)) {
            return files.toList();
        }
    }

    private MockedConstruction<PdfRecordPrinter> mockPdfPrinterWriting(byte[] bytes) {
        return mockConstruction(PdfRecordPrinter.class, (mock, context) ->
                doAnswer(invocation -> {
                    ((OutputStream) context.arguments().get(0)).write(bytes);
                    return null;
                }).when(mock).printBillingInvoice(any(Integer.class), any(Locale.class)));
    }
}

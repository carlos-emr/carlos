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
 * Modifications by CARLOS Contributors, 2026: rewritten from BillingInvoice2ActionUnitTest.java.
 */

package io.github.carlos_emr.carlos.commn.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import org.apache.pdfbox.Loader;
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

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnInvoiceTotalsService;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;

/**
 * Invoice 2 has two pages, invoice 9 cannot be printed, every other one has a page.
 *
 * @since 2026-12-31
 */
@DisplayName("BillingInvoicePdfService")
@Tag("unit")
@Tag("billing")
class BillingInvoicePdfServiceUnitTest {

    private static final List<Integer> GOOD_AND_BROKEN = List.of(1, 9);

    private final BillingInvoicePdfService pdfs = new BillingInvoicePdfService(
            mock(BillingONCHeader1Dao.class),
            mock(BillingONExtDao.class),
            mock(ProviderDao.class),
            mock(ClinicDAO.class),
            mock(BillingOnInvoiceTotalsService.class),
            mock(EFormValueDao.class));
    private MockedConstruction<PdfRecordPrinter> printers;
    private byte[] outputOfTheBrokenOne = {};
    private boolean missingInvoiceNine;
    private String earlierDirectory;
    @TempDir
    private Path copies;

    @BeforeEach
    void setUp() {
        missingInvoiceNine = false;
        earlierDirectory = CarlosProperties.getInstance().getProperty("INVOICE_DIR");
        CarlosProperties.getInstance().setProperty("INVOICE_DIR", copies.toString());
        printers = mockConstruction(PdfRecordPrinter.class, (printer, made) -> doAnswer(call -> {
            int number = call.getArgument(0);
            OutputStream out = (OutputStream) made.arguments().getFirst();
            if (number == 9) {
                if (missingInvoiceNine) {
                    throw new PdfRecordPrinter.InvoiceNotFoundException();
                }
                out.write(outputOfTheBrokenOne);
            } else {
                print(number == 2 ? 2 : 1, out);
            }
            return null;
        }).when(printer).printBillingInvoice(anyInt(), eq(Locale.CANADA)));
    }

    private static void print(int pages, OutputStream out) throws IOException {
        try (PDDocument pdf = new PDDocument()) {
            for (int page = 0; page < pages; page++) {
                pdf.addPage(new PDPage());
            }
            pdf.save(out);
        }
    }

    @AfterEach
    void tearDown() {
        printers.close();
        if (earlierDirectory == null) {
            CarlosProperties.getInstance().remove("INVOICE_DIR");
        } else {
            CarlosProperties.getInstance().setProperty("INVOICE_DIR", earlierDirectory);
        }
    }

    @Test
    void shouldPrintOneInvoice_withoutACopy() throws Exception {
        assertThat(pages(pdfs.invoice(2, Locale.CANADA))).isEqualTo(2);
        assertThat(copies).isEmptyDirectory();
    }

    @Test
    void shouldPrintSeveralAsOne_andKeepACopyOfEach() throws Exception {
        assertThat(pages(pdfs.invoices(List.of(1, 2, 3), Locale.CANADA))).isEqualTo(4);

        try (Stream<Path> files = Files.list(copies)) {
            assertThat(files.map(file -> file.getFileName().toString().split("_")[0]))
                    .containsExactlyInAnyOrder("BillingInvoice1", "BillingInvoice2", "BillingInvoice3");
        }
    }

    /** The printer logs its failures and returns, so what it has written decides. */
    @ParameterizedTest
    @ValueSource(strings = {"", "%P", "FAKE error text"})
    void shouldGiveNoPdf_whenOneOfTheInvoicesHasNone(String output) throws Exception {
        outputOfTheBrokenOne = output.getBytes(StandardCharsets.US_ASCII);

        assertThatThrownBy(() -> pdfs.invoice(9, Locale.CANADA)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> pdfs.invoices(GOOD_AND_BROKEN, Locale.CANADA)).isInstanceOf(IllegalStateException.class);
        try (Stream<Path> files = Files.list(copies)) {
            assertThat(files.map(file -> file.getFileName().toString())).noneMatch(name -> name.startsWith("BillingInvoice9"));
        }
    }

    /** Such a copy begins like a PDF, but the merge cannot read it. */
    @Test
    void shouldGiveNoPdf_whenOneOfTheInvoicesIsDamaged() {
        outputOfTheBrokenOne = "%PDF-1.4 FAKE damaged".getBytes(StandardCharsets.US_ASCII);

        assertThatThrownBy(() -> pdfs.invoices(GOOD_AND_BROKEN, Locale.CANADA)).isInstanceOf(RuntimeException.class);
    }

    @Test
    void shouldWriteNoCopies_whenALaterInvoiceIsMissing() {
        missingInvoiceNine = true;

        assertThatThrownBy(() -> pdfs.invoices(GOOD_AND_BROKEN, Locale.CANADA))
                .isInstanceOf(PdfRecordPrinter.InvoiceNotFoundException.class);
        assertThat(copies).isEmptyDirectory();
    }

    @Test
    void shouldGiveNoPdf_whenACopyCannotBeStored() {
        CarlosProperties.getInstance().setProperty("INVOICE_DIR", copies.resolve("missing").toString());

        List<Integer> invoice = List.of(1);
        assertThatThrownBy(() -> pdfs.invoices(invoice, Locale.CANADA)).isInstanceOf(IOException.class);
    }

    private static int pages(byte[] pdf) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return document.getNumberOfPages();
        }
    }
}

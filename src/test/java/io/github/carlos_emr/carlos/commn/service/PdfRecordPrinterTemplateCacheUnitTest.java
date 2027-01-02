/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.commn.service;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.util.DateUtils;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JRParameter;
import net.sf.jasperreports.engine.JasperReport;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnInvoiceTotalsService;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONExt;
import io.github.carlos_emr.carlos.commn.model.BillingONPayment;
import io.github.carlos_emr.carlos.commn.dao.BillingONPaymentDao;
import java.math.BigDecimal;
import java.util.List;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Pins the one-entry compiled invoice template cache behind {@link PdfRecordPrinter#printBillingInvoice}.
 *
 * <p>A list print rendered each invoice by compiling the Jasper template again (#7154 F6). The
 * cache keeps the last good compile, keyed by the template's source and, for a clinic template
 * file, its modification time and length, so an edited file is compiled again and a failed compile
 * is never kept.</p>
 *
 * @since 2026-12-10
 */
@DisplayName("PdfRecordPrinter billing invoice template cache")
@Tag("unit")
@Tag("billing")
class PdfRecordPrinterTemplateCacheUnitTest extends CarlosUnitTestBase {

    private static final String DEFAULT_TEMPLATE = "org/oscarehr/common/web/BillingInvoiceTemplate.jrxml";
    private static final String TEMPLATE_PROPERTY = "billing_template_file";

    @TempDir
    Path tempDir;

    private String previousTemplateFile;
    private BillingONCHeader1Dao billingONCHeader1Dao;
    private BillingONExtDao billingONExtDao;
    private ProviderDao providerDao;
    private ClinicDAO clinicDao;
    private EFormValueDao eFormValueDao;

    @BeforeEach
    void registerPrinterDependencies() {
        billingONCHeader1Dao = mock(BillingONCHeader1Dao.class);
        billingONExtDao = mock(BillingONExtDao.class);
        providerDao = mock(ProviderDao.class);
        clinicDao = mock(ClinicDAO.class);
        eFormValueDao = mock(EFormValueDao.class);
        previousTemplateFile = CarlosProperties.getInstance().getProperty(TEMPLATE_PROPERTY);
    }

    private PdfRecordPrinter printer(ByteArrayOutputStream out, BillingOnInvoiceTotalsService totals) {
        return new PdfRecordPrinter(out, billingONCHeader1Dao, billingONExtDao, providerDao, clinicDao,
                totals, eFormValueDao);
    }

    @AfterEach
    void restoreTemplateProperty() {
        if (previousTemplateFile == null) {
            CarlosProperties.getInstance().remove(TEMPLATE_PROPERTY);
        } else {
            CarlosProperties.getInstance().setProperty(TEMPLATE_PROPERTY, previousTemplateFile);
        }
    }

    @Test
    void shouldPrintTheLedgerBalance_whenALegacyPaymentIsFollowedByARefund() throws Exception {
        Path template = tempDir.resolve("balance.jrxml");
        Files.writeString(template, """
                <jasperReport name="balance" pageWidth="300" pageHeight="100" columnWidth="260">
                    <parameter name="balance_owing" class="java.lang.String"/>
                    <detail><band height="20"><element kind="textField" x="0" y="0" width="220" height="20">
                        <expression><![CDATA["Balance Due: " + $P{balance_owing}]]></expression>
                    </element></band></detail>
                </jasperReport>
                """);
        CarlosProperties.getInstance().setProperty(TEMPLATE_PROPERTY, template.toString());
        var header = new BillingONCHeader1();
        header.setTotal(new BigDecimal("100.00"));
        header.setPaid(new BigDecimal("40.00"));
        when(billingONCHeader1Dao.find(Integer.valueOf(42))).thenReturn(header);
        var paymentDao = mock(BillingONPaymentDao.class);
        var payment = new BillingONPayment();
        payment.setId(1);
        payment.setBillingNo(42);
        var linked = new BillingONExt();
        linked.setId(1);
        linked.setPaymentId(1);
        linked.setBillingNo(42);
        linked.setKeyVal("payment");
        linked.setValue("60.00");
        payment.getBillingONExtItems().add(linked);
        var refund = new BillingONPayment();
        refund.setId(2);
        refund.setBillingNo(42);
        refund.setTotal_refund(new BigDecimal("20.00"));
        when(paymentDao.find3rdPartyPaymentsByBillingNoWithExtItems(42)).thenReturn(List.of(payment, refund));
        var totals = new BillingOnInvoiceTotalsService(billingONCHeader1Dao, paymentDao);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        printer(out, totals).printBillingInvoice(42, Locale.CANADA);
        try (var pdf = org.apache.pdfbox.Loader.loadPDF(out.toByteArray())) {
            assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(pdf)).contains("Balance Due: 60.00");
        }
    }

    @Test
    void shouldPrintTheDateAndLeaveBalanceBlank_whenBalanceIsUnavailable() throws Exception {
        Path template = tempDir.resolve("unavailable-balance.jrxml");
        Files.writeString(template, """
                <jasperReport name="unavailableBalance" pageWidth="360" pageHeight="100" columnWidth="320">
                    <parameter name="balance_owing" class="java.lang.String"/>
                    <parameter name="billing_print_date" class="java.lang.String"/>
                    <detail><band height="20"><element kind="textField" x="0" y="0" width="320" height="20">
                        <expression><![CDATA["Balance Due: [" + $P{balance_owing} + "] Printed: " + $P{billing_print_date}]]></expression>
                    </element></band></detail>
                </jasperReport>
                """);
        CarlosProperties.getInstance().setProperty(TEMPLATE_PROPERTY, template.toString());
        when(billingONCHeader1Dao.find(Integer.valueOf(42))).thenReturn(new BillingONCHeader1());
        var totals = mock(BillingOnInvoiceTotalsService.class);
        when(totals.calculateBalanceOwing(42)).thenReturn(null);

        String dateBefore = DateUtils.formatDate(new Date(), Locale.CANADA);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        printer(out, totals).printBillingInvoice(42, Locale.CANADA);
        String dateAfter = DateUtils.formatDate(new Date(), Locale.CANADA);

        try (var pdf = org.apache.pdfbox.Loader.loadPDF(out.toByteArray())) {
            assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(pdf).strip())
                    .isIn("Balance Due: [] Printed: " + dateBefore, "Balance Due: [] Printed: " + dateAfter);
        }
    }

    @Test
    void shouldReuseCompiledDefaultTemplate_whenCalledTwice() throws Exception {
        CarlosProperties.getInstance().setProperty(TEMPLATE_PROPERTY, "");

        JasperReport first = PdfRecordPrinter.billingInvoiceTemplate();
        JasperReport second = PdfRecordPrinter.billingInvoiceTemplate();

        assertThat(first).isNotNull();
        assertThat(first.getName()).isEqualTo("billingInvoice");
        assertThat(second).isSameAs(first);
    }

    @Test
    void shouldReuseCompiledFileTemplate_whenFileIsUnchanged() throws Exception {
        Path template = writeDefaultTemplate();
        CarlosProperties.getInstance().setProperty(TEMPLATE_PROPERTY, template.toString());

        JasperReport first = PdfRecordPrinter.billingInvoiceTemplate();
        JasperReport second = PdfRecordPrinter.billingInvoiceTemplate();

        assertThat(second).isSameAs(first);
    }

    @Test
    void shouldRecompile_whenTemplateFileChanges() throws Exception {
        Path template = writeDefaultTemplate();
        CarlosProperties.getInstance().setProperty(TEMPLATE_PROPERTY, template.toString());
        JasperReport first = PdfRecordPrinter.billingInvoiceTemplate();
        long firstModified = template.toFile().lastModified();

        String edited = Files.readString(template, StandardCharsets.UTF_8).replaceFirst(
                "<parameter name=\"invoice_no\"",
                "<parameter name=\"fake_extra\" class=\"java.lang.String\" />\n\t<parameter name=\"invoice_no\"");
        Files.writeString(template, edited, StandardCharsets.UTF_8);
        assertThat(template.toFile().setLastModified(firstModified + 2000)).isTrue();

        JasperReport second = PdfRecordPrinter.billingInvoiceTemplate();

        assertThat(second).isNotSameAs(first);
        assertThat(parameterNames(first)).doesNotContain("fake_extra");
        assertThat(parameterNames(second)).contains("fake_extra");
    }

    @Test
    void shouldRecompile_whenTemplateSettingMovesBetweenFileAndDefault() throws Exception {
        CarlosProperties.getInstance().setProperty(TEMPLATE_PROPERTY, "");
        JasperReport defaultReport = PdfRecordPrinter.billingInvoiceTemplate();
        Path template = writeDefaultTemplate();
        CarlosProperties.getInstance().setProperty(TEMPLATE_PROPERTY, template.toString());

        JasperReport fileReport = PdfRecordPrinter.billingInvoiceTemplate();
        CarlosProperties.getInstance().setProperty(TEMPLATE_PROPERTY, "");
        JasperReport defaultAgain = PdfRecordPrinter.billingInvoiceTemplate();

        assertThat(fileReport).isNotSameAs(defaultReport);
        assertThat(defaultAgain).isNotSameAs(fileReport);
    }

    @Test
    void shouldNotCacheFailedCompile_whenTemplateIsInvalid() throws Exception {
        Path template = tempDir.resolve("invoice.jrxml");
        Files.writeString(template, "not xml", StandardCharsets.UTF_8);
        CarlosProperties.getInstance().setProperty(TEMPLATE_PROPERTY, template.toString());

        assertThatThrownBy(PdfRecordPrinter::billingInvoiceTemplate).isInstanceOf(JRException.class);
        // A failure is never remembered as a result: the same broken file fails again, loudly.
        assertThatThrownBy(PdfRecordPrinter::billingInvoiceTemplate).isInstanceOf(JRException.class);

        // Rewriting changes the length, so this half only shows the broken file did not stick; the
        // second refusal above is what shows a failure is not stored as a (null) report.
        Files.writeString(template, defaultTemplateSource(), StandardCharsets.UTF_8);
        JasperReport report = PdfRecordPrinter.billingInvoiceTemplate();

        assertThat(report).isNotNull();
        assertThat(report.getName()).isEqualTo("billingInvoice");
    }

    @Test
    void shouldWriteNothing_whenTemplateFileIsMissing() {
        CarlosProperties.getInstance().setProperty(TEMPLATE_PROPERTY, tempDir.resolve("missing.jrxml").toString());
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        printer(out, mock(BillingOnInvoiceTotalsService.class)).printBillingInvoice(1, Locale.CANADA);

        assertThat(out.toByteArray()).isEmpty();
        verifyNoInteractions(billingONCHeader1Dao);
    }

    @Test
    void shouldWriteNothing_whenAResizedClinicTemplateHasTheCachedTimestampAndFailsToCompile() throws Exception {
        Path template = writeDefaultTemplate();
        CarlosProperties.getInstance().setProperty(TEMPLATE_PROPERTY, template.toString());
        assertThat(PdfRecordPrinter.billingInvoiceTemplate().getName()).isEqualTo("billingInvoice");

        var originalTime = Files.getLastModifiedTime(template);
        long originalSize = Files.size(template);
        Files.writeString(template, "not xml", StandardCharsets.UTF_8);
        Files.setLastModifiedTime(template, originalTime);
        assertThat(Files.getLastModifiedTime(template)).isEqualTo(originalTime);
        assertThat(Files.size(template)).isLessThan(originalSize);
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        printer(out, mock(BillingOnInvoiceTotalsService.class)).printBillingInvoice(1, Locale.CANADA);

        assertThat(out.toByteArray()).isEmpty();
        verifyNoInteractions(billingONCHeader1Dao);
    }

    @Test
    void shouldThrowInvoiceNotFound_whenInvoiceHeaderIsMissing() throws Exception {
        Path template = writeDefaultTemplate();
        CarlosProperties.getInstance().setProperty(TEMPLATE_PROPERTY, template.toString());
        when(billingONCHeader1Dao.find(999)).thenReturn(null);
        ByteArrayOutputStream out = new ByteArrayOutputStream();

        assertThatThrownBy(() -> printer(out, mock(BillingOnInvoiceTotalsService.class))
                .printBillingInvoice(999, Locale.CANADA))
                .isInstanceOf(PdfRecordPrinter.InvoiceNotFoundException.class);
        assertThat(out.toByteArray()).isEmpty();
    }

    private Path writeDefaultTemplate() throws Exception {
        Path template = tempDir.resolve("invoice.jrxml");
        Files.writeString(template, defaultTemplateSource(), StandardCharsets.UTF_8);
        return template;
    }

    private static String defaultTemplateSource() throws Exception {
        try (InputStream in = PdfRecordPrinterTemplateCacheUnitTest.class.getClassLoader()
                .getResourceAsStream(DEFAULT_TEMPLATE)) {
            assertThat(in).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String[] parameterNames(JasperReport report) {
        return Arrays.stream(report.getParameters()).map(JRParameter::getName).toArray(String[]::new);
    }
}

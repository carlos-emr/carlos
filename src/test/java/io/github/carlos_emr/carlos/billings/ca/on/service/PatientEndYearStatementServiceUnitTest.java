/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import io.github.carlos_emr.carlos.billings.ca.on.service.PatientEndYearStatementService.Failure;
import io.github.carlos_emr.carlos.billings.ca.on.service.PatientEndYearStatementService.Reason;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Unit coverage for {@code PatientEndYearStatementService} patient resolution, aggregation, and PDF contracts. */
@DisplayName("PatientEndYearStatementService")
@Tag("unit")
@Tag("billing")
class PatientEndYearStatementServiceUnitTest extends io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase {

    @ParameterizedTest
    @ValueSource(strings = {"2026-01-05", "2026-1-5"})
    void shouldReadADay_withOrWithoutZeros(String typed) {
        assertThat(PatientEndYearStatementService.day(typed, Reason.UNREADABLE_TO_DATE)).isEqualTo("2026-01-05");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    void shouldSetNoLimit_whenADayIsLeftEmpty(String typed) {
        assertThat(PatientEndYearStatementService.day(typed, Reason.UNREADABLE_TO_DATE)).isNull();
    }

    /** With the first characters alone, a typing error would widen the statement. */
    @ParameterizedTest
    @ValueSource(strings = {"2025-01-01x", "31/12/2025", "2025-02-30"})
    void shouldRefuseADay_thatIsNoDate(String typed) {
        assertThatThrownBy(() -> PatientEndYearStatementService.day(typed, Reason.UNREADABLE_TO_DATE))
                .isInstanceOfSatisfying(Failure.class,
                        refused -> assertThat(refused.reason()).isEqualTo(Reason.UNREADABLE_TO_DATE));
    }

    @Test
    void shouldUseOneDetachedSnapshot_forHtmlTotalsAndPdfRows() throws Exception {
        var dao = mock(io.github.carlos_emr.carlos.commn.dao.FixedJasperReportDao.class);
        var service = new PatientEndYearStatementService(dao, mock(DemographicManager.class));
        Demographic demographic = new Demographic();
        demographic.setDemographicNo(123);
        demographic.setFirstName("Jane");
        demographic.setLastName("Fixture");
        demographic.setAddress("1 FAKE Street");
        demographic.setCity("Hamilton");
        demographic.setProvince("CA-ON");
        var item = new io.github.carlos_emr.carlos.commn.dao.FixedJasperReportDao.ItemRow(101, "A001A", "10.1");
        var row = new io.github.carlos_emr.carlos.commn.dao.FixedJasperReportDao.InvoiceRow(101,
                java.sql.Date.valueOf("2025-01-01"), new BigDecimal("30.00"), new BigDecimal("-5.00"), List.of(item));
        when(dao.statement(123, null, null)).thenReturn(List.of(row));
        var result = service.aggregateInvoices(demographic, null, null);
        assertThat(result.reportRows()).containsExactly(row);
        assertThat(result.invoices().getFirst().services().getFirst().fee()).isEqualTo("10.10");
        assertThat(result.summary().getInvoiced()).isEqualTo("30.00");
        assertThat(result.summary().getPaid()).isEqualTo("-5.00");
        assertThat(result.summary().getAddress()).isEqualTo("1 FAKE Street Hamilton ON");
        verify(dao).statement(123, null, null);
        var response = new org.springframework.mock.web.MockHttpServletResponse();
        try (var jdbc = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.db.LegacyJdbcQuery.class,
                invocation -> { throw new AssertionError("JDBC attempted during detached PDF rendering"); })) {
            service.writePdfResponse(response, "statement", result, "2025-01-01", "2025-12-31");
            jdbc.verifyNoInteractions();
        }
        org.mockito.Mockito.verifyNoMoreInteractions(dao);
        assertThat(response.getContentType()).isEqualTo("application/pdf");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store, no-cache, must-revalidate");
        assertThat(response.getHeader("Pragma")).isEqualTo("no-cache");
        try (var pdf = org.apache.pdfbox.Loader.loadPDF(response.getContentAsByteArray())) {
            assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(pdf))
                    .contains("A001A", "30.00", "-5.00");
        }
    }

    @Test
    void shouldRenderEveryInvoiceAndService_acrossMultiplePages() throws Exception {
        var dao = mock(io.github.carlos_emr.carlos.commn.dao.FixedJasperReportDao.class);
        var service = new PatientEndYearStatementService(dao, mock(DemographicManager.class));
        var patient = new Demographic(); patient.setDemographicNo(123);
        patient.setFirstName("Multi"); patient.setLastName("Synthetic");
        var rows = java.util.stream.IntStream.rangeClosed(1, 200).mapToObj(id ->
                new io.github.carlos_emr.carlos.commn.dao.FixedJasperReportDao.InvoiceRow(id,
                        java.sql.Date.valueOf("2025-01-01"), new BigDecimal("3.00"), BigDecimal.ZERO,
                        List.of(new io.github.carlos_emr.carlos.commn.dao.FixedJasperReportDao.ItemRow(id, "A5692", "3.00"))))
                .toList();
        when(dao.statement(123, null, null)).thenReturn(rows);
        var result = service.aggregateInvoices(patient, null, null);
        var response = new org.springframework.mock.web.MockHttpServletResponse();
        service.writePdfResponse(response, "multi", result, "2025-01-01", "2025-12-31");
        try (var pdf = org.apache.pdfbox.Loader.loadPDF(response.getContentAsByteArray())) {
            assertThat(pdf.getNumberOfPages()).isGreaterThan(1);
            String text = new org.apache.pdfbox.text.PDFTextStripper().getText(pdf);
            assertThat(org.apache.commons.lang3.StringUtils.countMatches(text, "A5692")).isEqualTo(200);
            assertThat(text).contains("600.00");
        }
        assertThat(result.summary().getCount()).isEqualTo("200");
    }

    @Test
    void shouldLeaveResponseUntouched_whenRenderingFailsAfterWritingPartialBytes() {
        var service = new PatientEndYearStatementService(
                mock(io.github.carlos_emr.carlos.commn.dao.FixedJasperReportDao.class), mock(DemographicManager.class));
        var patient = new Demographic(); patient.setDemographicNo(123);
        var result = service.aggregateInvoices(patient, null, null);
        var response = new org.springframework.mock.web.MockHttpServletResponse();
        try (var exporter = org.mockito.Mockito.mockStatic(net.sf.jasperreports.engine.JasperExportManager.class)) {
            exporter.when(() -> net.sf.jasperreports.engine.JasperExportManager.exportReportToPdfStream(
                    org.mockito.ArgumentMatchers.any(net.sf.jasperreports.engine.JasperPrint.class),
                    org.mockito.ArgumentMatchers.any(java.io.OutputStream.class))).thenAnswer(invocation -> {
                        ((java.io.OutputStream) invocation.getArgument(1)).write(
                                "%PDF-partial".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                        throw new net.sf.jasperreports.engine.JRException("Synthetic export failure");
                    });
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.writePdfResponse(response, "statement", result, null, null))
                    .isInstanceOfSatisfying(PatientEndYearStatementService.Failure.class,
                            failure -> assertThat(failure.reason()).isEqualTo(PatientEndYearStatementService.Reason.PDF_ERROR));
        }
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(response.getContentType()).isNull();
        assertThat(response.getHeader("Content-Disposition")).isNull();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"", "<html>Error</html>", "%PDF-partial"})
    void shouldRejectInvalidRendererOutput_beforeSettingPdfHeaders(String rendered) {
        var service = new PatientEndYearStatementService(
                mock(io.github.carlos_emr.carlos.commn.dao.FixedJasperReportDao.class), mock(DemographicManager.class));
        var patient = new Demographic(); patient.setDemographicNo(123);
        var result = service.aggregateInvoices(patient, null, null);
        var response = new org.springframework.mock.web.MockHttpServletResponse();
        try (var exporter = org.mockito.Mockito.mockStatic(net.sf.jasperreports.engine.JasperExportManager.class)) {
            exporter.when(() -> net.sf.jasperreports.engine.JasperExportManager.exportReportToPdfStream(
                    org.mockito.ArgumentMatchers.any(net.sf.jasperreports.engine.JasperPrint.class),
                    org.mockito.ArgumentMatchers.any(java.io.OutputStream.class))).thenAnswer(invocation -> {
                        ((java.io.OutputStream) invocation.getArgument(1)).write(rendered.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                        return null;
                    });
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.writePdfResponse(response, "statement", result, null, null))
                    .isInstanceOfSatisfying(PatientEndYearStatementService.Failure.class,
                            failure -> assertThat(failure.reason()).isEqualTo(PatientEndYearStatementService.Reason.PDF_ERROR));
        }
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(response.getContentType()).isNull();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"true,false", "false,true", "true,true"})
    @org.junit.jupiter.api.parallel.ResourceLock("PatientEndYearStatementService.logging")
    void shouldRejectIncompleteAmounts_withoutReturningFabricatedTotals(boolean missingTotal, boolean missingPaid) {
        var dao = mock(io.github.carlos_emr.carlos.commn.dao.FixedJasperReportDao.class);
        var service = new PatientEndYearStatementService(dao, mock(DemographicManager.class));
        var patient = new Demographic(); patient.setDemographicNo(123);
        patient.setFirstName("SensitiveGivenName"); patient.setLastName("SensitiveFamilyName");
        patient.setHin("SensitiveSyntheticHin");
        var row = new io.github.carlos_emr.carlos.commn.dao.FixedJasperReportDao.InvoiceRow(101,
                java.sql.Date.valueOf("2025-01-01"), missingTotal ? null : BigDecimal.TEN,
                missingPaid ? null : BigDecimal.ZERO, List.of());
        when(dao.statement(123, null, null)).thenReturn(List.of(row));
        try (var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(PatientEndYearStatementService.class)) {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.aggregateInvoices(patient, null, null))
                    .isInstanceOfSatisfying(PatientEndYearStatementService.Failure.class, failure -> {
                        assertThat(failure.reason()).isEqualTo(PatientEndYearStatementService.Reason.DATABASE_ERROR);
                        assertThat(failure.getCause()).isInstanceOf(IllegalStateException.class)
                                .hasMessage("Statement invoice has an incomplete amount");
                    });
            assertThat(logs.messages()).singleElement().asString()
                    .contains("invoiceId=101", "missingTotal=" + missingTotal, "missingPaid=" + missingPaid)
                    .doesNotContain("SensitiveGivenName", "SensitiveFamilyName", "SensitiveSyntheticHin");
            assertThat(logs.events().getFirst().getThrown()).isNull();
        }
    }

    @Test
    void shouldDistinguishClientIoFailure_fromInvalidPdfOutput() {
        var service = new PatientEndYearStatementService(
                mock(io.github.carlos_emr.carlos.commn.dao.FixedJasperReportDao.class), mock(DemographicManager.class));
        var patient = new Demographic(); patient.setDemographicNo(123);
        var result = service.aggregateInvoices(patient, null, null);
        var response = new org.springframework.mock.web.MockHttpServletResponse() {
            @Override public jakarta.servlet.ServletOutputStream getOutputStream() {
                return new jakarta.servlet.ServletOutputStream() {
                    @Override public boolean isReady() { return true; }
                    @Override public void setWriteListener(jakarta.servlet.WriteListener listener) { }
                    @Override public void write(int value) throws java.io.IOException {
                        throw new java.io.IOException("Synthetic client disconnect");
                    }
                };
            }
        };
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.writePdfResponse(response, "statement", result, null, null))
                .isInstanceOfSatisfying(PatientEndYearStatementService.Failure.class,
                        failure -> assertThat(failure.reason()).isEqualTo(PatientEndYearStatementService.Reason.IO_ERROR));
    }
}

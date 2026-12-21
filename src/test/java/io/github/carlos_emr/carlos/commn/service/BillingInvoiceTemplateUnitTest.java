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

import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.sf.jasperreports.engine.JREmptyDataSource;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Billing invoice Jasper template")
@Tag("unit")
@Tag("billing")
class BillingInvoiceTemplateUnitTest {

    private static final String BILLING_INVOICE_TEMPLATE =
            "org/oscarehr/common/web/BillingInvoiceTemplate.jrxml";

    private static final String PATIENT_NAME = "FAKE Patient";
    private static final String PATIENT_STREET = "1 FAKE St";

    private static JasperReport report;

    @BeforeAll
    static void compileTemplate() throws Exception {
        try (InputStream template = BillingInvoiceTemplateUnitTest.class.getClassLoader()
                .getResourceAsStream(BILLING_INVOICE_TEMPLATE)) {
            report = JasperCompileManager.compileReport(template);
        }
    }

    @Test
    void shouldCompileWithRuntimeJasperReportsVersion() throws Exception {
        try (InputStream template = getClass().getClassLoader().getResourceAsStream(BILLING_INVOICE_TEMPLATE)) {
            assertThat(template).isNotNull();

            JasperReport report = JasperCompileManager.compileReport(template);

            assertThat(report.getName()).isEqualTo("billingInvoice");
        }
    }

    @Test
    void shouldPrintEachItemOnItsOwnLine_whenDescriptionContainsAmpersand() throws Exception {
        Map<String, Object> params = patientParams();
        params.put("bill_item_description", "Forms & letters<br/>Travel & time");

        String text = render(params);

        assertThat(trimmedLines(text)).contains("Forms & letters", "Travel & time");
        assertThat(text).doesNotContain("&amp;").doesNotContain("<br/>");
    }

    @Test
    void shouldPrintStyleTagAsText_whenDescriptionHoldsMarkup() throws Exception {
        Map<String, Object> params = patientParams();
        params.put("bill_item_description", "<style forecolor=\"#FF0000\">Forms</style>");

        String text = render(params);

        assertThat(text).contains("<style forecolor=\"#FF0000\">Forms</style>");
    }

    @Test
    void shouldPrintStoredBillTo_whenBillExtBillToIsSet() throws Exception {
        Map<String, Object> params = patientParams();
        params.put("billext_billto", "FAKE Insurer & Co");
        params.put("use_billext", "off");

        String text = render(params);

        assertThat(text).contains("FAKE Insurer & Co").doesNotContain(PATIENT_NAME).doesNotContain(PATIENT_STREET);
    }

    @Test
    void shouldPrintStoredBillTo_whenUseBillToIsOn() throws Exception {
        Map<String, Object> params = patientParams();
        params.put("billext_billto", "FAKE Insurer\n2 FAKE Ave");
        params.put("use_billext", "on");

        String text = render(params);

        // The stored line break is kept: the second line prints on its own line.
        assertThat(trimmedLines(text)).contains("2 FAKE Ave");
        assertThat(text).contains("FAKE Insurer").doesNotContain(PATIENT_NAME).doesNotContain(PATIENT_STREET);
    }

    @Test
    void shouldPrintPatientBlock_whenNoBillToIsStored() throws Exception {
        Map<String, Object> params = patientParams();
        params.put("billext_billto", "");
        params.put("use_billext", "off");

        String text = render(params);

        assertThat(text).contains(PATIENT_NAME).contains(PATIENT_STREET);
    }

    @Test
    void shouldPrintPatientBlock_whenStoredBillToIsBlank() throws Exception {
        Map<String, Object> params = patientParams();
        params.put("billext_billto", "  \n ");
        params.put("use_billext", "off");

        String text = render(params);

        assertThat(text).contains(PATIENT_NAME).contains(PATIENT_STREET);
    }

    @Test
    void shouldPrintPatientBlock_whenBillToParametersAreAbsent() throws Exception {
        // A caller that fills neither parameter means "not set": the patient prints as before.
        String text = render(patientParams());

        assertThat(text).contains(PATIENT_NAME).contains(PATIENT_STREET).contains("Chart No: FAKE-CHART");
    }

    @Test
    void shouldPrintNoBillTo_whenUseBillToIsOnAndNothingStored() throws Exception {
        Map<String, Object> params = patientParams();
        params.put("billext_billto", "");
        params.put("use_billext", "on");

        String text = render(params);

        assertThat(text).doesNotContain(PATIENT_NAME).doesNotContain(PATIENT_STREET).contains("Bill To:");
    }

    private static Map<String, Object> patientParams() {
        Map<String, Object> params = new HashMap<>();
        params.put("first_last_name", PATIENT_NAME);
        params.put("address_street_number_and_name", PATIENT_STREET);
        params.put("chartno", "FAKE-CHART");
        return params;
    }

    private static String render(Map<String, Object> params) throws Exception {
        JasperPrint print = JasperFillManager.fillReport(report, params, new JREmptyDataSource());
        byte[] pdf = JasperExportManager.exportReportToPdf(print);
        try (PDDocument document = Loader.loadPDF(pdf)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            return stripper.getText(document);
        }
    }

    private static List<String> trimmedLines(String text) {
        return text.lines().map(String::trim).toList();
    }
}

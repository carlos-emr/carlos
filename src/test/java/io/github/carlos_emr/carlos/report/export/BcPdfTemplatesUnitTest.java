/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.report.export;

import io.github.carlos_emr.OscarDocumentCreator;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.BcRemittanceDataSource;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillingDates;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillingRows.RemittanceRow;
import io.github.carlos_emr.carlos.billings.ca.bc.data.PayRefSummary;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.Locale;
import net.sf.jasperreports.engine.JRDataSource;
import net.sf.jasperreports.engine.JRParameter;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.data.JRMapCollectionDataSource;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.assertj.core.api.Assertions.*;

/** Real Jasper compilation, PDF rendering and pre-response failure checks. @since 2026-11-09 */
@Tag("unit")
class BcPdfTemplatesUnitTest {
    private static final String ROOT="/oscar/oscarBilling/ca/bc/reports/";
    private static HashMap<String,Object> parameters() {
        var params=new HashMap<String,Object>();
        for(String key:List.of("provider","payee","account","insurers","billCnt","demNoCnt","billMasterCnt","amtSubmitted","startDate","endDate")) params.put(key,"0");
        params.put("sumPayed",new PayRefSummary()); params.put("sumRefunded",new PayRefSummary());
        return params;
    }
    private static Map<String,Object> row() {
        var values=new HashMap<String,Object>();
        for(String name:List.of("providerFirstName","providerLastName","billingtype","serviceDate","billMasterNo","billing_no","demoName","demoNo","billingUnit","code","amount","reason","amtOwing","accountNo","accountName","adjustmentCode","adjustmentCodeAmt","adjustmentCodeDesc","serviceDateRange","expString","paymentDate","paymentMethod","type","dx","dx1","dx2","dx3","birthDate","phone","phone2","serviceStartTime","serviceEndTime","serviceToDay","rejectionDate","sex","referral1","referral2","mvaCode","familyDoc","serviceLocation","seqNum","acctInit","provName","exp1","exp2")) values.put(name,"");
        values.put("providerFirstName","FAKE"); values.put("providerLastName","Provider");
        values.put("amount","12.34"); values.put("amtOwing","5.67"); values.put("adjustmentCodeAmt","0.00");
        values.put("serviceDate","20260801"); values.put("paymentDate","20260802"); values.put("rejectionDate","20260803");
        values.put("demoName","FAKE-PdfContract"); values.put("demoNo","9556"); values.put("billing_no","9556"); values.put("billMasterNo","9557");
        values.put("serviceDateRange","4"); values.put("billingUnit","1"); values.put("type","PMT"); values.put("paymentMethod","1");
        return values;
    }

    @ParameterizedTest
    @ValueSource(strings={"invoice","account_rec","wo","rej","payref","payref_sum"})
    void shouldRenderValidAccountingPdf_fromTheShippedTemplate(String report) throws Exception {
        var response=new MockHttpServletResponse();
        PdfDownload.inline(response,"report.pdf", output -> {
            try(var template=getClass().getResourceAsStream(ROOT+"pdf_rep_"+report+".jrxml")) {
                new OscarDocumentCreator().fillDocumentStream(parameters(),output,"pdf",template,new JRMapCollectionDataSource(List.of(row())));
            }
        });
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo("application/pdf");
        try(var document=Loader.loadPDF(response.getContentAsByteArray())) { assertThat(document.getNumberOfPages()).isPositive(); }
    }

    @ParameterizedTest
    @ValueSource(strings={"invoice","account_rec","wo","rej","payref","payref_sum"})
    void shouldRenderAValidEmptyReport_whenTheSuccessfulQueryHasNoRows(String report) throws Exception {
        var response=new MockHttpServletResponse();
        PdfDownload.inline(response,"report.pdf", output -> {
            try(var template=getClass().getResourceAsStream(ROOT+"pdf_rep_"+report+".jrxml")) {
                new OscarDocumentCreator().fillDocumentStream(parameters(),output,"pdf",template,new JRMapCollectionDataSource(List.of()));
            }
        });
        assertThat(response.getStatus()).as(report).isEqualTo(200);
        try(var document=Loader.loadPDF(response.getContentAsByteArray())) { assertThat(document.getNumberOfPages()).isPositive(); }
    }

    /** A report of one bill, with its white space removed because a narrow column wraps the date. */
    private String reportOf(String report, String serviceDate) throws Exception {
        var parameters=parameters();
        parameters.put("payeeno","81234");
        parameters.put(JRParameter.REPORT_LOCALE,Locale.ENGLISH);
        var bill=row();
        bill.put("serviceDate",serviceDate);
        JRDataSource bills="msprem".equals(report)
                ? new BcRemittanceDataSource(List.of(new RemittanceRow("00100","FAKE","Provider","91234","S01",serviceDate,"20260802",
                        "00001","FAKE-PdfContract",9556,"0001234",null,null,null,null,null,null,"0000001")))
                : new JRMapCollectionDataSource(List.of(bill));
        var output=new java.io.ByteArrayOutputStream();
        try(var template=getClass().getResourceAsStream(ROOT+"pdf_rep_"+report+".jrxml")) {
            new OscarDocumentCreator().fillDocumentStream(parameters,output,"pdf",template,bills);
        }
        try(var pdf=Loader.loadPDF(output.toByteArray())) {
            return new PDFTextStripper().getText(pdf).replaceAll("\\s+","");
        }
    }

    /** Adjust Bill once stored the date as it was typed, cut to eight characters. The invoice has the whole date. */
    @ParameterizedTest
    @ValueSource(strings={"invoice","account_rec","wo","rej","payref","msprem"})
    void shouldPrintTheServiceDate_whenItWasStoredAsTyped(String report) throws Exception {
        for(String stored:List.of("20260105","2026/1/5","2026.1.5","26/1/5","260105","2026/01/")) {
            assertThat(reportOf(report,BcBillingDates.reportDay(stored,"2026-01-05"))).as(stored)
                    .contains("FAKE-PdfContract","05-Jan-26").doesNotContain("null");
        }
    }

    @ParameterizedTest
    @ValueSource(strings={"invoice","account_rec","wo","rej","payref","msprem"})
    void shouldLeaveTheServiceDateBlank_whenTheTextNamesNoDay(String report) throws Exception {
        for(String stored:java.util.Arrays.asList("1/5/2026","2026.01.","2026/01/","01052026","20260230","00000000","",null)) {
            String text=reportOf(report,BcBillingDates.reportDay(stored,"2026-03-09"));
            assertThat(text).as(stored).contains("FAKE-PdfContract").doesNotContain("null");
            // The payment and the rejection of the bill have dates of their own, in August.
            assertThat(text.replaceAll("\\d{2}-Aug-26(at)?","")).as(stored).doesNotContainPattern("\\d{2}-[A-Z][a-z]{2}-\\d{2}(?!at)");
        }
    }

    /** A private payment recorded without a date is listed when the report has no dates. */
    @Test
    void shouldPrintThePayment_whenItsOwnDateIsMissing() throws Exception {
        var payment=row();
        payment.put("paymentDate","");
        var output=new java.io.ByteArrayOutputStream();
        try(var template=getClass().getResourceAsStream(ROOT+"pdf_rep_payref.jrxml")) {
            new OscarDocumentCreator().fillDocumentStream(parameters(),output,"pdf",template,new JRMapCollectionDataSource(List.of(payment)));
        }
        try(var pdf=Loader.loadPDF(output.toByteArray())) {
            assertThat(new PDFTextStripper().getText(pdf)).contains("FAKE-PdfContract").doesNotContain("null");
        }
    }

    @Test
    void shouldRenderExactS23Totals_fromMultipleDecodedAdjustmentRows() throws Exception {
        var rows = new java.util.ArrayList<Map<String, ?>>();
        for (String cents : List.of("000010", "000020")) {
            var row = new HashMap<String, Object>();
            for (String key : List.of("t_ajc", "adj_desc", "t_aji", "t_calcmethod", "t_rpercent", "t_opercent")) row.put(key, "0");
            for (String key : List.of("t_gamount", "t_ramount", "t_oamount", "t_balancefwd", "t_adjmade", "t_adjoutstanding")) row.put(key, cents);
            rows.add(row);
        }
        try (var template = getClass().getResourceAsStream(ROOT + "msppremsum.s23.jrxml")) {
            var report = JasperCompileManager.compileReport(template);
            var print = net.sf.jasperreports.engine.JasperFillManager.fillReport(report, new HashMap<>(),
                    new JRMapCollectionDataSource(rows));
            try (var pdf = Loader.loadPDF(net.sf.jasperreports.engine.JasperExportManager.exportReportToPdf(print))) {
                assertThat(new PDFTextStripper().getText(pdf)).contains("0.30");
            }
        }
    }

    @Test
    void shouldLogSanitizedCauseStacks_whenTheRendererFails() throws Exception {
        var response = new MockHttpServletResponse();
        try (var logs = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(PdfDownload.class)) {
            PdfDownload.inline(response, "report.pdf", output -> {
                throw new java.io.IOException("FAKE-PHI-OUTER", new IllegalArgumentException("FAKE-PHI-CAUSE"));
            });
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(logs.events()).anySatisfy(event -> {
                Throwable error = event.getThrown();
                assertThat(error).isNotNull();
                assertThat(error.getMessage()).isEqualTo(java.io.IOException.class.getName());
                assertThat(error.getCause().getMessage()).isEqualTo(IllegalArgumentException.class.getName());
                assertThat(error.getStackTrace()).isNotEmpty();
            });
            assertThat(logs.messages()).allSatisfy(message -> assertThat(message).doesNotContain("FAKE-PHI"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"invoice", "account_rec"})
    void shouldDiscardEntireDocument_whenALaterAccountingAmountCannotBeRendered(String report) throws Exception {
        var response=new MockHttpServletResponse();
        response.setHeader("X-Partial-Receipt", "discard-me");
        var invalid=row(); invalid.put("amount","synthetic-invalid-amount"); invalid.put("amtOwing", "");
        PdfDownload.inline(response,"report.pdf", output -> {
            try(var template=getClass().getResourceAsStream(ROOT+"pdf_rep_"+report+".jrxml")) {
                new OscarDocumentCreator().fillDocumentStream(parameters(),output,"pdf",template,new JRMapCollectionDataSource(List.of(row(),invalid)));
            }
        });
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(response.getHeader("X-Partial-Receipt")).isNull();
    }

    @Test
    void shouldMarkKnownOnlySummary_whenUnparsedAmountFieldsAreExcluded() throws Exception {
        var response=new MockHttpServletResponse();
        var params=parameters(); params.put("unparsedAmountCount",2);
        PdfDownload.inline(response,"report.pdf", output -> {
            try(var template=getClass().getResourceAsStream(ROOT+"pdf_rep_payref_sum.jrxml")) {
                new OscarDocumentCreator().fillDocumentStream(params,output,"pdf",template,new JRMapCollectionDataSource(List.of(row())));
            }
        });
        assertThat(response.getStatus()).isEqualTo(200);
        try(var document=Loader.loadPDF(response.getContentAsByteArray())) {
            assertThat(new PDFTextStripper().getText(document)).contains("Known amounts only", "Unparsed amount fields excluded: 2");
        }
    }

    @ParameterizedTest
    @ValueSource(strings={"pdf_rep_msprem.jrxml","pdf_rep_mspremsum.jrxml","msppremsum.practsum.jrxml","msppremsum.s23.jrxml","broadcastmessages.jrxml"})
    void shouldCompileRemittanceAndSubreportTemplates_withStrictAmountDecoding(String report) throws Exception {
        try(var template=getClass().getResourceAsStream(ROOT+report)) {
            assertThat(template).as(report).isNotNull();
            assertThat(JasperCompileManager.compileReport(template)).isNotNull();
        }
    }
}

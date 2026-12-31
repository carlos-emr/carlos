/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * Modifications by CARLOS Contributors, 2026: rewritten from CreateBillingReport2Action.java and CreateBillingReportForm.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.query.JRJdbcQueryExecuterFactory;
import org.springframework.stereotype.Component;

import io.github.carlos_emr.OscarDocumentCreator;
import io.github.carlos_emr.carlos.billings.ca.bc.data.PayRefSummary;
import io.github.carlos_emr.carlos.db.ReportSession;
import io.github.carlos_emr.carlos.entities.MSPBill;
import io.github.carlos_emr.carlos.entities.Provider;
import io.github.carlos_emr.carlos.entities.S21;
import io.github.carlos_emr.carlos.report.export.BcBillingCsv;
import io.github.carlos_emr.carlos.report.export.BcRemittanceExportDao;

/**
 * Writes one accounting or remittance report. A value that cannot be read ends the report with an exception: a report
 * that leaves out an amount without a word would be worse than none.
 *
 * @since 2005-03-01
 */
@Component
public class AccountReportComposer {

    private static final String EVERYBODY = "ALL";
    private static final int BY_NUMBER = 0;
    private static final int BY_BILLING_NUMBER = 1;
    private static final String TIMEOUT = JRJdbcQueryExecuterFactory.PROPERTY_JDBC_QUERY_TIMEOUT;
    private static final int TIMEOUT_SECONDS = 120;

    /** The file of each report. {@link OscarDocumentCreator} opens only the files on its own list. */
    static final Map<String, String> TEMPLATES = Map.of(
            MSPReconcile.REP_INVOICE, "pdf_rep_invoice.jrxml",
            MSPReconcile.REP_REJ, "pdf_rep_rej.jrxml",
            MSPReconcile.REP_ACCOUNT_REC, "pdf_rep_account_rec.jrxml",
            MSPReconcile.REP_WO, "pdf_rep_wo.jrxml",
            MSPReconcile.REP_PAYREF, "pdf_rep_payref.jrxml",
            MSPReconcile.REP_PAYREF_SUM, "pdf_rep_payref_sum.jrxml",
            MSPReconcile.REP_MSPREM, "pdf_rep_msprem.jrxml",
            MSPReconcile.REP_MSPREMSUM, "pdf_rep_mspremsum.jrxml");

    /** The reports inside the summary of a remittance, by the name that its template gives them. */
    static final Map<String, String> PARTS_OF_SUMMARY = Map.of(
            "practSum", "msppremsum.practsum.jrxml",
            "adj", "msppremsum.s23.jrxml",
            "msgs", "broadcastmessages.jrxml");

    static final String FOLDER = "oscar/oscarBilling/ca/bc/reports/";

    private final OscarDocumentCreator documents = new OscarDocumentCreator();

    /** What a template prints: single values, and the source of its lines. */
    record Content(Map<String, Object> values, Object lines) { }

    /**
     * Writes the report as a PDF.
     *
     * @param output is left open
     */
    public void writePdf(AccountReportForm report, OutputStream output) throws IOException {
        MSPReconcile bills = new MSPReconcile(true);
        try (InputStream template = documents.getDocumentStream(FOLDER + TEMPLATES.get(report.repType()))) {
            Content content = contentOf(report, bills);
            HashMap<String, Object> values = new HashMap<>(content.values());
            if (MSPReconcile.REP_MSPREMSUM.equals(report.repType())) {
                writeSummary(documents.getJasperReport(template), values, output);
            } else {
                documents.fillDocumentStream(values, output, OscarDocumentCreator.PDF, template, content.lines());
            }
        }
    }

    /**
     * Writes the report as a table for a spreadsheet.
     *
     * @param output is closed by the writer
     */
    public void writeCsv(AccountReportForm report, OutputStream output) throws IOException {
        switch (report.repType()) {
            case MSPReconcile.REP_MSPREM, MSPReconcile.REP_MSPREMSUM -> writeRemittance(report, output);
            case MSPReconcile.REP_PAYREF, MSPReconcile.REP_PAYREF_SUM -> {
                MSPReconcile bills = new MSPReconcile(true);
                writeLines(report, bills, paymentsOf(report, bills), output);
            }
            default -> {
                MSPReconcile bills = new MSPReconcile(true);
                writeLines(report, bills, billsOf(report, bills), output);
            }
        }
    }

    private static void writeLines(AccountReportForm report, MSPReconcile bills, List<Object> lines, OutputStream output)
            throws IOException {
        BcBillingCsv.write(output, report.repType(), lines.stream().map(MSPBill.class::cast).toList(),
                bills.getSkippedC12Count());
    }

    private static void writeRemittance(AccountReportForm report, OutputStream output) throws IOException {
        try (var session = ReportSession.open(null, TIMEOUT_SECONDS)) {
            BcRemittanceExportDao lines = new BcRemittanceExportDao(session.connection());
            if (MSPReconcile.REP_MSPREM.equals(report.repType())) {
                lines.writeBilled(output, report.selPayee(), report.rano());
            } else {
                lines.writeSummary(output, report.rano());
            }
        } catch (SQLException failure) {
            throw new IllegalStateException("The remittance could not be read", failure);
        }
    }

    Content contentOf(AccountReportForm report, MSPReconcile bills) {
        return switch (report.repType()) {
            case MSPReconcile.REP_MSPREM -> remittance(report, bills);
            case MSPReconcile.REP_MSPREMSUM -> summaryOfRemittance(report, bills);
            case MSPReconcile.REP_PAYREF, MSPReconcile.REP_PAYREF_SUM -> payments(report, bills);
            default -> bills(report, bills);
        };
    }

    // Bills and payments of the clinic

    private static List<Object> billsOf(AccountReportForm report, MSPReconcile bills) {
        return bills.getBillsByType(report.selAccount(), report.selPayee(), report.selProv(), report.xml_vdate(),
                report.xml_appointment_date(), !report.showWCB(), !report.showMSP(), !report.showPRIV(),
                !report.showICBC(), report.repType()).list;
    }

    private static List<Object> paymentsOf(AccountReportForm report, MSPReconcile bills) {
        return bills.getPayments(report.selAccount(), report.selPayee(), report.selProv(), report.xml_vdate(),
                report.xml_appointment_date(), !report.showWCB(), !report.showMSP(), !report.showPRIV(),
                !report.showICBC(), report.repType()).list;
    }

    private static Content bills(AccountReportForm report, MSPReconcile bills) {
        List<Object> lines = billsOf(report, bills);
        Map<String, Object> values = commonValues(report);
        values.put("account", fullName(bills, report.selAccount(), BY_NUMBER));
        if (MSPReconcile.REP_REJ.equals(report.repType())) return new Content(values, lines);

        int skipped = bills.getSkippedC12Count();
        values.put("reportWarning", skipped == 0 ? ""
                : "Warning: " + skipped + " C12 explanation records skipped (invalid claim identifiers)");
        values.put("billCnt", String.valueOf(bills.getDistinctFieldCount(lines, "billing_no")));
        values.put("demNoCnt", String.valueOf(bills.getDistinctFieldCount(lines, "demoNo")));
        if (MSPReconcile.REP_ACCOUNT_REC.equals(report.repType())) {
            values.put("amtSubmitted", bills.getTotalPaidByStatus(lines, MSPReconcile.SUBMITTED));
        } else if (MSPReconcile.REP_WO.equals(report.repType())) {
            values.put("provider", fullName(bills, report.selProv(), BY_NUMBER));
            values.put("payee", fullName(bills, report.selPayee(), BY_BILLING_NUMBER));
        }
        return new Content(values, lines);
    }

    private static Content payments(AccountReportForm report, MSPReconcile bills) {
        List<Object> lines = paymentsOf(report, bills);
        PayRefSummary paid = new PayRefSummary();
        PayRefSummary refunded = new PayRefSummary();
        int unknownAmounts = 0;
        for (Object line : lines) {
            MSPBill payment = (MSPBill) line;
            BigDecimal amount = PayRefSummary.knownAmount(payment.getAmount());
            if (amount != null) {
                if (amount.signum() < 0) refunded.addIncValue(payment.getPaymentMethod(), amount);
                paid.addIncValue(payment.getPaymentMethod(), amount);
            }
            if (PayRefSummary.knownAmount(payment.getAdjustmentCodeAmt()) != null) {
                paid.addAdjustmentAmount(payment.getAdjustmentCodeAmt());
            }
            unknownAmounts += payment.getUnparsedAmounts();
        }
        Map<String, Object> values = commonValues(report);
        values.put("unparsedAmountCount", unknownAmounts);
        values.put("sumPayed", paid);
        values.put("sumRefunded", refunded);
        values.put("account", fullName(bills, report.selAccount(), BY_NUMBER));
        values.put("provider", initials(bills, report.selProv(), BY_NUMBER));
        values.put("payee", initials(bills, report.selPayee(), BY_BILLING_NUMBER));
        return new Content(values, lines);
    }

    private static Map<String, Object> commonValues(AccountReportForm report) {
        Map<String, Object> values = new HashMap<>();
        values.put("startDate", report.xml_vdate());
        values.put("endDate", report.xml_appointment_date());
        values.put("insurers", insurers(report));
        return values;
    }

    private static String insurers(AccountReportForm report) {
        if (report.showICBC() && report.showMSP() && report.showPRIV() && report.showWCB()) return EVERYBODY;
        return (report.showICBC() ? "ICBC," : "") + (report.showMSP() ? "MSP," : "")
                + (report.showPRIV() ? "Private," : "") + (report.showWCB() ? "WCB," : "");
    }

    private static String fullName(MSPReconcile bills, String chosen, int numberIs) {
        return EVERYBODY.equals(chosen) ? EVERYBODY : bills.getProvider(chosen, numberIs).getFullName();
    }

    private static String initials(MSPReconcile bills, String chosen, int numberIs) {
        return EVERYBODY.equals(chosen) ? EVERYBODY : bills.getProvider(chosen, numberIs).getInitials();
    }

    // One remittance of MSP

    private static Content remittance(AccountReportForm report, MSPReconcile bills) {
        Map<String, Object> values = commonValues(report);
        values.put("payee", bills.getProvider(report.selPayee(), BY_BILLING_NUMBER).getFullName());
        values.put("payeeno", report.selPayee());
        return new Content(values, new BcRemittanceDataSource(bills.getMSPRemittanceQuery(report.selPayee(), report.rano())));
    }

    /** The lines come from the queries of the templates themselves. */
    private Content summaryOfRemittance(AccountReportForm report, MSPReconcile bills) {
        S21 remittance = bills.getS21Record(report.rano());
        Provider provider = bills.getProvider(report.selProv(), BY_BILLING_NUMBER);
        Map<String, Object> values = commonValues(report);
        values.put("mspBean", bills);
        values.put("provider", initials(bills, report.selProv(), BY_BILLING_NUMBER));
        values.put("providerNo", provider.getProviderNo());
        values.put("payeeName", remittance.getPayeeName());
        values.put("amtBilled", remittance.getAmtBilled());
        values.put("amtPaid", remittance.getAmtPaid());
        values.put("cheque", remittance.getCheque());
        values.put("s21id", report.rano());
        values.put("paymentDate", remittance.getPaymentDate());
        values.put("payeeNo", remittance.getPayeeNo());
        PARTS_OF_SUMMARY.forEach((name, file) -> values.put(name, part(file)));
        return new Content(values, null);
    }

    private JasperReport part(String file) {
        try (InputStream template = documents.getDocumentStream(FOLDER + file)) {
            return withQueryTimeout(documents.getJasperReport(template));
        } catch (IOException unreadable) {
            throw new IllegalStateException("A part of the remittance summary could not be read", unreadable);
        }
    }

    private static void writeSummary(JasperReport report, Map<String, Object> values, OutputStream output) {
        withQueryTimeout(report);
        try {
            JasperExportManager.exportReportToPdfStream(fill(report, values), output);
        } catch (SQLException | JRException failure) {
            throw new IllegalStateException("The remittance summary could not be written", failure);
        }
    }

    /** Gives the report session back before the PDF is written: there are only a few for the whole server. */
    private static JasperPrint fill(JasperReport report, Map<String, Object> values) throws SQLException, JRException {
        try (var session = ReportSession.open(report.getProperty(TIMEOUT), TIMEOUT_SECONDS)) {
            return JasperFillManager.fillReport(report, values, session.connection());
        }
    }

    /** A template that names no limit for its queries gets that of the other reports. */
    static JasperReport withQueryTimeout(JasperReport report) {
        if (report.getProperty(TIMEOUT) == null) report.setProperty(TIMEOUT, String.valueOf(TIMEOUT_SECONDS));
        return report;
    }
}

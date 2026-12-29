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
 */
package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.report.export.BcBillingCsv;
import io.github.carlos_emr.carlos.report.export.BcRemittanceExportDao;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Properties;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.entities.Provider;
import io.github.carlos_emr.carlos.entities.S21;
import org.apache.commons.io.IOUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.db.ReportSession;
import io.github.carlos_emr.carlos.report.data.ReportBusyNotice;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import io.github.carlos_emr.OscarDocumentCreator;
import io.github.carlos_emr.carlos.entities.MSPBill;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcile.BillSearch;
import io.github.carlos_emr.carlos.billings.ca.bc.data.PayRefSummary;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperExportManager;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.query.JRJdbcQueryExecuterFactory;

/**
 * <p>Title: CreateBillingReportController</p>
 * <p>Description: </p>
 * <p>Copyright: Copyright (c) 2005</p>
 * <p>Company: </p>
 *
 * @author Joel Legris
 * @version 1.0
 */
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

@PageController
public class CreateBillingReportController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    private Properties reportCfg = new Properties();
    private OscarDocumentCreator osc = new OscarDocumentCreator();
//    private boolean showICBC;
//    private boolean showMSP;
//    private boolean showPriv;
//    private boolean showWCB;
    private static final String REPORTS_PATH = "oscar/oscarBilling/ca/bc/reports/";
    private static final String JDBC_QUERY_TIMEOUT_PROPERTY =
            JRJdbcQueryExecuterFactory.PROPERTY_JDBC_QUERY_TIMEOUT;
    private static final String DEFAULT_QUERY_TIMEOUT_SECONDS = "120";

    static JasperReport withDefaultQueryTimeout(JasperReport report) {
        if (report == null) {
            return null;
        }
        if (report.getProperty(JDBC_QUERY_TIMEOUT_PROPERTY) == null) {
            report.setProperty(JDBC_QUERY_TIMEOUT_PROPERTY, DEFAULT_QUERY_TIMEOUT_SECONDS);
        }
        return report;
    }

    public CreateBillingReportController(SecurityInfoManager securityInfoManager) {
        this.cfgReports();

        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Performs Report Generation Logic based on the supplied parameters form the submitted form
     */
    @RequestMapping(path = "/billing/CA/BC/createBillingReportAction", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute(HttpServletRequest request, HttpServletResponse response) throws IOException {
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(login, "_billing", "r", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }
        if ("csv".equals(getDocFormat())) return exportCsv(request, response);
        if (!"pdf".equals(getDocFormat()) || !BcBillingCsv.supports(getRepType())) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        try {
            io.github.carlos_emr.carlos.report.ReportPdfResponse.write(response,
                    "attachment; filename=\"" + getRepType() + ".pdf\"", output -> renderPdf(request, output));
        } catch (io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO.MissingBcPaymentProviderException invalid) {
            if (!response.isCommitted()) {
                response.reset();
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Select a provider with a practitioner number.");
            }
        } catch (Exception failure) {
            if (ReportBusyNotice.send(request, response, failure)) return NONE;
            MiscUtils.getLogger().error("BC PDF generation failed ({})", failure.getClass().getName());
            if (!response.isCommitted()) {
                response.reset();
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            } else {
                throw new IOException("BC PDF transfer failed");
            }
        }
        return NONE;
    }

    protected void renderPdf(HttpServletRequest request, OutputStream outputStream) throws IOException {
        if (!System.getProperties().containsKey("java.awt.headless")) {
            System.setProperty("java.awt.headless", "true");
        }

        //get form field data
        String docFmt = this.getDocFormat();
        String repType = this.getRepType();
        String account = this.getSelAccount();
        String payee = this.getSelPayee();
        String provider = this.getSelProv();
        String startDate = this.getXml_vdate();
        String endDate = this.getXml_appointment_date();
        String repDef = docFmt + "_" + this.reportCfg.getProperty(repType);
        boolean showICBC = Boolean.valueOf(this.getShowICBC()).booleanValue();
        boolean showMSP = Boolean.valueOf(this.getShowMSP()).booleanValue();
        boolean showPriv = Boolean.valueOf(this.getShowPRIV()).booleanValue();
        boolean showWCB = Boolean.valueOf(this.getShowWCB()).booleanValue();
        String insurers = createInsurerList(showICBC, showMSP, showPriv, showWCB);

        //Map of insurer types to be used in bill search criteria
        HashMap reportParams = new HashMap();
        reportParams.put("startDate", startDate);
        reportParams.put("endDate", endDate);
        reportParams.put("insurers", insurers);
        MSPReconcile msp = new MSPReconcile(true);
        BillSearch billSearch = null;

        //open corresponding Jasper Report Definition
        InputStream reportInstream = osc.getDocumentStream(REPORTS_PATH + repDef);
        try {
            //COnfigure Reponse Header
            // Attachment headers are set only after the complete document has been staged.
            //select appropriate report retrieval method
            if (repType.equals(MSPReconcile.REP_ACCOUNT_REC) || repType.equals(MSPReconcile.REP_INVOICE) || repType.equals(MSPReconcile.REP_WO)) {

                billSearch = msp.getBillsByType(account, payee, provider, startDate, endDate, !showWCB, !showMSP, !showPriv, !showICBC, repType);
                reportParams.put("reportWarning", msp.getSkippedC12Count() == 0 ? "" :
                        "Warning: " + msp.getSkippedC12Count() + " C12 explanation records skipped (invalid claim identifiers)");
                String billCnt = String.valueOf(msp.getDistinctFieldCount(billSearch.list, "billing_no"));
                String demNoCnt = String.valueOf(msp.getDistinctFieldCount(billSearch.list, "demoNo"));
                if (repType.equals(MSPReconcile.REP_ACCOUNT_REC)) {
                    reportParams.put("amtSubmitted", msp.getTotalPaidByStatus(billSearch.list, MSPReconcile.SUBMITTED));
                } else if (repType.equals(MSPReconcile.REP_WO)) {
                    Provider payeeProv = msp.getProvider(payee, 1);
                    Provider provProv = msp.getProvider(provider, 0);
                    // Each label from its own lookup; the templates print $P{provider} and $P{payee}.
                    reportParams.put("provider", provider.equals("ALL") ? "ALL" : provProv.getFullName());
                    reportParams.put("payee", payee.equals("ALL") ? "ALL" : payeeProv.getFullName());
                }

                Provider acctProv = msp.getProvider(account, 0);
                reportParams.put("billCnt", billCnt);
                reportParams.put("demNoCnt", demNoCnt);
                reportParams.put("account", account.equals("ALL") ? "ALL" : acctProv.getFullName());

                //Fill document with report parameter data
                osc.fillDocumentStream(reportParams, outputStream, docFmt, reportInstream, billSearch.list);

            } else if (repType.equals(MSPReconcile.REP_MSPREM)) {
                Provider payeeProv = msp.getProvider(payee, 1);
                reportParams.put("payee", payeeProv.getFullName());
                reportParams.put("payeeno", payee);
                String s21id = request.getParameter("rano");
                osc.fillDocumentStream(reportParams, outputStream, docFmt, reportInstream, new BcRemittanceDataSource(msp.getMSPRemittanceQuery(payee, s21id)));
            } else if (repType.equals(MSPReconcile.REP_MSPREMSUM)) {
                String s21id = request.getParameter("rano");
                S21 s21 = msp.getS21Record(s21id);

                Provider payeeProv = msp.getProvider(provider, 1);
                reportParams.put("mspBean", msp);
                //set parameters for payee of providers
                // "ALL" is the requested value, as the other reports compare it; a Provider never equals a String.
                reportParams.put("provider", "ALL".equals(provider) ? "ALL" : payeeProv.getInitials());
                reportParams.put("providerNo", payeeProv.getProviderNo());
                //set parameters for S21 report header
                reportParams.put("payeeName", s21.getPayeeName());
                reportParams.put("amtBilled", s21.getAmtBilled());
                reportParams.put("amtPaid", s21.getAmtPaid());
                reportParams.put("cheque", s21.getCheque());
                reportParams.put("s21id", s21id);
                reportParams.put("paymentDate", s21.getPaymentDate());
                reportParams.put("payeeNo", s21.getPayeeNo());

                //This is the practitioner summary subreport stream
                InputStream subPractSum = osc.getDocumentStream(REPORTS_PATH + this.reportCfg.getProperty("REP_MSPREMSUM_PRACTSUM"));
                try {
                    reportParams.put("practSum", osc.getJasperReport(subPractSum));
                } finally {
                    IOUtils.closeQuietly(subPractSum);
                }


                //This is the S23 summary subreport stream
                InputStream subS23 = osc.getDocumentStream(REPORTS_PATH + this.reportCfg.getProperty("REP_MSPREMSUM_S23"));
                try {
                    reportParams.put("adj", osc.getJasperReport(subS23));
                } finally {
                    IOUtils.closeQuietly(subS23);
                }

                //This is the broadcast messages subreport stream
                InputStream msgs = osc.getDocumentStream(REPORTS_PATH + this.reportCfg.getProperty("MSGS"));
                try {
                    reportParams.put("msgs", osc.getJasperReport(msgs));
                } finally {
                    IOUtils.closeQuietly(msgs);
                }

                try {
                    JasperReport jasperReport = withDefaultQueryTimeout(osc.getJasperReport(reportInstream));
                    for (Object param : reportParams.values()) {
                        if (param instanceof JasperReport subReport) {
                            withDefaultQueryTimeout(subReport);
                        }
                    }
                    JasperPrint print;
                    try (var session = ReportSession.open(jasperReport.getProperty(JDBC_QUERY_TIMEOUT_PROPERTY),
                            Integer.parseInt(DEFAULT_QUERY_TIMEOUT_SECONDS))) {
                        print = JasperFillManager.fillReport(jasperReport, reportParams, session.connection());
                    }
                    if (OscarDocumentCreator.PDF.equals(docFmt)) {
                        JasperExportManager.exportReportToPdfStream(print, outputStream);
                    }
                } catch (SQLException | JRException failure) {
                    throw new IllegalStateException("Remittance summary could not be generated", failure);
                }

            } else if (repType.equals(MSPReconcile.REP_PAYREF) || repType.equals(MSPReconcile.REP_PAYREF_SUM)) {
                billSearch = msp.getPayments(account, payee, provider, startDate, endDate, !showWCB, !showMSP, !showPriv, !showICBC, repType);
                Provider payeeProv = msp.getProvider(payee, 1);
                Provider acctProv = msp.getProvider(account, 0);
                Provider provProv = msp.getProvider(provider, 0);
                PayRefSummary sumPayed = new PayRefSummary();
                PayRefSummary sumRefunded = new PayRefSummary();
                for (Iterator iter = billSearch.list.iterator(); iter.hasNext(); ) {

                    MSPBill item = (MSPBill) iter.next();
                    java.math.BigDecimal amount = PayRefSummary.knownAmount(item.getAmount());
                    if (amount != null) {
                        if (amount.signum() < 0) sumRefunded.addIncValue(item.getPaymentMethod(), amount);
                        sumPayed.addIncValue(item.getPaymentMethod(), amount);
                    }
                    if (PayRefSummary.knownAmount(item.getAdjustmentCodeAmt()) != null) {
                        sumPayed.addAdjustmentAmount(item.getAdjustmentCodeAmt());
                    }
                }
                reportParams.put("unparsedAmountCount", billSearch.list.stream().map(MSPBill.class::cast).mapToInt(MSPBill::getUnparsedAmounts).sum());
                reportParams.put("sumPayed", sumPayed);
                reportParams.put("sumRefunded", sumRefunded);

                reportParams.put("account", account.equals("ALL") ? "ALL" : acctProv.getFullName());

                reportParams.put("provider", provider.equals("ALL") ? "ALL" : provProv.getInitials());
                reportParams.put("payee", payee.equals("ALL") ? "ALL" : payeeProv.getInitials());
                reportParams.put("startDate", startDate);
                reportParams.put("endDate", endDate);

                //Fill document with report parameter data
                osc.fillDocumentStream(reportParams, outputStream, docFmt, reportInstream, billSearch.list);

            } else if (repType.equals(MSPReconcile.REP_REJ)) {
                billSearch = msp.getBillsByType(account, payee, provider, startDate, endDate, !showWCB, !showMSP, !showPriv, !showICBC, repType);


                Provider payProv = msp.getProvider(payee, 1);
                reportParams.put("account", account.equals("ALL") ? "ALL" : payProv.getFullName());
                //Fill document with report parameter data
                osc.fillDocumentStream(reportParams, outputStream, docFmt, reportInstream, billSearch.list);
            }
        } finally {
            IOUtils.closeQuietly(reportInstream);
        }

    }

    private String exportCsv(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!BcBillingCsv.supports(getRepType())) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        boolean remittance = MSPReconcile.REP_MSPREM.equals(getRepType()) || MSPReconcile.REP_MSPREMSUM.equals(getRepType());
        String remittanceId = request.getParameter("rano");
        if (remittance && (remittanceId == null || !remittanceId.matches("[0-9]+")
                || (MSPReconcile.REP_MSPREM.equals(getRepType()) && (getSelPayee() == null || getSelPayee().isBlank())))) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        Path file = null;
        try {
            file = PathValidationUtils.createSecureTempFile("carlos-bc-export-", ".csv").toPath();
            try (OutputStream output = Files.newOutputStream(file)) {
                writeCsv(request, output);
            }
            response.setContentType("application/csv; charset=UTF-8");
            response.setHeader("Content-Disposition", "attachment; filename=\"" + getRepType() + ".csv\"");
            response.setContentLengthLong(Files.size(file));
            Files.copy(file, response.getOutputStream());
        } catch (Exception e) {
            if (ReportBusyNotice.send(request, response, e)) return NONE;
            // Exception messages from data/parsing/JDBC may include patient values.
            MiscUtils.getLogger().error("BC CSV export failed ({})", e.getClass().getName());
            if (!response.isCommitted()) {
                response.reset();
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            }
        } finally {
            if (file != null) {
                try {
                    Files.deleteIfExists(file);
                } catch (IOException cleanupError) {
                    MiscUtils.getLogger().warn("Could not remove temporary export file");
                }
            }
        }
        return NONE;
    }

    /**
     * Generates the selected accounting or remittance CSV without accessing response headers.
     * Reads use strict failure propagation so the caller can discard an incomplete temporary file.
     *
     * @param output OutputStream receiving the CSV; closed by the selected writer
     * @throws Exception if a database read, source value or CSV write fails
     */
    protected void writeCsv(HttpServletRequest request, OutputStream output) throws Exception {
        if (MSPReconcile.REP_MSPREM.equals(getRepType()) || MSPReconcile.REP_MSPREMSUM.equals(getRepType())) {
            try (var session = ReportSession.open(null, 120)) {
                BcRemittanceExportDao dao = new BcRemittanceExportDao(session.connection());
                if (MSPReconcile.REP_MSPREM.equals(getRepType())) {
                    dao.writeBilled(output, getSelPayee(), request.getParameter("rano"));
                } else {
                    dao.writeSummary(output, request.getParameter("rano"));
                }
            }
            return;
        }
        MSPReconcile msp = new MSPReconcile(true);
        boolean payments = MSPReconcile.REP_PAYREF.equals(getRepType()) || MSPReconcile.REP_PAYREF_SUM.equals(getRepType());
        BillSearch search = payments
                ? msp.getPayments(getSelAccount(), getSelPayee(), getSelProv(), getXml_vdate(), getXml_appointment_date(),
                        !Boolean.parseBoolean(getShowWCB()), !Boolean.parseBoolean(getShowMSP()),
                        !Boolean.parseBoolean(getShowPRIV()), !Boolean.parseBoolean(getShowICBC()), getRepType())
                : msp.getBillsByType(getSelAccount(), getSelPayee(), getSelProv(), getXml_vdate(), getXml_appointment_date(),
                        !Boolean.parseBoolean(getShowWCB()), !Boolean.parseBoolean(getShowMSP()),
                        !Boolean.parseBoolean(getShowPRIV()), !Boolean.parseBoolean(getShowICBC()), getRepType());
        BcBillingCsv.write(output, getRepType(), search.list.stream().map(MSPBill.class::cast).toList(), msp.getSkippedC12Count());
    }

    /**
     * A convenience method that returns a concatenated list of insurer types
     * to be passed into a report
     *
     * @return String
     */
    private String createInsurerList(boolean showICBC, boolean showMSP, boolean showPriv, boolean showWCB) {
        String insurers = "";

        if (showICBC && showMSP && showPriv && showWCB) {
            insurers = "ALL";
        } else {
            if (showICBC) {
                insurers += "ICBC,";
            }
            if (showMSP) {
                insurers += "MSP,";
            }
            if (showPriv) {
                insurers += "Private,";
            }
            if (showWCB) {
                insurers += "WCB,";
            }
        }
        return insurers;
    }

    /**
     * Configures document association settings. Associates a selected report with
     * a specific jasper report definition
     */
    public void cfgReports() {
        this.reportCfg.setProperty(MSPReconcile.REP_INVOICE, "rep_invoice.jrxml");
        this.reportCfg.setProperty(MSPReconcile.REP_PAYREF, "rep_payref.jrxml");
        this.reportCfg.setProperty(MSPReconcile.REP_PAYREF_SUM, "rep_payref_sum.jrxml");
        this.reportCfg.setProperty(MSPReconcile.REP_ACCOUNT_REC, "rep_account_rec.jrxml");
        this.reportCfg.setProperty(MSPReconcile.REP_REJ, "rep_rej.jrxml");

        this.reportCfg.setProperty(MSPReconcile.REP_WO, "rep_wo.jrxml");
        this.reportCfg.setProperty(MSPReconcile.REP_MSPREM, "rep_msprem.jrxml");
        this.reportCfg.setProperty(MSPReconcile.REP_MSPREMSUM, "rep_mspremsum.jrxml");
        this.reportCfg.setProperty(MSPReconcile.REP_MSPREMSUM_PRACTSUM, "msppremsum.practsum.jrxml");
        this.reportCfg.setProperty(MSPReconcile.REP_MSPREMSUM_S23, "msppremsum.s23.jrxml");
        this.reportCfg.setProperty("MSGS", "broadcastmessages.jrxml");
    }


    /**
     * Configures the response header for upload of specified mime-type
     *
     * @param response HttpServletResponse
     * @param docName  String
     * @param docType  String
     */
    public void cfgHeader(HttpServletResponse response, String docName,
                          String docType) {
        Map<String, String> allowedTypes = Map.of(
            "pdf", "application/pdf",
            "csv", "application/csv"
        );

        // Sanitize and validate docType
        String sanitizedDocType = sanitizeHeaderValue(docType);
        String mimeType = allowedTypes.getOrDefault(
            sanitizedDocType.toLowerCase(), 
            "application/octet-stream"
        );

        // Sanitize docName
        String sanitizedDocName = sanitizeHeaderValue(docName);
        
        response.setContentType(mimeType);
        response.setHeader("Content-Disposition",
                "attachment; filename=\"" + sanitizedDocName + "." + sanitizedDocType + "\"");
    }

    private String sanitizeHeaderValue(String input) {
        if (input == null) return "";
    
        // Remove all control characters including CR, LF, and null bytes
        // Also remove quotes and semicolons that could break header parsing
        return input.replaceAll("[\r\n\0]|[\\p{Cntrl}]|[\"';]", "").trim();
    }


    /**
     * A convenience method for retrieving the servlet outputstream without
     * cluttering the calling code with verbose exception handling
     *
     * @param response HttpServletResponse
     * @return ServletOutputStream
     */
    protected ServletOutputStream getServletOstream(HttpServletResponse response) {
        ServletOutputStream outputStream = null;
        try {
            outputStream = response.getOutputStream();
        } catch (IOException ex) {
            MiscUtils.getLogger().error("Error", ex);
        }
        return outputStream;
    }

    @FormField
    private String docFormat;
    @FormField
    private String selAccount;
    @FormField
    private String selPayee;
    @FormField
    private String selProv;
    @FormField
    private String showICBC;
    @FormField
    private String showMSP;
    @FormField
    private String showPRIV;
    @FormField
    private String showWCB;
    @FormField
    private String verCode;
    @FormField
    private String xml_appointment_date;
    @FormField
    private String xml_vdate;
    @FormField
    private String repType;

    public String getDocFormat() {
        return docFormat;
    }

    public void setDocFormat(String docFormat) {
        this.docFormat = docFormat;
    }

    public String getSelAccount() {
        return selAccount;
    }

    public void setSelAccount(String selAccount) {
        this.selAccount = selAccount;
    }

    public String getSelPayee() {
        return selPayee;
    }

    public void setSelPayee(String selPayee) {
        this.selPayee = selPayee;
    }

    public String getSelProv() {
        return selProv;
    }

    public void setSelProv(String selProv) {
        this.selProv = selProv;
    }

    public String getShowICBC() {
        return showICBC;
    }

    public void setShowICBC(String showICBC) {
        this.showICBC = showICBC;
    }

    public String getShowMSP() {
        return showMSP;
    }

    public void setShowMSP(String showMSP) {
        this.showMSP = showMSP;
    }

    public String getShowPRIV() {
        return showPRIV;
    }

    public void setShowPRIV(String showPRIV) {
        this.showPRIV = showPRIV;
    }

    public String getShowWCB() {
        return showWCB;
    }

    public void setShowWCB(String showWCB) {
        this.showWCB = showWCB;
    }

    public String getVerCode() {
        return verCode;
    }

    public void setVerCode(String verCode) {
        this.verCode = verCode;
    }

    public String getXml_appointment_date() {
        return xml_appointment_date;
    }

    public void setXml_appointment_date(String xml_appointment_date) {
        this.xml_appointment_date = xml_appointment_date;
    }

    public String getXml_vdate() {
        return xml_vdate;
    }

    public void setXml_vdate(String xml_vdate) {
        this.xml_vdate = xml_vdate;
    }

    public String getRepType() {
        return repType;
    }

    public void setRepType(String repType) {
        this.repType = repType;
    }
}

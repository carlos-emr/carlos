/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.commn.service;

import io.github.carlos_emr.carlos.utility.LogSafe;

import io.github.carlos_emr.carlos.commn.printing.PdfFonts;

import java.text.SimpleDateFormat;
import java.util.Collection;
import java.util.Date;
import java.util.Map;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.printing.FontSettings;
import io.github.carlos_emr.carlos.commn.printing.PdfWriterFactory;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONExt;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnInvoiceTotalsService;

import io.github.carlos_emr.carlos.util.DateUtils;
import io.github.carlos_emr.carlos.eform.util.GraphicalCanvasToImage;
import io.github.carlos_emr.carlos.eform.APExecute;

import org.openpdf.text.Chunk;
import org.openpdf.text.Document;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.Image;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;

import net.sf.jasperreports.engine.JasperPrint;
import net.sf.jasperreports.engine.JasperReport;
import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JRParameter;
import net.sf.jasperreports.engine.JasperFillManager;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.pdf.JRPdfExporter;
import net.sf.jasperreports.export.SimpleExporterInput;
import net.sf.jasperreports.export.SimpleOutputStreamExporterOutput;
import net.sf.jasperreports.engine.JREmptyDataSource;

import java.io.OutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Generic clinical record PDF printer for patient encounter summaries.
 *
 * <p>Generates multi-section PDF documents containing patient demographics, appointment details,
 * prescriptions, allergies, clinical notes (CPP - Cumulative Patient Profile), photos, diagrams,
 * and billing invoices. Used for printing encounter records and patient summaries.</p>
 *
 * <p>Key features:</p>
 * <ul>
 *   <li>Patient header with demographics, phone, visit date, signed provider, and referral</li>
 *   <li>Prescriptions section with current/active medications and other meds from CPP</li>
 *   <li>CPP sections: Social History, Other Meds, Medical History, Ongoing Concerns,
 *       Reminders, Family History, Risk Factors</li>
 *   <li>Allergies listing</li>
 *   <li>Photo and diagram attachments with image scaling</li>
 *   <li>Ontario billing invoice generation via JasperReports templates</li>
 *   <li>Page footer with promotional text and page numbers</li>
 * </ul>
 *
 * <p>Uses OpenPDF ({@code org.openpdf.*}) for PDF generation and JasperReports for
 * billing invoice rendering. Footer rendering uses
 * {@link io.github.carlos_emr.carlos.commn.printing.PdfWriterFactory PdfWriterFactory},
 * which installs {@link io.github.carlos_emr.carlos.casemgmt.service.PageNumberStamper PageNumberStamper}
 * and {@link io.github.carlos_emr.carlos.casemgmt.service.PromoTextStamper PromoTextStamper}
 * via the OpenPDF page event mechanism.</p>
 *
 * @see io.github.carlos_emr.carlos.commn.printing.PdfWriterFactory
 * @since 2011-02-24
 */
public class PdfRecordPrinter {

    private static Logger logger = MiscUtils.getLogger();

    private static final String BILLING_INVOICE_TEMPLATE_FILE = "org/oscarehr/common/web/BillingInvoiceTemplate.jrxml";
    //private static final String OSCAR_LOGO_FILE = "org/oscarehr/commons/www/images/Oscar.jpg";

    private OutputStream os;

    private Document document;
    //private PdfContentByte cb;
    private BaseFont bf;
    private Font font, boldFont;
    private boolean newPage = false;

    private SimpleDateFormat formatter;

    public final int LINESPACING = 1;
    public final float LEADING = 12;
    public final float FONTSIZE = 10;
    public final int NUMCOLS = 2;

    private Demographic demographic;
    private Appointment appointment;
    private String signingProvider;

    private PdfWriter writer;

    private final BillingONCHeader1Dao billingONCHeader1Dao;
    private final BillingONExtDao billingONExtDao;
    private final ProviderDao providerDao;
    private final ClinicDAO clinicDao;
    private final BillingOnInvoiceTotalsService billingOnInvoiceTotalsService;
    private final EFormValueDao eFormValueDao;

    /**
     * Creates a new PDF record printer that writes to the given output stream.
     *
     * @param os OutputStream to write the generated PDF to
     * @param billingONCHeader1Dao BillingONCHeader1Dao invoice header DAO
     * @param billingONExtDao BillingONExtDao invoice extension DAO
     * @param providerDao ProviderDao provider DAO
     * @param clinicDao ClinicDAO clinic DAO
     * @param billingOnInvoiceTotalsService BillingOnInvoiceTotalsService invoice totals service
     * @param eFormValueDao EFormValueDao eForm value DAO
     */
    public PdfRecordPrinter(OutputStream os,
                            BillingONCHeader1Dao billingONCHeader1Dao,
                            BillingONExtDao billingONExtDao,
                            ProviderDao providerDao,
                            ClinicDAO clinicDao,
                            BillingOnInvoiceTotalsService billingOnInvoiceTotalsService,
                            EFormValueDao eFormValueDao) {
        this.os = os;
        this.billingONCHeader1Dao = billingONCHeader1Dao;
        this.billingONExtDao = billingONExtDao;
        this.providerDao = providerDao;
        this.clinicDao = clinicDao;
        this.billingOnInvoiceTotalsService = billingOnInvoiceTotalsService;
        this.eFormValueDao = eFormValueDao;
        formatter = new SimpleDateFormat("dd-MMM-yyyy");

        document = null;
        writer = null;
        bf = null;
        font = null;
        boldFont = null;
    }

    /**
     * Initializes the PDF document, fonts, and writer. Must be called before any print methods.
     *
     * <p>Creates embedded Unicode DejaVu Sans fonts (normal and bold at 10pt), opens a US Letter-sized document,
     * and configures strict image sequencing for proper photo/diagram ordering.</p>
     *
     * @throws DocumentException if the PDF writer cannot be initialized
     * @throws IOException if the base font cannot be created
     */
    public void start() throws DocumentException, IOException {
        //Create the font we are going to print to
        bf = PdfFonts.createFont(BaseFont.HELVETICA, BaseFont.CP1252, BaseFont.NOT_EMBEDDED);
        font = new Font(bf, FONTSIZE, Font.NORMAL);
        boldFont = new Font(bf, FONTSIZE, Font.BOLD);

        //Create the document we are going to write to
        document = new Document();
        writer = PdfWriterFactory.newInstance(document, os, FontSettings.HELVETICA_10PT);
        writer.setStrictImageSequence(true);

        document.setPageSize(PageSize.LETTER);
        document.open();
    }

    /** @return OutputStream the target output stream for PDF data */
    public OutputStream getOutputStream() {
        return os;
    }

    /** @param demographic Demographic the patient whose records are being printed */
    public void setDemographic(Demographic demographic) {
        this.demographic = demographic;
    }

    /** @param appointment Appointment the visit appointment associated with this record */
    public void setAppointment(Appointment appointment) {
        this.appointment = appointment;
    }

    /** @return Font the normal-weight font used for body text */
    public Font getFont() {
        return font;
    }

    /** @return SimpleDateFormat the date formatter (dd-MMM-yyyy) used throughout the document */
    public SimpleDateFormat getFormatter() {
        return formatter;
    }

    /** @return Document the OpenPDF document being written to */
    public Document getDocument() {
        return document;
    }

    /** @return boolean true if the next section should start on a new page */
    public boolean getNewPage() {
        return newPage;
    }

    /** @param b boolean true to force the next section onto a new page */
    public void setNewPage(boolean b) {
        this.newPage = b;
    }

    /** @return BaseFont the embedded Unicode base font used for PDF rendering */
    public BaseFont getBaseFont() {
        return bf;
    }

    private Paragraph getParagraph(String value) {
        Paragraph p = new Paragraph(value, font);
        return p;
    }

    /** @return String the name of the provider who signed off on the encounter */
    public String getSigningProvider() {
        return signingProvider;
    }

    /** @param signingProvider String the name of the provider who signed the encounter */
    public void setSigningProvider(String signingProvider) {
        this.signingProvider = signingProvider;
    }

    /**
     * Prints the patient document header with demographics, contact info, visit date,
     * signed provider, reason for referral, and referring physician.
     *
     * <p>Starts a new page if {@link #newPage} is set. Renders a two-row header table
     * with patient info left-aligned and visit date right-aligned.</p>
     *
     * @throws DocumentException if PDF document operations fail
     */
    public void printDocHeaderFooter() throws DocumentException {

        String headerTitle = demographic.getFormattedName() + " " + demographic.getAge() + " " + demographic.getSex() + " DOB:" + demographic.getFormattedDob();

        if (newPage) {
            document.newPage();
            newPage = false;
        }

        //Header will be printed at top of every page beginning with p2
        Phrase headerPhrase = new Phrase(LEADING, headerTitle, boldFont);

        getDocument().add(headerPhrase);
        getDocument().add(new Phrase("\n"));

        Paragraph p = new Paragraph("Tel:" + demographic.getPhone(), getFont());
        p.setAlignment(Paragraph.ALIGN_LEFT);

        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd");
        Paragraph p2 = new Paragraph("Date of Visit: " + sdf.format(appointment.getAppointmentDate()), getFont());
        p2.setAlignment(Paragraph.ALIGN_RIGHT);

        PdfPTable table = new PdfPTable(2);
        table.setWidthPercentage(100f);
        table.getDefaultCell().setBorder(PdfPCell.NO_BORDER);
        PdfPCell cell1 = new PdfPCell(p);
        cell1.setBorder(PdfPCell.NO_BORDER);
        cell1.setHorizontalAlignment(Element.ALIGN_LEFT);
        PdfPCell cell2 = new PdfPCell(p2);
        cell2.setHorizontalAlignment(Element.ALIGN_RIGHT);
        cell2.setBorder(PdfPCell.NO_BORDER);
        table.addCell(cell1);
        table.addCell(cell2);

        getDocument().add(table);

        table = new PdfPTable(3);
        table.setWidthPercentage(100f);
        table.getDefaultCell().setBorder(PdfPCell.NO_BORDER);
        cell1 = new PdfPCell(getParagraph("Signed Provider:" + ((signingProvider != null) ? signingProvider : "")));
        cell1.setBorder(PdfPCell.BOTTOM);
        cell1.setHorizontalAlignment(Element.ALIGN_LEFT);
        cell2 = new PdfPCell(getParagraph("RFR:" + this.appointment.getReason()));
        cell2.setHorizontalAlignment(Element.ALIGN_CENTER);
        cell2.setBorder(PdfPCell.BOTTOM);
        PdfPCell cell3 = new PdfPCell(getParagraph("Ref:" + this.getRefName(this.demographic)));
        cell3.setHorizontalAlignment(Element.ALIGN_RIGHT);
        cell3.setBorder(PdfPCell.BOTTOM);
        table.addCell(cell1);
        table.addCell(cell2);
        table.addCell(cell3);
        getDocument().add(table);
    }

    /**
     * The last billing invoice template compiled, with what it was compiled from.
     *
     * @param source "classpath:" and the bundled resource, or the clinic template file's canonical path
     * @param lastModified the clinic file's modification time, or 0 for the bundled template
     * @param length the clinic file's length, or 0 for the bundled template
     * @param report the compiled template
     */
    private record CompiledInvoiceTemplate(String source, long lastModified, long length, JasperReport report) {
    }

    /** One entry: a clinic uses one invoice template at a time. Guarded by the class lock. */
    private static CompiledInvoiceTemplate compiledInvoiceTemplate;

    /**
     * The compiled billing invoice template: the clinic's {@code billing_template_file}, or the
     * bundled default when that setting is empty.
     *
     * <p>A list print rendered each invoice by compiling the template again (#7154 F6). The last
     * successful compile is kept and reused while the setting names the same template and, for a
     * clinic file, its modification time and length are unchanged, so an edited file is picked up
     * on the next print. A failed compile is never kept. Compiling holds the class lock, so
     * concurrent prints compile once.</p>
     *
     * @return the compiled template
     * @throws JRException if the template does not compile
     * @throws IOException if the clinic template file is missing or cannot be read
     */
    // FindSecBugs PATH_TRAVERSAL_IN: billing_template_file is trusted server configuration, not request input
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "billing_template_file is trusted server configuration, not request input")
    static synchronized JasperReport billingInvoiceTemplate() throws JRException, IOException {
        String templateFilepath = CarlosProperties.getInstance().getProperty("billing_template_file", "");
        File templateFile = null;
        String source;
        long lastModified = 0;
        long length = 0;
        if (templateFilepath.isEmpty()) {
            source = "classpath:" + BILLING_INVOICE_TEMPLATE_FILE;
        } else {
            templateFile = PathValidationUtils.resolveTrustedPath(new File(templateFilepath));
            if (!templateFile.isFile()) {
                throw new FileNotFoundException("Billing invoice template file not found");
            }
            source = templateFile.getPath();
            lastModified = templateFile.lastModified();
            length = templateFile.length();
        }
        CompiledInvoiceTemplate cached = compiledInvoiceTemplate;
        if (cached != null && cached.source().equals(source)
                && cached.lastModified() == lastModified && cached.length() == length) {
            return cached.report();
        }
        JasperReport report;
        try (InputStream in = templateFile == null
                ? PdfRecordPrinter.class.getClassLoader().getResourceAsStream(BILLING_INVOICE_TEMPLATE_FILE)
                : new FileInputStream(templateFile)) {
            report = JasperCompileManager.compileReport(in);
        }
        compiledInvoiceTemplate = new CompiledInvoiceTemplate(source, lastModified, length, report);
        return report;
    }

    /**
     * Generates an Ontario billing invoice PDF using a JasperReports template.
     *
     * <p>Loads the billing template (custom or default), populates parameters from the
     * billing header, and exports the rendered report to the output stream. Supports
     * custom clinic logos, due dates, payee information, and bill-to extensions.</p>
     *
     * @param invoiceNo Integer the billing invoice number to render
     * @param locale Locale for date formatting
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path derived from trusted configuration/constant/DB value, not user-controllable input
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path derived from trusted configuration/constant/DB value, not user-controllable input")
    public void printBillingInvoice(Integer invoiceNo, Locale locale) {
        CarlosProperties props = CarlosProperties.getInstance();
        InputStream imageIS = null;
        try {
            JasperReport jasperReport = billingInvoiceTemplate();

            if (jasperReport != null) {

                //populate data in Jasper Report
                Map<String, Object> parameters = new HashMap<String, Object>();
                JRParameter[] jrParams = jasperReport.getParameters();

                if (jrParams != null) {

                    APExecute apExe = new APExecute();
                    BillingONCHeader1 billingONCHeader1 = billingONCHeader1Dao.find(invoiceNo);
                    if (billingONCHeader1 == null) {
                        throw new InvoiceNotFoundException();
                    }

                    for (JRParameter jrParam : jrParams) {
                        if (!jrParam.isSystemDefined()) {
                            String paramName = jrParam.getName();

                            if (paramName.equals("invoice_no")) {
                                parameters.put(paramName, invoiceNo);
                            } else if (paramName.equals("balance_owing")) {
                                var balance = billingOnInvoiceTotalsService.calculateBalanceOwing(invoiceNo);
                                parameters.put(paramName, balance == null ? "" : balance.toPlainString());
                            } else if (paramName.equals("clinic_logo")) {
                                String imagePath = props.getProperty("clinic_logo", "");
                                if (imagePath.isEmpty()) {
                                    //DO NOTHING imageIS = this.getClass().getClassLoader().getResourceAsStream(OSCAR_LOGO_FILE);
                                } else {
                                    imageIS = new FileInputStream(PathValidationUtils.resolveTrustedPath(new File(imagePath)));
                                }
                                parameters.put(paramName, imageIS);
                            } else if (paramName.equals("billing_print_date")) {
                                parameters.put(paramName, DateUtils.formatDate(new Date(), locale));
                            } else if (paramName.equals("billing_due_date")) {
                                String dueDateStr = "";
                                if (props.hasProperty("invoice_due_date")) {
                                    BillingONExt dueDateExt = billingONExtDao.getDueDate(billingONCHeader1);
                                    if (dueDateExt != null) {
                                        dueDateStr = dueDateExt.getValue();
                                    } else {
                                        Integer numDaysTilDue = Integer.parseInt(props.getProperty("invoice_due_date", "0"));
                                        Date serviceDate = billingONCHeader1.getBillingDate();
                                        dueDateStr = DateUtils.sumDate(serviceDate, numDaysTilDue, locale);
                                    }
                                }

                                parameters.put(paramName, dueDateStr);

                            } else if (paramName.equals("payee")) {
                                String payee = props.getProperty("PAYEE", "");
                                if (payee.isEmpty()) {
                                    payee = providerDao.getProviderName(billingONCHeader1.getProviderNo());
                                }
                                parameters.put(paramName, payee);
                            } else if (paramName.equals("remit_to_phone")) {
                                String remitToPhone = props.getProperty("clinic_billing_phone", "");
                                if (remitToPhone.isEmpty()) {
                                    remitToPhone = clinicDao.getClinic().getClinicPhone();
                                }
                                parameters.put(paramName, remitToPhone);
                            } else if (paramName.equals("use_billext")) {
                                String useBillTo = "off";
                                BillingONExt useBillToExt = billingONExtDao.getUseBillTo(billingONCHeader1);
                                if (useBillToExt != null) {
                                    useBillTo = useBillToExt.getValue();
                                }
                                parameters.put(paramName, useBillTo);
                            } else if (paramName.equals("billext_billto")) {
                                String billTo = "";
                                BillingONExt billToExt = billingONExtDao.getBillTo(billingONCHeader1);
                                if (billToExt != null) {
                                    billTo = billToExt.getValue();
                                }
                                parameters.put(paramName, billTo);
                            } else {
                                parameters.put(paramName, apExe.execute(paramName, String.valueOf(billingONCHeader1.getDemographicNo()), invoiceNo));
                            }
                        }
                    }

                    //print Jasper Report
                    JasperPrint jasperPrint = JasperFillManager.fillReport(jasperReport, parameters, new JREmptyDataSource());

                    //Exports Jasper Report as PDF to output stream.
                    JRPdfExporter exporter = new JRPdfExporter();
                    exporter.setExporterInput(new SimpleExporterInput(jasperPrint));
                    exporter.setExporterOutput(new SimpleOutputStreamExporterOutput(os));

                    exporter.exportReport();
                }
            }

        } catch (JRException e) {
            MiscUtils.getLogger().error("An unexpected jasper exception occurred:", e);
        } catch (IOException e) {
            MiscUtils.getLogger().error("Cannot read billing template or clinic logo file:", e);
        } finally {
            try {
                if (imageIS != null) imageIS.close();
            } catch (java.io.IOException e) {
                MiscUtils.getLogger().error("Cannot close InputStream:", e);
            }
        }
    }

    /**
     * Prints current active prescriptions for a patient.
     *
     * @param demoNo String the demographic number to look up prescriptions for
     * @throws DocumentException if PDF document operations fail
     */
    public void printRx(String demoNo) throws DocumentException {
        printRx(demoNo, null);
    }

    /**
     * Prints current active prescriptions for a patient, optionally including "Other Meds" from CPP.
     *
     * @param demoNo String the demographic number to look up prescriptions for
     * @param cpp List of CaseManagementNote containing "Other Meds" CPP notes, or null to skip
     * @throws DocumentException if PDF document operations fail
     */
    public void printRx(String demoNo, List<CaseManagementNote> cpp) throws DocumentException {
        if (demoNo == null)
            return;
        /*
        if( newPage )
            document.newPage();
        else
            newPage = true;
        */
        RxPrescriptionData prescriptData = new RxPrescriptionData();
        RxPrescriptionData.Prescription[] arr = {};
        arr = prescriptData.getUniquePrescriptionsByPatient(Integer.parseInt(demoNo));

        if (arr.length == 0) {
            return;
        }

        Paragraph p = new Paragraph();
        Font obsfont = new Font(bf, FONTSIZE, Font.UNDERLINE);
        Phrase phrase = new Phrase(LEADING, "", obsfont);
        p.setAlignment(Paragraph.ALIGN_LEFT);
        phrase.add("Prescriptions");
        p.add(phrase);
        document.add(p);

        Font normal = new Font(bf, FONTSIZE, Font.NORMAL);


        Font curFont;
        for (int idx = 0; idx < arr.length; ++idx) {
            RxPrescriptionData.Prescription drug = arr[idx];
            p = new Paragraph();
            p.setAlignment(Paragraph.ALIGN_LEFT);
            if (drug.isCurrent() && !drug.isArchived()) {
                curFont = normal;
                phrase = new Phrase(LEADING, "", curFont);
                phrase.add(formatter.format(drug.getRxDate()) + " - ");
                phrase.add(drug.getFullOutLine().replaceAll(";", " "));
                p.add(phrase);
                document.add(p);
            }
        }

        if (cpp != null) {
            List<CaseManagementNote> notes = cpp;
            if (notes != null && notes.size() > 0) {
                p = new Paragraph();
                p.setAlignment(Paragraph.ALIGN_LEFT);
                phrase = new Phrase(LEADING, "\nOther Meds\n", obsfont); //TODO:Needs to be i18n
                p.add(phrase);
                document.add(p);
                newPage = false;
                this.printNotes(notes);
            }

        }
    }

    /**
     * Prints a single CPP (Cumulative Patient Profile) section with a heading and associated notes.
     *
     * @param heading String the section heading (e.g., "Social History", "Medical History")
     * @param notes Collection of CaseManagementNote the clinical notes for this CPP section
     * @throws DocumentException if PDF document operations fail
     */
    public void printCPPItem(String heading, Collection<CaseManagementNote> notes) throws DocumentException {
        if (newPage)
            document.newPage();
        //  else
        //      newPage = true;

        Font obsfont = new Font(bf, FONTSIZE, Font.UNDERLINE);

        Paragraph p = null;
        Phrase phrase = null;


        p = new Paragraph();
        p.setAlignment(Paragraph.ALIGN_LEFT);
        phrase = new Phrase(LEADING, heading, obsfont);
        p.add(phrase);
        document.add(p);
        newPage = false;
        this.printNotes(notes, true);


        // cb.endText();

    }

    /**
     * Prints a single CPP section with a heading and a measurement value.
     *
     * @param heading String the section heading
     * @param measurement Measurement the clinical measurement to display
     * @throws DocumentException if PDF document operations fail
     */
    public void printCPPItem(String heading, Measurement measurement) throws DocumentException {
        if (newPage)
            document.newPage();
        //  else
        //      newPage = true;

        Font obsfont = new Font(bf, FONTSIZE, Font.UNDERLINE);

        Paragraph p = null;
        Phrase phrase = null;


        p = new Paragraph();
        p.setAlignment(Paragraph.ALIGN_LEFT);
        phrase = new Phrase(LEADING, heading, obsfont);
        p.add(phrase);
        document.add(p);
        newPage = false;

        p = new Paragraph();
        phrase = new Phrase(LEADING, "", font);
        //phrase.add(new Chunk(formatter.format(measurement.getDateObserved()) + ":"));
        phrase.add(measurement.getDataField() + "\n");
        p.add(phrase);
        document.add(p);

        // cb.endText();

    }

    /**
     * Adds a blank line to the PDF document.
     *
     * @throws DocumentException if PDF document operations fail
     */
    public void printBlankLine() throws DocumentException {
        document.add(new Phrase("\n"));
    }

    /**
     * Prints the complete Cumulative Patient Profile (CPP) with all standard sections.
     *
     * <p>Iterates through Social History, Other Meds, Medical History, Ongoing Concerns,
     * Reminders, Family History, and Risk Factors, printing each section's heading and
     * associated clinical notes.</p>
     *
     * @param cpp HashMap mapping issue codes (e.g., "SocHistory", "MedHistory") to their
     *            associated CaseManagementNote lists, or null to skip
     * @throws DocumentException if PDF document operations fail
     */
    public void printCPP(HashMap<String, List<CaseManagementNote>> cpp) throws DocumentException {
        if (cpp == null)
            return;

        if (newPage)
            document.newPage();
        else
            newPage = true;

        Font obsfont = new Font(bf, FONTSIZE, Font.UNDERLINE);


        Paragraph p = new Paragraph();
        p.setAlignment(Paragraph.ALIGN_CENTER);
        Phrase phrase = new Phrase(LEADING, "\n\n", font);
        p.add(phrase);
        phrase = new Phrase(LEADING, "Patient CPP", obsfont);
        p.add(phrase);
        document.add(p);
        //upperYcoord -= p.leading() * 2f;
        //lworkingYcoord = rworkingYcoord = upperYcoord;
        //ColumnText ct = new ColumnText(cb);
        String[] headings = {"Social History\n", "Other Meds\n", "Medical History\n", "Ongoing Concerns\n", "Reminders\n", "Family History\n", "Risk Factors\n"};
        String[] issueCodes = {"SocHistory", "OMeds", "MedHistory", "Concerns", "Reminders", "FamHistory", "RiskFactors"};
        //String[] content = {cpp.getSocialHistory(), cpp.getFamilyHistory(), cpp.getMedicalHistory(), cpp.getOngoingConcerns(), cpp.getReminders()};

        for (int idx = 0; idx < headings.length; ++idx) {
            p = new Paragraph();
            p.setAlignment(Paragraph.ALIGN_LEFT);
            phrase = new Phrase(LEADING, headings[idx], obsfont);
            p.add(phrase);
            document.add(p);
            newPage = false;
            this.printNotes(cpp.get(issueCodes[idx]));
        }
        //phrase.add(content[idx]);
        //ct.addText(phrase);

//            //do we need a page break?  check if we're within a fudge factor of the bottom
//            if( lworkingYcoord <= (bottom * 1.1) && rworkingYcoord <= (bottom*1.1) ) {
//                document.newPage();
//                rworkingYcoord = lworkingYcoord = document.top();
//            }
//
//            //Are we in right column?  if so, flip over to left column if there is room
//            if( column % 2 == 1 ) {
//                if( lworkingYcoord > bottom ) {
//                    ct.setSimpleColumn(document.left(), bottom, (document.right()/2f)-10f, lworkingYcoord);
//                    ++column;
//                }
//            }
//            //Are we in left column?  if so, flip over to right column only if text will fit
//            else {
//                ct.setSimpleColumn((document.right()/2f)+10f, bottom, document.right(), rworkingYcoord);
//
//                if( ct.go(true) == ColumnText.NO_MORE_COLUMN ) {
//                    ct.setSimpleColumn(document.left(), bottom, (document.right()/2f)-10f, lworkingYcoord);
//                }
//                else {
//                    ct.setYLine(rworkingYcoord);
//                    ++column;
//                }
//
//                //ct.go(true) consumes input so we reload
//                phrase = new Phrase(LEADING, "", font);
//                chunk = new Chunk(headings[idx], obsfont);
//                phrase.add(chunk);
//                phrase.add(content[idx]);
//                ct.setText(phrase);
//            }
//
//            //while there is text to write, fill columns/page break when page full
//            while( ct.go() == ColumnText.NO_MORE_COLUMN ) {
//                if( column % 2 == 0 ) {
//                    lworkingYcoord = bottom;
//                    middle = (document.right()/4f)*3f;
//                    headerContd = headings[idx] + " cont'd";
//                    cb.setFontAndSize(bf, FONTSIZE);
//                    cb.showTextAligned(PdfContentByte.ALIGN_CENTER, headerContd, middle, rworkingYcoord-phrase.leading(), 0f);
//                    //cb.showTextAligned(PdfContentByte.ALIGN_CENTER, headings[idx] + " cont'd", middle, rworkingYcoord, 0f);
//                    rworkingYcoord -= phrase.leading();
//                    ct.setSimpleColumn((document.right()/2f)+10f, bottom, document.right(), rworkingYcoord);
//                }
//                else {
//                    document.newPage();
//                    rworkingYcoord = lworkingYcoord = document.top();
//                    middle = (document.right()/4f);
//                    headerContd = headings[idx] + " cont'd";
//                    cb.setFontAndSize(bf, FONTSIZE);
//                    cb.showTextAligned(PdfContentByte.ALIGN_CENTER, headerContd, middle, lworkingYcoord-phrase.leading(), 0f);
//                    lworkingYcoord -= phrase.leading();
//                    ct.setSimpleColumn(document.left(), bottom, (document.right()/2f)-10f, lworkingYcoord);
//                }
//                ++column;
//            }
//
//            if( column % 2 == 0 )
//                lworkingYcoord -= (ct.getLinesWritten() * ct.getLeading() + (ct.getLeading() * 2f));
//            else
//                rworkingYcoord -= (ct.getLinesWritten() * ct.getLeading() + (ct.getLeading() * 2f));
//        }
//        cb.endText();
    }

    /**
     * Prints clinical notes with full formatting (heading per note with "Impression/Plan" label).
     *
     * @param notes Collection of CaseManagementNote to print
     * @throws DocumentException if PDF document operations fail
     */
    public void printNotes(Collection<CaseManagementNote> notes) throws DocumentException {
        printNotes(notes, false);
    }

    /**
     * Prints clinical notes with configurable formatting.
     *
     * @param notes Collection of CaseManagementNote to print
     * @param compact boolean if true, uses compact format (date:note on one line);
     *                if false, uses full format with "Impression/Plan" heading per note
     * @throws DocumentException if PDF document operations fail
     */
    public void printNotes(Collection<CaseManagementNote> notes, boolean compact) throws DocumentException {

        CaseManagementNote note;
        Font obsfont = new Font(bf, FONTSIZE, Font.UNDERLINE);
        Paragraph p;
        Phrase phrase;
        Chunk chunk;

        //if( newPage )
        //     document.newPage();
        // else
        //     newPage = true;

        //Print notes
        Iterator<CaseManagementNote> notesIter = notes.iterator();
        while (notesIter.hasNext()) {
            note = notesIter.next();
            p = new Paragraph();
            //p.setSpacingBefore(font.leading(LINESPACING)*2f);
            phrase = new Phrase(LEADING, "", font);

            if (compact) {
                phrase.add(new Chunk(formatter.format(note.getObservation_date()) + ":"));
            } else {
                chunk = new Chunk("Impression/Plan: (" + formatter.format(note.getObservation_date()) + ")\n", obsfont);
                phrase.add(chunk);
            }
            if (compact) {
                phrase.add(note.getNote() + "\n");
            } else {
                phrase.add(note.getNote() + "\n\n");
            }
            p.add(phrase);
            document.add(p);
        }
    }

    /**
     * Closes the PDF document and writer, flushing the output stream. Must be called after all sections are printed.
     */
    public void finish() {
        try {
            if (document != null) {
                document.close();
            }
        } finally {
            if (writer != null) {
                writer.close();
            }
        }
    }

    /**
     * Prints the patient's allergy list with an "Allergies" heading.
     *
     * @param allergies List of Allergy the patient's allergies to print
     * @throws DocumentException if PDF document operations fail
     */
    public void printAllergies(List<Allergy> allergies) throws DocumentException {
        Font obsfont = new Font(getBaseFont(), FONTSIZE, Font.UNDERLINE);


        Paragraph p = new Paragraph();
        p.setAlignment(Paragraph.ALIGN_LEFT);
        Phrase phrase = new Phrase(LEADING, "\n", getFont());
        p.add(phrase);
        phrase = new Phrase(LEADING, "Allergies", obsfont);
        p.add(phrase);
        getDocument().add(p);

        for (Allergy allergy : allergies) {
            p = new Paragraph();
            phrase = new Phrase(LEADING, "", getFont());
            Chunk chunk = new Chunk(allergy.getDescription());
            phrase.add(chunk);
            p.add(phrase);
            getDocument().add(p);
        }
        getDocument().add(new Phrase("\n", getFont()));
    }



    /**
     * Prints patient photo attachments, scaled to fit the page width.
     *
     * <p>Loads images from the DOCUMENT_DIR, scales them to fit within the page margins,
     * and adds each with its document description.</p>
     *
     * @param contextPath String the web application context path (unused)
     * @param photos List of Document the photo document records to include
     * @throws DocumentException if PDF document operations fail
     */
    public void printPhotos(String contextPath, List<io.github.carlos_emr.carlos.commn.model.Document> photos) throws DocumentException {
        writer.setStrictImageSequence(true);

        if (photos.size() > 0) {
            Font obsfont = new Font(getBaseFont(), FONTSIZE, Font.UNDERLINE);
            Paragraph p = new Paragraph();
            p.setAlignment(Paragraph.ALIGN_LEFT);
            Phrase phrase = new Phrase(LEADING, "\n\n", getFont());
            p.add(phrase);
            phrase = new Phrase(LEADING, "Photos:", obsfont);
            p.add(phrase);
            getDocument().add(p);
        }

        for (io.github.carlos_emr.carlos.commn.model.Document doc : photos) {
            Image img = null;
            try {
                String location = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR").trim() + doc.getDocfilename();
                logger.info("adding image " + location);
                img = Image.getInstance(location);
            } catch (IOException e) {
                MiscUtils.getLogger().error("error:", e);
                continue;
            }
            img.scaleToFit(getDocument().getPageSize().getWidth() - getDocument().leftMargin() - getDocument().rightMargin(), getDocument().getPageSize().getHeight());

            Chunk chunk = new Chunk(img, getDocument().getPageSize().getWidth() - getDocument().leftMargin() - getDocument().rightMargin(), getDocument().getPageSize().getHeight());

            Paragraph p = new Paragraph();
            p.add(img);
            p.add(new Phrase("Description:" + doc.getDocdesc(), getFont()));
            getDocument().add(p);


        }
    }

    /**
     * Prints e-form diagram attachments (graphical canvas drawings) as images.
     *
     * <p>For each diagram, loads the background image from the e-form image directory,
     * overlays the drawing data using {@link GraphicalCanvasToImage}, renders to a
     * temporary PNG file, and embeds it in the PDF with its subject label.</p>
     *
     * @param diagrams List of EFormValue the e-form diagram records to include
     * @throws DocumentException if PDF document operations fail
     */
    public void printDiagrams(List<EFormValue> diagrams) throws DocumentException {
        writer.setStrictImageSequence(true);

        if (diagrams.size() > 0) {
            Font obsfont = new Font(getBaseFont(), FONTSIZE, Font.UNDERLINE);
            Paragraph p = new Paragraph();
            p.setAlignment(Paragraph.ALIGN_LEFT);
            Phrase phrase = new Phrase(LEADING, "\n\n", getFont());
            p.add(phrase);
            phrase = new Phrase(LEADING, "Diagrams:", obsfont);
            p.add(phrase);
            getDocument().add(p);
        }

        for (EFormValue value : diagrams) {
            //this is a form from our group, and our appt
            String imgPath = CarlosProperties.getInstance().getEformImageDirectory();
            EFormValue imageName = eFormValueDao.findByFormDataIdAndKey(value.getFormDataId(), "image");
            EFormValue drawData = eFormValueDao.findByFormDataIdAndKey(value.getFormDataId(), "DrawData");
            EFormValue subject = eFormValueDao.findByFormDataIdAndKey(value.getFormDataId(), "subject");

            String image = imgPath + File.separator + imageName.getVarValue();
            logger.debug("image for eform is " + image);
            GraphicalCanvasToImage convert = new GraphicalCanvasToImage();
            File tempFile = null;
            try {
                tempFile = File.createTempFile("graphicImg", ".png");
                // try-with-resources so the stream is closed even when convertToImage throws
                // (e.g. SecurityException for a missing image), avoiding a FileOutputStream leak.
                try (FileOutputStream fos = new FileOutputStream(PathValidationUtils.resolveTrustedPath(tempFile))) {
                    convert.convertToImage(image, drawData.getVarValue(), "PNG", fos);
                }
                logger.debug("converted image is");
            } catch (IOException | SecurityException e) {
                // SecurityException is thrown by PathValidationUtils.validateConfiguredFile when the
                // referenced eForm diagram image is missing/invalid. Skip that one diagram (as the
                // legacy FileNotFoundException path did) rather than aborting the whole record PDF.
                logger.error("Error: {}", LogSafe.exceptionTrace(e));
                if (tempFile != null) {
                    tempFile.delete();
                }
                continue;
            }

            Image img = null;
            try {
                logger.info("adding diagram");
                img = Image.getInstance(tempFile.getAbsolutePath());
            } catch (IOException e) {
                logger.error("error: {}", LogSafe.exceptionTrace(e));
                continue;
            }
            img.scaleToFit(getDocument().getPageSize().getWidth() - getDocument().leftMargin() - getDocument().rightMargin(), getDocument().getPageSize().getHeight());
            Paragraph p = new Paragraph();
            p.add(img);
            p.add(new Phrase("Subject:" + subject.getVarValue(), getFont()));
            getDocument().add(p);

            tempFile.deleteOnExit();
        }

    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private String getRefName(Demographic d) {
        String referral = d.getFamilyDoctor();

        if (referral == null || referral.length() == 0)
            return new String();

        int start = referral.indexOf("<rd>");
        int end = referral.indexOf("</rd>");
        String ref = new String();

        if (start >= 0 && end >= 0) {
            String subreferral = referral.substring(start + 4, end);
            if (!"".equalsIgnoreCase(subreferral.trim())) {
                ref = subreferral;

            }
        }
        return ref;
    }

    /**
     * Raised when the requested billing invoice header does not exist.
     *
     * @since 2027-01-01
     */
    public static final class InvoiceNotFoundException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public InvoiceNotFoundException() {
            super("Billing invoice not found");
        }
    }
}

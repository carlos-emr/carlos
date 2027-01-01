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


package io.github.carlos_emr.carlos.casemgmt.print;


import io.github.carlos_emr.carlos.commn.printing.PdfFonts;

import org.apache.commons.lang3.StringUtils;

import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Collection;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.ResourceBundle;

import jakarta.servlet.http.HttpServletRequest;


import io.github.carlos_emr.carlos.commn.printing.FontSettings;
import io.github.carlos_emr.carlos.commn.printing.PdfWriterFactory;
import org.openpdf.text.*;
import org.openpdf.text.pdf.*;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.CustomFilter;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.clinic.ClinicData;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService;
import io.github.carlos_emr.carlos.demographic.data.DemographicRelationship;

/**
 * Generates comprehensive patient E-Chart PDFs for CARLOS EMR.
 *
 * <p>Assembles a multi-section PDF document containing patient demographics, clinical notes,
 * prescriptions, allergies, preventions, ticklers, disease registry entries, appointment history,
 * current/past admissions, and active issues. The output is suitable for printing or inclusion
 * in a concatenated medical record package (see {@link io.github.carlos_emr.carlos.casemgmt.service.CaseManagementPrint}).</p>
 *
 * <p>Implements {@link java.io.Closeable} so callers can use try-with-resources to ensure
 * the underlying PDF {@link Document} is always closed, even if an exception occurs during
 * rendering.</p>
 *
 * <p>Uses OpenPDF ({@code org.openpdf.*}) for all PDF generation, with
 * {@link io.github.carlos_emr.carlos.commn.printing.PdfWriterFactory PdfWriterFactory}-installed
 * page-event handlers ({@link io.github.carlos_emr.carlos.casemgmt.service.PageNumberStamper PageNumberStamper}
 * and {@link io.github.carlos_emr.carlos.casemgmt.service.PromoTextStamper PromoTextStamper})
 * that render promotional text and page numbers in the footer of every page.</p>
 *
 * @see io.github.carlos_emr.carlos.casemgmt.web.EChartPrintController
 * @see io.github.carlos_emr.carlos.casemgmt.service.CaseManagementPrint
 * @since 2011-08-16
 */
public class OscarChartPrinter implements java.io.Closeable {
    private final java.util.function.Supplier<io.github.carlos_emr.carlos.prevention.PreventionDateService> preventionDates;

    /** Line spacing multiplier for paragraph leading calculations. */
    public final int LINESPACING = 1;
    /** Default leading (inter-line spacing in points) for PDF text. */
    public final float LEADING = 12;
    /** Default font size in points for body text. */
    public final float FONTSIZE = 10;
    /** Default number of columns for tabular layouts. */
    public final int NUMCOLS = 2;

    // Keep clinic-defined statuses verbatim. These are the standard codes on the demographic form.
    private static final Map<String, String> PATIENT_STATUSES = Map.of(
            "AC", "Active", "IN", "Inactive", "DE", "Deceased", "MO", "Moved", "FI", "Fired");
    private static final Map<String, String> ROSTER_STATUSES = Map.of(
            "NR", "Not rostered", "RO", "Rostered", "TE", "Terminated", "FS", "Fee for service");

    private final ChartPrintSections sections;
    private Demographic demographic;
    private String signingProvider;

    private PdfWriter writer;

    private HttpServletRequest request;
    private OutputStream os;
    private SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");
    private SimpleDateFormat timeFormatter = new SimpleDateFormat("HH:mm");
    private Document document;
    private BaseFont bf;
    private Font font, boldFont;
    boolean newPage;

    /**
     * Spring collaborators required to render a full patient E-Chart PDF.
     *
     * @param providerDao        ProviderDao used for provider metadata
     * @param demographicCustDao DemographicCustDao used for custom demographic metadata
     * @param demographicDao     DemographicDao used for patient details
     * @param appointmentDao     OscarAppointmentDao used for appointment history
     * @param preventionDao      PreventionDao used for prevention history
     * @param demographicExtDao  DemographicExtDao used for demographic extensions
     * @param ticklerManager     TicklerManager used for tickler listings
     * @param dxresearchDao      DxresearchDAO used for disease registry entries
     * @param issueDao           IssueDAO used for disease registry issue descriptions
     * @param preventionDates    Supplier providing {@code PreventionDateService} when preventions are printed
     * @param cdsTemporalReads   Supplier providing {@code CdsTemporalReadService} when temporal dates are printed
     */
    public record Collaborators(
            ProviderDao providerDao,
            DemographicCustDao demographicCustDao,
            DemographicDao demographicDao,
            OscarAppointmentDao appointmentDao,
            PreventionDao preventionDao,
            DemographicExtDao demographicExtDao,
            TicklerManager ticklerManager,
            DxresearchDAO dxresearchDao,
            IssueDAO issueDao,
            java.util.function.Supplier<io.github.carlos_emr.carlos.prevention.PreventionDateService> preventionDates,
            java.util.function.Supplier<CdsTemporalReadService> cdsTemporalReads) {
    }

    private final ProviderDao providerDao;
    private final DemographicCustDao demographicCustDao;
    private final DemographicDao demographicDao;
    private final OscarAppointmentDao appointmentDao;
    private final PreventionDao preventionDao;
    private final DemographicExtDao demographicExtDao;
    private final TicklerManager ticklerManager;
    private final DxresearchDAO dxresearchDao;
    private final IssueDAO issueDao;


    /**
     * Creates a new chart printer and initialises the PDF document with Letter page size
     * and embedded Unicode fonts.
     *
     * @param request       HttpServletRequest providing session context and patient attributes
     * @param os            OutputStream to which the finished PDF will be written
     * @param collaborators Collaborators injected Spring DAOs, managers, and lazy service suppliers
     * @throws DocumentException if the OpenPDF {@link PdfWriter} cannot be created
     * @throws IOException       if the base font cannot be loaded
     */
    public OscarChartPrinter(HttpServletRequest request, OutputStream os, Collaborators collaborators)
            throws DocumentException, IOException {
        this.request = request;
        this.os = os;
        this.preventionDates = collaborators.preventionDates();
        this.providerDao = collaborators.providerDao();
        this.demographicCustDao = collaborators.demographicCustDao();
        this.demographicDao = collaborators.demographicDao();
        this.appointmentDao = collaborators.appointmentDao();
        this.preventionDao = collaborators.preventionDao();
        this.demographicExtDao = collaborators.demographicExtDao();
        this.ticklerManager = collaborators.ticklerManager();
        this.dxresearchDao = collaborators.dxresearchDao();
        this.issueDao = collaborators.issueDao();

        document = new Document(PageSize.LETTER);
        writer = PdfWriterFactory.newInstanceWithWrappedFooter(document, os, FontSettings.HELVETICA_10PT);
        document.open();
        //Create the font we are going to print to
        bf = PdfFonts.createFont(BaseFont.HELVETICA, BaseFont.CP1252, BaseFont.NOT_EMBEDDED);
        font = new Font(bf, FONTSIZE, Font.NORMAL);
        boldFont = new Font(bf, FONTSIZE, Font.BOLD);
        sections = new ChartPrintSections(document, writer, font, formatter, collaborators.cdsTemporalReads());
    }


    public HttpServletRequest getRequest() {
        return request;
    }

    public OutputStream getOutputStream() {
        return os;
    }

    public void setDemographic(Demographic demographic) {
        this.demographic = demographic;
    }

    public Font getFont() {
        return font;
    }

    public SimpleDateFormat getFormatter() {
        return formatter;
    }

    public Document getDocument() {
        return document;
    }

    public boolean getNewPage() {
        return newPage;
    }

    public void setNewPage(boolean b) {
        this.newPage = b;
    }

    public BaseFont getBaseFont() {
        return bf;
    }

    private Paragraph getParagraph(String value) {
        return PdfFonts.paragraph(value, font);
    }

    /**
     * Closes the PDF document. Delegates to {@link #close()}.
     *
     * @deprecated Use {@link #close()} directly or try-with-resources instead.
     */
    @Deprecated
    public void finish() {
        close();
    }

    /**
     * Closes the underlying PDF {@link Document} and writer.
     * Safe to call multiple times.
     */
    @Override
    public void close() {
        try {
            if (document != null && document.isOpen()) {
                document.close();
            }
        } finally {
            if (writer != null) {
                writer.close();
            }
        }
    }


    /**
     * The name in the title on every page: {@code demoName} of the request, or else, because the eChart print
     * sets none, the name of the patient being printed. A missing part is left out.
     */
    String headerName() {
        Object attribute = request.getAttribute("demoName");
        if (attribute != null && !attribute.toString().isBlank()) {
            return attribute.toString();
        }
        return (Objects.toString(demographic.getFirstName(), "") + " " + Objects.toString(demographic.getLastName(), "")).trim();
    }

    /**
     * Prints the patient header block (name, age, sex, DOB, phone, provider info) and
     * draws a horizontal rule beneath it. Also sets the document-level header phrase
     * for subsequent pages.
     *
     * @throws DocumentException if PDF content cannot be added to the document
     */
    public void printDocHeaderFooter() throws DocumentException {
        String headerTitle = demographic.getFormattedName() + " " + demographic.getAge() + " " + demographic.getSex() + " DOB:" + demographic.getFormattedDob();

        //set up document title and header
        ResourceBundle propResource = ResourceBundle.getBundle("oscarResources");
        String title = propResource.getString("encounter.pdfPrint.title") + " " + headerName() + "\n";
        String gender = propResource.getString("encounter.pdfPrint.gender") + " " + (String) request.getAttribute("demoSex") + "\n";
        String dob = propResource.getString("encounter.pdfPrint.dob") + " " + (String) request.getAttribute("demoDOB") + "\n";
        String age = propResource.getString("encounter.pdfPrint.age") + " " + (String) request.getAttribute("demoAge") + "\n";
        String mrp = propResource.getString("encounter.pdfPrint.mrp") + " " + (String) request.getAttribute("mrp") + "\n";
        String[] info = new String[]{title, gender, dob, age, mrp};

        ClinicData clinicData = new ClinicData();
        clinicData.refreshClinicData();
        String[] clinic = new String[]{clinicData.getClinicName(), clinicData.getClinicAddress(),
                clinicData.getClinicCity() + ", " + clinicData.getClinicProvince(),
                clinicData.getClinicPostal(), clinicData.getClinicPhone()};

        if (newPage) {
            document.newPage();
            newPage = false;
        }

        //Header will be printed at top of every page beginning with p2
        Phrase headerPhrase = PdfFonts.phrase(LEADING, title, font);
        document.addHeader("", headerPhrase.getContent());

        getDocument().add(headerPhrase);
        getDocument().add(new Phrase("\n"));

        Paragraph p = PdfFonts.paragraph("Tel:" + demographic.getPhone(), getFont());
        p.setAlignment(Paragraph.ALIGN_LEFT);
        // getDocument().add(p);

        Paragraph p2 = PdfFonts.paragraph("Date of Visit: ", getFont());
        p2.setAlignment(Paragraph.ALIGN_RIGHT);
        // getDocument().add(p);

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
        cell1.setHorizontalAlignment(Element.ALIGN_LEFT);
        cell2 = new PdfPCell(getParagraph("RFR:"));
        cell2.setHorizontalAlignment(Element.ALIGN_CENTER);
        PdfPCell cell3 = new PdfPCell(getParagraph("Ref:"));
        cell3.setHorizontalAlignment(Element.ALIGN_RIGHT);
        // Let the row carry the rule so it stays below wrapped provider names.
        for (PdfPCell cell : List.of(cell1, cell2, cell3)) {
            cell.setBorder(PdfPCell.BOTTOM);
            cell.setPaddingBottom(4);
            table.addCell(cell);
        }
        getDocument().add(table);
    }


    /**
     * Prints the full patient master record including personal information, contact details,
     * health insurance, care team (physician, nurse, midwife, resident, referral doctor),
     * alerts/notes, and demographic relationships (emergency contacts, substitute decision makers).
     *
     * @throws DocumentException if PDF content cannot be added to the document
     */
    public void printMasterRecord() throws DocumentException {
        if (newPage) {
            document.newPage();
            newPage = false;
        }

        Paragraph p = null;
        Phrase phrase = null;


        p = new Paragraph();
        p.setAlignment(Paragraph.ALIGN_LEFT);
        phrase = PdfFonts.phrase(LEADING, "Patient Information", boldFont);
        PdfFonts.addText(phrase, "\n", phrase.getFont());
        p.add(phrase);
        document.add(p);

        p = new Paragraph();
        phrase = PdfFonts.phrase(LEADING, "", font);
        PdfFonts.addText(phrase, "Title: " + orBlank(demographic.getTitle()) + "\n", phrase.getFont());
        PdfFonts.addText(phrase, "Last Name: " + orBlank(demographic.getLastName()) + "\n", phrase.getFont());
        PdfFonts.addText(phrase, "First Name: " + orBlank(demographic.getFirstName()) + "\n", phrase.getFont());
        PdfFonts.addText(phrase, "Gender: " + orBlank(demographic.getSex()) + "\n", phrase.getFont());
        PdfFonts.addText(phrase, "Date of Birth: " + demographic.getFormattedDob() + "\n", phrase.getFont());
        PdfFonts.addText(phrase, "Official Language: " + orBlank(demographic.getOfficialLanguage()) + "\n", phrase.getFont());
        PdfFonts.addText(phrase, "Spoken Language: " + orBlank(demographic.getSpokenLanguage()) + "\n", phrase.getFont());
        PdfFonts.addText(phrase, "\n", phrase.getFont());
        p.add(phrase);
        document.add(p);

        p = new Paragraph();
        phrase = PdfFonts.phrase(LEADING, "", font);
        String roster = orBlank(demographic.getRosterStatus());
        String status = orBlank(demographic.getPatientStatus());
        PdfFonts.addText(phrase, "Roster Status: " + ROSTER_STATUSES.getOrDefault(roster, roster) + "\n", phrase.getFont());
        if (demographic.getRosterDate() != null) {
            PdfFonts.addText(phrase, "Date Rostered: " + formatter.format(demographic.getRosterDate()) + "\n", phrase.getFont());
        }
        PdfFonts.addText(phrase, "Patient Status: " + PATIENT_STATUSES.getOrDefault(status, status) + "\n", phrase.getFont());
        PdfFonts.addText(phrase, "Chart No (MRN): " + orBlank(demographic.getChartNo()) + "\n", phrase.getFont());
        if (demographic.getDateJoined() != null) {
            PdfFonts.addText(phrase, "Date Joined: " + formatter.format(demographic.getDateJoined()) + "\n", phrase.getFont());
        }
        if (demographic.getEndDate() != null) {
            PdfFonts.addText(phrase, "End Date: " + formatter.format(demographic.getEndDate()) + "\n", phrase.getFont());
        }
        PdfFonts.addText(phrase, "\n", phrase.getFont());
        p.add(phrase);
        document.add(p);

        p = new Paragraph();
        phrase = PdfFonts.phrase(LEADING, "", font);
        PdfFonts.addText(phrase, "Address: " + orBlank(demographic.getAddress()) + "\n", phrase.getFont());
        PdfFonts.addText(phrase, "City: " + orBlank(demographic.getCity()) + "\n", phrase.getFont());
        PdfFonts.addText(phrase, "Province: " + orBlank(demographic.getProvince()) + "\n", phrase.getFont());
        PdfFonts.addText(phrase, "Postal Code: " + orBlank(demographic.getPostal()) + "\n", phrase.getFont());
        PdfFonts.addText(phrase, "Email: " + orBlank(demographic.getEmail()) + "\n", phrase.getFont());
        PdfFonts.addText(phrase, "Phone: " + orBlank(demographic.getPhone()) + "\n", phrase.getFont());

        List<DemographicExt> exts = demographicExtDao.getDemographicExtByDemographicNo(demographic.getDemographicNo());
        String phoneExt = null;
        String cell = null;
        for (DemographicExt ext : exts) {
            if (ext.getKey().equals("wPhoneExt")) {
                phoneExt = ext.getValue();
            }
            if (ext.getKey().equals("demo_cell")) {
                cell = ext.getValue();
            }
        }

        PdfFonts.addText(phrase, "Work Phone: " + orBlank(demographic.getPhone2()), phrase.getFont());
        if (phoneExt != null) {
            PdfFonts.addText(phrase, " ext:" + phoneExt + "\n", phrase.getFont());
        } else {
            PdfFonts.addText(phrase, "\n", phrase.getFont());
        }

        if (cell != null) {
            PdfFonts.addText(phrase, "Cell Phone: " + cell + "\n", phrase.getFont());
        }

        PdfFonts.addText(phrase, "\n", phrase.getFont());
        p.add(phrase);
        document.add(p);

        p = new Paragraph();
        phrase = PdfFonts.phrase(LEADING, "", font);
        PdfFonts.addText(phrase, "Health Insurance #: " + orBlank(demographic.getHin()) + "\n", phrase.getFont());
        PdfFonts.addText(phrase, "HC Type: " + orBlank(demographic.getHcType()) + "\n", phrase.getFont());
        if (demographic.getEffDate() != null) {
            PdfFonts.addText(phrase, "Eff Date: " + formatter.format(demographic.getEffDate()) + "\n", phrase.getFont());
        }
        PdfFonts.addText(phrase, "\n", phrase.getFont());
        p.add(phrase);
        document.add(p);

        DemographicCust demographicCust = demographicCustDao.find(demographic.getDemographicNo());

        p = new Paragraph();
        phrase = PdfFonts.phrase(LEADING, "", font);
        PdfFonts.addText(phrase, "Physician: " + getProviderName(demographic.getProviderNo()) + "\n", phrase.getFont());
        if (demographicCust != null) {
            PdfFonts.addText(phrase, "Nurse: " + getProviderName(demographicCust.getNurse()) + "\n", phrase.getFont());
            PdfFonts.addText(phrase, "Midwife: " + getProviderName(demographicCust.getMidwife()) + "\n", phrase.getFont());
            PdfFonts.addText(phrase, "Resident: " + getProviderName(demographicCust.getResident()) + "\n", phrase.getFont());
        }
        PdfFonts.addText(phrase, "Referral Doctor: " + getReferralDoctor(demographic.getFamilyDoctor()) + "\n", phrase.getFont());
        PdfFonts.addText(phrase, "\n", phrase.getFont());
        p.add(phrase);
        document.add(p);

        p = new Paragraph();
        phrase = PdfFonts.phrase(LEADING, "", font);
        //alerts & notes
        if (demographicCust != null) {
            PdfFonts.addText(phrase, "Alerts: " + orBlank(demographicCust.getAlert()) + "\n", phrase.getFont());
            if (StringUtils.isNotEmpty(demographicCust.getNotes())) {
                PdfFonts.addText(phrase, "Notes: " + io.github.carlos_emr.carlos.commn.model.DemographicCust.patientNotesText(demographicCust.getNotes()) + "\n", phrase.getFont());
            }
        }
        PdfFonts.addText(phrase, "\n", phrase.getFont());
        p.add(phrase);
        document.add(p);


        //relationships
        p = new Paragraph();
        phrase = PdfFonts.phrase(LEADING, "", font);

        DemographicRelationship demoRel = new DemographicRelationship();

        List<Map<String, String>> demoR = demoRel.getDemographicRelationships(String.valueOf(demographic.getDemographicNo()));
        for (int j = 0; j < demoR.size(); j++) {
            Map<String, String> r = demoR.get(j);
            String relationDemographicNo = r.get("demographic_no");
            Demographic relationDemographic = demographicDao.getClientByDemographicNo(Integer.parseInt(relationDemographicNo));
            String relation = r.get("relation");
            String subDecisionMaker = r.get("sub_decision_maker");
            String emergencyContact = r.get("emergency_contact");
            String notes = r.get("notes");

            PdfFonts.addText(phrase, orBlank(relation) + " - " + relatedName(relationDemographic) + " - "
                    + orBlank(subDecisionMaker) + " - " + orBlank(emergencyContact) + " - " + orBlank(notes) + "\n", phrase.getFont());
        }
        PdfFonts.addText(phrase, "\n", phrase.getFont());
        p.add(phrase);
        document.add(p);

    }

    /** Preserve the relative's usual last/first name and alias without printing missing name parts. */
    private static String relatedName(Demographic relative) {
        String last = orBlank(relative.getLastName());
        String first = orBlank(relative.getFirstName());
        String name = last;
        if (!first.isEmpty()) {
            name += (name.isEmpty() ? "" : ", ") + first;
        }
        String alias = relative.getAlias();
        if (alias != null && !alias.isEmpty()) {
            name += (name.isEmpty() ? "" : " ") + "(" + alias + ")";
        }
        return name;
    }

    /** A record value as printed: empty when the field is empty, never the word "null". */
    private static String orBlank(Object value) {
        return Objects.toString(value, "");
    }

    /**
     * Extracts the referral doctor name from the XML-encoded family doctor field.
     *
     * @param field String the XML-encoded family doctor field content
     * @return String the referral doctor name, or empty string if not available
     */
    private String getReferralDoctor(String field) {
        if (field != null && field.length() > 0) {
            return SxmlMisc.getXmlContent(field, "rd");
        }
        return "";
    }

    /**
     * Looks up the formatted display name for a provider by provider number.
     *
     * @param providerNo String the provider number to look up
     * @return String the provider's formatted name, or empty string if not found or {@code null}
     */
    private String getProviderName(String providerNo) {
        if (providerNo == null || providerNo.length() == 0) {
            return "";
        }
        Provider p = providerDao.getProvider(providerNo);
        if (p != null) {
            return p.getFormattedName();
        }
        return "";
    }


    /**
     * Prints the patient's appointment history as a 6-column table (date, from, to, reason,
     * provider, notes) sorted by appointment date.
     *
     * @throws DocumentException if PDF content cannot be added to the document
     */
    public void printAppointmentHistory() throws DocumentException {
        List<Appointment> appts = appointmentDao.getAppointmentHistory(demographic.getDemographicNo());
        if (appts.isEmpty()) {
            return;
        }
        if (newPage) {
            document.newPage();
            newPage = false;
        }

        PdfPTable table = new PdfPTable(new float[]{16, 9, 9, 22, 19, 25});
        table.setWidthPercentage(100f);
        table.getDefaultCell().setBorder(PdfPCell.BOTTOM);
        for (String column : new String[]{"Date", "From", "To", "Reason", "Provider", "Notes"}) {
            table.addCell(PdfFonts.phrase(column, boldFont));
        }
        table.setHeaderRows(1);

        for (Appointment appt : appts) {
            table.addCell(generalCellForApptHistory(formatter.format(appt.getAppointmentDate())));
            table.addCell(generalCellForApptHistory(timeFormatter.format(appt.getStartTime())));
            table.addCell(generalCellForApptHistory(timeFormatter.format(appt.getEndTime())));
            table.addCell(generalCellForApptHistory(appt.getReason()));
            table.addCell(generalCellForApptHistory(getProviderName(appt.getProviderNo())));
            table.addCell(generalCellForApptHistory(appt.getNotes()));
        }

        getDocument().add(table);
    }


    /**
     * Prints a single Cumulative Patient Profile (CPP) section with an underlined heading
     * followed by its associated clinical notes in compact format.
     *
     * @param heading String the section heading (e.g. "Social History", "Medical History")
     * @param notes Collection&lt;CaseManagementNote&gt; the clinical notes for this CPP section
     * @throws DocumentException if PDF content cannot be added to the document
     */
    public void printCPPItem(String heading, Collection<CaseManagementNote> notes) throws DocumentException {
        if (notes.isEmpty()) {
            return;
        }
        sectionHeading(heading);
        this.printNotes(notes, true);
        // No text object is open here: the former cb.endText() made OpenPDF throw "unbalanced
        // begin/end text operators", cutting the chart off after the first CPP section (#5046).
    }


    /**
     * Prints clinical encounter notes to the PDF.
     *
     * @param notes   Collection&lt;CaseManagementNote&gt; the notes to print
     * @param compact boolean if {@code true}, prints date:note on one line; if {@code false},
     *                prints "Impression/Plan: (date)" as a heading followed by the note body
     * @throws DocumentException if PDF content cannot be added to the document
     */
    public void printNotes(Collection<CaseManagementNote> notes, boolean compact) throws DocumentException {

        CaseManagementNote note;
        Font obsfont = new Font(bf, FONTSIZE, Font.UNDERLINE);
        Paragraph p;
        Phrase phrase;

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
            phrase = PdfFonts.phrase(LEADING, "", font);

            Date observationDate = note.getObservation_date();
            String dateLabel = observationDate == null ? "Unknown date" : formatter.format(observationDate);
            if (compact) {
                PdfFonts.addText(phrase, dateLabel + ":", phrase.getFont());
            } else {
                PdfFonts.addText(phrase, "Impression/Plan: (" + dateLabel + ")\n", obsfont);
            }
            if (compact) {
                PdfFonts.addText(phrase, note.getNote() + "\n", phrase.getFont());
            } else {
                PdfFonts.addText(phrase, note.getNote() + "\n\n", phrase.getFont());
            }
            p.add(phrase);
            document.add(p);
        }
    }

    /**
     * Adds a blank line to the document for visual spacing between sections.
     *
     * @throws DocumentException if PDF content cannot be added to the document
     */
    public void printBlankLine() throws DocumentException {
        Paragraph p = new Paragraph();
        p.add(new Phrase("\n"));
        document.add(p);

    }

    /**
     * Creates a borderless, left-aligned table cell for appointment history table rows.
     *
     * @param text String the cell text content
     * @return PdfPCell a configured borderless cell
     */
    private PdfPCell generalCellForApptHistory(String text) {
        Paragraph p = PdfFonts.paragraph(text, getFont());
        p.setAlignment(Paragraph.ALIGN_LEFT);
        PdfPCell cell1 = new PdfPCell(p);
        cell1.setBorder(PdfPCell.NO_BORDER);
        cell1.setHorizontalAlignment(Element.ALIGN_LEFT);
        return cell1;

    }


    private void sectionHeading(String title) throws DocumentException {
        if (newPage) {
            document.newPage();
            newPage = false;
        }
        sections.heading(title, Element.ALIGN_LEFT);
    }

    /** Print only the active allergies in the DAO's severity order. */
    public void printAllergies(List<Allergy> allergies) throws DocumentException {
        boolean first = true;
        for (Allergy allergy : allergies) {
            if (allergy.getArchived()) {
                continue;
            }
            if (first) {
                sectionHeading("Allergies");
                first = false;
            }
            Paragraph entry = PdfFonts.paragraph(StringUtils.defaultIfBlank(allergy.getDescription(), "Unknown"), boldFont);
            if (StringUtils.isNotBlank(allergy.getReaction())) {
                PdfFonts.addText(entry, "\nReaction: " + allergy.getReaction(), font);
            }
            if (StringUtils.isNotBlank(allergy.getSeverityOfReaction())) {
                PdfFonts.addText(entry, "\nSeverity: " + allergy.getSeverityOfReactionDesc(), font);
            }
            document.add(entry);
        }
    }

    /**
     * Prints current (non-archived) prescriptions for the patient.
     *
     * @param demoNo String the patient's demographic number
     * @throws DocumentException if PDF content cannot be added to the document
     */
    public void printRx(String demoNo) throws DocumentException {
        printRx(demoNo, null);
    }

    /**
     * Prints current (non-archived) prescriptions for the patient, with optional CPP notes.
     *
     * @param demoNo String the patient's demographic number; if {@code null}, method returns immediately
     * @param cpp    List&lt;CaseManagementNote&gt; optional CPP "Other Meds" notes (unused in current implementation)
     * @throws DocumentException if PDF content cannot be added to the document
     */
    public void printRx(String demoNo, List<CaseManagementNote> cpp) throws DocumentException {
        if (demoNo != null) {
            sections.currentMedications(demoNo, newPage, Element.ALIGN_LEFT);
            newPage = false;
        }
    }

    /**
     * Prints the patient's prevention (immunization) history. Skips the section
     * entirely if no non-deleted preventions exist for the patient.
     *
     * @throws DocumentException if PDF content cannot be added to the document
     */
    public void printPreventions() throws DocumentException {
        List<Prevention> preventions = preventionDao.findNotDeletedByDemographicId(demographic.getDemographicNo());

        if (preventions.isEmpty()) {
            return;
        }
        sectionHeading("Preventions");
        for (Prevention prevention : preventions) {
            String date = preventionDates.get().displayDate(prevention, formatter);
            String status = ChartPrintSections.preventionStatus(prevention);
            document.add(getParagraph(prevention.getPreventionType() + " " + date + " (" + status + ")"));
        }
    }

    /**
     * Prints the patient's ticklers including provider, assignee, service date,
     * priority, status, and message. Skips the section if no ticklers exist.
     *
     * @param loggedInInfo LoggedInInfo the current provider's session info for authorization
     * @throws DocumentException if PDF content cannot be added to the document
     */
    public void printTicklers(LoggedInInfo loggedInInfo) throws DocumentException {
        CustomFilter filter = new CustomFilter();
        filter.setDemographicNo(String.valueOf(demographic.getDemographicNo()));
        List<Tickler> ticklers = ticklerManager.getTicklers(loggedInInfo, filter);

        if (ticklers.size() == 0) {
            return;
        }

        sectionHeading("Ticklers");

        for (Tickler tickler : ticklers) {
            String providerName = getProviderName(tickler.getCreator());
            String assigneeName = getProviderName(tickler.getTaskAssignedTo());
            String serviceDate = tickler.getServiceDateWeb();
            String priority = tickler.getPriority() == null ? "Unknown" : tickler.getPriority().toString();
            String status = tickler.getStatus() == null ? "Unknown" : tickler.getStatusDesc(Locale.ENGLISH);
            String message = tickler.getMessage();


            Paragraph p = new Paragraph();
            Phrase phrase = PdfFonts.phrase(LEADING, "", getFont());
            PdfFonts.addText(phrase, "Provider: " + providerName + "\n", phrase.getFont());
            PdfFonts.addText(phrase, "Assignee: " + assigneeName + "\n", phrase.getFont());
            PdfFonts.addText(phrase, "Service Date: " + serviceDate + "\n", phrase.getFont());
            PdfFonts.addText(phrase, "Priority: " + priority + "\n", phrase.getFont());
            PdfFonts.addText(phrase, "Status: " + status + "\n", phrase.getFont());
            PdfFonts.addText(phrase, "Message: " + message + "\n\n", phrase.getFont());

            p.add(phrase);
            getDocument().add(p);
        }

    }

    /**
     * Prints the patient's disease registry entries (diagnosis research items) with
     * start date, issue description, and status. Skips if no entries exist.
     *
     * @throws DocumentException if PDF content cannot be added to the document
     */
    public void printDiseaseRegistry() throws DocumentException {
        SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");

        List<Dxresearch> dxs = dxresearchDao.getDxResearchItemsByPatient(demographic.getDemographicNo());

        if (dxs.size() == 0) {
            return;
        }
        sectionHeading("Disease Registry");

        for (Dxresearch dx : dxs) {
            String codingSystem = dx.getCodingSystem();
            String code = dx.getDxresearchCode();
            Date startDate = dx.getStartDate();
            String status = switch (dx.getStatus()) {
                case 'A' -> "Active";
                case 'C' -> "Resolved";
                case 'D' -> "Deleted";
                case null -> "Unknown";
                default -> dx.getStatus().toString();
            };

            Issue issue = issueDao.findIssueByTypeAndCode(codingSystem, code);


            Paragraph p = new Paragraph();
            Phrase phrase = PdfFonts.phrase(LEADING, "", getFont());
            PdfFonts.addText(phrase, "Start Date: " + formatter.format(startDate) + "\n", phrase.getFont());
            if (issue != null) {
                PdfFonts.addText(phrase, "Issue: " + issue.getDescription() + "\n", phrase.getFont());
            } else {
                PdfFonts.addText(phrase, "Issue: <Unknown>" + "\n", phrase.getFont());
            }
            PdfFonts.addText(phrase, "Status: " + status + "\n\n", phrase.getFont());

            p.add(phrase);
            getDocument().add(p);
        }

    }

    /**
     * Prints the patient's current case management issues with their descriptions.
     *
     * @throws DocumentException if PDF content cannot be added to the document
     */
    public void printCurrentIssues(List<CaseManagementIssue> issues) throws DocumentException {
        if (issues.isEmpty()) {
            return;
        }
        sectionHeading("Current Issues");

        for (CaseManagementIssue issue : issues) {
            String description = issue.getIssue().getDescription();

            Paragraph p = new Paragraph();
            Phrase phrase = PdfFonts.phrase(LEADING, "", getFont());
            PdfFonts.addText(phrase, description + "\n\n", phrase.getFont());

            p.add(phrase);
            getDocument().add(p);
        }

    }


}

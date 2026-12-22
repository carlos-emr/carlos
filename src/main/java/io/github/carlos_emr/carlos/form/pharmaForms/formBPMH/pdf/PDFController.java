/**
 * Copyright (c) 2015-2019. The Pharmacists Clinic, Faculty of Pharmaceutical Sciences, University of British Columbia. All Rights Reserved.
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
 * The Pharmacists Clinic
 * Faculty of Pharmaceutical Sciences
 * University of British Columbia
 * Vancouver, British Columbia, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.pdf;

import java.io.File;
import java.nio.file.Files;
import java.io.FileOutputStream;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.commn.printing.PdfFonts;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import org.apache.commons.lang3.StringUtils;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhDrug;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhForm2Bean;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.openpdf.text.DocumentException;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.ColumnText;
import org.openpdf.text.pdf.PdfContentByte;
import org.openpdf.text.pdf.AcroFields;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.PdfStamper;

/*
FIELD_TYPE_CHECKBOX 	2
FIELD_TYPE_COMBO 	6
FIELD_TYPE_LIST 	5
FIELD_TYPE_NONE 	0
FIELD_TYPE_PUSHBUTTON 	1
FIELD_TYPE_RADIOBUTTON 	3
FIELD_TYPE_SIGNATURE 	7
FIELD_TYPE_TEXT 	4

American Typewriter — 2.12
Baskerville — 2.51
Georgia — 2.27
Hoefler Text — 2.44
Palatino — 2.30
Times New Roman — 2.60
Arial — 2.31
Gill Sans — 2.51
Gill Sans 300 — 2.58
Helvetica Neue — 2.26
Lucida Grande — 2.07
Tahoma — 2.30
Trebuchet MS — 2.22
Verdana — 1.98
Courier New — 1.60
 */

/**
 * Controller for generating Best Possible Medication History (BPMH) PDF documents
 * using AcroForm field filling.
 *
 * <p>This class reads AcroForm smart-tag field names from a PDF template, matches them
 * to getter methods on a provided data POJO (via reflection), and fills the PDF fields
 * with the corresponding values. It supports:
 * <ul>
 *   <li>Flat property access (e.g., {@code firstName})</li>
 *   <li>Nested property access (e.g., {@code demographic.phoneNumber})</li>
 *   <li>Indexed list access (e.g., {@code getMedications#0.drugName})</li>
 *   <li>Auto-print via embedded PDF JavaScript</li>
 *   <li>Form flattening to produce a read-only output PDF</li>
 * </ul>
 *
 * <p>Uses OpenPDF's {@link PdfStamper} for AcroForm field manipulation and
 * {@link PdfReader} for template loading. The {@link FileOutputStream} for the
 * stamper output is wrapped in a try-catch to ensure cleanup on constructor failure.
 *
 * <p>Originally created November 2014 for UBC Pharmacy Clinic and McMaster
 * Department of Family Medicine.
 *
 * @see io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean
 * @since 2014-11 (UBC Pharmacy Clinic)
 */
public class PDFController {
    private static final String DRUG_FIELDS_PREFIX = "drugs#";
    private static final String LEGACY_DRUG_FIELDS_PREFIX = "drug#";
    private static final int TEMPLATE_MEDICATION_ROWS = 17;

    private static final Logger _Logger = MiscUtils.getLogger();
    private final String STRING_FILTER = "[^a-zA-Z0-9_' '!.!#]";

    private static String[] ALLOWED_BEAN_PACKAGES = new String[]{"io.github.carlos_emr.carlos.commn.model",
            "io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean"};

    private static final String DATE_FORMAT = "MM-dd-yyyy";
    /** Serializes getter discovery; private so no other code can hold it. */
    private static final Object GETTER_DISCOVERY_LOCK = new Object();

    private PdfReader pdfreader;
    private int numberOfPages;
    private int certificationLevel;
    private PdfStamper stamper;
    private String outputPath;
    private File filePath;
    private String fileName;
    private Map<String, Method> methodMap;
    private Object data;
    private boolean continueInstructions;

    /** Keep long BPMH instructions readable on referenced continuation pages, without shrinking text. */
    public void setContinueInstructions(boolean continueInstructions) {
        this.continueInstructions = continueInstructions;
    }

    /** Default constructor. Call {@link #setFilePath(File)} and {@link #_init()} before use. */
    public PDFController() {
    }

    /**
     * Constructs a controller and initializes the PDF reader from the given template file.
     *
     * @param filePath File the PDF template file to read AcroForm fields from
     */
    public PDFController(File filePath) {
        if (setFilePath(filePath)) {
            _init();
        }

    }

    /**
     * Constructs a controller and initializes the PDF reader from the given template path.
     *
     * @param filePath String the absolute path to the PDF template file
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    public PDFController(String filePath) {
        if (setFilePath(new File(filePath))) {
            _init();
        }
    }

    /** Initializes the PdfReader from the current file path and extracts PDF metadata. */
    public void _init() {
        setReader(null);
        setPdfMetaData();
    }

    public int getNumberOfPages() {
        return numberOfPages;
    }

    public int getCertificationLevel() {
        return certificationLevel;
    }

    public String getOutputPath() {
        return outputPath;
    }

    public void setOutputPath(String outputPath) {
        this.outputPath = outputPath;
    }

    public PdfReader getReader() {
        return this.pdfreader;
    }

    private void setReader(PdfReader reader) {

        try {
            if (reader == null) {
                this.pdfreader = new PdfReader(filePath.getAbsolutePath());
            } else {
                this.pdfreader = reader;
            }
        } catch (IOException e) {
            _Logger.log(Level.FATAL, "Unable to read BPMH PDF template{}", LogSafe.exceptionTrace(e));
        }

    }

    private boolean setFilePath(File file) {

        File validatedFile = PathValidationUtils.resolveTrustedPath(file);
        if (validatedFile.exists()) {
            this.filePath = validatedFile;
            return Boolean.TRUE;
        }

        _Logger.log(Level.FATAL, "BPMH PDF template file was not found.");

        return Boolean.FALSE;
    }

    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    public boolean setFilePath(String filePath) {
        return setFilePath(new File(filePath));
    }

    public String getFilePathString() {
        if (getFilePath() == null) {
            return "";
        }
        return getFilePath().getAbsolutePath();
    }

    public File getFilePath() {
        return this.filePath;
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public PdfStamper getStamper() {
        return stamper;
    }

    private void setStamper(PdfStamper stamper) {
        this.stamper = stamper;
    }

    public Map<String, Method> getMethodMap() {
        return methodMap;
    }

    private void setMethodMap(Map<String, Method> methodMap) {
        this.methodMap = methodMap;
    }

    public Object getDataObject() {
        return data;
    }

    public void setDataObject(Object data) {
        this.data = data;
        digestData(data);
    }

    private void setPdfMetaData() {
        numberOfPages = getReader().getNumberOfPages();
        certificationLevel = getReader().getCertificationLevel();
        _Logger.debug("BPMH PDF metadata: pageCount={}, certificationLevel={}",
                LogSafe.sanitizeObject(numberOfPages), LogSafe.sanitizeObject(certificationLevel));
    }


    /**
     * Read the smart tags off of a pdf document and use them to
     * extract the property values from a POJO Object.
     * <p>
     * Assuming that the pdf input path has been preset.
     */
    private void addDataToPDF() {
        AcroFields fields = getStamper().getAcroFields();
        Set<String> continuedFields = new HashSet<>();
        ContinuationPlan plan = prepareInstructionNotes(fields, continuedFields);
        if (continueInstructions && data instanceof BpmhForm2Bean
                && fields.getFieldType("otcReviewed") != AcroFields.FIELD_TYPE_CHECKBOX) {
            throw new IllegalStateException("BPMH template is missing the OTC review checkbox");
        }
        for (String key : fields.getAllFields().keySet()) {
            String canonical = canonicalDrugKey(key.replaceAll(STRING_FILTER, ""));
            int fieldType = fields.getFieldType(key);
            _Logger.debug("Filling BPMH PDF field type={}", LogSafe.sanitizeObject(fieldType));
            try {
                if ("otcReviewed".equals(key) && data instanceof BpmhForm2Bean form) {
                    if (!fillOtcReview(fields, key, form.isConfirm())) {
                        throw new IllegalStateException("BPMH OTC review checkbox could not be filled");
                    }
                    continue;
                }
                String value = fieldValue(canonical, continuedFields, plan);
                if (fieldType == AcroFields.FIELD_TYPE_TEXT && value != null && value.codePoints().anyMatch(cp -> cp > 127)) {
                    fields.setFieldProperty(key, "textfont", PdfFonts.formFieldFont(BaseFont.HELVETICA), null);
                }
                if (!fields.setField(key, value)
                        && continueInstructions && fieldType == AcroFields.FIELD_TYPE_TEXT) {
                    throw new IllegalStateException("BPMH PDF text field could not be filled");
                }
            } catch (IOException | DocumentException e) {
                _Logger.log(Level.FATAL, "Unable to fill BPMH PDF field{}", LogSafe.exceptionTrace(e));
                if (continueInstructions) throw new IllegalStateException("BPMH PDF field could not be filled", e);
            }
        }
        appendInstructionNotes(plan);
    }

    /** OpenPDF can report success even when flattening a checkbox with no drawing for its value. */
    private static boolean fillOtcReview(AcroFields fields, String key, boolean reviewed)
            throws IOException, DocumentException {
        if (!reviewed) return fields.setField(key, "Off");
        var item = fields.getFieldItem(key);
        PdfName checked = null;
        for (int i = 0; i < item.size(); i++) {
            var appearance = item.getWidget(i).getAsDict(PdfName.AP);
            var states = appearance == null ? null : appearance.getAsDict(PdfName.N);
            if (states == null || states.contains(PdfName.Off) && states.getAsStream(PdfName.Off) == null) return false;
            // Off may be implicit. Each copy of the checkbox must agree on one drawable on state.
            var onStates = states.getKeys().stream().filter(state -> !PdfName.Off.equals(state)).toList();
            if (onStates.size() != 1) return false;
            var on = onStates.getFirst();
            if (states.getAsStream(on) == null || checked != null && !checked.equals(on)) return false;
            checked = on;
        }
        return checked != null && fields.setField(key, PdfName.decodeName(checked.toString()));
    }

    private String fieldValue(String key, Set<String> continuedFields, ContinuationPlan plan) {
        if (plan.sectionNotes().containsKey(key)) return sectionContinuationMarker(key);
        if (continuedFields.contains(key)) {
            if (key.endsWith(".how") && data instanceof BpmhForm2Bean form) {
                var drug = form.getDrugs().get(instructionNumber(key) - 1);
                if (drug.getRecordedMinimumOnly() != null || drug.getRecordedMaximumOnly() != null) {
                    return "Directions unconfirmed. See #" + instructionNumber(key);
                }
            }
            return (key.endsWith(".instruction") ? "See instructions #" : "See #") + instructionNumber(key);
        }
        String displayKey = key.startsWith(DRUG_FIELDS_PREFIX) && key.endsWith(".how") ? key + "ForPrint" : key;
        String value = invokeValue(displayKey);
        return continueInstructions && key.startsWith(DRUG_FIELDS_PREFIX) ? stripTrailingLineBreaks(value) : value;
    }

    private record ContinuationPlan(Map<String, BpmhDrug> drugNotes, Map<String, String> sectionNotes) {}

    /** A single line fits the template safely; wrapped text or non-Latin glyphs continue cleanly. */
    private ContinuationPlan prepareInstructionNotes(AcroFields fields, Set<String> continuedFields) {
        Map<String, BpmhDrug> notes = new LinkedHashMap<>();
        Map<String, String> sectionNotes = new LinkedHashMap<>();
        if (!continueInstructions || !(data instanceof BpmhForm2Bean form)) {
            return new ContinuationPlan(notes, sectionNotes);
        }
        // A form field's appearance turns subsetting off on its font, so it gets a face reserved
        // for form fields; the shared clinical font would then embed whole in every later PDF.
        BaseFont font;
        try {
            font = PdfFonts.formFieldFont(BaseFont.HELVETICA);
        } catch (IOException | DocumentException error) {
            throw new IllegalStateException("BPMH form field font could not be loaded", error);
        }
        String fullName = form.getDemographic() == null ? null : form.getDemographic().getFullName();
        checkSectionField(fields, font, "demographic.fullName", fullName, false, sectionNotes);
        checkSectionField(fields, font, "familyDrName", form.getFamilyDrName(), false, sectionNotes);
        checkSectionField(fields, font, "provider.formattedName",
                form.getProvider() == null ? null : form.getProvider().getFormattedName(), false, sectionNotes);
        checkSectionField(fields, font, "allergiesString", form.getAllergiesString(), false, sectionNotes);
        checkSectionField(fields, font, "note", form.getNote(), true, sectionNotes);
        if (form.getDrugs() == null) {
            return new ContinuationPlan(notes, sectionNotes);
        }
        for (int i = 0; i < form.getDrugs().size(); i++) {
            BpmhDrug drug = form.getDrugs().get(i);
            if (drug == null) throw new IllegalStateException("BPMH medication list contains an empty row");
            String prefix = "drugs#" + i + ".";
            String key = prefix + "instruction";
            int previousSize = continuedFields.size();
            boolean templateRow = i < TEMPLATE_MEDICATION_ROWS;
            checkField(fields, font, prefix + "what", drug.getWhat(), continuedFields, templateRow);
            checkField(fields, font, prefix + "how", drug.getHowForPrint(), continuedFields, templateRow);
            checkField(fields, font, prefix + "why", drug.getWhy(), continuedFields, templateRow);
            checkField(fields, font, key, drug.getInstruction(), continuedFields, templateRow);
            if (StringUtils.isNotBlank(drug.getPatientReportedUse()) || StringUtils.isNotBlank(drug.getReportedMedication())) {
                if (templateRow) continuedFields.add(key);
                notes.put(key, drug);
            }
            if (continuedFields.size() > previousSize) {
                notes.put(key, drug);
            }
        }
        return new ContinuationPlan(notes, sectionNotes);
    }

    private static void checkSectionField(AcroFields fields, BaseFont font, String key, String value,
            boolean multiline, Map<String, String> sectionNotes) {
        if (StringUtils.isBlank(value)) {
            return;
        }
        float[] position = fields.getFieldPositions(key);
        if (position == null) {
            return;
        }
        float fontSize = 8.0f;
        fields.setFieldProperty(key, "textfont", font, null);
        fields.setFieldProperty(key, "textsize", fontSize, null);
        boolean unsupportedGlyph = !value.codePoints()
                .allMatch(cp -> cp == '\n' || cp == '\r' || cp == '\t' || font.charExists(cp));
        boolean overflows = multiline
                ? overflowsFieldBox(font, fontSize, position, value)
                : (value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0
                        || font.getWidthPoint(value, fontSize) > position[3] - position[1] - 4);
        if (unsupportedGlyph || overflows) {
            sectionNotes.put(key, value);
        }
    }

    private static boolean overflowsFieldBox(BaseFont font, float fontSize, float[] position, String value) {
        ColumnText simulation = new ColumnText(null);
        Paragraph paragraph = new Paragraph(value, new Font(font, fontSize));
        paragraph.setLeading(fontSize * 1.25f);
        simulation.addElement(paragraph);
        simulation.setSimpleColumn(position[1] + 2, position[2] + 2, position[3] - 2, position[4] - 2);
        try {
            return ColumnText.hasMoreText(simulation.go(true));
        } catch (DocumentException error) {
            return true;
        }
    }

    private static String sectionContinuationMarker(String key) {
        if ("allergiesString".equals(key)) return "See allergies (continued)";
        if ("note".equals(key)) return "See notes (continued)";
        if ("familyDrName".equals(key) || "provider.formattedName".equals(key)) return "See provider notes";
        return "See patient details (continued)";
    }

    private static String sectionContinuationHeading(String key) {
        if ("allergiesString".equals(key)) return "Allergies:\n";
        if ("note".equals(key)) return "Notes:\n";
        if ("familyDrName".equals(key)) return "Family physician:\n";
        if ("provider.formattedName".equals(key)) return "Provider:\n";
        return "Patient name:\n";
    }

    private static void checkField(AcroFields fields, BaseFont font, String key, String value,
            Set<String> continuedFields, boolean templateRow) {
        String templateKey = resolveTemplateFieldKey(fields, key);
        float[] position = templateKey == null ? null : fields.getFieldPositions(templateKey);
        if (position == null) {
            if (templateRow) throw new IllegalStateException("BPMH PDF template is missing a medication field");
            continuedFields.add(key);
            return;
        }
        fields.setFieldProperty(templateKey, "textfont", font, null);
        fields.setFieldProperty(templateKey, "textsize", 7.2f, null);
        String trimmed = value == null ? null : stripTrailingLineBreaks(value);
        if (trimmed != null && (trimmed.indexOf('\n') >= 0 || trimmed.indexOf('\r') >= 0
                || !trimmed.codePoints().allMatch(font::charExists)
                || font.getWidthPoint(trimmed, 7.2f) > position[3] - position[1] - 4)) {
            continuedFields.add(key);
        }
    }

    private static String canonicalDrugKey(String cleanKey) {
        return cleanKey.startsWith(LEGACY_DRUG_FIELDS_PREFIX) ? DRUG_FIELDS_PREFIX + cleanKey.substring(LEGACY_DRUG_FIELDS_PREFIX.length()) : cleanKey;
    }

    private static String resolveTemplateFieldKey(AcroFields fields, String canonicalKey) {
        if (fields.getFieldPositions(canonicalKey) != null) {
            return canonicalKey;
        }
        String singular = LEGACY_DRUG_FIELDS_PREFIX + canonicalKey.substring(DRUG_FIELDS_PREFIX.length());
        return fields.getFieldPositions(singular) != null ? singular : null;
    }

    private static String stripTrailingLineBreaks(String text) {
        int end = text.length();
        while (end > 0 && (text.charAt(end - 1) == '\n' || text.charAt(end - 1) == '\r')) {
            end--;
        }
        return end == text.length() ? text : text.substring(0, end);
    }

    private static int instructionNumber(String key) {
        return Integer.parseInt(key.substring("drugs#".length(), key.indexOf('.'))) + 1;
    }

    static void ensureContinuationMadeProgress(int status, int linesWritten) {
        if (ColumnText.hasMoreText(status) && linesWritten == 0) {
            throw new IllegalStateException("BPMH continuation page could not fit medication text");
        }
    }

    /** ColumnText paginates complete paragraphs at 10pt; no shrinking or clipped field appearances. */
    private void appendInstructionNotes(ContinuationPlan plan) {
        if (plan.drugNotes().isEmpty() && plan.sectionNotes().isEmpty()) return;
        Font body = PdfFonts.getFont(BaseFont.HELVETICA, 10);
        Font heading = PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 12);
        ColumnText column = new ColumnText(null);
        for (Map.Entry<String, String> entry : plan.sectionNotes().entrySet()) {
            Paragraph paragraph = new Paragraph();
            paragraph.setLeading(14);
            paragraph.setSpacingAfter(12);
            PdfFonts.addText(paragraph, sectionContinuationHeading(entry.getKey()), heading);
            PdfFonts.addText(paragraph, entry.getValue(), body);
            column.addElement(paragraph);
        }
        for (Map.Entry<String, BpmhDrug> entry : plan.drugNotes().entrySet()) {
            BpmhDrug drug = entry.getValue();
            Paragraph paragraph = new Paragraph();
            paragraph.setLeading(14);
            paragraph.setSpacingAfter(12);
            PdfFonts.addText(paragraph, "Instruction #" + instructionNumber(entry.getKey()) + ": " + drug.getWhat() + "\n", heading);
            if (StringUtils.isNotBlank(drug.getReportedMedication())) {
                PdfFonts.addText(paragraph, "Patient-reported medicine\n", body);
            } else {
                PdfFonts.addText(paragraph, "Recorded directions: "
                        + StringUtils.defaultIfBlank(drug.getHowForPrint(), "Unavailable") + "\n", body);
            }
            if (StringUtils.isNotBlank(drug.getPatientReportedUse())) {
                PdfFonts.addText(paragraph, "Patient-reported use: " + drug.getPatientReportedUse() + "\n", body);
            }
            if (StringUtils.isNotBlank(drug.getWhy())) {
                PdfFonts.addText(paragraph, "Reason: " + drug.getWhy() + "\n", body);
            }
            if (StringUtils.isNotBlank(drug.getInstruction())) PdfFonts.addText(paragraph, drug.getInstruction(), body);
            column.addElement(paragraph);
        }
        String patientName = continuationPatientName();
        int page = getReader().getNumberOfPages();
        int firstContinuation = page + 1;
        try {
            int status;
            do {
                getStamper().insertPage(++page, PageSize.LETTER);
                PdfContentByte canvas = getStamper().getOverContent(page);
                Phrase title = new Phrase();
                PdfFonts.addText(title, "BPMH medication instruction notes (continued)", heading);
                ColumnText.showTextAligned(canvas, 0, title, 36, 756, 0);
                float bodyTop = 741;
                if (patientName != null) {
                    ColumnText header = new ColumnText(canvas);
                    Paragraph patient = new Paragraph();
                    patient.setLeading(13);
                    PdfFonts.addText(patient, "Patient: " + patientName, body);
                    header.addElement(patient);
                    header.setSimpleColumn(36, 680, 576, 752);
                    header.go();
                    bodyTop = Math.min(726, header.getYLine() - 10);
                }
                column.setCanvas(canvas);
                column.setSimpleColumn(36, 36, 576, bodyTop);
                status = column.go();
                ensureContinuationMadeProgress(status, column.getLinesWritten());
            } while (ColumnText.hasMoreText(status));
            Phrase notice = new Phrase();
            PdfFonts.addText(notice, "Page 1 of " + page + ". Medication notes continue on page " + firstContinuation + ".",
                    PdfFonts.getFont(BaseFont.HELVETICA_BOLD, 8));
            ColumnText.showTextAligned(getStamper().getOverContent(1), org.openpdf.text.Element.ALIGN_RIGHT, notice, 576, 24, 0);
        } catch (DocumentException error) {
            throw new IllegalStateException("BPMH instruction continuation could not be rendered", error);
        }
    }

    /**
     * The patient's name, as page 1 shows it, so a loose continuation page can be matched to its
     * form. The internal record number is never printed on this patient and pharmacy hand-out.
     *
     * @return the formatted name, or null when the form carries no patient name
     */
    private String continuationPatientName() {
        Demographic patient = data instanceof BpmhForm2Bean bean ? bean.getDemographic() : null;
        if (patient == null || StringUtils.isAllBlank(patient.getLastName(), patient.getFirstName())) {
            return null;
        }
        String dateOfBirth = patient.getFormattedDob();
        return patient.getFormattedName() + (StringUtils.isBlank(dateOfBirth) ? "" : "  |  DOB " + dateOfBirth);
    }

    public void writeDataToPDF(Object data, String[] pages) {
        writeDataToPDF(null, null, data, pages, "");
    }

    /**
     * Write data from an object to a PDF with matching smart tags.
     * PDF should be preset with instantiation of this class.
     * <p>
     * This method assumes that pdf path and output path info
     * has been set on instantiation.
     * <p>
     * See test class with same name for example.
     *
     * @param fileId : An id, such as demographic number, to identify the file.
     */
    public void writeDataToPDF(Object data, String[] pages, String fileId) {

        if (getFilePath() == null) {
            _Logger.error("Set PDF file path first. [setFilePath()]");
            return;
        }

        if (getOutputPath() == null) {
            _Logger.error("Set output path first. [setOutputPath()]");
            return;
        }

        writeDataToPDF(null, null, data, pages, fileId);
    }

    /**
     * Writes data from an object to a PDF with matching smart tags.
     * PDF should be preset with instantiation of this class.
     * <p>
     * See test class with same name for example.
     *
     * @param outPath : outPut path for completed PDF.
     * @param pdfPath : the absolute path to an editable pdf template.
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path derived from trusted configuration/constant/DB value, not user-controllable input
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path derived from trusted configuration/constant/DB value, not user-controllable input")
    public void writeDataToPDF(String pdfPath, String outPath, Object data, String[] pages, String fileId) {

        if (pages.length <= 0) {
            _Logger.error("No page numbers provided.");
            return;
        }
        if (data == null) {
            _Logger.error("No data object provided.");
            return;
        } else {
            setDataObject(data);
        }

        if ((pdfPath != null) && (!pdfPath.isEmpty())) {
            setFilePath(pdfPath);
            _init();
        }

        if ((outPath != null) && (!outPath.isEmpty())) {
            setOutputPath(outPath);
        }

        if (getReader() != null) {

            getReader().selectPages(arrayToString(pages, ","));
            File outputFile = null;
            boolean completed = false;
            try {
                File outputDir = PathValidationUtils.resolveConfiguredDirectory(getOutputPath(), "BPMH output path");
                String suffix = PathValidationUtils.validateGeneratedFileName("_" + getFilePath().getName());
                String prefix = PathValidationUtils.validateGeneratedFileName(fileId + "_bpmh_");
                outputFile = Files.createTempFile(outputDir.toPath(), prefix, suffix).toFile();
                setOutputPath(outputFile.getAbsolutePath());
                setFileName(outputFile.getName());

                try (FileOutputStream stream = new FileOutputStream(outputFile);
                     PdfStamper stamper = new PdfStamper(getReader(), stream)) {
                    setStamper(stamper);
                    addDataToPDF();
                    stamper.getWriter().addJavaScript("this.print({bUI: true, bSilent: true, bShrinkToFit:true});", false);
                    stamper.getWriter().addJavaScript("this.closeDoc(true);");
                    stamper.setFreeTextFlattening(true);
                    stamper.setFormFlattening(true);
                }
                completed = true;
            } catch (IOException | DocumentException error) {
                _Logger.log(Level.FATAL, "Unable to generate BPMH PDF{}", LogSafe.exceptionTrace(error));
                if (continueInstructions) throw new IllegalStateException("BPMH PDF could not be generated", error);
            } finally {
                if (!completed && outputFile != null) {
                    try {
                        Files.deleteIfExists(outputFile.toPath());
                    } catch (IOException ignored) {
                        _Logger.warn("Unable to delete incomplete BPMH PDF output file");
                    }
                }
                if (this.pdfreader != null) {
                    this.pdfreader.close();
                }
            }
        } else {
            if (continueInstructions) throw new IllegalStateException("BPMH PDF template could not be loaded");
            _Logger.warn("Unable to load BPMH PDF template.");
        }

    }

    /**
     * Extracts getter methods from the data object via reflection and stores them
     * in the method map for later AcroForm field value resolution.
     *
     * @param data Object the POJO containing form field values
     */
    private void digestData(Object data) {

        Map<String, Method> getterMethods = getGetterMethods(data);
        setMethodMap(getterMethods);

    }

    /**
     * For pulling methods out of generic objects.
     * This method will recurse through JPA entity beans returned by a method.
     * The following methods could be pulled out and put into their own
     * utility class.
     * <p>
     * Credit: http://www.java2s.com/Code/Java/Reflection/GetsthegettersofapojoasamapofStringaskeyandMethodasvalue.htm
     */
    public static Map<String, Method> getGetterMethods(Object data) {
        HashMap<String, Method> methods = new HashMap<String, Method>();

        // A private lock, not the class monitor a public static synchronized method would use:
        // any code can synchronize on PDFController.class and stall every caller (CERT LCK00-J).
        // Discovery stays serialized exactly as before.
        try {
            synchronized (GETTER_DISCOVERY_LOCK) {
                fillGetterMethods(data, methods);
            }
        } catch (IllegalArgumentException e) {
            _Logger.fatal("Unable to discover BPMH PDF getters{}", LogSafe.exceptionTrace(e));
        } catch (IllegalAccessException e) {
            _Logger.fatal("Unable to discover BPMH PDF getters{}", LogSafe.exceptionTrace(e));
        } catch (InvocationTargetException e) {
            _Logger.fatal("Unable to discover BPMH PDF getters{}", LogSafe.exceptionTrace(e));
        }

        return methods;
    }

    /**
     * Convenience overload that starts recursive getter extraction with an empty prefix.
     */
    // Called only from getGetterMethods, under GETTER_DISCOVERY_LOCK.
    private static void fillGetterMethods(Object data, Map<String, Method> baseMap)
            throws IllegalArgumentException, IllegalAccessException, InvocationTargetException {
        fillGetterMethods(data, baseMap, "");
    }

    /**
     * Recursively extracts getter methods from a data object and its nested beans.
     * For nested objects in allowed packages, recurses with the parent method name as prefix.
     * For List-type returns, iterates elements and recurses with indexed notation (e.g., getItems#0).
     *
     * @param data Object the POJO to extract getters from
     * @param baseMap Map to populate with method-name-to-Method mappings
     * @param prepend String the prefix for nested property paths
     */
    // Called only through getGetterMethods, under GETTER_DISCOVERY_LOCK.
    private static void fillGetterMethods(Object data, Map<String, Method> baseMap, String prepend)
            throws IllegalArgumentException, IllegalAccessException, InvocationTargetException {

        // The inherited getters too: the texts of a medication are in the class that BpmhDrug extends.
        Method[] methods = data.getClass().getMethods();
        Method method;
        int modifiers;
        String methodName;
        Class<?> returnType;
        Package packageType;
        Object subObject = null;
        List<?> genericList = null;

        for (int i = 0; i < methods.length; i++) {

            method = methods[i];
            modifiers = method.getModifiers();
            returnType = method.getReturnType();
            packageType = returnType.getPackage();

            _Logger.debug("Package Type: " + packageType);
            _Logger.debug("Return Type: " + returnType.getName());

            if (!Modifier.isStatic(modifiers) &&
                    method.getDeclaringClass() != Object.class &&
                    method.getParameterTypes().length == 0 &&
                    returnType != null &&
                    Modifier.isPublic(modifiers)) {

                methodName = method.getName();

                if (returnType.getName().equals("java.util.List")) {
                    _Logger.debug("Found a List: " + returnType.getName());

                    genericList = (List<?>) method.invoke(data);

                    if (genericList != null) {

                        for (int j = 0; genericList.size() > j; j++) {

                            subObject = genericList.get(j);

                            if (subObject != null) {
                                fillGetterMethods(subObject, baseMap, methodName + "#" + j);
                            }
                        }
                    }
                }


                if (isPackageAllowed(packageType)) {

                    subObject = method.invoke(data);

                    if (subObject != null) {
                        fillGetterMethods(subObject, baseMap, methodName);
                    }

                } else {
                    _Logger.debug("Package " + packageType + " is forbidden.");
                }

                if (!prepend.isEmpty()) {

                    if (prepend.startsWith("is")) {

                        prepend = toProperty("is".length(), prepend) + ".";

                    } else if (prepend.startsWith("get")) {

                        prepend = toProperty("get".length(), prepend) + ".";

                    }

                }

                if (methodName.startsWith("is")) {

                    baseMap.put(prepend + toProperty("is".length(), methodName), method);

                } else if (methodName.startsWith("get")) {

                    baseMap.put(prepend + toProperty("get".length(), methodName), method);

                }
            }

        }

    }

    /**
     * Invokes a getter method by name against the current data object and returns the
     * result as a String. Supports dot-notation for nested properties
     * (e.g., {@code demographic.phoneNumber}) up to two levels deep.
     *
     * @param methodName String the property name matching an AcroForm field tag
     * @return String the value from the data object, or empty string if not found
     */
    public String invokeValue(String methodName) {
        String value = "";

        if (getMethodMap() != null && getDataObject() != null) {
            value = castToString(invokeValue(methodName, getMethodMap(), getDataObject()));
        }

        return value;
    }

    /**
     * Invokes a getter method from the provided method map against the given data object.
     *
     * <p>Supports dot-notation for nested property access and hash-notation for indexed
     * list access (e.g., {@code getMedications#2.drugName}).
     *
     * @param methodName String the property name (supports dot and hash notation)
     * @param methodMap Map mapping property names to their getter Methods
     * @param data Object the root data object to invoke methods against
     * @return Object the invoked value, or {@code null} on error or if not found
     */
    protected static Object invokeValue(String methodName, Map<String, Method> methodMap, Object data) {

        Object value = null;
        String[] methodParts = null;
        Object objectOne = null;
        Method method = null;
        String methodOne = "";
        int index = -1;

        if (!methodMap.containsKey(methodName)) {
            _Logger.debug("BPMH PDF getter was not found.");
            return value;
        } else {
            method = methodMap.get(methodName);
        }

        if (methodName.contains(".")) {
            methodParts = methodName.split("\\.");
            methodOne = methodParts[0];
        }

        if (methodOne.contains("#")) {
            methodParts = methodOne.split("#");
            methodOne = methodParts[0];
            index = stringToInt(methodParts[1]);
        }

        try {

            if (methodMap.containsKey(methodOne)) {
                objectOne = methodMap.get(methodOne).invoke(data);
            }

            if (objectOne != null) {
                _Logger.debug("Reading nested BPMH PDF field at listIndex={}", LogSafe.sanitizeObject(index));

                if (objectOne instanceof java.util.List && index > -1) {
                    _Logger.debug("Reading BPMH PDF list field");
                    value = method.invoke(((java.util.List<?>) objectOne).get(index));
                } else {
                    _Logger.debug("Reading nested BPMH PDF field");
                    value = method.invoke(objectOne);
                }

            } else {
                _Logger.debug("Reading BPMH PDF field");
                value = method.invoke(data);
            }

        } catch (IllegalArgumentException e) {
            _Logger.fatal("Unable to read BPMH PDF field{}", LogSafe.exceptionTrace(e));
        } catch (IllegalAccessException e) {
            _Logger.fatal("Unable to read BPMH PDF field{}", LogSafe.exceptionTrace(e));
        } catch (InvocationTargetException e) {
            _Logger.fatal("Unable to read BPMH PDF field{}", LogSafe.exceptionTrace(e));
        }

        if (value == null) {
            _Logger.warn("BPMH PDF field value was not available.");
        }

        return value;
    }

    /**
     * Casts supported object types to their String representation.
     * Handles {@link String}, {@link Date} (formatted as MM-dd-yyyy), and {@link Integer}.
     * Returns empty string for {@code null} or unsupported types.
     *
     * @param object Object the value to convert
     * @return String the string representation, or empty string if unsupported
     */
    private static final String castToString(final Object object) {
        String string = "";

        if (object instanceof java.lang.String) {

            string = (String) object;

        } else if (object instanceof java.util.Date) {

            string = dateToString((java.util.Date) object, new SimpleDateFormat(DATE_FORMAT));

        } else if (object instanceof java.lang.Integer) {

            string = intToString((java.lang.Integer) object);

        }

        return string;
    }

    /**
     * Converts a POJO getter/setter method name to its camelCase property name
     * by stripping the prefix and lowercasing the first character.
     *
     * @param start int the length of the prefix to strip ("get"=3, "is"=2)
     * @param methodName String the full method name (e.g., "getFirstName")
     * @return String the camelCase property name (e.g., "firstName")
     */
    private static String toProperty(int start, String methodName) {

        char[] property = new char[methodName.length() - start];
        methodName.getChars(start, methodName.length(), property, 0);
        int firstLetter = property[0];
        property[0] = (char) (firstLetter < 91 ? firstLetter + 32 : firstLetter);

        return new String(property);

    }

    /**
     * Joins a String array into a single delimited String.
     *
     * @param array String[] the array of strings to join
     * @param delimiter String the delimiter to insert between elements
     * @return String the joined result
     */
    private static final String arrayToString(final String[] array, final String delimiter) {

        StringBuilder stringBuilder = new StringBuilder();

        for (int i = 0; array.length > i; i++) {
            stringBuilder.append(array[i]);
            if (i < array.length - 1) {
                stringBuilder.append(delimiter);
            }
        }

        _Logger.info("BPMH PDF requested pageCount={}", LogSafe.sanitizeObject(array.length));

        return stringBuilder.toString();
    }

    private static final int stringToInt(final String integer) {
        int out = -1;
        if ((integer != null) && (!integer.isEmpty())) {
            String filteredInteger = integer.replaceAll("[^0-9]", "");
            try {
                out = Integer.parseInt(filteredInteger);
            } catch (NumberFormatException e) {
                _Logger.log(Level.FATAL, "Invalid BPMH PDF field index{}", LogSafe.exceptionTrace(e));
            }
        }
        return out;
    }

    private static final String intToString(final Integer integer) {
        String number = "";

        if (integer != null) {
            number = String.valueOf(integer);
            number = number.replaceAll("[^0-9]", "");
        }

        return number;
    }

    private static final String dateToString(final Date date, final SimpleDateFormat format) {
        String formattedDate = "";

        if (date != null) {
            formattedDate = format.format(date);
        }
        return formattedDate;
    }

    /**
     * Checks whether a return type's package is in the allowed list for recursive
     * getter extraction. Only beans in {@link #ALLOWED_BEAN_PACKAGES} are recursed into,
     * preventing reflection into arbitrary JDK or third-party classes.
     *
     * @param packageType Package the return type's package to check
     * @return Boolean TRUE if the package is allowed for recursion
     */
    private static final Boolean isPackageAllowed(final Package packageType) {

        Boolean allowed = Boolean.FALSE;
        String beanPackage = "";

        if (packageType == null) {
            return allowed;
        }

        for (int i = 0; i < ALLOWED_BEAN_PACKAGES.length; i++) {
            beanPackage = ALLOWED_BEAN_PACKAGES[i];
            if (packageType.equals(Package.getPackage(beanPackage))) {
                _Logger.debug("Package Type " + packageType + " is allowed.");
                allowed = Boolean.TRUE;
            }
        }

        return allowed;
    }

}

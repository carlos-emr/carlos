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

package io.github.carlos_emr.carlos.form.pageUtil;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.sql.SQLException;
import java.util.*;
import java.util.regex.Pattern;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.form.structured.controller.SpecializedForms;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import io.github.carlos_emr.carlos.form.structured.specialized.ObservationForms;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.demographic.data.DemographicData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.CppTextLoader;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.EctFindMeasurementTypeUtil;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

/*
 * @Author: Ivy Chan
 * @Company: iConcept Technologes Inc.
 * @Created on: October 31, 2004
 */
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public final class FrmSetupForm2Action extends ActionSupport {
    private transient HttpServletRequest request = ServletActionContext.getRequest();
    private transient HttpServletResponse response = ServletActionContext.getResponse();


    private String _dateFormat = "yyyy-MM-dd";
    private transient SecurityInfoManager securityInfoManager;
    private transient EncounterFormDao encounterFormDao;
    private final transient CdsTemporalReadService medicationDates;

    public FrmSetupForm2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class), SpringUtils.getBean(EncounterFormDao.class),
                SpringUtils.getBean(CdsTemporalReadService.class));
    }

    FrmSetupForm2Action(SecurityInfoManager securityInfoManager, EncounterFormDao encounterFormDao,
            CdsTemporalReadService medicationDates) {
        this.securityInfoManager = securityInfoManager;
        this.encounterFormDao = encounterFormDao;
        this.medicationDates = medicationDates;
    }
    
    // Pattern to validate form names - only alphanumeric characters and underscores allowed
    private static final Pattern VALID_FORM_NAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_]+$");
    private static final String VT_FORM = "VTForm";

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    // FindSecBugs HRS_REQUEST_PARAMETER_TO_HTTP_HEADER: formName reaches the redirect Location header, but only after isAllowedSetupFormName() has matched it against VALID_FORM_NAME_PATTERN (^[a-zA-Z0-9_]+$) and returned 400 otherwise, so CR/LF can never reach the header.
    @SuppressFBWarnings(value = {"IMPROPER_UNICODE", "PATH_TRAVERSAL_IN", "UNVALIDATED_REDIRECT", "HRS_REQUEST_PARAMETER_TO_HTTP_HEADER"}, justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision; and path validated for directory containment via PathValidationUtils before use. UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL. HRS_REQUEST_PARAMETER_TO_HTTP_HEADER: formName is allowlisted against ^[a-zA-Z0-9_]+$ before the redirect, so it cannot carry CR/LF")
    public String execute() throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        final String demo;
        final String formId;
        try {
            demo = EncounterPatientContext.requireDemographicNo(request);
            formId = requireFormId(request);
        } catch (IllegalArgumentException invalidContext) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid form patient or record");
            return NONE;
        }
        PatientRecordAccess.require(securityInfoManager(), loggedInInfo, demo, "_demographic", "w");
        if (!securityInfoManager().hasPrivilege(loggedInInfo, "_form", "r", demo)) {
            throw new SecurityException("missing required sec object (_form)");
        }

        /**
         * To create a new form which can write to measurement, you need to ...
         * Create a xml file with all the measurement types named <formName>.xml (check form/VTForm.xml as an example)
         * Create a new jsp file named <formName>.jsp (check form/formVT.jsp)
         * Create a new table named form<formName> which include the name of all the input elements in the <formName>.jsp
         * Add the form description to encounterForm table of the database
         **/
        //System.gc();
        MiscUtils.getLogger().debug("SetupFormAction is called");
        this.setValue("formId", formId);
        String formName = request.getParameter("formName");
        
        // Validate formName before using it as a file stem, redirect target, or table suffix.
        if (formName == null || !isAllowedSetupFormName(formName)) {
            MiscUtils.getLogger().warn("Invalid form name attempted");
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid form name");
            return NONE;
        }

        return render(loggedInInfo, demo, formId, formName, null);
    }

    /**
     * Shows a refused save again: the form as {@link #execute()} renders it, with the values the
     * clinician typed in place of the stored ones and the refusal reasons (the {@code actionErrors}
     * request attribute the page lists). {@link FrmForm2Action} calls it after its own patient,
     * privilege and form-name checks, in the same request, before anything is written (issue #4674).
     *
     * @param trustedFormName a registered SetupForm name the caller already validated
     * @param formId          the record the form was opened from ({@code 0} for a new form)
     * @param demo            the patient, already checked by the caller
     * @param submitted       typed values keyed as the page names its fields ({@code WTValue}, ...)
     * @return {@link #NONE}: the page is forwarded to directly
     * @throws Exception as {@link #execute()} does
     */
    String redisplay(String trustedFormName, String formId, String demo, Map<String, String> submitted)
            throws Exception {
        this.setValue("formId", formId);
        return render(LoggedInInfo.getLoggedInInfoFromSession(request), demo, formId, trustedFormName, submitted);
    }

    String redisplayWorksheet(ObservationForms.Edit edit) throws IOException, ServletException {
        var binding = edit.binding();
        return render(LoggedInInfo.getLoggedInInfoFromSession(request), Integer.toString(binding.patient()),
                Integer.toString(binding.source()), VT_FORM, null, edit);
    }

    private String render(LoggedInInfo loggedInInfo, String demo, String formId, String formName,
                          Map<String, String> submitted) throws Exception {
        return render(loggedInInfo, demo, formId, formName, submitted, null);
    }

    private String render(LoggedInInfo loggedInInfo, String demo, String formId, String formName,
                          Map<String, String> submitted, ObservationForms.Edit retry) throws IOException, ServletException {
        // An existing record must belong to the explicit patient before any clinical prefill.
        Properties currentRec;
        try {
            currentRec = loadFormRecord(formName, formId, demo);
        } catch (IllegalArgumentException foreignRecord) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid form patient or record");
            return NONE;
        } catch (SQLException lookupFailure) {
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Unable to read form record");
            return NONE;
        }
        Demographic patient = new DemographicData().getDemographic(loggedInInfo, demo);
        if (patient == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid form patient or record");
            return NONE;
        }
        SpecializedForms.Binding worksheet = retry == null ? null : retry.binding();
        if (worksheet == null && VT_FORM.equals(formName)) {
            try {
                worksheet = SpecializedForms.select(request, loggedInInfo, ObservationForms.VIEW,
                        Integer.parseInt(demo), Integer.parseInt(formId), "open").orElse(null);
            } catch (RehabSubmission.Stale _) {
                response.sendError(HttpServletResponse.SC_CONFLICT, "Reopen the form from the chart.");
                return NONE;
            }
        }
        request.setAttribute("formPatient", patient);
        request.setAttribute("formDemographicNo", demo);
        String ongoingConcerns = "";
        if (VT_FORM.equals(formName)) {
            if (securityInfoManager().hasPrivilege(loggedInInfo, "_demographic", "r", demo)
                    && securityInfoManager().hasPrivilege(loggedInInfo, "_eChart", "r", demo)
                    && securityInfoManager().hasPrivilege(loggedInInfo, "_casemgmt.notes", "r", demo)) {
                ongoingConcerns = new CppTextLoader(SpringUtils.getBean(CaseManagementManager.class), securityInfoManager())
                        .load(request, loggedInInfo, demo, CaseManagementManager.IssueType.CONCERNS);
            } else {
                // Form-only access remains useful, but missing chart rights must not look like
                // an empty clinical history. Do not query clinical notes in this branch.
                ongoingConcerns = "Unavailable (chart access required)";
            }
        }
        
        String today = UtilDateUtilities.DateToString(new Date(), _dateFormat);
        String visitCod = UtilDateUtilities.DateToString(new Date(), "yyyy-MM-dd");

        var fluShot = getFluShotHistory(demo);
        List<String> drugLists = getDrugList(loggedInInfo, demo, fluShot.billingDate());
        List allergyList = getDrugAllegyList(loggedInInfo, demo);

        request.setAttribute("today", today);
        //specifically for VT Form
        if (VT_FORM.equals(formName) && fluShot.unavailable()) {
            // Keep this request-only warning separate from prescriptions and editable answers.
            request.setAttribute("fluShotHistoryWarning", LocaleUtils.getMessage(request, "form.vt.fluShotHistoryUnavailable"));
        }
        request.setAttribute("drugs", drugLists);
        request.setAttribute("allergies", allergyList);
        request.setAttribute("ongoingConcerns", ongoingConcerns.isEmpty() ? "None" : ongoingConcerns);
        if (currentRec != null) {
            this.setValue("visitCod", currentRec.getProperty("visitCod", ""));
            this.setValue("diagnosisVT", currentRec.getProperty("Diagnosis", ""));
            this.setValue("subjective", currentRec.getProperty("Subjective", ""));
            this.setValue("objective", currentRec.getProperty("Objective", ""));
            this.setValue("assessment", currentRec.getProperty("Assessment", ""));
            this.setValue("plan", currentRec.getProperty("Plan", ""));
        } else {
            this.setValue("visitCod", visitCod);
        }

        try {
            MiscUtils.getLogger().debug("formId=" + formId + "opening " + formName + ".xml");
            // Validate the form XML file path to prevent path traversal
            String formDirPath = request.getSession().getServletContext().getRealPath("/form/");
            if (formDirPath == null) {
                throw new IOException("Cannot resolve form directory path — exploded WAR deployment required");
            }
            File formDir = new File(formDirPath);
            File validatedForm = PathValidationUtils.validatePath(formName + ".xml", formDir);
            try (InputStream is = new FileInputStream(validatedForm)) {
            Vector measurementTypes = EctFindMeasurementTypeUtil.checkMeasurmentTypes(is, formName); // deepcode ignore java/XXE: XXE protection applied internally via XmlUtils.createSecureJaxbSource()
            if (worksheet != null) ObservationForms.verifyMeasurements(measurementTypes);
            EctMeasurementTypesBean mt;

            for (int i = 0; i < measurementTypes.size(); i++) {
                mt = (EctMeasurementTypesBean) measurementTypes.elementAt(i);
                request.setAttribute(mt.getType(), mt.getType());
                request.setAttribute(mt.getType() + "Display", mt.getTypeDisplayName());
                request.setAttribute(mt.getType() + "Desc", mt.getTypeDesc());
                request.setAttribute(mt.getType() + "MeasuringInstrc", mt.getMeasuringInstrc());

                addLastData(mt, demo);
                request.setAttribute(mt.getType() + "LastData", mt.getLastData() == null ? "" : mt.getLastData());
                request.setAttribute(mt.getType() + "LDDate", mt.getLastDateEntered() == null ? "" : mt.getLastDateEntered());

                if (currentRec != null) {
                    this.setValue(mt.getType() + "Value", currentRec.getProperty(mt.getType() + "Value", ""));
                    this.setValue(mt.getType() + "Date", currentRec.getProperty(mt.getType() + "Date", ""));
                    this.setValue(mt.getType() + "Comments", currentRec.getProperty(mt.getType() + "Comments", ""));
                    request.setAttribute(mt.getType() + "Date", currentRec.getProperty(mt.getType() + "Date", ""));
                    request.setAttribute(mt.getType() + "Comments", currentRec.getProperty(mt.getType() + "Comments", ""));
                } else {
                    // Set default values for new form entries
                    String initialDate = VT_FORM.equals(formName)
                            && ("iEx".equals(mt.getType()) || "WHR".equals(mt.getType())) ? "" : today;
                    this.setValue(mt.getType() + "Value", "");
                    this.setValue(mt.getType() + "Date", initialDate);
                    request.setAttribute(mt.getType() + "Date", initialDate);
                    request.setAttribute(mt.getType() + "Comments", "");
                }

            }
            } // end try-with-resources (InputStream is)
        }
		/*
		catch (SQLException e) {
		    MiscUtils.getLogger().error("Error", e);
		}
		/*catch (Exception e) {
		    MiscUtils.getLogger().error("Error", e);
		} */ catch (IOException e) {
            if (worksheet != null) {
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                        "The measurement definition is unavailable or incomplete. Reopen the form after repair.");
                return NONE;
            }
            MiscUtils.getLogger().debug("IO error.");
            MiscUtils.getLogger().debug("Error, file " + formName + ".xml not found.");
            MiscUtils.getLogger().debug("This file must be placed at www/form");
            MiscUtils.getLogger().error("Error", e);
        }
        if (worksheet != null) {
            boolean readOnly = "1".equals(request.getParameter("view"))
                    || !securityInfoManager().hasPrivilege(loggedInInfo, "_form", "w", demo);
            var opening = ObservationForms.open(request, worksheet, patient, retry, readOnly);
            var page = worksheet.project(opening, request.getLocale(), "form/SubmitForm", opening.fingerprint());
            request.setAttribute("nativePage", page);
            request.getRequestDispatcher(SpecializedForms.VIEW).forward(request, response);
            return NONE;
        }
        if (submitted != null) {
            // A refused save shows what was typed, not the stored record. The page restores every
            // formValues entry into its field; Date and Comments are also read as request attributes.
            for (Map.Entry<String, String> field : submitted.entrySet()) {
                values.put(field.getKey(), field.getValue());
                if (field.getKey().endsWith("Date") || field.getKey().endsWith("Comments")) {
                    request.setAttribute(field.getKey(), field.getValue());
                }
            }
        }
        // Keep patient identity and clinical prefill in this request, never in the shared session.
        request.setAttribute("formValues", values);
        request.getRequestDispatcher("/WEB-INF/jsp/form/form" + formName + ".jsp").forward(request, response);
        return NONE;
    }

    private List<String> getDrugList(LoggedInInfo loggedInInfo, String demographicNo, String fluShot) {
        List<String> drugs = new LinkedList<>();

        if (fluShot != null) drugs.add(fluShot + "     Flu Shot");

        RxPatientData.Patient p = RxPatientData.getPatient(loggedInInfo, Integer.parseInt(demographicNo));
        RxPrescriptionData.Prescription[] prescribedDrugs = p.getPrescribedDrugsUnique();
        if (prescribedDrugs.length == 0 && fluShot == null) drugs = null;
        for (int i = 0; i < prescribedDrugs.length; i++) {
            drugs.add(medicationLine(prescribedDrugs[i]));
        }

        return drugs;
    }

    String medicationLine(RxPrescriptionData.Prescription medication) {
        if (medication.getCdsCurrentness() == null)
            return (medication.getRxDate() == null ? "" : medication.getRxDate().toString())
                    + "    " + medication.getRxDisplay();
        String date = medicationDates.medicationStart(medication.getDrugId(), medication.getRxDate(),
                medication.getStartDateUnknown()).display();
        return date + "    " + RxPrescriptionData.getFullOutLine(medication.getSpecial());
    }

    private List getDrugAllegyList(LoggedInInfo loggedInInfo, String demographicNo) {
        List allergyLst = new LinkedList();

        RxPatientData.Patient p = RxPatientData.getPatient(loggedInInfo, Integer.parseInt(demographicNo));
        Allergy[] allergies = p.getActiveAllergies();
        if (allergies.length == 0) allergyLst = null;
        for (int i = 0; i < allergies.length; i++) {
            Allergy allergy = allergies[i];
            allergyLst.add(allergies[i].getEntryDate() + " " + allergy.getDescription() + " " + Allergy.getTypeDesc(allergy.getTypeCode()));
        }

        return allergyLst;
    }

    /**
     * A matching bill with no date has an empty display date and still shows the Flu Shot line.
     * A null display date means no line. Only a failed lookup requires a warning.
     */
    private record FluShotHistory(String billingDate, boolean unavailable) {}

    private FluShotHistory getFluShotHistory(String demoNo) {
        try {
            BillingDao dao = SpringUtils.getBean(BillingDao.class);
            List<Object[]> billings = dao.findBillings(ConversionUtils.fromIntString(demoNo),
                Arrays.asList(new String[]{"G590A", "G591A"}));
            if (billings.isEmpty()) {
                return new FluShotHistory(null, false);
            }
            Object[] container = billings.get(0);
            Billing billing = (Billing) container[0];
            return new FluShotHistory(ConversionUtils.toDateString(billing.getBillingDate()), false);
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error retrieving flu shot billing date for demographic " + demoNo, e);
            return new FluShotHistory(null, true);
        }
    }

    /** Both legacy form-ID spellings must identify the same record, or a new form (0). */
    static String requireFormId(HttpServletRequest request) {
        String formId = null;
        for (String name : new String[]{"formId", "value(formId)"}) {
            String[] submitted = request.getParameterValues(name);
            if (submitted == null) continue;
            for (String value : submitted) {
                if (value == null || !value.matches("[0-9]{1,10}")) {
                    throw new IllegalArgumentException("Invalid form record");
                }
                String candidate = Integer.toString(Integer.parseInt(value));
                if (formId != null && !formId.equals(candidate)) {
                    throw new IllegalArgumentException("Conflicting form records");
                }
                formId = candidate;
            }
        }
        return formId == null ? "0" : formId;
    }

    /** Called only after the form suffix is checked against the registered SetupForm table. */
    static Properties loadFormRecord(String trustedFormName, String formId, String demographicNo) throws SQLException {
        if ("0".equals(formId)) return null;
        Properties props = new Properties();
        Map<String, String> row;
        try {
            row = SpringUtils.getBean(EncounterFormDao.class)
                    .findPatientRecord("form" + trustedFormName, Integer.parseInt(formId), Integer.parseInt(demographicNo));
        } catch (jakarta.persistence.PersistenceException | org.springframework.dao.DataAccessException
                 | org.springframework.transaction.TransactionException failure) {
            // Both SetupForm and the save action preserve their controlled pre-prefill 500 response.
            throw new SQLException("Unable to read form record", failure);
        }
        if (row == null) throw new IllegalArgumentException("Invalid form patient or record");
        for (var column : row.entrySet()) {
            boolean retainedVtField = VT_FORM.equals(trustedFormName) && Set.of(
                    "iExValue", "iExDate", "iExComments", "WHRValue", "WHRDate", "WHRComments").contains(column.getKey());
            String value = retainedVtField ? column.getValue() : org.apache.commons.lang3.StringUtils.trimToEmpty(column.getValue());
            if (value != null) props.setProperty(column.getKey(), value);
        }

        return props;
    }

    private void addLastData(EctMeasurementTypesBean mt, String demo) {
        MeasurementDao dao = SpringUtils.getBean(MeasurementDao.class);
        List<Measurement> measurements = dao.findByIdTypeAndInstruction(Integer.parseInt(demo), mt.getType(), mt.getMeasuringInstrc());
        if (!measurements.isEmpty()) {
            Measurement measurement = measurements.iterator().next();
            mt.setLastData(measurement.getDataField());
            mt.setLastDateEntered(UtilDateUtilities.DateToString(measurement.getCreateDate(), "yyyy-MM-dd"));
        }
    }
    private Map values = new HashMap();

    public void setValue(String key, Object value) {
        values.put(key, value);
    }

    public Object getValue(String key) {
        return values.get(key);
    }
    
    /**
     * Validates that a form name contains only safe characters to prevent path traversal attacks.
     * Only allows alphanumeric characters and underscores.
     * 
     * @param formName The form name to validate
     * @return true if the form name is valid, false otherwise
     */
    private boolean isValidFormName(String formName) {
        if (formName == null || formName.isEmpty()) {
            return false;
        }
        
        // Check for path traversal attempts
        if (formName.contains("..") || formName.contains("/") || formName.contains("\\")) {
            return false;
        }
        
        // Only allow alphanumeric characters and underscores
        return VALID_FORM_NAME_PATTERN.matcher(formName).matches();
    }

    private boolean isAllowedSetupFormName(String formName) {
        return validateSetupFormName(formName) != null;
    }

    private String validateSetupFormName(String formName) {
        if (!isValidFormName(formName)) {
            return null;
        }

        String expectedTable = "form" + formName;
        List<EncounterForm> configuredForms = encounterFormDao().findByFormTable(expectedTable);
        for (EncounterForm configuredForm : configuredForms) {
            String formValue = configuredForm.getFormValue();
            if (isSetupFormEndpoint(formValue) && containsFormNameParameter(formValue, formName)) {
                return formName;
            }
        }
        return null;
    }

    private boolean isSetupFormEndpoint(String formValue) {
        if (formValue == null) {
            return false;
        }

        int index = formValue.indexOf("SetupForm");
        while (index >= 0) {
            boolean hasRoutePrefix = index == 0 || formValue.charAt(index - 1) == '/';
            int next = index + "SetupForm".length();
            if (formValue.startsWith(".do", next)) next += 3;
            boolean hasRouteSuffix = next == formValue.length()
                    || formValue.charAt(next) == '?'
                    || formValue.charAt(next) == '&'
                    || formValue.charAt(next) == '#';
            if (hasRoutePrefix && hasRouteSuffix) {
                return true;
            }
            index = formValue.indexOf("SetupForm", next);
        }
        return false;
    }

    private SecurityInfoManager securityInfoManager() {
        if (securityInfoManager == null) {
            securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
        }
        return securityInfoManager;
    }

    private EncounterFormDao encounterFormDao() {
        if (encounterFormDao == null) {
            encounterFormDao = SpringUtils.getBean(EncounterFormDao.class);
        }
        return encounterFormDao;
    }

    private boolean containsFormNameParameter(String formValue, String formName) {
        String marker = "formName=" + formName;
        int index = formValue.indexOf(marker);
        if (index < 0) {
            return false;
        }
        if (index > 0 && formValue.charAt(index - 1) != '?' && formValue.charAt(index - 1) != '&') {
            return false;
        }
        int next = index + marker.length();
        return next == formValue.length() || formValue.charAt(next) == '&' || formValue.charAt(next) == '#';
    }
}

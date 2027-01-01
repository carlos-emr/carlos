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

import java.io.IOException;
import java.io.InputStream;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.EctFindMeasurementTypeUtil;
import java.sql.SQLException;
import java.util.*;

import org.apache.commons.lang3.StringUtils;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import org.apache.commons.validator.GenericValidator;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.form.LegacyFormRefusal;
import io.github.carlos_emr.carlos.form.StaleFormRevisionException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

import io.github.carlos_emr.carlos.demographic.data.DemographicData;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctValidationsBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctValidation;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

/*
 * Author: Ivy Chan
 * Company: iConcept Technologes Inc.
 * Created on: October 31, 2004
 */
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@Controller
public class FrmFormController {
    private static final String VASCULAR_TRACKER = "VTForm";
    private static final String VT_REFERENCE = "See Vascular Tracker Template";

    private static final Logger logger = MiscUtils.getLogger();
    private final SecurityInfoManager securityInfoManager;

    /**
     * To create a new form which can write to measurement, you need to ...
     * Create a xml file with all the measurement types named <formName>.xml (check
     * form/VTForm.xml as an example)
     * Create a new jsp file named <formName>.jsp (check form/formVT.jsp)
     * Create a new table named form<formName> which include the name of all the
     * input elements in the <formName>.jsp
     * Add the form description to encounterForm table of the database
     **/

    private final MeasurementFormSaveService measurementFormSaveService;
    private final SetupFormNameResolver names;
    private final SetupFormPageService setupForms;

    /**
     * Creates the controller with privilege checks, form resolution, setup redisplay, and transactional save services.
     *
     * @param securityInfoManager SecurityInfoManager manager checking {@code _form} and {@code _demographic} rights
     * @param measurementFormSaveService MeasurementFormSaveService transactional persistence service for forms and measurements
     * @param names SetupFormNameResolver resolver validating registered form names
     * @param setupForms SetupFormPageService service loading stored records and redisplaying invalid submissions
     */
    public FrmFormController(SecurityInfoManager securityInfoManager,
            MeasurementFormSaveService measurementFormSaveService,
            SetupFormNameResolver names, SetupFormPageService setupForms) {
        this.securityInfoManager = securityInfoManager;
        this.measurementFormSaveService = measurementFormSaveService;
        this.names = names;
        this.setupForms = setupForms;
    }

    /**
     * Unmarshals {@code /form/<formName>.xml}, the definition {@link FrmSetupFormController} rendered
     * the form from, so the save validates against the rules of the form being saved. The file is
     * read as a web resource rather than through {@code getRealPath}, which is null on a packaged
     * deployment.
     *
     * @param trustedFormName a name that {@link SetupFormNameResolver#registeredName} has returned
     *                        (letters, digits and underscores only, so it cannot leave /form/)
     * @throws IOException           when the definition is not deployed, or parses with no
     *                               measurements (a measurement form must declare some)
     * @throws IllegalStateException when it does not unmarshal (from the utility); in every case
     *                               the save must not proceed against an empty rule set, which
     *                               would validate nothing
     */
    private Vector<EctMeasurementTypesBean> loadMeasurementTypes(HttpServletRequest request,
            String trustedFormName) throws IOException {
        String resource = "/form/" + trustedFormName + ".xml";
        InputStream is = request.getSession().getServletContext().getResourceAsStream(resource);
        if (is == null) {
            throw new IOException("Form definition " + resource + " is not deployed");
        }
        Vector<EctMeasurementTypesBean> measurementTypes;
        try (InputStream definition = is) {
            measurementTypes = EctFindMeasurementTypeUtil.loadMeasurementTypes(definition); // deepcode ignore java/XXE: XXE protection applied internally via XmlUtils.createSecureJaxbSource()
        }
        if (measurementTypes.isEmpty()) {
            // A measurement form declares measurements; an empty list means a corrupt or wrong
            // definition, and the save's per-measurement validation would run zero times. Fail
            // closed rather than persist an unvalidated record.
            throw new IOException("Form definition " + resource + " declares no measurements");
        }
        for (EctMeasurementTypesBean measurement : measurementTypes) {
            if (measurement == null || measurement.getValidationRules() == null
                    || measurement.getValidationRules().isEmpty()
                    || measurement.getValidationRules().firstElement() == null) {
                // Both validation and persistence require the first rule. Reject the entire
                // definition before either loop; silently filtering could discard clinical input.
                throw new IOException("Form definition has a measurement without validation rules");
            }
        }
        return measurementTypes;
    }

    /**
     * Saves an XML-defined measurement form without writing measurement rows and redirects to the saved form.
     *
     * @param request HttpServletRequest incoming form submission
     * @param response HttpServletResponse outgoing redirect or error response
     * @param messages PageMessages collector for validation error keys
     * @throws ServletException when redisplaying an invalid form fails
     * @throws IOException when writing the redirect or error response fails
     */
    @PostMapping(value = "/form/SubmitForm", params = "submit!=exit")
    @RequiresSignIn("checks _form and _demographic for the patient")
    public void submit(HttpServletRequest request, HttpServletResponse response, PageMessages messages)
            throws ServletException, IOException {
        handleSubmit(request, response, messages, false);
    }

    /**
     * Saves an XML-defined measurement form and appends its measurements in one transaction, then forwards to the exit page.
     *
     * @param request HttpServletRequest incoming form submission
     * @param response HttpServletResponse outgoing forward or error response
     * @param messages PageMessages collector for validation error keys
     * @throws ServletException when forwarding to the exit or redisplay view fails
     * @throws IOException when writing an error response fails
     */
    @PostMapping("/form/SubmitFormAndExit")
    @RequiresSignIn("checks _form and _demographic for the patient")
    public void submitAndExit(HttpServletRequest request, HttpServletResponse response, PageMessages messages)
            throws ServletException, IOException {
        handleSubmit(request, response, messages, true);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "Case folding is limited to internal measurement flags")
    private void handleSubmit(HttpServletRequest request, HttpServletResponse response, PageMessages messages,
            boolean saveAndExit) throws ServletException, IOException {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        final String demographicNo;
        final String formId;
        try {
            demographicNo = EncounterPatientContext.requireDemographicNo(request);
            formId = SetupFormNameResolver.requireFormId(request);
        } catch (IllegalArgumentException invalidContext) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid form patient or record");
            return;
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_form", "w", demographicNo)) {
            throw new SecurityException("missing required sec object (_form)");
        }
        PatientRecordAccess.require(securityInfoManager, loggedInInfo, demographicNo, "_demographic", "w");

        boolean valid = true;
        logger.debug("FrmFormController is called " + currentMem());

        logger.debug("current mem 1 " + currentMem());

        String formName = this.getValue(request, "formName");
        logger.debug("formNme Top {}", LogSafe.sanitize(formName));

        String trustedFormName = names.registeredName(formName).orElse(null);
        if (trustedFormName == null) {
            logger.warn("Invalid form name attempted: {}", LogSafe.sanitize(formName));
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid form name");
            return;
        }
        final Properties currentRecord;
        try {
            currentRecord = setupForms.loadFormRecord(trustedFormName, formId, demographicNo);
        } catch (IllegalArgumentException foreignRecord) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid form patient or record");
            return;
        } catch (SQLException lookupFailure) {
            logger.error("Unable to read form record{}", LogSafe.exceptionTrace(lookupFailure));
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Unable to read form record");
            return;
        }

        String dateEntered = UtilDateUtilities.DateToString(new Date(), MeasurementFormSaveService.DATE_FORMAT);
        String today = UtilDateUtilities.DateToString(new Date(), "yyyy-MM-dd");

        logger.debug("current mem 2 " + currentMem());

        Properties props = new Properties();

        // Read this form's own definition rather than EctFormProp.getMeasurementTypes(): that
        // static vector holds whichever form was unmarshalled last anywhere in the JVM (the
        // setup action of another provider's form, say), so a save validated against it could
        // apply another form's measurement rules.
        Vector<EctMeasurementTypesBean> measurementTypes;
        try {
            measurementTypes = loadMeasurementTypes(request, trustedFormName);
        } catch (IOException | IllegalStateException invalidDefinition) {
            logger.error("Measurement form definition could not be loaded{}", LogSafe.exceptionTrace(invalidDefinition));
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "This form's measurement definition is unavailable or invalid. No measurements were saved.");
            return;
        }
        logger.debug("num measurements " + measurementTypes.size());
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        logger.debug("current mem 3 " + currentMem());

        valid = true;

        logger.debug("current mem 4 " + currentMem());

        EctMeasurementTypesBean mt;
        EctValidationsBean validation;
        EctValidation ectValidation = new EctValidation();
        // Validate each measurement
        long startTime = System.currentTimeMillis();

        logger.debug("current mem 5 " + currentMem());
        for (int i = 0; i < measurementTypes.size(); i++) {
            mt = (EctMeasurementTypesBean) measurementTypes.elementAt(i);
            if (isRetainedVtType(trustedFormName, mt.getType())) {
                // These types have no editor in VT. Client carriers are not clinical input.
                continue;
            }
            validation = (EctValidationsBean) mt.getValidationRules().elementAt(0);
            String inputValue = this.getValue(request, mt.getType() + "Value");
            String observationDate = this.getValue(request, mt.getType() + "Date");
            if (observationDate == null) {
                observationDate = today;
            } else if (observationDate.compareTo("") == 0) {
                observationDate = today;
            }

            // parse the checkbox value
            inputValue = parseCheckBoxValue(inputValue, validation.getName());

            // Accumulate: an invalid value must block the save even when a later value, or the
            // visit date, is valid. Assigning each result let the last check decide (issue #4674).
            valid &= validate(inputValue, observationDate, mt, validation, request, messages);
        }
        String visitCod = this.getValue(request, "visitCod");
        if (visitCod == null || !ectValidation.isDate(visitCod)) {
            addValidationError(messages, "errors.invalidDate", messages.text("form.vt.visitDate"));
            valid = false;
        }

        logger.debug("current mem 6 " + currentMem());
        long endTime = System.currentTimeMillis();
        long delTime = endTime - startTime;
        logger.debug("Time spent on validation: " + Long.toString(delTime));

        if (!valid) {
            // Nothing has been written. Show the form again with what was typed and why it was
            // refused; the redirect to a fresh SetupForm used to drop both (issue #4674).
            redisplayInvalid(request, response, messages, trustedFormName, formId, demographicNo,
                    submittedFormValues(request, trustedFormName, measurementTypes));
            return;
        }

        int savedFormId;
        DemographicData demoData = new DemographicData();
        Demographic demo = demoData.getDemographic(loggedInInfo, demographicNo);
        if (demo == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid form patient or record");
            return;
        }
        logger.debug("is valid, procede write to table");
        // Store form information as properties for saving to form table
        props.setProperty("demographic_no", demographicNo);
        props.setProperty("provider_no", StringUtils.defaultString(providerNo));
        props.setProperty("visitCod", visitCod);
        props.setProperty("dob", StringUtils.defaultString(DemographicData.getDob(demo, "-")));
        props.setProperty("gender", StringUtils.defaultString(demo.getSex()));
        props.setProperty("surname", StringUtils.defaultString(demo.getLastName()));
        props.setProperty("givenName", StringUtils.defaultString(demo.getFirstName()));

        String diagnosisVT = this.getValue(request, "diagnosisVT");
        String subjective = this.getValue(request, "subjective");
        String objective = this.getValue(request, "objective");
        String assessment = this.getValue(request, "assessment");
        String plan = this.getValue(request, "plan");

        // for VTForm
        props.setProperty("Diagnosis", StringUtils.defaultString(diagnosisVT));
        props.setProperty("Subjective", StringUtils.defaultString(subjective));
        props.setProperty("Objective", StringUtils.defaultString(objective));
        props.setProperty("Assessment", StringUtils.defaultString(assessment));
        props.setProperty("Plan", StringUtils.defaultString(plan));

        List<MeasurementFormSaveService.PendingMeasurement> measurementWrites = new ArrayList<>();
        startTime = System.currentTimeMillis();
        for (int i = 0; i < measurementTypes.size(); i++) {
            logger.debug("current mem 7.1." + i + " " + currentMem());
            mt = (EctMeasurementTypesBean) measurementTypes.elementAt(i);
            String type = mt.getType();
            if (isRetainedVtType(trustedFormName, type)) {
                retainStoredTriplet(props, currentRecord, type);
                continue;
            }
            validation = (EctValidationsBean) mt.getValidationRules().elementAt(0);
            String inputValue = this.getValue(request, type + "Value");
            String lastData = this.getValue(request, type + "LastData");
            String lastDataEnteredDate = this.getValue(request, type + "LastDataEnteredDate");

            String observationDate = this.getValue(request, type + "Date");
            if (observationDate == null) {
                observationDate = today;
            } else if (observationDate.compareTo("") == 0) {
                observationDate = today;
            }

            String comments = this.getValue(request, type + "Comments");

            // parse the checkbox value
            inputValue = parseCheckBoxValue(inputValue, validation.getName());

            // Save & Exit also records each value in the measurements table. The writes run
            // with the form row's insert below, in one transaction (issue #4674).
            if (saveAndExit && inputValue != null && !inputValue.isEmpty()) {
                measurementWrites.add(new MeasurementFormSaveService.PendingMeasurement(
                        mt, inputValue, observationDate, comments));
            }

            // Store all input value as properties for saving to form table
            if (lastData != null)
                props.setProperty(type + "LastData", lastData);
            if (lastDataEnteredDate != null)
                props.setProperty(type + "LastDataEnteredDate", lastDataEnteredDate);

            props.setProperty(type + "Date", observationDate == null ? dateEntered : observationDate);
            props.setProperty(type + "Comments", comments == null ? "" : comments);

            if (!GenericValidator.isBlankOrNull(inputValue)) {
                props.setProperty(type + "Value", inputValue);

                if ("BP".equalsIgnoreCase(type)) {
                    // extract SBP and DBP for blood pressure
                    String bp = inputValue;
                    if (bp != null) {
                        int sbpIndex = bp.indexOf("/");
                        if (sbpIndex >= 0) {
                            String sbp = bp.substring(0, sbpIndex);
                            String dbp = bp.substring(sbpIndex + 1);
                            props.setProperty("SBPValue", sbp);
                            props.setProperty("DBPValue", dbp);
                        }
                    }
                }
            }
            logger.debug("current mem 7.2." + i + " " + currentMem());
        }
        endTime = System.currentTimeMillis();
        delTime = endTime - startTime;
        logger.debug("Time spent on write2Measurements: " + Long.toString(delTime));

        // Store the form table for keeping the current record
        logger.debug("current mem 8 " + currentMem());
        try {
            savedFormId = measurementFormSaveService.saveFormAndMeasurements(
                    trustedFormName, props, demographicNo, providerNo, measurementWrites);
        } catch (StaleFormRevisionException stale) {
            LegacyFormRefusal.reject(request, response, stale);
            return;
        } catch (SQLException | RuntimeException e) {
            logger.error("Form save rolled back{}", LogSafe.exceptionTrace(e));
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "Unable to save form record. No measurements were saved.");
            return;
        }

        finish(request, response, trustedFormName, demographicNo, savedFormId, saveAndExit);
    }

    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT",
            justification = "Redirects use the fixed local SetupForm route, a registry-validated alphanumeric form name, and canonical numeric patient/form IDs")
    private void finish(HttpServletRequest request, HttpServletResponse response,
            String trustedFormName, String demographicNo, int savedFormId,
            boolean saveAndExit) throws ServletException, IOException {
        logger.debug("current mem 9 " + currentMem());
        logger.debug("saveAndExit: {}", saveAndExit);
        if (saveAndExit) {
            request.setAttribute("demographicNo", demographicNo);
            request.setAttribute("diagnosisVT", VT_REFERENCE);
            request.getRequestDispatcher("/WEB-INF/jsp/form/formSaveAndExit.jsp").forward(request, response);
            return;
        }
        response.sendRedirect(setupLocation(request, trustedFormName, Integer.toString(savedFormId), demographicNo));
    }

    private String setupLocation(HttpServletRequest request,
            String trustedFormName, String formId, String demographicNo) {
        return request.getContextPath() + "/form/SetupForm?formName=" + trustedFormName
                + "&formId=" + formId + "&demographic_no=" + demographicNo;
    }

    /**
     * The values the clinician typed, keyed as the form page names them ({@code WTValue},
     * {@code visitCod}, ...), for showing a refused form again. Only the form's own fields are kept;
     * the VT history carriers it has no editor for are left to the stored record.
     */
    Map<String, String> submittedFormValues(HttpServletRequest request,
            String trustedFormName, List<EctMeasurementTypesBean> measurementTypes) {
        List<String> fields = new ArrayList<>(List.of("visitCod", "diagnosisVT", "subjective", "objective",
                "assessment", "plan"));
        for (EctMeasurementTypesBean mt : measurementTypes) {
            if (isRetainedVtType(trustedFormName, mt.getType())) {
                continue;
            }
            for (String suffix : List.of("Value", "Date", "Comments")) {
                fields.add(mt.getType() + suffix);
            }
        }
        Map<String, String> submitted = new LinkedHashMap<>();
        for (String field : fields) {
            Object value = getValue(request, field);
            if (value instanceof String text) {
                submitted.put(field, text);
            }
        }
        return submitted;
    }

    /** Renders the refused form with its errors and typed values through the form's setup view. */
    void redisplayInvalid(HttpServletRequest request, HttpServletResponse response,
            PageMessages messages, String trustedFormName, String formId, String demographicNo,
            Map<String, String> submitted) throws ServletException, IOException {
        request.setAttribute("actionErrors", messages.errors());
        String page = setupForms.show(request, LoggedInInfo.getLoggedInInfoFromSession(request), demographicNo,
                formId, trustedFormName, submitted);
        request.getRequestDispatcher("/WEB-INF/jsp/" + page + ".jsp").forward(request, response);
    }

    /** Adds a validation message for the clinician. */
    private void addValidationError(PageMessages messages, String key, String... args) {
        messages.addError(key, (Object[]) args);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private boolean validate(String inputValue, String observationDate, EctMeasurementTypesBean mt,
                             EctValidationsBean validation, HttpServletRequest request, PageMessages messages) {
        EctValidation ectValidation = new EctValidation();
        boolean valid = true;

        // The clinician sees the measurement's own description ("Weight"), not the form field name.
        String inputValueName = StringUtils.defaultIfBlank(mt.getTypeDesc(), mt.getType());
        String regExp = validation.getRegularExp();

        double dMax = Double.parseDouble(validation.getMaxValue() == null ? "0" : validation.getMaxValue());
        double dMin = Double.parseDouble(validation.getMinValue() == null ? "0" : validation.getMinValue());
        int iMax = Integer.parseInt(validation.getMaxLength() == null ? "0" : validation.getMaxLength());
        int iMin = Integer.parseInt(validation.getMinLength() == null ? "0" : validation.getMinLength());
        int iIsDate = Integer.parseInt(validation.getIsDate() == null ? "0" : validation.getIsDate());
        int iIsNumeric = Integer.parseInt(validation.getIsNumeric() == null ? "0" : validation.getIsNumeric());

        if (!GenericValidator.isBlankOrNull(inputValue)) {
            if (iIsNumeric == 1 && !ectValidation.isInRange(dMax, dMin, inputValue)) {
                addValidationError(messages,
                        "errors.range", inputValueName, StringUtils.defaultString(validation.getMinValue()),
                        StringUtils.defaultString(validation.getMaxValue()));
                valid = false;
            }
            if (!ectValidation.maxLength(iMax, inputValue)) {
                addValidationError(messages,
                        "errors.maxlength", inputValueName, StringUtils.defaultString(validation.getMaxLength()));
                valid = false;
            }
            if (!ectValidation.minLength(iMin, inputValue)) {
                addValidationError(messages,
                        "errors.minlength", inputValueName, StringUtils.defaultString(validation.getMinLength()));
                valid = false;
            }
            if (!ectValidation.matchRegExp(regExp, inputValue)) {
                addValidationError(messages, "errors.invalid", inputValueName);
                valid = false;
            }
            if ("BP".equalsIgnoreCase(mt.getType()) && !ectValidation.isValidBloodPressure(regExp, inputValue)) {
                addValidationError(messages, "errors.bloodPressure", inputValueName);
                valid = false;
            }
            if (iIsDate == 1 && !ectValidation.isDate(inputValue)) {
                addValidationError(messages, "errors.invalidDate", inputValueName);
                valid = false;
            }
            if (!ectValidation.isDate(observationDate)) {
                addValidationError(messages, "errors.invalidDate", inputValueName);
                valid = false;
            } else if (ectValidation.isFutureDate(ConversionUtils.fromDateString(observationDate))) {
                addValidationError(messages, "errors.futureDate", inputValueName);
                valid = false;
            }
        }
        return valid;
    }

    private static boolean isRetainedVtType(String formName, String type) {
        return VASCULAR_TRACKER.equals(formName) && ("iEx".equals(type) || "WHR".equals(type));
    }

    private static void retainStoredTriplet(Properties target, Properties currentRecord, String type) {
        if (currentRecord == null) return;
        for (String suffix : List.of("Value", "Date", "Comments")) {
            String key = type + suffix;
            String value = currentRecord.getProperty(key);
            // An absent property is SQL NULL; preserve it instead of inventing a date or value.
            if (value != null) target.setProperty(key, value);
        }
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private String parseCheckBoxValue(String inputValue, String validationName) {

        if ("Yes/No".equalsIgnoreCase(validationName)) {
            /*
             * if(inputValue==null)
             * inputValue="no";
             * else
             */
            if (inputValue != null) {
                if (inputValue.equalsIgnoreCase("on"))
                    inputValue = "yes";
                else if (inputValue.equalsIgnoreCase("off"))
                    inputValue = "no";
            }
        }
        return inputValue;
    }

    public String currentMem() {
        long total = Runtime.getRuntime().totalMemory();
        long free = Runtime.getRuntime().freeMemory();
        long Used = total - free;
        return "Total " + total + " Free " + free + " USED " + Used;
    }

    /** What the page sent for one of its fields: the form pages name them {@code value(name)}. */
    public String getValue(HttpServletRequest request, String key) {
        return request.getParameter("value(" + key + ")");
    }

}

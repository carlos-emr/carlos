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
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.EctFindMeasurementTypeUtil;
import java.sql.SQLException;
import java.util.*;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import org.apache.commons.validator.GenericValidator;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.form.structured.controller.SpecializedForms;
import io.github.carlos_emr.carlos.form.structured.controller.NativeFormController;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import io.github.carlos_emr.carlos.form.structured.specialized.ObservationForms;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDaoImpl.SearchCriteria;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.form.FrmRecordHelp;
import io.github.carlos_emr.carlos.demographic.data.DemographicData;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctValidationsBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.EctValidation;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

/*
 * Author: Ivy Chan
 * Company: iConcept Technologes Inc.
 * Created on: October 31, 2004
 */
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class FrmForm2Action extends ActionSupport {
    private static final String VASCULAR_TRACKER = "VTForm";
    private static final String VT_REFERENCE = "See Vascular Tracker Template";
    private static final String MANUAL_HEADER = "X-Native-Manual";

    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();


    private static Logger logger = MiscUtils.getLogger();
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    // Pattern to validate form names - only alphanumeric characters and underscores allowed
    private static final Pattern VALID_FORM_NAME_PATTERN = Pattern.compile("^[a-zA-Z0-9_]+$");

    /**
     * To create a new form which can write to measurement, you need to ...
     * Create a xml file with all the measurement types named <formName>.xml (check
     * form/VTForm.xml as an example)
     * Create a new jsp file named <formName>.jsp (check form/formVT.jsp)
     * Create a new table named form<formName> which include the name of all the
     * input elements in the <formName>.jsp
     * Add the form description to encounterForm table of the database
     **/

    private String _dateFormat = "yyyy/MM/dd";

    /**
     * Unmarshals {@code /form/<formName>.xml}, the definition {@link FrmSetupForm2Action} rendered
     * the form from, so the save validates against the rules of the form being saved. The file is
     * read as a web resource rather than through {@code getRealPath}, which is null on a packaged
     * deployment.
     *
     * @param trustedFormName a form name already passed through {@link #validateSetupFormName}
     *                        (letters, digits and underscores only, so it cannot leave /form/)
     * @throws IOException           when the definition is not deployed, or parses with no
     *                               measurements (a measurement form must declare some)
     * @throws IllegalStateException when it does not unmarshal (from the utility); in every case
     *                               the save must not proceed against an empty rule set, which
     *                               would validate nothing
     */
    private Vector<EctMeasurementTypesBean> loadMeasurementTypes(String trustedFormName) throws IOException {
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

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = {"IMPROPER_UNICODE", "UNVALIDATED_REDIRECT"}, justification = "Case folding is limited to form flags; redirects use the fixed local SetupForm route, a registry-validated alphanumeric form name, and canonical numeric patient/form IDs")
    public String execute()
            throws ServletException, IOException {

        boolean manual = request.getHeader(MANUAL_HEADER) != null;
        if (manual) response.setHeader("Cache-Control", "no-store");
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        final String demographicNo;
        final String formId;
        try {
            demographicNo = EncounterPatientContext.requireDemographicNo(request);
            formId = FrmSetupForm2Action.requireFormId(request);
        } catch (IllegalArgumentException invalidContext) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid form patient or record");
            return NONE;
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_form", "w", demographicNo)) {
            throw new SecurityException("missing required sec object (_form)");
        }
        PatientRecordAccess.require(securityInfoManager, loggedInInfo, demographicNo, "_demographic", "w");

        boolean valid = true;
        logger.debug("FrmForm2Action is called " + currentMem());

        logger.debug("current mem 1 " + currentMem());

        String formName = (String) this.getValue("formName");
        logger.debug("formNme Top " + formName);

        String trustedFormName = validateSetupFormName(formName);
        if (trustedFormName == null) {
            logger.warn("Invalid form name attempted: {}", formName != null ? formName.replaceAll("[\\r\\n\\t]", "_") : "null");
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid form name");
            return NONE;
        }
        final Properties currentRecord;
        try {
            currentRecord = FrmSetupForm2Action.loadFormRecord(trustedFormName, formId, demographicNo);
        } catch (IllegalArgumentException foreignRecord) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid form patient or record");
            return NONE;
        } catch (SQLException lookupFailure) {
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Unable to read form record");
            return NONE;
        }

        String dateEntered = UtilDateUtilities.DateToString(new Date(), _dateFormat);
        // String visitCod = UtilDateUtilities.DateToString(new Date(),"yyyyMMdd");
        String today = UtilDateUtilities.DateToString(new Date(), "yyyy-MM-dd");

        logger.debug("current mem 2 " + currentMem());

        Properties props = new Properties();

        // Read this form's own definition rather than EctFormProp.getMeasurementTypes(): that
        // static vector holds whichever form was unmarshalled last anywhere in the JVM (the
        // setup action of another provider's form, say), so a save validated against it could
        // apply another form's measurement rules.
        Vector<EctMeasurementTypesBean> measurementTypes;
        try {
            measurementTypes = loadMeasurementTypes(trustedFormName);
        } catch (IOException | IllegalStateException invalidDefinition) {
            logger.error("Measurement form definition could not be loaded ({})", invalidDefinition.getClass().getSimpleName());
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "This form's measurement definition is unavailable or invalid. No measurements were saved.");
            return NONE;
        }
        logger.debug("num measurements " + measurementTypes.size());
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        logger.debug("current mem 3 " + currentMem());

        valid = true;

        logger.debug("current mem 4 " + currentMem());

        String submit = request.getParameter("submit");

        if (VASCULAR_TRACKER.equals(trustedFormName)) {
            try {
                int patient = Integer.parseInt(demographicNo);
                int source = Integer.parseInt(formId);
                String scope = request.getParameterValues("structuredEditor") == null ? ""
                        : ObservationForms.scope(request, patient, source);
                var binding = SpecializedForms.select(request, loggedInInfo, ObservationForms.VIEW, patient, source,
                        submit == null ? "invalid" : submit, scope);
                // A manual request cannot fall through to a legacy write without a receipt.
                if (manual && (binding.isEmpty() || !validManualHeader())) {
                    throw new IllegalArgumentException("Invalid manual worksheet request");
                }
                if (binding.isPresent()) {
                    return submitWorksheet(loggedInInfo, binding.get(), measurementTypes, today, "exit".equals(submit), manual);
                }
            } catch (RehabSubmission.Stale | NativeFormLedger.Conflict _) {
                response.sendError(HttpServletResponse.SC_CONFLICT, "The form changed. Reopen it from the chart.");
                return NONE;
            } catch (IllegalArgumentException _) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid observation submission.");
                return NONE;
            }
        } else if (manual || request.getParameterValues("structuredEditor") != null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid observation destination.");
            return NONE;
        }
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
            String inputValue = (String) this.getValue(mt.getType() + "Value");
            String observationDate = (String) this.getValue(mt.getType() + "Date");
            if (observationDate == null) {
                observationDate = today;
            } else if (observationDate.compareTo("") == 0) {
                observationDate = today;
            }

            // parse the checkbox value
            inputValue = parseCheckBoxValue(inputValue, validation.getName());

            // Accumulate: an invalid value must block the save even when a later value, or the
            // visit date, is valid. Assigning each result let the last check decide (issue #4674).
            valid &= validate(inputValue, observationDate, mt, validation, request);
        }
        String visitCod = (String) this.getValue("visitCod");
        if (visitCod == null || !ectValidation.isDate(visitCod)) {
            addValidationError("errors.invalidDate", getText("form.vt.visitDate"));
            valid = false;
        }

        logger.debug("current mem 6 " + currentMem());
        long endTime = System.currentTimeMillis();
        long delTime = endTime - startTime;
        logger.debug("Time spent on validation: " + Long.toString(delTime));

        if (!valid) {
            // Nothing has been written. Show the form again with what was typed and why it was
            // refused; the redirect to a fresh SetupForm used to drop both (issue #4674).
            return redisplayInvalid(trustedFormName, formId, demographicNo,
                    submittedFormValues(trustedFormName, measurementTypes));
        }

        boolean saveAndExit = "exit".equalsIgnoreCase(submit);
        int savedFormId;
        DemographicData demoData = new DemographicData();
        Demographic demo = demoData
                .getDemographic(LoggedInInfo.getLoggedInInfoFromSession(request), demographicNo);
        if (demo == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid form patient or record");
            return NONE;
        }
        logger.debug("is valid, procede write to table");
        // Store form information as properties for saving to form table
        props.setProperty("demographic_no", demographicNo);
        props.setProperty("provider_no", providerNo);
        props.setProperty("visitCod", (String) this.getValue("visitCod"));
        props.setProperty("dob", DemographicData.getDob(demo, "-"));
        props.setProperty("gender", StringUtils.defaultString(demo.getSex()));
        props.setProperty("surname", demo.getLastName());
        props.setProperty("givenName", demo.getFirstName());

        String diagnosisVT = (String) this.getValue("diagnosisVT");

        String subjective = (String) this.getValue("subjective");
        String objective = (String) this.getValue("objective");
        String assessment = (String) this.getValue("assessment");
        String plan = (String) this.getValue("plan");

        // for VTForm
        props.setProperty("Diagnosis", diagnosisVT);
        props.setProperty("Subjective", subjective);
        props.setProperty("Objective", objective);
        props.setProperty("Assessment", assessment);
        props.setProperty("Plan", plan);

        List<PendingMeasurement> measurementWrites = new ArrayList<>();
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
            String inputValue = (String) this.getValue(type + "Value");
            String lastData = (String) this.getValue(type + "LastData");
            String lastDataEnteredDate = (String) this.getValue(type + "LastDataEnteredDate");

            String observationDate = (String) this.getValue(type + "Date");
            if (observationDate == null) {
                observationDate = today;
            } else if (observationDate.compareTo("") == 0) {
                observationDate = today;
            }

            String comments = (String) this.getValue(type + "Comments");

            logger.debug("type: " + type + " inputValue: " + inputValue);
            // parse the checkbox value
            inputValue = parseCheckBoxValue(inputValue, validation.getName());

            // Save & Exit also records each value in the measurements table. The writes run
            // with the form row's insert below, in one transaction (issue #4674).
            if (saveAndExit && inputValue != null && !inputValue.isEmpty()) {
                measurementWrites.add(new PendingMeasurement(mt, inputValue, observationDate, comments));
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

                if (type.equalsIgnoreCase("BP")) {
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

        // Store the the form table for keeping the current record
        logger.debug("current mem 8 " + currentMem());
        try {
            savedFormId = saveFormAndMeasurements(trustedFormName, props, demographicNo, providerNo,
                    measurementWrites);
        } catch (RehabSubmission.Stale stale) {
            NativeFormController.reject(request, response, stale);
            return NONE;
        } catch (SQLException | RuntimeException e) {
            logger.error("Form save rolled back ({})", e.getClass().getSimpleName());
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "Unable to save form record. No measurements were saved.");
            return NONE;
        }

        return finish(trustedFormName, demographicNo, submit, savedFormId, saveAndExit);
    }

    private void collectMeasurement(EctMeasurementTypesBean measurement, ObservationForms.Edit edit, String today,
                                    boolean saveAndExit, List<PendingMeasurement> writes) {
        String type = measurement.getType();
        if (isRetainedVtType(VASCULAR_TRACKER, type) || !edit.active(type) || !(saveAndExit || edit.changed(type))) return;
        String value = edit.measurement(type);
        if (StringUtils.isBlank(value)) return;
        Properties row = edit.row();
        String date = StringUtils.defaultIfBlank(row.getProperty(type + "Date"), today);
        var rules = measurement.getValidationRules().firstElement();
        if (!ObservationForms.date(date)) {
            addValidationError("errors.invalidDate", measurement.getTypeDesc());
        } else if (validate(value, date, measurement, rules, request) && saveAndExit) {
            writes.add(new PendingMeasurement(measurement, value, date, row.getProperty(type + "Comments", "")));
        }
    }

    private boolean validManualHeader() {
        var values = request.getHeaders(MANUAL_HEADER);
        return values != null && values.hasMoreElements() && "1".equals(values.nextElement()) && !values.hasMoreElements();
    }

    private String submitWorksheet(LoggedInInfo actor, SpecializedForms.Binding binding,
                                   List<EctMeasurementTypesBean> types, String today, boolean saveAndExit, boolean manual)
            throws ServletException, IOException {
        ObservationForms.verifyMeasurements(types);
        var edit = ObservationForms.submit(request, binding, today);
        Properties row = edit.row();
        edit.errors().forEach(this::addActionError);
        if (!ObservationForms.date(row.getProperty("visitCod")) && (binding.source() == 0 || saveAndExit)) {
            addValidationError("errors.invalidDate", getText("form.vt.visitDate"));
        }
        List<PendingMeasurement> writes = new ArrayList<>();
        for (var measurement : types) {
            collectMeasurement(measurement, edit, today, saveAndExit, writes);
        }
        if (hasActionErrors()) {
            return declineWorksheet(edit, saveAndExit, manual);
        }
        // A joined transaction would leave the commit decision to a caller after the reply.
        if (manual && TransactionSynchronizationManager.isActualTransactionActive()) {
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return NONE;
        }
        String patient = Integer.toString(binding.patient());
        String provider = actor.getLoggedInProviderNo();
        row.setProperty("demographic_no", patient);
        row.setProperty("provider_no", provider);
        final int saved;
        try {
            saved = saveFormAndMeasurements(VASCULAR_TRACKER, row, patient, provider, writes, edit);
        } catch (NativeFormLedger.Conflict | RehabSubmission.Stale | SecurityException failure) {
            throw failure;
        } catch (SQLException | RuntimeException failure) {
            logger.error("Observation save could not be confirmed ({})", failure.getClass().getSimpleName());
            if (manual) response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            else response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "Unable to save form record. No measurements were saved.");
            return NONE;
        }
        if (manual) return confirmWorksheet(binding, saveAndExit, saved);
        return finish(VASCULAR_TRACKER, patient, saveAndExit ? "exit" : "save", saved, saveAndExit);
    }

    private String declineWorksheet(ObservationForms.Edit edit, boolean saveAndExit, boolean manual)
            throws ServletException, IOException {
        if (manual) {
            var reply = worksheetReply(edit.binding(), saveAndExit);
            reply.put("errors", List.copyOf(getActionErrors()));
            return writeWorksheetReply(HttpServletResponse.SC_UNPROCESSABLE_CONTENT, reply);
        }
        request.setAttribute("actionErrors", new ArrayList<>(getActionErrors()));
        try {
            return new FrmSetupForm2Action().redisplayWorksheet(edit);
        } catch (ServletException | IOException | RuntimeException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new ServletException("Unable to display the declined form", failure);
        }
    }

    /** The transaction has completed, including any exact replay recovered by the ledger. */
    private String confirmWorksheet(SpecializedForms.Binding binding, boolean saveAndExit, int saved) throws IOException {
        if (saved <= 0 || saved == binding.source()) {
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return NONE;
        }
        var reply = worksheetReply(binding, saveAndExit);
        reply.put("formId", saved);
        if (saveAndExit) reply.put("reference", VT_REFERENCE);
        return writeWorksheetReply(HttpServletResponse.SC_OK, reply);
    }

    private static Map<String, Object> worksheetReply(SpecializedForms.Binding binding, boolean saveAndExit) {
        Map<String, Object> reply = new LinkedHashMap<>();
        reply.put("patient", binding.patient());
        reply.put("source", binding.source());
        reply.put("action", saveAndExit ? "exit" : "save");
        return reply;
    }

    private String writeWorksheetReply(int status, Map<String, Object> reply) throws IOException {
        response.setStatus(status);
        JsonResponseWriter.write(response, reply);
        return NONE;
    }

    private String finish(String trustedFormName, String demographicNo, String submit, int savedFormId,
                          boolean saveAndExit) throws ServletException, IOException {
        logger.debug("current mem 9 " + currentMem());

        // return SUCCESS;
        // forward to the for with updated formId

        logger.debug("submit value: {}", LogSafe.sanitize(submit));
        if (saveAndExit) {
            request.setAttribute("demographicNo", demographicNo);
            request.setAttribute("diagnosisVT", VT_REFERENCE);
            request.getRequestDispatcher("/WEB-INF/jsp/form/formSaveAndExit.jsp").forward(request, response);
            return NONE;
        }
        response.sendRedirect(setupLocation(trustedFormName, Integer.toString(savedFormId), demographicNo));
        return NONE;
    }

    private String setupLocation(String trustedFormName, String formId, String demographicNo) {
        return request.getContextPath() + "/form/SetupForm?formName=" + trustedFormName
                + "&formId=" + formId + "&demographic_no=" + demographicNo;
    }

    /** One measurement Save &amp; Exit records, written with the form row in {@link #saveFormAndMeasurements}. */
    record PendingMeasurement(EctMeasurementTypesBean type, String value, String observationDate, String comments) {
    }

    /** Carries a form-row {@link SQLException} out of the transaction callback, which may only throw unchecked. */
    private static final class FormRecordSaveFailure extends RuntimeException {
        FormRecordSaveFailure(SQLException cause) {
            super(cause);
        }

        @Override
        public synchronized SQLException getCause() {
            return (SQLException) super.getCause();
        }
    }

    /**
     * Inserts the form row and records the measurements in one transaction, so a failure of either
     * leaves neither (issue #4674). The legacy form insert runs through {@link FrmRecordHelp}, whose
     * JDBC connection comes from {@code DataSourceUtils} and so joins the transaction the JPA
     * transaction manager binds; the measurement DAO writes through the same transaction.
     *
     * @return the new form row's id
     * @throws SQLException when the form row cannot be inserted; nothing is written
     */
    int saveFormAndMeasurements(String trustedFormName, Properties props, String demographicNo, String providerNo,
                                List<PendingMeasurement> measurements) throws SQLException {
        return saveFormAndMeasurements(trustedFormName, props, demographicNo, providerNo, measurements, null);
    }

    private int saveFormAndMeasurements(String trustedFormName, Properties props, String demographicNo,
                                        String providerNo, List<PendingMeasurement> measurements,
                                        ObservationForms.Edit edit) throws SQLException {
        TransactionTemplate transaction = new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class));
        // The patient's row is locked after the rights were read. Without this level the checks for a newer revision and
        // for a measurement that exists already would still see the time before the lock, and miss what another save did.
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        // The callback's result is nullable in TransactionTemplate's signature; carrying the id out
        // of a void callback keeps the int contract without a null check that can never fire.
        int[] savedFormId = new int[1];
        try {
            transaction.executeWithoutResult(status -> {
                java.util.function.IntSupplier append = () -> {
                    if (edit != null) {
                        var actor = LoggedInInfo.getLoggedInInfoFromSession(request);
                        PatientRecordAccess.require(securityInfoManager, actor, demographicNo, "_demographic", "w");
                        PatientRecordAccess.require(securityInfoManager, actor, demographicNo, "_form", "w");
                        if (!providerNo.equals(actor.getLoggedInProviderNo())) throw new RehabSubmission.Stale();
                        edit.recheckSource();
                    }
                    return appendMeasurements(trustedFormName, props, demographicNo, providerNo, measurements);
                };
                savedFormId[0] = edit == null ? append.getAsInt() : edit.binding().save(edit.receipt(), append);
            });
            return savedFormId[0];
        } catch (FormRecordSaveFailure failure) {
            throw failure.getCause();
        }
    }

    private int appendMeasurements(String trustedFormName, Properties props, String demographicNo,
                                   String providerNo, List<PendingMeasurement> measurements) {
        final int saved;
        try {
            FrmRecordHelp frh = new FrmRecordHelp();
            frh.setDateFormat(_dateFormat);
            saved = frh.saveFormRecord(props, setupFormSaveSql(trustedFormName), demographicNo);
        } catch (SQLException e) {
            throw new FormRecordSaveFailure(e);
        }
        for (PendingMeasurement measurement : measurements) {
            write2MeasurementTable(demographicNo, providerNo, measurement.type(), measurement.value(),
                    measurement.observationDate(), measurement.comments());
        }
        return saved;
    }

    /**
     * The values the clinician typed, keyed as the form page names them ({@code WTValue},
     * {@code visitCod}, ...), for showing a refused form again. Only the form's own fields are kept;
     * the VT history carriers it has no editor for are left to the stored record.
     */
    Map<String, String> submittedFormValues(String trustedFormName, List<EctMeasurementTypesBean> measurementTypes) {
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
            Object value = getValue(field);
            if (value instanceof String text) {
                submitted.put(field, text);
            }
        }
        return submitted;
    }

    /** Renders the refused form with its errors and typed values through the form's setup view. */
    String redisplayInvalid(String trustedFormName, String formId, String demographicNo,
                            Map<String, String> submitted) throws ServletException, IOException {
        request.setAttribute("actionErrors", new ArrayList<>(getActionErrors()));
        try {
            return new FrmSetupForm2Action().redisplay(trustedFormName, formId, demographicNo, submitted);
        } catch (ServletException | IOException | RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new ServletException("Unable to show the refused form again", e);
        }
    }

    /**
     * Adds a validation message for the clinician. The shared bundle wraps these messages in
     * {@code <li>} for the old error tag; the form page lists and encodes them itself, so the
     * wrapper is dropped here rather than printed as text.
     */
    private void addValidationError(String key, String... args) {
        addActionError(withoutListMarkup(getText(key, args)));
    }

    static String withoutListMarkup(String message) {
        if (message == null) {
            return "";
        }
        String text = message.strip();
        if (text.regionMatches(true, 0, "<li>", 0, 4)) {
            text = text.substring(4);
        }
        if (text.regionMatches(true, Math.max(0, text.length() - 5), "</li>", 0, 5)) {
            text = text.substring(0, text.length() - 5);
        }
        return text.strip();
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private boolean validate(String inputValue, String observationDate, EctMeasurementTypesBean mt,
                             EctValidationsBean validation, HttpServletRequest request) {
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
                addValidationError("errors.range", inputValueName, StringUtils.defaultString(validation.getMinValue()),
                        StringUtils.defaultString(validation.getMaxValue()));
                valid = false;
            }
            if (!ectValidation.maxLength(iMax, inputValue)) {
                addValidationError("errors.maxlength", inputValueName, StringUtils.defaultString(validation.getMaxLength()));
                valid = false;
            }
            if (!ectValidation.minLength(iMin, inputValue)) {
                addValidationError("errors.minlength", inputValueName, StringUtils.defaultString(validation.getMinLength()));
                valid = false;
            }
            if (!ectValidation.matchRegExp(regExp, inputValue)) {
                addValidationError("errors.invalid", inputValueName);
                valid = false;
            }
            if (mt.getType().equalsIgnoreCase("BP") && !ectValidation.isValidBloodPressure(regExp, inputValue)) {
                addValidationError("errors.bloodPressure", inputValueName);
                valid = false;
            }
            if (iIsDate == 1 && !ectValidation.isDate(inputValue)) {
                addValidationError("errors.invalidDate", inputValueName);
                valid = false;
            }
            if (!ectValidation.isDate(observationDate)) {
                addValidationError("errors.invalidDate", inputValueName);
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

    private boolean write2MeasurementTable(String demographicNo, String providerNo,
                                           EctMeasurementTypesBean mt, String inputValue,
                                           String dateObservedString, String comments) {
        boolean newDataAdded = false;
        if (!GenericValidator.isBlankOrNull(inputValue)) {
            SearchCriteria criteria = new SearchCriteria();
            criteria.setDemographicNo(demographicNo);
            criteria.setType(mt.getType());
            criteria.setDataField(inputValue);
            criteria.setMeasuringInstrc(mt.getMeasuringInstrc());
            criteria.setComments(comments);

            Date dateObserved = UtilDateUtilities.StringToDate(dateObservedString, "yyyy-MM-dd");
            criteria.setDateObserved(dateObserved);

            // Find if the same data has already been entered into the system
            MeasurementDao dao = SpringUtils.getBean(MeasurementDao.class);
            List<Measurement> measurements = dao.find(criteria);

            if (measurements.isEmpty()) {
                newDataAdded = true;

                Measurement measurement = new Measurement();
                measurement.setType(mt.getType());
                measurement.setDemographicId(Integer.parseInt(demographicNo));
                measurement.setProviderNo(providerNo);
                measurement.setDataField(inputValue);
                measurement.setMeasuringInstruction(mt.getMeasuringInstrc());
                measurement.setComments(comments);
                measurement.setDateObserved(dateObserved);

                dao.persist(measurement);
            }
        }

        return newDataAdded;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private String parseCheckBoxValue(String inputValue, String validationName) {

        if (validationName.equalsIgnoreCase("Yes/No")) {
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

    private Map values = new HashMap();

    public void setValue(String key, Object value) {
        values.put(key, value);
    }

    public Object getValue(String key) {
        // These legacy controls use literal value(name), not a Struts 2 map property.
        String submitted = request.getParameter("value(" + key + ")");
        return submitted != null ? submitted : values.get(key);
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

    private String validateSetupFormName(String formName) {
        if (!isValidFormName(formName)) {
            return null;
        }

        String expectedTable = "form" + formName;
        EncounterFormDao encounterFormDao = (EncounterFormDao) SpringUtils.getBean(EncounterFormDao.class);
        List<EncounterForm> configuredForms = encounterFormDao.findByFormTable(expectedTable);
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

    private boolean containsFormNameParameter(String formValue, String formName) {
        String marker = "formName=" + formName;
        int index = formValue.indexOf(marker);
        if (index < 0) {
            return false;
        }
        if (index > 0 && formValue.charAt(index - 1) != '?' && formValue.charAt(index - 1) != '&') {
            return false;
        }
        int endIndex = index + marker.length();
        return endIndex == formValue.length() || formValue.charAt(endIndex) == '&' || formValue.charAt(endIndex) == '#';
    }

    private String setupFormSaveSql(String trustedFormName) {
        // Table identifiers cannot be JDBC-bound. trustedFormName is the bare
        // suffix for a registered SetupForm table; values remain JDBC bind parameters.
        // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string
        return "SELECT * FROM form" + trustedFormName + " WHERE demographic_no=? AND ID=0"; // NOSONAR javasecurity:S2077 -- validated form table suffix; values are bound
    }

}

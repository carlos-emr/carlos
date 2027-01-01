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

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.CppTextLoader;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService;
import io.github.carlos_emr.carlos.demographic.data.DemographicData;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeImportService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Reads the record, the patient's prefill and the measurements of an XML-defined form for its page.
 * {@link FrmSetupFormController} opens the form with it, and {@link FrmFormController} shows a refused
 * save again.
 */
@Service
public class SetupFormPageService {

    private static final Logger logger = MiscUtils.getLogger();
    private static final String VT_FORM = "VTForm";
    // The endings of the three fields of a measurement
    private static final String VALUE = "Value";
    private static final String DATE = "Date";
    private static final String COMMENTS = "Comments";

    private final SecurityInfoManager securityInfoManager;
    private final EncounterFormDao encounterFormDao;
    private final CdsTemporalReadService medicationDates;
    private final CaseManagementManager caseManagementManager;
    private final BillingDao billingDao;
    private final MeasurementDao measurementDao;
    private final MeasurementTypeImportService measurementTypeImportService;

    public SetupFormPageService(SecurityInfoManager securityInfoManager, EncounterFormDao encounterFormDao,
            CdsTemporalReadService medicationDates, CaseManagementManager caseManagementManager,
            @Qualifier("billingBCDaoImpl") BillingDao billingDao, MeasurementDao measurementDao,
            MeasurementTypeImportService measurementTypeImportService) {
        this.securityInfoManager = securityInfoManager;
        this.encounterFormDao = encounterFormDao;
        this.medicationDates = medicationDates;
        this.caseManagementManager = caseManagementManager;
        this.billingDao = billingDao;
        this.measurementDao = measurementDao;
        this.measurementTypeImportService = measurementTypeImportService;
    }

    /**
     * Prepares the page of a measurement form, for a new record or a stored one. A refused save is shown
     * again the same way, with the values the clinician typed in place of the stored ones and the
     * refusal reasons (the {@code actionErrors} request attribute the page lists):
     * {@link FrmFormController} asks for that in the same request, before anything is written
     * (issue #4674).
     *
     * @param patientNo the patient, whose record the caller already checked the right to open
     * @param formId    the record the form is opened from ({@code 0} for a new form)
     * @param formName  a name that {@link SetupFormNameResolver#registeredName} has returned
     * @param submitted typed values keyed as the page names its fields ({@code WTValue}, ...), or null
     * @return the name of the page
     */
    String show(HttpServletRequest request, LoggedInInfo user, String patientNo, String formId, String formName,
            Map<String, String> submitted) {
        // An existing record must belong to the explicit patient before any clinical prefill.
        Properties stored = storedRecord(formName, formId, patientNo);
        Demographic patient = new DemographicData().getDemographic(user, patientNo);
        if (patient == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        request.setAttribute("formPatient", patient);
        request.setAttribute("formDemographicNo", patientNo);
        String today = LocalDate.now().toString();
        request.setAttribute("today", today);
        addChart(request, user, patientNo, VT_FORM.equals(formName));

        // Keep patient identity and clinical prefill in this request, never in the shared session.
        Map<String, Object> values = recordValues(stored, today);
        values.put("formId", formId);
        addMeasurements(request, values, formName, patientNo, stored, today);
        if (submitted != null) {
            showAsTyped(request, values, submitted);
        }
        request.setAttribute("formValues", values);
        return "form/form" + formName;
    }

    private Properties storedRecord(String formName, String formId, String patientNo) {
        try {
            return loadFormRecord(formName, formId, patientNo);
        } catch (IllegalArgumentException _) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        } catch (SQLException unreadable) {
            throw new IllegalStateException("The form record cannot be read", unreadable);
        }
    }

    /** The medications, the allergies and the ongoing concerns of the patient. */
    private void addChart(HttpServletRequest request, LoggedInInfo user, String patientNo, boolean vascularTracker) {
        String concerns = vascularTracker ? ongoingConcerns(request, user, patientNo) : "";
        request.setAttribute("ongoingConcerns", concerns.isEmpty() ? "None" : concerns);

        FluShotHistory fluShot = fluShotHistory(patientNo);
        if (vascularTracker && fluShot.unavailable()) {
            // Keep this request-only warning separate from prescriptions and editable answers.
            request.setAttribute("fluShotHistoryWarning",
                    LocaleUtils.getMessage(request, "form.vt.fluShotHistoryUnavailable"));
        }
        RxPatientData.Patient chart = RxPatientData.getPatient(user, Integer.parseInt(patientNo));
        List<String> drugs = new ArrayList<>();
        if (fluShot.billingDate() != null) {
            drugs.add(fluShot.billingDate() + "     Flu Shot");
        }
        for (RxPrescriptionData.Prescription prescribed : chart.getPrescribedDrugsUnique()) {
            drugs.add(medicationLine(prescribed));
        }
        List<String> allergies = Arrays.stream(chart.getActiveAllergies())
                .map(allergy -> allergy.getEntryDate() + " " + allergy.getDescription() + " "
                        + Allergy.getTypeDesc(allergy.getTypeCode()))
                .toList();
        // Without an entry the page finds nothing here.
        request.setAttribute("drugs", drugs.isEmpty() ? null : drugs);
        request.setAttribute("allergies", allergies.isEmpty() ? null : allergies);
    }

    private String ongoingConcerns(HttpServletRequest request, LoggedInInfo user, String patientNo) {
        if (Stream.of("_demographic", "_eChart", "_casemgmt.notes").allMatch(
                object -> securityInfoManager.hasPrivilege(user, object, SecurityInfoManager.READ, patientNo))) {
            return new CppTextLoader(caseManagementManager, securityInfoManager)
                    .load(request, user, patientNo, CaseManagementManager.IssueType.CONCERNS);
        }
        // Form-only access remains useful, but missing chart rights must not look like
        // an empty clinical history. Do not query clinical notes in this branch.
        return "Unavailable (chart access required)";
    }

    /** What the page shows in the fields that are not measurements. */
    private static Map<String, Object> recordValues(Properties stored, String today) {
        Map<String, Object> values = new HashMap<>();
        if (stored == null) {
            values.put("visitCod", today);
            return values;
        }
        Map.of("visitCod", "visitCod", "diagnosisVT", "Diagnosis", "subjective", "Subjective",
                "objective", "Objective", "assessment", "Assessment", "plan", "Plan")
                .forEach((field, column) -> values.put(field, stored.getProperty(column, "")));
        return values;
    }

    /** The measurements of the form, the last reading of each, and what is stored in or suggested for its fields. */
    private void addMeasurements(HttpServletRequest request, Map<String, Object> values, String formName,
            String patientNo, Properties stored, String today) {
        try (InputStream definition = request.getServletContext().getResourceAsStream("/form/" + formName + ".xml")) {
            if (definition == null) {
                throw new FileNotFoundException("no definition");
            }
            // deepcode ignore java/XXE: XXE protection applied internally via XmlUtils.createSecureJaxbSource()
            for (Object type : measurementTypeImportService.checkMeasurementTypes(definition, formName)) {
                addMeasurement(request, values, formName, patientNo, stored, today, (EctMeasurementTypesBean) type);
            }
        } catch (IOException unreadable) {
            logger.error("The definition of the form {} cannot be read ({})", formName,
                    unreadable.getClass().getSimpleName());
        }
    }

    private void addMeasurement(HttpServletRequest request, Map<String, Object> values, String formName,
            String patientNo, Properties stored, String today, EctMeasurementTypesBean measurement) {
        String type = measurement.getType();
        addLastData(measurement, patientNo);
        request.setAttribute(type, type);
        request.setAttribute(type + "Display", measurement.getTypeDisplayName());
        request.setAttribute(type + "Desc", measurement.getTypeDesc());
        request.setAttribute(type + "MeasuringInstrc", measurement.getMeasuringInstrc());
        request.setAttribute(type + "LastData", Objects.toString(measurement.getLastData(), ""));
        request.setAttribute(type + "LDDate", Objects.toString(measurement.getLastDateEntered(), ""));

        String date;
        String comments;
        if (stored != null) {
            date = stored.getProperty(type + DATE, "");
            comments = stored.getProperty(type + COMMENTS, "");
            values.put(type + VALUE, stored.getProperty(type + VALUE, ""));
            values.put(type + COMMENTS, comments);
        } else {
            // The Vascular Tracker has no field for these two, so it must not suggest a date for them.
            date = VT_FORM.equals(formName) && Set.of("iEx", "WHR").contains(type) ? "" : today;
            comments = "";
            values.put(type + VALUE, "");
        }
        values.put(type + DATE, date);
        request.setAttribute(type + DATE, date);
        request.setAttribute(type + COMMENTS, comments);
    }

    /**
     * A refused save shows what was typed, not the stored record. The page restores every
     * {@code formValues} entry into its field; dates and comments are also read as request attributes.
     */
    private static void showAsTyped(HttpServletRequest request, Map<String, Object> values,
            Map<String, String> submitted) {
        submitted.forEach((field, typed) -> {
            values.put(field, typed);
            if (field.endsWith(DATE) || field.endsWith(COMMENTS)) {
                request.setAttribute(field, typed);
            }
        });
    }

    String medicationLine(RxPrescriptionData.Prescription medication) {
        if (medication.getCdsCurrentness() == null)
            return (medication.getRxDate() == null ? "" : medication.getRxDate().toString())
                    + "    " + medication.getRxDisplay();
        String date = medicationDates.medicationStart(medication.getDrugId(), medication.getRxDate(),
                medication.getStartDateUnknown()).display();
        return date + "    " + RxPrescriptionData.getFullOutLine(medication.getSpecial());
    }

    /**
     * A matching bill with no date has an empty display date and still shows the Flu Shot line.
     * A null display date means no line. Only a failed lookup requires a warning.
     */
    private record FluShotHistory(String billingDate, boolean unavailable) {
    }

    private FluShotHistory fluShotHistory(String patientNo) {
        try {
            List<Object[]> billings = billingDao.findBillings(ConversionUtils.fromIntString(patientNo),
                    Arrays.asList("G590A", "G591A"));
            if (billings.isEmpty()) {
                return new FluShotHistory(null, false);
            }
            Billing billing = (Billing) billings.getFirst()[0];
            return new FluShotHistory(ConversionUtils.toDateString(billing.getBillingDate()), false);
        } catch (RuntimeException unreadable) {
            logger.error("The flu shots of the patient cannot be read from the bills{}",
                    LogSafe.exceptionTrace(unreadable));
            return new FluShotHistory(null, true);
        }
    }

    /** Called only after the form suffix is checked against the registered SetupForm table. */
    Properties loadFormRecord(String trustedFormName, String formId, String demographicNo) throws SQLException {
        if ("0".equals(formId)) return null;
        Properties props = new Properties();
        Map<String, String> row;
        try {
            row = encounterFormDao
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
        List<Measurement> measurements = measurementDao.findByIdTypeAndInstruction(Integer.parseInt(demo), mt.getType(), mt.getMeasuringInstrc());
        if (!measurements.isEmpty()) {
            Measurement measurement = measurements.iterator().next();
            mt.setLastData(measurement.getDataField());
            mt.setLastDateEntered(UtilDateUtilities.DateToString(measurement.getCreateDate(), "yyyy-MM-dd"));
        }
    }
}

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

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.app.mvc.PageSupport;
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
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.EctFindMeasurementTypeUtil;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * Reads the record, the patient's prefill and the measurements of an XML-defined form and shows its page.
 * {@link FrmSetupFormController} opens the form with it, and {@link FrmFormController} shows a refused
 * save again.
 */
@Service
public class SetupFormPageService {

    private static final String VT_FORM = "VTForm";

    private final SecurityInfoManager securityInfoManager;
    private final EncounterFormDao encounterFormDao;
    private final CdsTemporalReadService medicationDates;
    private final CaseManagementManager caseManagementManager;
    private final BillingDao billingDao;
    private final MeasurementDao measurementDao;

    public SetupFormPageService(SecurityInfoManager securityInfoManager, EncounterFormDao encounterFormDao,
            CdsTemporalReadService medicationDates, CaseManagementManager caseManagementManager,
            @Qualifier("billingBCDaoImpl") BillingDao billingDao, MeasurementDao measurementDao) {
        this.securityInfoManager = securityInfoManager;
        this.encounterFormDao = encounterFormDao;
        this.medicationDates = medicationDates;
        this.caseManagementManager = caseManagementManager;
        this.billingDao = billingDao;
        this.measurementDao = measurementDao;
    }

    /**
     * Shows the page of a measurement form, for a new record or a stored one. A refused save is shown
     * again the same way, with the values the clinician typed in place of the stored ones and the
     * refusal reasons (the {@code actionErrors} request attribute the page lists):
     * {@link FrmFormController} asks for that in the same request, before anything is written
     * (issue #4674).
     *
     * @param demo      the patient, whose record the caller already checked the right to open
     * @param formId    the record the form is opened from ({@code 0} for a new form)
     * @param formName  a registered SetupForm name the caller already validated
     * @param submitted typed values keyed as the page names its fields ({@code WTValue}, ...), or null
     * @return {@link PageSupport#NONE}: the page is forwarded to directly
     */
    // FindSecBugs PATH_TRAVERSAL_IN: the caller accepts only a registered form name of letters, digits and underscores, and PathValidationUtils keeps the file in the form directory. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "the caller accepts only a registered form name of letters, digits and underscores, and PathValidationUtils keeps the file in the form directory")
    String show(HttpServletRequest request, HttpServletResponse response, LoggedInInfo loggedInInfo, String demo,
            String formId, String formName, Map<String, String> submitted) throws IOException, ServletException {
        Map<String, Object> values = new HashMap<>();
        values.put("formId", formId);
        // An existing record must belong to the explicit patient before any clinical prefill.
        Properties currentRec;
        try {
            currentRec = loadFormRecord(formName, formId, demo);
        } catch (IllegalArgumentException foreignRecord) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid form patient or record");
            return PageSupport.NONE;
        } catch (SQLException lookupFailure) {
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Unable to read form record");
            return PageSupport.NONE;
        }
        Demographic patient = new DemographicData().getDemographic(loggedInInfo, demo);
        if (patient == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid form patient or record");
            return PageSupport.NONE;
        }
        request.setAttribute("formPatient", patient);
        request.setAttribute("formDemographicNo", demo);
        String ongoingConcerns = "";
        if (VT_FORM.equals(formName)) {
            if (securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", demo)
                    && securityInfoManager.hasPrivilege(loggedInInfo, "_eChart", "r", demo)
                    && securityInfoManager.hasPrivilege(loggedInInfo, "_casemgmt.notes", "r", demo)) {
                ongoingConcerns = new CppTextLoader(caseManagementManager, securityInfoManager)
                        .load(request, loggedInInfo, demo, CaseManagementManager.IssueType.CONCERNS);
            } else {
                // Form-only access remains useful, but missing chart rights must not look like
                // an empty clinical history. Do not query clinical notes in this branch.
                ongoingConcerns = "Unavailable (chart access required)";
            }
        }
        
        String today = UtilDateUtilities.DateToString(new Date(), "yyyy-MM-dd");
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
            values.put("visitCod", currentRec.getProperty("visitCod", ""));
            values.put("diagnosisVT", currentRec.getProperty("Diagnosis", ""));
            values.put("subjective", currentRec.getProperty("Subjective", ""));
            values.put("objective", currentRec.getProperty("Objective", ""));
            values.put("assessment", currentRec.getProperty("Assessment", ""));
            values.put("plan", currentRec.getProperty("Plan", ""));
        } else {
            values.put("visitCod", visitCod);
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
                    values.put(mt.getType() + "Value", currentRec.getProperty(mt.getType() + "Value", ""));
                    values.put(mt.getType() + "Date", currentRec.getProperty(mt.getType() + "Date", ""));
                    values.put(mt.getType() + "Comments", currentRec.getProperty(mt.getType() + "Comments", ""));
                    request.setAttribute(mt.getType() + "Date", currentRec.getProperty(mt.getType() + "Date", ""));
                    request.setAttribute(mt.getType() + "Comments", currentRec.getProperty(mt.getType() + "Comments", ""));
                } else {
                    // Set default values for new form entries
                    String initialDate = VT_FORM.equals(formName)
                            && ("iEx".equals(mt.getType()) || "WHR".equals(mt.getType())) ? "" : today;
                    values.put(mt.getType() + "Value", "");
                    values.put(mt.getType() + "Date", initialDate);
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
            MiscUtils.getLogger().debug("IO error.");
            MiscUtils.getLogger().debug("Error, file " + formName + ".xml not found.");
            MiscUtils.getLogger().debug("This file must be placed at www/form");
            MiscUtils.getLogger().error("Error", e);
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
        return PageSupport.NONE;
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
            List<Object[]> billings = billingDao.findBillings(ConversionUtils.fromIntString(demoNo),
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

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
 * Modifications by CARLOS Contributors, 2026: rewritten from Pregnancy2Action.java.
 */
package io.github.carlos_emr.carlos.commn.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormGroupDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.PregnancyFormsDao;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.commn.model.EFormGroup;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.form.FrmLabReq07Record;
import io.github.carlos_emr.carlos.form.FrmLabReq10Record;
import io.github.carlos_emr.carlos.form.FrmRecord;
import io.github.carlos_emr.carlos.form.FrmRecordFactory;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.LabelValueBean;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

/**
 * Helpers of the antenatal forms: laboratory requisitions, measurements and eForms of a pregnancy.
 *
 * <p>No address leads here, on purpose (#4694, #7034): most of these methods ask for no right, or for one that is not
 * checked for the patient, so each needs an authorization review before a page may call it.</p>
 *
 * @since 2026-12-31
 */
@Service
public class PregnancyFormService {

    /** Only these forms are saved; the name in the request must not load any other class. */
    private static final Set<String> FORMS = Set.of("BCAR", "BCAR2007", "BCAR2012", "BCAR2020");

    private static final String FORM_RIGHT = "_form";
    private static final String PATIENT = "demographicNo";
    /** Name of the value that tells whether something was saved. */
    private static final String RESULT = "result";
    /** Fields of the laboratory requisitions. */
    private static final String OTHER_TEST = "o_otherTests1";
    private static final String TICKED = "checked=\"checked\"";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final SecurityInfoManager securityInfoManager;
    private final AllergyDao allergyDao;
    private final DrugDao drugDao;
    private final MeasurementDao measurementDao;
    private final EFormDao eformDao;
    private final EFormGroupDao eformGroupDao;

    public PregnancyFormService(SecurityInfoManager securityInfoManager, @Qualifier("allergyDao") AllergyDao allergyDao,
            DrugDao drugDao, MeasurementDao measurementDao, EFormDao eformDao, EFormGroupDao eformGroupDao) {
        this.securityInfoManager = securityInfoManager;
        this.allergyDao = allergyDao;
        this.drugDao = drugDao;
        this.measurementDao = measurementDao;
        this.eformDao = eformDao;
        this.eformGroupDao = eformGroupDao;
    }

    public void getLatestFormIdByPregnancy(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String episodeId = request.getParameter("episodeId");
        Integer formId = 0;
        if (episodeId != null) {
            try {
                formId = PregnancyFormsDao.getLatestFormIdByPregnancy(Integer.parseInt(episodeId));
            } catch (NumberFormatException _) {
                // Such a pregnancy has no form.
            }
        }
        write(response, "formId", String.valueOf(formId));
    }

    /** Screening for group B streptococcus. */
    public void createGBSLabReq(HttpServletRequest request) throws SQLException {
        openLabRequisition(request, isChecked(request, "penicillin")
                ? Map.of(OTHER_TEST, "Vaginal Anal GBS w/ sensitivities", "o_otherTests2", "pt allergic to penicillin")
                : Map.of(OTHER_TEST, "Vaginal Anal GBS"));
    }

    public void createMCVLabReq(HttpServletRequest request) throws SQLException {
        Map<String, String> fields = new HashMap<>();
        if (isChecked(request, "ferritin")) {
            fields.put("b_ferritin", TICKED);
        }
        if (isChecked(request, "hb_electrophoresis")) {
            fields.put(OTHER_TEST, "Hb Electrophoresis");
        }
        openLabRequisition(request, fields);
    }

    /** Glucose challenge, with the tests that go along with it: blood count, urine and a repeat antibody screen. */
    public void createGCTLabReq(HttpServletRequest request) throws SQLException {
        Map<String, String> fields = new HashMap<>();
        if (isChecked(request, "hb")) {
            fields.put("h_cbc", TICKED);
        }
        if (isChecked(request, "urine")) {
            fields.put("m_urine", TICKED);
        }
        if (isChecked(request, "antibody")) {
            fields.put("i_repeatPrenatalAntibodies", TICKED);
        }
        if (isChecked(request, "glucose")) {
            fields.put(OTHER_TEST, "1 Hr 50gm GLUCOSE Screen");
        }
        openLabRequisition(request, fields);
    }

    /** Glucose tolerance test. */
    public void createGTTLabReq(HttpServletRequest request) throws SQLException {
        openLabRequisition(request, isChecked(request, "glucose") ? Map.of(OTHER_TEST, "2 Hr 75gm GLUCOSE Screen") : Map.of());
    }

    private static boolean isChecked(HttpServletRequest request, String box) {
        return "checked".equals(request.getParameter(box));
    }

    /** Puts a new requisition with these fields filled in into the session, where its form reads it. */
    private static void openLabRequisition(HttpServletRequest request, Map<String, String> fields) throws SQLException {
        String patient = request.getParameter(PATIENT);
        if (patient == null || !patient.matches("\\d+")) {
            String shown = LogSafe.sanitize(patient);
            MiscUtils.getLogger().warn("A laboratory requisition was asked for with the patient number {}", shown);
            return;
        }
        int demographicNo = Integer.parseInt(patient);
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
        String provider = user.getLoggedInProviderNo();
        boolean of2007 = "07".equals(CarlosProperties.getInstance().getProperty("onare_labreqver", "07"));
        Properties form;
        if (of2007) {
            FrmLabReq07Record requisition = new FrmLabReq07Record();
            form = requisition.getFormCustRecord(user, requisition.getFormRecord(user, demographicNo, 0), provider);
        } else {
            FrmLabReq10Record requisition = new FrmLabReq10Record();
            form = requisition.getFormCustRecord(requisition.getFormRecord(user, demographicNo, 0), provider);
        }
        form.putAll(fields);
        request.getSession().setAttribute((of2007 ? "labReq07" : "labReq10") + demographicNo, form); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep - demographicNo validated as numeric above
    }

    public void getAllergies(HttpServletRequest request, HttpServletResponse response) throws IOException {
        requireForms(request, SecurityInfoManager.READ);
        StringBuilder output = new StringBuilder();
        for (Allergy allergy : allergyDao.findActiveAllergies(Integer.parseInt(request.getParameter(PATIENT)))) {
            output.append(allergy.getDescription());
            if (allergy.getReaction() != null) {
                output.append(':').append(allergy.getReaction());
            }
            output.append('\n');
        }
        write(response, "allergies", output.toString().trim());
    }

    public void getMeds(HttpServletRequest request, HttpServletResponse response) throws IOException {
        requireForms(request, SecurityInfoManager.READ);
        StringBuilder output = new StringBuilder();
        for (Drug drug : drugDao.findByDemographicId(Integer.parseInt(request.getParameter(PATIENT)), false)) {
            if (drug.isArchived() || drug.isDeleted() || drug.isDiscontinued() || drug.isExpired()) {
                continue;
            }
            if (!output.isEmpty()) {
                output.append(',');
            }
            output.append(name(drug));
        }
        write(response, "meds", output.toString().trim());
    }

    private static String name(Drug drug) {
        if (drug.getBrandName() != null && !drug.getBrandName().isEmpty()) {
            return drug.getBrandName();
        }
        return drug.getCustomName() != null && !drug.getCustomName().isEmpty() ? drug.getCustomName() : drug.getSpecial();
    }

    /** Answers with the number of the saved form, or with {@code error}. */
    public void saveFormAjax(HttpServletRequest request, HttpServletResponse response) throws IOException {
        requireForms(request, SecurityInfoManager.WRITE);
        String formClass = request.getParameter("form_class");
        if (formClass == null || !FORMS.contains(formClass)) {
            String shown = LogSafe.sanitize(formClass);
            MiscUtils.getLogger().warn("A pregnancy form of the unknown kind {} was not saved", shown);
            write(response, RESULT, "error");
            return;
        }
        String saved;
        try {
            saved = String.valueOf(save(formClass, request));
        } catch (SQLException | RuntimeException failure) {
            MiscUtils.getLogger().error("Pregnancy form could not be saved: {}", LogSafe.exceptionTrace(failure));
            saved = "error";
        }
        write(response, RESULT, saved);
    }

    private static int save(String formClass, HttpServletRequest request) throws SQLException {
        FrmRecord form = new FrmRecordFactory().factory(formClass);
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
        String patient = request.getParameter("demographic_no");
        Properties fields = new Properties();
        if (request.getParameter("c_lastVisited") != null) {
            fields = form.getFormRecord(user, Integer.parseInt(patient), Integer.parseInt(request.getParameter("formId")));
            clearShownPage(fields, request);
        }
        for (String name : Collections.list(request.getParameterNames())) {
            fields.setProperty(name, request.getParameter(name));
        }
        fields.setProperty("provider_no", (String) request.getSession().getAttribute("user")); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): reads authenticated provider from own session (set by Login2Action post-auth)
        int id = form.saveFormRecord(fields);
        LogAction.addLog(user.getLoggedInProviderNo(), LogConst.ADD, formClass, String.valueOf(id), request.getRemoteAddr(), patient);
        return id;
    }

    /** A box that is not ticked is not sent, so the fields of the page that was shown start empty. */
    private static void clearShownPage(Properties fields, HttpServletRequest request) {
        String visited = request.getParameter("c_lastVisited");
        String page = (visited.length() > 3 ? visited.substring(0, 1) : visited) + "_";
        String common = request.getParameter("commonField") == null ? "&'" : request.getParameter("commonField");
        for (String name : fields.stringPropertyNames()) {
            if (name.startsWith(page) || (name.startsWith(common) && request.getParameterMap().containsKey(name))) {
                fields.remove(name);
            }
        }
    }

    public void getMeasurementsAjax(HttpServletRequest request, HttpServletResponse response) throws IOException {
        requireForms(request, SecurityInfoManager.READ);
        JsonResponseWriter.write(response, measurementDao.findByType(Integer.parseInt(request.getParameter(PATIENT)),
                request.getParameter("type")));
    }

    public void saveMeasurementAjax(HttpServletRequest request, HttpServletResponse response) throws IOException {
        requireForms(request, SecurityInfoManager.WRITE);
        Measurement measurement = new Measurement();
        measurement.setAppointmentNo(0);
        measurement.setComments("");
        measurement.setDataField(request.getParameter("value"));
        measurement.setDateObserved(Date.from(Instant.now()));
        measurement.setDemographicId(Integer.parseInt(request.getParameter(PATIENT)));
        measurement.setMeasuringInstruction("");
        measurement.setProviderNo(LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo());
        measurement.setType(request.getParameter("type"));
        measurementDao.persist(measurement);
        write(response, RESULT, "success");
    }

    /**
     * The latest results of the first antenatal record.
     *
     * <p>Tests of that record and their LOINC or laboratory codes, as far as they are known: hemoglobin (718-7), HIV
     * (X50045 of public health, entered by hand; HIV serology is GDML:HIV), MCV (787-2), ABO (GDML 4490, "Blood Group",
     * a text that includes RH), RH (10331-7), PAP smear (GDML:GY04), antibody screen (perhaps 8061-4; GDML:4482),
     * gonorrhea, rubella (perhaps 25514-1), chlamydia (urine, GDML:CHLD), HbsAG (5196-1, GDML:HB1), urine culture, VDRL
     * (X100666 of public health) and sickle cell.</p>
     */
    public void getAR1Labs(HttpServletRequest request, HttpServletResponse response) throws IOException {
        int patient = Integer.parseInt(request.getParameter(PATIENT));
        ArrayNode latest = objectMapper.createArrayNode();
        for (String type : List.of("HEMO", "MCV")) {
            measurementDao.findByType(patient, type).stream().findFirst()
                    .ifPresent(result -> latest.add(objectMapper.<JsonNode>valueToTree(result)));
        }
        JsonResponseWriter.write(response, latest);
    }

    /** Opens a new eForm by its name, for example the one for prenatal screening. */
    public void loadEformByName(HttpServletRequest request, HttpServletResponse response) throws IOException {
        EForm eform = eformDao.findByName(request.getParameter("name"));
        if (eform == null) {
            response.sendRedirect("/pregnancy/eform_not_found.jsp");
            return;
        }
        String appointment = request.getParameter("appointmentNo") == null ? "0" : request.getParameter("appointmentNo");
        response.sendRedirect("/eform/efmformadd_data?fid=" + eform.getId() + "&demographic_no=" + request.getParameter(PATIENT)
                + "&appointment=" + appointment);
    }

    public void getEformsByGroupAjax(HttpServletRequest request, HttpServletResponse response) throws IOException {
        JsonResponseWriter.write(response, getEformsByGroup(request.getParameter("name")));
    }

    /** The names and numbers of the eForms of a group. */
    public List<LabelValueBean> getEformsByGroup(String name) {
        List<LabelValueBean> results = new ArrayList<>();
        for (EFormGroup item : eformGroupDao.getByGroupName(name)) {
            EForm eform = item.getFormId() > 0 ? eformDao.find(item.getFormId()) : null;
            if (eform != null) {
                results.add(new LabelValueBean(eform.getFormName(), String.valueOf(item.getFormId())));
            }
        }
        return results;
    }

    private void requireForms(HttpServletRequest request, String level) {
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), FORM_RIGHT, level, null)) {
            throw new SecurityException("missing required sec object (" + FORM_RIGHT + ")");
        }
    }

    private static void write(HttpServletResponse response, String label, String value) throws IOException {
        JsonResponseWriter.write(response, new LabelValueBean(label, value));
    }
}

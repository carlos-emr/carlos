/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionExtDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.WorkFlowDao;
import io.github.carlos_emr.carlos.commn.dao.forms.ClinicalFormDao;
import io.github.carlos_emr.carlos.form.model.clinical.FormDischargeSummary;
import io.github.carlos_emr.carlos.form.web.FormPageRequest;
import io.github.carlos_emr.carlos.form.web.RhAndGrowthFormPageAssembler;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.nio.file.Path;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The heading of a saved Discharge Summary and of its print page. The summary goes to another provider, who calls
 * or faxes the number at its top, so it must be this clinic's own number or none.
 */
@DisplayName("Discharge Summary heading")
@Tag("integration")
@Tag("form")
class DischargeSummaryClinicHeadingJspIntegrationTest {

    private static final String FORM = "/WEB-INF/jsp/form/formDischargeSummary.jsp";
    private static final String PRINT = "/WEB-INF/jsp/form/formDischargeSummaryPrint.jsp";

    @TempDir
    static Path directory;
    private static final ClinicDAO clinics = mock(ClinicDAO.class);
    private static RhAndGrowthFormPageAssembler assembler;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        var properties = new Properties();
        properties.setProperty("clientName", "FAKE, Patient");
        var saved = ClinicalFormValues.fromProperties(ClinicalForms.DISCHARGE_SUMMARY, properties);
        saved.bindHeader(1001, 999998, null, new Date());
        ReflectionTestUtils.setField(saved, "id", 7L);
        ClinicalFormDao forms = mock(ClinicalFormDao.class);
        when(forms.findForPatient(FormDischargeSummary.class, 1001, 7)).thenReturn(saved);
        DemographicManager demographics = mock(DemographicManager.class);
        ClinicalFormService service = new ClinicalFormService(
                forms, demographics, mock(SecurityInfoManager.class), clinics, mock(ProviderDataDao.class),
                mock(ProfessionalSpecialistDao.class), mock(DemographicDao.class), mock(ProgramDao.class),
                mock(AdmissionDao.class), mock(AllergyDao.class), mock(CaseManagementIssueDAO.class), mock(DrugDao.class));
        assembler = new RhAndGrowthFormPageAssembler(
                mock(WorkFlowDao.class),
                mock(DemographicDao.class),
                mock(MeasurementDao.class),
                mock(ProviderDataDao.class),
                mock(PreventionDao.class),
                mock(PreventionExtDao.class),
                mock(PartialDateDao.class),
                mock(Growth0To36FormService.class),
                service,
                clinics);
        server = JspRenderServer.builder(directory).jsp(FORM, PRINT).grantRole("doctor", "x")
                .bean(ClinicalFormService.class, service).bean(ClinicDAO.class, clinics)
                .bean(DemographicManager.class, demographics)
                .bean(DemographicExtDao.class, mock(DemographicExtDao.class)).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) server.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {FORM, PRINT})
    void shouldShowTheClinicsOwnNameAndNumbers_onBothPages(String page) throws Exception {
        clinic("FAKE <b>Clinic</b>", "604-555-0101", "604-555-0102");

        assertThat(open(page)).contains("FAKE <b>Clinic</b>", "(ph) 604-555-0101", "(fax) 604-555-0102", "FAKE, Patient")
                .doesNotContain("Sherbourne", "416-324", "Infirmary Name");
    }

    @ParameterizedTest
    @ValueSource(strings = {FORM, PRINT})
    void shouldShowNoNumber_whenTheClinicHasNone(String page) throws Exception {
        clinic("FAKE Clinic", "", null);

        assertThat(open(page)).contains("FAKE Clinic", "FAKE, Patient").doesNotContain("(ph)", "(fax)", "Sherbourne", "null");
    }

    @ParameterizedTest
    @ValueSource(strings = {FORM, PRINT})
    void shouldOpen_whenTheClinicIsNotRecorded(String page) throws Exception {
        when(clinics.getClinic()).thenReturn(null);

        assertThat(open(page)).contains("FAKE, Patient").doesNotContain("(ph)", "(fax)", "Sherbourne");
    }

    private static void clinic(String name, String phone, String fax) {
        Clinic clinic = new Clinic();
        clinic.setId(1);
        clinic.setClinicName(name);
        clinic.setClinicPhone(phone);
        clinic.setClinicFax(fax);
        when(clinics.getClinic()).thenReturn(clinic);
    }

    /** What the reader sees: the text of the page and the values of its fields. */
    private static String open(String page) throws Exception {
        String view = FORM.equals(page) ? "formDischargeSummary" : "formDischargeSummaryPrint";
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        var model = assembler.resolve(new FormPageRequest(
                user, view, 1001, 7, false, "", Locale.ENGLISH, Map.of(), null, "doctor")).orElseThrow().pageModel();
        var document = server.request(page).parameter("demographic_no", "1001").parameter("formId", "7").render(request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
            request.setAttribute("page", model);
        }).assertOk().document();
        return document.body().text() + " " + document.select("input").eachAttr("value");
    }
}

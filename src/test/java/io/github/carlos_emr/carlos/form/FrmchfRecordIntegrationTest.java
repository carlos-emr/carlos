/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.forms.ClinicalFormDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.form.model.clinical.FormChf;
import io.github.carlos_emr.carlos.form.web.ClinicalPartAFormPageAssembler;
import io.github.carlos_emr.carlos.form.web.FormPageAssemblerSupport;
import io.github.carlos_emr.carlos.form.web.FormPageRequest;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.file.Path;
import java.util.Date;
import java.util.Properties;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@Tag("integration")
@Tag("form")
class FrmchfRecordIntegrationTest {

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "M, M",
            "male, M",
            "F, F",
            " Female , F",
            "U, ''",
            "X, ''",
            "0, ''",
            "'', ''",
            "NULL, ''"
    })
    void shouldNormalizeSexCode_forRecognizedValuesOnly(String raw, String expected) {
        assertThat(FrmchfRecord.normalizeSex(raw)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "F, M, true",
            "M, F, true",
            "'', M, true",
            "0, M, true",
            "M, M, false",
            "F, F, false",
            "F, U, false",
            "M, '', false",
            "F, NULL, false"
    })
    void shouldFlagSexVerification_whenRecordSexDisagreesWithValidChartSex(
            String recordSex, String chartSex, boolean expected) {
        assertThat(FrmchfRecord.needsSexVerification(recordSex, chartSex)).isEqualTo(expected);
    }

    @Test
    void shouldPreserveStoredSexAndExposeChartSex_whenOpeningNewAndReopenedChfRecords(@TempDir Path directory) throws Exception {
        Demographic chartPatient = new Demographic();
        chartPatient.setDemographicNo(42);
        chartPatient.setLastName("FAKE-CHF");
        chartPatient.setFirstName("Patient");
        chartPatient.setSex("M");
        chartPatient.setYearOfBirth("1966");
        chartPatient.setMonthOfBirth("01");
        chartPatient.setDateOfBirth("02");

        DemographicManager demographicManager = mock(DemographicManager.class);
        when(demographicManager.getDemographic(any(), eq(42))).thenReturn(chartPatient);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);

        ClinicalFormDao formDao = mock(ClinicalFormDao.class);
        when(formDao.findForPatient(FormChf.class, 42, 7)).thenReturn(savedChf(7, "F", "33"));
        when(formDao.findForPatient(FormChf.class, 42, 8)).thenReturn(savedChf(8, "M", "44"));

        ClinicalFormService clinicalService = new ClinicalFormService(
                formDao, demographicManager, security,
                mock(ClinicDAO.class), mock(ProviderDataDao.class), mock(ProfessionalSpecialistDao.class),
                mock(DemographicDao.class), mock(ProgramDao.class), mock(AdmissionDao.class),
                mock(AllergyDao.class), mock(CaseManagementIssueDAO.class), mock(DrugDao.class));

        LoggedInInfo actor = new LoggedInInfo();
        actor.setLoggedInProvider(new Provider("999998"));

        try (var spring = mockStatic(SpringUtils.class)) {
            spring.when(() -> SpringUtils.getBean(ClinicalFormService.class)).thenReturn(clinicalService);
            spring.when(() -> SpringUtils.getBean(DemographicManager.class)).thenReturn(demographicManager);
            spring.when(() -> SpringUtils.getBean(DemographicExtDao.class)).thenReturn(mock(DemographicExtDao.class));

            var record = new FrmchfRecord();
            var fresh = record.getFormRecord(actor, 42, 0);
            assertThat(fresh.getProperty("sex")).isEqualTo("M");
            assertThat(fresh.getProperty(FrmchfRecord.CHART_SEX_PROPERTY)).isEqualTo("M");

            var corrupted = record.getFormRecord(actor, 42, 7);
            assertThat(corrupted.getProperty("sex")).isEqualTo("F");
            assertThat(corrupted.getProperty("eGFR1")).isEqualTo("33");
            assertThat(corrupted.getProperty(FrmchfRecord.CHART_SEX_PROPERTY)).isEqualTo("M");

            var clean = record.getFormRecord(actor, 42, 8);
            assertThat(clean.getProperty("sex")).isEqualTo("M");
            assertThat(clean.getProperty("eGFR1")).isEqualTo("44");
            assertThat(clean.getProperty(FrmchfRecord.CHART_SEX_PROPERTY)).isEqualTo("M");
        }

        ClinicalPartAFormPageAssembler chfAssembler = new ClinicalPartAFormPageAssembler(
                clinicalService, mock(DemographicDao.class), mock(ProviderDao.class));
        try (var server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/form/formchf.jsp")
                .grantRole("doctor", "x")
                .bean(ClinicalFormService.class, clinicalService)
                .bean(DemographicManager.class, demographicManager)
                .bean(DemographicExtDao.class, mock(DemographicExtDao.class))
                .start()) {

            var corruptedPage = server.request("/WEB-INF/jsp/form/formchf.jsp")
                    .parameter("demographic_no", "42")
                    .parameter("formId", "7")
                    .render(request -> {
                        signIn(request);
                        FormPageRequest formRequest = new FormPageRequest(
                                LoggedInInfo.getLoggedInInfoFromSession(request),
                                "formchf",
                                42,
                                7,
                                false,
                                JspRenderServer.CONTEXT_PATH,
                                request.getLocale(),
                                FormPageAssemblerSupport.extractRequestParameters(request),
                                null,
                                "doctor");
                        request.setAttribute("page", chfAssembler.resolve(formRequest).orElseThrow().pageModel());
                    })
                    .assertOk()
                    .document();
            assertThat(corruptedPage.select("[data-chf-sex-discrepancy=true]")).hasSize(1);
            assertThat(corruptedPage.selectFirst("form").attr("data-chart-sex")).isEqualTo("M");
            assertThat(corruptedPage.selectFirst("input[name=sex]").val()).isEqualTo("F");
            assertThat(corruptedPage.selectFirst("input[name=eGFR1]").val()).isEqualTo("33");

            var cleanPage = server.request("/WEB-INF/jsp/form/formchf.jsp")
                    .parameter("demographic_no", "42")
                    .parameter("formId", "8")
                    .render(request -> {
                        signIn(request);
                        FormPageRequest formRequest = new FormPageRequest(
                                LoggedInInfo.getLoggedInInfoFromSession(request),
                                "formchf",
                                42,
                                8,
                                false,
                                JspRenderServer.CONTEXT_PATH,
                                request.getLocale(),
                                FormPageAssemblerSupport.extractRequestParameters(request),
                                null,
                                "doctor");
                        request.setAttribute("page", chfAssembler.resolve(formRequest).orElseThrow().pageModel());
                    })
                    .assertOk()
                    .document();
            assertThat(cleanPage.select("[data-chf-sex-discrepancy=true]")).isEmpty();
            assertThat(cleanPage.selectFirst("form").attr("data-chart-sex")).isEqualTo("M");
            assertThat(cleanPage.selectFirst("input[name=sex]").val()).isEqualTo("M");
            assertThat(cleanPage.selectFirst("input[name=eGFR1]").val()).isEqualTo("44");
        }
    }

    private static FormChf savedChf(int id, String sex, String egfr1) {
        Properties props = new Properties();
        props.setProperty("pName", "FAKE-CHF, Patient");
        props.setProperty("birthDate", "1966/01/02");
        props.setProperty("sex", sex);
        props.setProperty("creat1", "150");
        props.setProperty("eGFR1", egfr1);
        FormChf form = ClinicalFormValues.fromProperties(ClinicalForms.CHF, props);
        form.bindHeader(42, 999998, null, new Date());
        ReflectionTestUtils.setField(form, "id", id);
        return form;
    }

    private static void signIn(HttpServletRequest request) {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "999998");
        var login = new LoggedInInfo();
        login.setLoggedInProvider(new Provider("999998"));
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
    }
}

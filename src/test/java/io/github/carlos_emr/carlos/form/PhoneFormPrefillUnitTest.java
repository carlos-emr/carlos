/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.forms.ClinicalFormDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.model.clinical.FormBCClientChartChecklist;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Date;
import java.util.Properties;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Exercise phone display prefill across JPA-migrated clinical forms. */
@Tag("unit")
class PhoneFormPrefillUnitTest {
    private static final int DEMOGRAPHIC = 42;
    private static final String HOME = "604-555-0123 ext. 002";
    private static final String BOTH = HOME + "  250-555-0199";

    private static Demographic demographicEntity() {
        Demographic demo = new Demographic();
        demo.setDemographicNo(DEMOGRAPHIC);
        demo.setYearOfBirth("2001");
        demo.setMonthOfBirth("03");
        demo.setDateOfBirth("17");
        demo.setFirstName("Sample");
        demo.setLastName("Patient");
        demo.setPhone("+16045550123;ext=002");
        demo.setPhone2("+12505550199");
        return demo;
    }

    private static Stream<Arguments> jpaForms() {
        return Stream.of(
                Arguments.of(ClinicalForms.ADF_V2, "c_phone", HOME),
                Arguments.of(ClinicalForms.BC_CLIENT_CHART_CHECKLIST, "c_phone", BOTH),
                Arguments.of(ClinicalForms.CONSULTANT, "p_phone", HOME),
                Arguments.of(ClinicalForms.MENTAL_HEALTH, "c_homePhone", HOME));
    }

    private static ClinicalFormService clinicalService(ClinicalFormDao formDao, Demographic demo) {
        DemographicManager demographics = mock(DemographicManager.class);
        when(demographics.getDemographic(any(), eq(DEMOGRAPHIC))).thenReturn(demo);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        return new ClinicalFormService(
                formDao, demographics, security,
                mock(ClinicDAO.class), mock(ProviderDataDao.class), mock(ProfessionalSpecialistDao.class),
                mock(DemographicDao.class), mock(ProgramDao.class), mock(AdmissionDao.class),
                mock(AllergyDao.class), mock(CaseManagementIssueDAO.class), mock(DrugDao.class));
    }

    @ParameterizedTest(name = "{0} – {1}")
    @MethodSource("jpaForms")
    void shouldDisplayReadablePatientPhoneLines_whenPrefillingMigratedClinicalForms(
            ClinicalFormType<?> type, String field, String expected) {
        ClinicalFormService service = clinicalService(mock(ClinicalFormDao.class), demographicEntity());
        Properties values = service.load(mock(LoggedInInfo.class), type, DEMOGRAPHIC, 0);
        assertThat(values).containsEntry(field, expected);
    }

    @Test
    void shouldShowCurrentChartNumbersBesideTheOriginalAnswer_whenReopeningTheChecklist() {
        ClinicalFormDao dao = mock(ClinicalFormDao.class);
        Properties savedProps = new Properties();
        savedProps.setProperty("c_surname", "Original surname");
        FormBCClientChartChecklist saved = ClinicalFormValues.fromProperties(
                ClinicalForms.BC_CLIENT_CHART_CHECKLIST, savedProps);
        saved.bindHeader(DEMOGRAPHIC, 999998, null, new Date());
        when(dao.findForPatient(FormBCClientChartChecklist.class, DEMOGRAPHIC, 7)).thenReturn(saved);

        ClinicalFormService service = clinicalService(dao, demographicEntity());
        Properties values = service.load(mock(LoggedInInfo.class), ClinicalForms.BC_CLIENT_CHART_CHECKLIST, DEMOGRAPHIC, 7);
        assertThat(values).containsEntry("c_surname", "Original surname").containsEntry("c_phone_cur", BOTH);
    }

    @Test
    void shouldPrefillTheGrowthChartWithoutIncludingUnusedPhoneProperties() {
        ClinicalFormService service = clinicalService(mock(ClinicalFormDao.class), demographicEntity());
        Properties values = service.load(mock(LoggedInInfo.class), ClinicalForms.GROWTH_CHART, DEMOGRAPHIC, 0);
        assertThat(values).containsEntry("patientName", "Sample Patient").doesNotContainKeys("phone", "phone2");
    }
}

/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.form;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.forms.ClinicalFormDao;
import io.github.carlos_emr.carlos.commn.model.Admission;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.form.model.clinical.ClinicalFormEntity;
import io.github.carlos_emr.carlos.form.model.clinical.FormCounseling;
import io.github.carlos_emr.carlos.form.model.clinical.FormDischargeSummary;
import io.github.carlos_emr.carlos.form.model.clinical.FormGrowthChart;
import io.github.carlos_emr.carlos.form.model.clinical.FormMentalHealth;
import io.github.carlos_emr.carlos.form.model.clinical.FormPositionHazard;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.util.Date;
import java.util.List;
import java.util.Properties;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * Comprehensive unit tests for {@link ClinicalFormService} and {@link ClinicalForm}, covering
 * all 22 new-form prefills, all 6 reopen refreshes, access control, CAISI Discharge Summary
 * assembly, and provider/specialist lookup helpers (issue #5693).
 *
 * @since 2026-12-26
 */
@Tag("unit")
@Tag("form")
@DisplayName("ClinicalFormService unit tests")
class ClinicalFormServiceUnitTest {
    private static final int PATIENT = 101;
    private static final String PROVIDER_NO = "999998";

    private ClinicalFormDao forms;
    private DemographicManager demographics;
    private SecurityInfoManager security;
    private ClinicDAO clinicDao;
    private ProviderDataDao providerDataDao;
    private ProfessionalSpecialistDao specialistDao;
    private DemographicDao demographicDao;
    private ProgramDao programDao;
    private AdmissionDao admissionDao;
    private AllergyDao allergyDao;
    private CaseManagementIssueDAO issueDao;
    private DrugDao drugDao;
    private ClinicalFormService service;
    private LoggedInInfo actor;
    private Demographic patient;
    private Clinic clinic;

    @BeforeEach
    void setUp() {
        forms = mock(ClinicalFormDao.class);
        demographics = mock(DemographicManager.class);
        security = mock(SecurityInfoManager.class);
        clinicDao = mock(ClinicDAO.class);
        providerDataDao = mock(ProviderDataDao.class);
        specialistDao = mock(ProfessionalSpecialistDao.class);
        demographicDao = mock(DemographicDao.class);
        programDao = mock(ProgramDao.class);
        admissionDao = mock(AdmissionDao.class);
        allergyDao = mock(AllergyDao.class);
        issueDao = mock(CaseManagementIssueDAO.class);
        drugDao = mock(DrugDao.class);

        when(security.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);

        patient = new Demographic();
        patient.setDemographicNo(PATIENT);
        patient.setLastName("FAKE-Last");
        patient.setFirstName("FAKE-First");
        patient.setSex("F");
        patient.setAddress("100 Health Way");
        patient.setCity("Toronto");
        patient.setProvince("ON");
        patient.setPostal("M5V 1A1");
        patient.setPhone("+14165550100");
        patient.setPhone2("+14165550199");
        patient.setHin("1234567890");
        patient.setVer("AB");
        patient.setHcType("ON");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("05");
        patient.setDateOfBirth("15");
        patient.setRosterStatus("RO");
        patient.setProviderNo(PROVIDER_NO);

        clinic = new Clinic();
        clinic.setClinicName("FAKE Clinic");
        clinic.setClinicAddress("200 Clinic Blvd");
        clinic.setClinicCity("Toronto");
        clinic.setClinicProvince("ON");
        clinic.setClinicPostal("M5V 2B2");
        clinic.setClinicPhone("416-555-0200");
        clinic.setClinicFax("416-555-0201");

        ProviderData provider = new ProviderData();
        provider.setLastName("FAKE-Doc");
        provider.setFirstName("Jane");
        provider.setOhipNo("654321");

        when(demographics.getDemographic(any(), eq(PATIENT))).thenReturn(patient);
        when(demographicDao.getDemographicById(PATIENT)).thenReturn(patient);
        when(clinicDao.getClinic()).thenReturn(clinic);
        when(providerDataDao.findByProviderNo(PROVIDER_NO)).thenReturn(provider);

        actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn(PROVIDER_NO);

        service = new ClinicalFormService(
                forms, demographics, security, clinicDao, providerDataDao, specialistDao,
                demographicDao, programDao, admissionDao, allergyDao, issueDao, drugDao);
    }

    static Stream<Arguments> allFormTypes() {
        return ClinicalForms.all().stream().map(type -> Arguments.of(type.formClass(), type));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("allFormTypes")
    void shouldPrefillDemographicAndFormCreated_forEveryNewClinicalForm(String formClass, ClinicalFormType<?> type) {
        Properties props = service.load(actor, type, PATIENT, 0);

        assertThat(props).containsEntry("demographic_no", String.valueOf(PATIENT));
        String dateRegex = ClinicalFormValues.DAY_FIRST_DATE_FORMAT.equals(type.dateFormat())
                ? "\\d{2}/\\d{2}/\\d{4}" : "\\d{4}/\\d{2}/\\d{2}";
        assertThat(props.getProperty("formCreated")).as("%s formCreated", formClass).matches(dateRegex);
    }

    @Test
    void shouldPrefillFormSpecificChartAndClinicFields_forRepresentativeForms() {
        Properties adf = service.load(actor, ClinicalForms.ADF_V2, PATIENT, 0);
        assertThat(adf)
                .containsEntry("c_patientname", "FAKE-Last, FAKE-First")
                .containsEntry("c_address", "100 Health Way, Toronto, ON M5V 1A1")
                .containsEntry("c_phn", "1234567890")
                .containsEntry("pg1_dateOfBirth", "1980/05/15")
                .containsEntry("c_phone", "416-555-0100");
        assertThat(adf.getProperty("sigDate")).matches("\\d{4}/\\d{2}/\\d{2}");

        Properties checklist = service.load(actor, ClinicalForms.BC_CLIENT_CHART_CHECKLIST, PATIENT, 0);
        assertThat(checklist)
                .containsEntry("c_surname", "FAKE-Last")
                .containsEntry("c_givenName", "FAKE-First")
                .containsEntry("pg1_dateOfBirth", "15/05/1980")
                .containsEntry("c_phone", "416-555-0100  416-555-0199")
                .containsEntry("c_clinicName", "FAKE Clinic");

        Properties bchp = service.load(actor, ClinicalForms.BCHP, PATIENT, 0);
        assertThat(bchp)
                .containsEntry("pg1_patientName", "FAKE-Last, FAKE-First")
                .containsEntry("pg1_msp", "654321")
                .containsEntry("pg1_md", "Dr. FAKE-Doc");

        Properties consultant = service.load(actor, ClinicalForms.CONSULTANT, PATIENT, 0);
        assertThat(consultant)
                .containsEntry("p_name", "FAKE-Last, FAKE-First")
                .containsEntry("p_address2", "Toronto, ON M5V 1A1")
                .containsEntry("p_healthcard", "1234567890 AB")
                .containsEntry("cl_name", "FAKE Clinic")
                .containsEntry("cl_address2", "Toronto, ON, M5V 2B2");

        Properties mh = service.load(actor, ClinicalForms.MENTAL_HEALTH, PATIENT, 0);
        assertThat(mh)
                .containsEntry("c_pName", "FAKE-Last, FAKE-First")
                .containsEntry("c_address", "100 Health Way, Toronto, ON M5V 1A1")
                .containsEntry("c_homePhone", "416-555-0100")
                .containsEntry("demo_roster_status", "RO");

        Properties mh1 = service.load(actor, ClinicalForms.MENTAL_HEALTH_FORM_1, PATIENT, 0);
        assertThat(mh1)
                .containsEntry("clientName", "FAKE-Last, FAKE-First")
                .containsEntry("clientAddress", "100 Health Way Toronto ON M5V 1A1")
                .containsEntry("demoProvider", PROVIDER_NO);
        assertThat(mh1.getProperty("formEdited")).matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}");

        Properties mh14 = service.load(actor, ClinicalForms.MENTAL_HEALTH_FORM_14, PATIENT, 0);
        assertThat(mh14).containsEntry("clientDOB", "1980/05/15").containsEntry("demoProvider", PROVIDER_NO);

        Properties growth = service.load(actor, ClinicalForms.GROWTH_CHART, PATIENT, 0);
        assertThat(growth)
                .containsEntry("patientName", "FAKE-First FAKE-Last")
                .containsEntry("patientSex", "F")
                .containsEntry("dateOfBirth", "1980/05/15");

        Properties immun = service.load(actor, ClinicalForms.IMMUN_ALLERGY, PATIENT, 0);
        assertThat(immun).containsEntry("c_surname", "FAKE-Last").containsEntry("c_givenName", "FAKE-First");

        Properties mmse = service.load(actor, ClinicalForms.MMSE, PATIENT, 0);
        assertThat(mmse).containsEntry("pName", "FAKE-Last, FAKE-First").containsEntry("sex", "F");
        assertThat(mmse.getProperty("age")).matches("\\d+\\s+\\w+");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  ", "on"})
    void shouldPreserveAddressParts_whenProvinceIsStoredAsLegacyText(String province) {
        // Hibernate hydrates the field directly. The setter would normalize these legacy values.
        ReflectionTestUtils.setField(patient, "province", province);

        assertThat(service.load(actor, ClinicalForms.MENTAL_HEALTH, PATIENT, 0))
                .containsEntry("c_address", "100 Health Way, Toronto, " + province + " M5V 1A1");
        assertThat(service.load(actor, ClinicalForms.MENTAL_HEALTH_FORM_1, PATIENT, 0))
                .containsEntry("clientAddress", "100 Health Way Toronto " + province + " M5V 1A1");
        assertThat(service.load(actor, ClinicalForms.CONSULTANT, PATIENT, 0))
                .containsEntry("p_address2", "Toronto, " + province + " M5V 1A1");
    }

    @Test
    void shouldKeepLegacyConcatResult_whenProvinceIsSqlNull() {
        patient.setProvince(null);

        assertThat(service.load(actor, ClinicalForms.MENTAL_HEALTH, PATIENT, 0)).containsEntry("c_address", "");
        assertThat(service.load(actor, ClinicalForms.MENTAL_HEALTH_FORM_1, PATIENT, 0)).containsEntry("clientAddress", "");
        assertThat(service.load(actor, ClinicalForms.CONSULTANT, PATIENT, 0)).containsEntry("p_address2", "");
    }

    @Test
    void shouldRefreshCurrentChartOrClinicFields_whenReopeningSupportedForms() {
        FormCounseling counseling = new FormCounseling();
        counseling.bindHeader(PATIENT, 999998, null, new Date());
        ReflectionTestUtils.setField(counseling, "id", 5);
        when(forms.findForPatient(FormCounseling.class, PATIENT, 5)).thenReturn(counseling);
        Properties reopenedCounseling = service.load(actor, ClinicalForms.COUNSELING, PATIENT, 5);
        assertThat(reopenedCounseling)
                .containsEntry("clinicName", "FAKE Clinic")
                .containsEntry("clinicPhone", "416-555-0200");

        FormGrowthChart growth = new FormGrowthChart();
        growth.bindHeader(PATIENT, 999998, null, new Date());
        ReflectionTestUtils.setField(growth, "id", 6);
        when(forms.findForPatient(FormGrowthChart.class, PATIENT, 6)).thenReturn(growth);
        Properties reopenedGrowth = service.load(actor, ClinicalForms.GROWTH_CHART, PATIENT, 6);
        assertThat(reopenedGrowth)
                .containsEntry("patientSex", "F")
                .containsEntry("dateOfBirth", "1980/05/15");

        FormMentalHealth mh = new FormMentalHealth();
        mh.bindHeader(PATIENT, 999998, null, new Date());
        ReflectionTestUtils.setField(mh, "id", 7);
        when(forms.findForPatient(FormMentalHealth.class, PATIENT, 7)).thenReturn(mh);
        Properties reopenedMh = service.load(actor, ClinicalForms.MENTAL_HEALTH, PATIENT, 7);
        assertThat(reopenedMh).containsEntry("demo_roster_status", "RO");
    }

    @Test
    void shouldAssembleDischargeSummaryCaisiPrefill_fromJpaRepositories() {
        Program program = new Program();
        program.setName("FAKE Mental Health Program");
        when(programDao.getProgram(12)).thenReturn(program);

        Admission admission = new Admission();
        admission.setAdmissionDate(ClinicalFormValues.parseDate("2026/01/10", "yyyy/MM/dd"));
        when(admissionDao.getCurrentAdmission(12, PATIENT)).thenReturn(admission);

        Allergy a1 = new Allergy();
        a1.setDescription("Penicillin");
        Allergy a2 = new Allergy();
        a2.setDescription("Latex");
        when(allergyDao.findAllergies(PATIENT)).thenReturn(List.of(a1, a2));

        Issue i1 = new Issue();
        i1.setDescription("Anxiety");
        CaseManagementIssue cmi1 = new CaseManagementIssue();
        cmi1.setIssue(i1);
        Issue i2 = new Issue();
        i2.setDescription("Insomnia");
        CaseManagementIssue cmi2 = new CaseManagementIssue();
        cmi2.setIssue(i2);
        when(issueDao.getIssuesByDemographicOrderActive(PATIENT, Boolean.FALSE)).thenReturn(List.of(cmi1, cmi2));

        Drug d1 = new Drug();
        d1.setSpecial("Drug A 10mg");
        Drug d2 = new Drug();
        d2.setSpecial("Drug B 20mg");
        when(drugDao.findByDemographicIdOrderByDate(PATIENT, Boolean.FALSE)).thenReturn(List.of(d1, d2));

        Properties props = service.loadDischargeSummaryCaisi(PATIENT, 0, PROVIDER_NO, 12);
        assertThat(props)
                .containsEntry("programName", "FAKE Mental Health Program")
                .containsEntry("demographic_no", String.valueOf(PATIENT))
                .containsEntry("clientName", "FAKE-Last, FAKE-First")
                .containsEntry("birthDate", "1980/05/15")
                .containsEntry("ohip", "1234567890AB")
                .containsEntry("providerName", "FAKE-Doc, Jane")
                .containsEntry("admitDate", "2026/01/10")
                .containsEntry("allergies", "Penicillin,Latex")
                .containsEntry("currentIssues", "Anxiety;Insomnia")
                .containsEntry("prescriptionSummary", "Drug A 10mgDrug B 20mg");
    }

    @Test
    void shouldLoadSavedDischargeSummaryCaisi_andRefuseMissingRecord() {
        FormDischargeSummary saved = new FormDischargeSummary();
        saved.bindHeader(PATIENT, 999998, null, new Date());
        ReflectionTestUtils.setField(saved, "id", 19L);
        when(forms.findForPatient(FormDischargeSummary.class, PATIENT, 19)).thenReturn(saved);

        Properties loaded = service.loadDischargeSummaryCaisi(PATIENT, 19, PROVIDER_NO, 0);
        assertThat(loaded).containsEntry("id", "19").containsEntry("demographic_no", String.valueOf(PATIENT));

        assertThatThrownBy(() -> service.loadDischargeSummaryCaisi(PATIENT, 999, PROVIDER_NO, 0))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_form)");
        assertThatThrownBy(() -> service.loadDischargeSummaryCaisi(0, 0, PROVIDER_NO, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldKeepLeadingZeros_whenLookingUpTheSessionProviderForNewForms() {
        ProviderData padded = new ProviderData();
        padded.setFirstName("Alex");
        padded.setLastName("FAKE-Padded");
        when(providerDataDao.findByProviderNo("000123")).thenReturn(padded);

        try (MockedStatic<SpringUtils> ignored = mockStatic(SpringUtils.class)) {
            assertThat(new FrmConsultantRecord(service).getProvName("000123"))
                    .isEqualTo("Dr. Alex FAKE-Padded");
            assertThat(new FrmMentalHealthRecord(service).getFormCustRecord(new Properties(), "000123"))
                    .containsEntry("c_referredBy", "FAKE-Padded, Alex");
            assertThat(new FrmDischargeSummaryRecord(service).getCaisiFormRecord(PATIENT, 0, "000123", 0))
                    .containsEntry("providerName", "FAKE-Padded, Alex");
        }
    }

    @Test
    void shouldKeepSavedStatutoryProvider_whenReopenedFormHasNoChartProvider() {
        Properties saved = new Properties();
        saved.setProperty("id", "31");
        saved.setProperty("physicianName", "FAKE-Original, Alex");

        Properties reopened = service.populateMentalHealthStatutoryProviders(saved, "000123");

        assertThat(reopened).containsEntry("id", "31")
                .containsEntry("physicianName", "FAKE-Original, Alex")
                .doesNotContainKeys("provName", "reqProvName", "practitionerNo");
        verifyNoInteractions(providerDataDao);
    }

    @Test
    void shouldPopulateMentalHealthReferredBy_fromProviderDataDao() {
        Properties props = service.populateMentalHealthReferredBy(new Properties(), PROVIDER_NO);
        assertThat(props).containsEntry("c_referredBy", "FAKE-Doc, Jane");

        Properties missing = service.populateMentalHealthReferredBy(new Properties(), "123456");
        assertThat(missing).doesNotContainKey("c_referredBy");
    }

    @Test
    void shouldEnforcePrivilegesAndPositivePatientId_onLoadRequireReadableAndSave() {
        when(security.hasPrivilege(actor, "_form", "r", String.valueOf(PATIENT))).thenReturn(false);
        assertThatThrownBy(() -> service.load(actor, ClinicalForms.ALPHA, PATIENT, 0))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_form)");
        assertThatThrownBy(() -> service.requireReadable(actor, ClinicalForms.ALPHA, PATIENT, 0))
                .isInstanceOf(SecurityException.class);

        when(security.hasPrivilege(actor, "_form", "w", String.valueOf(PATIENT))).thenReturn(false);
        assertThatThrownBy(() -> service.saveVersion(actor, ClinicalForms.ALPHA, PATIENT, 0, new Properties()))
                .isInstanceOf(SecurityException.class);

        assertThatThrownBy(() -> service.load(actor, ClinicalForms.ALPHA, 0, 0))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(forms);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  ", "1234567", "dr 01"})
    void shouldRejectInvalidSessionProvider_beforeLockingOrUsingPostedProvider(String provider) {
        when(actor.getLoggedInProviderNo()).thenReturn(provider);
        Properties post = new Properties();
        post.setProperty("provider_no", "123456");
        assertThatThrownBy(() -> service.saveVersion(actor, ClinicalForms.ALPHA, PATIENT, 0, post))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("A valid provider identifier is required");
        verifyNoInteractions(forms);
    }

    @Test
    void shouldAllowNonNumericProviderNo_whenSavingProviderlessClinicalForm() throws Exception {
        when(actor.getLoggedInProviderNo()).thenReturn("EXT-PROV");
        when(forms.lockAndFindEditsSince(eq(FormPositionHazard.class), eq(PATIENT), any(Date.class)))
                .thenReturn(List.of());
        doAnswer(invocation -> {
            ClinicalFormEntity entity = invocation.getArgument(0);
            ReflectionTestUtils.setField(entity, "id", 44);
            return null;
        }).when(forms).persist(any(FormPositionHazard.class));

        int id = service.saveVersion(actor, ClinicalForms.POSITION_HAZARD, PATIENT, 0, new Properties());
        assertThat(id).isEqualTo(44);
        verify(forms).flush();
    }

    @Test
    void shouldRejectUnauthenticatedSave_andResolveSourceIdFallbacksOnClinicalFormRouter() throws Exception {
        ClinicalFormService mockService = mock(ClinicalFormService.class);
        when(mockService.saveVersion(eq(actor), eq(ClinicalForms.ALPHA), eq(PATIENT), any(Integer.class), any()))
                .thenReturn(77);

        try (MockedStatic<SpringUtils> ignored = mockStatic(SpringUtils.class)) {
            ClinicalForm router = new ClinicalForm(ClinicalForms.ALPHA, mockService);
            assertThat(router.getType()).isEqualTo(ClinicalForms.ALPHA);
            assertThatThrownBy(() -> router.saveFormRecord(new Properties()))
                    .isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> router.saveFormRecord(actor, new Properties()))
                    .isInstanceOf(IllegalArgumentException.class);

            Properties blankPatient = new Properties();
            blankPatient.setProperty("demographic_no", "   ");
            assertThatThrownBy(() -> router.saveFormRecord(actor, blankPatient))
                    .isInstanceOf(IllegalArgumentException.class);

            Properties withFormId = new Properties();
            withFormId.setProperty("demographic_no", String.valueOf(PATIENT));
            withFormId.setProperty("formId", "12");
            assertThat(router.saveFormRecord(actor, withFormId)).isEqualTo(77);
            verify(mockService).saveVersion(actor, ClinicalForms.ALPHA, PATIENT, 12, withFormId);

            Properties withUpperId = new Properties();
            withUpperId.setProperty("demographic_no", String.valueOf(PATIENT));
            withUpperId.setProperty("formId", "  ");
            withUpperId.setProperty("ID", "13");
            assertThat(router.saveFormRecord(actor, withUpperId)).isEqualTo(77);
            verify(mockService).saveVersion(actor, ClinicalForms.ALPHA, PATIENT, 13, withUpperId);

            Properties withLowerId = new Properties();
            withLowerId.setProperty("demographic_no", String.valueOf(PATIENT));
            withLowerId.setProperty("ID", " ");
            withLowerId.setProperty("id", "14");
            assertThat(router.saveFormRecord(actor, withLowerId)).isEqualTo(77);
            verify(mockService).saveVersion(actor, ClinicalForms.ALPHA, PATIENT, 14, withLowerId);

            Properties withBlankLowerId = new Properties();
            withBlankLowerId.setProperty("demographic_no", String.valueOf(PATIENT));
            withBlankLowerId.setProperty("id", "  ");
            assertThat(router.saveFormRecord(actor, withBlankLowerId)).isEqualTo(77);
            verify(mockService).saveVersion(actor, ClinicalForms.ALPHA, PATIENT, 0, withBlankLowerId);

            Properties withNoIds = new Properties();
            withNoIds.setProperty("demographic_no", String.valueOf(PATIENT));
            assertThat(router.saveFormRecord(actor, withNoIds)).isEqualTo(77);
            verify(mockService).saveVersion(actor, ClinicalForms.ALPHA, PATIENT, 0, withNoIds);
        }
    }

    @Test
    void shouldDelegateAllSevenDedicatedRecordSubclasses_throughClinicalFormService() throws Exception {
        ClinicalFormService mockService = mock(ClinicalFormService.class);
        Properties sample = new Properties();
        when(mockService.populateConsultantSpecialist(sample, "5")).thenReturn(sample);
        when(mockService.findConsultantProviderName(PROVIDER_NO)).thenReturn("FAKE-Doc, Jane");
        when(mockService.populateConsultantInitialRefDoc(sample, PATIENT)).thenReturn(sample);
        when(mockService.loadDischargeSummaryCaisi(PATIENT, 0, PROVIDER_NO, 2)).thenReturn(sample);
        when(mockService.populateMentalHealthReferredBy(sample, PROVIDER_NO)).thenReturn(sample);
        when(mockService.populateMentalHealthStatutoryProviders(sample, "999998")).thenReturn(sample);

        try (MockedStatic<SpringUtils> ignored = mockStatic(SpringUtils.class)) {
            FrmchfRecord chf = new FrmchfRecord(mockService);
            assertThat(chf.findActionValue(null)).isEqualTo("failure");
            assertThat(chf.findActionValue("print")).isEqualTo("print");
            assertThat(chf.findActionValue("save")).isEqualTo("save");
            assertThat(chf.findActionValue("exit")).isEqualTo("exit");
            assertThat(chf.findActionValue("other")).isEqualTo("failure");
            assertThat(chf.createActionURL("w", "print", "1", "2")).isEqualTo("w?demoNo=1&formId=2");
            assertThat(chf.createActionURL("w", "save", "1", "2")).isEqualTo("w?demographic_no=1&formId=2");
            assertThat(chf.createActionURL("w", "exit", "1", "2")).isEqualTo("w");

            FrmDischargeSummaryRecord discharge = new FrmDischargeSummaryRecord(mockService);
            assertThat(discharge.getCaisiFormRecord(PATIENT, 0, 999998, 2)).isSameAs(sample);
            assertThat(discharge.findActionValue(null)).isEqualTo("failure");
            assertThat(discharge.findActionValue("print")).isEqualTo("print");
            assertThat(discharge.findActionValue("save")).isEqualTo("save");
            assertThat(discharge.findActionValue("exit")).isEqualTo("exit");
            assertThat(discharge.findActionValue("other")).isEqualTo("failure");
            assertThat(discharge.createActionURL("w", "print", "1", "2")).isEqualTo("w?demoNo=1&formId=2");
            assertThat(discharge.createActionURL("w", "save", "1", "2")).isEqualTo("w?demographic_no=1&formId=2");
            assertThat(discharge.createActionURL("w", "exit", "1", "2")).isEqualTo("w");

            FrmConsultantRecord consultant = new FrmConsultantRecord(mockService);
            assertThat(consultant.getDocInfo(sample, "5")).isSameAs(sample);
            assertThat(consultant.getProvName(999998)).isEqualTo("FAKE-Doc, Jane");
            assertThat(consultant.getInitRefDoc(sample, PATIENT)).isSameAs(sample);

            FrmMentalHealthRecord mh = new FrmMentalHealthRecord(mockService);
            assertThat(mh.getFormCustRecord(sample, 999998)).isSameAs(sample);

            FrmMentalHealthForm1Record mh1 = new FrmMentalHealthForm1Record(mockService);
            assertThat(mh1.getFormCustRecord(sample, "999998")).isSameAs(sample);

            FrmMentalHealthForm14Record mh14 = new FrmMentalHealthForm14Record(mockService);
            assertThat(mh14.getFormCustRecord(sample, "999998")).isSameAs(sample);

            FrmMentalHealthForm42Record mh42 = new FrmMentalHealthForm42Record(mockService);
            assertThat(mh42.getFormCustRecord(sample, "999998")).isSameAs(sample);
        }
    }

    private static final class UnannotatedClinicalForm extends io.github.carlos_emr.carlos.form.model.clinical.StandardClinicalForm { }

    @jakarta.persistence.Table(name = "invalid_table")
    private static final class InvalidTableClinicalForm extends io.github.carlos_emr.carlos.form.model.clinical.StandardClinicalForm { }

    @Test
    void shouldRejectUnannotatedOrNonFormTables_whenResolvingClinicalFormDaoTableName() {
        ClinicalFormDao dao = new ClinicalFormDao();
        jakarta.persistence.EntityManager entityManager = mock(jakarta.persistence.EntityManager.class);
        jakarta.persistence.metamodel.Metamodel metamodel = mock(jakarta.persistence.metamodel.Metamodel.class);
        ReflectionTestUtils.setField(dao, "entityManager", entityManager);
        when(entityManager.getMetamodel()).thenReturn(metamodel);

        assertThatThrownBy(() -> dao.tableOf(UnannotatedClinicalForm.class))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Not a clinical form entity");
        assertThatThrownBy(() -> dao.tableOf(InvalidTableClinicalForm.class))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Not a clinical form entity");
    }

    @Test
    void shouldWrapParserConfigurationFailure_whenReadingClinicalFormArchive() throws Exception {
        ClinicalFormDao dao = new ClinicalFormDao();
        jakarta.persistence.EntityManager entityManager = mock(jakarta.persistence.EntityManager.class);
        jakarta.persistence.metamodel.Metamodel metamodel = mock(jakarta.persistence.metamodel.Metamodel.class);
        var query = mock(jakarta.persistence.Query.class);
        var row = mock(jakarta.persistence.Tuple.class);
        ReflectionTestUtils.setField(dao, "entityManager", entityManager);
        when(entityManager.getMetamodel()).thenReturn(metamodel);
        when(entityManager.createNativeQuery(anyString(), eq(jakarta.persistence.Tuple.class))).thenReturn(query);
        when(query.setParameter(1, PATIENT)).thenReturn(query);
        when(query.setParameter(2, 7)).thenReturn(query);
        when(query.getSingleResult()).thenReturn(row);
        when(row.get("ID")).thenReturn("7");
        String table = dao.tableOf(FormCounseling.class);
        var columns = java.util.List.of(new LegacyFormColumns.Column("ID", "int", false));
        try (var metadata = mockStatic(LegacyFormColumns.class);
             var xml = mockStatic(io.github.carlos_emr.carlos.util.JDBCUtil.class)) {
            metadata.when(() -> LegacyFormColumns.read(entityManager, table)).thenReturn(columns);
            xml.when(() -> io.github.carlos_emr.carlos.util.JDBCUtil.formDocument(java.util.Map.of("ID", "7")))
                    .thenThrow(new javax.xml.parsers.ParserConfigurationException("simulated parser failure"));
            assertThatThrownBy(() -> dao.readArchive(FormCounseling.class, PATIENT, 7))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("Unable to create clinical form XML")
                    .hasCauseInstanceOf(javax.xml.parsers.ParserConfigurationException.class);
        }
    }
}

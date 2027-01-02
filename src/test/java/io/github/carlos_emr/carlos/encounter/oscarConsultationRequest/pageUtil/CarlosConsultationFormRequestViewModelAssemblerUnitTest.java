/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicContactDao;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicContact;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.ConsultationSignatureService;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.managers.RxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Unit tests for {@link CarlosConsultationFormRequestViewModelAssembler}.
 *
 * @since 2026-12-31
 */
@DisplayName("CarlosConsultationFormRequestViewModelAssembler")
@Tag("unit")
@Tag("consultation")
class CarlosConsultationFormRequestViewModelAssemblerUnitTest {

    private static final int PATIENT_ID = 42;
    private static final String PROVIDER_NO = "900001";

    private ConsultationEditSnapshotLoader editSnapshotLoader;
    private ConsultationRequestDao consultationRequestDao;
    private SecurityInfoManager securityInfoManager;
    private DemographicManager demographicManager;
    private SiteDao siteDao;
    private ProviderDao providerDao;
    private UserPropertyDAO userPropertyDao;
    private ClinicDAO clinicDao;
    private ConsultationServiceDao consultationServiceDao;
    private ContactSpecialtyDao contactSpecialtyDao;
    private DemographicContactDao demographicContactDao;
    private ProgramDao programDao;
    private LookupListManager lookupListManager;
    private FaxConfigDao faxConfigDao;
    private ConsultationSignatureService consultationSignatureService;
    private CaseManagementManager caseManagementManager;
    private AllergyDao allergyDao;
    private RxManager rxManager;
    private CarlosConsultationFormRequestViewModelAssembler assembler;

    @BeforeEach
    void setUp() {
        editSnapshotLoader = mock(ConsultationEditSnapshotLoader.class);
        consultationRequestDao = mock(ConsultationRequestDao.class);
        securityInfoManager = mock(SecurityInfoManager.class);
        demographicManager = mock(DemographicManager.class);
        siteDao = mock(SiteDao.class);
        providerDao = mock(ProviderDao.class);
        userPropertyDao = mock(UserPropertyDAO.class);
        clinicDao = mock(ClinicDAO.class);
        consultationServiceDao = mock(ConsultationServiceDao.class);
        contactSpecialtyDao = mock(ContactSpecialtyDao.class);
        demographicContactDao = mock(DemographicContactDao.class);
        programDao = mock(ProgramDao.class);
        lookupListManager = mock(LookupListManager.class);
        faxConfigDao = mock(FaxConfigDao.class);
        consultationSignatureService = mock(ConsultationSignatureService.class);
        caseManagementManager = mock(CaseManagementManager.class);
        allergyDao = mock(AllergyDao.class);
        rxManager = mock(RxManager.class);

        assembler = new CarlosConsultationFormRequestViewModelAssembler(
                editSnapshotLoader,
                consultationRequestDao,
                securityInfoManager,
                demographicManager,
                siteDao,
                providerDao,
                userPropertyDao,
                clinicDao,
                consultationServiceDao,
                contactSpecialtyDao,
                new CarlosConsultationHealthCareTeamLinker(demographicContactDao),
                programDao,
                lookupListManager,
                faxConfigDao,
                consultationSignatureService,
                caseManagementManager,
                allergyDao,
                rxManager);

        Clinic clinic = new Clinic();
        clinic.setClinicName("FAKE Clinic");
        clinic.setClinicAddress("100 FAKE Street");
        clinic.setClinicCity("Ottawa");
        clinic.setClinicProvince("ON");
        clinic.setClinicPostal("K1A 0A1");
        clinic.setClinicPhone("613-555-0100");
        clinic.setClinicFax("613-555-0101");
        when(clinicDao.getClinic()).thenReturn(clinic);

        Provider provider = new Provider();
        provider.setProviderNo(PROVIDER_NO);
        provider.setFirstName("FAKE");
        provider.setLastName("Clinician");
        when(providerDao.getActiveProviders()).thenReturn(new ArrayList<>(List.of(provider)));
        when(providerDao.getProvider(PROVIDER_NO)).thenReturn(provider);
        when(providerDao.getActiveTeams()).thenReturn(List.of("FAKE Team"));

        Demographic patient = new Demographic();
        patient.setDemographicNo(PATIENT_ID);
        patient.setFirstName("FAKE-First");
        patient.setLastName("FAKE-Last");
        patient.setProviderNo(PROVIDER_NO);
        when(demographicManager.getDemographic(any(LoggedInInfo.class), eq(PATIENT_ID))).thenReturn(patient);
        when(allergyDao.findActiveAllergies(PATIENT_ID)).thenReturn(List.of());
        when(rxManager.getCurrentSingleLineMedications(any(LoggedInInfo.class), eq(PATIENT_ID))).thenReturn(List.of());
        when(securityInfoManager.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
    }

    @Test
    void shouldAssembleNewConsultationModel_withDefaultsAndSubmissionToken() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/encounter/oscarConsultationRequest/ViewConsultationFormRequest");
        request.setContextPath("/carlos");
        request.setParameter("de", String.valueOf(PATIENT_ID));
        request.getSession().setAttribute("user", PROVIDER_NO);
        LoggedInInfo user = loggedInInfo();

        CarlosConsultationFormRequestViewModel vm = assembler.assemble(request, user, null);

        assertThat(vm.existingRequest()).isFalse();
        assertThat(vm.demographicNo()).isEqualTo(String.valueOf(PATIENT_ID));
        assertThat(vm.submissionToken()).isNotBlank();
        assertThat(vm.status()).isEqualTo("1");
        assertThat(vm.referralDate()).isEqualTo(LocalDate.now().toString());
        assertThat(vm.patientName()).isEqualTo("FAKE-Last, FAKE-First");
        assertThat(vm.settings().launchReferral()).isNotNull();
        assertThat(vm.settings().allSpecialistsUrl()).isEqualTo("/carlos/encounter/ConsultationLookupAllSpecialists");
    }

    @Test
    void shouldDenyAccess_whenConsultReadPrivilegeIsMissing() {
        when(securityInfoManager.hasPrivilege(any(), eq("_con"), eq(SecurityInfoManager.READ), anyString()))
                .thenReturn(false);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/encounter/oscarConsultationRequest/ViewConsultationFormRequest");
        request.setParameter("de", String.valueOf(PATIENT_ID));

        assertThatThrownBy(() -> assembler.assemble(request, loggedInInfo(), null))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void shouldLinkNegativeSpecialistIdToCareTeam_whenHealthCareTeamEnabled() {
        CarlosProperties props = CarlosProperties.getInstance();
        String prev = (String) props.setProperty("ENABLE_HEALTH_CARE_TEAM_IN_CONSULTATION_REQUESTS", "true");
        try {
            EctConsultationFormRequestUtil details = mock(EctConsultationFormRequestUtil.class);
            details.specialist = "-44";
            details.service = "1";
            details.editVersion = "FAKE-v1";
            details.providerNo = PROVIDER_NO;
            EctConsultationFormRequest2Form form = new EctConsultationFormRequest2Form();
            form.setService("1");
            form.setPatientFirstName("FAKE-First");
            form.setPatientLastName("FAKE-Last");
            ConsultationEditSnapshotLoader.Snapshot snapshot = new ConsultationEditSnapshotLoader.Snapshot(
                    PATIENT_ID, details, form, List.of(), List.of(), List.of(), List.of(),
                    List.of(), List.of(), List.of(), "", Map.of(), Map.of());
            when(editSnapshotLoader.load(any(), eq("9"), eq(String.valueOf(PATIENT_ID)), any(), any()))
                    .thenReturn(snapshot);
            when(demographicManager.getHealthCareTeam(any(), eq(PATIENT_ID))).thenReturn(List.of());

            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/encounter/ViewRequest");
            request.setContextPath("/carlos");
            request.setParameter("de", String.valueOf(PATIENT_ID));
            request.setParameter("requestId", "9");
            request.getSession().setAttribute("user", PROVIDER_NO);

            CarlosConsultationFormRequestViewModel vm = assembler.assemble(request, loggedInInfo(), "9");

            assertThat(vm.existingRequest()).isTrue();
            assertThat(vm.editVersion()).isEqualTo("FAKE-v1");
            assertThat(vm.settings().allSpecialistsUrl())
                    .isEqualTo("/carlos/encounter/ConsultationLookupAllSpecialists?savedServiceId=1");
            ArgumentCaptor<DemographicContact> captor = ArgumentCaptor.forClass(DemographicContact.class);
            verify(demographicContactDao).persist(captor.capture());
            assertThat(captor.getValue().getContactId()).isEqualTo("44");
            assertThat(captor.getValue().getRole()).isEqualTo("0");
        } finally {
            if (prev == null) {
                props.remove("ENABLE_HEALTH_CARE_TEAM_IN_CONSULTATION_REQUESTS");
            } else {
                props.setProperty("ENABLE_HEALTH_CARE_TEAM_IN_CONSULTATION_REQUESTS", prev);
            }
        }
    }

    @Test
    void shouldReturnNotFound_whenExistingConsultationMissing() {
        when(editSnapshotLoader.load(any(), eq("999"), nullable(String.class), any(), any()))
                .thenThrow(new java.util.NoSuchElementException("missing"));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/encounter/ViewRequest");
        request.setParameter("requestId", "999");

        assertThatThrownBy(() -> assembler.assemble(request, loggedInInfo(), "999"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(ex -> ((ResponseStatusException) ex).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    private static LoggedInInfo loggedInInfo() {
        Provider provider = new Provider();
        provider.setProviderNo(PROVIDER_NO);
        provider.setFirstName("FAKE");
        provider.setLastName("Clinician");
        LoggedInInfo info = new LoggedInInfo();
        info.setLoggedInProvider(provider);
        return info;
    }
}

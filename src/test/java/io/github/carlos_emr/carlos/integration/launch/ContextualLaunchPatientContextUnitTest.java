/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.launch;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EConsultController;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsEndpoint;
import io.github.carlos_emr.carlos.integration.cms.service.CmsEndpointResolver;
import io.github.carlos_emr.carlos.integration.cms.service.CmsUserContextLoader;
import io.github.carlos_emr.carlos.integration.cms.service.ContextServiceHarness;
import io.github.carlos_emr.carlos.integration.launch.dto.ContextualLaunchRequest;
import io.github.carlos_emr.carlos.integration.launch.dto.ContextualLaunchResult;
import io.github.carlos_emr.carlos.integration.launch.dto.ContextualLaunchTarget;
import io.github.carlos_emr.carlos.integration.launch.service.ContextualLaunchService;
import io.github.carlos_emr.carlos.integration.launch.web.EConsultResumeController;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchContext;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayRequest;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdDirectLoginService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLaunchContextResolver;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartOriginValidator;
import io.github.carlos_emr.carlos.integration.smart.service.SmartEhrLaunchService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Collections;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/**
 * Which patient Ontario Health's context service holds when a clinical application is launched:
 * the launch runs over the real context management service, and only the gateway below it is
 * replaced ({@link ContextServiceHarness}), so the tests see the events that would be sent.
 *
 * @since 2026-12-24
 */
@Tag("unit")
@Tag("cms")
@DisplayName("Contextual launch: the patient the context service holds")
class ContextualLaunchPatientContextUnitTest {

    private static final int FIRST_PATIENT = 1001;
    private static final int SECOND_PATIENT = 1002;
    private static final String FIRST_CARD = "9876543210";
    private static final String SECOND_CARD = "1234567890";

    private final ContextServiceHarness contextService = new ContextServiceHarness();
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/econsult");
    private final DemographicDao demographicDao = mock(DemographicDao.class);
    private final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
    private final SmartEhrLaunchService ehrLaunchService = mock(SmartEhrLaunchService.class);
    private final OneIdGrantEnforcementService enforcementService = mock(OneIdGrantEnforcementService.class);
    private OneIdGrantEnforcementService.GatewayGrantDecision connected;
    private ContextualLaunchService launchService;

    @BeforeEach
    void setUp() {
        request.setSecure(true);
        request.getSession(true);

        EReferralConfig config = new EReferralConfig();
        config.setId(1);
        config.setEnabled(true);
        config.setContextualLaunchEnabled(true);
        config.setFhirBaseUrl("https://emr.example.test/carlos/fhir/r4");
        config.setOtnhubLaunchUrl("https://otnhub.example.test/econsult/launch");
        config.setAllowedPartnerOrigins("https://otnhub.example.test");
        EReferralConfigDao configDao = mock(EReferralConfigDao.class);
        when(configDao.findSingleton()).thenReturn(Optional.of(config));

        when(securityInfoManager.hasPrivilege(any(), eq(SmartPrivileges.EREFERRAL), eq("r"), any())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq(SmartPrivileges.DEMOGRAPHIC), eq("r"), any())).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);

        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setId(55L);
        grant.setFlowMode(OneIdDirectLoginService.FLOW_MODE_DIRECT);
        OneIdRegistrationProfile profile = mock(OneIdRegistrationProfile.class);
        when(profile.getGatewayClientId()).thenReturn("FAKE-gateway-client");
        var verified = new OneIdGrantEnforcementService.VerifiedGatewayGrant(new OneIdProfileConfig(), profile, grant);
        connected = new OneIdGrantEnforcementService.GatewayGrantDecision(verified, null);
        when(enforcementService.resolveGatewayGrant(request)).thenReturn(connected);
        OneIdLaunchContext oneIdContext = ContextServiceHarness.oneIdContext();
        OneIdLaunchContextResolver contextResolver = mock(OneIdLaunchContextResolver.class);
        when(contextResolver.resolve(verified)).thenReturn(Optional.of(oneIdContext));

        CmsEndpointResolver endpointResolver = mock(CmsEndpointResolver.class);
        when(endpointResolver.resolve(eq("hub.url"), any()))
                .thenReturn(CmsEndpoint.of("https://cms.example.test", "/cms/v1"));
        CmsUserContextLoader userContextLoader = mock(CmsUserContextLoader.class);
        when(userContextLoader.load(eq("999998"), eq(oneIdContext), any())).thenReturn(ContextServiceHarness.user());

        Demographic first = patient(FIRST_PATIENT, FIRST_CARD);
        Demographic second = patient(SECOND_PATIENT, SECOND_CARD);
        when(demographicDao.getDemographicById(FIRST_PATIENT)).thenReturn(first);
        when(demographicDao.getDemographicById(SECOND_PATIENT)).thenReturn(second);
        when(ehrLaunchService.createEhrLaunch(any(), anyInt(), any(), any(), anyLong(), anyString()))
                .thenReturn(new SmartEhrLaunchService.IssuedLaunch("FAKE-launch-handle", ContextServiceHarness.NOW.plusSeconds(180),
                        "https://emr.example.test/carlos/fhir/r4"));

        launchService = new ContextualLaunchService(new SmartFeatureAvailability(() -> "ON"), configDao,
                enforcementService, contextResolver, contextService.service(), endpointResolver, userContextLoader,
                ehrLaunchService, new SmartOriginValidator(), demographicDao, mock(ProviderDao.class),
                securityInfoManager, null, ContextServiceHarness.CLOCK);
        launchService.setDemographicMergedDao(mock(DemographicMergedDao.class));
    }

    @Test
    @DisplayName("should close the first patient before the second is opened")
    void shouldCloseFirstPatient_whenSecondIsLaunched() {
        assertThat(launch(FIRST_PATIENT).status()).isEqualTo(ContextualLaunchResult.Status.READY);

        ContextualLaunchResult second = launch(SECOND_PATIENT);

        assertThat(second.status()).isEqualTo(ContextualLaunchResult.Status.READY);
        assertThat(second.launchUrl()).contains("cms_topic=" + ContextServiceHarness.TOPIC);
        assertThat(contextService.events()).containsExactly("Patient-open " + FIRST_CARD, "Patient-close " + FIRST_CARD,
                "Patient-open " + SECOND_CARD);
    }

    @Test
    @DisplayName("should not launch when the context service refuses the patient")
    void shouldNotLaunch_whenOpenIsRefused() {
        contextService.refuse("Patient-open");

        ContextualLaunchResult result = launch(SECOND_PATIENT);

        assertThat(result.status()).isEqualTo(ContextualLaunchResult.Status.UNAVAILABLE);
        assertThat(result.errorCategory()).isEqualTo("PATIENT_CONTEXT_NOT_CONFIRMED");
        assertThat(result.launchUrl()).isNull();
        org.mockito.Mockito.verify(ehrLaunchService, org.mockito.Mockito.never())
                .createEhrLaunch(any(), anyInt(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("should not launch when the chart lacks what the context service requires")
    void shouldNotLaunch_whenPatientDataAreMissing() {
        launch(FIRST_PATIENT);
        contextService.restart();
        Demographic noCard = patient(SECOND_PATIENT, "");
        when(demographicDao.getDemographicById(SECOND_PATIENT)).thenReturn(noCard);

        ContextualLaunchResult result = launch(SECOND_PATIENT);

        assertThat(result.status()).isEqualTo(ContextualLaunchResult.Status.UNAVAILABLE);
        assertThat(result.errorCategory()).isEqualTo("PATIENT_CONTEXT_INCOMPLETE");
        assertThat(result.missingItems()).containsExactly("HEALTH_CARD_NUMBER");
        assertThat(contextService.events()).containsExactly("Patient-close " + FIRST_CARD);
        verify(ehrLaunchService, never()).createEhrLaunch(any(), eq(SECOND_PATIENT), any(), any(), anyLong(), anyString());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "BC", "NS"})
    @DisplayName("should not send a number as an Ontario one when the card type is not Ontario")
    void shouldNotSendNumber_whenCardIsNotFromOntario(String cardType) {
        launch(FIRST_PATIENT);
        contextService.restart();
        Demographic otherCard = patient(SECOND_PATIENT, SECOND_CARD);
        otherCard.setHcType(cardType);
        when(demographicDao.getDemographicById(SECOND_PATIENT)).thenReturn(otherCard);

        ContextualLaunchResult result = launch(SECOND_PATIENT);

        assertThat(result.status()).isEqualTo(ContextualLaunchResult.Status.UNAVAILABLE);
        assertThat(result.missingItems()).containsExactly("HEALTH_CARD_NUMBER");
        assertThat(contextService.events()).containsExactly("Patient-close " + FIRST_CARD);
    }

    @Test
    @DisplayName("should not open the second patient while the first could not be closed")
    void shouldNotLaunch_whenFirstPatientCannotBeClosed() {
        launch(FIRST_PATIENT);
        contextService.silence("Patient-close");

        ContextualLaunchResult result = launch(SECOND_PATIENT);

        assertThat(result.status()).isEqualTo(ContextualLaunchResult.Status.UNAVAILABLE);
        assertThat(result.errorCategory()).isEqualTo("PATIENT_CONTEXT_NOT_CONFIRMED");
        assertThat(contextService.events()).doesNotContain("Patient-open " + SECOND_CARD);

        // The first patient is still known to be open, so trying again closes it first.
        contextService.restart();
        assertThat(launch(SECOND_PATIENT).status()).isEqualTo(ContextualLaunchResult.Status.READY);
        assertThat(contextService.events()).containsExactly("Patient-close " + FIRST_CARD, "Patient-open " + SECOND_CARD);
    }

    @Test
    @DisplayName("should go on with this patient, not an earlier one, when ONE ID is connected again")
    void shouldResumeRefusedPatient_afterOneIdIsConnectedAgain() {
        // An earlier launch stops for ONE ID and is given up.
        when(enforcementService.resolveGatewayGrant(request)).thenReturn(
                new OneIdGrantEnforcementService.GatewayGrantDecision(null, "GRANT_ABSENT"));
        assertThat(launch(FIRST_PATIENT).status()).isEqualTo(ContextualLaunchResult.Status.STEP_UP_REQUIRED);
        when(enforcementService.resolveGatewayGrant(request)).thenReturn(connected);
        contextService.refuse("Patient-open");
        assertThat(launch(SECOND_PATIENT).errorCategory()).isEqualTo("PATIENT_CONTEXT_NOT_CONFIRMED");
        contextService.restart();

        // The window asks for its own patient again after the message's "Connect" button.
        assertThat(launch(SECOND_PATIENT).status()).isEqualTo(ContextualLaunchResult.Status.READY);

        assertThat(contextService.events()).containsExactly("Patient-open " + SECOND_CARD);
    }

    @Test
    @DisplayName("should launch no patient by itself when a window comes back from ONE ID")
    void shouldLaunchNobody_whenWindowReturnsFromOneId() throws Exception {
        // Two windows of one session wait for ONE ID, each for its own patient.
        when(enforcementService.resolveGatewayGrant(request)).thenReturn(
                new OneIdGrantEnforcementService.GatewayGrantDecision(null, "GRANT_ABSENT"));
        assertThat(launch(FIRST_PATIENT).status()).isEqualTo(ContextualLaunchResult.Status.STEP_UP_REQUIRED);
        assertThat(launch(SECOND_PATIENT).status()).isEqualTo(ContextualLaunchResult.Status.STEP_UP_REQUIRED);
        when(enforcementService.resolveGatewayGrant(request)).thenReturn(connected);

        // The server cannot tell which of them has come back; only the window knows its patient.
        request.setMethod("GET");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), clinician());
        PageRequests.clear();
        try {
            PageRequests.request(request);
            PageRequests.response(new MockHttpServletResponse());
            var resume = new EConsultResumeController(securityInfoManager, new SmartFeatureAvailability(() -> "ON"),
                    providerOf(launchService));
            assertThat(resume.execute()).isEqualTo("success");
        } finally {
            PageRequests.clear();
        }

        assertThat(request.getAttribute("econsultResumeStatus")).isEqualTo("CONNECTED");
        assertThat(contextService.events()).isEmpty();
        org.mockito.Mockito.verify(ehrLaunchService, org.mockito.Mockito.never())
                .createEhrLaunch(any(), anyInt(), any(), any(), any(), any());
        assertThat(Collections.list(request.getSession().getAttributeNames()))
                .noneMatch(name -> name.contains("ContextualLaunch"));
    }

    @Test
    @DisplayName("should open the patient the page names when another was launched while the page waited")
    void shouldLaunchNamedPatient_whenAnotherWasLaunchedMeanwhile() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_con"), eq("r"), any())).thenReturn(true);

        // One window is back from ONE ID and shows its Continue button. Nothing is opened yet.
        request.setParameter("resumed", "1");
        MockHttpServletResponse page = openEconsult(FIRST_PATIENT);
        assertThat(page.getRedirectedUrl()).isNull();
        assertThat(request.getAttribute("econsultDemographicNo")).isEqualTo(FIRST_PATIENT);
        assertThat(contextService.events()).isEmpty();
        org.mockito.Mockito.verify(ehrLaunchService, org.mockito.Mockito.never())
                .createEhrLaunch(any(), anyInt(), any(), any(), any(), any());

        launch(SECOND_PATIENT);
        request.removeParameter("resumed");
        MockHttpServletResponse continued = openEconsult(FIRST_PATIENT);

        assertThat(continued.getRedirectedUrl()).contains("cms_topic=" + ContextServiceHarness.TOPIC);
        assertThat(contextService.events()).containsExactly("Patient-open " + SECOND_CARD,
                "Patient-close " + SECOND_CARD, "Patient-open " + FIRST_CARD);
    }

    @Test
    @DisplayName("should launch the second patient when the context service no longer holds the first")
    void shouldLaunchSecondPatient_whenCloseIsRefused() {
        launch(FIRST_PATIENT);
        contextService.refuse("Patient-close");

        assertThat(launch(SECOND_PATIENT).status()).isEqualTo(ContextualLaunchResult.Status.READY);
        assertThat(contextService.events()).endsWith("Patient-close " + FIRST_CARD, "Patient-open " + SECOND_CARD);
    }

    @Test
    @DisplayName("should send the open again, and no close, when the same patient is launched again")
    void shouldNotClosePatient_whenLaunchedAgain() {
        launch(FIRST_PATIENT);

        assertThat(launch(FIRST_PATIENT).status()).isEqualTo(ContextualLaunchResult.Status.READY);

        assertThat(contextService.events()).containsExactly("Patient-open " + FIRST_CARD, "Patient-open " + FIRST_CARD);
    }

    @Test
    @DisplayName("should send the events under the consultation right for a user without the eReferral right")
    void shouldUseConsultationRight_whenUserHasNoEreferralRight() {
        when(securityInfoManager.hasPrivilege(any(), eq(SmartPrivileges.EREFERRAL), eq("r"), any())).thenReturn(false);
        when(securityInfoManager.hasPrivilege(any(), eq("_con"), eq("r"), any())).thenReturn(true);

        launch(FIRST_PATIENT);

        assertThat(contextService.requests()).extracting(OneAccessGatewayRequest::getRequiredClinicalObject).containsExactly("_con");
    }

    /** Opens {@code /econsult} as a browser window does. */
    private MockHttpServletResponse openEconsult(int demographicNo) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        request.setMethod("GET");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), clinician());
        PageRequests.clear();
        try {
            PageRequests.request(request);
            PageRequests.response(response);
            CaseManagementManager programs = mock(CaseManagementManager.class);
            when(programs.isClientInProgramDomain(anyString(), anyString())).thenReturn(true);
            EConsultController action = new EConsultController(securityInfoManager, new SmartFeatureAvailability(() -> "ON"),
                    providerOf(launchService), programs, demographicDao);
            action.setDemographicNo(String.valueOf(demographicNo));
            action.execute();
        } finally {
            PageRequests.clear();
        }
        return response;
    }

    private ContextualLaunchResult launch(int demographicNo) {
        return launchService.prepareLaunch(request, clinician(), new ContextualLaunchRequest(
                ContextualLaunchTarget.OTNHUB_ECONSULT, demographicNo, null, null, null, "corr-" + demographicNo));
    }

    private static LoggedInInfo clinician() {
        Security security = new Security();
        security.setSecurityNo(42);
        security.setProviderNo("999998");
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        LoggedInInfo info = new LoggedInInfo();
        info.setLoggedInSecurity(security);
        info.setLoggedInProvider(provider);
        return info;
    }

    private static Demographic patient(int demographicNo, String healthCardNumber) {
        Demographic patient = new Demographic();
        patient.setDemographicNo(demographicNo);
        patient.setHcType("ON");
        patient.setHin(healthCardNumber);
        patient.setFirstName("FAKE-Patient");
        patient.setLastName("FAKE-Record");
        patient.setSex("F");
        patient.setYearOfBirth("1985");
        patient.setMonthOfBirth("04");
        patient.setDateOfBirth("12");
        return patient;
    }
}

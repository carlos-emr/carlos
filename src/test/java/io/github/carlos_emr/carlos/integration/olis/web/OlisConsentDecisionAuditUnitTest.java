/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsAttempts;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsEndpoint;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsEventResult;
import io.github.carlos_emr.carlos.integration.cms.service.CmsEndpointResolver;
import io.github.carlos_emr.carlos.integration.cms.service.CmsUserContextLoader;
import io.github.carlos_emr.carlos.integration.cms.service.ContextManagementService;
import io.github.carlos_emr.carlos.integration.cms.service.ContextServiceHarness;
import io.github.carlos_emr.carlos.integration.dhdr.dto.PcoiViewletLaunch;
import io.github.carlos_emr.carlos.integration.dhdr.service.PcoiViewletLaunchResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.PcoiViewletMessageParser;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.consent.OlisConsentOverrideCoordinator;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisAlertEventDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConsentOverrideLogDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisTransactionLogDao;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConsentOverrideLog;
import io.github.carlos_emr.carlos.integration.olis.service.OlisAuditLogService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLaunchContextResolver;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiFramePolicyResolver;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiViewletSettings;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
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
 * A clinician's decision to override a consent block is on record, with who consented and the reason, before
 * anything is asked of Ontario Health's context service, and also when the consent step then cannot start
 * (OLIS03.06).
 *
 * @since 2026-12-25
 */
@Tag("unit")
@Tag("olis")
@DisplayName("OLIS consent step: record of the clinician's decision")
class OlisConsentDecisionAuditUnitTest {

    private final ContextServiceHarness harness = new ContextServiceHarness();
    private final ContextManagementService contextService = spy(harness.service());
    private final PcoiViewletLaunchResolver viewletLaunchResolver = mock(PcoiViewletLaunchResolver.class);
    private final OlisConsentOverrideLogDao overrideLog = mock(OlisConsentOverrideLogDao.class);
    private final OneIdGrantEnforcementService grants = mock(OneIdGrantEnforcementService.class);
    private final OneIdLaunchContextResolver launchContexts = mock(OneIdLaunchContextResolver.class);
    private final CmsEndpointResolver endpoints = mock(CmsEndpointResolver.class);
    private final CmsUserContextLoader users = mock(CmsUserContextLoader.class);
    private final DemographicDao patients = mock(DemographicDao.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/olis/consentContext");
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    private OlisConsentOverrideLog recorded;
    private int recordsMade;
    private int eventsBeforeTheRecord = -1;

    @BeforeEach
    void setUp() {
        OneIdGrantEnforcementService.VerifiedGatewayGrant grant =
                mock(OneIdGrantEnforcementService.VerifiedGatewayGrant.class);
        when(grants.resolveGatewayGrant(any())).thenReturn(
                new OneIdGrantEnforcementService.GatewayGrantDecision(grant, null));
        when(launchContexts.resolve(any())).thenReturn(Optional.of(ContextServiceHarness.oneIdContext()));
        when(endpoints.resolve(anyString(), any())).thenReturn(CmsEndpoint.of("https://cms.example.test", "/cms/v1"));
        when(users.load(any(), any(), any())).thenReturn(ContextServiceHarness.user());
        when(patients.getDemographicById(1001)).thenReturn(patient());
        when(viewletLaunchResolver.resolve(any(PcoiViewletSettings.class), any(), any())).thenReturn(PcoiViewletLaunch.of(
                "https://viewlet.example.test", "/viewlet", "https://viewlet.example.test/viewlet?launch=fake"));
        when(overrideLog.save(any())).thenAnswer(call -> {
            recorded = call.getArgument(0);
            recordsMade++;
            eventsBeforeTheRecord = harness.events().size();
            return recorded;
        });

        request.setParameter("demographicNo", "1001");
        request.setParameter("blockType", "PATIENT_920");
        request.setParameter("consentBasis", "SDM_EXPRESS");
        request.setParameter("reason", "FAKE reason");
        request.setParameter("transactionLogId", "55");
        LoggedInInfo user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(true), user);
        PageRequests.clear();
        PageRequests.request(request);
        PageRequests.response(response);
    }

    @AfterEach
    void tearDown() {
        PageRequests.clear();
    }

    @Test
    @DisplayName("should record the decision before the first context event and then that the viewlet opened")
    void shouldRecordTheDecisionFirst_whenTheViewletOpens() throws Exception {
        openConsentStep();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(eventsBeforeTheRecord).isZero();
        assertThatTheDecisionIsRecorded("VIEWLET_LAUNCHED");
        assertThat(recorded.getCmsHubTopicHash())
                .isEqualTo(OlisConsentOverrideCoordinator.sha256Hex(ContextServiceHarness.TOPIC));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Patient-open", "OH.consentTargetChange"})
    @DisplayName("should keep the decision when the context service does not answer")
    void shouldKeepTheDecision_whenTheContextServiceDoesNotAnswer(String event) throws Exception {
        harness.silence(event);

        openConsentStep();

        assertThat(response.getStatus()).isEqualTo(502);
        assertThatTheDecisionIsRecorded("CMS_NO_ANSWER");
    }

    @Test
    @DisplayName("should keep the decision when the context service refuses the consent step")
    void shouldKeepTheDecision_whenTheContextServiceRefuses() throws Exception {
        harness.refuse("OH.consentTargetChange");

        openConsentStep();

        assertThatTheDecisionIsRecorded("CMS_REFUSED");
    }

    @Test
    @DisplayName("should keep the decision when no topic could be had for the user")
    void shouldKeepTheDecision_whenTheUserContextFails() throws Exception {
        doReturn(CmsEventResult.notSent("createHubTopic", CmsEventResult.Outcome.NO_ANSWER, null))
                .when(contextService).establishUserContext(any(), any());

        openConsentStep();

        assertThatTheDecisionIsRecorded("CMS_NO_ANSWER");
        assertThat(recorded.getCmsHubTopicHash()).isNull();
    }

    @Test
    @DisplayName("should keep the decision when CARLOS itself cannot start the consent step")
    void shouldKeepTheDecision_whenTheStepCannotStart() throws Exception {
        when(patients.getDemographicById(anyInt())).thenReturn(null);
        openConsentStep();
        assertThatTheDecisionIsRecorded("PATIENT_CONTEXT_INCOMPLETE");

        when(users.load(any(), any(), any())).thenReturn(null);
        openConsentStep();
        assertThatTheDecisionIsRecorded("USER_CONTEXT_INCOMPLETE");

        when(endpoints.resolve(anyString(), any())).thenReturn(null);
        openConsentStep();
        assertThatTheDecisionIsRecorded("CMS_NOT_CONFIGURED");

        when(launchContexts.resolve(any())).thenReturn(Optional.empty());
        openConsentStep();
        assertThatTheDecisionIsRecorded("ONE_ID_SIGN_IN_REQUIRED");

        when(grants.resolveGatewayGrant(any())).thenReturn(null);
        openConsentStep();
        assertThatTheDecisionIsRecorded("ONE_ID_SIGN_IN_REQUIRED");
        assertThat(harness.events()).isEmpty();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "BC"})
    @DisplayName("should not send a number as an Ontario one, and close the earlier patient, when the card is not from Ontario")
    void shouldNotSendNumber_whenCardIsNotFromOntario(String cardType) throws Exception {
        contextService.patientOpen(ContextServiceHarness.scope("_ereferral"), ContextServiceHarness.TOPIC,
                ContextServiceHarness.patient("launched", "9999999902"), 1002, CmsAttempts.STANDARD);
        harness.restart();
        Demographic otherCard = patient();
        otherCard.setHcType(cardType);
        when(patients.getDemographicById(1001)).thenReturn(otherCard);

        openConsentStep();

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("PATIENT_CONTEXT_INCOMPLETE", "Ontario health card number")
                .doesNotContain("9999999901");
        assertThatTheDecisionIsRecorded("PATIENT_CONTEXT_INCOMPLETE");
        assertThat(harness.events()).containsExactly("Patient-close 9999999902");
    }

    @Test
    @DisplayName("should ask for the reason and start nothing when it is missing")
    void shouldStartNothing_whenTheReasonIsMissing() throws Exception {
        request.setParameter("reason", " ");

        openConsentStep();

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("VALIDATION_ERROR");
        assertThat(recordsMade).isZero();
        assertThat(harness.events()).isEmpty();
    }

    private void assertThatTheDecisionIsRecorded(String outcome) {
        assertThat(recordsMade).as("one record for each decision").isEqualTo(1);
        recordsMade = 0;
        assertThat(recorded.getDecision()).isEqualTo("CONTINUE");
        assertThat(recorded.getConsentBasis()).isEqualTo("SDM_EXPRESS");
        assertThat(recorded.getReasonText()).isEqualTo("FAKE reason");
        assertThat(recorded.getBlockType()).isEqualTo("PATIENT_920");
        assertThat(recorded.getProviderNo()).isEqualTo("999998");
        assertThat(recorded.getDemographicNo()).isEqualTo(1001);
        assertThat(recorded.getTransactionLogId()).isEqualTo(55L);
        assertThat(recorded.getPcoiOutcomeCode()).isEqualTo(outcome);
    }

    private void openConsentStep() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        OlisFeatureAvailability available = mock(OlisFeatureAvailability.class);
        when(available.isAvailable()).thenReturn(true);
        OlisConfig config = new OlisConfig();
        config.setEnabled(true);
        OlisConfigDao configs = mock(OlisConfigDao.class);
        when(configs.findSingleton()).thenReturn(Optional.of(config));
        PcoiFramePolicyResolver framePolicy = mock(PcoiFramePolicyResolver.class);
        when(framePolicy.frameOrigins()).thenReturn(List.of("https://viewlet.example.test"));
        OlisConsentOverrideCoordinator coordinator = new OlisConsentOverrideCoordinator(contextService, framePolicy,
                viewletLaunchResolver, new PcoiViewletMessageParser(), new OlisAuditLogService(
                        mock(OlisTransactionLogDao.class), overrideLog, mock(OlisAlertEventDao.class),
                        ContextServiceHarness.CLOCK));

        new SubmitOlisConsentContextController(security, available, providerOf(configs), patients, providerOf(grants), providerOf(launchContexts), providerOf(endpoints),
                providerOf(users), providerOf(coordinator), ContextServiceHarness.CLOCK).execute();
    }

    private static Demographic patient() {
        Demographic patient = new Demographic();
        patient.setDemographicNo(1001);
        patient.setLastName("FAKE-Record");
        patient.setFirstName("FAKE-Patient");
        patient.setHcType("ON");
        patient.setHin("9999999901");
        patient.setSex("F");
        patient.setYearOfBirth("1984");
        patient.setMonthOfBirth("05");
        patient.setDateOfBirth("14");
        return patient;
    }
}

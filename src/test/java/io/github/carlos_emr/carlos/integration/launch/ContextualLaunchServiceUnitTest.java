/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.launch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsEndpoint;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsEventResult;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsPatientContext;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsUserContext;
import io.github.carlos_emr.carlos.integration.cms.service.CmsEndpointResolver;
import io.github.carlos_emr.carlos.integration.cms.service.CmsUserContextLoader;
import io.github.carlos_emr.carlos.integration.cms.service.ContextManagementService;
import io.github.carlos_emr.carlos.integration.launch.dto.ContextualLaunchRequest;
import io.github.carlos_emr.carlos.integration.launch.dto.ContextualLaunchResult;
import io.github.carlos_emr.carlos.integration.launch.dto.ContextualLaunchTarget;
import io.github.carlos_emr.carlos.integration.launch.service.ContextualLaunchService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchContext;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchParameters;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdDirectLoginService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLaunchContextResolver;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartOriginValidator;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartEhrLaunchService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mobile.MobileBrowser;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Collections;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * Unit tests for Batch 11a OntarioMD Contextual Launch Service (OTNhub eConsult over ONE ID + CMS,
 * step-up recovery via {@link OneIdReturnDestination#ECONSULT_RESUME}, fail-closed origin allowlist,
 * zero PHI in launch URLs/session notes, and zero SQL outside Ontario).
 *
 * @since 2026-12-21
 */
@Tag("unit")
@DisplayName("Track 2 Batch 11a — OntarioMD Contextual Launch Service")
class ContextualLaunchServiceUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-21T12:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private EReferralConfigDao configDao;
    private OneIdGrantEnforcementService enforcementService;
    private OneIdLaunchContextResolver launchContextResolver;
    private ContextManagementService cmsService;
    private CmsEndpointResolver cmsEndpointResolver;
    private CmsUserContextLoader cmsUserContextLoader;
    private SmartEhrLaunchService ehrLaunchService;
    private DemographicDao demographicDao;
    private DemographicMergedDao mergedDao;
    private ProviderDao providerDao;
    private SecurityInfoManager securityInfoManager;
    private ContextualLaunchService launchService;

    @BeforeEach
    void setUp() {
        configDao = mock(EReferralConfigDao.class);
        enforcementService = mock(OneIdGrantEnforcementService.class);
        launchContextResolver = mock(OneIdLaunchContextResolver.class);
        cmsService = mock(ContextManagementService.class);
        cmsEndpointResolver = mock(CmsEndpointResolver.class);
        cmsUserContextLoader = mock(CmsUserContextLoader.class);
        ehrLaunchService = mock(SmartEhrLaunchService.class);
        demographicDao = mock(DemographicDao.class);
        mergedDao = mock(DemographicMergedDao.class);
        when(demographicDao.getDemographicById(1001)).thenReturn(fakeDemographic(1001, "9876543210"));
        providerDao = mock(ProviderDao.class);
        securityInfoManager = mock(SecurityInfoManager.class);

        EReferralConfig cfg = new EReferralConfig();
        cfg.setId(1);
        cfg.setEnabled(true);
        cfg.setContextualLaunchEnabled(true);
        cfg.setFhirBaseUrl("https://emr.example.test/carlos/fhir/r4");
        cfg.setOtnhubLaunchUrl("https://otnhub.example.test/econsult/launch");
        cfg.setAllowedPartnerOrigins("https://otnhub.example.test,https://pccg.example.test");
        when(configDao.findSingleton()).thenReturn(Optional.of(cfg));

        when(securityInfoManager.hasPrivilege(any(), eq(SmartPrivileges.EREFERRAL), eq("r"), eq(null)))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq(SmartPrivileges.EREFERRAL), eq("r"), eq("1001")))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq(SmartPrivileges.DEMOGRAPHIC), eq("r"), eq("1001")))
                .thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(1001)))
                .thenReturn(true);

        launchService = new ContextualLaunchService(
                new SmartFeatureAvailability(() -> "ON"),
                configDao, enforcementService, launchContextResolver,
                cmsService, cmsEndpointResolver, cmsUserContextLoader,
                ehrLaunchService, new SmartOriginValidator(),
                demographicDao, providerDao, securityInfoManager, null, FIXED_CLOCK);
        launchService.setDemographicMergedDao(mergedDao);
    }

    private void stubDirectOneIdAndCms(MockHttpServletRequest req) {
        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setId(55L);
        grant.setFlowMode(OneIdDirectLoginService.FLOW_MODE_DIRECT);
        OneIdRegistrationProfile profile = mock(OneIdRegistrationProfile.class);
        when(profile.getGatewayClientId()).thenReturn("FAKE-gtwy-client");
        var verified = new OneIdGrantEnforcementService.VerifiedGatewayGrant(
                new OneIdProfileConfig(), profile, grant);
        when(enforcementService.resolveGatewayGrant(req))
                .thenReturn(new OneIdGrantEnforcementService.GatewayGrantDecision(verified, null));

        OneIdLaunchContext oneIdCtx = new OneIdLaunchContext(
                55L, "FAKE-UAO-001", "FAKE Clinic", OneIdLaunchParameters.EMPTY,
                NOW.plusSeconds(600), NOW.plusSeconds(600));
        when(launchContextResolver.resolve(verified)).thenReturn(Optional.of(oneIdCtx));

        when(cmsEndpointResolver.resolve(eq("hub.url"), any()))
                .thenReturn(CmsEndpoint.of("https://cms.example.test", "/cms/v1"));
        CmsUserContext userCtx = mock(CmsUserContext.class);
        when(cmsUserContextLoader.load(eq("999998"), eq(oneIdCtx), any())).thenReturn(userCtx);
        when(cmsService.establishUserContext(any(), eq(userCtx)))
                .thenReturn(CmsEventResult.notNeeded("OH.userLogin", "fake-topic-99"));
        when(cmsService.switchPatient(any(), eq("fake-topic-99"), any(CmsPatientContext.class), eq(1001)))
                .thenReturn(CmsEventResult.notNeeded("Patient-open", "fake-topic-99"));
    }

    @Test
    void shouldLaunchOtnhubEconsultOverOneIdAndCms_withoutPhiInUrl() {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/econsult/launch");
        req.setSecure(true);
        req.getSession(true);
        stubDirectOneIdAndCms(req);
        Provider prov = fakeProvider("999998", "CPSO", "12345");
        when(providerDao.getProvider("999998")).thenReturn(prov);

        when(ehrLaunchService.createEhrLaunch(any(), eq(1001), eq("enc-1"), eq(null), eq(55L), eq("corr-1")))
                .thenReturn(new SmartEhrLaunchService.IssuedLaunch("FAKE-opaque-launch-handle", NOW.plusSeconds(180), "https://emr.example.test/carlos/fhir/r4"));

        var request = new ContextualLaunchRequest(
                ContextualLaunchTarget.OTNHUB_ECONSULT, 1001, "enc-1", null, null, "corr-1");
        when(ehrLaunchService.requireConfiguredIssuer())
                .thenThrow(new SmartProtocolException(404, "not_found", "Disabled"))
                .thenThrow(new SmartProtocolException(503, "temporarily_unavailable", "Missing issuer"))
                .thenReturn("https://emr.example.test/carlos/fhir/r4");
        assertThat(launchService.prepareLaunch(req, fakeClinician(42, "999998"), request).status())
                .isEqualTo(ContextualLaunchResult.Status.DISABLED);
        assertThat(launchService.prepareLaunch(req, fakeClinician(42, "999998"), request).status())
                .isEqualTo(ContextualLaunchResult.Status.UNAVAILABLE);
        verifyNoInteractions(cmsService);
        ContextualLaunchResult result = launchService.prepareLaunch(req, fakeClinician(42, "999998"), request);

        assertThat(result.status()).isEqualTo(ContextualLaunchResult.Status.READY);
        assertThat(result.cmsHubTopic()).isEqualTo("fake-topic-99");
        assertThat(result.launchUrl())
                .startsWith("https://otnhub.example.test/econsult/launch?")
                .contains("launch=FAKE-opaque-launch-handle")
                .contains("uao=FAKE-UAO-001")
                .contains("cms_topic=fake-topic-99")
                .doesNotContain("9876543210")
                .doesNotContain("FAKE-Patient");
        assertThat(result.toString()).doesNotContain("FAKE-opaque-launch-handle");
        verify(cmsService).switchPatient(any(), eq("fake-topic-99"), any(CmsPatientContext.class), eq(1001));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldDenyBeforeOneIdOrCms_whenChartIsMissingOrMarkedMergedWithoutALink(boolean missing) {
        Demographic merged = fakeDemographic(1001, "9876543210");
        merged.setPatientStatus("MERGED");
        when(demographicDao.getDemographicById(1001)).thenReturn(missing ? null : merged);

        var result = launchService.prepareLaunch(new MockHttpServletRequest(), fakeClinician(42, "999998"),
                new ContextualLaunchRequest(ContextualLaunchTarget.OTNHUB_ECONSULT, 1001, null, null, null, "corr-chart"));

        assertThat(result.status()).isEqualTo(ContextualLaunchResult.Status.DENIED);
        assertThat(result.errorCategory()).isEqualTo("PATIENT_CHART_UNAVAILABLE");
        verifyNoInteractions(enforcementService, cmsService, ehrLaunchService);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldSkipPatientOpenAndLaunch_whenChartDisappearsOrMergesDuringCmsLogin(boolean missing) {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/econsult/launch");
        req.setSecure(true);
        req.getSession(true);
        stubDirectOneIdAndCms(req);
        when(cmsService.establishUserContext(any(), any())).thenAnswer(call -> {
            Demographic merged = fakeDemographic(1001, "9876543210");
            merged.setPatientStatus("MERGED");
            when(demographicDao.getDemographicById(1001)).thenReturn(missing ? null : merged);
            return CmsEventResult.notNeeded("OH.userLogin", "fake-topic-99");
        });
        var request = new ContextualLaunchRequest(
                ContextualLaunchTarget.OTNHUB_ECONSULT, 1001, "enc-1", null, null, "corr-1");

        var result = launchService.prepareLaunch(req, fakeClinician(42, "999998"), request);

        assertThat(result.status()).isEqualTo(ContextualLaunchResult.Status.DENIED);
        verify(cmsService).establishUserContext(any(), any());
        verify(cmsService, never()).switchPatient(any(), any(), any(), eq(1001));
        verify(ehrLaunchService, never()).createEhrLaunch(any(), eq(1001), any(), any(), any(), any());
    }

    @Test
    void shouldTriggerOneIdStepUpReturningToEconsultResume_whenNoActiveOneIdGrant() {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/econsult/launch");
        req.setSecure(true);
        req.getSession(true);

        when(enforcementService.resolveGatewayGrant(req)).thenReturn(
                new OneIdGrantEnforcementService.GatewayGrantDecision(
                        null, OneIdGrantEnforcementService.GATEWAY_REFUSAL_NO_ACTIVE_GRANT));

        ContextualLaunchResult result = launchService.prepareLaunch(
                req,
                fakeClinician(42, "999998"),
                new ContextualLaunchRequest(ContextualLaunchTarget.OTNHUB_ECONSULT, 1001, null, null, null, "corr-2"));

        assertThat(result.status()).isEqualTo(ContextualLaunchResult.Status.STEP_UP_REQUIRED);
        assertThat(result.returnDestination()).isEqualTo(OneIdReturnDestination.ECONSULT_RESUME);
        assertThat(result.returnDestination().getApplicationPath()).isEqualTo("/econsult/resume");

        // The session is shared by every eConsult window, so nothing about the patient is kept in it.
        assertThat(Collections.list(req.getSession(false).getAttributeNames())).isEmpty();
    }

    @Test
    void shouldRejectUnlistedOriginAndExecuteZeroSqlOutsideOntario() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        ContextualLaunchResult rejected = launchService.prepareLaunch(
                req,
                fakeClinician(42, "999998"),
                new ContextualLaunchRequest(
                        ContextualLaunchTarget.OTNHUB_ECONSULT, 1001, null, null,
                        "https://untrusted.example.test/steal", "corr-3"));
        assertThat(rejected.status()).isEqualTo(ContextualLaunchResult.Status.UNAVAILABLE);
        assertThat(rejected.errorCategory()).isEqualTo("TARGET_ORIGIN_NOT_ALLOWED");

        // BC region -> ZERO SQL.
        EReferralConfigDao bcDao = mock(EReferralConfigDao.class);
        ContextualLaunchService bcService = new ContextualLaunchService(
                new SmartFeatureAvailability(() -> "BC"),
                bcDao, enforcementService, launchContextResolver,
                cmsService, cmsEndpointResolver, cmsUserContextLoader,
                ehrLaunchService, new SmartOriginValidator(),
                demographicDao, providerDao, securityInfoManager, null, FIXED_CLOCK);
        bcService.setDemographicMergedDao(mergedDao);
        assertThat(bcService.isEnabled()).isFalse();
        assertThat(bcService.prepareLaunch(req, fakeClinician(42, "999998"),
                new ContextualLaunchRequest(ContextualLaunchTarget.OTNHUB_ECONSULT, 1001, null, null, null, "corr-bc"))
                .status()).isEqualTo(ContextualLaunchResult.Status.DISABLED);
        verify(bcDao, never()).findSingleton();
    }

    @Test
    void shouldFailClosed_whenFhirBaseUrlIsBlank() {
        EReferralConfig blankIssuerConfig = new EReferralConfig();
        blankIssuerConfig.setEnabled(true);
        blankIssuerConfig.setContextualLaunchEnabled(true);
        blankIssuerConfig.setOtnhubLaunchUrl("https://otnhub.example.test/econsult/launch");
        blankIssuerConfig.setAllowedPartnerOrigins("https://otnhub.example.test");
        blankIssuerConfig.setFhirBaseUrl("   ");
        when(configDao.findSingleton()).thenReturn(Optional.of(blankIssuerConfig));
        when(ehrLaunchService.requireConfiguredIssuer()).thenThrow(
                new SmartProtocolException(503, "temporarily_unavailable", "FHIR base URL not configured"));

        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/econsult/launch");
        req.setScheme("https");
        req.setServerName("attacker.example.test");
        req.setServerPort(443);
        req.setSecure(true);

        ContextualLaunchResult result = launchService.prepareLaunch(
                req,
                fakeClinician(42, "999998"),
                new ContextualLaunchRequest(ContextualLaunchTarget.OTNHUB_ECONSULT, 1001, null, null, null, "corr-no-iss"));

        assertThat(result.status()).isEqualTo(ContextualLaunchResult.Status.UNAVAILABLE);
        assertThat(result.errorCategory()).isEqualTo("FHIR_BASE_URL_UNCONFIGURED");
        verify(enforcementService, never()).resolveGatewayGrant(any());
        verify(ehrLaunchService, never()).createEhrLaunch(any(), org.mockito.ArgumentMatchers.anyInt(), any(), any(), any(), any());
    }

    @Test
    void shouldMapOntarioHinAndPractitionerCollegeSystems() {
        assertThat(ContextualLaunchService.ONTARIO_HIN_OID).isEqualTo("2.16.840.1.113883.4.59");
        assertThat(ContextualLaunchService.resolvePractitionerIdentifierSystem(fakeProvider("1", "CPSO", "11111")))
                .contains(ContextualLaunchService.CPSO_SYSTEM);
        assertThat(ContextualLaunchService.resolvePractitionerIdentifierSystem(fakeProvider("2", "CNO", "22222")))
                .contains(ContextualLaunchService.CNO_SYSTEM);
        assertThat(ContextualLaunchService.resolvePractitionerIdentifierSystem(fakeProvider("3", "MINC", "33333")))
                .contains(ContextualLaunchService.MINC_SYSTEM);

        CmsPatientContext patientCtx = ContextualLaunchService.buildCmsPatientContext(fakeDemographic(1001, "9876543210"));
        assertThat(patientCtx.missingItems()).isEmpty();
        assertThat(patientCtx.healthCardNumber()).isEqualTo("9876543210");
        assertThat(patientCtx.toString()).doesNotContain("9876543210");
    }

    @Test
    void shouldBindPrimaryDirectOneIdGrantIdOnHybridStepUpSession_andFailClosedIfUnresolved() {
        io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao browserGrantDao =
                mock(io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao.class);
        ContextualLaunchService hybridService = new ContextualLaunchService(
                new SmartFeatureAvailability(() -> "ON"),
                configDao, enforcementService, launchContextResolver, browserGrantDao,
                cmsService, cmsEndpointResolver, cmsUserContextLoader,
                ehrLaunchService, new SmartOriginValidator(),
                demographicDao, providerDao, securityInfoManager, null, FIXED_CLOCK);
        hybridService.setDemographicMergedDao(mergedDao);

        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/econsult/launch");
        req.setSecure(true);
        String primaryHandle = "FAKE-primary-direct-handle-secret";
        req.getSession(true).setAttribute(
                io.github.carlos_emr.carlos.utility.SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, primaryHandle);

        // Gateway resolves a Step-Up grant (id 99), while primary browser session is Direct ONE ID (id 55)
        OneIdBrowserGrant stepUpGrant = new OneIdBrowserGrant();
        stepUpGrant.setId(99L);
        stepUpGrant.setFlowMode("STEP_UP");
        OneIdRegistrationProfile profile = mock(OneIdRegistrationProfile.class);
        when(profile.getGatewayClientId()).thenReturn("FAKE-gtwy-client");
        var verified = new OneIdGrantEnforcementService.VerifiedGatewayGrant(
                new OneIdProfileConfig(), profile, stepUpGrant);
        when(enforcementService.resolveGatewayGrant(req))
                .thenReturn(new OneIdGrantEnforcementService.GatewayGrantDecision(verified, null));

        OneIdLaunchContext oneIdCtx = new OneIdLaunchContext(
                99L, "FAKE-UAO-001", "FAKE Clinic", OneIdLaunchParameters.EMPTY,
                NOW.plusSeconds(600), NOW.plusSeconds(600));
        when(launchContextResolver.resolve(verified)).thenReturn(Optional.of(oneIdCtx));
        when(cmsEndpointResolver.resolve(eq("hub.url"), any()))
                .thenReturn(CmsEndpoint.of("https://cms.example.test", "/cms/v1"));
        CmsUserContext userCtx = mock(CmsUserContext.class);
        when(cmsUserContextLoader.load(eq("999998"), eq(oneIdCtx), any())).thenReturn(userCtx);
        when(cmsService.establishUserContext(any(), eq(userCtx)))
                .thenReturn(CmsEventResult.notNeeded("OH.userLogin", "fake-topic-hybrid"));
        when(cmsService.switchPatient(any(), eq("fake-topic-hybrid"), any(CmsPatientContext.class), eq(1001)))
                .thenReturn(CmsEventResult.notNeeded("Patient-open", "fake-topic-hybrid"));
        when(providerDao.getProvider("999998")).thenReturn(fakeProvider("999998", "CPSO", "12345"));

        // Case 1: primary Direct grant resolves -> MUST bind primary Direct grant id 55L (not null, not 99L)
        OneIdBrowserGrant primaryDirectGrant = new OneIdBrowserGrant();
        primaryDirectGrant.setId(55L);
        primaryDirectGrant.setSecurityNo(42);
        primaryDirectGrant.setFlowMode(OneIdDirectLoginService.FLOW_MODE_DIRECT);
        primaryDirectGrant.setStatus("ACTIVE");
        when(browserGrantDao.findByGrantHandleSha256(any())).thenReturn(Optional.of(primaryDirectGrant));
        when(ehrLaunchService.createEhrLaunch(any(), eq(1001), eq(null), eq(null), eq(55L), eq("corr-hybrid-ok")))
                .thenReturn(new SmartEhrLaunchService.IssuedLaunch("FAKE-hybrid-launch", NOW.plusSeconds(180), "https://emr.example.test/carlos/fhir/r4"));

        ContextualLaunchResult okRes = hybridService.prepareLaunch(
                req, fakeClinician(42, "999998"),
                new ContextualLaunchRequest(ContextualLaunchTarget.OTNHUB_ECONSULT, 1001, null, null, null, "corr-hybrid-ok"));
        assertThat(okRes.status()).isEqualTo(ContextualLaunchResult.Status.READY);
        verify(ehrLaunchService).createEhrLaunch(any(), eq(1001), eq(null), eq(null), eq(55L), eq("corr-hybrid-ok"));

        // Case 2: primary Direct grant cannot be resolved -> MUST fail closed (STEP_UP_REQUIRED), never downgrade!
        when(browserGrantDao.findByGrantHandleSha256(any())).thenReturn(Optional.empty());
        ContextualLaunchResult failRes = hybridService.prepareLaunch(
                req, fakeClinician(42, "999998"),
                new ContextualLaunchRequest(ContextualLaunchTarget.OTNHUB_ECONSULT, 1001, null, null, null, "corr-hybrid-fail"));
        assertThat(failRes.status()).isEqualTo(ContextualLaunchResult.Status.STEP_UP_REQUIRED);
        assertThat(failRes.errorCategory()).isEqualTo("ONEID_PRIMARY_GRANT_UNRESOLVED");
        verify(ehrLaunchService, never()).createEhrLaunch(any(), eq(1001), eq(null), eq(null), eq(null), eq("corr-hybrid-fail"));
    }

    @Test
    void shouldEnforcePerPatientPrivilegeCaisiMergedChartAndShortTx_onPrepareLaunch() throws Exception {
        // LOW-3: prepareLaunch MUST NOT hold an outer @Transactional across outbound CMS HTTPS calls.
        assertThat(ContextualLaunchService.class.getMethod(
                "prepareLaunch",
                jakarta.servlet.http.HttpServletRequest.class,
                LoggedInInfo.class,
                ContextualLaunchRequest.class)
                .getAnnotation(org.springframework.transaction.annotation.Transactional.class)).isNull();

        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/econsult/launch");
        req.setSecure(true);
        ContextualLaunchRequest launchReq = new ContextualLaunchRequest(
                ContextualLaunchTarget.OTNHUB_ECONSULT, 1001, null, null, null, "corr-sec");

        // HIGH-6: per-patient _ereferral$1001 denied (even with global _ereferral r) -> DENIED.
        when(securityInfoManager.hasPrivilege(any(), eq(SmartPrivileges.EREFERRAL), eq("r"), eq("1001")))
                .thenReturn(false);
        assertThat(launchService.prepareLaunch(req, fakeClinician(42, "999998"), launchReq).status())
                .isEqualTo(ContextualLaunchResult.Status.DENIED);
        when(securityInfoManager.hasPrivilege(any(), eq(SmartPrivileges.EREFERRAL), eq("r"), eq("1001")))
                .thenReturn(true);

        // A current merge link rules out the child chart even without a status marker.
        when(mergedDao.findCurrentByDemographicNo(1001))
                .thenReturn(List.of(new io.github.carlos_emr.carlos.commn.model.DemographicMerged()));
        ContextualLaunchResult mergedRes = launchService.prepareLaunch(req, fakeClinician(42, "999998"), launchReq);
        assertThat(mergedRes.status()).isEqualTo(ContextualLaunchResult.Status.DENIED);
        assertThat(mergedRes.errorCategory()).isEqualTo("PATIENT_CHART_UNAVAILABLE");
        when(mergedDao.findCurrentByDemographicNo(1001)).thenReturn(List.of());

        // HIGH-5: CAISI program domain enforced and patient out of domain -> DENIED.
        var cmMgr = mock(io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager.class);
        when(cmMgr.isClientInProgramDomain("999998", "1001")).thenReturn(false);
        launchService.setCaseManagementManager(cmMgr);
        var txMgr = mock(org.springframework.transaction.PlatformTransactionManager.class);
        when(txMgr.getTransaction(any())).thenAnswer(inv -> new org.springframework.transaction.support.SimpleTransactionStatus());
        launchService.setTransactionManager(txMgr);
        var props = io.github.carlos_emr.CarlosProperties.getInstance();
        String prevProgram = props.getProperty("program");
        String prevShow = props.getProperty("program_domain.show_echart");
        try {
            props.setProperty("program", "true");
            props.setProperty("program_domain.show_echart", "false");
            assertThat(launchService.prepareLaunch(req, fakeClinician(42, "999998"), launchReq).status())
                    .isEqualTo(ContextualLaunchResult.Status.DENIED);
        } finally {
            if (prevProgram == null) {
                props.remove("program");
            } else {
                props.setProperty("program", prevProgram);
            }
            if (prevShow == null) {
                props.remove("program_domain.show_echart");
            } else {
                props.setProperty("program_domain.show_echart", prevShow);
            }
        }
        verify(cmsService, never()).switchPatient(any(), any(), any(), eq(1001));
    }

    @Test
    void shouldFailClosedWithUnavailable_whenIssuedLaunchFhirBaseUrlIsBlank() {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/econsult/launch");
        req.setSecure(true);
        req.getSession(true);

        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setId(55L);
        grant.setFlowMode(OneIdDirectLoginService.FLOW_MODE_DIRECT);
        OneIdRegistrationProfile profile = mock(OneIdRegistrationProfile.class);
        when(profile.getGatewayClientId()).thenReturn("FAKE-gtwy-client");
        var verified = new OneIdGrantEnforcementService.VerifiedGatewayGrant(
                new OneIdProfileConfig(), profile, grant);
        when(enforcementService.resolveGatewayGrant(req))
                .thenReturn(new OneIdGrantEnforcementService.GatewayGrantDecision(verified, null));

        OneIdLaunchContext oneIdCtx = new OneIdLaunchContext(
                55L, "FAKE-UAO-001", "FAKE Clinic", OneIdLaunchParameters.EMPTY,
                NOW.plusSeconds(600), NOW.plusSeconds(600));
        when(launchContextResolver.resolve(verified)).thenReturn(Optional.of(oneIdCtx));
        when(cmsEndpointResolver.resolve(eq("hub.url"), any()))
                .thenReturn(CmsEndpoint.of("https://cms.example.test", "/cms/v1"));
        CmsUserContext userCtx = mock(CmsUserContext.class);
        when(cmsUserContextLoader.load(eq("999998"), eq(oneIdCtx), any())).thenReturn(userCtx);
        when(cmsService.establishUserContext(any(), eq(userCtx)))
                .thenReturn(CmsEventResult.notNeeded("OH.userLogin", "fake-topic-99"));
        when(cmsService.switchPatient(any(), eq("fake-topic-99"), any(CmsPatientContext.class), eq(1001)))
                .thenReturn(CmsEventResult.notNeeded("Patient-open", "fake-topic-99"));
        when(demographicDao.getDemographicById(1001)).thenReturn(fakeDemographic(1001, "9876543210"));
        when(providerDao.getProvider("999998")).thenReturn(fakeProvider("999998", "CPSO", "12345"));
        when(ehrLaunchService.requireConfiguredIssuer()).thenReturn("https://emr.example.test/carlos/fhir/r4");
        when(ehrLaunchService.createEhrLaunch(any(), eq(1001), eq("enc-1"), eq(null), eq(55L), eq("corr-blank")))
                .thenReturn(new SmartEhrLaunchService.IssuedLaunch("FAKE-opaque-launch-handle", NOW.plusSeconds(180), "   "));

        var request = new ContextualLaunchRequest(
                ContextualLaunchTarget.OTNHUB_ECONSULT, 1001, "enc-1", null, null, "corr-blank");
        ContextualLaunchResult result = launchService.prepareLaunch(req, fakeClinician(42, "999998"), request);
        assertThat(result.status()).isEqualTo(ContextualLaunchResult.Status.UNAVAILABLE);
        assertThat(result.errorCategory()).isEqualTo("FHIR_BASE_URL_UNCONFIGURED");
    }

    /** With ONE ID connected after a password sign-in the consent page asks for MFA, and only that page does. */
    @ParameterizedTest
    @CsvSource({"true,false,false", "true,true,true", "false,false,true"})
    @DisplayName("should stop a launch that would end at the consent page because MFA is missing")
    void shouldAskForMfa_whenApplicationNeedsConsent(boolean registered, boolean mfa, boolean opened) {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/econsult/launch");
        req.setSecure(true);
        LoggedInInfo staff = fakeClinician(42, "999998");
        staff.setSession(req.getSession(true));
        if (mfa) {
            req.getSession().setAttribute(MobileBrowser.class.getName() + ".verifiedLogin", 42);
        }
        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setId(99L);
        grant.setFlowMode("STEP_UP");
        var verified = new OneIdGrantEnforcementService.VerifiedGatewayGrant(
                new OneIdProfileConfig(), mock(OneIdRegistrationProfile.class), grant);
        when(enforcementService.resolveGatewayGrant(req))
                .thenReturn(new OneIdGrantEnforcementService.GatewayGrantDecision(verified, null));
        when(launchContextResolver.resolve(verified)).thenReturn(Optional.of(new OneIdLaunchContext(
                99L, "FAKE-UAO-001", "FAKE Clinic", OneIdLaunchParameters.EMPTY,
                NOW.plusSeconds(600), NOW.plusSeconds(600))));
        when(ehrLaunchService.createEhrLaunch(any(), eq(1001), any(), any(), any(), any()))
                .thenReturn(new SmartEhrLaunchService.IssuedLaunch("FAKE-launch", NOW.plusSeconds(180),
                        "https://emr.example.test/carlos/fhir/r4"));
        SmartAuditService audit = mock(SmartAuditService.class);
        ContextualLaunchService service = new ContextualLaunchService(
                new SmartFeatureAvailability(() -> "ON"),
                configDao, enforcementService, launchContextResolver,
                null, null, null, ehrLaunchService, new SmartOriginValidator(),
                demographicDao, providerDao, securityInfoManager, audit, FIXED_CLOCK);
        SmartAuthorizationService applications = mock(SmartAuthorizationService.class);
        when(applications.resolveRegisteredCorsOrigins())
                .thenReturn(registered ? Set.of("https://otnhub.example.test") : Set.of("https://pccg.example.test"));
        service.setDemographicMergedDao(mergedDao);
        service.setAuthorizationService(applications);

        ContextualLaunchResult result = service.prepareLaunch(req, staff,
                new ContextualLaunchRequest(ContextualLaunchTarget.OTNHUB_ECONSULT, 1001, null, null, null, "corr-mfa"));

        if (opened) {
            assertThat(result.status()).isEqualTo(ContextualLaunchResult.Status.READY);
            return;
        }
        assertThat(result.errorCategory()).isEqualTo(ContextualLaunchResult.MFA_REQUIRED);
        assertThat(result.isExplainedToUser()).isTrue();
        verify(ehrLaunchService, never()).createEhrLaunch(any(), any(Integer.class), any(), any(), any(), any());
        verify(audit).record(eq("999998"), eq(1001), eq("CONTEXTUAL_LAUNCH"), any(), any(), eq("DENIED"),
                eq("corr-mfa"), eq("NATIVE_MFA_REQUIRED"));
    }

    private static LoggedInInfo fakeClinician(int secNo, String provNo) {
        Security sec = new Security();
        sec.setSecurityNo(secNo);
        sec.setProviderNo(provNo);
        Provider prov = new Provider();
        prov.setProviderNo(provNo);
        LoggedInInfo info = new LoggedInInfo();
        info.setLoggedInSecurity(sec);
        info.setLoggedInProvider(prov);
        return info;
    }

    private static Demographic fakeDemographic(int id, String hin) {
        Demographic d = new Demographic();
        d.setDemographicNo(id);
        d.setHcType("ON");
        d.setHin(hin);
        d.setFirstName("FAKE-Patient");
        d.setLastName("FAKE-Record");
        d.setSex("F");
        d.setYearOfBirth("1985");
        d.setMonthOfBirth("04");
        d.setDateOfBirth("12");
        return d;
    }

    private static Provider fakeProvider(String no, String type, String licence) {
        Provider p = new Provider();
        p.setProviderNo(no);
        p.setPractitionerNoType(type);
        p.setPractitionerNo(licence);
        return p;
    }
}

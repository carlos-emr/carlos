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
package io.github.carlos_emr.carlos.integration.smart;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.demographic.cdsimport.web.CdsImportMaintenanceFilter;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartKeyEnvelopeService;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuthorizationDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartClientDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartLaunchContextDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4ResourcePolicy;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartSigningKeyDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAdminService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator;
import io.github.carlos_emr.carlos.integration.smart.web.FhirR4EndpointDispatcher;
import io.github.carlos_emr.carlos.integration.smart.web.FhirSmartProtocolFilter;
import io.github.carlos_emr.carlos.integration.smart.web.RevokeSmartGrants2Action;
import io.github.carlos_emr.carlos.integration.smart.web.SmartBrowser;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.servlet.FilterChain;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Unit tests for Batch 11a Tier 1 {@link FhirSmartProtocolFilter}, {@link SmartBrowser}, and
 * {@link SmartGrantRevocationCollaborator} (including the regional ONE ID guard and atomic
 * UAO deactivation revocation). Uses synthetic FAKE-* data exclusively.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@DisplayName("Track 2 Batch 11a — SMART Protocol Filter, Browser Staging & Revocation Collaborator")
class SmartRevocationAndFilterUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-21T12:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Test
    void shouldServeDiscoveryMetadataAndJwks_andNeverInvokeFilterChain() throws Exception {
        SmartAuthorizationService authSvc = mock(SmartAuthorizationService.class);
        SmartAdminService adminSvc = mock(SmartAdminService.class);
        SmartPlatformConfig cfg = new SmartPlatformConfig();
        cfg.setSmartEnabled(true);
        cfg.setFhirBaseUrl("https://emr.example.test/carlos/fhir/r4");
        when(authSvc.loadEnabledSmartConfig()).thenReturn(Optional.of(cfg));
        when(authSvc.resolveFhirBaseUrl(any(), any())).thenReturn("https://emr.example.test/carlos/fhir/r4");
        when(authSvc.resolveRegisteredCorsOrigins()).thenReturn(Set.of("https://partner.example.test"));
        when(adminSvc.exportPublicJwks()).thenReturn(Map.of("keys", List.of()));

        FhirSmartProtocolFilter filter = new FhirSmartProtocolFilter(authSvc, adminSvc, List.of(), mock(FhirR4ResourcePolicy.class), FIXED_CLOCK);
        CdsImportMaintenanceFilter maintOff = mock(CdsImportMaintenanceFilter.class);
        when(maintOff.blocksClinicalAccess(any())).thenReturn(false);
        filter.setMaintenanceFilter(maintOff);
        FilterChain chain = mock(FilterChain.class);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/carlos/fhir/r4/.well-known/smart-configuration");
        req.setContextPath("/carlos");
        req.setServletPath("/fhir/r4/.well-known/smart-configuration");
        req.setSecure(true);
        req.addHeader("Origin", "https://partner.example.test");
        MockHttpServletResponse res = new MockHttpServletResponse();

        filter.doFilter(req, res, chain);
        verify(chain, never()).doFilter(any(), any());
        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(res.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(res.getHeader("Referrer-Policy")).isEqualTo("no-referrer");
        assertThat(res.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(res.getHeader("X-Correlation-ID")).isNotBlank();
        assertThat(res.getHeader("Access-Control-Allow-Origin")).isEqualTo("https://partner.example.test");
        assertThat(res.getContentAsString()).contains("authorization_endpoint").contains("private_key_jwt");

        // Unregistered origin gets no CORS header.
        MockHttpServletRequest badOrigin = new MockHttpServletRequest("GET", "/carlos/fhir/r4/metadata");
        badOrigin.setContextPath("/carlos");
        badOrigin.setServletPath("/fhir/r4/metadata");
        badOrigin.setSecure(true);
        badOrigin.addHeader("Origin", "https://evil.example.test");
        MockHttpServletResponse metaRes = new MockHttpServletResponse();
        filter.doFilter(badOrigin, metaRes, chain);
        assertThat(metaRes.getStatus()).isEqualTo(200);
        assertThat(metaRes.getContentType()).contains("application/fhir+json");
        assertThat(metaRes.getHeader("Access-Control-Allow-Origin")).isNull();
    }

    @Test
    void shouldFailClosedOnNonHttpsUnauthenticatedAuthorizeAndMaintenance() throws Exception {
        SmartAuthorizationService authSvc = mock(SmartAuthorizationService.class);
        SmartAdminService adminSvc = mock(SmartAdminService.class);
        SmartPlatformConfig cfg = new SmartPlatformConfig();
        cfg.setSmartEnabled(true);
        when(authSvc.loadEnabledSmartConfig()).thenReturn(Optional.of(cfg));
        when(authSvc.resolveFhirBaseUrl(any(), any())).thenReturn("https://emr.example.test/carlos/fhir/r4");

        FhirSmartProtocolFilter filter = new FhirSmartProtocolFilter(authSvc, adminSvc, List.of(), mock(FhirR4ResourcePolicy.class), FIXED_CLOCK);
        FilterChain chain = mock(FilterChain.class);

        // Non-HTTPS rejected.
        MockHttpServletRequest httpReq = new MockHttpServletRequest("GET", "/carlos/fhir/r4/.well-known/smart-configuration");
        httpReq.setContextPath("/carlos");
        httpReq.setServletPath("/fhir/r4/.well-known/smart-configuration");
        httpReq.setSecure(false);
        MockHttpServletResponse httpRes = new MockHttpServletResponse();
        filter.doFilter(httpReq, httpRes, chain);
        assertThat(httpRes.getStatus()).isEqualTo(400);
        assertThat(httpRes.getContentAsString()).contains("https_required");

        // Unauthenticated /fhir/r4/smart/authorize fails closed with login_required (EHR-launch-only).
        CdsImportMaintenanceFilter maintOff = mock(CdsImportMaintenanceFilter.class);
        when(maintOff.blocksClinicalAccess(any())).thenReturn(false);
        filter.setMaintenanceFilter(maintOff);

        MockHttpServletRequest unauthReq = new MockHttpServletRequest("GET", "/carlos/fhir/r4/smart/authorize");
        unauthReq.setContextPath("/carlos");
        unauthReq.setServletPath("/fhir/r4/smart/authorize");
        unauthReq.setSecure(true);
        MockHttpServletResponse unauthRes = new MockHttpServletResponse();
        filter.doFilter(unauthReq, unauthRes, chain);
        assertThat(unauthRes.getStatus()).isEqualTo(401);
        assertThat(unauthRes.getContentAsString()).contains("login_required");

        // Maintenance active fails closed with 503 temporarily_unavailable.
        CdsImportMaintenanceFilter maintOn = mock(CdsImportMaintenanceFilter.class);
        when(maintOn.blocksClinicalAccess(any())).thenReturn(true);
        filter.setMaintenanceFilter(maintOn);

        MockHttpServletRequest maintReq = new MockHttpServletRequest("GET", "/carlos/fhir/r4/smart/authorize");
        maintReq.setContextPath("/carlos");
        maintReq.setServletPath("/fhir/r4/smart/authorize");
        maintReq.setSecure(true);
        MockHttpServletResponse maintRes = new MockHttpServletResponse();
        filter.doFilter(maintReq, maintRes, chain);
        assertThat(maintRes.getStatus()).isEqualTo(503);
        assertThat(maintRes.getContentAsString()).contains("temporarily_unavailable");
    }

    @Test
    void shouldDispatchAuthenticatedBearerRequestToRegisteredFhirDispatcher() throws Exception {
        SmartAuthorizationService authSvc = mock(SmartAuthorizationService.class);
        SmartAdminService adminSvc = mock(SmartAdminService.class);
        SmartPlatformConfig cfg = new SmartPlatformConfig();
        cfg.setSmartEnabled(true);
        when(authSvc.loadEnabledSmartConfig()).thenReturn(Optional.of(cfg));
        when(authSvc.resolveFhirBaseUrl(any(), any())).thenReturn("https://emr.example.test/carlos/fhir/r4");
        var principal = new SmartAuthorizationService.SmartPrincipal(
                "grant-1", "FAKE-client", "999998", 42, 1001, null, null, "patient/Patient.rs", null, "NATIVE_MFA");
        when(authSvc.authenticateBearerToken(eq("FAKE-bearer-token"), any())).thenReturn(principal);

        AtomicBoolean invoked = new AtomicBoolean(false);
        FhirR4EndpointDispatcher dispatcher = new FhirR4EndpointDispatcher() {
            @Override
            public boolean handles(String subPath, String method) {
                return "/Patient/1001".equals(subPath) && "GET".equals(method);
            }

            @Override
            public void handle(
                    jakarta.servlet.http.HttpServletRequest request,
                    jakarta.servlet.http.HttpServletResponse response,
                    SmartAuthorizationService.SmartPrincipal p,
                    String subPath,
                    String correlationId) throws java.io.IOException {
                invoked.set(true);
                response.setStatus(200);
                response.setContentType("application/fhir+json");
                response.getOutputStream().write("{\"resourceType\":\"Patient\"}".getBytes(StandardCharsets.UTF_8));
            }
        };

        FhirSmartProtocolFilter filter = new FhirSmartProtocolFilter(authSvc, adminSvc, List.of(dispatcher), mock(FhirR4ResourcePolicy.class), FIXED_CLOCK);
        CdsImportMaintenanceFilter maintOff = mock(CdsImportMaintenanceFilter.class);
        when(maintOff.blocksClinicalAccess(any())).thenReturn(false);
        filter.setMaintenanceFilter(maintOff);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/carlos/fhir/r4/Patient/1001");
        req.setContextPath("/carlos");
        req.setServletPath("/fhir/r4/Patient/1001");
        req.setSecure(true);
        req.addHeader("Authorization", "Bearer FAKE-bearer-token");
        MockHttpServletResponse res = new MockHttpServletResponse();

        filter.doFilter(req, res, mock(FilterChain.class));
        assertThat(invoked.get()).isTrue();
        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(res.getContentAsString()).contains("\"Patient\"");
    }

    @Test
    void shouldBoundSmartBrowserPendingHandlesAndKeepToStringRedacted() {
        MockHttpServletRequest req = new MockHttpServletRequest();
        Security sec = new Security();
        sec.setSecurityNo(42);
        req.getSession(true).setAttribute(SessionConstants.LOGGED_IN_SECURITY, sec);

        long nowEpoch = Instant.now().getEpochSecond();
        for (int i = 0; i < 10; i++) {
            String h = String.format("FAKEhandle%033d", i);
            SmartBrowser.stage(req, h, nowEpoch);
        }
        List<SmartBrowser.Attempt> pending = SmartBrowser.pending(req.getSession(false));
        assertThat(pending).hasSize(SmartBrowser.MAX_PENDING_PER_SESSION);
        assertThat(pending.getFirst().toString()).isEqualTo("Attempt[protected]");
    }

    @Test
    void shouldInvalidateLaunchesAndRevokeGrantsInBoundedBatches_whenRoleHasManyProviders() {
        SmartAuthorizationDao grants = mock(SmartAuthorizationDao.class);
        SmartLaunchContextDao launches = mock(SmartLaunchContextDao.class);
        var revoker = new SmartGrantRevocationCollaborator(
                new SmartFeatureAvailability(() -> "BC"), grants, launches, FIXED_CLOCK);
        List<String> providers = IntStream.range(100000, 100501).mapToObj(Integer::toString).toList();
        List<String> first = providers.subList(0, 500);
        List<String> last = providers.subList(500, 501);
        String reason = "PROVIDER_OR_ROLE_CHANGED";
        when(grants.revokeByProviderNos(first, reason, NOW)).thenReturn(12);
        when(grants.revokeByProviderNos(last, reason, NOW)).thenReturn(1);

        assertThat(revoker.revokeByProviderNos(List.of(), reason)).isZero();
        org.mockito.Mockito.verifyNoInteractions(grants, launches);
        assertThat(revoker.revokeByProviderNos(providers, reason)).isEqualTo(13);
        var order = inOrder(launches, grants);
        order.verify(launches).invalidateByProviderNos(first, NOW);
        order.verify(grants).revokeByProviderNos(first, reason, NOW);
        order.verify(launches).invalidateByProviderNos(last, NOW);
        order.verify(grants).revokeByProviderNos(last, reason, NOW);
        org.mockito.Mockito.verifyNoMoreInteractions(launches, grants);
    }

    @Test
    void shouldRevokeSmartGrantsAcrossAllCollaboratorMethods_andSkipOneIdTablesOutsideOntario() {
        SmartAuthorizationDao authDao = mock(SmartAuthorizationDao.class);
        SmartLaunchContextDao launchDao = mock(SmartLaunchContextDao.class);
        OneIdBrowserGrantDao oneIdGrantDao = mock(OneIdBrowserGrantDao.class);
        OneIdTokenCleanupQueueDao cleanupDao = mock(OneIdTokenCleanupQueueDao.class);

        // Common revocation runs everywhere, but UAO deactivation must not query ONE ID.
        SmartGrantRevocationCollaborator bcCollab = new SmartGrantRevocationCollaborator(
                new SmartFeatureAvailability(() -> "BC"), authDao, launchDao, FIXED_CLOCK);
        assertThat(bcCollab.revokeBySecurityNo(null, "PASSWORD_CHANGED")).isZero();
        assertThat(bcCollab.revokeByProviderNo(" ", "PROVIDER_DEACTIVATED")).isZero();
        assertThat(bcCollab.revokeByOneIdBrowserGrantId(null, "ONEID_FULL_LOGOUT")).isZero();
        assertThat(bcCollab.revokeBySecurityNo(42, "PASSWORD_CHANGED")).isZero();
        assertThat(bcCollab.revokeByProviderNo("999998", "PROVIDER_DEACTIVATED")).isZero();
        assertThat(bcCollab.revokeByOneIdBrowserGrantId(77L, "ONEID_FULL_LOGOUT")).isZero();
        assertThat(bcCollab.revokeAll(null)).isZero();
        assertThat(bcCollab.revokeAll("ADMIN_SMART_REVOKE_ALL")).isZero();
        assertThat(bcCollab.revokeAllOneIdBacked("ONEID_MODE_DISABLED")).isZero();
        assertThat(bcCollab.revokeOnUaoDeactivation(oneIdGrantDao, cleanupDao, "dep".getBytes(StandardCharsets.UTF_8), "999998", "UAO-1")).isZero();
        verify(authDao).revokeBySecurityNo(42, "PASSWORD_CHANGED", NOW);
        verify(launchDao).invalidateBySecurityNo(42, NOW);
        verify(authDao).revokeByProviderNo("999998", "PROVIDER_DEACTIVATED", NOW);
        verify(launchDao, org.mockito.Mockito.times(2)).invalidateAll(NOW);
        verify(authDao).revokeAll("LIFECYCLE_REVOKED", NOW);
        verify(authDao).revokeAll("ADMIN_SMART_REVOKE_ALL", NOW);
        org.mockito.Mockito.verifyNoInteractions(oneIdGrantDao, cleanupDao);
        org.mockito.Mockito.clearInvocations(authDao, launchDao);

        // Ontario: all revocation methods execute atomically.
        SmartGrantRevocationCollaborator onCollab = new SmartGrantRevocationCollaborator(
                new SmartFeatureAvailability(() -> "ON"), authDao, launchDao, FIXED_CLOCK);
        onCollab.revokeBySecurityNo(42, "MFA_RESET");
        onCollab.revokeByProviderNo("999998", "PROVIDER_DEACTIVATED");
        onCollab.revokeByOneIdBrowserGrantId(77L, "ONEID_DISCONNECTED");
        onCollab.revokeAll("ADMIN_SMART_REVOKE_ALL");
        onCollab.revokeAllOneIdBacked("ONEID_PROFILE_ACTIVATED");
        byte[] depBytes = "dep-on".getBytes(StandardCharsets.UTF_8);
        onCollab.revokeOnUaoDeactivation(oneIdGrantDao, cleanupDao, depBytes, "999998", "UAO-FAKE-1");

        verify(launchDao).invalidateBySecurityNo(42, NOW);
        verify(authDao).revokeBySecurityNo(42, "MFA_RESET", NOW);
        verify(launchDao).invalidateByProviderNo("999998", NOW);
        verify(authDao).revokeByProviderNo("999998", "PROVIDER_DEACTIVATED", NOW);
        verify(launchDao).invalidateByOneIdBrowserGrantId(77L, NOW);
        verify(authDao).revokeByOneIdBrowserGrantId(77L, "ONEID_DISCONNECTED", NOW);
        verify(launchDao).invalidateAll(NOW);
        verify(authDao).revokeAll("ADMIN_SMART_REVOKE_ALL", NOW);
        verify(launchDao).invalidateAllOneIdBacked(NOW);
        verify(authDao).revokeAllOneIdBacked("ONEID_PROFILE_ACTIVATED", NOW);
        verify(oneIdGrantDao).revokeByDeploymentProviderAndUao(depBytes, "999998", "UAO-FAKE-1", NOW);
        verify(cleanupDao).transitionHeldToPendingByRevokedProviderAndUao(depBytes, "999998", "UAO-FAKE-1", NOW);
        verify(launchDao).invalidateOneIdBackedByProviderNo("999998", NOW);
        verify(authDao).revokeOneIdBackedByProviderNo("999998", "ONEID_UAO_DEACTIVATED", NOW);
    }

    @Test
    void shouldCheckCdsMaintenanceBeforeAnyConfigOrCorsSql_inProtocolAndAuthorizeFilters() throws Exception {
        // Phase C B7: maintenance check MUST run before loadEnabledSmartConfig() / applyCorsHeaders()
        SmartAuthorizationService authSvc = mock(SmartAuthorizationService.class);
        SmartAdminService adminSvc = mock(SmartAdminService.class);
        CdsImportMaintenanceFilter maintOn = mock(CdsImportMaintenanceFilter.class);
        when(maintOn.blocksClinicalAccess(any())).thenReturn(true);

        FhirSmartProtocolFilter protoFilter = new FhirSmartProtocolFilter(authSvc, adminSvc, List.of(), mock(FhirR4ResourcePolicy.class), FIXED_CLOCK);
        protoFilter.setMaintenanceFilter(maintOn);

        MockHttpServletRequest protoReq = new MockHttpServletRequest("GET", "/carlos/fhir/r4/Patient/1001");
        protoReq.setContextPath("/carlos");
        protoReq.setServletPath("/fhir/r4/Patient/1001");
        protoReq.setSecure(true);
        protoReq.addHeader("Origin", "https://partner.example.test");
        MockHttpServletResponse protoRes = new MockHttpServletResponse();
        protoFilter.doFilter(protoReq, protoRes, mock(FilterChain.class));
        assertThat(protoRes.getStatus()).isEqualTo(503);
        verify(authSvc, never()).loadEnabledSmartConfig();
        verify(authSvc, never()).resolveRegisteredCorsOrigins();

        // Authorize filter on /smart/consent during maintenance abandons pending consent & forwards to denied.jsp with 0 SQL
        io.github.carlos_emr.carlos.integration.smart.service.SmartDirectOneIdVerifier oneIdVerifier =
                mock(io.github.carlos_emr.carlos.integration.smart.service.SmartDirectOneIdVerifier.class);
        io.github.carlos_emr.carlos.managers.SecurityInfoManager secMgr =
                mock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class);
        io.github.carlos_emr.carlos.integration.smart.web.FhirSmartAuthorizeFilter authFilter =
                new io.github.carlos_emr.carlos.integration.smart.web.FhirSmartAuthorizeFilter(
                        authSvc, oneIdVerifier, secMgr);
        authFilter.setMaintenanceFilter(maintOn);

        var pending = new SmartAuthorizationService.PendingConsent(
                "FAKEhandle012345678901234567890123456789012",
                "FAKE-client", "FAKE App", "https://partner.example.test/cb",
                "patient/Patient.rs", List.of("patient/Patient.rs"), "st-1",
                "FAKE-challenge", 10L, "999998", 42, 1001, null, null, null,
                io.github.carlos_emr.carlos.integration.smart.model.SmartLaunchContext.AUTH_METHOD_NATIVE_MFA,
                "https://emr.example.test/carlos/fhir/r4",
                NOW, NOW.plusSeconds(300));
        when(authSvc.abandonPendingConsent(pending.handle())).thenReturn(Optional.of(pending));

        MockHttpServletRequest consentReq = new MockHttpServletRequest("GET", "/carlos/smart/consent");
        consentReq.setContextPath("/carlos");
        consentReq.setServletPath("/smart/consent");
        consentReq.setSecure(true);
        consentReq.setParameter("request", pending.handle());
        Security consentSec = new Security();
        consentSec.setSecurityNo(42);
        consentSec.setProviderNo("999998");
        io.github.carlos_emr.carlos.commn.model.Provider consentProv =
                new io.github.carlos_emr.carlos.commn.model.Provider();
        consentProv.setProviderNo("999998");
        io.github.carlos_emr.carlos.utility.LoggedInInfo consentStaff =
                new io.github.carlos_emr.carlos.utility.LoggedInInfo();
        consentStaff.setLoggedInSecurity(consentSec);
        consentStaff.setLoggedInProvider(consentProv);
        consentReq.getSession(true).setAttribute(SessionConstants.LOGGED_IN_SECURITY, consentSec);
        consentReq.getSession().setAttribute(consentStaff.LOGGED_IN_INFO_KEY, consentStaff);
        SmartBrowser.stage(consentReq, pending.handle(), Instant.now().getEpochSecond());
        MockHttpServletResponse consentRes = new MockHttpServletResponse();
        var guard = mock(org.owasp.csrfguard.CsrfGuard.class, org.mockito.Mockito.RETURNS_DEEP_STUBS);
        when(guard.isEnabled()).thenReturn(true);
        when(guard.getLogicalSessionExtractor().extract(any()).getKey()).thenReturn("FAKE-session-key");
        when(guard.getTokenService().getMasterToken("FAKE-session-key")).thenReturn("FAKE-csrf-token");
        try (var csrf = org.mockito.Mockito.mockStatic(org.owasp.csrfguard.CsrfGuard.class)) {
            csrf.when(org.owasp.csrfguard.CsrfGuard::getInstance).thenReturn(guard);
            authFilter.doFilter(consentReq, consentRes, mock(FilterChain.class));
        }

        assertThat(consentReq.getAttribute("smartDeniedReason")).isEqualTo("Paused");
        assertThat(consentRes.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/smart/denied.jsp");
        verify(authSvc).abandonPendingConsent(pending.handle());
        verify(authSvc, never()).loadEnabledSmartConfig();
    }

    @Test
    void shouldRequireNativeMfaAttributeForNativeMfaLaunches_andRejectHybridBypass() {
        // Phase C B4: Direct ONE ID session attribute must NOT satisfy AUTH_METHOD_NATIVE_MFA
        MockHttpServletRequest req = new MockHttpServletRequest();
        Security sec = new Security();
        sec.setSecurityNo(42);
        sec.setProviderNo("999998");
        io.github.carlos_emr.carlos.commn.model.Provider prov = new io.github.carlos_emr.carlos.commn.model.Provider();
        prov.setProviderNo("999998");
        req.getSession(true).setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, "FAKE-direct-handle");

        io.github.carlos_emr.carlos.utility.LoggedInInfo staff = new io.github.carlos_emr.carlos.utility.LoggedInInfo();
        staff.setLoggedInSecurity(sec);
        staff.setLoggedInProvider(prov);
        staff.setSession(req.getSession(false));

        assertThat(SmartBrowser.isClinicianAssuranceVerified(
                staff, io.github.carlos_emr.carlos.integration.smart.model.SmartLaunchContext.AUTH_METHOD_ONEID_DIRECT))
                .isTrue();
        assertThat(SmartBrowser.isClinicianAssuranceVerified(
                staff, io.github.carlos_emr.carlos.integration.smart.model.SmartLaunchContext.AUTH_METHOD_NATIVE_MFA))
                .isFalse();

        // Adding MobileBrowser verifiedLogin attribute matching securityNo satisfies AUTH_METHOD_NATIVE_MFA
        String verifiedAttr = io.github.carlos_emr.carlos.mobile.MobileBrowser.class.getName() + ".verifiedLogin";
        req.getSession(false).setAttribute(verifiedAttr, Integer.valueOf(42));
        assertThat(SmartBrowser.isClinicianAssuranceVerified(
                staff, io.github.carlos_emr.carlos.integration.smart.model.SmartLaunchContext.AUTH_METHOD_NATIVE_MFA))
                .isTrue();
    }

    @Test
    void shouldRevokeAllGrantsAndLaunchesViaDaoAndAdminAction_withoutLimitingToOneId() throws Exception {
        jakarta.persistence.EntityManager em = mock(jakarta.persistence.EntityManager.class);
        jakarta.persistence.Query authQuery = mock(jakarta.persistence.Query.class);
        jakarta.persistence.Query launchQuery = mock(jakarta.persistence.Query.class);
        org.mockito.ArgumentCaptor<String> jpqlCaptor = org.mockito.ArgumentCaptor.forClass(String.class);
        when(em.createQuery(jpqlCaptor.capture())).thenReturn(authQuery, launchQuery);
        when(authQuery.setParameter(any(String.class), any())).thenReturn(authQuery);
        when(authQuery.executeUpdate()).thenReturn(3);
        when(launchQuery.setParameter(any(String.class), any())).thenReturn(launchQuery);
        when(launchQuery.executeUpdate()).thenReturn(2);

        SmartAuthorizationDao authDao = new SmartAuthorizationDao();
        org.springframework.test.util.ReflectionTestUtils.setField(authDao, "entityManager", em);
        assertThat(authDao.revokeAll("ADMIN_SMART_REVOKE_ALL", NOW)).isEqualTo(3);

        SmartLaunchContextDao launchDao = new SmartLaunchContextDao();
        org.springframework.test.util.ReflectionTestUtils.setField(launchDao, "entityManager", em);
        assertThat(launchDao.invalidateAll(NOW)).isEqualTo(2);

        assertThat(jpqlCaptor.getAllValues().get(0))
                .contains("UPDATE SmartAuthorization")
                .doesNotContain("oneIdBrowserGrantId")
                .doesNotContain("authMethod");
        assertThat(jpqlCaptor.getAllValues().get(1))
                .contains("UPDATE SmartLaunchContext")
                .doesNotContain("oneIdBrowserGrantId")
                .doesNotContain("authMethod");

        io.github.carlos_emr.carlos.managers.SecurityInfoManager sec =
                mock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class);
        SmartGrantRevocationCollaborator collab = mock(SmartGrantRevocationCollaborator.class);
        io.github.carlos_emr.carlos.utility.LoggedInInfo admin = new io.github.carlos_emr.carlos.utility.LoggedInInfo();
        when(sec.hasPrivilege(admin, io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges.SMART_ADMIN, "w", null))
                .thenReturn(true);

        try {
            org.apache.struts2.ActionContext.of().bind();
            MockHttpServletRequest bulkReq = new MockHttpServletRequest("POST", "/carlos/admin/smart/revokeGrants");
            bulkReq.setContextPath("/carlos");
            bulkReq.getSession(true).setAttribute(admin.LOGGED_IN_INFO_KEY, admin);
            MockHttpServletResponse bulkRes = new MockHttpServletResponse();
            org.apache.struts2.ServletActionContext.setRequest(bulkReq);
            org.apache.struts2.ServletActionContext.setResponse(bulkRes);

            SmartAuditService audit = mock(SmartAuditService.class);
            SmartAdminService service = new SmartAdminService(mock(SmartPlatformConfigDao.class),
                    mock(SmartClientDao.class), mock(SmartSigningKeyDao.class), mock(SmartKeyEnvelopeService.class),
                    null, sec, audit, FIXED_CLOCK);
            service.setRevocationCollaborator(collab);
            for (String scope : new String[]{null, "unknown", "provider", "client"}) {
                for (String value : new String[]{null, "", "   ", "9".repeat(129)}) {
                    var invalid = new RevokeSmartGrants2Action(sec, service);
                    invalid.setScope(scope);
                    if ("client".equals(scope)) {
                        invalid.setTargetClientId(value);
                    } else {
                        invalid.setTargetProviderNo(value);
                    }
                    MockHttpServletResponse invalidRes = new MockHttpServletResponse();
                    org.apache.struts2.ServletActionContext.setResponse(invalidRes);
                    invalid.execute();
                    assertThat(invalidRes.getStatus()).isEqualTo(400);
                }
            }
            var conflict = new RevokeSmartGrants2Action(sec, service);
            conflict.setTargetProviderNo("999998");
            conflict.setScope("all");
            org.apache.struts2.ServletActionContext.setResponse(bulkRes);
            conflict.execute();
            assertThat(bulkRes.getStatus()).isEqualTo(400);
            for (String field : new String[]{"targetClientId", "targetProviderNo"}) {
                bulkReq.setParameter(field, "");
                var ambiguous = new RevokeSmartGrants2Action(sec, service);
                ambiguous.setScope("all");
                MockHttpServletResponse rejected = new MockHttpServletResponse();
                org.apache.struts2.ServletActionContext.setResponse(rejected);
                ambiguous.execute();
                assertThat(rejected.getStatus()).isEqualTo(400);
                bulkReq.removeParameter(field);
            }
            bulkReq.setMethod("GET");
            var guarded = new RevokeSmartGrants2Action(sec, service);
            guarded.setScope("all");
            var getResponse = new MockHttpServletResponse();
            org.apache.struts2.ServletActionContext.setResponse(getResponse);
            guarded.execute();
            assertThat(getResponse.getStatus()).isEqualTo(405);
            bulkReq.setMethod("POST");
            var unprivileged = new RevokeSmartGrants2Action(
                    mock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class), service);
            unprivileged.setScope("all");
            assertThatThrownBy(unprivileged::execute).isInstanceOf(SecurityException.class);
            assertThatThrownBy(() -> service.revokeGrants(admin, null, null, false))
                    .isInstanceOf(io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException.class);
            assertThatThrownBy(() -> service.revokeGrants(admin, "   ", null, false))
                    .isInstanceOf(io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException.class);
            assertThatThrownBy(() -> service.revokeGrants(admin, null, "   ", false))
                    .isInstanceOf(io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException.class);
            org.mockito.Mockito.verifyNoInteractions(collab, audit);

            bulkRes = new MockHttpServletResponse();
            org.apache.struts2.ServletActionContext.setResponse(bulkRes);
            var bulkAction = new RevokeSmartGrants2Action(sec, service);
            bulkAction.setScope("all");
            bulkAction.execute();
            assertThat(bulkRes.getStatus()).isEqualTo(303);
            verify(collab).revokeAll("ADMIN_SMART_REVOKE_ALL");
            verify(collab, never()).revokeAllOneIdBacked(any());

            MockHttpServletResponse provRes = new MockHttpServletResponse();
            org.apache.struts2.ServletActionContext.setResponse(provRes);
            var provAction = new RevokeSmartGrants2Action(sec, service);
            provAction.setScope("provider");
            provAction.setTargetProviderNo(" 999998 ");
            provAction.execute();
            assertThat(provRes.getStatus()).isEqualTo(303);
            verify(collab).revokeByProviderNo("999998", "ADMIN_SMART_REVOKE");
            verify(audit).recordSuccess(admin.getLoggedInProviderNo(), null, "ADMIN_SMART_REVOKE",
                    "ADMIN", null, null, "999998");
        } finally {
            org.apache.struts2.ActionContext.clear();
        }
    }

    @Test
    void shouldAcceptNullDispatchersList_inFhirSmartProtocolFilter() throws Exception {
        SmartAuthorizationService authSvc = mock(SmartAuthorizationService.class);
        SmartAdminService adminSvc = mock(SmartAdminService.class);
        SmartPlatformConfig cfg = new SmartPlatformConfig();
        cfg.setSmartEnabled(true);
        cfg.setFhirBaseUrl("https://emr.example.test/carlos/fhir/r4");
        when(authSvc.loadEnabledSmartConfig()).thenReturn(Optional.of(cfg));
        when(authSvc.resolveFhirBaseUrl(any(), any())).thenReturn("https://emr.example.test/carlos/fhir/r4");
        when(authSvc.authenticateBearerToken(any(), any())).thenReturn(
                new SmartAuthorizationService.SmartPrincipal(
                        "g-null", "client", "999998", 1, 1001, null, null,
                        "patient/Patient.rs", null, "NATIVE_MFA"));

        FhirSmartProtocolFilter nullListFilter = new FhirSmartProtocolFilter(
                authSvc, adminSvc, null, mock(FhirR4ResourcePolicy.class), FIXED_CLOCK);
        CdsImportMaintenanceFilter maintOff = mock(CdsImportMaintenanceFilter.class);
        when(maintOff.blocksClinicalAccess(any())).thenReturn(false);
        nullListFilter.setMaintenanceFilter(maintOff);

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/carlos/fhir/r4/Patient/1001");
        req.setContextPath("/carlos");
        req.setServletPath("/fhir/r4/Patient/1001");
        req.setSecure(true);
        req.addHeader("Authorization", "Bearer fake-token");
        MockHttpServletResponse res = new MockHttpServletResponse();
        nullListFilter.doFilter(req, res, mock(FilterChain.class));
        assertThat(res.getStatus()).isEqualTo(404);
    }
}

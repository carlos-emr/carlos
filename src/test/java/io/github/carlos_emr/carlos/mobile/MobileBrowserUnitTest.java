/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
import io.github.carlos_emr.carlos.demographic.cdsimport.web.CdsImportMaintenanceFilter;
import io.github.carlos_emr.carlos.managers.MfaManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.owasp.csrfguard.CsrfGuard;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
class MobileBrowserUnitTest extends CarlosUnitTestBase {
    private static String stage(MockHttpServletRequest request, String id, long started) {
        return MobileBrowser.stage(request, () -> new MobileGrantsService.Started(id, Set.of()), started);
    }

    @Test
    void shouldRejectStaffPages_whenDisabledOrMissingASession() throws Exception {
        var properties = new Properties();
        var filter = new MobileStaff(new MobileSettings(properties), null, null);
        var request = new MockHttpServletRequest("GET", MobileBrowser.CONSENT);
        var response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> { throw new AssertionError(); });
        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getHeader("Referrer-Policy")).isEqualTo("no-referrer");
        properties.setProperty("mobile.enabled", "true");
        response.reset();
        filter.doFilter(request, response, (req, res) -> { throw new AssertionError(); });
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getForwardedUrl()).isNull();
        assertThat(request.getSession(false)).isNull();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullSource
    @org.junit.jupiter.params.provider.ValueSource(ints = 18)
    void shouldRequireSignIn_whenLoginIsMissingOrMfaBelongsToAnotherLogin(Integer loginId) {
        var request = new MockHttpServletRequest();
        var login = new Security();
        login.setId(loginId);
        request.getSession().setAttribute(SessionConstants.LOGGED_IN_SECURITY, login);
        MobileBrowser.recordMfa(request.getSession(), 17);
        String id = MobileProof.random();
        assertThat(stage(request, id, Instant.now().getEpochSecond())).isEqualTo("/?mobileRequest=" + id);
    }

    @Test
    void shouldStopBeforeCreatingAGrant_whenTheBrowserSessionChangesBeforeTheLock() {
        var request = mock(jakarta.servlet.http.HttpServletRequest.class);
        var original = new MockHttpSession();
        var replacement = new MockHttpSession();
        when(request.getSession(false)).thenReturn(original, replacement);
        assertThrows(MobileBrowser.SessionRotated.class, () -> MobileBrowser.stage(request,
                () -> { throw new AssertionError("The session changed while waiting for the lock"); },
                Instant.now().getEpochSecond()));
        assertThat(MobileBrowser.pending(replacement)).isEmpty();

        original.invalidate();
        when(request.getSession(false)).thenReturn(original);
        assertThrows(MobileBrowser.SessionRotated.class, () -> MobileBrowser.stage(request,
                () -> { throw new AssertionError("The session expired before mutex lookup"); },
                Instant.now().getEpochSecond()));
        verify(request, never()).getSession(true);
    }

    @Test
    void shouldBoundPreAuthSessionTimeoutWithoutShorteningExistingSession_whenStagingMobileFlow() {
        long now = Instant.now().getEpochSecond();

        // Newly created pre-auth session gets 300s maxInactiveInterval
        var unauthRequest = new MockHttpServletRequest();
        stage(unauthRequest, MobileProof.random(), now);
        assertThat(unauthRequest.getSession(false)).isNotNull();
        assertThat(unauthRequest.getSession(false).getMaxInactiveInterval()).isEqualTo(300);

        // Existing authenticated session retains its clinician timeout and caps pending attempts at 8
        var authRequest = new MockHttpServletRequest();
        var existingSession = authRequest.getSession(true);
        existingSession.setMaxInactiveInterval(3600);
        for (int i = 0; i < 9; i++) {
            stage(authRequest, MobileProof.random(), now);
        }
        assertThat(existingSession.getMaxInactiveInterval()).isEqualTo(3600);
        var pending = MobileBrowser.pending(existingSession);
        assertThat(pending).hasSize(8);
        assertThat(pending.getFirst().toString()).isEqualTo("Attempt[protected]");

        // OAuth 1.0a token parameter takes precedence over mobileRequest
        authRequest.setParameter("oauth_token", "FAKE-oauth1-token");
        authRequest.setParameter("mobileRequest", pending.getFirst().id());
        assertThat(MobileBrowser.current(authRequest)).isNull();
    }

    @Test
    void shouldKeepConcurrentReferencesDistinct_whenTheWebsiteRotatesSessions() {
        var request = new MockHttpServletRequest();
        long now = Instant.now().getEpochSecond();
        String first = MobileProof.random();
        String second = MobileProof.random();
        String third = MobileProof.random();
        assertThat(stage(request, first, now)).isEqualTo("/?mobileRequest=" + first);
        stage(request, second, now);
        var rotated = new MockHttpSession();
        MobileBrowser.restore(rotated, MobileBrowser.pending(request.getSession()));
        request.getSession().invalidate();
        request.setSession(rotated);
        assertThat(MobileBrowser.current(request)).isNull();
        request.setParameter("mobileRequest", first);
        assertThat(MobileBrowser.current(request)).isEqualTo(first);
        var login = new Security();
        login.setId(17);
        rotated.setAttribute(SessionConstants.LOGGED_IN_SECURITY, login);
        assertThat(stage(request, third, now)).isEqualTo("/?mobileRequest=" + third);
        assertThat(MobileBrowser.current(request)).isEqualTo(first);
        MobileBrowser.discard(request);
        assertThat(MobileBrowser.pending(rotated)).extracting(MobileBrowser.Attempt::id).containsExactly(second, third);
        MobileBrowser.recordMfa(rotated, 17);
        String fourth = MobileProof.random();
        assertThat(stage(request, fourth, now)).isEqualTo("/oauth2/consent?request=" + fourth);
        request.setParameter("mobileRequest", second, third);
        assertThat(MobileBrowser.current(request)).isNull();
        request.setParameter("mobileRequest", first);
        assertThat(MobileBrowser.current(request)).isNull();
        stage(request, first, now - 301);
        assertThat(MobileBrowser.current(request)).isNull();
        assertThat(MobileBrowser.handle(request, "request")).isNull();
        request.setParameter("request", second);
        assertThat(MobileBrowser.handle(request, "request")).isEqualTo(second);
    }

    @Test
    void shouldRoundTripStateIncludingSpace_whenConsentApprovesOrDenies() {
        var config = new MobileSettings.Config("https://clinic.example/carlos", "https://app.example/callback", true);
        var request = new MockHttpServletRequest("POST", MobileBrowser.CONSENT);
        var response = new MockHttpServletResponse();
        new MobileRedirect(config).sendCode(response, "example schedule&1", "one-time");
        String suffix = "&state=example%20schedule%261&iss=https%3A%2F%2Fclinic.example%2Fcarlos";
        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(response.getHeader("Location")).isEqualTo(config.redirect() + "?code=one-time" + suffix);
        response.reset();
        MobileStaff.deny(request, response, config, "example schedule&1", "access_denied");
        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(response.getHeader("Location")).isEqualTo(config.redirect() + "?error=access_denied" + suffix);
        assertThrows(MobileError.class, () -> MobileStaff.deny(request, response, config, "bad\nstate", "access_denied"));
    }

    @Test
    void shouldFinishDenialInANewDocument_whenLoginResumesConsent() {
        var config = new MobileSettings.Config("https://clinic.example", "https://app.example/callback", true);
        var request = new MockHttpServletRequest("GET", MobileBrowser.CONSENT);
        var response = new MockHttpServletResponse();
        MobileStaff.deny(request, response, config, "test&state", "access_denied");
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("Location")).isNull();
        assertThat(request.getAttribute("mobileDeniedReturn")).isEqualTo(config.redirect()
                + "?error=access_denied&state=test%26state&iss=https%3A%2F%2Fclinic.example");

        request = new MockHttpServletRequest("GET", "/oauth2/authorize");
        MobileStaff.deny(request, response, config, "test&state", "invalid_scope");
        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(request.getAttribute("mobileDeniedReturn")).isNull();
        assertThat(response.getHeader("Location")).startsWith(config.redirect() + "?error=invalid_scope&");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullSource
    @org.junit.jupiter.params.provider.ValueSource(strings = {"   ", "Clinic Five"})
    void shouldUseOnlyTheApprovedClinic_whenLoginResumesConsent(String label) throws Exception {
        var settings = mock(MobileSettings.class);
        var grants = mock(MobileGrantsService.class);
        var config = new MobileSettings.Config("https://clinic.example", "https://app.example/callback", true);
        when(settings.enabled()).thenReturn(true);
        when(settings.read()).thenReturn(config);
        var request = new MockHttpServletRequest("GET", MobileBrowser.CONSENT);
        String id = MobileProof.random();
        stage(request, id, Instant.now().getEpochSecond());
        request.setParameter("request", id);
        var staff = new LoggedInInfo();
        var sec = new Security();
        sec.setId(17);
        var prov = new Provider();
        prov.setProviderNo("771");
        prov.setLastName("Example");
        staff.setLoggedInSecurity(sec);
        staff.setLoggedInProvider(prov);
        staff.setSession(request.getSession(false));
        MobileBrowser.recordMfa(staff.getSession(), 17);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(false), staff);
        var flow = new MobileDao.Flow(id, null, new MobileDao.Device("key", 17, "771", 5, Long.MAX_VALUE, false),
                "state", "challenge", Set.of("profile.read"), 1L, Long.MAX_VALUE, null, null,
                false, false, null, null, null, null);
        when(grants.pending(id, config)).thenReturn(flow);
        when(grants.consentFacility(flow.device())).thenReturn(label);
        when(grants.decide(id, config, staff, false))
                .thenReturn(new MobileGrantsService.Decision("state A", Set.of(), null));
        var guard = mock(CsrfGuard.class, Mockito.RETURNS_DEEP_STUBS);
        when(guard.isEnabled()).thenReturn(true);
        when(guard.getLogicalSessionExtractor().extract(any()).getKey()).thenReturn("k");
        when(guard.getTokenService().getMasterToken("k")).thenReturn("tok");
        when(guard.getTokenName()).thenReturn("CSRF");
        try (var csrf = Mockito.mockStatic(CsrfGuard.class)) {
            csrf.when(CsrfGuard::getInstance).thenReturn(guard);
            var response = new MockHttpServletResponse();
            var filter = new MobileStaff(settings, grants, null);
            filter.setMaintenance(maintenance(false));
            filter.doFilter(request, response, (a, b) -> { });
            if (label == null) {
                assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/mobile/denied.jsp");
                assertThat(request.getAttribute("mobileDeniedReturn")).isEqualTo(
                        "https://app.example/callback?error=access_denied&state=state%20A&iss=https%3A%2F%2Fclinic.example");
                assertThat(MobileBrowser.pending(staff.getSession())).isEmpty();
            } else if (label.isBlank()) {
                assertThat(response.getStatus()).isEqualTo(503);
                assertThat(response.getContentAsString()).contains("facility_name_unavailable");
                assertThat(response.getForwardedUrl()).isNull();
            } else {
                assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/mobile/consent.jsp");
                assertThat(request.getAttribute("mobileFacility")).isEqualTo(label);
            }
        }
    }

    /** A maintenance filter that answers from a stub instead of the Spring context. */
    private static CdsImportMaintenanceFilter maintenance(boolean closed) {
        var service = mock(CdsImportMaintenanceService.class);
        when(service.isClinicalAccessBlocked()).thenReturn(closed);
        return new CdsImportMaintenanceFilter(() -> service);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "GET, false, false", "POST, false, false", "GET, true, true", "POST, true, true"})
    void shouldReturnThePausedAttemptToTheApp_whenIssuanceStopsAfterStaging(
            String method, boolean issuance, boolean importMaintenance) throws Exception {
        var settings = mock(MobileSettings.class);
        var grants = mock(MobileGrantsService.class);
        var config = new MobileSettings.Config("https://clinic.example", "https://app.example/callback", issuance);
        when(settings.enabled()).thenReturn(true);
        when(settings.read()).thenReturn(config);
        var request = new MockHttpServletRequest(method, MobileBrowser.CONSENT);
        String id = MobileProof.random();
        stage(request, id, Instant.now().getEpochSecond());
        request.setParameter("request", id);
        request.setParameter("CSRF", "tok");
        request.setParameter("decision", "approve");
        var staff = new LoggedInInfo();
        var sec = new Security();
        sec.setId(17);
        var prov = new Provider();
        prov.setProviderNo("771");
        prov.setLastName("Example");
        staff.setLoggedInSecurity(sec);
        staff.setLoggedInProvider(prov);
        staff.setSession(request.getSession(false));
        MobileBrowser.recordMfa(staff.getSession(), 17);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(false), staff);
        when(grants.abandon(id, config)).thenReturn("state A");
        var guard = mock(CsrfGuard.class, Mockito.RETURNS_DEEP_STUBS);
        when(guard.isEnabled()).thenReturn(true);
        when(guard.getLogicalSessionExtractor().extract(any()).getKey()).thenReturn("k");
        when(guard.getTokenService().getMasterToken("k")).thenReturn("tok");
        when(guard.getTokenName()).thenReturn("CSRF");
        String callback = "https://app.example/callback?error=temporarily_unavailable&state=state%20A"
                + "&iss=https%3A%2F%2Fclinic.example";
        try (var csrf = Mockito.mockStatic(CsrfGuard.class)) {
            csrf.when(CsrfGuard::getInstance).thenReturn(guard);
            var filter = new MobileStaff(settings, grants, null);
            filter.setMaintenance(maintenance(importMaintenance));
            var response = new MockHttpServletResponse();
            filter.doFilter(request, response, (a, b) -> { });

            if ("GET".equals(method)) {
                // A consent GET reached from the login form finishes in a document of its own.
                assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/mobile/denied.jsp");
                assertThat(request.getAttribute("mobileDeniedReturn")).isEqualTo(callback);
                assertThat(request.getAttribute("mobileDeniedReason")).isEqualTo("Paused");
            } else {
                assertThat(response.getStatus()).isEqualTo(303);
                assertThat(response.getHeader("Location")).isEqualTo(callback);
                assertThat(response.getForwardedUrl()).isNull();
            }
            assertThat(MobileBrowser.pending(staff.getSession())).isEmpty();
            // The paused attempt is withdrawn, never shown for consent and never decided.
            verify(grants).abandon(id, config);
            verify(grants, never()).pending(any(), any());
            verify(grants, never()).decide(any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean());

            // An attempt that is no longer open has no state to return: the staff page says so.
            stage(request, id, Instant.now().getEpochSecond());
            when(grants.abandon(id, config)).thenReturn(null);
            var gone = new MockHttpServletResponse();
            filter.doFilter(request, gone, (a, b) -> { });
            assertThat(gone.getStatus()).isEqualTo(503);
            assertThat(gone.getContentAsString()).contains("temporarily_unavailable");
            assertThat(gone.getForwardedUrl()).isNull();
            assertThat(gone.getHeader("Location")).isNull();
        }
    }

    @Test
    void shouldDenyDeviceImmediately_whenLoginOrMembershipChanges() {
        var security = mock(SecurityDao.class);
        var providers = mock(ProviderDao.class);
        var assignments = mock(MobileDao.class);
        var policy = mock(SecurityInfoManager.class);
        var identity = new MobileIdentity(security, providers, assignments, policy,
                mock(UserAdminTargetValidator.class));
        var device = new MobileDao.Device("key", 17, "771", 5, Long.MAX_VALUE, true);
        Security login = new Security();
        login.setId(17);
        login.setForcePasswordReset(false);
        login.setProviderNo("771");
        Provider provider = new Provider();
        provider.setProviderNo("771");
        provider.setStatus("1");
        when(security.find(17)).thenReturn(login);
        when(providers.getProvider("771")).thenReturn(provider);
        when(assignments.assignedFacility("771", 5)).thenReturn("Synthetic Clinic");
        try (var mfa = Mockito.mockStatic(MfaManager.class)) {
            login.setUsingMfa(true);
            assertThrows(MobileError.class, () -> identity.resolve(device, "127.0.0.1"));
            mfa.when(MfaManager::isOscarMfaEnabled).thenReturn(true);
            assertThrows(MobileError.class, () -> identity.resolve(device, "127.0.0.1"));
            login.setMfaSecret("synthetic");
            login.setUsingMfa(false);
            assertThrows(MobileError.class, () -> identity.resolve(device, "127.0.0.1"));
            login.setUsingMfa(true);
            var resolved = identity.resolve(device, "127.0.0.1");
            var actor = resolved.actor();
            assertThat(MobileIdentity.matches(device, actor)).isTrue();
            assertThat(resolved.facilityLabel()).isEqualTo("Synthetic Clinic");
            actor.setSession(new MockHttpSession());
            assertThat(MobileBrowser.verified(actor)).isFalse();
            MobileBrowser.recordMfa(actor.getSession(), 18);
            assertThat(MobileBrowser.verified(actor)).isFalse();
            MobileBrowser.recordMfa(actor.getSession(), 17);
            assertThat(MobileBrowser.verified(actor)).isTrue();
            assertThat(identity.allowed(actor, Set.copyOf(MobileSettings.SCOPES))).containsExactly("profile.read");
            assertThat(identity.allowed(actor, Set.of())).isEmpty();
            when(assignments.assignedFacility("771", 5)).thenReturn(null);
            assertThat(assertThrows(MobileError.class, () -> identity.resolve(device, "127.0.0.1")).status).isEqualTo(401);
            when(assignments.assignedFacility("771", 5)).thenReturn("Synthetic Clinic");
            login.setProviderNo("772");
            assertThrows(MobileError.class, () -> identity.resolve(device, "127.0.0.1"));
        }
    }

    @Test
    void shouldRefuseSiteScopedAdministrators_whenManagingMobileAccess() {
        var policy = mock(SecurityInfoManager.class);
        var siteScope = mock(UserAdminTargetValidator.class);
        var identity = new MobileIdentity(mock(SecurityDao.class), mock(ProviderDao.class), mock(MobileDao.class),
                policy, siteScope);
        var actor = new LoggedInInfo();
        var login = new Security();
        login.setId(17);
        actor.setLoggedInSecurity(login);
        when(policy.hasPrivilegeOrThrow(actor, "_admin", "r", null)).thenReturn(true);
        when(policy.hasPrivilegeOrThrow(actor, "_admin", "w", null)).thenReturn(true);

        identity.admin(actor, "r");
        identity.admin(actor, "w");
        assertThat(identity.canAdminWrite(actor)).isTrue();

        // Multisite access privacy confines this administrator to their own sites. The device
        // list covers every site, so the page is closed to them rather than filtered.
        when(siteScope.isSiteScoped(actor)).thenReturn(true);
        assertThat(assertThrows(MobileError.class, () -> identity.admin(actor, "r")).status).isEqualTo(403);
        assertThat(assertThrows(MobileError.class, () -> identity.admin(actor, "w")).status).isEqualTo(403);
        assertThat(identity.canAdminWrite(actor)).isFalse();

        when(siteScope.isSiteScoped(actor)).thenReturn(false);
        when(policy.hasPrivilegeOrThrow(actor, "_admin", "w", null)).thenReturn(false);
        assertThat(assertThrows(MobileError.class, () -> identity.admin(actor, "w")).status).isEqualTo(403);
        assertThat(identity.canAdminWrite(actor)).isFalse();
        assertThat(assertThrows(MobileError.class, () -> identity.admin(null, "r")).status).isEqualTo(403);
    }

    @Test
    void shouldExposeNoAdministration_whenDisabled() throws Exception {
        var request = new MockHttpServletRequest("GET", "/admin/mobile");
        var response = new MockHttpServletResponse();
        new MobileStaff(new MobileSettings(new Properties()), null, null).doFilter(request, response,
                (a, b) -> { throw new AssertionError("Unexpected delegation"); });
        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
    }

    @Test
    void shouldValidateDisplayAndFacilityLabels_whenFormattingIdentity() {
        var staff = new LoggedInInfo();
        var provider = new Provider();
        staff.setLoggedInProvider(provider);
        provider.setFirstName(" ");
        provider.setLastName("");
        assertThat(MobileIdentity.displayName(staff)).isNull();
        assertThat(MobileIdentity.facilityLabel("   ")).isNull();
        provider.setLastName(" Doe ");
        assertThat(MobileIdentity.displayName(staff)).isEqualTo("Doe");
        assertThat(MobileIdentity.facilityLabel("  Clinic A  ")).isEqualTo("Clinic A");
        provider.setFirstName(" Jane ");
        assertThat(MobileIdentity.displayName(staff)).isEqualTo("Doe, Jane");
        provider.setLastName(null);
        assertThat(MobileIdentity.displayName(staff)).isEqualTo("Jane");
    }

    @Test
    void shouldLeaveCsrfInjectionToGuardAndExposeWriteFlagAndNegotiatedErrorMessage_whenHandlingStaffRequests() throws Exception {
        var props = new Properties();
        props.setProperty("mobile.enabled", "true");
        props.setProperty("mobile.clientId", "clinic-pilot");
        var settings = new MobileSettings(props);
        var admin = mock(MobileAdministrationService.class);
        when(admin.dashboard(any(), anyString()))
                .thenReturn(new MobileAdministrationService.Dashboard(
                        settings.clientId(), MobileAdministrationService.Registration.Unregistered, true, false, List.of()));
        var staff = new LoggedInInfo();
        var sec = new Security();
        sec.setId(17);
        staff.setLoggedInSecurity(sec);
        staff.setLoggedInProvider(new Provider());
        var guard = mock(CsrfGuard.class, Mockito.RETURNS_DEEP_STUBS);
        when(guard.isEnabled()).thenReturn(true);
        when(guard.getLogicalSessionExtractor().extract(any()).getKey()).thenReturn("k");
        when(guard.getTokenService().getMasterToken("k")).thenReturn("csrf-master-token");
        when(guard.getTokenName()).thenReturn("CSRF-TOKEN");
        try (var csrf = Mockito.mockStatic(CsrfGuard.class)) {
            csrf.when(CsrfGuard::getInstance).thenReturn(guard);
            var get = new MockHttpServletRequest("GET", "/admin/mobile");
            LoggedInInfo.setLoggedInInfoIntoSession(get.getSession(true), staff);
            var getRes = new MockHttpServletResponse();
            new MobileStaff(settings, null, admin).doFilter(get, getRes, (a, b) -> { });
            assertThat(get.getAttribute("mobileCsrfName")).isNull();
            assertThat(get.getAttribute("mobileCsrfToken")).isNull();
            assertThat(get.getAttribute("mobileClient")).isEqualTo("clinic-pilot");
            assertThat(get.getAttribute("mobileCanWrite")).isEqualTo(false);
            assertThat(get.getAttribute("mobileEnrolment")).isEqualTo(false);

            var post = new MockHttpServletRequest("POST", "/admin/mobile");
            post.addHeader("Accept-Language", "de-DE, fr;q=0.9");
            post.setPreferredLocales(List.of(Locale.GERMANY, Locale.FRENCH));
            post.setParameter("operation", "client");
            LoggedInInfo.setLoggedInInfoIntoSession(post.getSession(true), staff);
            var missingToken = new MockHttpServletResponse();
            new MobileStaff(settings, null, admin).doFilter(post, missingToken, (a, b) -> { });
            assertThat(missingToken.getStatus()).isEqualTo(403);
            verify(admin, never()).revoke(any(), any(), any());

            post.setParameter("CSRF-TOKEN", "csrf-master-token");
            Mockito.doThrow(new MobileError(400, "invalid_assignment"))
                    .when(admin).revoke(staff, "client", "clinic-pilot");
            var postRes = new MockHttpServletResponse();
            new MobileStaff(settings, null, admin).doFilter(post, postRes, (a, b) -> { });
            assertThat(postRes.getStatus()).isEqualTo(400);
            assertThat(postRes.getContentAsString()).isEqualTo(
                    SafeEncode.forHtmlContent(LocaleUtils.getMessage(Locale.FRENCH, "mobile.admin.msgInvalid")));
        }
    }
}

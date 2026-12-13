/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.FacilityDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Facility;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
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
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("unit")
class MobileBrowserUnitTest extends CarlosUnitTestBase {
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

    @Test
    void shouldKeepConcurrentReferencesDistinct_whenTheWebsiteRotatesSessions() {
        var request = new MockHttpServletRequest();
        long now = Instant.now().getEpochSecond();
        String first = MobileProof.random();
        String second = MobileProof.random();
        String third = MobileProof.random();
        assertThat(MobileBrowser.stage(request, first, now)).isEqualTo("/?mobileRequest=" + first);
        MobileBrowser.stage(request, second, now);
        var rotated = new MockHttpSession();
        MobileBrowser.restore(rotated, MobileBrowser.pending(request.getSession()));
        request.getSession().invalidate();
        request.setSession(rotated);
        assertThat(MobileBrowser.current(request)).isNull();
        request.setParameter("mobileRequest", first);
        assertThat(MobileBrowser.current(request)).isEqualTo(first);
        rotated.setAttribute(SessionConstants.LOGGED_IN_SECURITY, new Security());
        rotated.setAttribute(SessionConstants.PENDING_FACILITY_SELECTION, true);
        assertThat(MobileBrowser.stage(request, third, now)).isEqualTo("/select_facility?mobileRequest=" + third);
        assertThat(MobileBrowser.current(request)).isEqualTo(first);
        MobileBrowser.discard(request);
        assertThat(MobileBrowser.pending(rotated)).extracting(MobileBrowser.Attempt::id).containsExactly(second, third);
        rotated.removeAttribute(SessionConstants.PENDING_FACILITY_SELECTION);
        String fourth = MobileProof.random();
        assertThat(MobileBrowser.stage(request, fourth, now)).isEqualTo("/oauth2/consent?request=" + fourth);
        request.setParameter("mobileRequest", second, third);
        assertThat(MobileBrowser.current(request)).isNull();
        request.setParameter("mobileRequest", first);
        assertThat(MobileBrowser.current(request)).isNull();
        MobileBrowser.stage(request, first, now - 301);
        assertThat(MobileBrowser.current(request)).isNull();
        assertThat(MobileBrowser.handle(request, "request")).isNull();
        request.setParameter("request", second);
        assertThat(MobileBrowser.handle(request, "request")).isEqualTo(second);
    }

    @Test
    void shouldReturnOriginalStateViaTheLocalDenialPage_whenStaffHaveNoFacility() throws Exception {
        var settings = mock(MobileSettings.class);
        var grants = mock(MobileGrantsService.class);
        var config = new MobileSettings.Config("https://clinic.example", "https://app.example/callback",
                ZoneId.of("America/Toronto"), true, false);
        var request = new MockHttpServletRequest("POST", "/login");
        var response = new MockHttpServletResponse();
        String id = MobileProof.random();
        MobileBrowser.stage(request, id, Instant.now().getEpochSecond());
        request.setParameter("mobileRequest", id);
        var staff = new LoggedInInfo();
        when(settings.read()).thenReturn(config);
        when(grants.decide(id, config, staff, false)).thenReturn(new MobileGrantsService.Decision("state A", Set.of(), null));
        new MobileStaff(settings, grants, null).denyMissingFacility(request, response, staff);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/mobile/denied.jsp");
        assertThat(request.getAttribute("mobileDeniedReturn")).isEqualTo(
                "https://app.example/callback?error=access_denied&state=state%20A&iss=https%3A%2F%2Fclinic.example");
        assertThat(MobileBrowser.current(request)).isNull();
    }

    @Test
    void shouldRoundTripStateIncludingSpace_whenConsentApprovesOrDenies() {
        var config = new MobileSettings.Config("https://clinic.example/carlos", "https://app.example/callback",
                ZoneId.of("America/Toronto"), true, false);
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
    void shouldFinishDenialInANewDocument_whenLoginOrFacilityPostResumesConsent() {
        var config = new MobileSettings.Config("https://clinic.example", "https://app.example/callback",
                ZoneId.of("America/Toronto"), true, false);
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

    @Test
    void shouldRejectConsentPage_whenFacilityNameIsWhitespaceOnly() throws Exception {
        var settings = mock(MobileSettings.class);
        var grants = mock(MobileGrantsService.class);
        var config = new MobileSettings.Config("https://clinic.example", "https://app.example/callback",
                ZoneId.of("America/Toronto"), true, false);
        when(settings.enabled()).thenReturn(true);
        when(settings.read()).thenReturn(config);
        var request = new MockHttpServletRequest("GET", MobileBrowser.CONSENT);
        String id = MobileProof.random();
        MobileBrowser.stage(request, id, Instant.now().getEpochSecond());
        request.setParameter("request", id);
        var staff = new LoggedInInfo();
        var sec = new Security();
        sec.setId(17);
        var prov = new Provider();
        prov.setProviderNo("771");
        prov.setLastName("Example");
        var fac = new Facility();
        fac.setId(5);
        fac.setName("   ");
        staff.setLoggedInSecurity(sec);
        staff.setLoggedInProvider(prov);
        staff.setCurrentFacility(fac);
        staff.setSession(request.getSession(false));
        MobileBrowser.recordMfa(staff.getSession(), 17);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(false), staff);
        var flow = new MobileDao.Flow(id, null, new MobileDao.Device("key", 17, "771", 5, Long.MAX_VALUE, false),
                "state", "challenge", Set.of("profile.read"), 1L, Long.MAX_VALUE, null, null,
                false, false, null, null, null, null);
        when(grants.pending(id, config)).thenReturn(flow);
        var guard = mock(CsrfGuard.class, Mockito.RETURNS_DEEP_STUBS);
        when(guard.isEnabled()).thenReturn(true);
        when(guard.getLogicalSessionExtractor().extract(any()).getKey()).thenReturn("k");
        when(guard.getTokenService().getMasterToken("k")).thenReturn("tok");
        when(guard.getTokenName()).thenReturn("CSRF");
        try (var csrf = Mockito.mockStatic(CsrfGuard.class)) {
            csrf.when(CsrfGuard::getInstance).thenReturn(guard);
            var response = new MockHttpServletResponse();
            new MobileStaff(settings, grants, null).doFilter(request, response, (a, b) -> { });
            assertThat(response.getStatus()).isEqualTo(503);
            assertThat(response.getContentAsString()).contains("facility_name_unavailable");
            assertThat(response.getForwardedUrl()).isNull();
        }
    }

    @Test
    void shouldDenyDeviceImmediately_whenLoginOrMembershipChanges() {
        var security = mock(SecurityDao.class);
        var providers = mock(ProviderDao.class);
        var facilities = mock(FacilityDao.class);
        var policy = mock(SecurityInfoManager.class);
        var identity = new MobileIdentity(security, providers, facilities, policy);
        var device = new MobileDao.Device("key", 17, "771", 5, Long.MAX_VALUE, true);
        Security login = new Security();
        login.setId(17);
        login.setForcePasswordReset(false);
        login.setProviderNo("771");
        Provider provider = new Provider();
        provider.setProviderNo("771");
        provider.setStatus("1");
        Facility facility = new Facility();
        facility.setId(5);
        facility.setName("Synthetic Clinic");
        when(security.find(17)).thenReturn(login);
        when(providers.getProvider("771")).thenReturn(provider);
        when(facilities.find(5)).thenReturn(facility);
        when(providers.getFacilityIds("771")).thenReturn(List.of(5));
        try (var mfa = Mockito.mockStatic(MfaManager.class)) {
            login.setUsingMfa(true);
            assertThrows(MobileError.class, () -> identity.resolve(device, "127.0.0.1"));
            mfa.when(MfaManager::isOscarMfaEnabled).thenReturn(true);
            assertThrows(MobileError.class, () -> identity.resolve(device, "127.0.0.1"));
            login.setMfaSecret("synthetic");
            login.setUsingMfa(false);
            assertThrows(MobileError.class, () -> identity.resolve(device, "127.0.0.1"));
            login.setUsingMfa(true);
            var actor = identity.resolve(device, "127.0.0.1");
            assertThat(MobileIdentity.matches(device, actor)).isTrue();
            assertThat(MobileIdentity.facilityLabel(actor)).isEqualTo("Synthetic Clinic");
            actor.setSession(new MockHttpSession());
            assertThat(MobileBrowser.verified(actor)).isFalse();
            MobileBrowser.recordMfa(actor.getSession(), 18);
            assertThat(MobileBrowser.verified(actor)).isFalse();
            MobileBrowser.recordMfa(actor.getSession(), 17);
            assertThat(MobileBrowser.verified(actor)).isTrue();
            assertThat(identity.allowed(actor, Set.copyOf(MobileSettings.SCOPES))).containsExactly("profile.read");
            when(policy.hasPrivilegeReadOnlyOrThrow(actor, "_appointment", "r", null)).thenReturn(true);
            assertThat(identity.allowed(actor, Set.copyOf(MobileSettings.SCOPES))).containsExactlyInAnyOrder("profile.read", "schedule.read");
            when(providers.getFacilityIds("771")).thenReturn(List.of(6));
            assertThat(assertThrows(MobileError.class, () -> identity.resolve(device, "127.0.0.1")).status).isEqualTo(401);
            when(providers.getFacilityIds("771")).thenReturn(List.of(5));
            login.setProviderNo("772");
            assertThrows(MobileError.class, () -> identity.resolve(device, "127.0.0.1"));
        }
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
        var facility = new Facility();
        staff.setLoggedInProvider(provider);
        staff.setCurrentFacility(facility);
        provider.setFirstName(" ");
        provider.setLastName("");
        facility.setName("   ");
        assertThat(MobileIdentity.displayName(staff)).isNull();
        assertThat(MobileIdentity.facilityLabel(staff)).isNull();
        provider.setLastName(" Doe ");
        facility.setName("  Clinic A  ");
        assertThat(MobileIdentity.displayName(staff)).isEqualTo("Doe");
        assertThat(MobileIdentity.facilityLabel(staff)).isEqualTo("Clinic A");
        provider.setFirstName(" Jane ");
        assertThat(MobileIdentity.displayName(staff)).isEqualTo("Doe, Jane");
        provider.setLastName(null);
        assertThat(MobileIdentity.displayName(staff)).isEqualTo("Jane");
    }

    @Test
    void shouldExposeCsrfWriteFlagAndNegotiatedErrorMessage_whenHandlingStaffRequests() throws Exception {
        var props = new Properties();
        props.setProperty("mobile.enabled", "true");
        var settings = new MobileSettings(props);
        var admin = mock(MobileAdministrationService.class);
        when(admin.dashboard(any(), anyString()))
                .thenReturn(new MobileAdministrationService.Dashboard(
                        MobileAdministrationService.Registration.Unregistered, true, false, List.of()));
        var staff = new LoggedInInfo();
        var sec = new Security();
        sec.setId(17);
        var fac = new Facility();
        fac.setId(5);
        fac.setName("Synthetic Clinic");
        staff.setLoggedInSecurity(sec);
        staff.setCurrentFacility(fac);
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
            assertThat(get.getAttribute("mobileCsrfName")).isEqualTo("CSRF-TOKEN");
            assertThat(get.getAttribute("mobileCsrfToken")).isEqualTo("csrf-master-token");
            assertThat(get.getAttribute("mobileCanWrite")).isEqualTo(false);
            assertThat(get.getAttribute("mobileEnrolment")).isEqualTo(false);

            var post = new MockHttpServletRequest("POST", "/admin/mobile");
            post.addHeader("Accept-Language", "de-DE, fr;q=0.9");
            post.setPreferredLocales(List.of(Locale.GERMANY, Locale.FRENCH));
            post.setParameter("CSRF-TOKEN", "csrf-master-token");
            post.setParameter("operation", "client");
            LoggedInInfo.setLoggedInInfoIntoSession(post.getSession(true), staff);
            Mockito.doThrow(new MobileError(400, "invalid_assignment"))
                    .when(admin).revoke(staff, "client", MobileSettings.CLIENT);
            var postRes = new MockHttpServletResponse();
            new MobileStaff(settings, null, admin).doFilter(post, postRes, (a, b) -> { });
            assertThat(postRes.getStatus()).isEqualTo(400);
            assertThat(postRes.getContentAsString()).isEqualTo(
                    SafeEncode.forHtmlContent(LocaleUtils.getMessage(Locale.FRENCH, "mobile.admin.msgInvalid")));
        }
    }
}

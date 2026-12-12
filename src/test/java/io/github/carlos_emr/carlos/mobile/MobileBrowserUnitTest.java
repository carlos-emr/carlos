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
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationCode;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationCodeRequestAuthenticationToken;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Properties;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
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
        assertThat(MobileBrowser.stage(request, "first")).isEqualTo("/");
        MobileBrowser.stage(request, "second");
        var rotated = new MockHttpSession();
        MobileBrowser.restore(rotated, MobileBrowser.pending(request.getSession()));
        request.getSession().invalidate();
        request.setSession(rotated);
        rotated.setAttribute(SessionConstants.LOGGED_IN_SECURITY, new Security());
        rotated.setAttribute(SessionConstants.PENDING_FACILITY_SELECTION, true);
        assertThat(MobileBrowser.stage(request, "third")).isEqualTo("/select_facility");
        MobileBrowser.consume(rotated, "second");
        assertThat(MobileBrowser.pending(rotated)).containsExactly("first", "third");
        rotated.removeAttribute(SessionConstants.PENDING_FACILITY_SELECTION);
        assertThat(MobileBrowser.stage(request, "fourth")).isEqualTo("/oauth2/consent?request=fourth");
        MobileBrowser.clear(rotated);
        assertThat(MobileBrowser.pending(rotated)).isEmpty();
    }

    @Test
    void shouldBindBothRedirectsToRegisteredIssuerAndState_whenConsentIsHandled() {
        var config = new MobileSettings.Config("https://clinic.example/carlos", "https://app.example/callback",
                ZoneId.of("America/Toronto"), true, false);
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        var actor = UsernamePasswordAuthenticationToken.authenticated(17, null, List.of());
        Instant now = Instant.now();
        var code = new OAuth2AuthorizationCode("one-time", now, now.plusSeconds(60));
        var approved = new OAuth2AuthorizationCodeRequestAuthenticationToken(config.issuer() + "/oauth2/authorize",
                MobileSettings.CLIENT, actor, code, config.redirect(), "test&state", Set.of("profile.read"));
        new MobileRedirect(config).onAuthenticationSuccess(request, response, approved);
        String suffix = "&state=test%26state&iss=https%3A%2F%2Fclinic.example%2Fcarlos";
        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(response.getHeader("Location")).isEqualTo(config.redirect() + "?code=one-time" + suffix);
        response.reset();
        MobileStaff.deny(request, response, config, "test&state", "access_denied");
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
        when(security.find(17)).thenReturn(login);
        when(providers.getProvider("771")).thenReturn(provider);
        when(facilities.find(5)).thenReturn(facility);
        when(providers.getFacilityIds("771")).thenReturn(List.of(5));
        var actor = identity.resolve(device, "127.0.0.1");
        assertThat(MobileIdentity.matches(device, actor)).isTrue();
        assertThat(identity.allowed(actor, Set.copyOf(MobileSettings.SCOPES))).containsExactly("profile.read");
        when(policy.hasPrivilegeReadOnlyOrThrow(actor, "_appointment", "r", null)).thenReturn(true);
        assertThat(identity.allowed(actor, Set.copyOf(MobileSettings.SCOPES))).containsExactlyInAnyOrder("profile.read", "schedule.read");
        when(providers.getFacilityIds("771")).thenReturn(List.of(6));
        assertThat(assertThrows(MobileError.class, () -> identity.resolve(device, "127.0.0.1")).status).isEqualTo(401);
        when(providers.getFacilityIds("771")).thenReturn(List.of(5));
        login.setProviderNo("772");
        assertThrows(MobileError.class, () -> identity.resolve(device, "127.0.0.1"));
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
}

/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.webserv.oauth.util;

import io.github.carlos_emr.carlos.webserv.oauth.OAuth1Exception;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.webserv.oauth.OAuthScopes;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ServiceAccessToken;
import io.github.carlos_emr.carlos.login.OscarOAuthDataProvider;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.oauth.Client;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1Leg;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1SignatureVerifier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Pins OAuth 1.0a scope enforcement in {@link OAuthInterceptor} (issue #3083): a token whose granted
 * scopes do not cover the target endpoint is rejected with HTTP 403, an in-scope token is admitted, and
 * the whole behaviour stays off unless the {@code oauth.scope.enforcement.enabled} flag is set.
 */
@DisplayName("OAuthInterceptor scope enforcement")
@Tag("unit")
@Tag("security")
class OAuthInterceptorScopeEnforcementUnitTest {

    private static final String ENFORCEMENT_PROPERTY = "oauth.scope.enforcement.enabled";
    private static final String CONSUMER_KEY = "consumer-key";
    private static final String TOKEN = "access-token-1";
    private static final String PROVIDER_NO = "999998";
    private static final String SCHEDULE_GET_URI = "/carlos/ws/services/schedule/day/2026-06-29";
    // Each servlet receives pathInfo relative to /ws/services/*.
    private static final String SCHEDULE_GET_PATHINFO = "/schedule/day/2026-06-29";

    private static final String LEGACY_ACCESS_PROPERTY = "oauth.scope.legacy.access";

    private String previousEnforcementValue;
    private String previousLegacyAccessValue;

    @BeforeEach
    void captureEnforcementFlag() {
        previousEnforcementValue = CarlosProperties.getInstance().getProperty(ENFORCEMENT_PROPERTY, null);
        previousLegacyAccessValue = CarlosProperties.getInstance().getProperty(LEGACY_ACCESS_PROPERTY, null);
    }

    @AfterEach
    void restoreEnforcementFlag() {
        // Restore (not just remove) so this test cannot clobber a pre-existing value in the shared singleton.
        restore(ENFORCEMENT_PROPERTY, previousEnforcementValue);
        restore(LEGACY_ACCESS_PROPERTY, previousLegacyAccessValue);
    }

    private static void restore(String key, String value) {
        if (value == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().setProperty(key, value);
        }
    }

    private void enableEnforcement() {
        CarlosProperties.getInstance().setProperty(ENFORCEMENT_PROPERTY, "true");
    }

    private void legacyMode(String access) {
        CarlosProperties.getInstance().setProperty(ENFORCEMENT_PROPERTY, "false");
        CarlosProperties.getInstance().setProperty(LEGACY_ACCESS_PROPERTY, access);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "eform.write,false", "eform.write consultation.read,false", "eform.write consultation.write,true"
    })
    void shouldRecordDelegatedConsultationAuthority_whenRevisingAnEform(String grants, boolean permitted) {
        enableEnforcement();
        var interceptor = interceptorWith(authenticatedTokenGranting(grants));
        var request = servletRequest("PUT", "/services/eform/instance/5");
        interceptor.filter(request, null);
        assertThat(request.getAttribute(OAuthScopes.CONSULTATION_WRITE_GRANTED))
                .isEqualTo(permitted);
    }

    @Test
    @DisplayName("should record granted chart-write OAuth scopes on eform.write requests")
    void shouldRecordGrantedChartWriteScopes_whenHandlingEformWrite() {
        enableEnforcement();

        var eformOnlyRequest = servletRequest("POST", "/services/eform/instance");
        interceptorWith(authenticatedTokenGranting("eform.write document.read note.read"))
                .filter(eformOnlyRequest, null);
        assertThat(eformOnlyRequest.getAttribute(OAuthScopes.GRANTED_CHART_WRITE_SCOPES))
                .isEqualTo(java.util.Set.of());
        assertThat(eformOnlyRequest.getAttribute(OAuthScopes.CONSULTATION_WRITE_GRANTED))
                .isEqualTo(Boolean.FALSE);

        var partialRequest = servletRequest("POST", "/services/eform/instance");
        interceptorWith(authenticatedTokenGranting("eform.write document.write tickler.write note.write"))
                .filter(partialRequest, null);
        assertThat(partialRequest.getAttribute(OAuthScopes.GRANTED_CHART_WRITE_SCOPES))
                .isEqualTo(java.util.Set.of("document.write", "tickler.write", "note.write"));

        var allRequest = servletRequest("PUT", "/services/eform/instance/5");
        interceptorWith(authenticatedTokenGranting(
                "eform.write consultation.write document.write tickler.write prevention.write messaging.write note.write"))
                .filter(allRequest, null);
        assertThat(allRequest.getAttribute(OAuthScopes.GRANTED_CHART_WRITE_SCOPES))
                .isEqualTo(OAuthScopes.EFORM_CHART_WRITE_SCOPES);
        assertThat(allRequest.getAttribute(OAuthScopes.CONSULTATION_WRITE_GRANTED))
                .isEqualTo(Boolean.TRUE);
    }

    @Test
    @DisplayName("should raise fault with HTTP 403 when token scope does not cover the endpoint")
    void shouldRaiseFault_withHttp403WhenScopeInsufficient() {
        enableEnforcement();
        OAuthInterceptor interceptor = interceptorWith(authenticatedTokenGranting("tickler.read"));
        var request = scheduleReadServletRequest();

        OAuth1Exception fault = catchThrowableOfType(() -> interceptor.filter(request, null), OAuth1Exception.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getHttpCode()).isEqualTo(403);
    }

    @Test
    @DisplayName("should fail closed with HTTP 403 when the token has no granted scopes")
    void shouldRaiseFault_withHttp403WhenTokenHasNoScopes() {
        enableEnforcement();
        OAuthInterceptor interceptor = interceptorWith(accessToken(null));  // null persisted scopes
        var request = scheduleReadServletRequest();

        OAuth1Exception fault = catchThrowableOfType(() -> interceptor.filter(request, null), OAuth1Exception.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getHttpCode()).isEqualTo(403);
    }

    @Test
    @DisplayName("should warn the operator once per client about a token with no granted scopes")
    void shouldWarnOnce_whenScopelessTokenIsRefusedRepeatedly() {
        enableEnforcement();
        OAuthInterceptor interceptor = interceptorWith(accessToken(null));

        try (LogCapture capture = LogCapture.forLogger(OAuthInterceptor.class)) {
            for (int i = 0; i < 3; i++) {
                var request = scheduleReadServletRequest();
                assertThat(catchThrowableOfType(() -> interceptor.filter(request, null), OAuth1Exception.class)).isNotNull();
            }

            assertThat(capture.messages())
                    .filteredOn(m -> m.contains("no granted scopes"))
                    .singleElement()
                    .satisfies(m -> assertThat(m).contains(CONSUMER_KEY).contains(ENFORCEMENT_PROPERTY));
        }
    }

    @Test
    @DisplayName("should admit the request when the token carries the required scope")
    void shouldAdmitRequest_whenTokenHasRequiredScope() {
        enableEnforcement();
        OAuthInterceptor interceptor = interceptorWith(authenticatedTokenGranting("schedule.read"));
        MockHttpServletRequest request = scheduleReadServletRequest();

        interceptor.filter(request, null);

        Object attached = request.getAttribute(new LoggedInInfo().getLoggedInInfoKey());
        assertThat(attached).isInstanceOf(LoggedInInfo.class);
    }

    @Test
    @DisplayName("should admit the request without enforcement when an operator opened full legacy access")
    void shouldAdmitRequest_whenEnforcementDisabled() {
        // Only an explicit off value disables enforcement (#4419), and only an explicit full legacy access
        // admits an endpoint outside the legacy list. A narrow/irrelevant scope is then admitted.
        legacyMode("full");
        OAuthInterceptor interceptor = interceptorWith(authenticatedTokenGranting("tickler.read"));
        MockHttpServletRequest request = scheduleReadServletRequest();

        interceptor.filter(request, null);

        Object attached = request.getAttribute(new LoggedInInfo().getLoggedInInfoKey());
        assertThat(attached).isInstanceOf(LoggedInInfo.class);
    }

    @Test
    @DisplayName("should honour a multi-scope grant stored still percent-encoded")
    void shouldAdmitRequest_whenStoredScopesArePercentEncoded() {
        // Tokens issued before /initiate decoded scopes hold "a.read%20b.read" as one string.
        enableEnforcement();
        OAuthInterceptor interceptor = interceptorWith(authenticatedTokenGranting("tickler.read%20schedule.read"));
        MockHttpServletRequest request = scheduleReadServletRequest();

        interceptor.filter(request, null);

        assertThat(request.getAttribute(new LoggedInInfo().getLoggedInInfoKey())).isInstanceOf(LoggedInInfo.class);
    }

    @Test
    @DisplayName("should limit a client to the legacy endpoints with HTTP 403 when both properties are absent")
    void shouldRaiseFault_withHttp403WhenFlagAbsent() {
        // The default is the restricted legacy access: an absent property must not reopen full access,
        // and a scope the token holds does not open an endpoint outside the legacy list.
        CarlosProperties.getInstance().remove(ENFORCEMENT_PROPERTY);
        CarlosProperties.getInstance().remove(LEGACY_ACCESS_PROPERTY);
        OAuthInterceptor interceptor = interceptorWith(authenticatedTokenGranting("schedule.read"));

        OAuth1Exception fault = catchThrowableOfType(() -> interceptor.filter(scheduleReadServletRequest(), null), OAuth1Exception.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getHttpCode()).isEqualTo(403);
        assertThat(fault).hasMessage("restricted_endpoint");
    }

    @Test
    @DisplayName("should refuse with HTTP 403 a root that has no scope decision")
    void shouldRaiseFault_withHttp403ForUnmappedRoot() {
        enableEnforcement();
        OAuthInterceptor interceptor = interceptorWith(authenticatedTokenGranting("tickler.write schedule.write"));
        MockHttpServletRequest request = servletRequest("POST", "/services/notyetmapped/do");

        OAuth1Exception fault = catchThrowableOfType(() -> interceptor.filter(request, null), OAuth1Exception.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getHttpCode()).isEqualTo(403);
    }

    @Test
    @DisplayName("should refuse a write reached through a .json extension mapping without the write scope")
    void shouldRaiseFault_withHttp403ForExtensionMappedWrite() {
        // The route /services/tickler.json maps to /tickler. Before #4419 the root read as "tickler.json",
        // an unmapped root, and needed no scope at all.
        enableEnforcement();
        OAuthInterceptor interceptor = interceptorWith(authenticatedTokenGranting("tickler.read"));
        MockHttpServletRequest request = servletRequest("POST", "/services/tickler.json");

        OAuth1Exception fault = catchThrowableOfType(() -> interceptor.filter(request, null), OAuth1Exception.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getHttpCode()).isEqualTo(403);
    }

    @Test
    @DisplayName("should admit an extension-mapped read POST with the read scope")
    void shouldAdmitRequest_forExtensionMappedReadPost() {
        enableEnforcement();
        OAuthInterceptor interceptor = interceptorWith(authenticatedTokenGranting("tickler.read"));
        MockHttpServletRequest request = servletRequest("POST", "/services/tickler/search.json");

        interceptor.filter(request, null);

        assertThat(request.getAttribute(new LoggedInInfo().getLoggedInInfoKey())).isInstanceOf(LoggedInInfo.class);
    }

    @Test
    @DisplayName("should require the write scope for an extension-mapped POST carrying a matrix parameter")
    void shouldRaiseFault_withHttp403ForExtensionMappedPostWithMatrixParameter() {
        // Matrix parameters prevent extension mapping. The ambiguous route needs the write scope.
        enableEnforcement();
        OAuthInterceptor interceptor = interceptorWith(authenticatedTokenGranting("tickler.read"));
        MockHttpServletRequest request = servletRequest("POST", "/services/tickler/search.json");
        request.setRequestURI("/carlos/ws/services/tickler;x=1/search.json");

        OAuth1Exception fault = catchThrowableOfType(() -> interceptor.filter(request, null), OAuth1Exception.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getHttpCode()).isEqualTo(403);
    }

    @Test
    @DisplayName("should admit the scope-exempt oauth info endpoint with any valid token")
    void shouldAdmitRequest_forScopeExemptOauthInfo() {
        enableEnforcement();
        OAuthInterceptor interceptor = interceptorWith(authenticatedTokenGranting("tickler.read"));
        MockHttpServletRequest request = servletRequest("GET", "/services/oauth/info");

        interceptor.filter(request, null);

        assertThat(request.getAttribute(new LoggedInInfo().getLoggedInInfoKey())).isInstanceOf(LoggedInInfo.class);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
        "GET,getSettings,tickler.read,false",
        "GET,getSettings,ocean.read,true",
        "GET,getSettings,ocean.write,true",
        "POST,saveSettings,ocean.read,false",
        "POST,saveSettings,ocean.write,true"
    })
    void shouldEnforceOceanScopes_whenOceanEndpointRequested(String method, String operation, String scope, boolean allowed) {
        enableEnforcement();
        OAuthInterceptor interceptor = interceptorWith(authenticatedTokenGranting(scope));
        MockHttpServletRequest request = scheduleReadServletRequest();
        request.setMethod(method);
        request.setRequestURI("/carlos/ws/services/ocean/" + operation);
        request.setPathInfo("/ocean/" + operation);
        OAuth1Exception fault = catchThrowableOfType(() -> interceptor.filter(request, null), OAuth1Exception.class);
        if (allowed) {
            assertThat(fault).isNull();
            assertThat(request.getAttribute(new LoggedInInfo().getLoggedInInfoKey())).isInstanceOf(LoggedInInfo.class);
        } else {
            assertThat(fault).isNotNull();
            assertThat(fault.getHttpCode()).isEqualTo(403);
        }
    }

    @org.junit.jupiter.params.ParameterizedTest(name = "{0} {1} with {2} -> allowed={3}")
    @org.junit.jupiter.params.provider.CsvSource({
        "GET,/services/consults/getEReferAttachments,consultation.read,false",
        "GET,/services/consults/getEReferAttachments,consultation.write,true",
        "POST,/services/measurements/123/456/correct,measurement.read,false",
        "POST,/services/measurements/123/456/correct,measurement.write,true",
        "PUT,/services/measurements/123,measurement.read,false",
        "PUT,/services/measurements/123,measurement.write,true",
        "GET,/services/schedule/2026-08-01/999998/09:00/09:30/checkProvAvali,schedule.read,true",
        "GET,/services/schedule/2026-08-01/999998/09:00/09:30/checkProvAvali,demographic.read,false",
        "GET,/services/schedule/fetchDays/2026-08-01/2026-08-02/101,schedule.read,false",
        "GET,/services/schedule/fetchDays/2026-08-01/2026-08-02/101,schedule.read demographic.read,true",
        "POST,/services/rx/42/print/9.json,rx.read,false",
        "POST,/services/rx/42/print/9,rx.read demographic.read,true",
        "POST,/services/reporting/preventionReport/runReport/7,report.read demographic.read,false",
        "POST,/services/reporting/preventionReport/runReport/7,report.read prevention.read,false",
        "POST,/services/reporting/preventionReport/runReport/7,report.read prevention.read demographic.read,true",
        "POST,/services/measurements/123,measurement.read,true",
        "POST,/services/measurements/123,measurement.write,true",
        "POST,/services/measurements/123.json,measurement.read,true",
        "POST,/services/measurements/123/new,measurement.read,false",
        "POST,/services/measurements/123/new.json,measurement.read,false",
        "POST,/services/measurements/123/new/,measurement.read,false",
        "POST,/services/measurements/123/NEW,measurement.read,false",
        "POST,/services/measurements/update,measurement.read,false",
        "POST,/services/measurements/123/new,measurement.write,true",
        "POST,/services/measurements/123/new,demographic.write,false"
    })
    @DisplayName("should enforce every scope required by the operation and its response")
    void shouldEnforceDomainScopes_whenEndpointRequested(String method, String pathInfo, String scope,
            boolean allowed) {
        enableEnforcement();
        OAuthInterceptor interceptor = interceptorWith(authenticatedTokenGranting(scope));
        MockHttpServletRequest request = servletRequest(method, pathInfo);
        OAuth1Exception fault = catchThrowableOfType(() -> interceptor.filter(request, null), OAuth1Exception.class);

        if (allowed) {
            assertThat(fault).isNull();
            Object attached = request.getAttribute(new LoggedInInfo().getLoggedInInfoKey());
            assertThat(attached).isInstanceOfSatisfying(LoggedInInfo.class,
                    info -> assertThat(info.getIp()).isEqualTo(request.getRemoteAddr()));
        } else {
            assertThat(fault).isNotNull();
            assertThat(fault.getHttpCode()).isEqualTo(403);
            assertThat(fault).hasMessage("insufficient_scope");
        }
    }

    @org.junit.jupiter.params.ParameterizedTest(name = "POST {0}")
    @org.junit.jupiter.params.provider.ValueSource(strings = {
        "/services/measurements/123",
        "/services/measurements/123/new"
    })
    @DisplayName("should refuse measurement reads and writes under restricted legacy access even with measurement.write")
    void shouldRaiseFault_withHttp403ForNewMeasurementUnderRestrictedLegacyAccess(String pathInfo) {
        legacyMode("restricted");
        OAuthInterceptor interceptor = interceptorWith(authenticatedTokenGranting("measurement.write"));
        MockHttpServletRequest request = servletRequest("POST", pathInfo);
        OAuth1Exception fault = catchThrowableOfType(() -> interceptor.filter(request, null), OAuth1Exception.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getHttpCode()).isEqualTo(403);
        assertThat(fault).hasMessage("restricted_endpoint");
    }

    /**
     * Builds an interceptor whose collaborators authenticate {@link #TOKEN} successfully (valid client,
     * good signature, resolvable provider) and return the supplied access token from the single token load.
     */
    private OAuthInterceptor interceptorWith(ServiceAccessToken accessToken) {
        OscarOAuthDataProvider dataProvider = mock(OscarOAuthDataProvider.class);
        Client client = new Client(CONSUMER_KEY, "consumer-secret", "test-app", "http://localhost");
        client.setId(1);
        when(dataProvider.getClient(CONSUMER_KEY)).thenReturn(client);
        when(dataProvider.findUnexpiredAccessToken(TOKEN, CONSUMER_KEY)).thenReturn(accessToken);

        ProviderDao providerDao = mock(ProviderDao.class);
        Provider activeProvider = new Provider();
        activeProvider.setStatus("1");
        when(providerDao.getProvider(PROVIDER_NO)).thenReturn(activeProvider);

        OAuth1SignatureVerifier verifier = mock(OAuth1SignatureVerifier.class);
        when(verifier.verifySignature(any(), any(), eq(OAuth1Leg.RESOURCE))).thenReturn(TOKEN);

        io.github.carlos_emr.carlos.security.AccountLivenessResolver livenessResolver =
                mock(io.github.carlos_emr.carlos.security.AccountLivenessResolver.class);
        when(livenessResolver.isProviderLive(PROVIDER_NO)).thenReturn(true);

        OAuthInterceptor interceptor = new OAuthInterceptor();
        ReflectionTestUtils.setField(interceptor, "oauthDataProvider", dataProvider);
        ReflectionTestUtils.setField(interceptor, "providerDao", providerDao);
        ReflectionTestUtils.setField(interceptor, "accountLivenessResolver", livenessResolver);
        ReflectionTestUtils.setField(interceptor, "verifier", verifier);
        return interceptor;
    }

    private static ServiceAccessToken authenticatedTokenGranting(String scopes) {
        return accessToken(scopes);
    }

    /** A persisted access token bound to {@link #PROVIDER_NO} with the given space-delimited scopes. */
    private static ServiceAccessToken accessToken(String scopes) {
        ServiceAccessToken sat = new ServiceAccessToken();
        sat.setClientId(1);
        sat.setProviderNo(PROVIDER_NO);
        sat.setScopes(scopes);
        return sat;
    }

    private static MockHttpServletRequest scheduleReadServletRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", SCHEDULE_GET_URI);
        request.setContextPath("/carlos");
        request.setServletPath("/ws/services");
        request.setPathInfo(SCHEDULE_GET_PATHINFO);
        request.addParameter("oauth_consumer_key", CONSUMER_KEY);
        request.addParameter("oauth_token", TOKEN);
        return request;
    }

    private static MockHttpServletRequest servletRequest(String method, String pathInfo) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/carlos/ws" + pathInfo);
        request.setContextPath("/carlos");
        request.setServletPath("/ws/services");
        request.setPathInfo(pathInfo.substring("/services".length()));
        request.addParameter("oauth_consumer_key", CONSUMER_KEY);
        request.addParameter("oauth_token", TOKEN);
        return request;
    }


    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"full", "restricted", "enforced"})
    void shouldBlockSoapTokenRevocation_inEveryOauthAccessMode(String mode) {
        if ("enforced".equals(mode)) enableEnforcement();
        else legacyMode(mode);
        var interceptor = interceptorWith(authenticatedTokenGranting("demographic.write provider.write"));
        var request = servletRequest("DELETE", "/services/soapTokens");
        OAuth1Exception fault = catchThrowableOfType(() -> interceptor.filter(request, null), OAuth1Exception.class);
        assertThat(fault).isNotNull();
        assertThat(fault.getHttpCode()).isEqualTo(403);
        assertThat(fault).hasMessage("blocked_endpoint");
        assertThat(OAuthScopes.isKnownScope("soaptoken.write")).isFalse();
    }

    @Test
    @DisplayName("should refuse an always-blocked endpoint even with full legacy access")
    void shouldRaiseFault_withHttp403ForBlockedEndpointUnderFullLegacyAccess() {
        legacyMode("full");
        OAuthInterceptor interceptor = interceptorWith(accessToken(null));
        MockHttpServletRequest request = servletRequest("GET", "/services/jobs/all");

        OAuth1Exception fault = catchThrowableOfType(() -> interceptor.filter(request, null), OAuth1Exception.class);

        assertThat(fault).isNotNull();
        assertThat(fault.getHttpCode()).isEqualTo(403);
        assertThat(fault).hasMessage("blocked_endpoint");
        assertThat(request.getAttribute(new LoggedInInfo().getLoggedInInfoKey())).isNull();
    }

    @Test
    @DisplayName("should refuse an always-blocked endpoint even when the token holds the matching scope")
    void shouldRaiseFault_withHttp403ForBlockedEndpointDespiteScope() {
        enableEnforcement();
        OAuthInterceptor interceptor = interceptorWith(authenticatedTokenGranting("persona.write provider.write"));
        for (String path : new String[] {"/services/persona/rights", "/services/providerService/settings/999998/save"}) {
            MockHttpServletRequest request = servletRequest("GET", path);

            OAuth1Exception fault = catchThrowableOfType(() -> interceptor.filter(request, null), OAuth1Exception.class);

            assertThat(fault).as(path).isNotNull();
            assertThat(fault).as(path).hasMessage("blocked_endpoint");
        }
    }

    @Test
    @DisplayName("should admit any ordinary endpoint to a scopeless token under full legacy access")
    void shouldAdmitRequest_underFullLegacyAccess() {
        legacyMode("full");
        OAuthInterceptor interceptor = interceptorWith(accessToken(null));
        MockHttpServletRequest request = servletRequest("GET", "/services/tickler/mine");

        interceptor.filter(request, null);

        assertThat(request.getAttribute(new LoggedInInfo().getLoggedInInfoKey())).isInstanceOf(LoggedInInfo.class);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
        "allergies,allergy.read", "measurements,measurement.read", "notes,note.read", "medications,rx.read"
    })
    void shouldRequireEachClinicalGrant_whenReadingDemographicDetails(String include, String scope) {
        legacyMode("restricted");
        assertIncludeRefused("demographic.read " + scope, "restricted_endpoint", include);
        enableEnforcement();
        assertIncludeRefused("demographic.read", "insufficient_scope", include);

        var request = servletRequest("GET", "/services/demographics/42");
        request.addParameter("includes[]", include);
        interceptorWith(authenticatedTokenGranting("demographic.read " + scope)).filter(request, null);
        var access = (OAuthScopes.DemographicAccess) request.getAttribute(OAuthScopes.DEMOGRAPHIC_ACCESS);
        assertThat(access.denialReason(java.util.List.of(include))).isNull();
        assertThat(access.granted()).containsExactlyInAnyOrder("demographic.read", scope);
    }

    @Test
    void shouldRequireAllClinicalGrants_whenReadingMixedCategories() {
        enableEnforcement();
        assertIncludeRefused("demographic.read note.read", "insufficient_scope", "notes", "medications");
        var request = servletRequest("GET", "/services/demographics/42");
        request.addParameter("includes[]", "contacts", "notes", "medications");
        interceptorWith(authenticatedTokenGranting("demographic.write note.write rx.read")).filter(request, null);
        var access = (OAuthScopes.DemographicAccess) request.getAttribute(OAuthScopes.DEMOGRAPHIC_ACCESS);
        assertThat(access.denialReason(java.util.List.of("contacts", "notes", "medications"))).isNull();
        assertThat(access.denialReason(java.util.List.of("allergies"))).isEqualTo("insufficient_scope");
        assertThat(request.getAttribute(new LoggedInInfo().getLoggedInInfoKey())).isInstanceOf(LoggedInInfo.class);
    }

    private void assertIncludeRefused(String grants, String reason, String... includes) {
        var request = servletRequest("GET", "/services/demographics/42");
        request.addParameter("includes[]", includes);
        var interceptor = interceptorWith(authenticatedTokenGranting(grants));
        OAuth1Exception fault = catchThrowableOfType(() -> interceptor.filter(request, null), OAuth1Exception.class);
        assertThat(fault).isNotNull();
        assertThat(fault.getHttpCode()).isEqualTo(403);
        assertThat(fault).hasMessage(reason);
        assertThat(request.getAttribute(new LoggedInInfo().getLoggedInInfoKey())).isNull();
    }

    @Test
    @DisplayName("should admit the legacy integration calls to a scopeless token under restricted legacy access")
    void shouldAdmitLegacyIntegrationCalls_underRestrictedLegacyAccess() {
        legacyMode("restricted");
        OAuthInterceptor interceptor = interceptorWith(accessToken(null));
        String[][] calls = {
            {"POST", "/services/demographics/"}, {"PUT", "/services/demographics/"},
            {"GET", "/services/demographics/12345"}, {"POST", "/services/document/saveDocumentToDemographic/"},
            {"GET", "/services/oauth/info"},
        };
        for (String[] call : calls) {
            MockHttpServletRequest request = servletRequest(call[0], call[1]);

            interceptor.filter(request, null);

            assertThat(request.getAttribute(new LoggedInInfo().getLoggedInInfoKey()))
                    .as("%s %s", call[0], call[1]).isInstanceOf(LoggedInInfo.class);
        }
    }

    @Test
    @DisplayName("should refuse everything outside the legacy integration calls under restricted legacy access, scopes or not")
    void shouldRaiseFault_withHttp403OutsideLegacyCallsUnderRestrictedLegacyAccess() {
        legacyMode("restricted");
        // Scopes are not consulted in this mode: a tickler.write grant does not open tickler.
        OAuthInterceptor interceptor = interceptorWith(authenticatedTokenGranting("tickler.write demographic.write"));
        String[][] calls = {
            {"GET", "/services/tickler/mine"}, {"DELETE", "/services/demographics/12345"},
            {"POST", "/services/demographics/search"}, {"GET", "/services/demographics/"},
        };
        for (String[] call : calls) {
            MockHttpServletRequest request = servletRequest(call[0], call[1]);

            OAuth1Exception fault = catchThrowableOfType(() -> interceptor.filter(request, null), OAuth1Exception.class);

            assertThat(fault).as("%s %s", call[0], call[1]).isNotNull();
            assertThat(fault.getHttpCode()).as("%s %s", call[0], call[1]).isEqualTo(403);
            assertThat(fault).as("%s %s", call[0], call[1]).hasMessage("restricted_endpoint");
        }
    }

    @Test
    @DisplayName("should restrict legacy access by default when enforcement is merely turned off")
    void shouldRestrictLegacyAccess_whenOnlyEnforcementIsOff() {
        CarlosProperties.getInstance().setProperty(ENFORCEMENT_PROPERTY, "false");
        CarlosProperties.getInstance().remove(LEGACY_ACCESS_PROPERTY);
        OAuthInterceptor interceptor = interceptorWith(accessToken(null));
        MockHttpServletRequest request = servletRequest("GET", "/services/tickler/mine");

        OAuth1Exception fault = catchThrowableOfType(() -> interceptor.filter(request, null), OAuth1Exception.class);

        assertThat(fault).isNotNull();
        assertThat(fault).hasMessage("restricted_endpoint");
    }

    @Test
    @DisplayName("should reject an access token whose clientId belongs to a different ServiceClient")
    void shouldRaiseFaultWithHttp401_whenAccessTokenClientIdMismatchesAuthenticatedClient() {
        OscarOAuthDataProvider dataProvider = mock(OscarOAuthDataProvider.class);
        OAuth1SignatureVerifier verifier = mock(OAuth1SignatureVerifier.class);
        ProviderDao providerDao = mock(ProviderDao.class);

        Client clientA = new Client(CONSUMER_KEY, "secret-a", "Client A", "https://example.test");
        clientA.setId(101);
        when(dataProvider.getClient(CONSUMER_KEY)).thenReturn(clientA);
        when(verifier.verifySignature(any(), any(), eq(OAuth1Leg.RESOURCE))).thenReturn(TOKEN);

        for (Integer mismatchedClientId : java.util.Arrays.asList(202, null)) {
            ServiceAccessToken foreignToken = accessToken("demographic.read");
            foreignToken.setClientId(mismatchedClientId);
            when(dataProvider.findUnexpiredAccessToken(TOKEN, CONSUMER_KEY)).thenReturn(foreignToken);

            OAuthInterceptor interceptor = new OAuthInterceptor();
            ReflectionTestUtils.setField(interceptor, "oauthDataProvider", dataProvider);
            ReflectionTestUtils.setField(interceptor, "verifier", verifier);
            ReflectionTestUtils.setField(interceptor, "providerDao", providerDao);

            MockHttpServletRequest request = servletRequest("GET", "/services/demographics/1");
            OAuth1Exception fault = catchThrowableOfType(() -> interceptor.filter(request, null), OAuth1Exception.class);

            assertThat(fault).as("clientId=%s", mismatchedClientId).isNotNull();
            assertThat(fault.getHttpCode()).as("clientId=%s", mismatchedClientId).isEqualTo(401);
            assertThat(fault).as("clientId=%s", mismatchedClientId).hasMessage("invalid_signature");
        }

        // A token with no clientId at all is refused one step earlier, by findUnexpiredAccessToken's
        // consumer binding (OscarOAuthDataProvider#isIssuedTo); see OscarOAuthDataProviderUnitTest.
    }
}

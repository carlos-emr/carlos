/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.webserv.rest.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.owasp.csrfguard.CsrfGuard;
import org.owasp.csrfguard.session.LogicalSession;
import org.owasp.csrfguard.token.service.TokenService;
import org.owasp.csrfguard.token.storage.LogicalSessionExtractor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.response.ErrorResponse;

/**
 * Unit tests for {@link RestCsrfRequestFilter} covering session-authenticated REST CSRF
 * enforcement, sibling-subdomain/cross-site rejection, form/wildcard POST guards, and
 * non-interference with safe methods and non-session (OAuth) requests.
 *
 * @since 2026-12-06
 */
@Tag("unit")
@Tag("security")
@Tag("rest")
@DisplayName("RestCsrfRequestFilter")
class RestCsrfRequestFilterUnitTest {

    private static MockHttpServletRequest sessionRequest(String method) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/carlos/ws/rs/jobs/saveJob");
        request.setScheme("https");
        request.setServerName("emr.clinic.example");
        request.setServerPort(443);
        MockHttpSession session = new MockHttpSession();
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        LoggedInInfo info = new LoggedInInfo();
        info.setLoggedInProvider(provider);
        LoggedInInfo.setLoggedInInfoIntoSession(session, info);
        request.setSession(session);
        return request;
    }

    private static void assertRejectedWith403(MockHttpServletRequest request) {
        assertThatThrownBy(() -> new RestCsrfRequestFilter().filter(request, new MockHttpServletResponse()))
                .isInstanceOfSatisfying(RestHttpException.class, ex -> {
                    ResponseEntity<?> aborted = ex.getResponse();
                    assertThat(aborted.getStatusCode().value()).isEqualTo(403);
                    assertThat(aborted.getBody()).isInstanceOf(ErrorResponse.class);
                    assertThat(((ErrorResponse) aborted.getBody()).getCode()).isEqualTo("CSRF_FORBIDDEN");
                });
    }

    private static void assertAllowed(MockHttpServletRequest request) {
        assertThatCode(() -> assertThat(new RestCsrfRequestFilter().filter(request, new MockHttpServletResponse()))
                .isSameAs(request)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "OPTIONS"})
    @DisplayName("should allow safe HTTP methods without CSRF headers")
    void shouldAllowSafeMethods_withoutCsrfHeaders(String method) {
        MockHttpServletRequest request = sessionRequest(method);

        assertAllowed(request);
    }

    @ParameterizedTest
    @ValueSource(strings = {"cross-site", "same-site", "none", "same-origin"})
    void shouldGuardAttachmentConsumption(String site) {
        var request = sessionRequest("GET");
        request.setPathInfo("/consults/getEReferAttachments.json");
        request.addHeader("Sec-Fetch-Site", site);
        if ("same-origin".equals(site)) {
            request.addHeader("Sec-Fetch-Mode", "cors");
            assertAllowed(request);
            request.removeHeader("Sec-Fetch-Mode");
            request.addHeader("Sec-Fetch-Mode", "navigate");
        }
        assertRejectedWith403(request);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/", ".json", ".XML/"})
    void shouldGuardAttachmentHead_whenOnlyFullRequestUriIsAvailable(String suffix) {
        var request = sessionRequest("HEAD");
        request.setRequestURI("/carlos/ws/rs/consults/getEReferAttachments" + suffix);
        request.addHeader("Sec-Fetch-Site", "cross-site");
        assertRejectedWith403(request);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Summary", "/other", ".json/other", "Xjson"})
    void shouldAllowOtherReads_whenPathOnlyStartsWithAttachmentRoute(String suffix) {
        var request = sessionRequest("GET");
        request.setPathInfo("/consults/getEReferAttachments" + suffix);
        request.addHeader("Sec-Fetch-Site", "cross-site");
        assertAllowed(request);
    }

    @Test
    @DisplayName("should not interfere with non-session authenticated calls such as OAuth")
    void shouldSkipCheck_whenRequestHasNoAuthenticatedSession() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/ws/services/jobs/saveJob");
        request.setScheme("https");
        request.setServerName("emr.clinic.example");
        request.setServerPort(443);
        request.setContentType(MediaType.APPLICATION_FORM_URLENCODED_VALUE);
        request.addHeader("Origin", "https://external.example");

        assertAllowed(request);
    }

    @ParameterizedTest
    @ValueSource(strings = {"cross-site", "same-site", "none", "invalid"})
    @DisplayName("should reject non-same-origin Sec-Fetch-Site even on JSON requests")
    void shouldReject403_whenSecFetchSiteIsNotSameOrigin(String fetchSite) {
        MockHttpServletRequest request = sessionRequest("POST");
        request.setContentType(MediaType.APPLICATION_JSON_VALUE);
        request.addHeader("Sec-Fetch-Site", fetchSite);

        assertRejectedWith403(request);
    }

    @Test
    @DisplayName("should reject duplicate Sec-Fetch-Site headers")
    void shouldReject403_whenMultipleSecFetchSiteHeadersPresent() {
        MockHttpServletRequest request = sessionRequest("POST");
        request.setContentType(MediaType.APPLICATION_JSON_VALUE);
        request.addHeader("Sec-Fetch-Site", "same-origin");
        request.addHeader("Sec-Fetch-Site", "cross-site");

        assertRejectedWith403(request);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "https://attacker.example",
            "https://sibling.clinic.example",
            "http://emr.clinic.example",
            "https://emr.clinic.example:8443",
            "https://emr.clinic.example/path",
            "https://user@emr.clinic.example",
            "null",
            "not a uri"
    })
    @DisplayName("should reject cross-origin or malformed Origin headers across mutating methods")
    void shouldReject403_whenOriginDoesNotMatchRequestOrigin(String origin) {
        MockHttpServletRequest request = sessionRequest("PUT");
        request.setContentType(MediaType.APPLICATION_JSON_VALUE);
        request.addHeader("Origin", origin);

        assertRejectedWith403(request);
    }

    @Test
    @DisplayName("should reject cross-origin Referer when Origin is absent")
    void shouldReject403_whenRefererIsCrossOriginAndOriginAbsent() {
        MockHttpServletRequest request = sessionRequest("DELETE");
        request.setContentType(MediaType.APPLICATION_JSON_VALUE);
        request.addHeader("Referer", "https://attacker.example/csrf.html");

        assertRejectedWith403(request);
    }

    @Test
    @DisplayName("should reject simple form-encoded POST without AJAX or CSRF-TOKEN headers")
    void shouldReject403_forFormEncodedPostWithoutCsrfProof() {
        MockHttpServletRequest request = sessionRequest("POST");
        request.setContentType(MediaType.APPLICATION_FORM_URLENCODED_VALUE);
        request.addHeader("Origin", "https://emr.clinic.example");
        request.addHeader("Sec-Fetch-Site", "same-origin");

        assertRejectedWith403(request);
    }

    @Test
    @DisplayName("should reject empty-content-type POST (e.g. wildcard recordPrescriptionPrint) without CSRF proof")
    void shouldReject403_forMissingContentTypePostWithoutCsrfProof() {
        MockHttpServletRequest request = sessionRequest("POST");

        assertRejectedWith403(request);
    }

    @Test
    @DisplayName("should reject text/plain and multipart/form-data POSTs without AJAX or CSRF-TOKEN headers")
    void shouldReject403_forTextPlainOrMultipartPostWithoutCsrfProof() {
        for (MediaType type : List.of(MediaType.TEXT_PLAIN, MediaType.MULTIPART_FORM_DATA)) {
            MockHttpServletRequest request = sessionRequest("POST");
            request.setContentType(type.toString());

            assertRejectedWith403(request);
        }
    }

    @Test
    @DisplayName("should allow same-origin form-encoded POST when X-Requested-With AJAX marker is present")
    void shouldAllowFormEncodedPost_whenSameOriginAndAjaxHeaderPresent() {
        MockHttpServletRequest request = sessionRequest("POST");
        request.setContentType(MediaType.APPLICATION_FORM_URLENCODED_VALUE);
        request.addHeader("X-Requested-With", "XMLHttpRequest");
        request.addHeader("Origin", "HTTPS://EMR.CLINIC.EXAMPLE:443");
        request.addHeader("Sec-Fetch-Site", "same-origin");

        assertAllowed(request);
    }

    @Test
    @DisplayName("should allow form-encoded POST when a valid session CSRF-TOKEN header is supplied")
    void shouldAllowFormEncodedPost_whenValidSessionCsrfTokenProvided() {
        MockHttpServletRequest request = sessionRequest("POST");
        request.setContentType(MediaType.APPLICATION_FORM_URLENCODED_VALUE);
        request.addHeader("Origin", "https://emr.clinic.example");
        request.addHeader("Sec-Fetch-Site", "same-origin");
        request.addHeader("CSRF-TOKEN", "valid-session-token-123");

        CsrfGuard guard = mock(CsrfGuard.class);
        LogicalSessionExtractor extractor = mock(LogicalSessionExtractor.class);
        LogicalSession logicalSession = mock(LogicalSession.class);
        TokenService tokenService = mock(TokenService.class);
        when(guard.getTokenName()).thenReturn("CSRF-TOKEN");
        when(guard.isEnabled()).thenReturn(true);
        when(guard.getLogicalSessionExtractor()).thenReturn(extractor);
        when(extractor.extract(request)).thenReturn(logicalSession);
        when(logicalSession.getKey()).thenReturn("sess-key");
        when(guard.getTokenService()).thenReturn(tokenService);
        when(tokenService.getMasterToken("sess-key")).thenReturn("valid-session-token-123");

        try (MockedStatic<CsrfGuard> csrfGuardMock = mockStatic(CsrfGuard.class)) {
            csrfGuardMock.when(CsrfGuard::getInstance).thenReturn(guard);

            assertAllowed(request);
        }
    }

    @Test
    @DisplayName("should reject request when non-blank CSRF-TOKEN does not match session token")
    void shouldReject403_whenInvalidCsrfTokenHeaderProvided() {
        MockHttpServletRequest request = sessionRequest("POST");
        request.setContentType(MediaType.APPLICATION_JSON_VALUE);
        request.addHeader("CSRF-TOKEN", "wrong-token");

        CsrfGuard guard = mock(CsrfGuard.class);
        LogicalSessionExtractor extractor = mock(LogicalSessionExtractor.class);
        LogicalSession logicalSession = mock(LogicalSession.class);
        TokenService tokenService = mock(TokenService.class);
        when(guard.getTokenName()).thenReturn("CSRF-TOKEN");
        when(guard.isEnabled()).thenReturn(true);
        when(guard.getLogicalSessionExtractor()).thenReturn(extractor);
        when(extractor.extract(request)).thenReturn(logicalSession);
        when(logicalSession.getKey()).thenReturn("sess-key");
        when(guard.getTokenService()).thenReturn(tokenService);
        when(tokenService.getMasterToken("sess-key")).thenReturn("real-token");

        try (MockedStatic<CsrfGuard> csrfGuardMock = mockStatic(CsrfGuard.class)) {
            csrfGuardMock.when(CsrfGuard::getInstance).thenReturn(guard);

            assertRejectedWith403(request);
        }
    }

    @Test
    @DisplayName("should allow same-origin JSON and XML API writes")
    void shouldAllowStructuredJsonAndXmlWrites_whenNoCrossOriginSignalPresent() {
        for (MediaType mediaType : List.of(
                MediaType.APPLICATION_JSON,
                MediaType.APPLICATION_XML,
                MediaType.TEXT_XML,
                MediaType.parseMediaType("application/problem+json"))) {
            MockHttpServletRequest request = sessionRequest("POST");
            request.setContentType(mediaType.toString());
            request.addHeader("Origin", "https://emr.clinic.example");
            request.addHeader("Sec-Fetch-Site", "same-origin");

            assertAllowed(request);
        }
    }

    @Test
    @DisplayName("should allow same-origin write on a non-default HTTPS port and reject mismatched ports")
    void shouldAllowSameOriginWrite_whenServedOnNonDefaultHttpsPort() {
        MockHttpServletRequest allowedRequest = sessionRequest("POST");
        allowedRequest.setServerPort(8443);
        allowedRequest.setContentType(MediaType.APPLICATION_JSON_VALUE);
        allowedRequest.addHeader("Origin", "https://emr.clinic.example:8443");
        allowedRequest.addHeader("Sec-Fetch-Site", "same-origin");

        assertAllowed(allowedRequest);

        for (String wrongOrigin : List.of("https://emr.clinic.example", "https://emr.clinic.example:9443")) {
            MockHttpServletRequest rejectedRequest = sessionRequest("POST");
            rejectedRequest.setServerPort(8443);
            rejectedRequest.setContentType(MediaType.APPLICATION_JSON_VALUE);
            rejectedRequest.addHeader("Origin", wrongOrigin);
            rejectedRequest.addHeader("Sec-Fetch-Site", "same-origin");

            assertRejectedWith403(rejectedRequest);
        }
    }
}

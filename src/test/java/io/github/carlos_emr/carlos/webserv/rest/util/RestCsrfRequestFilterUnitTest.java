/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.util.List;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.owasp.csrfguard.CsrfGuard;
import org.owasp.csrfguard.session.LogicalSession;
import org.owasp.csrfguard.token.service.TokenService;
import org.owasp.csrfguard.token.storage.LogicalSessionExtractor;
import org.springframework.mock.web.MockHttpServletRequest;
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

    private static ContainerRequestContext context(String method, MediaType mediaType,
                                                   MultivaluedMap<String, String> headers) {
        ContainerRequestContext ctx = mock(ContainerRequestContext.class);
        when(ctx.getMethod()).thenReturn(method);
        when(ctx.getMediaType()).thenReturn(mediaType);
        when(ctx.getHeaders()).thenReturn(headers);
        UriInfo uriInfo = mock(UriInfo.class);
        when(uriInfo.getBaseUri()).thenReturn(URI.create("https://emr.clinic.example/carlos/ws/rs/"));
        when(ctx.getUriInfo()).thenReturn(uriInfo);
        return ctx;
    }

    private static Response assertAbortedWith403(ContainerRequestContext ctx) {
        ArgumentCaptor<Response> captor = ArgumentCaptor.forClass(Response.class);
        verify(ctx).abortWith(captor.capture());
        Response aborted = captor.getValue();
        assertThat(aborted.getStatus()).isEqualTo(403);
        assertThat(aborted.getEntity()).isInstanceOf(ErrorResponse.class);
        assertThat(((ErrorResponse) aborted.getEntity()).getCode()).isEqualTo("CSRF_FORBIDDEN");
        return aborted;
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "OPTIONS"})
    @DisplayName("should allow safe HTTP methods without CSRF headers")
    void shouldAllowSafeMethods_withoutCsrfHeaders(String method) {
        MockHttpServletRequest request = sessionRequest(method);
        ContainerRequestContext ctx = context(method, null, new MultivaluedHashMap<>());

        new RestCsrfRequestFilter(request).filter(ctx);

        verify(ctx, never()).abortWith(any());
    }

    @Test
    @DisplayName("should not interfere with non-session authenticated calls such as OAuth")
    void shouldSkipCheck_whenRequestHasNoAuthenticatedSession() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/ws/services/jobs/saveJob");
        request.setScheme("https");
        request.setServerName("emr.clinic.example");
        request.setServerPort(443);
        MultivaluedMap<String, String> headers = new MultivaluedHashMap<>();
        headers.add("Origin", "https://external.example");
        ContainerRequestContext ctx = context("POST", MediaType.APPLICATION_FORM_URLENCODED_TYPE, headers);

        new RestCsrfRequestFilter(request).filter(ctx);

        verify(ctx, never()).abortWith(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"cross-site", "same-site", "none", "invalid"})
    @DisplayName("should reject non-same-origin Sec-Fetch-Site even on JSON requests")
    void shouldReject403_whenSecFetchSiteIsNotSameOrigin(String fetchSite) {
        MockHttpServletRequest request = sessionRequest("POST");
        MultivaluedMap<String, String> headers = new MultivaluedHashMap<>();
        headers.add("Sec-Fetch-Site", fetchSite);
        ContainerRequestContext ctx = context("POST", MediaType.APPLICATION_JSON_TYPE, headers);

        new RestCsrfRequestFilter(request).filter(ctx);

        assertAbortedWith403(ctx);
    }

    @Test
    @DisplayName("should reject duplicate Sec-Fetch-Site headers")
    void shouldReject403_whenMultipleSecFetchSiteHeadersPresent() {
        MockHttpServletRequest request = sessionRequest("POST");
        MultivaluedMap<String, String> headers = new MultivaluedHashMap<>();
        headers.put("Sec-Fetch-Site", List.of("same-origin", "cross-site"));
        ContainerRequestContext ctx = context("POST", MediaType.APPLICATION_JSON_TYPE, headers);

        new RestCsrfRequestFilter(request).filter(ctx);

        assertAbortedWith403(ctx);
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
        MultivaluedMap<String, String> headers = new MultivaluedHashMap<>();
        headers.add("Origin", origin);
        ContainerRequestContext ctx = context("PUT", MediaType.APPLICATION_JSON_TYPE, headers);

        new RestCsrfRequestFilter(request).filter(ctx);

        assertAbortedWith403(ctx);
    }

    @Test
    @DisplayName("should reject cross-origin Referer when Origin is absent")
    void shouldReject403_whenRefererIsCrossOriginAndOriginAbsent() {
        MockHttpServletRequest request = sessionRequest("DELETE");
        MultivaluedMap<String, String> headers = new MultivaluedHashMap<>();
        headers.add("Referer", "https://attacker.example/csrf.html");
        ContainerRequestContext ctx = context("DELETE", MediaType.APPLICATION_JSON_TYPE, headers);

        new RestCsrfRequestFilter(request).filter(ctx);

        assertAbortedWith403(ctx);
    }

    @Test
    @DisplayName("should reject simple form-encoded POST without AJAX or CSRF-TOKEN headers")
    void shouldReject403_forFormEncodedPostWithoutCsrfProof() {
        MockHttpServletRequest request = sessionRequest("POST");
        MultivaluedMap<String, String> headers = new MultivaluedHashMap<>();
        headers.add("Origin", "https://emr.clinic.example");
        headers.add("Sec-Fetch-Site", "same-origin");
        ContainerRequestContext ctx = context("POST", MediaType.APPLICATION_FORM_URLENCODED_TYPE, headers);

        new RestCsrfRequestFilter(request).filter(ctx);

        assertAbortedWith403(ctx);
    }

    @Test
    @DisplayName("should reject empty-content-type POST (e.g. wildcard recordPrescriptionPrint) without CSRF proof")
    void shouldReject403_forMissingContentTypePostWithoutCsrfProof() {
        MockHttpServletRequest request = sessionRequest("POST");
        ContainerRequestContext ctx = context("POST", null, new MultivaluedHashMap<>());

        new RestCsrfRequestFilter(request).filter(ctx);

        assertAbortedWith403(ctx);
    }

    @Test
    @DisplayName("should reject text/plain and multipart/form-data POSTs without AJAX or CSRF-TOKEN headers")
    void shouldReject403_forTextPlainOrMultipartPostWithoutCsrfProof() {
        for (MediaType type : List.of(MediaType.TEXT_PLAIN_TYPE, MediaType.MULTIPART_FORM_DATA_TYPE)) {
            MockHttpServletRequest request = sessionRequest("POST");
            ContainerRequestContext ctx = context("POST", type, new MultivaluedHashMap<>());

            new RestCsrfRequestFilter(request).filter(ctx);

            assertAbortedWith403(ctx);
        }
    }

    @Test
    @DisplayName("should allow same-origin form-encoded POST when X-Requested-With AJAX marker is present")
    void shouldAllowFormEncodedPost_whenSameOriginAndAjaxHeaderPresent() {
        MockHttpServletRequest request = sessionRequest("POST");
        request.addHeader("X-Requested-With", "XMLHttpRequest");
        MultivaluedMap<String, String> headers = new MultivaluedHashMap<>();
        headers.add("Origin", "HTTPS://EMR.CLINIC.EXAMPLE:443");
        headers.add("Sec-Fetch-Site", "same-origin");
        ContainerRequestContext ctx = context("POST", MediaType.APPLICATION_FORM_URLENCODED_TYPE, headers);

        new RestCsrfRequestFilter(request).filter(ctx);

        verify(ctx, never()).abortWith(any());
    }

    @Test
    @DisplayName("should allow form-encoded POST when a valid session CSRF-TOKEN header is supplied")
    void shouldAllowFormEncodedPost_whenValidSessionCsrfTokenProvided() {
        MockHttpServletRequest request = sessionRequest("POST");
        MultivaluedMap<String, String> headers = new MultivaluedHashMap<>();
        headers.add("Origin", "https://emr.clinic.example");
        headers.add("Sec-Fetch-Site", "same-origin");
        headers.add("CSRF-TOKEN", "valid-session-token-123");
        ContainerRequestContext ctx = context("POST", MediaType.APPLICATION_FORM_URLENCODED_TYPE, headers);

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

            new RestCsrfRequestFilter(request).filter(ctx);

            verify(ctx, never()).abortWith(any());
        }
    }

    @Test
    @DisplayName("should reject request when non-blank CSRF-TOKEN does not match session token")
    void shouldReject403_whenInvalidCsrfTokenHeaderProvided() {
        MockHttpServletRequest request = sessionRequest("POST");
        MultivaluedMap<String, String> headers = new MultivaluedHashMap<>();
        headers.add("CSRF-TOKEN", "wrong-token");
        ContainerRequestContext ctx = context("POST", MediaType.APPLICATION_JSON_TYPE, headers);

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

            new RestCsrfRequestFilter(request).filter(ctx);

            assertAbortedWith403(ctx);
        }
    }

    @Test
    @DisplayName("should allow same-origin JSON and XML API writes")
    void shouldAllowStructuredJsonAndXmlWrites_whenNoCrossOriginSignalPresent() {
        for (MediaType mediaType : List.of(
                MediaType.APPLICATION_JSON_TYPE,
                MediaType.APPLICATION_XML_TYPE,
                MediaType.TEXT_XML_TYPE,
                MediaType.valueOf("application/problem+json"))) {
            MockHttpServletRequest request = sessionRequest("POST");
            MultivaluedMap<String, String> headers = new MultivaluedHashMap<>();
            headers.add("Origin", "https://emr.clinic.example");
            headers.add("Sec-Fetch-Site", "same-origin");
            ContainerRequestContext ctx = context("POST", mediaType, headers);

            new RestCsrfRequestFilter(request).filter(ctx);

            verify(ctx, never()).abortWith(any());
        }
    }

    @Test
    @DisplayName("should allow same-origin write on a non-default HTTPS port and reject mismatched ports")
    void shouldAllowSameOriginWrite_whenServedOnNonDefaultHttpsPort() {
        MockHttpServletRequest allowedRequest = sessionRequest("POST");
        allowedRequest.setServerPort(8443);
        MultivaluedMap<String, String> allowedHeaders = new MultivaluedHashMap<>();
        allowedHeaders.add("Origin", "https://emr.clinic.example:8443");
        allowedHeaders.add("Sec-Fetch-Site", "same-origin");
        ContainerRequestContext allowedCtx = context("POST", MediaType.APPLICATION_JSON_TYPE, allowedHeaders);

        new RestCsrfRequestFilter(allowedRequest).filter(allowedCtx);

        verify(allowedCtx, never()).abortWith(any());

        for (String wrongOrigin : List.of("https://emr.clinic.example", "https://emr.clinic.example:9443")) {
            MockHttpServletRequest rejectedRequest = sessionRequest("POST");
            rejectedRequest.setServerPort(8443);
            MultivaluedMap<String, String> rejectedHeaders = new MultivaluedHashMap<>();
            rejectedHeaders.add("Origin", wrongOrigin);
            rejectedHeaders.add("Sec-Fetch-Site", "same-origin");
            ContainerRequestContext rejectedCtx = context("POST", MediaType.APPLICATION_JSON_TYPE, rejectedHeaders);

            new RestCsrfRequestFilter(rejectedRequest).filter(rejectedCtx);

            assertAbortedWith403(rejectedCtx);
        }
    }
}

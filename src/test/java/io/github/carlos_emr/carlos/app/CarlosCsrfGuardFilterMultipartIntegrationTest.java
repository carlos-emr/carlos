/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;

/**
 * Multipart requests through the real {@link CarlosCsrfGuardFilter} and the shipped
 * {@code Owasp.CsrfGuard.properties}.
 *
 * <p>The filter runs before {@code LoginFilter}. To find a CSRF token carried in a multipart body
 * it has to buffer the body (up to {@link MultiReadHttpServletRequest#MAX_BODY_SIZE}) in heap and
 * scan it. That work is only done for a request on an authenticated session: on a protected
 * method and page, a multipart request without one is refused before a byte of its body is read,
 * and a multipart request whose boundary is not a valid RFC 2046 boundary is refused before it is
 * buffered. CSRF-exempt pages ({@code /ws/*} SOAP and REST) are passed through as before.</p>
 *
 * @since 2026-12-04
 */
@Tag("integration")
@Tag("security")
@Tag("filter")
@DisplayName("CarlosCsrfGuardFilter multipart handling")
class CarlosCsrfGuardFilterMultipartIntegrationTest {

    private static final String UPLOAD_PATH = "/documentManager/documentUpload";
    private static final String BOUNDARY = "----WebKitFormBoundary7MA4YWxkTrZu0gW";

    private CsrfGuardFixture fixture;

    @BeforeEach
    void loadShippedGuard() throws IOException {
        fixture = CsrfGuardFixture.loadShippedConfiguration();
    }

    @AfterEach
    void restoreGuard() {
        fixture.close();
    }

    @Test
    @DisplayName("should refuse a multipart POST without a session and never read its body")
    void shouldRefuseMultipartPost_withoutSession() throws Exception {
        RecordingRequest request = multipartPost(UPLOAD_PATH, "multipart/form-data; boundary=" + BOUNDARY,
                body(BOUNDARY, "CSRF-TOKEN", "anything"));

        Outcome outcome = run(request);

        assertThat(outcome.reached()).isFalse();
        assertThat(outcome.status()).isEqualTo(403);
        assertThat(request.bodyRead()).as("the body of an unauthenticated request is never read").isFalse();
    }

    @ParameterizedTest(name = "user attribute {0}")
    @MethodSource("unauthenticatedUsers")
    @DisplayName("should refuse a pre-auth multipart POST carrying a valid token without reading its body")
    void shouldRefuseMultipartPost_whenSessionIsNotAuthenticated(Object user) throws Exception {
        MockHttpSession session = new MockHttpSession();
        if (user != null) {
            session.setAttribute("user", user);
        }
        String token = issueToken(session);
        RecordingRequest request = multipartPost(UPLOAD_PATH, "multipart/form-data; boundary=" + BOUNDARY,
                body(BOUNDARY, "CSRF-TOKEN", token));
        request.setSession(session);

        Outcome outcome = run(request);

        assertThat(outcome.reached()).isFalse();
        assertThat(outcome.status()).isEqualTo(403);
        assertThat(request.bodyRead()).as("the body of an unauthenticated request is never read").isFalse();
    }

    static Stream<Arguments> unauthenticatedUsers() {
        return Stream.of(Arguments.of((Object) null), Arguments.of(""), Arguments.of("   "));
    }

    @ParameterizedTest(name = "user attribute {0}")
    @MethodSource("authenticatedUsers")
    @DisplayName("should validate an authenticated multipart POST with its token in the body and keep the body readable")
    void shouldPassMultipartPost_whenAuthenticatedSessionSendsValidTokenInBody(Object user) throws Exception {
        MockHttpSession session = authenticatedSession(user);
        String token = issueToken(session);
        byte[] content = body(BOUNDARY, "CSRF-TOKEN", token);
        RecordingRequest request = multipartPost(UPLOAD_PATH, "multipart/form-data; boundary=" + BOUNDARY, content);
        request.setSession(session);
        AtomicReference<byte[]> downstreamBody = new AtomicReference<>();
        AtomicReference<String> downstreamToken = new AtomicReference<>();

        Outcome outcome = run(request, (req, res) -> {
            downstreamToken.set(req.getParameter("CSRF-TOKEN"));
            downstreamBody.set(req.getInputStream().readAllBytes());
        });

        assertThat(outcome.reached()).isTrue();
        assertThat(outcome.status()).isEqualTo(200);
        assertThat(downstreamToken.get()).isEqualTo(token);
        assertThat(downstreamBody.get()).as("the upload reaches the action intact").isEqualTo(content);
    }

    static Stream<Arguments> authenticatedUsers() {
        return Stream.of(Arguments.of("999998"), Arguments.of(999998));
    }

    @Test
    @DisplayName("should still refuse an authenticated multipart POST with a wrong token")
    void shouldRefuseMultipartPost_whenAuthenticatedTokenIsWrong() throws Exception {
        MockHttpSession session = authenticatedSession("999998");
        issueToken(session);
        RecordingRequest request = multipartPost(UPLOAD_PATH, "multipart/form-data; boundary=" + BOUNDARY,
                body(BOUNDARY, "CSRF-TOKEN", "not-the-token"));
        request.setSession(session);

        Outcome outcome = run(request);

        assertThat(outcome.reached()).isFalse();
        assertThat(outcome.status()).isEqualTo(403);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "multipart/form-data",
            "multipart/form-data; boundary=",
            "multipart/form-data; boundary=\"\"",
            // 71 characters: one more than RFC 2046 section 5.1.1 allows.
            "multipart/form-data; boundary=-----------------------------------------------------------------------",
            "multipart/form-data; boundary=abc@def",
            "multipart/form-data; boundary=\"abc \"",
            "multipart/form-data; boundary=abcé"
    })
    @DisplayName("should refuse an authenticated multipart POST with a missing or malformed boundary before buffering it")
    void shouldRefuseMultipartPost_whenBoundaryIsMalformed(String contentType) throws Exception {
        MockHttpSession session = authenticatedSession("999998");
        String token = issueToken(session);
        RecordingRequest request = multipartPost(UPLOAD_PATH, contentType,
                body(boundaryOf(contentType), "CSRF-TOKEN", token));
        request.setSession(session);

        Outcome outcome = run(request);

        assertThat(outcome.reached()).isFalse();
        assertThat(outcome.status()).isEqualTo(400);
        assertThat(request.bodyRead()).as("a malformed multipart body is never buffered").isFalse();
    }

    @Test
    @DisplayName("should pass a session-less MTOM multipart POST to the web-service path with its body intact")
    void shouldPassMultipartPost_forWebServicePathWithoutSession() throws Exception {
        String contentType = "multipart/related; type=\"application/xop+xml\"; "
                + "boundary=\"uuid:7f1c0a52-3b6e-4bd5-9c2a-0d4e5f6a7b8c\"; start=\"<root.message@cxf.apache.org>\"";
        byte[] content = ("--uuid:7f1c0a52-3b6e-4bd5-9c2a-0d4e5f6a7b8c\r\n"
                + "Content-Type: application/xop+xml; charset=UTF-8; type=\"text/xml\"\r\n"
                + "Content-ID: <root.message@cxf.apache.org>\r\n\r\n"
                + "<soap:Envelope xmlns:soap=\"http://schemas.xmlsoap.org/soap/envelope/\"/>\r\n"
                + "--uuid:7f1c0a52-3b6e-4bd5-9c2a-0d4e5f6a7b8c--\r\n").getBytes(StandardCharsets.ISO_8859_1);
        RecordingRequest request = multipartPost("/ws/LabUploadService", contentType, content);
        request.setServletPath("/ws");
        request.setPathInfo("/LabUploadService");
        AtomicReference<byte[]> downstreamBody = new AtomicReference<>();

        Outcome outcome = run(request, (req, res) -> downstreamBody.set(req.getInputStream().readAllBytes()));

        assertThat(outcome.reached()).isTrue();
        assertThat(downstreamBody.get()).isEqualTo(content);
    }

    @Test
    @DisplayName("should leave an exempt web-service multipart POST alone even when its boundary is not RFC 2046")
    void shouldPassMultipartPost_forWebServicePathWithNonRfcBoundary() throws Exception {
        String boundary = "x".repeat(120);
        byte[] content = body(boundary, "field", "value");
        RecordingRequest request = multipartPost("/ws/rs/consults", "multipart/form-data; boundary=" + boundary, content);
        request.setServletPath("/ws");
        request.setPathInfo("/rs/consults");
        AtomicReference<byte[]> downstreamBody = new AtomicReference<>();

        Outcome outcome = run(request, (req, res) -> downstreamBody.set(req.getInputStream().readAllBytes()));

        assertThat(outcome.reached()).isTrue();
        assertThat(downstreamBody.get()).isEqualTo(content);
    }

    @Test
    @DisplayName("should pass a multipart GET without a session, because GET is not a protected method")
    void shouldPassMultipartGet_withoutSession() throws Exception {
        RecordingRequest request = multipartPost(UPLOAD_PATH, "multipart/form-data; boundary=" + BOUNDARY,
                body(BOUNDARY, "field", "value"));
        request.setMethod("GET");

        Outcome outcome = run(request);

        assertThat(outcome.reached()).isTrue();
        assertThat(request.bodyRead()).isFalse();
    }

    // ------------------------------------------------------------------

    private static MockHttpSession authenticatedSession(Object user) {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("user", user);
        return session;
    }

    /** Sends a GET through the filter on {@code session} so CSRFGuard issues its session token. */
    private String issueToken(MockHttpSession session) throws Exception {
        MockHttpServletRequest get = new MockHttpServletRequest("GET", UPLOAD_PATH);
        get.setServletPath(UPLOAD_PATH);
        get.setSession(session);
        AtomicBoolean reached = new AtomicBoolean();
        new CarlosCsrfGuardFilter().doFilter(get, new MockHttpServletResponse(), (req, res) -> reached.set(true));
        assertThat(reached).isTrue();
        var logicalSession = fixture.guard().getLogicalSessionExtractor().extract(get);
        String token = fixture.guard().getTokenService().getTokenValue(logicalSession.getKey(), UPLOAD_PATH);
        assertThat(token).isNotBlank();
        return token;
    }

    private static RecordingRequest multipartPost(String path, String contentType, byte[] content) {
        RecordingRequest request = new RecordingRequest(path);
        request.setServletPath(path);
        request.setContentType(contentType);
        request.setContent(content);
        return request;
    }

    private static byte[] body(String boundary, String name, String value) {
        String b = boundary == null ? "" : boundary;
        return ("--" + b + "\r\n"
                + "Content-Disposition: form-data; name=\"file\"; filename=\"note.txt\"\r\n"
                + "Content-Type: text/plain\r\n\r\n"
                + "synthetic upload\r\n"
                + "--" + b + "\r\n"
                + "Content-Disposition: form-data; name=\"" + name + "\"\r\n\r\n"
                + value + "\r\n"
                + "--" + b + "--\r\n").getBytes(StandardCharsets.UTF_8);
    }

    private static String boundaryOf(String contentType) {
        int at = contentType.indexOf("boundary=");
        return at < 0 ? null : contentType.substring(at + "boundary=".length()).replace("\"", "");
    }

    private static Outcome run(RecordingRequest request) throws Exception {
        return run(request, (req, res) -> { });
    }

    private static Outcome run(RecordingRequest request, Downstream downstream) throws Exception {
        AtomicBoolean reached = new AtomicBoolean();
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = (req, res) -> {
            reached.set(true);
            downstream.accept(req, res);
        };
        new CarlosCsrfGuardFilter().doFilter(request, response, chain);
        return new Outcome(reached.get(), response.getStatus());
    }

    @FunctionalInterface
    private interface Downstream {
        void accept(ServletRequest request, ServletResponse response) throws IOException;
    }

    private record Outcome(boolean reached, int status) {
    }

    /** A POST whose body stream records whether anything asked for it. */
    private static final class RecordingRequest extends MockHttpServletRequest {
        private boolean bodyRead;

        RecordingRequest(String path) {
            super("POST", path);
        }

        @Override
        public ServletInputStream getInputStream() {
            bodyRead = true;
            return super.getInputStream();
        }

        boolean bodyRead() {
            return bodyRead;
        }
    }
}

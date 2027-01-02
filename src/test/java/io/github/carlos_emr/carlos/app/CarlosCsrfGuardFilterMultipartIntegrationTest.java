/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import org.apache.catalina.connector.ClientAbortException;
import org.apache.commons.io.input.BrokenInputStream;
import org.apache.commons.io.input.NullInputStream;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.DelegatingServletInputStream;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.Part;

import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import io.github.carlos_emr.carlos.utility.SessionConstants;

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

    /** LoginFilter does not take such a session for a signed-in one either. */
    @Test
    @DisplayName("should refuse a multipart POST in a session whose sign-in is not finished")
    void shouldRefuseMultipartPost_whenSignInIsPending() throws Exception {
        MockHttpSession session = authenticatedSession("999998");
        String token = issueToken(session);
        session.setAttribute(SessionConstants.PENDING_PRIMARY_COMPLETION, Boolean.TRUE);
        RecordingRequest request = multipartPost(UPLOAD_PATH, "multipart/form-data; boundary=" + BOUNDARY,
                body(BOUNDARY, "CSRF-TOKEN", token));
        request.setSession(session);

        assertThat(run(request)).isEqualTo(new Outcome(false, 403));
        assertThat(request.bodyRead()).isFalse();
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

        Outcome outcome = run(request, req -> {
            downstreamToken.set(req.getParameter("CSRF-TOKEN"));
            downstreamBody.set(req.getInputStream().readAllBytes());
        });

        assertThat(outcome.reached()).isTrue();
        assertThat(outcome.status()).isEqualTo(200);
        assertThat(downstreamToken.get()).isEqualTo(token);
        assertThat(downstreamBody.get()).as("the upload reaches the page intact").isEqualTo(content);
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
            "multipart/form-data; boundary=abcé",
            // The filter and the page could each follow another one.
            "multipart/form-data; boundary=" + BOUNDARY + "; boundary=other"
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
    @DisplayName("should pass a session-less MTOM multipart POST to the web-service path unwrapped with its body intact")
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
        AtomicReference<ServletRequest> downstreamRequest = new AtomicReference<>();
        AtomicReference<Boolean> readBeforeStreamAccess = new AtomicReference<>();
        AtomicReference<byte[]> downstreamBody = new AtomicReference<>();

        Outcome outcome = run(request, req -> {
            downstreamRequest.set(req);
            req.getParameter("method");
            readBeforeStreamAccess.set(request.bodyRead());
            downstreamBody.set(req.getInputStream().readAllBytes());
        });

        assertThat(outcome.reached()).isTrue();
        assertThat(downstreamRequest.get())
                .as("exempt SOAP multipart requests must reach downstream unwrapped")
                .isSameAs(request)
                .isNotInstanceOf(MultiReadHttpServletRequest.class);
        assertThat(readBeforeStreamAccess.get())
                .as("getParameter must not trigger body reads on unwrapped multipart requests")
                .isFalse();
        assertThat(downstreamBody.get()).isEqualTo(content);
    }

    @Test
    @DisplayName("should leave an exempt web-service multipart POST unwrapped even with a non-RFC boundary")
    void shouldPassMultipartPost_forWebServicePathWithNonRfcBoundary() throws Exception {
        String boundary = "x".repeat(120);
        byte[] content = body(boundary, "method", "save");
        RecordingRequest request = multipartPost("/ws/rs/consults", "multipart/form-data; boundary=" + boundary, content);
        request.setServletPath("/ws");
        request.setPathInfo("/rs/consults");
        AtomicReference<ServletRequest> downstreamRequest = new AtomicReference<>();
        AtomicReference<Boolean> readBeforeStreamAccess = new AtomicReference<>();
        AtomicReference<byte[]> downstreamBody = new AtomicReference<>();

        Outcome outcome = run(request, req -> {
            downstreamRequest.set(req);
            req.getParameter("method");
            readBeforeStreamAccess.set(request.bodyRead());
            downstreamBody.set(req.getInputStream().readAllBytes());
        });

        assertThat(outcome.reached()).isTrue();
        assertThat(downstreamRequest.get())
                .as("exempt REST multipart requests must reach downstream unwrapped")
                .isSameAs(request)
                .isNotInstanceOf(MultiReadHttpServletRequest.class);
        assertThat(readBeforeStreamAccess.get()).isFalse();
        assertThat(downstreamBody.get()).isEqualTo(content);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"POST", "PUT", "DELETE", "PATCH"})
    @DisplayName("should refuse an unauthenticated mutating multipart request to CSRF-exempt /logout before reading its body")
    void shouldRefuseMultipartMutatingRequest_forUnauthenticatedLogout(String method) throws Exception {
        RecordingRequest request = multipartPost("/logout", "multipart/form-data; boundary=" + BOUNDARY,
                body(BOUNDARY, "method", "sessionTimeout"));
        request.setMethod(method);

        Outcome outcome = run(request);

        assertThat(outcome.reached()).isFalse();
        assertThat(outcome.status()).isEqualTo(403);
        assertThat(request.bodyRead())
                .as("an unauthenticated mutating multipart request on /logout must never have its body read")
                .isFalse();
    }

    @Test
    @DisplayName("should pass an authenticated multipart POST to CSRF-exempt /logout unwrapped without reading its body")
    void shouldPassMultipartPost_forAuthenticatedLogoutUnwrapped() throws Exception {
        RecordingRequest request = multipartPost("/logout", "multipart/form-data; boundary=" + BOUNDARY,
                body(BOUNDARY, "method", "sessionTimeout"));
        request.setSession(authenticatedSession("999998"));
        AtomicReference<ServletRequest> downstreamRequest = new AtomicReference<>();

        Outcome outcome = run(request, req -> {
            downstreamRequest.set(req);
            req.getParameter("method");
        });

        assertThat(outcome.reached()).isTrue();
        assertThat(downstreamRequest.get())
                .as("CSRF-exempt /logout for an authenticated session must receive the original request unwrapped")
                .isSameAs(request)
                .isNotInstanceOf(MultiReadHttpServletRequest.class);
        assertThat(request.bodyRead())
                .as("calling getParameter(\"method\") on unwrapped /logout must not buffer the multipart body")
                .isFalse();
    }

    @Test
    @DisplayName("should pass a multipart GET without a session unwrapped and never read its body on getParameter")
    void shouldPassMultipartGet_withoutSession() throws Exception {
        RecordingRequest request = multipartPost(UPLOAD_PATH, "multipart/form-data; boundary=" + BOUNDARY,
                body(BOUNDARY, "method", "save"));
        request.setMethod("GET");
        AtomicReference<ServletRequest> downstreamRequest = new AtomicReference<>();

        Outcome outcome = run(request, req -> {
            downstreamRequest.set(req);
            req.getParameter("method");
        });

        assertThat(outcome.reached()).isTrue();
        assertThat(downstreamRequest.get())
                .as("unprotected GET requests must reach downstream unwrapped")
                .isSameAs(request)
                .isNotInstanceOf(MultiReadHttpServletRequest.class);
        assertThat(request.bodyRead())
                .as("downstream getParameter(\"method\") (e.g. HttpMethodGuardFilter) must not read the multipart body")
                .isFalse();
    }

    @Test
    @DisplayName("should say why a form that did not arrive whole is refused, instead of a bare 403")
    void shouldAnswerWithReason_whenFormIsIncomplete() throws Exception {
        MockHttpSession session = authenticatedSession("999998");
        RecordingRequest request = halfSent(session, issueToken(session));

        Outcome outcome = run(request);

        assertThat(outcome.reached()).isFalse();
        assertThat(outcome.status()).isEqualTo(400);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("upload.refused.form");
    }

    @Test
    @DisplayName("should say the same about a form with a name that cannot be decoded")
    void shouldAnswerWithReason_whenNameCannotBeDecoded() throws Exception {
        MockHttpSession session = authenticatedSession("999998");
        issueToken(session);
        RecordingRequest request = multipartPost(UPLOAD_PATH, "multipart/form-data; boundary=" + BOUNDARY,
                body(BOUNDARY, "=?UTF-8?B?a?=", "x"));
        request.setSession(session);

        try (LogCapture log = LogCapture.forLogger(CarlosCsrfGuardFilter.class)) {
            Outcome outcome = run(request);

            assertThat(outcome.reached()).isFalse();
            assertThat(outcome.status()).isEqualTo(400);
            assertThat(log.events()).noneMatch(event -> event.getLevel().isMoreSpecificThan(Level.ERROR));
        }
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("upload.refused.form");
    }

    /** The token in a header is judged without the body, which can have 50 MiB. */
    @ParameterizedTest(name = "length announced: {0}, token: {1}")
    @CsvSource(nullValues = "NULL", value = {"true, not-the-token", "false, not-the-token", "true, NULL", "false, NULL"})
    @DisplayName("should not read a form after the token in the header was wrong")
    void shouldReadNothing_whenTokenInHeaderIsWrong(boolean announced, String wrong) throws Exception {
        MockHttpSession session = authenticatedSession("999998");
        RecordingRequest request = halfSent(session, issueToken(session));
        request.hideLength(!announced);
        request.addHeader("X-Requested-With", "XMLHttpRequest");
        if (wrong != null) {
            request.addHeader("CSRF-TOKEN", wrong);
        }

        Outcome outcome = run(request);

        assertThat(outcome.reached()).isFalse();
        assertThat(outcome.status()).isEqualTo(403);
        assertThat(request.bodyRead()).isFalse();
    }

    /** Nobody looks for a field in it, so there is no reason to receive it before somebody asks for it. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("should not read a multipart body that is not a form")
    void shouldReadNothing_ofOtherMultipartBody(boolean announced) throws Exception {
        MockHttpSession session = authenticatedSession("999998");
        String token = issueToken(session);
        RecordingRequest withoutToken = multipartPost(UPLOAD_PATH, "multipart/mixed; boundary=" + BOUNDARY,
                body(BOUNDARY, "CSRF-TOKEN", token));
        withoutToken.setSession(session);
        withoutToken.hideLength(!announced);
        RecordingRequest withToken = multipartPost(UPLOAD_PATH, "multipart/mixed; boundary=" + BOUNDARY,
                body(BOUNDARY, "a", "b"));
        withToken.setSession(session);
        withToken.hideLength(!announced);
        withToken.addHeader("X-Requested-With", "XMLHttpRequest");
        withToken.addHeader("CSRF-TOKEN", token);

        assertThat(run(withoutToken)).isEqualTo(new Outcome(false, 403));
        assertThat(run(withToken)).isEqualTo(new Outcome(true, 200));
        assertThat(withoutToken.bodyRead()).isFalse();
        assertThat(withToken.bodyRead()).isFalse();
    }

    /** Only a form has fields, for the firewall as well. */
    @ParameterizedTest
    @ValueSource(strings = {"multipart/mixed", "multipart/related", "multipart/form-data-x"})
    @DisplayName("should find no field in a multipart body that is not a form")
    void shouldFindNoField_inOtherMultipartBody(String type) throws Exception {
        MockHttpSession session = authenticatedSession("999998");
        String token = issueToken(session);
        RecordingRequest tokenInBody = multipartPost(UPLOAD_PATH, type + "; boundary=" + BOUNDARY,
                body(BOUNDARY, "CSRF-TOKEN", token));
        tokenInBody.setSession(session);
        RecordingRequest tokenInHeader = multipartPost(UPLOAD_PATH, type + "; boundary=" + BOUNDARY,
                body(BOUNDARY, "method", "delete"));
        tokenInHeader.setSession(session);
        tokenInHeader.addHeader("X-Requested-With", "XMLHttpRequest");
        tokenInHeader.addHeader("CSRF-TOKEN", token);
        AtomicReference<Map<String, String[]>> fields = new AtomicReference<>();

        assertThat(run(tokenInBody)).isEqualTo(new Outcome(false, 403));
        assertThat(run(tokenInHeader, req -> fields.set(req.getParameterMap()))).isEqualTo(new Outcome(true, 200));
        assertThat(fields.get()).isEmpty();
    }

    /** A cancelled upload is nothing an administrator has to look at. */
    @Test
    @DisplayName("should treat an upload without a length that breaks off like any other incomplete form")
    void shouldLogNoFault_whenBodyWithoutLengthBreaksOff() throws Exception {
        MockHttpSession session = authenticatedSession("999998");
        issueToken(session);
        InputStream brokenOff = new SequenceInputStream(new ByteArrayInputStream(body(BOUNDARY, "a", "b"), 0, 90),
                new BrokenInputStream(new ClientAbortException("FAKE-connection reset")));
        RecordingRequest request = new RecordingRequest(UPLOAD_PATH) {
            @Override
            public ServletInputStream getInputStream() {
                return new DelegatingServletInputStream(brokenOff);
            }
        };
        request.setServletPath(UPLOAD_PATH);
        request.setContentType("multipart/form-data; boundary=" + BOUNDARY);
        request.setSession(session);

        try (LogCapture log = LogCapture.forLogger(CarlosCsrfGuardFilter.class)) {
            Outcome outcome = run(request);

            assertThat(outcome.status()).isEqualTo(400);
            assertThat(outcome.reached()).isFalse();
            assertThat(log.events()).noneMatch(event -> event.getLevel().isMoreSpecificThan(Level.ERROR));
        }
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("upload.refused.form");
    }

    @Test
    @DisplayName("should show no field of a form that did not arrive whole to a page either")
    void shouldPassNoFields_whenIncompleteFormHasTokenInHeader() throws Exception {
        MockHttpSession session = authenticatedSession("999998");
        String token = issueToken(session);
        RecordingRequest request = halfSent(session, token);
        request.addHeader("X-Requested-With", "XMLHttpRequest");
        request.addHeader("CSRF-TOKEN", token);
        AtomicReference<Map<String, String[]>> fields = new AtomicReference<>();

        Outcome outcome = run(request, req -> fields.set(req.getParameterMap()));

        assertThat(outcome.reached()).isTrue();
        assertThat(fields.get()).isEmpty();
    }

    /** The token and one field arrived, the end of the form did not. */
    private static RecordingRequest halfSent(MockHttpSession session, String token) {
        byte[] whole = body(BOUNDARY, "CSRF-TOKEN", token);
        RecordingRequest request = multipartPost(UPLOAD_PATH, "multipart/form-data; boundary=" + BOUNDARY,
                Arrays.copyOf(whole, whole.length - 6));
        request.setSession(session);
        return request;
    }

    @Test
    @DisplayName("should refuse an authenticated protected multipart POST whose declared Content-Length exceeds MAX_BODY_SIZE")
    void shouldRefuseProtectedMultipartPost_whenContentLengthExceedsMaxBodySize() throws Exception {
        MockHttpSession session = authenticatedSession("999998");
        issueToken(session);
        RecordingRequest request = new RecordingRequest(UPLOAD_PATH) {
            @Override
            public long getContentLengthLong() {
                return MultiReadHttpServletRequest.MAX_BODY_SIZE + 1L;
            }
        };
        request.setServletPath(UPLOAD_PATH);
        request.setContentType("multipart/form-data; boundary=" + BOUNDARY);
        request.setSession(session);

        Outcome outcome = run(request);

        assertThat(outcome.reached()).isFalse();
        assertThat(outcome.status()).isEqualTo(413);
        assertThat(request.bodyRead()).isFalse();
    }

    @ParameterizedTest(name = "token in the header: {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("should refuse a multipart POST that announces no length once it exceeds MAX_BODY_SIZE")
    void shouldRefuseProtectedMultipartPost_whenBodyWithoutLengthExceedsMaxBodySize(boolean tokenInHeader) throws Exception {
        MockHttpSession session = authenticatedSession("999998");
        String token = issueToken(session);
        RecordingRequest request = new RecordingRequest(UPLOAD_PATH) {
            @Override
            public long getContentLengthLong() {
                return -1;
            }

            @Override
            public ServletInputStream getInputStream() {
                return new DelegatingServletInputStream(new NullInputStream(MultiReadHttpServletRequest.MAX_BODY_SIZE + 1L));
            }
        };
        request.setServletPath(UPLOAD_PATH);
        request.setContentType("multipart/form-data; boundary=" + BOUNDARY);
        request.setSession(session);
        if (tokenInHeader) {
            request.addHeader("X-Requested-With", "XMLHttpRequest");
            request.addHeader("CSRF-TOKEN", token);
        }

        Outcome outcome = run(request);

        assertThat(outcome.reached()).isFalse();
        assertThat(outcome.status()).isEqualTo(413);
    }

    @Test
    @DisplayName("should delete the spooled parts once the chain completes")
    void shouldDeleteSpooledParts_afterChainCompletes() throws Exception {
        AtomicReference<Part> holder = new AtomicReference<>();

        Outcome outcome = run(spooledUpload(), req -> holder.set(spooledPartOf(req)));

        assertThat(outcome.reached()).isTrue();
        assertThatThrownBy(() -> holder.get().getInputStream()).isInstanceOf(IOException.class);
    }

    @Test
    void shouldKeepSpooledPartsAvailable_whenTheServletStartsAsyncProcessing() throws Exception {
        RecordingRequest request = spooledUpload();
        request.setAsyncSupported(true);
        AtomicReference<Part> holder = new AtomicReference<>();
        try {
            Outcome outcome = run(request, req -> {
                holder.set(spooledPartOf(req));
                req.startAsync();
            });

            assertThat(outcome.reached()).isTrue();
            assertThat(request.isAsyncStarted()).isTrue();
            try (var stream = holder.get().getInputStream()) {
                assertThat(stream.read()).isZero();
            }
        } finally {
            if (request.isAsyncStarted()) request.getAsyncContext().complete();
            if (holder.get() != null) holder.get().delete();
        }
    }

    @Test
    @DisplayName("should delete the spooled parts when the downstream servlet throws")
    void shouldDeleteSpooledParts_whenDownstreamThrows() throws Exception {
        AtomicReference<Part> holder = new AtomicReference<>();

        assertThatThrownBy(() -> run(spooledUpload(), req -> {
            holder.set(spooledPartOf(req));
            throw new ServletException("downstream failure");
        })).isInstanceOf(ServletException.class);

        assertThatThrownBy(() -> holder.get().getInputStream()).isInstanceOf(IOException.class);
    }

    @Test
    void shouldLeaveSpooledPartReadable_whenAsyncProcessingHasStarted() throws Exception {
        RecordingRequest request = spooledUpload();
        request.setAsyncSupported(true);
        AtomicReference<MultiReadHttpServletRequest> wrapper = new AtomicReference<>();
        AtomicReference<Part> part = new AtomicReference<>();

        try {
            Outcome outcome = run(request, req -> {
                wrapper.set((MultiReadHttpServletRequest) req);
                part.set(spooledPartOf(req));
                req.startAsync();
            });

            assertThat(outcome.reached()).isTrue();
            assertThat(request.isAsyncStarted()).isTrue();
            try (var input = part.get().getInputStream()) {
                assertThat(input.read()).isZero();
            }
        } finally {
            if (request.isAsyncStarted()) {
                request.getAsyncContext().complete();
            }
            if (wrapper.get() != null) {
                wrapper.get().deleteParts();
            }
        }

        assertThatThrownBy(() -> part.get().getInputStream()).isInstanceOf(IOException.class);
    }

    /** An authenticated multipart POST with a valid token and a file part of 1 MB + 1 byte. */
    private RecordingRequest spooledUpload() throws Exception {
        MockHttpSession session = authenticatedSession("999998");
        String token = issueToken(session);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(("--" + BOUNDARY + "\r\n"
                + "Content-Disposition: form-data; name=\"CSRF-TOKEN\"\r\n\r\n"
                + token + "\r\n"
                + "--" + BOUNDARY + "\r\n"
                + "Content-Disposition: form-data; name=\"file\"; filename=\"big.bin\"\r\n"
                + "Content-Type: application/octet-stream\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(new byte[1_048_577]);
        out.write(("\r\n--" + BOUNDARY + "--\r\n").getBytes(StandardCharsets.UTF_8));
        RecordingRequest request = multipartPost(UPLOAD_PATH, "multipart/form-data; boundary=" + BOUNDARY,
                out.toByteArray());
        request.setSession(session);
        return request;
    }

    private static Part spooledPartOf(ServletRequest req) throws IOException {
        try {
            Part part = ((HttpServletRequest) req).getPart("file");
            part.getInputStream().close();
            return part;
        } catch (ServletException e) {
            throw new IOException(e);
        }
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
        return run(request, req -> { });
    }

    private static Outcome run(RecordingRequest request, Downstream downstream) throws Exception {
        AtomicBoolean reached = new AtomicBoolean();
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = (req, res) -> {
            reached.set(true);
            downstream.accept(req);
        };
        new CarlosCsrfGuardFilter().doFilter(request, response, chain);
        return new Outcome(reached.get(), response.getStatus());
    }

    @FunctionalInterface
    private interface Downstream {
        void accept(ServletRequest request) throws IOException, ServletException;
    }

    private record Outcome(boolean reached, int status) {
    }

    /** A POST whose body stream records whether anything asked for it. */
    private static class RecordingRequest extends MockHttpServletRequest {
        private boolean bodyRead;
        private boolean lengthHidden;

        RecordingRequest(String path) {
            super("POST", path);
        }

        /** As for a body that is sent in chunks. */
        void hideLength(boolean hidden) {
            lengthHidden = hidden;
        }

        @Override
        public long getContentLengthLong() {
            return lengthHidden ? -1 : super.getContentLengthLong();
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

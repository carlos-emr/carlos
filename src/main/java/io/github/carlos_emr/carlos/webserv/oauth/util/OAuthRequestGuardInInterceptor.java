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
package io.github.carlos_emr.carlos.webserv.oauth.util;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1Exception;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.cxf.interceptor.Fault;
import org.apache.cxf.io.DelegatingInputStream;
import org.apache.cxf.jaxrs.interceptor.JAXRSInInterceptor;
import org.apache.cxf.message.Message;
import org.apache.cxf.message.MessageUtils;
import org.apache.cxf.phase.AbstractPhaseInterceptor;
import org.apache.cxf.phase.Phase;
import org.apache.cxf.transport.http.AbstractHTTPDestination;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Early {@link Phase#RECEIVE} guard for the OAuth 1.0a handshake JAX-RS server
 * ({@code /ws/oauth/*}: {@code /initiate}, {@code /authorize}, {@code /token})
 * (issues #6677 / #6854).
 *
 * <p>CXF's {@code JAXRSUtils.processFormParam()} calls {@code copyAndGetEntityStream()}, which
 * copies the raw request stream into an unbounded in-heap {@code LoadingByteArrayOutputStream}
 * before {@code AuthorizeResource.approve()} runs. This interceptor executes ahead of
 * {@link JAXRSInInterceptor} to:</p>
 * <ol>
 *   <li>Require an existing authenticated HTTP session (non-blank {@code user} attribute, never
 *       creating a session) for any non-read request to {@code /authorize} (such as
 *       {@code POST /ws/oauth/authorize}) before form binding reads a single byte;</li>
 *   <li>Reject any {@code /ws/oauth/*} request whose declared {@code Content-Length} exceeds
 *       {@link #MAX_BODY_BYTES} (8 KiB) with HTTP {@code 413 Content Too Large};</li>
 *   <li>For {@code application/x-www-form-urlencoded} writes to {@code /initiate} and
 *       {@code /token} (both fixed-length and chunked), read the body under the byte and
 *       parameter-count ceilings, expose merged query + bounded form parameters via an
 *       {@link HttpServletRequestWrapper} on {@link AbstractHTTPDestination#HTTP_REQUEST}, and
 *       replay the bounded bytes on both {@link InputStream} and {@link DelegatingInputStream};</li>
 *   <li>Wrap all other streamed/chunked {@code InputStream}s in a strict byte-capped decorator
 *       so bodies without a trustworthy {@code Content-Length} also abort immediately at
 *       {@link #MAX_BODY_BYTES} + 1 bytes with HTTP {@code 413};</li>
 *   <li>Clear {@link DelegatingInputStream} and request {@code Connection: close} on early
 *       rejections so CXF's {@code AbstractHTTPDestination.cacheInput()} does not drain up to
 *       16 MiB of rejected payloads off the socket before writing the error response.</li>
 * </ol>
 *
 * @since 2026-12-06
 */
public final class OAuthRequestGuardInInterceptor extends AbstractPhaseInterceptor<Message> {

    public static final String XML_MEDIA_EXTENSION = "xml";
    public static final String JSON_MEDIA_EXTENSION = "json";
    static final Map<String, String> MEDIA_TYPE_EXTENSIONS = Map.of(
            XML_MEDIA_EXTENSION, "application/xml", JSON_MEDIA_EXTENSION, "application/json");

    /** Strict upper bound (8 KiB) for OAuth handshake and consent form bodies. */
    public static final int MAX_BODY_BYTES = 8 * 1024;

    /** Strict upper bound (16) for form parameters on OAuth handshake endpoints. */
    public static final int MAX_FORM_PARAMETERS = 16;

    /** Upper bound (64 KiB) for form-encoded OAuth 1.0a resource calls on {@code /ws/services/*}. */
    static final int MAX_REST_FORM_BODY_BYTES = 64 * 1024;

    /** Upper bound (256) for form parameters on form-encoded {@code /ws/services/*} requests. */
    static final int MAX_REST_FORM_PARAMETERS = 256;

    private final int maxBodyBytes;
    private final int maxFormParameters;

    /**
     * Creates an OAuth request guard using {@link #MAX_BODY_BYTES} (8 KiB) and
     * {@link #MAX_FORM_PARAMETERS} (16).
     */
    public OAuthRequestGuardInInterceptor() {
        this(MAX_BODY_BYTES, MAX_FORM_PARAMETERS);
    }

    /**
     * Creates an OAuth request guard with a custom byte ceiling (primarily for unit tests).
     *
     * @param maxBodyBytes int positive maximum request body size in bytes
     */
    OAuthRequestGuardInInterceptor(int maxBodyBytes) {
        this(maxBodyBytes, MAX_FORM_PARAMETERS);
    }

    /**
     * Creates an OAuth request guard with custom byte and form-parameter ceilings.
     *
     * @param maxBodyBytes int positive maximum request body size in bytes
     * @param maxFormParameters int positive maximum number of form parameters
     */
    OAuthRequestGuardInInterceptor(int maxBodyBytes, int maxFormParameters) {
        super(Phase.RECEIVE);
        if (maxBodyBytes <= 0) {
            throw new IllegalArgumentException("maxBodyBytes must be positive");
        }
        if (maxFormParameters <= 0) {
            throw new IllegalArgumentException("maxFormParameters must be positive");
        }
        this.maxBodyBytes = maxBodyBytes;
        this.maxFormParameters = maxFormParameters;
        addBefore(JAXRSInInterceptor.class.getName());
    }

    /**
     * Enforces authenticated-session presence on {@code POST /ws/oauth/authorize}, preserves
     * bounded form parameters for {@code /initiate} and {@code /token}, and enforces strict
     * request-body bounds (fixed-length and streamed) on all {@code /ws/oauth/*} routes.
     *
     * @param message Message the incoming CXF JAX-RS message
     * @throws Fault wrapping {@link OAuth1Exception} with HTTP 400, 401, or 413
     */
    @Override
    public void handleMessage(Message message) throws Fault {
        if (MessageUtils.isRequestor(message)) {
            return;
        }
        HttpServletRequest request = (HttpServletRequest) message.get(AbstractHTTPDestination.HTTP_REQUEST);
        String method = resolveHttpMethod(message, request);

        if (isAuthorizeWrite(message, request, method) && !hasAuthenticatedSession(request)) {
            throw earlyFault(message, new OAuth1Exception(401, "login_required"));
        }

        long declaredLength = resolveDeclaredContentLength(message, request);
        if (declaredLength > maxBodyBytes) {
            throw earlyFault(message, new OAuth1Exception(413, "payload_too_large"));
        }

        InputStream input = message.getContent(InputStream.class);
        if (input == null) {
            return;
        }

        if (request != null
                && !isReadMethod(method)
                && !isAuthorizePath(message, request)
                && isFormUrlEncodedRequest(message, request)) {
            // Fixed-length and chunked form posts to /initiate or /token: CXF has already opened
            // request.getInputStream(), so Tomcat's getParameterMap() only contains query params.
            // Parse the bounded form body once and expose merged query + form params on HTTP_REQUEST.
            bindBoundedFormParameters(message, request, maxBodyBytes, maxFormParameters);
            return;
        }

        wrapMessageInputStream(message, input, maxBodyBytes);
    }

    /**
     * Reads a bounded {@code application/x-www-form-urlencoded} body for non-read requests,
     * merges decoded form parameters after any query parameters already present on {@code request},
     * replaces {@link AbstractHTTPDestination#HTTP_REQUEST} with an {@link HttpServletRequestWrapper}
     * exposing those parameters, and replays the bounded bytes on CXF's message streams.
     *
     * <p>Used both by {@link OAuthRequestGuardInInterceptor} ({@code /ws/oauth/initiate},
     * {@code /ws/oauth/token}) and by {@link OAuthInterceptor} ({@code /ws/services/*}) so
     * form-encoded OAuth 1.0a requests continue working after {@code ChartProgramContextFilter}
     * stops calling {@code getParameterValues()} on {@code /ws/*} writes.</p>
     *
     * @param message Message the incoming CXF message
     * @param request HttpServletRequest the servlet request associated with {@code message}
     * @param maxBodyBytes int strict upper bound on form body bytes
     * @param maxFormParameters int strict upper bound on form parameter entries
     * @return HttpServletRequest the wrapped request with merged parameters, or {@code request}
     *         unchanged if not a form-urlencoded write with an attached input stream
     */
    static HttpServletRequest bindBoundedFormParameters(
            Message message,
            HttpServletRequest request,
            int maxBodyBytes,
            int maxFormParameters) {
        if (message == null || request == null) {
            return request;
        }
        String method = resolveHttpMethod(message, request);
        if (isReadMethod(method) || !isFormUrlEncodedRequest(message, request)) {
            return request;
        }
        long declaredLength = resolveDeclaredContentLength(message, request);
        if (declaredLength > maxBodyBytes) {
            throw earlyFault(message, new OAuth1Exception(413, "payload_too_large"));
        }
        InputStream input = message.getContent(InputStream.class);
        if (input == null) {
            return request;
        }
        byte[] bounded = readAtMost(message, input, maxBodyBytes);
        Map<String, String[]> merged = parseAndMergeFormParameters(message, request, bounded, maxFormParameters);
        HttpServletRequest wrapped = new BoundedFormParametersRequestWrapper(request, merged);
        message.put(AbstractHTTPDestination.HTTP_REQUEST, wrapped);
        replaceMessageInputStream(message, input, new ByteArrayInputStream(bounded));
        return wrapped;
    }

    /**
     * Prevents CXF's {@code AbstractHTTPDestination.cacheInput()} from draining up to 16 MiB of a
     * rejected request body off the socket during fault response flushing and asks the container
     * to close the connection cleanly.
     *
     * @param message Message the rejected inbound CXF message
     */
    static void prepareEarlyRejection(Message message) {
        if (message == null) {
            return;
        }
        message.setContent(DelegatingInputStream.class, null);
        Object rawResponse = message.get(AbstractHTTPDestination.HTTP_RESPONSE);
        if (rawResponse instanceof HttpServletResponse response && !response.isCommitted()) {
            response.setHeader("Connection", "close");
        }
    }

    private static void wrapMessageInputStream(Message message, InputStream input, int limit) {
        DelegatingInputStream delegating = message.getContent(DelegatingInputStream.class);
        if (delegating != null && input == delegating) {
            InputStream underlying = delegating.getInputStream();
            if (underlying != null) {
                delegating.setInputStream(new BoundedOAuthInputStream(underlying, limit, message));
            }
            return;
        }
        InputStream bounded = new BoundedOAuthInputStream(input, limit, message);
        message.setContent(InputStream.class, bounded);
        if (delegating != null) {
            delegating.setInputStream(bounded);
        }
    }

    private static void replaceMessageInputStream(Message message, InputStream currentInput, InputStream replacement) {
        DelegatingInputStream delegating = message.getContent(DelegatingInputStream.class);
        if (delegating != null) {
            delegating.setInputStream(replacement);
            if (currentInput != delegating) {
                message.setContent(InputStream.class, replacement);
            }
        } else {
            message.setContent(InputStream.class, replacement);
        }
    }

    private static byte[] readAtMost(Message message, InputStream input, int limit) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(limit, 1024));
        byte[] buffer = new byte[1024];
        int total = 0;
        try {
            int read;
            while ((read = input.read(buffer)) != -1) {
                total += read;
                if (total > limit) {
                    throw earlyFault(message, new OAuth1Exception(413, "payload_too_large"));
                }
                out.write(buffer, 0, read);
            }
        } catch (IOException e) {
            throw earlyFault(message, new OAuth1Exception(400, "invalid_request_body"));
        }
        return out.toByteArray();
    }

    private static Map<String, String[]> parseAndMergeFormParameters(
            Message message,
            HttpServletRequest request,
            byte[] bodyBytes,
            int maxFormParameters) {
        Map<String, List<String>> combined = new LinkedHashMap<>();
        Map<String, String[]> existing = request.getParameterMap();
        if (existing != null) {
            for (Map.Entry<String, String[]> entry : existing.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    List<String> values = combined.computeIfAbsent(entry.getKey(), ignored -> new ArrayList<>());
                    Collections.addAll(values, entry.getValue());
                }
            }
        }
        if (bodyBytes.length > 0) {
            Charset charset = resolveRequestCharset(request);
            String body = new String(bodyBytes, charset);
            int paramCount = 0;
            int start = 0;
            int length = body.length();
            while (start <= length) {
                int amp = body.indexOf('&', start);
                int end = amp >= 0 ? amp : length;
                if (end > start) {
                    paramCount++;
                    if (paramCount > maxFormParameters) {
                        throw earlyFault(message, new OAuth1Exception(413, "payload_too_large"));
                    }
                    int eq = body.indexOf('=', start);
                    String rawName;
                    String rawValue;
                    if (eq >= 0 && eq < end) {
                        rawName = body.substring(start, eq);
                        rawValue = body.substring(eq + 1, end);
                    } else {
                        rawName = body.substring(start, end);
                        rawValue = "";
                    }
                    String name = decodeFormToken(message, rawName, charset);
                    String value = decodeFormToken(message, rawValue, charset);
                    combined.computeIfAbsent(name, ignored -> new ArrayList<>()).add(value);
                }
                if (amp < 0) {
                    break;
                }
                start = amp + 1;
            }
        }
        Map<String, String[]> result = new LinkedHashMap<>(combined.size());
        for (Map.Entry<String, List<String>> entry : combined.entrySet()) {
            result.put(entry.getKey(), entry.getValue().toArray(new String[0]));
        }
        return Collections.unmodifiableMap(result);
    }

    private static Charset resolveRequestCharset(HttpServletRequest request) {
        String encoding = request.getCharacterEncoding();
        if (encoding == null || encoding.isBlank()) {
            return StandardCharsets.UTF_8;
        }
        try {
            return Charset.forName(encoding.trim());
        } catch (IllegalArgumentException ignored) {
            return StandardCharsets.UTF_8;
        }
    }

    private static String decodeFormToken(Message message, String raw, Charset charset) {
        try {
            return URLDecoder.decode(raw, charset);
        } catch (IllegalArgumentException invalidEscape) {
            throw earlyFault(message, new OAuth1Exception(400, "invalid_request_body"));
        }
    }

    private static boolean isFormUrlEncodedRequest(Message message, HttpServletRequest request) {
        String contentType = requestContentType(request);
        if (contentType == null) {
            Object msgContentType = message.get(Message.CONTENT_TYPE);
            if (msgContentType instanceof String ct) {
                contentType = ct;
            }
        }
        return OAuthRequestParser.isFormUrlEncoded(contentType);
    }

    // FindSecBugs SERVLET_CONTENT_TYPE: client Content-Type is checked only to bound and preserve
    // application/x-www-form-urlencoded bodies; it is never trusted to bypass auth or echoed back.
    @SuppressFBWarnings(value = "SERVLET_CONTENT_TYPE",
            justification = "client Content-Type is checked only to bound and preserve form-urlencoded bodies; never trusted to bypass auth or echoed")
    private static String requestContentType(HttpServletRequest request) {
        return request == null ? null : request.getContentType();
    }

    private static boolean isAuthorizeWrite(Message message, HttpServletRequest request, String method) {
        return !isReadMethod(method) && isAuthorizePath(message, request);
    }

    private static boolean isReadMethod(String method) {
        return asciiEqualsIgnoreCase(method, "GET") || asciiEqualsIgnoreCase(method, "HEAD");
    }

    private static boolean isAuthorizePath(Message message, HttpServletRequest request) {
        if (request != null && matchesAuthorizeSegment(ContainerRequestPath.of(request))) {
            return true;
        }
        Object pathInfo = message.get(Message.PATH_INFO);
        if (pathInfo instanceof String path && matchesAuthorizeSegment(path)) {
            return true;
        }
        Object requestUri = message.get(Message.REQUEST_URI);
        return requestUri instanceof String uri && matchesAuthorizeSegment(uri);
    }

    private static boolean matchesAuthorizeSegment(String rawPath) {
        if (rawPath == null || rawPath.isEmpty()) {
            return false;
        }
        String path = rawPath;
        int query = path.indexOf('?');
        if (query >= 0) {
            path = path.substring(0, query);
        }
        while (path.endsWith("/") && path.length() > 1) {
            path = path.substring(0, path.length() - 1);
        }
        int extensionStart = path.lastIndexOf('.');
        if (extensionStart >= 0 && MEDIA_TYPE_EXTENSIONS.containsKey(path.substring(extensionStart + 1))) {
            path = path.substring(0, extensionStart);
        }
        return asciiEndsWithIgnoreCase(path, "/authorize");
    }

    private static boolean hasAuthenticatedSession(HttpServletRequest request) {
        if (request == null) {
            return false;
        }
        HttpSession session = request.getSession(false);
        if (session == null) {
            return false;
        }
        Object user = session.getAttribute("user");
        return user instanceof String name ? !name.isBlank() : user != null;
    }

    private static String resolveHttpMethod(Message message, HttpServletRequest request) {
        if (request != null && request.getMethod() != null) {
            return request.getMethod();
        }
        Object method = message.get(Message.HTTP_REQUEST_METHOD);
        return method instanceof String m ? m : "";
    }

    private static long resolveDeclaredContentLength(Message message, HttpServletRequest request) {
        long maxDeclared = -1L;
        if (request != null) {
            maxDeclared = Math.max(maxDeclared, request.getContentLengthLong());
        }
        @SuppressWarnings("unchecked")
        Map<String, List<String>> headers = (Map<String, List<String>>) message.get(Message.PROTOCOL_HEADERS);
        if (headers != null) {
            for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
                if (asciiEqualsIgnoreCase(entry.getKey(), "content-length") && entry.getValue() != null) {
                    for (String value : entry.getValue()) {
                        if (value == null || value.isBlank()) {
                            continue;
                        }
                        try {
                            maxDeclared = Math.max(maxDeclared, Long.parseLong(value.trim()));
                        } catch (NumberFormatException ignored) {
                            // Stream cap below still enforces the byte limit.
                        }
                    }
                }
            }
        }
        return maxDeclared;
    }

    private static boolean asciiEqualsIgnoreCase(String actual, String expected) {
        if (actual == null || actual.length() != expected.length()) {
            return false;
        }
        for (int i = 0; i < actual.length(); i++) {
            if (toAsciiLower(actual.charAt(i)) != toAsciiLower(expected.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static boolean asciiEndsWithIgnoreCase(String value, String suffix) {
        if (value == null || value.length() < suffix.length()) {
            return false;
        }
        int offset = value.length() - suffix.length();
        for (int i = 0; i < suffix.length(); i++) {
            if (toAsciiLower(value.charAt(offset + i)) != toAsciiLower(suffix.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static char toAsciiLower(char c) {
        return c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c;
    }

    private static Fault earlyFault(Message message, OAuth1Exception e) {
        prepareEarlyRejection(message);
        Fault fault = new Fault(e);
        fault.setStatusCode(e.getHttpCode());
        return fault;
    }

    /**
     * Servlet request wrapper exposing merged query and bounded form-body parameters after CXF
     * has opened the raw servlet input stream.
     */
    private static final class BoundedFormParametersRequestWrapper extends HttpServletRequestWrapper {
        private final Map<String, String[]> parameters;

        private BoundedFormParametersRequestWrapper(
                HttpServletRequest request, Map<String, String[]> parameters) {
            super(request);
            this.parameters = parameters;
        }

        @Override
        public String getParameter(String name) {
            String[] values = parameters.get(name);
            return (values != null && values.length > 0) ? values[0] : null;
        }

        @Override
        public String[] getParameterValues(String name) {
            String[] values = parameters.get(name);
            return values == null ? null : values.clone();
        }

        @Override
        public Map<String, String[]> getParameterMap() {
            Map<String, String[]> copy = new LinkedHashMap<>(parameters.size());
            for (Map.Entry<String, String[]> entry : parameters.entrySet()) {
                copy.put(entry.getKey(), entry.getValue().clone());
            }
            return Collections.unmodifiableMap(copy);
        }

        @Override
        public Enumeration<String> getParameterNames() {
            return Collections.enumeration(parameters.keySet());
        }
    }

    /**
     * Strict byte-counting stream wrapper that aborts JAX-RS entity buffering immediately upon
     * reading past {@code maxBytes}.
     */
    private static final class BoundedOAuthInputStream extends FilterInputStream {
        private final int maxBytes;
        private final Message message;
        private int bytesRead;

        private BoundedOAuthInputStream(InputStream in, int maxBytes, Message message) {
            super(in);
            this.maxBytes = maxBytes;
            this.message = message;
        }

        @Override
        public boolean markSupported() {
            return false;
        }

        @Override
        public synchronized void mark(int readlimit) {
            // Mark/reset disabled so downstream callers cannot desync bytesRead.
        }

        @Override
        public synchronized void reset() throws IOException {
            throw new IOException("mark/reset not supported");
        }

        @Override
        public int read() throws IOException {
            int value = super.read();
            if (value != -1) {
                recordBytes(1);
            }
            return value;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            if (len == 0) {
                return 0;
            }
            int remaining = maxBytes - bytesRead;
            if (remaining <= 0) {
                if (super.read() != -1) {
                    prepareEarlyRejection(message);
                    throw new OAuth1Exception(413, "payload_too_large");
                }
                return -1;
            }
            int toRead = (int) Math.min(len, (long) remaining + 1L);
            int n = super.read(b, off, toRead);
            if (n > 0) {
                recordBytes(n);
            }
            return n;
        }

        @Override
        public long skip(long n) throws IOException {
            if (n <= 0) {
                return 0;
            }
            int remaining = maxBytes - bytesRead;
            long toSkip = Math.min(n, (long) remaining + 1L);
            long skipped = super.skip(toSkip);
            if (skipped > 0) {
                recordBytes((int) skipped);
            }
            return skipped;
        }

        private void recordBytes(int count) {
            bytesRead += count;
            if (bytesRead > maxBytes) {
                prepareEarlyRejection(message);
                throw new OAuth1Exception(413, "payload_too_large");
            }
        }
    }
}

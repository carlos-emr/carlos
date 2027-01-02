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
package io.github.carlos_emr.carlos.webserv.oauth.util;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1Exception;
import io.github.carlos_emr.carlos.webserv.rest.RestRequestFilter;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.ByteArrayInputStream;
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
 * Guard the OAuth handshake before any form binding. Check consent sessions before opening the
 * stream, then read at most the configured ceiling plus one byte, even on chunked requests.
 */
public final class OAuthRequestGuardInInterceptor implements RestRequestFilter {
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
        if (maxBodyBytes <= 0) {
            throw new IllegalArgumentException("maxBodyBytes must be positive");
        }
        if (maxFormParameters <= 0) {
            throw new IllegalArgumentException("maxFormParameters must be positive");
        }
        this.maxBodyBytes = maxBodyBytes;
        this.maxFormParameters = maxFormParameters;
    }

    @Override
    public HttpServletRequest filter(HttpServletRequest request, HttpServletResponse response) {
        try {
            if (!isReadMethod(request.getMethod()) && isAuthorizePath(request) && !hasAuthenticatedSession(request)) {
                throw new OAuth1Exception(401, "login_required");
            }
            return boundedRequest(request, maxBodyBytes, maxFormParameters);
        } catch (OAuth1Exception refused) {
            prepareEarlyRejection(response);
            if ("invalid_request".equals(refused.getMessage())) {
                OAuthInterceptor.auditMalformedRequest(request);
            }
            throw refused;
        }
    }

    /** The signed data surface only bounds form bodies here. Its JSON and XML have separate limits. */
    static HttpServletRequest bindBoundedFormParameters(HttpServletRequest request, int byteLimit, int parameterLimit) {
        if (request == null || isReadMethod(request.getMethod())
                || !OAuthRequestParser.isFormUrlEncoded(requestContentType(request))) return request;
        return boundedRequest(request, byteLimit, parameterLimit);
    }

    static void prepareEarlyRejection(HttpServletResponse response) {
        if (response != null && !response.isCommitted()) response.setHeader("Connection", "close");
    }

    private static HttpServletRequest boundedRequest(HttpServletRequest request, int byteLimit, int parameterLimit) {
        if (resolveDeclaredContentLength(request) > byteLimit) throw new OAuth1Exception(413, "payload_too_large");
        byte[] body;
        try {
            // Opening the servlet stream first keeps Tomcat from consuming form bytes during
            // getParameterMap(). That call should expose only the query parameters.
            InputStream input = request.getInputStream();
            body = input == null ? new byte[0] : input.readNBytes(byteLimit + 1);
        } catch (IOException failure) {
            throw new OAuth1Exception(400, "invalid_request_body");
        }
        if (body.length > byteLimit) throw new OAuth1Exception(413, "payload_too_large");
        // Trigger query decoding even on a GET or a request with no form Content-Type.
        if (isReadMethod(request.getMethod()) || !OAuthRequestParser.isFormUrlEncoded(requestContentType(request))) {
            queryParameters(request);
            return new ReplayRequest(request, body);
        }
        var parameters = parseAndMergeFormParameters(request, body, parameterLimit);
        return new BoundedFormParametersRequestWrapper(request, body, parameters);
    }

    private static Map<String, String[]> queryParameters(HttpServletRequest request) {
        try {
            return request.getParameterMap();
        } catch (RuntimeException failure) {
            if (io.github.carlos_emr.carlos.app.MalformedRequestParameters.in(failure) != null) {
                throw new OAuth1Exception(400, "invalid_request");
            }
            throw failure;
        }
    }

    private static Map<String, String[]> parseAndMergeFormParameters(
            HttpServletRequest request,
            byte[] bodyBytes,
            int maxFormParameters) {
        Map<String, List<String>> combined = new LinkedHashMap<>();
        Map<String, String[]> existing = queryParameters(request);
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
                        throw new OAuth1Exception(413, "payload_too_large");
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
                    String name = decodeFormToken(rawName, charset);
                    String value = decodeFormToken(rawValue, charset);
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

    private static String decodeFormToken(String raw, Charset charset) {
        try {
            return URLDecoder.decode(raw, charset);
        } catch (IllegalArgumentException invalidEscape) {
            throw new OAuth1Exception(400, "invalid_request_body");
        }
    }

    // FindSecBugs SERVLET_CONTENT_TYPE: client Content-Type is checked only to bound and preserve
    // application/x-www-form-urlencoded bodies; it is never trusted to bypass auth or echoed back.
    @SuppressFBWarnings(value = "SERVLET_CONTENT_TYPE",
            justification = "client Content-Type is checked only to bound and preserve form-urlencoded bodies; never trusted to bypass auth or echoed")
    private static String requestContentType(HttpServletRequest request) {
        return request == null ? null : request.getContentType();
    }

    private static boolean isReadMethod(String method) {
        return asciiEqualsIgnoreCase(method, "GET") || asciiEqualsIgnoreCase(method, "HEAD");
    }

    private static boolean isAuthorizePath(HttpServletRequest request) {
        return matchesAuthorizeSegment(ContainerRequestPath.of(request))
                || matchesAuthorizeSegment(request.getPathInfo())
                || matchesAuthorizeSegment(request.getRequestURI());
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

    private static long resolveDeclaredContentLength(HttpServletRequest request) {
        long declared = request.getContentLengthLong();
        var headers = request.getHeaders("Content-Length");
        while (headers != null && headers.hasMoreElements()) {
            String value = headers.nextElement();
            if (value == null || value.isBlank()) continue;
            try {
                declared = Math.max(declared, Long.parseLong(value.trim()));
            } catch (NumberFormatException ignored) {
                // The stream limit still applies.
            }
        }
        return declared;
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

    /** Replay the bounded entity once to Jersey, including when it binds @FormParam values. */
    private static class ReplayRequest extends HttpServletRequestWrapper {
        private final ServletInputStream stream;

        ReplayRequest(HttpServletRequest request, byte[] body) {
            super(request);
            var input = new ByteArrayInputStream(body);
            stream = new ServletInputStream() {
                @Override public int read() { return input.read(); }
                @Override public int read(byte[] b, int off, int len) { return input.read(b, off, len); }
                @Override public boolean isFinished() { return input.available() == 0; }
                @Override public boolean isReady() { return true; }
                @Override public void setReadListener(ReadListener listener) {
                    throw new IllegalStateException("Synchronous REST dispatch");
                }
            };
        }

        @Override public ServletInputStream getInputStream() { return stream; }
    }

    /** The form and query are already merged, even through another servlet wrapper. */
    public static boolean hasBoundFormParameters(HttpServletRequest request) {
        return request instanceof BoundedFormParametersRequestWrapper
                || (request instanceof jakarta.servlet.ServletRequestWrapper wrapper
                    && wrapper.isWrapperFor(BoundedFormParametersRequestWrapper.class));
    }

    private static final class BoundedFormParametersRequestWrapper extends ReplayRequest {
        private final Map<String, String[]> parameters;

        private BoundedFormParametersRequestWrapper(
                HttpServletRequest request, byte[] body, Map<String, String[]> parameters) {
            super(request, body);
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
}

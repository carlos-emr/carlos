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

import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import io.github.carlos_emr.carlos.webserv.oauth.OAuth1Exception;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.apache.cxf.interceptor.Fault;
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
import java.util.List;
import java.util.Locale;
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
 *   <li>Wrap streamed/chunked {@code InputStream}s in a strict byte-capped decorator so bodies
 *       without a trustworthy {@code Content-Length} also abort immediately at
 *       {@link #MAX_BODY_BYTES} + 1 bytes with HTTP {@code 413}.</li>
 * </ol>
 *
 * @since 2026-12-06
 */
public final class OAuthRequestGuardInInterceptor extends AbstractPhaseInterceptor<Message> {

    /** Strict upper bound (8 KiB) for OAuth handshake and consent form bodies. */
    public static final int MAX_BODY_BYTES = 8 * 1024;

    private final int maxBodyBytes;

    /**
     * Creates an OAuth request guard using {@link #MAX_BODY_BYTES} (8 KiB).
     */
    public OAuthRequestGuardInInterceptor() {
        this(MAX_BODY_BYTES);
    }

    /**
     * Creates an OAuth request guard with a custom byte ceiling (primarily for unit tests).
     *
     * @param maxBodyBytes int positive maximum request body size in bytes
     */
    OAuthRequestGuardInInterceptor(int maxBodyBytes) {
        super(Phase.RECEIVE);
        if (maxBodyBytes <= 0) {
            throw new IllegalArgumentException("maxBodyBytes must be positive");
        }
        this.maxBodyBytes = maxBodyBytes;
        addBefore(JAXRSInInterceptor.class.getName());
    }

    /**
     * Enforces authenticated-session presence on {@code POST /ws/oauth/authorize} and strict
     * request-body bounds (fixed-length and streamed) on all {@code /ws/oauth/*} routes.
     *
     * @param message Message the incoming CXF JAX-RS message
     * @throws Fault wrapping {@link OAuth1Exception} with HTTP 401 or 413
     */
    @Override
    public void handleMessage(Message message) throws Fault {
        if (MessageUtils.isRequestor(message)) {
            return;
        }
        HttpServletRequest request = (HttpServletRequest) message.get(AbstractHTTPDestination.HTTP_REQUEST);
        String method = resolveHttpMethod(message, request);

        if (isAuthorizeWrite(message, request, method) && !hasAuthenticatedSession(request)) {
            throw toFault(new OAuth1Exception(401, "login_required"));
        }

        long declaredLength = resolveDeclaredContentLength(message, request);
        if (declaredLength > maxBodyBytes) {
            throw toFault(new OAuth1Exception(413, "payload_too_large"));
        }

        InputStream input = message.getContent(InputStream.class);
        if (input == null) {
            return;
        }

        if (declaredLength < 0 && request != null
                && !isReadMethod(method)
                && !isAuthorizePath(message, request)
                && OAuthRequestParser.isFormUrlEncoded(request.getContentType())) {
            // Chunked form posts to /initiate or /token: bound the stream right here before
            // OAuth1ParamParser touches HttpServletRequest.getParameterMap().
            byte[] bounded = readAtMost(input, maxBodyBytes);
            message.setContent(InputStream.class, new ByteArrayInputStream(bounded));
            return;
        }

        message.setContent(InputStream.class, new BoundedOAuthInputStream(input, maxBodyBytes));
    }

    private static byte[] readAtMost(InputStream input, int limit) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(limit, 1024));
        byte[] buffer = new byte[1024];
        int total = 0;
        try {
            int read;
            while ((read = input.read(buffer)) != -1) {
                total += read;
                if (total > limit) {
                    throw toFault(new OAuth1Exception(413, "payload_too_large"));
                }
                out.write(buffer, 0, read);
            }
        } catch (IOException e) {
            throw toFault(new OAuth1Exception(400, "invalid_request_body"));
        }
        return out.toByteArray();
    }

    private static boolean isAuthorizeWrite(Message message, HttpServletRequest request, String method) {
        return !isReadMethod(method) && isAuthorizePath(message, request);
    }

    private static boolean isReadMethod(String method) {
        return "GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method);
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
        String lower = path.toLowerCase(Locale.ROOT);
        return lower.equals("/authorize") || lower.endsWith("/authorize");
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
                if ("content-length".equalsIgnoreCase(entry.getKey()) && entry.getValue() != null) {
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

    private static Fault toFault(OAuth1Exception e) {
        Fault fault = new Fault(e);
        fault.setStatusCode(e.getHttpCode());
        return fault;
    }

    /**
     * Strict byte-counting stream wrapper that aborts JAX-RS entity buffering immediately upon
     * reading past {@code maxBytes}.
     */
    private static final class BoundedOAuthInputStream extends FilterInputStream {
        private final int maxBytes;
        private int bytesRead;

        private BoundedOAuthInputStream(InputStream in, int maxBytes) {
            super(in);
            this.maxBytes = maxBytes;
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
                    throw new OAuth1Exception(413, "payload_too_large");
                }
                return -1;
            }
            int toRead = Math.min(len, remaining + 1);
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
            long toSkip = Math.min(n, remaining + 1L);
            long skipped = super.skip(toSkip);
            if (skipped > 0) {
                recordBytes((int) skipped);
            }
            return skipped;
        }

        private void recordBytes(int count) {
            bytesRead += count;
            if (bytesRead > maxBytes) {
                throw new OAuth1Exception(413, "payload_too_large");
            }
        }
    }
}

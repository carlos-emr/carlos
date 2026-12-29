/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.filter;

import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.hc.core5.http.NameValuePair;
import org.apache.hc.core5.net.WWWFormCodec;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Early zero-SQL protocol boundary filter mapped in {@code web.xml} <em>after</em>
 * {@code RootEntryRedirectFilter} and <em>before</em> {@code CSRFGuard} ({@code REQUEST}
 * dispatcher only).
 *
 * <p>Protects all {@code /oneId/*} routes with four mandatory invariants (§7.1):</p>
 * <ol>
 *   <li>Strips/blocks legacy CARLOS authentication and locale query/form parameters
 *       ({@code token}, {@code request_token}, {@code oauth_token}, {@code forcedpasswordchange},
 *       {@code nameId}, {@code request_locale}, plus legacy MFA {@code code} on non-callback
 *       {@code /oneId/*} routes) before {@code CSRFGuard} or {@code SecurityTokenManager} in
 *       {@code LoginFilter} inspects the request. Path matching canonicalizes percent-encoded and
 *       servlet-decoded paths so encoded paths such as {@code /%6fneId/callback} cannot bypass.</li>
 *   <li>Captures the bounded raw {@code application/x-www-form-urlencoded} POST body on
 *       {@code POST /oneId/callback} before any downstream filter or servlet container triggers
 *       parameter parsing, storing it in {@link OneIdAuthorizationFlowService#ATTR_CAPTURED_FORM_POST_BODY}
 *       with a replayable stream wrapper.</li>
 *   <li>Wraps {@code POST /oneId/callback}, {@code POST /oneId/backchannelLogout}, and
 *       {@code GET /oneId/logoutReturn} in {@link SessionCreationForbiddenRequestWrapper} so
 *       neither {@code CarlosCsrfGuardFilter}, {@code LogoutBroadcastFilter}, {@code LoginFilter},
 *       nor a page handler can create a session or emit {@code Set-Cookie: JSESSIONID=...}.</li>
 *   <li>Refuses a body that is no form on {@code POST /oneId/callback} and
 *       {@code POST /oneId/backchannelLogout}, and a logout notice over 32 KiB. Anyone can call these
 *       two routes, and the filters and the page servlet behind this one would read up to 50 MB first.</li>
 * </ol>
 *
 * <p>This filter executes strictly zero SQL queries and performs no Spring lookups.</p>
 *
 * @since 2026-12-05
 */
public class OneIdProtocolBoundaryFilter implements Filter {

    /** Request attribute marker recorded when the boundary filter handled a {@code /oneId/*} route. */
    public static final String BOUNDARY_APPLIED_ATTR = OneIdProtocolBoundaryFilter.class.getName() + ".applied";

    /** Legacy parameters stripped unconditionally on every {@code /oneId/*} route. */
    private static final Set<String> ALWAYS_STRIPPED_PARAMS = Set.of(
            "token",
            "request_token",
            "oauth_token",
            "forcedpasswordchange",
            "nameid",
            "request_locale");

    /** Legacy MFA parameter stripped on non-callback {@code /oneId/*} routes (valid OIDC code only on callback). */
    private static final String LEGACY_MFA_CODE_PARAM = "code";

    /** Request attribute holding the bounded raw form body captured on {@code POST /oneId/backchannelLogout}. */
    public static final String ATTR_CAPTURED_BACKCHANNEL_LOGOUT_BODY = "oneid.capturedBackchannelLogoutBody";

    /** Maximum permitted raw body size for {@code POST /oneId/backchannelLogout} (32 KiB, matching nginx). */
    public static final int MAX_BACKCHANNEL_LOGOUT_BYTES = 32 * 1024;

    /** Maximum bytes buffered for raw {@code form_post} capture (+1 sentinel byte to detect overflow). */
    private static final int MAX_CAPTURE_BYTES = OneIdAuthorizationFlowService.MAX_CALLBACK_BYTES + 1;

    @Override
    public void init(FilterConfig filterConfig) throws ServletException {
        // Zero-SQL stateless filter; no initialization required.
    }

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (!(request instanceof HttpServletRequest httpReq) || !(response instanceof HttpServletResponse httpResp)) {
            chain.doFilter(request, response);
            return;
        }

        String normalizedPath = normalizeRelativePath(httpReq);
        if (!isOneIdProtocolPath(normalizedPath)) {
            chain.doFilter(request, response);
            return;
        }

        httpReq.setAttribute(BOUNDARY_APPLIED_ATTR, Boolean.TRUE);
        httpResp.setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
        httpResp.setHeader("Pragma", "no-cache");
        httpResp.setHeader("Referrer-Policy", "no-referrer");

        boolean isCallbackPath = "/oneid/callback".equals(normalizedPath);
        boolean isBackchannelLogoutPath = "/oneid/backchannellogout".equals(normalizedPath);
        boolean isLogoutReturnPath = "/oneid/logoutreturn".equals(normalizedPath);

        HttpServletRequest current = httpReq;
        String method = httpReq.getMethod();
        String contentType = httpReq.getContentType();

        // Reject multipart bodies on every /oneId/* route before a later filter or the page servlet
        // triggers container multipart parsing; backchannelLogout answers 400 per OpenID Connect
        // Back-Channel Logout 1.0 section 2.8.
        if (isMultipartContentType(contentType)) {
            if (isBackchannelLogoutPath) {
                refuseLogoutNotice(httpResp);
            } else {
                httpResp.sendError(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE);
            }
            return;
        }

        if ("POST".equalsIgnoreCase(method) && (isCallbackPath || isBackchannelLogoutPath)
                && hasBodyThatIsNoForm(httpReq)) {
            if (isBackchannelLogoutPath) {
                refuseLogoutNotice(httpResp);
            } else {
                httpResp.setStatus(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE);
            }
            return;
        }

        // Capture raw bounded form_post body BEFORE any filter/servlet reads parameters.
        if (isCallbackPath && "POST".equalsIgnoreCase(method) && isFormUrlEncoded(contentType)) {
            byte[] captured = readBoundedBytes(httpReq.getInputStream(), MAX_CAPTURE_BYTES);
            if (captured.length > OneIdAuthorizationFlowService.MAX_CALLBACK_BYTES) {
                httpResp.sendError(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
                return;
            }
            if (captured.length > 0) {
                httpReq.setAttribute(OneIdAuthorizationFlowService.ATTR_CAPTURED_FORM_POST_BODY, captured);
                current = new CachedBodyHttpServletRequestWrapper(current, captured);
            }
        }
        if (isBackchannelLogoutPath && "POST".equalsIgnoreCase(method) && isFormUrlEncoded(contentType)) {
            byte[] notice = readBoundedBytes(httpReq.getInputStream(), MAX_BACKCHANNEL_LOGOUT_BYTES + 1);
            if (notice.length > MAX_BACKCHANNEL_LOGOUT_BYTES) {
                refuseLogoutNotice(httpResp);
                return;
            }
            httpReq.setAttribute(ATTR_CAPTURED_BACKCHANNEL_LOGOUT_BODY, notice);
            current = new FormBodyRequestWrapper(current, notice);
        }

        current = new StrippedLegacyParamsRequestWrapper(current, !isCallbackPath);

        boolean forbidSessionCreation =
                (isCallbackPath && "POST".equalsIgnoreCase(method))
                        || (isBackchannelLogoutPath && "POST".equalsIgnoreCase(method))
                        || (isLogoutReturnPath && ("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method)));

        if (forbidSessionCreation) {
            current = new SessionCreationForbiddenRequestWrapper(current);
        }

        chain.doFilter(current, httpResp);
    }

    @Override
    public void destroy() {
        // Nothing to release.
    }

    /**
     * Normalizes the servlet-relative path to lowercase with Tomcat matrix parameters stripped,
     * repeated slashes collapsed, and percent-encoded path bytes decoded consistently with servlet
     * container routing (so encoded paths such as {@code /%6fneId/callback} cannot bypass).
     *
     * @param request HttpServletRequest incoming servlet request
     * @return String normalized lowercase path starting with {@code /}
     */
    static String normalizeRelativePath(HttpServletRequest request) {
        // Check container-decoded servletPath + pathInfo first when available.
        String servletPath = request.getServletPath();
        String pathInfo = request.getPathInfo();
        if (servletPath != null && !servletPath.isEmpty()) {
            String combined = pathInfo != null ? servletPath + pathInfo : servletPath;
            String normalizedServlet = canonicalizePath(combined);
            if (isOneIdProtocolPath(normalizedServlet)) {
                return normalizedServlet;
            }
        }

        String uri = request.getRequestURI();
        if (uri == null || uri.isEmpty()) {
            return "/";
        }
        String contextPath = request.getContextPath();
        String rel = (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath))
                ? uri.substring(contextPath.length())
                : uri;
        return canonicalizePath(rel);
    }

    private static String canonicalizePath(String rawPath) {
        if (rawPath == null || rawPath.isEmpty()) {
            return "/";
        }
        // Strip Tomcat matrix parameters (;jsessionid=...) from every segment and percent-decode.
        StringBuilder cleaned = new StringBuilder(rawPath.length());
        String[] segments = rawPath.split("/", -1);
        for (int i = 0; i < segments.length; i++) {
            String seg = segments[i];
            int semi = seg.indexOf(';');
            if (semi >= 0) {
                seg = seg.substring(0, semi);
            }
            seg = decodePercentSegment(seg);
            // Strip any matrix parameter exposed after decoding (e.g. %3bjsessionid=...).
            int decodedSemi = seg.indexOf(';');
            if (decodedSemi >= 0) {
                seg = seg.substring(0, decodedSemi);
            }
            if (seg.isEmpty()) {
                continue;
            }
            cleaned.append('/').append(seg);
        }
        if (cleaned.length() == 0) {
            return "/";
        }
        return cleaned.toString().toLowerCase(Locale.ROOT);
    }

    private static String decodePercentSegment(String segment) {
        if (segment.indexOf('%') < 0) {
            return segment;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(segment.length());
        for (int i = 0; i < segment.length(); i++) {
            char c = segment.charAt(i);
            if (c == '%' && i + 2 < segment.length()) {
                int hi = Character.digit(segment.charAt(i + 1), 16);
                int lo = Character.digit(segment.charAt(i + 2), 16);
                if (hi >= 0 && lo >= 0) {
                    out.write((hi << 4) | lo);
                    i += 2;
                    continue;
                }
            }
            byte[] utf8 = String.valueOf(c).getBytes(StandardCharsets.UTF_8);
            out.write(utf8, 0, utf8.length);
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    /** Whether the request brings a body of another type than a url-encoded form. */
    private static boolean hasBodyThatIsNoForm(HttpServletRequest request) {
        String contentType = request.getContentType();
        return contentType == null ? request.getContentLengthLong() > 0 : !isFormUrlEncoded(contentType);
    }

    /** Answers 400, which Back-Channel Logout 1.0 (2.8) requires for every invalid logout request. */
    private static void refuseLogoutNotice(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.getOutputStream().write("{\"error\":\"invalid_request\"}".getBytes(StandardCharsets.UTF_8));
    }

    private static boolean isMultipartContentType(String contentType) {
        return contentType != null && contentType.trim().toLowerCase(Locale.ROOT).startsWith("multipart/");
    }

    private static boolean isFormUrlEncoded(String contentType) {
        if (contentType == null) {
            return false;
        }
        int parameters = contentType.indexOf(';');
        String type = parameters < 0 ? contentType : contentType.substring(0, parameters);
        return type.trim().toLowerCase(Locale.ROOT).equals("application/x-www-form-urlencoded");
    }

    private static byte[] readBoundedBytes(InputStream in, int maxBytes) throws IOException {
        if (in == null) {
            return new byte[0];
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[1024];
        int total = 0;
        int n;
        while ((n = in.read(buf, 0, Math.min(buf.length, maxBytes - total))) != -1) {
            out.write(buf, 0, n);
            total += n;
            if (total >= maxBytes) {
                break;
            }
        }
        return out.toByteArray();
    }

    private static boolean isOneIdProtocolPath(String normalizedLowerPath) {
        return "/oneid".equals(normalizedLowerPath) || normalizedLowerPath.startsWith("/oneid/");
    }

    private static boolean isBlockedParameter(String name, boolean stripLegacyCode) {
        if (name == null) {
            return false;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        if (ALWAYS_STRIPPED_PARAMS.contains(lower)) {
            return true;
        }
        return stripLegacyCode && LEGACY_MFA_CODE_PARAM.equals(lower);
    }

    /**
     * Replayable request body wrapper exposing captured raw bytes on {@code POST /oneId/callback}.
     */
    static final class CachedBodyHttpServletRequestWrapper extends HttpServletRequestWrapper {

        private final byte[] body;

        CachedBodyHttpServletRequestWrapper(HttpServletRequest request, byte[] body) {
            super(request);
            this.body = body;
        }

        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream bais = new ByteArrayInputStream(body);
            return new ServletInputStream() {
                @Override
                public boolean isFinished() {
                    return bais.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener readListener) {
                    // Synchronous buffered stream.
                }

                @Override
                public int read() {
                    return bais.read();
                }
            };
        }

        @Override
        public BufferedReader getReader() {
            return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
        }
    }

    /**
     * A captured form with its parameters. The servlet container parses no form whose stream was read
     * already, so this wrapper adds the fields of the body to the parameters of the address.
     */
    private static final class FormBodyRequestWrapper extends HttpServletRequestWrapper {

        private final Map<String, String[]> parameters;

        FormBodyRequestWrapper(HttpServletRequest request, byte[] body) {
            super(new CachedBodyHttpServletRequestWrapper(request, body));
            Map<String, String[]> all = new LinkedHashMap<>(request.getParameterMap());
            for (NameValuePair field : WWWFormCodec.parse(
                    new String(body, StandardCharsets.UTF_8), StandardCharsets.UTF_8)) {
                String[] value = {field.getValue() == null ? "" : field.getValue()};
                all.merge(field.getName(), value, FormBodyRequestWrapper::append);
            }
            this.parameters = Collections.unmodifiableMap(all);
        }

        private static String[] append(String[] earlier, String[] added) {
            String[] joined = Arrays.copyOf(earlier, earlier.length + added.length);
            System.arraycopy(added, 0, joined, earlier.length, added.length);
            return joined;
        }

        @Override
        public String getParameter(String name) {
            String[] values = parameters.get(name);
            return values == null ? null : values[0];
        }

        @Override
        public String[] getParameterValues(String name) {
            String[] values = parameters.get(name);
            return values == null ? null : values.clone();
        }

        @Override
        public Map<String, String[]> getParameterMap() {
            return parameters;
        }

        @Override
        public Enumeration<String> getParameterNames() {
            return Collections.enumeration(parameters.keySet());
        }
    }

    /**
     * Request wrapper hiding blocked legacy CARLOS parameters without triggering POST body parsing
     * prematurely (which would break {@code form_post} raw-body validation on {@code /oneId/callback}).
     */
    static final class StrippedLegacyParamsRequestWrapper extends HttpServletRequestWrapper {

        private final boolean stripLegacyCode;

        StrippedLegacyParamsRequestWrapper(HttpServletRequest request, boolean stripLegacyCode) {
            super(request);
            this.stripLegacyCode = stripLegacyCode;
        }

        @Override
        public String getParameter(String name) {
            if (isBlockedParameter(name, stripLegacyCode)) {
                return null;
            }
            return super.getParameter(name);
        }

        @Override
        public String[] getParameterValues(String name) {
            if (isBlockedParameter(name, stripLegacyCode)) {
                return null;
            }
            return super.getParameterValues(name);
        }

        @Override
        public Map<String, String[]> getParameterMap() {
            Map<String, String[]> original = super.getParameterMap();
            if (original == null || original.isEmpty()) {
                return Collections.emptyMap();
            }
            Map<String, String[]> filtered = new LinkedHashMap<>();
            for (Map.Entry<String, String[]> entry : original.entrySet()) {
                if (!isBlockedParameter(entry.getKey(), stripLegacyCode)) {
                    filtered.put(entry.getKey(), entry.getValue());
                }
            }
            return Collections.unmodifiableMap(filtered);
        }

        @Override
        public Enumeration<String> getParameterNames() {
            return Collections.enumeration(getParameterMap().keySet());
        }
    }
}

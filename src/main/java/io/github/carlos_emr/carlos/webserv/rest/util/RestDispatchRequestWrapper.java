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
package io.github.carlos_emr.carlos.webserv.rest.util;

import io.github.carlos_emr.carlos.webserv.oauth.util.OAuthRequestGuardInInterceptor;
import io.github.carlos_emr.carlos.utility.AsciiStrings;
import jakarta.servlet.http.HttpServletMapping;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.MappingMatch;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.util.ServletRequestPathUtils;

/**
 * Normalizes incoming servlet requests for Spring WebMVC dispatch while preserving the exact
 * external REST wire contract of CARLOS:
 *
 * <ul>
 *   <li>Strips a case-sensitive terminal {@code .json} or {@code .xml} extension (unless matrix
 *       parameters {@code ;} are present or the dot begins a path segment) and sets {@code Accept}.</li>
 *   <li>Removes {@code Content-Type} strictly on {@code GET} requests (never {@code HEAD}/{@code PUT})
 *       so inherited {@code consumes} rules do not reject {@code GET} calls carrying a content type.</li>
 *   <li>Normalizes a single trailing {@code /} on non-root paths to preserve JAX-RS route parity.</li>
 *   <li>Isolates {@link ServletRequestPathUtils#PATH_ATTRIBUTE} so Spring 7's {@code PathPatternParser}
 *       always parses the rewritten path cleanly without mutating the unwrapped request bound to
 *       {@link RestRequestContext}.</li>
 *   <li>Synthesizes a {@link MappingMatch#PATH} {@link HttpServletMapping} when a non-container
 *       request sets {@code servletPath} without populating {@code HttpServletMapping}, ensuring
 *       {@code ServletRequestPathUtils} strips the servlet mount prefix identically to Tomcat.</li>
 * </ul>
 *
 * @since 2026-12-27
 */
public final class RestDispatchRequestWrapper extends HttpServletRequestWrapper {

    private final boolean stripContentType;
    private final String overrideAccept;
    private final String rewrittenPathInfo;
    private final String rewrittenRequestUri;
    private final boolean hasExplicitPathInfo;
    private Object cachedRequestPath;
    private Map<String, String[]> fallbackParams;
    private byte[] cachedBodyBytes;
    private static final int MAX_FORM_BYTES = 64 * 1024;
    private static final int MAX_PARAMETERS = 256;

    /** Check both container-parsed POSTs and raw forms before any MVC argument resolver runs. */
    public void validateForm() throws IOException {
        if (!isFormUrlEncoded(getContentType())) return;
        if (getContentLengthLong() > MAX_FORM_BYTES) throw new FormLimitExceeded();
        // Read before the container can consume the POST for getParameterMap.
        if (cachedBodyBytes == null) {
            cachedBodyBytes = super.getInputStream().readNBytes(MAX_FORM_BYTES + 1);
            if (cachedBodyBytes.length > MAX_FORM_BYTES) throw new FormLimitExceeded();
        }
        int remaining = MAX_PARAMETERS;
        for (String[] values : getParameterMap().values()) {
            remaining -= values.length;
            if (remaining < 0) throw new FormLimitExceeded();
        }
    }

    public static final class FormLimitExceeded extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    private RestDispatchRequestWrapper(HttpServletRequest request,
                                       boolean stripContentType,
                                       String overrideAccept,
                                       boolean hasExplicitPathInfo,
                                       String rewrittenPathInfo,
                                       String rewrittenRequestUri) {
        super(request);
        this.stripContentType = stripContentType;
        this.overrideAccept = overrideAccept;
        this.hasExplicitPathInfo = hasExplicitPathInfo;
        this.rewrittenPathInfo = rewrittenPathInfo;
        this.rewrittenRequestUri = rewrittenRequestUri;
    }

    /**
     * Wraps a post-filter request for Spring WebMVC dispatch.
     *
     * @param request HttpServletRequest the post-filter servlet request
     * @param mediaTypes Map of case-sensitive terminal suffix names to media types
     * @return RestDispatchRequestWrapper the normalized request wrapper
     */
    public static RestDispatchRequestWrapper wrap(HttpServletRequest request, Map<String, MediaType> mediaTypes) {
        boolean stripContentType = "GET".equals(request.getMethod());
        String uri = request.getRequestURI();
        String path = request.getPathInfo();
        boolean hasExplicitPathInfo = path != null;
        if (!hasExplicitPathInfo) path = uri;
        String overrideAccept = null;

        // Match only literal suffixes in the raw URI. The container has already decoded
        // pathInfo, where an escaped part of a resource name can look like an extension.
        if (uri != null && uri.indexOf(';') < 0) {
            int dot = uri.lastIndexOf('.');
            if (dot > uri.lastIndexOf('/') + 1) {
                MediaType media = mediaTypes.get(uri.substring(dot + 1));
                if (media != null) {
                    String suffix = uri.substring(dot);
                    uri = uri.substring(0, dot);
                    if (path.endsWith(suffix)) {
                        path = path.substring(0, path.length() - suffix.length());
                    }
                    overrideAccept = media.toString();
                }
            }
        }

        // 2. Single trailing-slash normalization on non-root paths (JAX-RS parity).
        if (path != null && path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
            if (uri != null && uri.length() > 1 && uri.endsWith("/")) {
                uri = uri.substring(0, uri.length() - 1);
            }
        }

        return new RestDispatchRequestWrapper(
                request,
                stripContentType,
                overrideAccept,
                hasExplicitPathInfo,
                hasExplicitPathInfo ? path : null,
                uri);
    }

    @Override
    public String getPathInfo() {
        return hasExplicitPathInfo ? rewrittenPathInfo : super.getPathInfo();
    }

    @Override
    public String getRequestURI() {
        return rewrittenRequestUri != null ? rewrittenRequestUri : super.getRequestURI();
    }

    @Override
    public HttpServletMapping getHttpServletMapping() {
        HttpServletMapping existing = super.getHttpServletMapping();
        if (existing != null && existing.getMappingMatch() != null) {
            return existing;
        }
        String servletPath = getServletPath();
        if (servletPath != null && !servletPath.isEmpty()) {
            String pathInfo = getPathInfo();
            String matchValue = pathInfo == null ? "" : (pathInfo.startsWith("/") ? pathInfo.substring(1) : pathInfo);
            String pattern = servletPath.endsWith("/") ? servletPath + "*" : servletPath + "/*";
            return new HttpServletMapping() {
                @Override public String getMatchValue() { return matchValue; }
                @Override public String getPattern() { return pattern; }
                @Override public String getServletName() { return "rest"; }
                @Override public MappingMatch getMappingMatch() { return MappingMatch.PATH; }
            };
        }
        return existing;
    }

    @Override
    public String getContentType() {
        return stripContentType ? null : super.getContentType();
    }

    @Override
    public String getHeader(String name) {
        if (stripContentType && AsciiStrings.equalsIgnoreCase(HttpHeaders.CONTENT_TYPE, name)) {
            return null;
        }
        if (overrideAccept != null && AsciiStrings.equalsIgnoreCase(HttpHeaders.ACCEPT, name)) {
            return overrideAccept;
        }
        return super.getHeader(name);
    }

    @Override
    public Enumeration<String> getHeaders(String name) {
        if (stripContentType && AsciiStrings.equalsIgnoreCase(HttpHeaders.CONTENT_TYPE, name)) {
            return Collections.emptyEnumeration();
        }
        if (overrideAccept != null && AsciiStrings.equalsIgnoreCase(HttpHeaders.ACCEPT, name)) {
            return Collections.enumeration(List.of(overrideAccept));
        }
        return super.getHeaders(name);
    }

    @Override
    public Enumeration<String> getHeaderNames() {
        var names = new LinkedHashSet<String>();
        Enumeration<String> raw = super.getHeaderNames();
        if (raw != null) {
            while (raw.hasMoreElements()) {
                String name = raw.nextElement();
                if (stripContentType && AsciiStrings.equalsIgnoreCase(HttpHeaders.CONTENT_TYPE, name)) {
                    continue;
                }
                names.add(name);
            }
        }
        if (overrideAccept != null) {
            boolean hasAccept = names.stream().anyMatch(n -> AsciiStrings.equalsIgnoreCase(HttpHeaders.ACCEPT, n));
            if (!hasAccept) {
                names.add(HttpHeaders.ACCEPT);
            }
        }
        return Collections.enumeration(names);
    }

    @Override
    public Object getAttribute(String name) {
        if (ServletRequestPathUtils.PATH_ATTRIBUTE.equals(name)) {
            return cachedRequestPath;
        }
        return super.getAttribute(name);
    }

    @Override
    public void setAttribute(String name, Object value) {
        if (ServletRequestPathUtils.PATH_ATTRIBUTE.equals(name)) {
            cachedRequestPath = value;
            return;
        }
        super.setAttribute(name, value);
    }

    @Override
    public void removeAttribute(String name) {
        if (ServletRequestPathUtils.PATH_ATTRIBUTE.equals(name)) {
            cachedRequestPath = null;
            return;
        }
        super.removeAttribute(name);
    }

    @Override
    public String getParameter(String name) {
        String value = super.getParameter(name);
        if (value != null) {
            return value;
        }
        String[] values = fallbackParameters().get(name);
        return values != null && values.length > 0 ? values[0] : null;
    }

    @Override
    public String[] getParameterValues(String name) {
        return getParameterMap().get(name);
    }

    @Override
    public Map<String, String[]> getParameterMap() {
        Map<String, String[]> base = super.getParameterMap();
        Map<String, String[]> fallback = fallbackParameters();
        if (fallback.isEmpty()) {
            return base == null ? Map.of() : base;
        }
        if (base == null || base.isEmpty()) {
            return fallback;
        }
        Map<String, String[]> merged = new LinkedHashMap<>(base);
        // After the bounded body read the container only supplies the query parameters.
        // Preserve servlet ordering for names present in both sources.
        fallback.forEach((key, values) -> merged.merge(key, values, (query, form) -> {
            String[] both = java.util.Arrays.copyOf(query, query.length + form.length);
            System.arraycopy(form, 0, both, query.length, form.length);
            return both;
        }));
        return Collections.unmodifiableMap(merged);
    }

    @Override
    public Enumeration<String> getParameterNames() {
        return Collections.enumeration(getParameterMap().keySet());
    }

    /**
     * Lazily parses raw query strings and unread {@code application/x-www-form-urlencoded} POST
     * bodies when the underlying {@link HttpServletRequest} did not populate {@code getParameterMap()}
     * (for example {@code MockHttpServletRequest} populated via {@code setQueryString} or {@code setContent}).
     */
    private Map<String, String[]> fallbackParameters() {
        // The OAuth guard replays the bytes for downstream readers after binding the form once.
        if (OAuthRequestGuardInInterceptor.hasBoundFormParameters(this)) return Map.of();
        if (fallbackParams != null) {
            return fallbackParams;
        }
        Map<String, List<String>> acc = new LinkedHashMap<>();
        Map<String, String[]> existing = super.getParameterMap();
        String query = getQueryString();
        if ((existing == null || existing.isEmpty()) && query != null && !query.isEmpty()) {
            decodeQuery(query)
                    .forEach((k, vals) -> acc.computeIfAbsent(k, _ -> new ArrayList<>()).addAll(vals));
        }
        String contentType = getContentType();
        String method = getMethod();
        if (isFormUrlEncoded(contentType)
                && (AsciiStrings.equalsIgnoreCase("POST", method)
                || AsciiStrings.equalsIgnoreCase("PUT", method)
                || AsciiStrings.equalsIgnoreCase("PATCH", method)
                || AsciiStrings.equalsIgnoreCase("DELETE", method))) {
            try {
                byte[] bodyBytes = cachedBodyBytes == null
                        ? super.getInputStream().readNBytes(MAX_FORM_BYTES + 1) : cachedBodyBytes;
                if (bodyBytes.length > MAX_FORM_BYTES) throw new FormLimitExceeded();
                if (bodyBytes.length > 0) {
                    cachedBodyBytes = bodyBytes;
                    String formText = new String(bodyBytes, StandardCharsets.UTF_8);
                    decodeQuery(formText, MAX_PARAMETERS)
                            .forEach((k, vals) -> acc.computeIfAbsent(k, _ -> new ArrayList<>()).addAll(vals));
                }
            } catch (IOException | IllegalStateException ignored) {
                // Stream already consumed or unreadable; fall back to existing servlet parameters.
            }
        }
        if (acc.isEmpty()) {
            fallbackParams = Map.of();
        } else {
            Map<String, String[]> result = new LinkedHashMap<>();
            acc.forEach((k, v) -> result.put(k, v.toArray(String[]::new)));
            fallbackParams = Collections.unmodifiableMap(result);
        }
        return fallbackParams;
    }

    /**
     * Checks whether a {@code Content-Type} header begins with {@code application/x-www-form-urlencoded}
     * using strict ASCII case-folding (rejecting non-ASCII Unicode lookalikes).
     *
     * @param contentType String the raw content type header value
     * @return boolean true if the header starts with {@code application/x-www-form-urlencoded}
     */
    public static boolean isFormUrlEncoded(String contentType) {
        String prefix = MediaType.APPLICATION_FORM_URLENCODED_VALUE;
        return contentType != null && contentType.length() >= prefix.length()
                && AsciiStrings.equalsIgnoreCase(prefix, contentType.substring(0, prefix.length()));
    }

    /**
     * Decodes a raw HTTP query string using {@code application/x-www-form-urlencoded} UTF-8 rules
     * ({@code +} as space, {@code %XX} percent-decoding; invalid escape sequences are preserved
     * literally rather than failing).
     *
     * @param query String the raw query string (without leading {@code ?})
     * @return MultiValueMap ordered decoded parameter values
     */
    public static org.springframework.util.MultiValueMap<String, String> decodeQuery(String query) {
        return decodeQuery(query, Integer.MAX_VALUE);
    }

    private static org.springframework.util.MultiValueMap<String, String> decodeQuery(String query, int limit) {
        org.springframework.util.MultiValueMap<String, String> params =
                new org.springframework.util.LinkedMultiValueMap<>();
        if (query == null || query.isEmpty()) {
            return params;
        }
        int start = 0;
        int remaining = limit;
        int len = query.length();
        while (start <= len) {
            int amp = query.indexOf('&', start);
            int end = amp < 0 ? len : amp;
            if (end > start) {
                if (--remaining < 0) throw new FormLimitExceeded();
                int eq = query.indexOf('=', start, end);
                if (eq >= 0 && eq < end) {
                    String key = decodeComponent(query.substring(start, eq));
                    String val = decodeComponent(query.substring(eq + 1, end));
                    params.add(key, val);
                } else {
                    params.add(decodeComponent(query.substring(start, end)), "");
                }
            }
            if (amp < 0) {
                break;
            }
            start = amp + 1;
        }
        return params;
    }

    private static String decodeComponent(String raw) {
        if (raw.indexOf('%') < 0 && raw.indexOf('+') < 0) {
            return raw;
        }
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '+') {
                out.write(' ');
            } else if (c == '%' && i + 2 < raw.length()) {
                int hi = Character.digit(raw.charAt(i + 1), 16);
                int lo = Character.digit(raw.charAt(i + 2), 16);
                if (hi >= 0 && lo >= 0) {
                    out.write((hi << 4) | lo);
                    i += 2;
                } else {
                    out.write('%');
                }
            } else if (c < 0x80) {
                out.write(c);
            } else {
                byte[] utf8 = String.valueOf(c).getBytes(StandardCharsets.UTF_8);
                out.write(utf8, 0, utf8.length);
            }
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    @Override
    public jakarta.servlet.ServletInputStream getInputStream() throws IOException {
        if (cachedBodyBytes == null) {
            return super.getInputStream();
        }
        final var delegate = new java.io.ByteArrayInputStream(cachedBodyBytes);
        return new jakarta.servlet.ServletInputStream() {
            @Override public boolean isFinished() { return delegate.available() == 0; }
            @Override public boolean isReady() { return true; }
            @Override public void setReadListener(jakarta.servlet.ReadListener readListener) { }
            @Override public int read() { return delegate.read(); }
            @Override public int read(byte[] b, int off, int len) { return delegate.read(b, off, len); }
        };
    }

    @Override
    public java.io.BufferedReader getReader() throws IOException {
        if (cachedBodyBytes == null) {
            return super.getReader();
        }
        return new java.io.BufferedReader(new java.io.InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
    }
}

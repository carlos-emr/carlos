/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.utility;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.util.Arrays;
import java.util.Locale;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.FilterConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Servlet filter that sets response defaults for encoding, caching, ETags, and security headers.
 *
 * <p>Applied to all requests ({@code /*}) via {@code web.xml}. Configurable via init-params:
 * <ul>
 *   <li>{@code setEncoding} / {@code encoding} — force UTF-8 on requests and responses (default: true)</li>
 *   <li>{@code setNoCache} / {@code noCacheEndings} — disable caching for dynamic resources (default: .jsp, .json, .jsf)</li>
 *   <li>{@code forceStrongETag} — strip weak ETag prefixes ({@code W/}) for proxy compatibility (default: true)</li>
 *   <li>{@code warnCharsetCacheChange} — log warnings when downstream code changes encoding or cache headers (default: false)</li>
 * </ul>
 *
 * <p>Also sets security headers on every response, including standalone (non-proxied) deployments,
 * Struts {@code carlosDefaultStack} and {@code carlosBasicStack} actions, non-Struts servlets,
 * static resources, and container error dispatches:
 * <ul>
 *   <li>{@code Content-Security-Policy: frame-ancestors 'self'; base-uri 'self'; object-src 'none'; form-action 'self'}
 *       — enforces framing, base-URI, plugin, and form-submission restrictions matching the packaged
 *       nginx front door without overwriting stricter per-view policies (e.g. sandboxed downloads,
 *       eForms, or the nonce-gated annotation viewer). Exact-origin {@code form-action} exceptions
 *       apply only to {@code /common/OntarioMDRedirect} and registered web callbacks on
 *       {@code /ws/oauth/authorize}.</li>
 *   <li>{@code X-Frame-Options: SAMEORIGIN} — clickjack protection (replaces the removed ESAPI ClickjackFilter)</li>
 *   <li>{@code X-Permitted-Cross-Domain-Policies: none} — blocks Flash/Acrobat cross-domain data loading</li>
 *   <li>{@code Permissions-Policy: camera=(), microphone=(), geolocation=()} — restricts unused browser APIs
 *       ({@code camera=(self)} on a GET of the ChartSpace page only, for its photo widget)</li>
 *   <li>{@code Referrer-Policy: same-origin} — prevents leaking EMR paths to cross-origin destinations</li>
 *   <li>{@code X-Content-Type-Options: nosniff} — prevents MIME type sniffing attacks</li>
 *   <li>{@code X-Robots-Tag: noindex, nofollow} — asks crawlers to omit the response from search results</li>
 * </ul>
 *
 * <p>A request for this build's own static files by this build's address ({@code ?v=} and
 * {@link BuildInfo#assetVersion()}) is also answered with {@value #ASSET_BUILD_HEADER}. It is for the
 * packaged nginx front door, which lets a browser keep such a file for a year only when it is there,
 * and does not pass it on.</p>
 *
 * @since 2012 (OSCAR McMaster heritage; security headers added 2026-02-26; baseline CSP added 2026-12-06)
 * @see ResponseDefaultsFilterResponseWrapper
 */
public final class ResponseDefaultsFilter implements Filter {
    public static final String CONTENT_SECURITY_POLICY_HEADER = "Content-Security-Policy";
    static final String ROBOTS_HEADER = "X-Robots-Tag";
    public static final String BASELINE_CONTENT_SECURITY_POLICY_WITHOUT_FORM_ACTION =
            "frame-ancestors 'self'; base-uri 'self'; object-src 'none'";
    public static final String BASELINE_CONTENT_SECURITY_POLICY =
            BASELINE_CONTENT_SECURITY_POLICY_WITHOUT_FORM_ACTION + "; form-action 'self'";
    public static final String CONSENT_CONTENT_SECURITY_POLICY_WITHOUT_FORM_ACTION =
            "frame-ancestors 'none'; base-uri 'self'; object-src 'none'";
    static final String CONSENT_CONTENT_SECURITY_POLICY =
            CONSENT_CONTENT_SECURITY_POLICY_WITHOUT_FORM_ACTION + "; form-action 'self'";
    static final String ONTARIO_MD_FORM_ACTION_CSP =
            BASELINE_CONTENT_SECURITY_POLICY_WITHOUT_FORM_ACTION + "; form-action 'self' https://www.ontariomd.ca";
    static final String ONTARIO_MD_REDIRECT_PATH = "/common/OntarioMDRedirect";
    static final String OAUTH_AUTHORIZE_PATH = "/ws/oauth/authorize";
    /** Set to {@value #ASSET_BUILD_CURRENT} when the address asked for is this build's own. */
    static final String ASSET_BUILD_HEADER = "X-Carlos-Asset-Build";
    static final String ASSET_BUILD_CURRENT = "current";

    private static Logger logger = MiscUtils.getLogger();
    private boolean setEncoding = true;
    private String encoding = "UTF-8";
    private boolean setNoCache = true;
    private String[] noCacheEndings = new String[]{".jsp", ".json", ".jsf"};
    private boolean forceStrongETag = true;
    private boolean warnCharsetCacheChange = false;

    private final BuildInfo build;

    public ResponseDefaultsFilter() {
        this(BuildInfo.getInstance());
    }

    ResponseDefaultsFilter(BuildInfo build) {
        this.build = build;
    }

    /**
     * Reads init-params from {@code web.xml} filter configuration.
     *
     * @param filterConfig FilterConfig the servlet container filter configuration
     */
    public void init(FilterConfig filterConfig) {
        logger.info("Initialising " + ResponseDefaultsFilter.class.getSimpleName());
        String temp = filterConfig.getInitParameter("setEncoding");
        if (temp != null) {
            this.setEncoding = Boolean.parseBoolean(temp);
            this.encoding = filterConfig.getInitParameter("encoding");
        }

        logger.info("setEncoding=" + this.setEncoding + ", encoding=" + this.encoding);
        temp = filterConfig.getInitParameter("setNoCache");
        if (temp != null) {
            this.setNoCache = Boolean.parseBoolean(temp);
        }

        temp = filterConfig.getInitParameter("noCacheEndings");
        if (temp != null) {
            this.noCacheEndings = Arrays.stream(temp.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .toArray(String[]::new);
        }

        logger.info("setNoCache=" + this.setNoCache + ", noCacheEndings=" + Arrays.toString(this.noCacheEndings));
        temp = filterConfig.getInitParameter("forceStrongETag");
        if (temp != null) {
            this.forceStrongETag = Boolean.parseBoolean(temp);
        }

        logger.info("forceStrongETag=" + this.forceStrongETag);
        temp = filterConfig.getInitParameter("warnCharsetCacheChange");
        if (temp != null) {
            this.warnCharsetCacheChange = Boolean.parseBoolean(temp);
        }

        logger.info("warnCharsetCacheChange=" + this.warnCharsetCacheChange);
    }

    /** {@inheritDoc} */
    public void destroy() {
        logger.info("shutdown " + ResponseDefaultsFilter.class.getSimpleName());
    }

    /** Whether the request asks for a file by this build's own hash ({@link BuildInfo#isAssetQuery}). */
    // SERVLET_QUERY_STRING: the query is only compared with this build's hash; it is not kept, logged or echoed.
    @SuppressFBWarnings(value = "SERVLET_QUERY_STRING", justification = "The query is only compared with this "
            + "build's own hash. It is not kept, logged or echoed.")
    private boolean namesThisBuild(HttpServletRequest request) {
        // The raw query, never getParameter: that would read a POST's body here.
        return build.isAssetQuery(request.getQueryString());
    }

    /**
     * Applies encoding, caching, and security header defaults, then delegates to the filter chain.
     *
     * <p>Security headers and the enforcing baseline {@code Content-Security-Policy} are set before
     * {@code chain.doFilter} so flushed/committed responses always carry them, and restored if
     * downstream resets the response. Downstream actions may emit stricter view-specific CSP
     * headers (such as {@code sandbox} or per-response script nonces); the response wrapper
     * preserves both the stricter view policy and the invariant baseline so browsers enforce their
     * intersection.</p>
     *
     * @param originalRequest  ServletRequest the incoming request
     * @param originalResponse ServletResponse the outgoing response
     * @param chain            FilterChain the remaining filter chain
     * @throws IOException      if an I/O error occurs during filtering
     * @throws ServletException if the filter chain throws
     */
    public void doFilter(ServletRequest originalRequest, ServletResponse originalResponse, FilterChain chain) throws IOException, ServletException {
        HttpServletRequest request = (HttpServletRequest) originalRequest;
        HttpServletResponse rawResponse = (HttpServletResponse) originalResponse;
        if (this.setEncoding) {
            this.setEncoding(request, rawResponse);
        }

        if (this.setNoCache) {
            this.setCaching(request, rawResponse);
        }

        if (namesThisBuild(request)) {
            rawResponse.setHeader(ASSET_BUILD_HEADER, ASSET_BUILD_CURRENT);
        }

        String requestMethod = request.getMethod();
        String requestPath = ContainerRequestPath.of(request);
        String baselineCsp = baselineContentSecurityPolicyFor(requestPath);
        String invariantCsp = invariantContentSecurityPolicyFor(requestPath, requestMethod, baselineCsp);
        // Only the ChartSpace page may use the camera (#4349); judged on the path that runs.
        String permissionsPolicy = permissionsPolicyFor(requestPath, requestMethod);
        setFixedSecurityHeaders(rawResponse, permissionsPolicy);
        rawResponse.setHeader(CONTENT_SECURITY_POLICY_HEADER, baselineCsp);

        HttpServletResponse wrappedResponse = new ResponseDefaultsFilterResponseWrapper(
                rawResponse,
                this.forceStrongETag,
                this.warnCharsetCacheChange,
                baselineCsp,
                invariantCsp,
                () -> {
                    setFixedSecurityHeaders(rawResponse, permissionsPolicy);
                    rawResponse.setHeader(CONTENT_SECURITY_POLICY_HEADER, baselineCsp);
                });

        chain.doFilter(request, wrappedResponse);

        // Re-apply fixed security headers after the chain to override any downstream changes,
        // and restore baseline CSP only if no CSP header remains (preserving stricter view CSPs).
        if (!rawResponse.isCommitted()) {
            setFixedSecurityHeaders(rawResponse, permissionsPolicy);
            ensureContentSecurityPolicyPresent(rawResponse, baselineCsp);
        }
    }

    /**
     * Resolves the initial enforcing baseline {@code Content-Security-Policy} for {@code requestPath}.
     */
    static String baselineContentSecurityPolicyFor(String requestPath) {
        if ("/oauth2/consent".equals(requestPath) || "/smart/consent".equals(requestPath)) {
            return CONSENT_CONTENT_SECURITY_POLICY;
        }
        if (ONTARIO_MD_REDIRECT_PATH.equals(requestPath)) {
            return ONTARIO_MD_FORM_ACTION_CSP;
        }
        return BASELINE_CONTENT_SECURITY_POLICY;
    }

    /**
     * Resolves the invariant baseline directives that downstream {@code setHeader} calls cannot weaken.
     * On {@code GET}/{@code HEAD} requests to {@code /ws/oauth/authorize}, {@code AuthorizeResource}
     * may scope {@code form-action} to the registered OAuth 1.0a client callback origin while keeping
     * framing, base-URI, and object-src locked. The mobile and SMART consent GET pages may do the
     * same for their registered HTTPS origin while enforcing {@code frame-ancestors 'none'}. All
     * other methods (including {@code POST}) retain {@code form-action 'self'} as invariant.
     */
    static String invariantContentSecurityPolicyFor(String requestPath, String method, String baselineCsp) {
        if (("/oauth2/consent".equals(requestPath) || "/smart/consent".equals(requestPath))
                && asciiEqualsIgnoreCase(method, "GET")) {
            return CONSENT_CONTENT_SECURITY_POLICY_WITHOUT_FORM_ACTION;
        }
        if (isOAuthAuthorizePath(requestPath)
                && (asciiEqualsIgnoreCase(method, "GET") || asciiEqualsIgnoreCase(method, "HEAD"))) {
            return BASELINE_CONTENT_SECURITY_POLICY_WITHOUT_FORM_ACTION;
        }
        return baselineCsp;
    }

    static boolean isContentSecurityPolicyHeader(String headerName) {
        return asciiEqualsIgnoreCase(headerName, CONTENT_SECURITY_POLICY_HEADER);
    }

    static boolean isRobotsHeader(String headerName) {
        return asciiEqualsIgnoreCase(headerName, ROBOTS_HEADER);
    }

    private static boolean asciiEqualsIgnoreCase(String actual, String expected) {
        if (actual == null || actual.length() != expected.length()) {
            return false;
        }
        for (int i = 0; i < actual.length(); i++) {
            if (asciiLower(actual.charAt(i)) != asciiLower(expected.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static char asciiLower(char c) {
        return c >= 'A' && c <= 'Z' ? (char) (c + ('a' - 'A')) : c;
    }

    private static boolean isOAuthAuthorizePath(String requestPath) {
        return OAUTH_AUTHORIZE_PATH.equals(requestPath)
                || (OAUTH_AUTHORIZE_PATH + "/").equals(requestPath);
    }

    private static void ensureContentSecurityPolicyPresent(HttpServletResponse response, String baselineCsp) {
        for (String value : response.getHeaders(CONTENT_SECURITY_POLICY_HEADER)) {
            if (!value.isBlank()) {
                return;
            }
        }
        response.setHeader(CONTENT_SECURITY_POLICY_HEADER, baselineCsp);
    }

    /**
     * Disables caching for requests whose path ends with a configured suffix
     * (e.g. {@code .jsp}) or whose final path segment is extensionless.
     *
     * <p>The path judged is the one the container runs ({@link ContainerRequestPath}), not the raw
     * URI: Tomcat strips path parameters before mapping, so {@code /carlos/action;x.png} runs
     * {@code /action} (and since Struts 7.5 dispatches it) while its raw URI ends in {@code .png}.
     * Judging the raw URI would leave that action's response cacheable.</p>
     *
     * @param request  HttpServletRequest the current request (used for path matching)
     * @param response HttpServletResponse the response to set cache headers on
     */
    private void setCaching(HttpServletRequest request, HttpServletResponse response) {
        String requestUri = ContainerRequestPath.of(request);
        String normalizedUri = requestUri;
        while (normalizedUri.length() > 1 && normalizedUri.endsWith("/")) {
            normalizedUri = normalizedUri.substring(0, normalizedUri.length() - 1);
        }
        String[] arr$ = this.noCacheEndings;
        int len$ = arr$.length;

        for (int i$ = 0; i$ < len$; ++i$) {
            String noCacheEnding = arr$[i$];
            if (requestUri.endsWith(noCacheEnding) || normalizedUri.endsWith(noCacheEnding)) {
                response.setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
                return;
            }
        }
        int lastSlash = normalizedUri.lastIndexOf('/');
        String lastSegment = lastSlash >= 0 ? normalizedUri.substring(lastSlash + 1) : normalizedUri;
        if (!lastSegment.contains(".")) {
            response.setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
            return;
        }
        String lowerPath = normalizedUri.toLowerCase(Locale.ROOT);
        if ((lowerPath.endsWith(".js") || lowerPath.endsWith(".css")) && !lowerPath.startsWith("/library/") && !namesThisBuild(request)) {
            response.setHeader("Cache-Control", "no-cache");
        }
    }

    /**
     * Sets fixed security headers on every response. Replaces the ESAPI ClickjackFilter
     * that previously only set X-Frame-Options.
     *
     * @param response          HttpServletResponse the response to add headers to
     * @param permissionsPolicy the request's {@code Permissions-Policy} ({@link #permissionsPolicyFor})
     */
    private void setFixedSecurityHeaders(HttpServletResponse response, String permissionsPolicy) {
        // Clickjack protection (replaces ESAPI ClickjackFilter); preserve stricter DENY if set downstream
        if (!asciiEqualsIgnoreCase(response.getHeader("X-Frame-Options"), "DENY")) {
            response.setHeader("X-Frame-Options", "SAMEORIGIN");
        }

        // Prevent Adobe Flash/Acrobat cross-domain data loading
        response.setHeader("X-Permitted-Cross-Domain-Policies", "none");

        // Restrict browser features not used by this application
        response.setHeader("Permissions-Policy", permissionsPolicy);

        // Prevent EMR URL paths/query parameters from being sent to cross-origin resources; preserve stricter no-referrer
        if (!asciiEqualsIgnoreCase(response.getHeader("Referrer-Policy"), "no-referrer")) {
            response.setHeader("Referrer-Policy", "same-origin");
        }

        // Prevent MIME type sniffing (defense-in-depth for content-type handling)
        response.setHeader("X-Content-Type-Options", "nosniff");

        response.setHeader(ROBOTS_HEADER, "noindex, nofollow");

        // Block cross-origin/same-site sibling-subdomain no-cors reads of scripts and clinical responses
        response.setHeader("Cross-Origin-Resource-Policy", "same-origin");
    }

    /** The default Permissions-Policy: no camera, microphone or location anywhere. */
    static final String PERMISSIONS_POLICY = "camera=(), microphone=(), geolocation=()";

    /** The ChartSpace page, whose photo widget may take a webcam photo (#4349). */
    static final String CAMERA_PAGE = "/encounter/chartspace";

    /**
     * The Permissions-Policy for a request. Only the ChartSpace page itself (the exact route, GET,
     * no sub-path) may use the camera, and only from this origin: its photo widget takes a webcam
     * photo for the chart. Every other response, ChartSpace's JSON and upload endpoints included,
     * keeps the camera off. The browser still asks the user before any camera is opened.
     *
     * <p>The path is the one the container runs ({@link ContainerRequestPath}), as for the other
     * route decisions of this filter, so a path parameter cannot make another route look like the
     * ChartSpace page or the reverse.</p>
     *
     * @param requestPath the container path of the request, without the context path
     * @param method      the request method
     * @return the header value
     */
    static String permissionsPolicyFor(String requestPath, String method) {
        if (CAMERA_PAGE.equals(requestPath) && "GET".equals(method)) {
            return "camera=(self), microphone=(), geolocation=()";
        }
        return PERMISSIONS_POLICY;
    }

    /**
     * Sets UTF-8 encoding on both request (if not already set) and response.
     *
     * @param request  HttpServletRequest the incoming request
     * @param response HttpServletResponse the outgoing response
     * @throws UnsupportedEncodingException if the configured encoding is not supported
     */
    private void setEncoding(HttpServletRequest request, HttpServletResponse response) throws UnsupportedEncodingException {
        if (request.getCharacterEncoding() == null) {
            request.setCharacterEncoding(this.encoding);
        }

        response.setCharacterEncoding(this.encoding);
    }
}

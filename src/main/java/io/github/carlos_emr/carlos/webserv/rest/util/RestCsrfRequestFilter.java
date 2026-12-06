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

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerRequestFilter;
import jakarta.ws.rs.container.PreMatching;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import jakarta.ws.rs.ext.Provider;

import org.apache.cxf.message.Message;
import org.apache.cxf.phase.PhaseInterceptorChain;
import org.apache.cxf.transport.http.AbstractHTTPDestination;
import org.apache.logging.log4j.Logger;
import org.owasp.csrfguard.CsrfGuard;
import org.owasp.csrfguard.session.LogicalSession;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import io.github.carlos_emr.carlos.utility.AsciiStrings;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.RequestNegotiation;
import io.github.carlos_emr.carlos.webserv.rest.response.ErrorResponse;

/**
 * JAX-RS pre-matching request filter enforcing CSRF protection on session-authenticated
 * state-changing calls to the browser REST surface ({@code /ws/rs/*}).
 *
 * <p>OWASP CSRFGuard exempts {@code /ws/*} so SOAP and OAuth clients work without form tokens.
 * Browser sessions using {@code /ws/rs/*} therefore need explicit CSRF enforcement covering both
 * cross-site requests and same-site sibling-subdomain attacks (which {@code SameSite=Lax} does not
 * block). Separately authenticated OAuth clients on {@code /ws/services/*} do not register this
 * filter and carry no authenticated HTTP session, so they remain unaffected.</p>
 *
 * <p>For session-authenticated {@code POST}, {@code PUT}, {@code DELETE}, and {@code PATCH}
 * requests:</p>
 * <ol>
 *   <li>If {@code Sec-Fetch-Site} is present, it must equal {@code same-origin} (rejects
 *       {@code cross-site}, {@code same-site} sibling subdomains, {@code none}, or duplicate values).</li>
 *   <li>If {@code Origin} is present, it must be a single valid absolute HTTP(S) origin matching
 *       the request's expected scheme, host, and effective port (rejects {@code null} and
 *       mismatched origins).</li>
 *   <li>If {@code Origin} is absent and {@code Referer} is present, its origin must match the
 *       request's expected origin.</li>
 *   <li>If a non-blank {@code CSRF-TOKEN} header is present and CSRFGuard is active, it must
 *       match the session's active token in constant time.</li>
 *   <li>For {@code POST} requests carrying a browser-simple or absent {@code Content-Type}
 *       (anything other than JSON/XML media types, including {@code application/x-www-form-urlencoded},
 *       {@code multipart/form-data}, {@code text/plain}, or omitted content type), the caller must
 *       present explicit non-form intent: a recognized {@code X-Requested-With} AJAX marker
 *       ({@link RequestNegotiation#isAjax(HttpServletRequest)}) or a validated {@code CSRF-TOKEN}
 *       header.</li>
 * </ol>
 *
 * @since 2026-12-06
 */
@Provider
@PreMatching
public final class RestCsrfRequestFilter implements ContainerRequestFilter {

    private static final Logger LOGGER = MiscUtils.getLogger();

    private static final String HEADER_ORIGIN = "Origin";
    private static final String HEADER_REFERER = "Referer";
    private static final String HEADER_SEC_FETCH_SITE = "Sec-Fetch-Site";
    private static final String HEADER_CSRF_TOKEN = "CSRF-TOKEN";

    @Context
    private HttpServletRequest injectedRequest;

    /** Creates the filter for JAX-RS registration. */
    public RestCsrfRequestFilter() {
    }

    /** Creates the filter with an explicit servlet request for direct unit testing. */
    RestCsrfRequestFilter(HttpServletRequest request) {
        this.injectedRequest = request;
    }

    @Override
    public void filter(ContainerRequestContext requestContext) {
        String method = requestContext.getMethod();
        if (!isStateChangingMethod(method)) {
            return;
        }

        HttpServletRequest httpRequest = resolveServletRequest();
        if (!isSessionAuthenticated(httpRequest)) {
            return;
        }

        String rejection = evaluateCsrf(requestContext, httpRequest);
        if (rejection == null) {
            return;
        }

        LOGGER.warn("Rejected session REST {} request by CSRF filter: reason={}, remote={}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                LogSafe.sanitize(method),
                rejection,
                LogSafe.sanitize(httpRequest.getRemoteAddr()));
        requestContext.abortWith(Response.status(Response.Status.FORBIDDEN)
                .type(MediaType.APPLICATION_JSON)
                .entity(ErrorResponse.of("CSRF_FORBIDDEN", "Cross-origin or unverified state-changing request rejected."))
                .build());
    }

    /**
     * Evaluates CSRF rules for a session-authenticated state-changing REST request.
     *
     * @param requestContext ContainerRequestContext the incoming JAX-RS request context
     * @param httpRequest    HttpServletRequest the backing servlet request
     * @return String short log-safe rejection reason, or {@code null} if allowed
     */
    static String evaluateCsrf(ContainerRequestContext requestContext, HttpServletRequest httpRequest) {
        // 1. Validate Sec-Fetch-Site when present (must be strictly same-origin, rejecting same-site subdomains).
        List<String> fetchSites = headerValues(requestContext, httpRequest, HEADER_SEC_FETCH_SITE);
        if (fetchSites.size() > 1) {
            return "multiple-sec-fetch-site";
        }
        if (fetchSites.size() == 1) {
            String site = fetchSites.get(0).trim();
            if (!AsciiStrings.equalsIgnoreCase("same-origin", site)) {
                return "sec-fetch-site-mismatch";
            }
        }

        ExpectedOrigin expectedOrigin = resolveExpectedOrigin(requestContext, httpRequest);

        // 2. Validate Origin when present (strict HTTP(S) origin without path/query/fragment/userinfo).
        List<String> origins = headerValues(requestContext, httpRequest, HEADER_ORIGIN);
        if (origins.size() > 1) {
            return "multiple-origin";
        }
        if (origins.size() == 1) {
            if (!matchesExpectedOrigin(origins.get(0).trim(), expectedOrigin, false)) {
                return "origin-mismatch";
            }
        } else {
            // 3. When Origin is absent, validate Referer if present.
            List<String> referers = headerValues(requestContext, httpRequest, HEADER_REFERER);
            if (referers.size() > 1) {
                return "multiple-referer";
            }
            if (referers.size() == 1 && !matchesExpectedOrigin(referers.get(0).trim(), expectedOrigin, true)) {
                return "referer-mismatch";
            }
        }

        // 4. Validate CSRF-TOKEN header when non-blank.
        String tokenHeader = singleNonBlankHeader(requestContext, httpRequest, tokenHeaderName());
        boolean hasValidCsrfToken = false;
        if (tokenHeader != null) {
            if (!isValidSessionCsrfToken(httpRequest, tokenHeader)) {
                return "invalid-csrf-token";
            }
            hasValidCsrfToken = true;
        }

        // 5. For POST requests with simple/form-capable/absent Content-Type, require explicit non-form intent
        // (recognized X-Requested-With AJAX marker or validated session CSRF-TOKEN).
        if (AsciiStrings.equalsIgnoreCase("POST", requestContext.getMethod())
                && !isNonSimpleApiMediaType(requestContext.getMediaType())) {
            boolean hasAjaxHeader = RequestNegotiation.isAjax(httpRequest);
            if (!hasAjaxHeader && !hasValidCsrfToken) {
                return "missing-csrf-proof-for-simple-post";
            }
        }

        return null;
    }

    /**
     * Checks whether the current request is authenticated via an HTTP session containing a signed-in
     * {@link LoggedInInfo}. OAuth calls on {@code /ws/services} place {@code LoggedInInfo} in a
     * request attribute without an authenticated session and return {@code false}.
     */
    static boolean isSessionAuthenticated(HttpServletRequest request) {
        if (request == null) {
            return false;
        }
        HttpSession session = request.getSession(false);
        if (session == null) {
            return false;
        }
        LoggedInInfo info = LoggedInInfo.getLoggedInInfoFromSession(session);
        return info != null && (info.getLoggedInProvider() != null || info.getLoggedInSecurity() != null);
    }

    static boolean isStateChangingMethod(String method) {
        return AsciiStrings.equalsIgnoreCase("POST", method)
                || AsciiStrings.equalsIgnoreCase("PUT", method)
                || AsciiStrings.equalsIgnoreCase("DELETE", method)
                || AsciiStrings.equalsIgnoreCase("PATCH", method);
    }

    /**
     * Reports whether {@code mediaType} is a non-simple structured API media type (JSON or XML)
     * that browsers cannot transmit cross-origin without a CORS preflight.
     */
    static boolean isNonSimpleApiMediaType(MediaType mediaType) {
        if (mediaType == null) {
            return false;
        }
        String type = mediaType.getType();
        String subtype = mediaType.getSubtype();
        if (type == null || subtype == null) {
            return false;
        }
        if (AsciiStrings.equalsIgnoreCase("application", type)) {
            return AsciiStrings.equalsIgnoreCase("json", subtype)
                    || AsciiStrings.equalsIgnoreCase("xml", subtype)
                    || endsWithAsciiIgnoreCase(subtype, "+json")
                    || endsWithAsciiIgnoreCase(subtype, "+xml");
        }
        return AsciiStrings.equalsIgnoreCase("text", type) && AsciiStrings.equalsIgnoreCase("xml", subtype);
    }

    private static boolean endsWithAsciiIgnoreCase(String value, String suffix) {
        return value.length() >= suffix.length()
                && AsciiStrings.equalsIgnoreCase(suffix, value.substring(value.length() - suffix.length()));
    }

    private HttpServletRequest resolveServletRequest() {
        if (injectedRequest != null) {
            return injectedRequest;
        }
        Message message = PhaseInterceptorChain.getCurrentMessage();
        if (message == null) {
            return null;
        }
        Object req = message.get(AbstractHTTPDestination.HTTP_REQUEST);
        return req instanceof HttpServletRequest servletRequest ? servletRequest : null;
    }

    // FindSecBugs SERVLET_HEADER: CSRF defense reads Sec-Fetch-Site, Origin, Referer, and CSRF-TOKEN solely to reject cross-origin/unverified writes or compare against the session CsrfGuard token.
    @SuppressFBWarnings(value = "SERVLET_HEADER", justification = "Reads Sec-Fetch-Site, Origin, Referer, and CSRF-TOKEN strictly for fail-closed CSRF rejection or constant-time CsrfGuard token validation; never grants privileges or echoes unencoded")
    private static List<String> headerValues(ContainerRequestContext requestContext,
                                             HttpServletRequest httpRequest,
                                             String headerName) {
        if (requestContext.getHeaders() != null) {
            java.util.ArrayList<String> matched = new java.util.ArrayList<>();
            for (var entry : requestContext.getHeaders().entrySet()) {
                if (entry.getKey() != null && AsciiStrings.equalsIgnoreCase(headerName, entry.getKey())
                        && entry.getValue() != null) {
                    for (String value : entry.getValue()) {
                        if (value != null && !value.isBlank()) {
                            matched.add(value);
                        }
                    }
                }
            }
            if (!matched.isEmpty()) {
                return matched;
            }
        }
        if (httpRequest == null) {
            return List.of();
        }
        java.util.Enumeration<String> headerEnum = httpRequest.getHeaders(headerName);
        if (headerEnum != null) {
            java.util.ArrayList<String> matched = new java.util.ArrayList<>();
            while (headerEnum.hasMoreElements()) {
                String value = headerEnum.nextElement();
                if (value != null && !value.isBlank()) {
                    matched.add(value);
                }
            }
            if (!matched.isEmpty()) {
                return matched;
            }
        }
        String raw = httpRequest.getHeader(headerName);
        return (raw == null || raw.isBlank()) ? List.of() : List.of(raw);
    }

    private static String singleNonBlankHeader(ContainerRequestContext requestContext,
                                               HttpServletRequest httpRequest,
                                               String headerName) {
        List<String> values = headerValues(requestContext, httpRequest, headerName);
        if (values.isEmpty()) {
            return null;
        }
        return values.size() == 1 ? values.get(0).trim() : "";
    }

    private static String tokenHeaderName() {
        try {
            String configured = CsrfGuard.getInstance().getTokenName();
            if (configured != null && !configured.isBlank()) {
                return configured;
            }
        } catch (RuntimeException | LinkageError ignored) {
            // Fall back to default header name when CsrfGuard is not initialized (e.g. unit tests).
        }
        return HEADER_CSRF_TOKEN;
    }

    private static boolean isValidSessionCsrfToken(HttpServletRequest request, String submittedToken) {
        if (request == null || submittedToken == null || submittedToken.isBlank()) {
            return false;
        }
        try {
            CsrfGuard csrfGuard = CsrfGuard.getInstance();
            if (!csrfGuard.isEnabled()) {
                return false;
            }
            LogicalSession logicalSession = csrfGuard.getLogicalSessionExtractor().extract(request);
            if (logicalSession == null) {
                return false;
            }
            String expected = csrfGuard.getTokenService().getMasterToken(logicalSession.getKey());
            if (expected == null || expected.isBlank()) {
                return false;
            }
            return MessageDigest.isEqual(
                    expected.getBytes(StandardCharsets.UTF_8),
                    submittedToken.getBytes(StandardCharsets.UTF_8));
        } catch (RuntimeException | LinkageError e) {
            LOGGER.warn("Unable to verify REST CSRF-TOKEN against CsrfGuard session state");
            return false;
        }
    }

    private record ExpectedOrigin(String scheme, String host, int effectivePort) {
    }

    // FindSecBugs SERVLET_SERVER_NAME: reads container-resolved scheme/host/port solely as the expected same-origin target that incoming Origin/Referer headers must match.
    @SuppressFBWarnings(value = "SERVLET_SERVER_NAME", justification = "Reads container-resolved server name solely to build the expected same-origin target for Origin/Referer comparison; cross-site browsers cannot forge the Host header")
    private static ExpectedOrigin resolveExpectedOrigin(ContainerRequestContext requestContext,
                                                        HttpServletRequest httpRequest) {
        if (httpRequest != null
                && httpRequest.getScheme() != null && !httpRequest.getScheme().isBlank()
                && httpRequest.getServerName() != null && !httpRequest.getServerName().isBlank()) {
            String scheme = httpRequest.getScheme();
            int port = effectivePort(scheme, httpRequest.getServerPort());
            return new ExpectedOrigin(scheme, httpRequest.getServerName(), port);
        }
        UriInfo uriInfo = requestContext.getUriInfo();
        URI baseUri = uriInfo == null ? null : uriInfo.getBaseUri();
        if (baseUri != null && baseUri.getScheme() != null && baseUri.getHost() != null) {
            return new ExpectedOrigin(baseUri.getScheme(), baseUri.getHost(),
                    effectivePort(baseUri.getScheme(), baseUri.getPort()));
        }
        return null;
    }

    private static boolean matchesExpectedOrigin(String rawHeader, ExpectedOrigin expected, boolean allowPath) {
        if (expected == null || rawHeader == null || rawHeader.isBlank()) {
            return false;
        }
        URI parsed;
        try {
            parsed = URI.create(rawHeader);
        } catch (IllegalArgumentException e) {
            return false;
        }
        String scheme = parsed.getScheme();
        String host = parsed.getHost();
        int port = parsed.getPort();
        if (host == null || host.isBlank()
                || !(AsciiStrings.equalsIgnoreCase("http", scheme) || AsciiStrings.equalsIgnoreCase("https", scheme))
                || port == 0 || port > 65535 || port < -1
                || parsed.getRawUserInfo() != null) {
            return false;
        }
        if (!allowPath) {
            if (parsed.getRawQuery() != null
                    || parsed.getRawFragment() != null
                    || (parsed.getRawPath() != null && !parsed.getRawPath().isEmpty())) {
                return false;
            }
        }
        return AsciiStrings.equalsIgnoreCase(scheme, expected.scheme())
                && AsciiStrings.equalsIgnoreCase(host, expected.host())
                && effectivePort(scheme, port) == expected.effectivePort();
    }

    private static int effectivePort(String scheme, int port) {
        if (port > 0) {
            return port;
        }
        return AsciiStrings.equalsIgnoreCase("https", scheme) ? 443 : 80;
    }
}

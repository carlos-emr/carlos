/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.smart.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.demographic.cdsimport.web.CdsImportMaintenanceFilter;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartDiscoveryDocumentBuilder;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAdminService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import io.github.carlos_emr.carlos.security.AccountLivenessResolver;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.persistence.PersistenceException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Tier 1 terminal protocol filter for SMART-on-FHIR v2.0 and FHIR R4 endpoints under
 * {@code /fhir/r4/*}.
 *
 * <p>Registered in {@code web.xml} directly beside {@code mobileProtocol} (after
 * {@code DbConnectionFilter}, before {@code RootEntryRedirectFilter},
 * {@code OneIdProtocolBoundaryFilter}, {@code CSRFGuard}, {@code HttpMethodGuardFilter},
 * {@code LoginFilter}, {@code CdsImportMaintenanceFilter}, {@code OneIdGrantEnforcementFilter},
 * and {@code struts2-prepare}). Never delegates to {@code chain.doFilter()}.</p>
 *
 * @since 2026-12-21
 */
@SuppressFBWarnings(
        value = "IMPROPER_UNICODE",
        justification = "ASCII HTTP Authorization scheme and media-type normalization using Locale.ROOT")
public class FhirSmartProtocolFilter extends OncePerRequestFilter {

    /** Base path prefix owned exclusively by this terminal filter. */
    public static final String FHIR_R4_PREFIX = "/fhir/r4";

    /** Request attribute carrying the server-resolved canonical FHIR R4 base URL to dispatchers. */
    public static final String RESOLVED_FHIR_BASE_URL_ATTR =
            FhirSmartProtocolFilter.class.getName() + ".RESOLVED_FHIR_BASE_URL";

    static final String DISCOVERY_PATH = "/fhir/r4/.well-known/smart-configuration";
    static final String OPENID_CONFIGURATION_PATH = "/fhir/r4/.well-known/openid-configuration";
    static final String METADATA_PATH = "/fhir/r4/metadata";
    static final String JWKS_PATH = "/fhir/r4/smart/jwks";
    static final String AUTHORIZE_PATH = "/fhir/r4/smart/authorize";
    static final String TOKEN_PATH = "/fhir/r4/smart/token";

    private static final String LAST_USER_ACTIVITY_ATTR = "LAST_USER_ACTIVITY";
    private static final Pattern SAFE_HOST_PATTERN = Pattern.compile(
            "^(?:[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)*|\\[[0-9A-Fa-f:]+\\])$");

    private static final int MAX_AUTH_BODY_BYTES = 16_384;
    private static final int MAX_FHIR_BODY_BYTES = 15 * 1024 * 1024;
    private static final int MAX_QUERY_STRING_LEN = 4_096;
    private static final int MAX_PARAM_VALUE_LEN = 4_096;

    private static final Set<String> AUTHORIZE_RECOGNIZED_PARAMS = Set.of(
            "response_type", "client_id", "redirect_uri", "scope", "state",
            "aud", "launch", "code_challenge", "code_challenge_method", "nonce");

    private static final Set<String> TOKEN_ALLOWED_PARAMS = Set.of(
            "grant_type", "code", "redirect_uri", "code_verifier", "refresh_token",
            "client_id", "client_assertion_type", "client_assertion", "scope");

    private static final Logger LOG = LogManager.getLogger(FhirSmartProtocolFilter.class);
    private static final ObjectMapper JSON = new ObjectMapper()
            .setSerializationInclusion(JsonInclude.Include.NON_NULL);

    private final SmartAuthorizationService authorizationService;
    private final SmartAdminService adminService;
    private final List<FhirR4EndpointDispatcher> dispatchers;
    private final Clock clock;
    private CdsImportMaintenanceFilter maintenanceFilter = new CdsImportMaintenanceFilter();
    private AccountLivenessResolver accountLivenessResolver;

    /**
     * Constructs the terminal Tier 1 FHIR/SMART protocol filter.
     *
     * @param authorizationService SmartAuthorizationService OAuth2/OIDC &amp; bearer verifier
     * @param adminService         SmartAdminService public JWKS exporter
     * @param dispatchers          List&lt;FhirR4EndpointDispatcher&gt; optional authenticated FHIR R4 handlers
     * @param clock                Clock UTC clock
     */
    public FhirSmartProtocolFilter(
            SmartAuthorizationService authorizationService,
            SmartAdminService adminService,
            List<FhirR4EndpointDispatcher> dispatchers,
            Clock clock) {
        this.authorizationService = Objects.requireNonNull(authorizationService, "authorizationService");
        this.adminService = Objects.requireNonNull(adminService, "adminService");
        this.dispatchers = dispatchers != null ? List.copyOf(dispatchers) : List.of();
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    /**
     * Overrides the maintenance filter collaborator (intended for Spring wiring or unit tests).
     *
     * @param maintenanceFilter CdsImportMaintenanceFilter clinical maintenance checker
     */
    public void setMaintenanceFilter(CdsImportMaintenanceFilter maintenanceFilter) {
        if (maintenanceFilter != null) {
            this.maintenanceFilter = maintenanceFilter;
        }
    }

    /**
     * Injects the {@link AccountLivenessResolver} used to verify that browser sessions calling
     * {@code /fhir/r4/smart/authorize} belong to a live login/provider.
     *
     * @param accountLivenessResolver AccountLivenessResolver Spring bean
     */
    public void setAccountLivenessResolver(AccountLivenessResolver accountLivenessResolver) {
        this.accountLivenessResolver = accountLivenessResolver;
    }

    @Override
    @SuppressFBWarnings(value = "SERVLET_CONTENT_TYPE",
            justification = "Strictly validates Content-Type media type against application/x-www-form-urlencoded; never echoed or trusted for security bypass")
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws IOException {
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setHeader("X-Content-Type-Options", "nosniff");
        String correlationId = UUID.randomUUID().toString();
        response.setHeader("X-Correlation-ID", correlationId);

        String path = ContainerRequestPath.of(request);
        boolean fhirResourceResponse = isFhirResourcePath(path);
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        String contentType = "application/json;charset=UTF-8";

        try {
            if (!request.isSecure()) {
                throw new SmartProtocolException(400, "https_required", "HTTPS transport is required");
            }
            checkRequestLimits(request, path);

            // Check CDS maintenance BEFORE any DB reads (applyCorsHeaders / loadEnabledSmartConfig)
            // so CdsJdbcAdmissionGuard never throws during maintenance and /fhir/r4/* returns 503.
            if (maintenanceFilter.blocksClinicalAccess(request)) {
                throw new SmartProtocolException(
                        503, "temporarily_unavailable", "Clinical access paused during maintenance");
            }

            applyCorsHeaders(request, response);
            if ("OPTIONS".equals(request.getMethod())) {
                response.setStatus(HttpServletResponse.SC_NO_CONTENT);
                return;
            }

            Optional<SmartPlatformConfig> enabledConfigOpt = authorizationService.loadEnabledSmartConfig();
            if (enabledConfigOpt.isEmpty()) {
                throw new SmartProtocolException(404, "not_found", "SMART-on-FHIR endpoint is disabled");
            }
            SmartPlatformConfig config = enabledConfigOpt.get();
            String fhirBaseUrl = authorizationService.resolveFhirBaseUrl(config);
            request.setAttribute(RESOLVED_FHIR_BASE_URL_ATTR, fhirBaseUrl);

            if (DISCOVERY_PATH.equals(path)) {
                requireMethod(request, "GET");
                JSON.writeValue(body, SmartDiscoveryDocumentBuilder.buildSmartConfiguration(
                        fhirBaseUrl, adminService.idTokenSigningAlgorithm()));
            } else if (OPENID_CONFIGURATION_PATH.equals(path)) {
                requireMethod(request, "GET");
                JSON.writeValue(body, SmartDiscoveryDocumentBuilder.buildOpenIdConfiguration(
                        fhirBaseUrl, adminService.idTokenSigningAlgorithm()));
            } else if (METADATA_PATH.equals(path)) {
                requireMethod(request, "GET");
                String capJson = SmartDiscoveryDocumentBuilder.buildCapabilityStatementJson(fhirBaseUrl);
                body.write(capJson.getBytes(StandardCharsets.UTF_8));
                contentType = "application/fhir+json; fhirVersion=4.0; charset=UTF-8";
            } else if (JWKS_PATH.equals(path)) {
                requireMethod(request, "GET");
                JSON.writeValue(body, adminService.exportPublicJwks());
            } else if (AUTHORIZE_PATH.equals(path)) {
                handleAuthorize(request, response, fhirBaseUrl, correlationId);
                return;
            } else if (TOKEN_PATH.equals(path)) {
                requireMethod(request, "POST");
                response.setHeader("Pragma", "no-cache");
                if (!isFormUrlEncoded(request.getContentType())) {
                    throw new SmartProtocolException(
                            400, "invalid_request", "Token endpoint requires application/x-www-form-urlencoded");
                }
                Map<String, String> params = strictParams(request, TOKEN_ALLOWED_PARAMS);
                SmartAuthorizationService.TokenRequest tokenReq = new SmartAuthorizationService.TokenRequest(
                        params.get("grant_type"),
                        params.get("code"),
                        params.get("redirect_uri"),
                        params.get("code_verifier"),
                        params.get("refresh_token"),
                        params.get("client_id"),
                        params.get("client_assertion_type"),
                        params.get("client_assertion"),
                        singleHeader(request, "Authorization"),
                        params.get("scope"));
                JSON.writeValue(body, authorizationService.exchangeToken(tokenReq, correlationId));
            } else if (path.startsWith(FHIR_R4_PREFIX + "/")) {
                handleAuthenticatedFhirRequest(request, response, path, correlationId);
                return;
            } else {
                throw new SmartProtocolException(404, "not_found", "Unknown FHIR R4 endpoint");
            }
        } catch (SmartProtocolException e) {
            if (e.getHttpStatus() == HttpServletResponse.SC_UNAUTHORIZED) {
                // RFC 6749 section 5.2: the challenge names the scheme the application tried.
                response.setHeader("WWW-Authenticate", TOKEN_PATH.equals(path) && triedBasic(request)
                        ? "Basic realm=\"CARLOS SMART\""
                        : "Bearer error=\"" + e.getErrorCode() + "\"");
            }
            writeErrorBody(response, body, e.getHttpStatus(), e.getErrorCode(), e.getSafeDescription(),
                    correlationId, fhirResourceResponse);
            contentType = fhirResourceResponse
                    ? "application/fhir+json;charset=UTF-8"
                    : "application/json;charset=UTF-8";
        } catch (Exception e) {
            LOG.error("SMART/FHIR request failure {} ({})", correlationId, e.getClass().getName());
            boolean unavailable = e instanceof DataAccessException
                    || e instanceof TransactionException
                    || e instanceof PersistenceException;
            int status = unavailable ? HttpServletResponse.SC_SERVICE_UNAVAILABLE
                    : HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
            String errCode = unavailable ? "temporarily_unavailable" : "server_error";
            writeErrorBody(response, body, status, errCode, "Request failed", correlationId, fhirResourceResponse);
            contentType = fhirResourceResponse
                    ? "application/fhir+json;charset=UTF-8"
                    : "application/json;charset=UTF-8";
        }

        response.setContentType(contentType);
        response.setContentLength(body.size());
        // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- serialized JSON/FHIR-JSON buffer with explicit content type and X-Content-Type-Options: nosniff
        body.writeTo(response.getOutputStream());
    }

    @SuppressFBWarnings(value = "SERVLET_CONTENT_TYPE",
            justification = "Content-Type is strictly checked against application/x-www-form-urlencoded")
    private void handleAuthorize(
            HttpServletRequest request,
            HttpServletResponse response,
            String fhirBaseUrl,
            String correlationId) {
        String method = request.getMethod();
        if (!"GET".equals(method) && !"POST".equals(method)) {
            throw new SmartProtocolException(405, "invalid_request", "Only GET and POST are supported");
        }
        if ("POST".equals(method) && !isFormUrlEncoded(request.getContentType())) {
            throw new SmartProtocolException(
                    400, "invalid_request", "POST authorize requires application/x-www-form-urlencoded");
        }
        if (maintenanceFilter.blocksClinicalAccess(request)) {
            throw new SmartProtocolException(
                    503, "temporarily_unavailable", "Clinical access paused during maintenance");
        }

        // EHR-launch-only: fail closed when no complete, active, live clinician session exists.
        HttpSession session = request.getSession(false);
        if (session == null && "POST".equals(method)) {
            repeatAsGet(request, response);
            return;
        }
        if (session == null
                || Boolean.TRUE.equals(session.getAttribute(SessionConstants.PENDING_PRIMARY_COMPLETION))) {
            throw new SmartProtocolException(
                    401, "login_required", "Authenticated EHR clinician session is required for launch-ehr");
        }
        Object lastActivityAttr = session.getAttribute(LAST_USER_ACTIVITY_ATTR);
        int maxInactiveSeconds = session.getMaxInactiveInterval();
        if (lastActivityAttr instanceof Long lastActivityMillis
                && maxInactiveSeconds > 0
                && clock.millis() - lastActivityMillis > maxInactiveSeconds * 1000L) {
            throw new SmartProtocolException(
                    401, "login_required", "Authenticated EHR clinician session expired due to inactivity");
        }
        Security sessionSecurity = session.getAttribute(SessionConstants.LOGGED_IN_SECURITY) instanceof Security sec
                ? sec
                : null;
        if (sessionSecurity == null || sessionSecurity.getSecurityNo() == null) {
            throw new SmartProtocolException(
                    401, "login_required", "Authenticated EHR clinician session is required for launch-ehr");
        }
        if (accountLivenessResolver != null) {
            boolean loginLive = accountLivenessResolver.isLoginLive(sessionSecurity.getSecurityNo());
            String providerNo = sessionSecurity.getProviderNo();
            boolean providerLive = providerNo == null || providerNo.isBlank()
                    || accountLivenessResolver.isProviderLive(providerNo);
            if (!loginLive || !providerLive) {
                throw new SmartProtocolException(
                        401, "login_required", "Clinician account is no longer active");
            }
        }

        // Until the application and its address are sure, an error is answered here. After that the
        // application gets it (RFC 6749 section 4.1.2.1), as it does for a clinician who declines.
        Map<String, String> callback = recognizedParams(request, Set.of("client_id", "redirect_uri"));
        String registeredRedirectUri = authorizationService.requireRegisteredCallback(
                callback.get("client_id"), callback.get("redirect_uri"));
        try {
            stageConsent(request, response, sessionSecurity, correlationId);
        } catch (SmartProtocolException refused) {
            SmartCallback.send(response, SmartCallback.withError(registeredRedirectUri, refused.getErrorCode(),
                    refused.getSafeDescription(), returnableState(request), fhirBaseUrl));
        }
    }

    /** The state to send back with an error, unless it is missing, repeated or too long to be accepted. */
    private static String returnableState(HttpServletRequest request) {
        String[] values = request.getParameterValues("state");
        return values != null && values.length == 1 && !values[0].isEmpty()
                && values[0].length() <= SmartAuthorizationService.MAX_STATE_LENGTH ? values[0] : null;
    }

    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT",
            justification = "Redirects to ContainerRequestPath.localPath(request, /smart/consent?request=<opaque-handle>) on the same origin")
    private void stageConsent(
            HttpServletRequest request,
            HttpServletResponse response,
            Security sessionSecurity,
            String correlationId) {
        // The address is a fixed path of this application with an opaque handle of its own.
        Map<String, String> params = recognizedParams(request, AUTHORIZE_RECOGNIZED_PARAMS);
        SmartAuthorizationService.PendingConsent staged = authorizationService.stageAuthorizeRequest(
                params.get("client_id"),
                params.get("redirect_uri"),
                params.get("response_type"),
                params.get("scope"),
                params.get("state"),
                params.get("aud"),
                params.get("launch"),
                params.get("code_challenge"),
                params.get("code_challenge_method"),
                params.get("nonce"),
                correlationId);

        if (!Objects.equals(sessionSecurity.getSecurityNo(), staged.securityNo())) {
            authorizationService.refuseConsent(
                    staged.handle(), sessionSecurity.getProviderNo(), "SESSION_MISMATCH", correlationId);
            throw new SmartProtocolException(
                    403, "access_denied", "Authenticated EHR session does not match launch context");
        }

        String consentPath = SmartBrowser.stage(request, staged.handle(), clock.instant().getEpochSecond());
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", ContainerRequestPath.localPath(request, consentPath));
    }

    /**
     * Sends the browser to the same address with the parameters in the query. A form that a page of another
     * site posts brings no session cookie (SameSite=Lax), but the GET that follows this answer does. That
     * GET is never redirected here, so a browser without a session ends with {@code login_required}.
     */
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT",
            justification = "Fixed path of this application; only recognized parameters, URL-encoded, follow in the query")
    private static void repeatAsGet(HttpServletRequest request, HttpServletResponse response) {
        String query = recognizedParams(request, AUTHORIZE_RECOGNIZED_PARAMS).entrySet().stream()
                .map(p -> p.getKey() + "=" + URLEncoder.encode(p.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
        if (query.length() > MAX_QUERY_STRING_LEN) {
            throw new SmartProtocolException(400, "invalid_request", "Authorization parameters exceed limit");
        }
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", ContainerRequestPath.localPath(request, AUTHORIZE_PATH + "?" + query));
    }

    private void handleAuthenticatedFhirRequest(
            HttpServletRequest request,
            HttpServletResponse response,
            String path,
            String correlationId) throws IOException {
        if (maintenanceFilter.blocksClinicalAccess(request)) {
            throw new SmartProtocolException(
                    503, "temporarily_unavailable", "Clinical access paused during maintenance");
        }
        String rawToken = extractBearerToken(singleHeader(request, "Authorization"));
        SmartAuthorizationService.SmartPrincipal principal =
                authorizationService.authenticateBearerToken(rawToken, correlationId);

        String subPath = path.substring(FHIR_R4_PREFIX.length());
        for (FhirR4EndpointDispatcher dispatcher : dispatchers) {
            if (dispatcher.handles(subPath, request.getMethod())) {
                dispatcher.handle(request, response, principal, subPath, correlationId);
                return;
            }
        }
        throw new SmartProtocolException(404, "not_found", "FHIR R4 endpoint not implemented");
    }

    @SuppressFBWarnings(value = {"SERVLET_HEADER", "SERVLET_QUERY_STRING"},
            justification = "Strictly validates request lengths and headers before form parsing; never echoed or trusted")
    private static void checkRequestLimits(HttpServletRequest request, String path) {
        String query = request.getQueryString();
        if (query != null && query.length() > MAX_QUERY_STRING_LEN) {
            throw new SmartProtocolException(400, "invalid_request", "Query string exceeds limit");
        }
        boolean authEndpoint = AUTHORIZE_PATH.equals(path) || TOKEN_PATH.equals(path);
        long maxBody = authEndpoint ? MAX_AUTH_BODY_BYTES : MAX_FHIR_BODY_BYTES;
        long contentLength = request.getContentLengthLong();
        if (contentLength > maxBody) {
            throw new SmartProtocolException(413, "invalid_request", "Request body exceeds limit");
        }
        if (authEndpoint && "POST".equals(request.getMethod())) {
            if (request.getHeader("Transfer-Encoding") != null || contentLength < 0) {
                throw new SmartProtocolException(
                        400, "invalid_request", "Declared Content-Length is required on SMART auth POST");
            }
        }
    }

    @SuppressFBWarnings(value = "PERMISSIVE_CORS",
            justification = "Emits strictly the server-side canonical matched element from registered enabled HTTPS client origins; raw request Origin is never echoed")
    private void applyCorsHeaders(HttpServletRequest request, HttpServletResponse response) {
        String origin = singleHeader(request, "Origin");
        if (origin == null || origin.isBlank()) {
            return;
        }
        Set<String> allowedOrigins = authorizationService.resolveRegisteredCorsOrigins();
        Optional<String> canonicalMatch = allowedOrigins.stream()
                .filter(origin::equals)
                .findFirst();
        if (canonicalMatch.isPresent()) {
            response.setHeader("Access-Control-Allow-Origin", canonicalMatch.get());
            response.setHeader("Vary", "Origin");
            response.setHeader("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
            response.setHeader("Access-Control-Allow-Headers", "Authorization, Content-Type, Accept");
            response.setHeader("Access-Control-Max-Age", "600");
        }
    }

    private static void requireMethod(HttpServletRequest request, String expected) {
        if (!expected.equals(request.getMethod())) {
            throw new SmartProtocolException(405, "invalid_request", "HTTP method not allowed");
        }
    }

    private static boolean isFhirResourcePath(String path) {
        return METADATA_PATH.equals(path)
                || (path.startsWith(FHIR_R4_PREFIX + "/")
                        && !DISCOVERY_PATH.equals(path)
                        && !OPENID_CONFIGURATION_PATH.equals(path)
                        && !JWKS_PATH.equals(path)
                        && !AUTHORIZE_PATH.equals(path)
                        && !TOKEN_PATH.equals(path));
    }

    private static boolean isFormUrlEncoded(String contentType) {
        if (contentType == null) {
            return false;
        }
        String mediaType = contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        return "application/x-www-form-urlencoded".equals(mediaType);
    }

    private static String extractBearerToken(String authorizationHeader) {
        if (authorizationHeader == null || authorizationHeader.length() <= 7) {
            throw new SmartProtocolException(401, "invalid_token", "Bearer token required");
        }
        String prefix = authorizationHeader.substring(0, 7).toLowerCase(Locale.ROOT);
        if (!"bearer ".equals(prefix)) {
            throw new SmartProtocolException(401, "invalid_token", "Bearer authorization scheme required");
        }
        return authorizationHeader.substring(7).trim();
    }

    private static boolean triedBasic(HttpServletRequest request) {
        String authorization = singleHeader(request, "Authorization");
        return authorization != null && authorization.regionMatches(true, 0, "Basic ", 0, 6);
    }

    private static String singleHeader(HttpServletRequest request, String name) {
        List<String> values = Collections.list(request.getHeaders(name));
        return values.size() == 1 ? values.getFirst() : null;
    }

    private static Map<String, String> strictParams(HttpServletRequest request, Set<String> allowed) {
        Map<String, String> result = new LinkedHashMap<>();
        request.getParameterMap().forEach((key, values) -> {
            if (!allowed.contains(key) || values == null || values.length != 1
                    || values[0].length() > MAX_PARAM_VALUE_LEN) {
                throw new SmartProtocolException(400, "invalid_request", "Malformed or unrecognized parameter");
            }
            result.put(key, values[0]);
        });
        return result;
    }

    private static Map<String, String> recognizedParams(HttpServletRequest request, Set<String> recognized) {
        Map<String, String> result = new LinkedHashMap<>();
        request.getParameterMap().forEach((key, values) -> {
            if (!recognized.contains(key)) {
                return;
            }
            if (values == null || values.length != 1 || values[0].length() > MAX_PARAM_VALUE_LEN) {
                throw new SmartProtocolException(400, "invalid_request", "Malformed authorization parameter");
            }
            if (!values[0].isEmpty()) {
                result.put(key, values[0]);
            }
        });
        return result;
    }

    /**
     * Derives a syntax-validated FHIR R4 base URL from the servlet request. Whoever sends the request
     * chooses its host, so this address is only ever told back to that sender. The authorization server
     * itself uses {@link SmartAuthorizationService#resolveFhirBaseUrl} and has no such fallback.
     *
     * @param request HttpServletRequest incoming servlet request
     * @return String validated {@code <scheme>://<host>[:<port>][<contextPath>]/fhir/r4} URL
     */
    @SuppressFBWarnings(value = "SERVLET_SERVER_NAME",
            justification = "Told back to the sender only, never compared with a token or audience; host is strictly validated against RFC hostname/IPv6 syntax")
    public static String deriveValidatedRequestFhirBaseUrl(HttpServletRequest request) {
        String scheme = request.isSecure() ? "https" : "http";
        String host = request.getServerName();
        if (host == null || !SAFE_HOST_PATTERN.matcher(host).matches()) {
            throw new SmartProtocolException(400, "invalid_request", "Invalid request Host header");
        }
        int port = request.getServerPort();
        String portPart = ("https".equals(scheme) && port == 443) || ("http".equals(scheme) && port == 80)
                ? ""
                : ":" + port;
        String ctx = request.getContextPath();
        String normalizedCtx = (ctx == null || "/".equals(ctx)) ? "" : ctx;
        return scheme + "://" + host + portPart + normalizedCtx + FHIR_R4_PREFIX;
    }

    private static void writeErrorBody(
            HttpServletResponse response,
            ByteArrayOutputStream body,
            int status,
            String errorCode,
            String safeDescription,
            String correlationId,
            boolean fhirResourceResponse) throws IOException {
        response.setStatus(status);
        body.reset();
        if (fhirResourceResponse) {
            String issueCode = switch (status) {
                case 401 -> "login";
                case 403 -> "forbidden";
                case 404 -> "not-found";
                case 405 -> "not-supported";
                case 413 -> "too-long";
                case 429 -> "throttled";
                case 503 -> "transient";
                default -> "invalid";
            };
            Map<String, Object> issue = new LinkedHashMap<>();
            issue.put("severity", "error");
            issue.put("code", issueCode);
            issue.put("diagnostics", safeDescription + " [correlationId=" + correlationId + "]");
            Map<String, Object> outcome = new LinkedHashMap<>();
            outcome.put("resourceType", "OperationOutcome");
            outcome.put("issue", List.of(issue));
            JSON.writeValue(body, outcome);
        } else {
            Map<String, Object> error = new LinkedHashMap<>();
            error.put("error", errorCode);
            error.put("error_description", safeDescription);
            error.put("correlationId", correlationId);
            JSON.writeValue(body, error);
        }
    }
}

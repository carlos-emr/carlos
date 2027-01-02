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

import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import java.util.stream.Stream;
import io.github.carlos_emr.carlos.integration.smart.model.SmartLaunchContext;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.ContainerRequestPath;
import io.github.carlos_emr.carlos.app.tracing.RequestNumber;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.demographic.cdsimport.web.CdsImportMaintenanceFilter;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartDirectOneIdVerifier;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.ResponseDefaultsFilter;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.owasp.csrfguard.CsrfGuard;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Tier 2 staff-authenticated SMART-on-FHIR v2.0 clinician consent filter mounted on
 * {@code /smart/consent}.
 *
 * <p>Registered in {@code web.xml} directly beside {@code mobileStaff} (after
 * {@code LoggedInUserFilter}, before {@code ChartProgramContextFilter} and
 * the page servlet). Enforces HTTPS transport, native CARLOS MFA or active Direct ONE ID
 * assurance, {@code CsrfGuard} token validation, #3903 patient-chart privilege, CAISI program-domain
 * isolation, {@code X-Frame-Options: DENY}, {@code Referrer-Policy: no-referrer}, and exact-origin
 * {@code Content-Security-Policy} {@code form-action 'self' https://<callback-authority>}.</p>
 *
 * @since 2026-12-21
 */
public class FhirSmartAuthorizeFilter extends OncePerRequestFilter {

    private static final Logger LOG = LogManager.getLogger(FhirSmartAuthorizeFilter.class);
    private static final Set<String> CALLBACK_ERRORS = Set.of(
            "access_denied", "invalid_scope", "unsupported_response_type", "temporarily_unavailable");

    private final SmartAuthorizationService authorizationService;
    private final SmartDirectOneIdVerifier directOneIdVerifier;
    private final SecurityInfoManager securityInfoManager;
    private CdsImportMaintenanceFilter maintenanceFilter;
    private CaseManagementManager caseManagementManager;
    private DemographicDao demographicDao;
    private DemographicMergedDao demographicMergedDao;

    public void setDemographicDao(DemographicDao demographicDao) {
        this.demographicDao = demographicDao;
    }

    public void setDemographicMergedDao(DemographicMergedDao demographicMergedDao) {
        this.demographicMergedDao = demographicMergedDao;
    }

    /**
     * Constructs the Tier 2 SMART consent filter.
     *
     * @param authorizationService SmartAuthorizationService consent staging &amp; code issuance service
     * @param directOneIdVerifier  SmartDirectOneIdVerifier Direct ONE ID live grant verifier
     * @param securityInfoManager  SecurityInfoManager #3903 patient-chart authorization evaluator
     */
    public FhirSmartAuthorizeFilter(
            SmartAuthorizationService authorizationService,
            SmartDirectOneIdVerifier directOneIdVerifier,
            SecurityInfoManager securityInfoManager) {
        this.authorizationService = Objects.requireNonNull(authorizationService, "authorizationService");
        this.directOneIdVerifier = Objects.requireNonNull(directOneIdVerifier, "directOneIdVerifier");
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
    }

    /**
     * Sets the filter that also decides here whether clinical access is paused.
     *
     * @param maintenanceFilter CdsImportMaintenanceFilter clinical maintenance checker
     */
    public void setMaintenanceFilter(CdsImportMaintenanceFilter maintenanceFilter) {
        this.maintenanceFilter = maintenanceFilter;
    }

    /** Injects {@link CaseManagementManager} for CAISI program-domain consent checks. */
    @Autowired(required = false)
    public void setCaseManagementManager(CaseManagementManager caseManagementManager) {
        this.caseManagementManager = caseManagementManager;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setHeader("X-Frame-Options", "DENY");
        response.setHeader(
                ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER,
                ResponseDefaultsFilter.CONSENT_CONTENT_SECURITY_POLICY_WITHOUT_FORM_ACTION + "; form-action 'self'");
        response.setContentType("text/html;charset=UTF-8");
        request.setAttribute("smartLocale", LocaleUtils.resolveBundleLocale(request));

        String correlationId = RequestNumber.current();
        response.setHeader("X-Correlation-ID", correlationId);

        try {
            if (!request.isSecure()) {
                throw new SmartProtocolException(400, "https_required", "HTTPS transport is required");
            }
            LoggedInInfo staff = LoggedInInfo.getLoggedInInfoFromSession(request);
            if (staff == null || staff.getLoggedInSecurity() == null || staff.getLoggedInProvider() == null) {
                throw new SmartProtocolException(403, "access_denied", "Authenticated clinician required");
            }
            if (!Set.of("GET", "POST").contains(request.getMethod())) {
                throw new SmartProtocolException(405, "invalid_request", "Method not allowed");
            }
            verifyCsrf(request);

            String handle = SmartBrowser.handle(request, "request");

            // Check CDS maintenance BEFORE any fhir_smart_config DB query so CdsJdbcAdmissionGuard
            // never aborts consent abandonment during maintenance.
            if (maintenanceFilter.blocksClinicalAccess(request)) {
                SmartAuthorizationService.PendingConsent abandoned = handle == null
                        ? null
                        : authorizationService.abandonPendingConsent(handle).orElse(null);
                SmartBrowser.consume(request.getSession(false), handle);
                if (abandoned == null
                        || abandoned.fhirIssuer() == null
                        || abandoned.fhirIssuer().isBlank()) {
                    throw new SmartProtocolException(503, "temporarily_unavailable", "Maintenance active");
                }
                request.setAttribute("smartDeniedReason", "Paused");
                emitErrorReturn(request, response, abandoned.redirectUri(), abandoned.state(),
                        abandoned.fhirIssuer(), "temporarily_unavailable");
                if (request.getAttribute("smartDeniedReturn") != null) {
                    request.getRequestDispatcher("/WEB-INF/jsp/smart/denied.jsp").forward(request, response);
                }
                return;
            }

            Optional<SmartPlatformConfig> configOpt = authorizationService.loadEnabledSmartConfig();
            if (configOpt.isEmpty()) {
                throw new SmartProtocolException(404, "not_found", "SMART consent is disabled");
            }
            if (handle == null) {
                throw new SmartProtocolException(400, "invalid_request", "Missing or invalid consent handle");
            }

            String fhirIssuer = authorizationService.resolveFhirBaseUrl(configOpt.get(), null);

            boolean isPost = "POST".equals(request.getMethod());
            if (!isPost) {
                if (renderConsentPage(request, response, staff, handle, fhirIssuer, configOpt.get())) {
                    request.getRequestDispatcher("/WEB-INF/jsp/smart/consent.jsp").forward(request, response);
                } else if (request.getAttribute("smartDeniedReturn") != null) {
                    request.getRequestDispatcher("/WEB-INF/jsp/smart/denied.jsp").forward(request, response);
                }
                return;
            }

            Optional<SmartAuthorizationService.PendingConsent> stagedOpt =
                    authorizationService.getPendingConsent(handle);
            boolean assuranceVerified = stagedOpt.isPresent()
                    && SmartBrowser.isClinicianAssuranceVerified(staff, stagedOpt.get().authMethod());
            boolean approveDecision = "approve".equals(request.getParameter("decision"));
            if (approveDecision && !assuranceVerified && stagedOpt.isPresent()) {
                // Losing assurance while the page is open is not a decision by the clinician.
                var pending = stagedOpt.get();
                boolean same = Objects.equals(staff.getLoggedInSecurity().getSecurityNo(), pending.securityNo())
                        && Objects.equals(staff.getLoggedInProviderNo(), pending.providerNo());
                boolean oneId = SmartLaunchContext.AUTH_METHOD_ONEID_DIRECT.equals(pending.authMethod());
                authorizationService.denyPendingConsentOnGet(handle, staff, same,
                        !same ? "SESSION_MISMATCH" : oneId ? "ONEID_SESSION_ENDED" : "NATIVE_MFA_REQUIRED", correlationId);
                SmartBrowser.consume(request.getSession(false), handle);
                request.setAttribute("smartDeniedReason", !same ? "OtherUser" : oneId ? "OneId" : "Mfa");
                request.setAttribute("smartDeniedReturn", buildCallbackUrl(pending.redirectUri(), "error",
                        "access_denied", pending.state(), fhirIssuer));
                request.getRequestDispatcher("/WEB-INF/jsp/smart/denied.jsp").forward(request, response);
                return;
            }
            SmartAuthorizationService.ConsentOutcome outcome = authorizationService.decideConsent(
                    handle, staff, approveDecision, correlationId);
            SmartBrowser.consume(request.getSession(false), handle);

            if (outcome.authorizationCode() != null) {
                sendRedirect(response, buildCallbackUrl(
                        outcome.redirectUri(), "code", outcome.authorizationCode(), outcome.state(), fhirIssuer));
            } else {
                sendRedirect(response, buildCallbackUrl(
                        outcome.redirectUri(), "error", safeCallbackError(outcome.errorCode()),
                        outcome.state(), fhirIssuer));
            }
        } catch (SmartProtocolException failure) {
            response.setStatus(failure.getHttpStatus());
            // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- fixed OAuth2 error code HTML-encoded via SafeEncode
            response.getWriter().write(SafeEncode.forHtmlContent(failure.getErrorCode()));
        } catch (RuntimeException failure) {
            LOG.error("SMART consent operation failed {} ({})", correlationId, failure.getClass().getName());
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- static error literal HTML-encoded via SafeEncode
            response.getWriter().write(SafeEncode.forHtmlContent("temporarily_unavailable"));
        }
    }

    private boolean renderConsentPage(
            HttpServletRequest request,
            HttpServletResponse response,
            LoggedInInfo staff,
            String handle,
            String fhirIssuer,
            SmartPlatformConfig config) {
        SmartAuthorizationService.PendingConsent staged = authorizationService.getPendingConsent(handle)
                .orElseThrow(() -> new SmartProtocolException(400, "invalid_request", "Consent request expired"));

        boolean sameClinician = Objects.equals(staff.getLoggedInSecurity().getSecurityNo(), staged.securityNo())
                && Objects.equals(staff.getLoggedInProviderNo(), staged.providerNo());
        boolean assuranceOk = SmartBrowser.isClinicianAssuranceVerified(staff, staged.authMethod());
        boolean chartOk = sameClinician
                && SmartPrivileges.hasPatientChartAccess(securityInfoManager, staff, staged.demographicNo())
                && SmartPrivileges.isInProgramDomain(
                        caseManagementManager, staff.getLoggedInProviderNo(), staged.demographicNo());
        boolean requiresDirectOneId = io.github.carlos_emr.carlos.integration.smart.model.SmartLaunchContext
                .AUTH_METHOD_ONEID_DIRECT.equals(staged.authMethod()) || staged.oneIdBrowserGrantId() != null;
        boolean oneIdOk = !requiresDirectOneId
                || (staged.oneIdBrowserGrantId() != null
                        && directOneIdVerifier.verify(staged.oneIdBrowserGrantId()).valid());

        Demographic patient = sameClinician && assuranceOk && chartOk && oneIdOk && demographicDao != null
                ? SmartPrivileges.findCurrentChart(demographicDao, demographicMergedDao, staged.demographicNo()) : null;
        boolean missingPatient = sameClinician && assuranceOk && chartOk && oneIdOk
                && demographicDao != null && patient == null;
        if (missingPatient) {
            chartOk = false;
        }
        if (!sameClinician || !assuranceOk || !chartOk || !oneIdOk) {
            request.setAttribute("smartDeniedReason", !sameClinician ? "OtherUser"
                    : !assuranceOk ? (requiresDirectOneId ? "OneId" : "Mfa") : !oneIdOk ? "OneId" : "Chart");
            String reason = !sameClinician ? "SESSION_MISMATCH"
                    : !assuranceOk ? (requiresDirectOneId ? "ONEID_SESSION_ENDED" : "NATIVE_MFA_REQUIRED")
                    : missingPatient ? "PATIENT_NOT_FOUND" : !chartOk ? "CHART_ACCESS_DENIED" : "ONEID_SESSION_INVALID";
            String corrId = response.getHeader("X-Correlation-ID");
            authorizationService.denyPendingConsentOnGet(handle, staff, sameClinician, reason, corrId);
            SmartBrowser.consume(request.getSession(false), handle);
            emitErrorReturn(request, response, staged.redirectUri(), staged.state(), fhirIssuer, "access_denied");
            return false;
        }

        URI callback = URI.create(staged.redirectUri());
        response.setHeader(
                ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER,
                ResponseDefaultsFilter.CONSENT_CONTENT_SECURITY_POLICY_WITHOUT_FORM_ACTION
                        + "; form-action 'self' https://" + callback.getRawAuthority());

        boolean hasUserScope = staged.scopeList() != null
                && staged.scopeList().stream().anyMatch(s -> s != null && s.startsWith("user/"));
        request.setAttribute("smartClient", staged.clientDisplayName());
        request.setAttribute("smartClientId", staged.clientId());
        request.setAttribute("smartProvider", formatProviderName(staff.getLoggedInProvider()));
        if (patient != null) {
            request.setAttribute("smartPatient", patient.getFormattedName());
            request.setAttribute("smartPatientBirthDate", formatBirthDate(patient));
        }
        request.setAttribute("smartSummary", SmartConsentSummary.of(staged.scopeList()));
        request.setAttribute("smartLifetime", SmartConsentSummary.format(
                SmartAuthorizationService.maximumGrantLifetime(config, staged.grantedScopes())));
        request.setAttribute("smartScopes", staged.scopeList());
        request.setAttribute("smartRequest", handle);
        request.setAttribute("smartPatientContextPresent", Boolean.valueOf(staged.demographicNo() != null));
        request.setAttribute("smartHasUserScope", Boolean.valueOf(hasUserScope));
        CsrfGuard guard = CsrfGuard.getInstance();
        var logicalSession = guard.getLogicalSessionExtractor().extract(request);
        if (logicalSession != null) {
            request.setAttribute("smartCsrfName", guard.getTokenName());
            request.setAttribute("smartCsrfToken", guard.getTokenService().getMasterToken(logicalSession.getKey()));
        }
        return true;
    }

    private static void verifyCsrf(HttpServletRequest request) {
        CsrfGuard guard = CsrfGuard.getInstance();
        if (!guard.isEnabled()) {
            throw new SmartProtocolException(503, "temporarily_unavailable", "CSRF guard unavailable");
        }
        var logicalSession = guard.getLogicalSessionExtractor().extract(request);
        String expectedToken = logicalSession == null
                ? null
                : guard.getTokenService().getMasterToken(logicalSession.getKey());
        if (expectedToken == null || expectedToken.isBlank()) {
            throw new SmartProtocolException(503, "temporarily_unavailable", "CSRF token unavailable");
        }
        if ("POST".equals(request.getMethod())) {
            String presented = request.getParameter(guard.getTokenName());
            if (presented == null || !MessageDigest.isEqual(
                    expectedToken.getBytes(StandardCharsets.UTF_8),
                    presented.getBytes(StandardCharsets.UTF_8))) {
                throw new SmartProtocolException(403, "access_denied", "Invalid CSRF token");
            }
        }
    }

    private static void emitErrorReturn(
            HttpServletRequest request,
            HttpServletResponse response,
            String redirectUri,
            String state,
            String issuer,
            String errorCode) {
        String target = buildCallbackUrl(redirectUri, "error", safeCallbackError(errorCode), state, issuer);
        if ("GET".equals(request.getMethod()) && SmartBrowser.CONSENT.equals(ContainerRequestPath.of(request))) {
            request.setAttribute("smartDeniedReturn", target);
            return;
        }
        sendRedirect(response, target);
    }

    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT",
            justification = "redirectUri was strictly matched against the client's server-registered HTTPS allowlist")
    private static void sendRedirect(HttpServletResponse response, String target) {
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", target);
    }

    private static String buildCallbackUrl(
            String redirectUri, String key, String value, String state, String issuer) {
        String separator = redirectUri.contains("?") ? "&" : "?";
        return redirectUri + separator
                + key + "=" + encodeQuery(value)
                + "&state=" + encodeQuery(state)
                + "&iss=" + encodeQuery(issuer);
    }

    private static String safeCallbackError(String errorCode) {
        return errorCode != null && CALLBACK_ERRORS.contains(errorCode) ? errorCode : "access_denied";
    }

    private static String encodeQuery(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String formatProviderName(Provider provider) {
        if (provider == null) {
            return "";
        }
        String first = provider.getFirstName() != null ? provider.getFirstName().trim() : "";
        String last = provider.getLastName() != null ? provider.getLastName().trim() : "";
        String joined = (first + " " + last).trim();
        return joined.isEmpty() ? Objects.toString(provider.getProviderNo(), "") : joined;
    }

    private static String formatBirthDate(Demographic patient) {
        boolean complete = Stream.of(patient.getYearOfBirth(), patient.getMonthOfBirth(), patient.getDateOfBirth())
                .noneMatch(part -> part == null || part.isBlank());
        return complete ? patient.getBirthDayAsString() : "";
    }
}

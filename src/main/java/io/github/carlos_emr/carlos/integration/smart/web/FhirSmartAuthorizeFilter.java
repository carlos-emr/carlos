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

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.demographic.cdsimport.web.CdsImportMaintenanceFilter;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.model.SmartLaunchContext;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartDirectOneIdVerifier;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.ResponseDefaultsFilter;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.owasp.csrfguard.CsrfGuard;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Tier 2 staff-authenticated SMART-on-FHIR v2.0 clinician consent filter mounted on
 * {@code /smart/consent}.
 *
 * <p>Registered in {@code web.xml} directly beside {@code mobileStaff} (after
 * {@code LoggedInUserFilter}, before {@code ChartProgramContextFilter} and
 * {@code struts2-execute}). Enforces native CARLOS MFA or active Direct ONE ID assurance,
 * {@code CsrfGuard} token validation, #3903 patient-chart privilege, {@code X-Frame-Options: DENY},
 * {@code Referrer-Policy: no-referrer}, and exact-origin {@code Content-Security-Policy}
 * {@code form-action 'self' https://<callback-authority>}.</p>
 *
 * @since 2026-12-21
 */
public class FhirSmartAuthorizeFilter extends OncePerRequestFilter {

    private static final Logger LOG = LogManager.getLogger(FhirSmartAuthorizeFilter.class);

    private final SmartAuthorizationService authorizationService;
    private final SmartDirectOneIdVerifier directOneIdVerifier;
    private final SecurityInfoManager securityInfoManager;
    private final DemographicDao demographicDao;
    private CdsImportMaintenanceFilter maintenanceFilter = new CdsImportMaintenanceFilter();

    /**
     * Constructs the Tier 2 SMART consent filter.
     *
     * @param authorizationService SmartAuthorizationService consent staging &amp; code issuance service
     * @param directOneIdVerifier  SmartDirectOneIdVerifier Direct ONE ID live grant verifier
     * @param securityInfoManager  SecurityInfoManager #3903 patient-chart authorization evaluator
     * @param demographicDao       DemographicDao reads the patient the page names
     */
    public FhirSmartAuthorizeFilter(
            SmartAuthorizationService authorizationService,
            SmartDirectOneIdVerifier directOneIdVerifier,
            SecurityInfoManager securityInfoManager,
            DemographicDao demographicDao) {
        this.authorizationService = Objects.requireNonNull(authorizationService, "authorizationService");
        this.directOneIdVerifier = Objects.requireNonNull(directOneIdVerifier, "directOneIdVerifier");
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.demographicDao = Objects.requireNonNull(demographicDao, "demographicDao");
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

        String correlationId = UUID.randomUUID().toString();
        response.setHeader("X-Correlation-ID", correlationId);

        try {
            LoggedInInfo staff = LoggedInInfo.getLoggedInInfoFromSession(request);
            if (staff == null || staff.getLoggedInSecurity() == null || staff.getLoggedInProvider() == null) {
                throw new SmartProtocolException(403, "access_denied", "Authenticated clinician required");
            }
            if (!Set.of("GET", "POST").contains(request.getMethod())) {
                throw new SmartProtocolException(405, "invalid_request", "Method not allowed");
            }
            verifyCsrf(request);

            String handle = SmartBrowser.handle(request, "request");

            // Check CDS maintenance BEFORE any ereferral_config DB query so CdsJdbcAdmissionGuard
            // never aborts consent abandonment during maintenance.
            if (maintenanceFilter.blocksClinicalAccess(request)) {
                SmartAuthorizationService.PendingConsent abandoned = handle == null
                        ? null
                        : authorizationService.abandonPendingConsent(handle).orElse(null);
                SmartBrowser.consume(request.getSession(false), handle);
                if (abandoned == null) {
                    throw new SmartProtocolException(503, "temporarily_unavailable", "Maintenance active");
                }
                showRefusal(request, response, "Paused", abandoned, abandoned.fhirIssuer(), "temporarily_unavailable");
                return;
            }

            Optional<SmartPlatformConfig> configOpt = authorizationService.loadEnabledSmartConfig();
            if (configOpt.isEmpty()) {
                throw new SmartProtocolException(404, "not_found", "SMART consent is disabled");
            }
            if (handle == null) {
                throw new SmartProtocolException(400, "invalid_request", "Missing or invalid consent handle");
            }

            String fhirIssuer = authorizationService.resolveFhirBaseUrl(configOpt.get());

            boolean opensPage = !"POST".equals(request.getMethod());
            boolean approved = !opensPage && "approve".equals(request.getParameter("decision"));
            SmartAuthorizationService.PendingConsent staged = authorizationService.getPendingConsent(handle)
                    .orElseThrow(() -> new SmartProtocolException(400, "invalid_request", "Consent request expired"));
            Refusal refusal = opensPage || approved ? refusalOf(staged, staff) : null;
            Demographic patient = opensPage && refusal == null
                    ? demographicDao.getDemographicById(staged.demographicNo()) : null;
            if (refusal == null && opensPage && patient == null) {
                refusal = new Refusal("Chart", "PATIENT_NOT_FOUND");
            }
            if (refusal != null) {
                authorizationService.refuseConsent(
                        handle, staff.getLoggedInProviderNo(), refusal.auditReason(), correlationId);
                SmartBrowser.consume(request.getSession(false), handle);
                showRefusal(request, response, refusal.page(), staged, fhirIssuer, "access_denied");
                return;
            }
            if (opensPage) {
                prepareConsentPage(request, response, staff, staged, patient, configOpt.get());
                request.getRequestDispatcher("/WEB-INF/jsp/smart/consent.jsp").forward(request, response);
                return;
            }

            SmartAuthorizationService.ConsentOutcome outcome =
                    authorizationService.decideConsent(handle, staff, approved, correlationId);
            SmartBrowser.consume(request.getSession(false), handle);

            if (outcome.authorizationCode() != null) {
                SmartCallback.send(response, SmartCallback.withCode(
                        outcome.redirectUri(), outcome.authorizationCode(), outcome.state(), fhirIssuer));
            } else {
                SmartCallback.send(response, SmartCallback.withError(
                        outcome.redirectUri(), outcome.errorCode(), null, outcome.state(), fhirIssuer));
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

    /**
     * Why CARLOS refuses a request itself.
     *
     * @param page        String the reason denied.jsp puts into words
     * @param auditReason String the reason in the audit log
     */
    private record Refusal(String page, String auditReason) {
    }

    /** Tells why the clinician cannot approve this request, or returns null when that is possible. */
    private Refusal refusalOf(SmartAuthorizationService.PendingConsent staged, LoggedInInfo staff) {
        if (!Objects.equals(staff.getLoggedInSecurity().getSecurityNo(), staged.securityNo())
                || !Objects.equals(staff.getLoggedInProviderNo(), staged.providerNo())) {
            return new Refusal("OtherUser", "SESSION_MISMATCH");
        }
        boolean oneIdLaunch = SmartLaunchContext.AUTH_METHOD_ONEID_DIRECT.equals(staged.authMethod())
                || staged.oneIdBrowserGrantId() != null;
        if (!SmartBrowser.isClinicianAssuranceVerified(staff, staged.authMethod())) {
            return oneIdLaunch ? new Refusal("OneId", "ONEID_SESSION_ENDED") : new Refusal("Mfa", "NATIVE_MFA_REQUIRED");
        }
        if (oneIdLaunch) {
            SmartDirectOneIdVerifier.VerificationResult grant = staged.oneIdBrowserGrantId() == null
                    ? null : directOneIdVerifier.verify(staged.oneIdBrowserGrantId());
            if (grant == null || !grant.valid()) {
                return new Refusal("OneId", grant == null ? "ONEID_GRANT_MISSING" : grant.refusalReason());
            }
        }
        return SmartPrivileges.hasPatientChartAccess(securityInfoManager, staff, staged.demographicNo())
                ? null : new Refusal("Chart", "CHART_ACCESS_DENIED");
    }

    private static void prepareConsentPage(
            HttpServletRequest request,
            HttpServletResponse response,
            LoggedInInfo staff,
            SmartAuthorizationService.PendingConsent staged,
            Demographic patient,
            SmartPlatformConfig config) {
        URI callback = URI.create(staged.redirectUri());
        response.setHeader(
                ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER,
                ResponseDefaultsFilter.CONSENT_CONTENT_SECURITY_POLICY_WITHOUT_FORM_ACTION
                        + "; form-action 'self' https://" + callback.getRawAuthority());

        request.setAttribute("smartClient", staged.clientDisplayName());
        request.setAttribute("smartClientId", staged.clientId());
        request.setAttribute("smartProvider", formatProviderName(staff.getLoggedInProvider()));
        request.setAttribute("smartPatient", patient.getFormattedName());
        request.setAttribute("smartPatientBirthDate", formatBirthDate(patient));
        request.setAttribute("smartSummary", SmartConsentSummary.of(staged.scopeList()));
        request.setAttribute("smartLifetime", SmartConsentSummary.format(
                SmartAuthorizationService.maximumGrantLifetime(config, staged.grantedScopes())));
        request.setAttribute("smartRequest", staged.handle());
        CsrfGuard guard = CsrfGuard.getInstance();
        var logicalSession = guard.getLogicalSessionExtractor().extract(request);
        if (logicalSession != null) {
            request.setAttribute("smartCsrfName", guard.getTokenName());
            request.setAttribute("smartCsrfToken", guard.getTokenService().getMasterToken(logicalSession.getKey()));
        }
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

    /** Shows the clinician why the launch ends here; the button on the page tells the application. */
    private static void showRefusal(
            HttpServletRequest request,
            HttpServletResponse response,
            String reason,
            SmartAuthorizationService.PendingConsent staged,
            String issuer,
            String errorCode) throws IOException, ServletException {
        request.setAttribute("smartDeniedReason", reason);
        request.setAttribute("smartDeniedReturn",
                SmartCallback.withError(staged.redirectUri(), errorCode, null, staged.state(), issuer));
        request.getRequestDispatcher("/WEB-INF/jsp/smart/denied.jsp").forward(request, response);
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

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
package io.github.carlos_emr.carlos.integration.smart.service;

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartSecretHasher;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartClientDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartLaunchContextDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartClient;
import io.github.carlos_emr.carlos.integration.smart.model.SmartLaunchContext;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartOriginValidator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/**
 * Issues short-lived opaque EHR {@code launch} tokens bound to an authenticated clinician,
 * authorized patient chart (#3903), optional encounter/ServiceRequest/client context, and
 * authentication provenance ({@code NATIVE_MFA} or {@code ONEID_DIRECT}).
 *
 * @since 2026-12-21
 */
public class SmartEhrLaunchService {

    /** Maximum EHR launch handle lifetime (3 minutes). */
    public static final Duration DEFAULT_LAUNCH_TTL = Duration.ofMinutes(3);

    private static final SmartOriginValidator ORIGIN_VALIDATOR = new SmartOriginValidator();

    private final SmartPlatformConfigDao configDao;
    private final SmartLaunchContextDao launchContextDao;
    private final SecurityInfoManager securityInfoManager;
    private final SmartAuditService auditService;
    private final Clock clock;
    private SmartClientDao clientDao;
    private CaseManagementManager caseManagementManager;
    private DemographicMergedDao demographicMergedDao;

    /**
     * Issued launch token and expiry metadata returned to EHR launch callers.
     *
     * @param launchToken String opaque high-entropy handle (never persisted in plaintext)
     * @param fhirBaseUrl String configured SMART issuer, if present
     * @param expiresAt   Instant launch handle expiry
     */
    public record IssuedLaunch(String launchToken, Instant expiresAt, String fhirBaseUrl) {
        @Override
        public String toString() {
            return "IssuedLaunch[expiresAt=" + expiresAt + "]";
        }
    }

    /**
     * Constructs the EHR launch handle service.
     *
     * @param configDao           SmartPlatformConfigDao common platform configuration
     * @param launchContextDao    SmartLaunchContextDao persistence DAO
     * @param securityInfoManager SecurityInfoManager chart privilege evaluator
     * @param auditService        SmartAuditService PHIPA audit service
     * @param clock               Clock UTC clock
     */
    public SmartEhrLaunchService(
            SmartPlatformConfigDao configDao,
            SmartLaunchContextDao launchContextDao,
            SecurityInfoManager securityInfoManager,
            SmartAuditService auditService,
            Clock clock) {
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.launchContextDao = Objects.requireNonNull(launchContextDao, "launchContextDao");
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.auditService = auditService;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    /** Injects optional {@link SmartClientDao} to verify target {@code client_id} bindings. */
    @Autowired(required = false)
    public void setClientDao(SmartClientDao clientDao) {
        this.clientDao = clientDao;
    }

    /** Injects {@link CaseManagementManager} for CAISI program-domain chart checks. */
    @Autowired(required = false)
    public void setCaseManagementManager(CaseManagementManager caseManagementManager) {
        this.caseManagementManager = caseManagementManager;
    }

    /** Injects {@link DemographicMergedDao} to reject launches against merged child charts. */
    @Autowired(required = false)
    public void setDemographicMergedDao(DemographicMergedDao demographicMergedDao) {
        this.demographicMergedDao = demographicMergedDao;
    }

    /**
     * Verifies SMART activation, clinician authentication, and #3903 patient-chart privilege,
     * then persists a hashed single-use EHR {@code launch} handle.
     *
     * @param loggedInInfo        LoggedInInfo authenticated clinician session
     * @param demographicNo       int target patient demographic_no
     * @param encounterId         String optional encounter identifier
     * @param serviceRequestId    String optional ServiceRequest identifier
     * @param oneIdBrowserGrantId Long optional Direct ONE ID browser grant id
     * @param correlationId       String request correlation id
     * @return IssuedLaunch opaque token and expiration timestamp
     */
    @Transactional
    public IssuedLaunch createEhrLaunch(
            LoggedInInfo loggedInInfo,
            int demographicNo,
            String encounterId,
            String serviceRequestId,
            Long oneIdBrowserGrantId,
            String correlationId) {
        return createEhrLaunch(
                loggedInInfo, demographicNo, encounterId, serviceRequestId, oneIdBrowserGrantId, correlationId, null);
    }

    /**
     * Verifies SMART activation, clinician authentication, #3903 patient-chart privilege, CAISI
     * program-domain isolation, merged-chart exclusion, and optional target {@code client_id}
     * validity, then persists a hashed single-use EHR {@code launch} handle.
     *
     * @param loggedInInfo        LoggedInInfo authenticated clinician session
     * @param demographicNo       int target patient demographic_no
     * @param encounterId         String optional encounter identifier
     * @param serviceRequestId    String optional ServiceRequest identifier
     * @param oneIdBrowserGrantId Long optional Direct ONE ID browser grant id
     * @param correlationId       String request correlation id
     * @param clientId            String optional target SMART {@code client_id} binding
     * @return IssuedLaunch opaque token and expiration timestamp
     */
    @Transactional
    public IssuedLaunch createEhrLaunch(
            LoggedInInfo loggedInInfo,
            int demographicNo,
            String encounterId,
            String serviceRequestId,
            Long oneIdBrowserGrantId,
            String correlationId,
            String clientId) {
        String configuredBaseUrl = requireConfiguredIssuer();
        if (loggedInInfo == null || loggedInInfo.getLoggedInSecurity() == null
                || loggedInInfo.getLoggedInProviderNo() == null
                || loggedInInfo.getLoggedInProviderNo().isBlank()) {
            throw new SmartProtocolException(401, "login_required", "Authenticated clinician session is required");
        }
        if (demographicNo <= 0) {
            throw new SmartProtocolException(400, "invalid_request", "Valid patient context is required");
        }
        if (SmartPrivileges.isMergedChart(demographicMergedDao, demographicNo)
                || !SmartPrivileges.hasPatientChartAccess(securityInfoManager, loggedInInfo, demographicNo)
                || !SmartPrivileges.isInProgramDomain(
                        caseManagementManager, loggedInInfo.getLoggedInProviderNo(), demographicNo)) {
            recordAudit(loggedInInfo.getLoggedInProviderNo(), demographicNo, "SMART_LAUNCH_CREATE",
                    "DENIED", correlationId, "CHART_ACCESS_DENIED");
            throw new SmartProtocolException(403, "access_denied", "Clinician lacks chart authorization for patient");
        }

        // A client identifier is an exact binding. Never silently widen whitespace-only clientId to unbound.
        String boundClientId = null;
        if (clientId != null) {
            String trimmedClient = clientId.trim();
            if (trimmedClient.isEmpty() || trimmedClient.length() > 128) {
                throw new SmartProtocolException(400, "invalid_request", "Invalid SMART client identifier");
            }
            boundClientId = trimmedClient;
        }
        if (boundClientId != null && clientDao != null) {
            boolean enabledClient = clientDao.findByClientId(boundClientId)
                    .filter(SmartClient::isEnabled)
                    .isPresent();
            if (!enabledClient) {
                throw new SmartProtocolException(400, "unauthorized_client", "Unknown or disabled SMART client");
            }
        }

        Instant now = clock.instant();
        Instant expiresAt = now.plus(DEFAULT_LAUNCH_TTL);
        String rawToken = SmartSecretHasher.generateOpaqueToken();
        String tokenHash = SmartSecretHasher.sha256Hex(rawToken);
        String authMethod = oneIdBrowserGrantId != null
                ? SmartLaunchContext.AUTH_METHOD_ONEID_DIRECT
                : SmartLaunchContext.AUTH_METHOD_NATIVE_MFA;

        SmartLaunchContext ctx = new SmartLaunchContext();
        ctx.setLaunchTokenHash(tokenHash);
        ctx.setProviderNo(loggedInInfo.getLoggedInProviderNo());
        ctx.setSecurityNo(loggedInInfo.getLoggedInSecurity().getSecurityNo());
        ctx.setDemographicNo(demographicNo);
        ctx.setEncounterId(trimToNull(encounterId, 64));
        ctx.setServiceRequestId(trimToNull(serviceRequestId, 128));
        ctx.setClientId(boundClientId);
        ctx.setOneIdBrowserGrantId(oneIdBrowserGrantId);
        ctx.setAuthMethod(authMethod);
        ctx.setExpiresAt(expiresAt);
        ctx.setCreatedAt(now);
        ctx.setLastUpdateUser(loggedInInfo.getLoggedInProviderNo());
        ctx.setLastUpdateDate(now);
        launchContextDao.persist(ctx);

        if (auditService != null) {
            auditService.recordSuccess(loggedInInfo.getLoggedInProviderNo(), demographicNo, "SMART_LAUNCH_CREATE",
                    "CLINICIAN", boundClientId, correlationId, null);
        }
        return new IssuedLaunch(rawToken, expiresAt, configuredBaseUrl);
    }

    private void recordAudit(
            String providerNo,
            Integer demographicNo,
            String op,
            String outcome,
            String corrId,
            String errorCat) {
        if (auditService != null) {
            auditService.record(providerNo, demographicNo, op, "CLINICIAN", null, outcome, corrId, errorCat);
        }
    }

    /** Checks the SMART switch and validates the persisted issuer before a contextual caller publishes CMS context. */
    @Transactional(readOnly = true)
    public String requireConfiguredIssuer() {
        SmartPlatformConfig config = configDao.findSingleton().filter(SmartPlatformConfig::isSmartEnabled)
                .orElseThrow(() -> new SmartProtocolException(404, "not_found", "SMART EHR launch is disabled"));
        String configuredBaseUrl = trimToNull(config.getFhirBaseUrl(), 512);
        if (configuredBaseUrl == null) {
            throw new SmartProtocolException(503, "temporarily_unavailable", "FHIR base URL not configured");
        }
        try {
            var uri = ORIGIN_VALIDATOR.validateHttpsUri(configuredBaseUrl, "FHIR base URL");
            if (uri.getRawQuery() != null || !uri.getRawPath().matches(".*/fhir/r4/?")) {
                throw new SmartProtocolException(503, "temporarily_unavailable", "FHIR base URL is invalid");
            }
        } catch (SmartProtocolException invalid) {
            throw new SmartProtocolException(503, "temporarily_unavailable", "FHIR base URL is invalid");
        }
        return configuredBaseUrl.endsWith("/")
                ? configuredBaseUrl.substring(0, configuredBaseUrl.length() - 1)
                : configuredBaseUrl;
    }

    private static String trimToNull(String value, int maxLen) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() > maxLen ? trimmed.substring(0, maxLen) : trimmed;
    }
}

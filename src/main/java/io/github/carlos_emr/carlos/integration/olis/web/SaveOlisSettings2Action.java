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
package io.github.carlos_emr.carlos.integration.olis.web;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisConfigUpdateRequest;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisCredentialVaultException;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisCredentialVaultService;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisProviderPollStateDao;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7RequestingHic;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.model.OlisProviderPollState;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.Objects;
import org.apache.logging.log4j.Logger;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.annotation.Qualifier;

/**
 * {@code POST admin/olis/settings/save}: validates and persists OLIS configuration, encrypted
 * keystores/secrets via {@link OlisCredentialVaultService}, and optional provider/facility
 * polling targets, redirecting via validated PRG ({@code 303 See Other}) to
 * {@code /admin/olis/settings}.
 *
 * <p>While {@link OlisFeatureAvailability#isHl7TransportOffered()} says that the HL7 connection and
 * polling are not offered, a posted polling target is ignored and the vault service keeps the stored
 * HL7 and polling values and stores the HL7 switch as off.</p>
 *
 * @since 2026-12-20
 */
public class SaveOlisSettings2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;
    private static final Logger LOGGER = MiscUtils.getLogger();

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OlisFeatureAvailability featureAvailability;
    private final transient OlisCredentialVaultService vaultService;
    private final transient OlisProviderPollStateDao pollStateDao;
    private final transient ProviderDao providerDao;
    private final transient Clock clock;

    /**
     * Constructs the OLIS settings persistence action.
     *
     * @param securityInfoManager SecurityInfoManager RBAC privilege evaluator
     * @param featureAvailability OlisFeatureAvailability Ontario-region guard
     * @param vaultService        OlisCredentialVaultService encrypted credential vault service
     * @param pollStateDao        OlisProviderPollStateDao provider/clinic poll target DAO
     * @param providerDao         ProviderDao the providers whom a polling target can name
     * @param clock               Clock UTC clock
     */
    public SaveOlisSettings2Action(
            SecurityInfoManager securityInfoManager,
            OlisFeatureAvailability featureAvailability,
            OlisCredentialVaultService vaultService,
            OlisProviderPollStateDao pollStateDao,
            ProviderDao providerDao,
            @Qualifier("olisClock") Clock clock) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
        this.vaultService = Objects.requireNonNull(vaultService, "vaultService");
        this.pollStateDao = Objects.requireNonNull(pollStateDao, "pollStateDao");
        this.providerDao = Objects.requireNonNull(providerDao, "providerDao");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Validates {@code _admin.olis w}, POST method, Ontario region, persists OLIS config/vault
     * settings, and redirects via PRG.
     *
     * @return String {@link #NONE}
     * @throws IOException if writing an HTTP error fails
     */
    @Override
    public String execute() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, OlisPrivileges.ADMIN_OLIS, "w", null)) {
            throw new SecurityException("missing required sec object (" + OlisPrivileges.ADMIN_OLIS + ")");
        }
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            OlisWebReplies.sendError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!featureAvailability.isAvailable()) {
            OlisWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        try {
            OlisConfigUpdateRequest update = bindUpdateRequest(request);
            ValidatedPollTarget pollTarget = featureAvailability.isHl7TransportOffered()
                    ? parseAndValidatePollTarget(request) : null;
            vaultService.saveConfig(loggedInInfo, update);
            if (pollTarget != null) {
                persistPollTarget(pollTarget, loggedInInfo.getLoggedInProviderNo());
            }
            OlisWebReplies.sendValidatedPrgRedirect(request, response, "/admin/olis/settings?outcome=SAVED");
        } catch (RefusedPollTargetException refused) {
            OlisWebReplies.sendValidatedPrgRedirect(
                    request, response, "/admin/olis/settings?outcome=" + refused.outcome);
        } catch (OlisValidationException | OlisCredentialVaultException invalid) {
            LOGGER.warn("OLIS settings validation rejected: {}", invalid.getClass().getSimpleName());
            OlisWebReplies.sendValidatedPrgRedirect(request, response, "/admin/olis/settings?outcome=INVALID");
        }
        return NONE;
    }

    private static OlisConfigUpdateRequest bindUpdateRequest(HttpServletRequest request) {
        OlisConfigUpdateRequest req = new OlisConfigUpdateRequest();
        req.setEnabled(parseCheckbox(request.getParameter("enabled")));
        req.setFhirEnabled(parseCheckbox(request.getParameter("fhirEnabled")));
        req.setHl7SoapEnabled(parseCheckbox(request.getParameter("hl7SoapEnabled")));
        req.setFhirServiceCode(defaultIfBlank(request.getParameter("fhirServiceCode"),
                OlisConfig.DEFAULT_FHIR_SERVICE_CODE));
        req.setFhirEndpointPath(defaultIfBlank(request.getParameter("fhirEndpointPath"),
                OlisConfig.DEFAULT_FHIR_ENDPOINT_PATH));
        req.setSoapEndpointUrl(trimToNull(request.getParameter("soapEndpointUrl")));
        req.setSendingApplication(trimToNull(request.getParameter("sendingApplication")));
        req.setSendingFacility(trimToNull(request.getParameter("sendingFacility")));
        req.setHicId(trimToNull(request.getParameter("hicId")));
        req.setHicName(trimToNull(request.getParameter("hicName")));
        req.setPollIntervalMinutes(parseIntOrDefault(request.getParameter("pollIntervalMinutes"),
                OlisConfig.DEFAULT_POLL_INTERVAL_MINUTES));
        req.setConnectTimeoutSeconds(parseIntOrDefault(request.getParameter("connectTimeoutSeconds"),
                OlisConfig.DEFAULT_CONNECT_TIMEOUT_SECONDS));
        req.setReadTimeoutSeconds(parseIntOrDefault(request.getParameter("readTimeoutSeconds"),
                OlisConfig.DEFAULT_READ_TIMEOUT_SECONDS));
        req.setMaxResponseBytes(parseIntOrDefault(request.getParameter("maxResponseBytes"),
                OlisConfig.DEFAULT_MAX_RESPONSE_BYTES));
        req.setOutageAlertThreshold(parseIntOrDefault(request.getParameter("outageAlertThreshold"),
                OlisConfig.DEFAULT_OUTAGE_ALERT_THRESHOLD));
        req.setPcoiToolbarKey(defaultIfBlank(request.getParameter("pcoiToolbarKey"),
                OlisConfig.DEFAULT_PCOI_TOOLBAR_KEY));
        req.setFhirIssuerToolbarKey(defaultIfBlank(request.getParameter("fhirIssuerToolbarKey"),
                OlisConfig.DEFAULT_FHIR_ISSUER_TOOLBAR_KEY));
        req.setMtlsKeystoreBase64(trimToNull(request.getParameter("mtlsKeystoreBase64")));
        req.setMtlsPassword(trimToNull(request.getParameter("mtlsPassword")));
        req.setWssKeystoreBase64(trimToNull(request.getParameter("wssKeystoreBase64")));
        req.setWssPassword(trimToNull(request.getParameter("wssPassword")));
        req.setCustomClientSecret(trimToNull(request.getParameter("customClientSecret")));
        req.setClearCustomClientSecret(parseCheckbox(request.getParameter("clearCustomClientSecret")));
        req.setTruststorePem(trimToNull(request.getParameter("truststorePem")));
        return req;
    }

    private record ValidatedPollTarget(
            String scopeType, String licenseType, String licenseNumber, String providerNo, boolean enabled) {
    }

    /** A polling target that cannot be saved; the page explains the outcome to the administrator. */
    private static final class RefusedPollTargetException extends OlisValidationException {
        private static final long serialVersionUID = 1L;
        private final String outcome;

        private RefusedPollTargetException(String outcome) {
            super("Polling target refused: " + outcome);
            this.outcome = outcome;
        }
    }

    private ValidatedPollTarget parseAndValidatePollTarget(HttpServletRequest request) {
        String scopeType = trimToNull(request.getParameter("pollTargetScopeType"));
        String licenseType = trimToNull(request.getParameter("pollTargetLicenseType"));
        String licenseNumber = trimToNull(request.getParameter("pollTargetLicenseNumber"));
        String providerNo = trimToNull(request.getParameter("pollTargetProviderNo"));
        // The scope and the "enabled" box alone do not describe a target.
        if (licenseType == null && licenseNumber == null && providerNo == null) {
            return null;
        }
        boolean facility = OlisProviderPollState.SCOPE_FACILITY_Z06.equals(scopeType);
        if (scopeType == null || licenseNumber == null || (licenseType == null && !facility)) {
            throw new RefusedPollTargetException("TARGET_INCOMPLETE");
        }
        if (!facility && !OlisProviderPollState.SCOPE_PROVIDER_Z04.equals(scopeType)) {
            throw new OlisValidationException("Unsupported polling target scope type");
        }
        // OLIS refuses every query with a type that it does not define, so such a target would only raise alerts.
        licenseType = facility
                ? OlisProviderPollState.LICENSE_TYPE_FACILITY : OlisHl7RequestingHic.publishedLicenceType(licenseType);
        if (licenseType.isEmpty()) {
            throw new RefusedPollTargetException("TARGET_LICENSE_TYPE");
        }
        if (licenseNumber.length() > 64) {
            throw new OlisValidationException("Polling target identifier exceeds maximum column length");
        }
        if (facility && !OlisHl7RequestingHic.isOrganizationIdentifier(licenseNumber)) {
            throw new RefusedPollTargetException("TARGET_FACILITY_NUMBER");
        }
        requireProvider(providerNo, facility ? null : licenseNumber);
        return new ValidatedPollTarget(
                scopeType, licenseType, licenseNumber, providerNo,
                parseCheckbox(request.getParameter("pollTargetEnabled")));
    }

    /**
     * Every query names a person. An automatic one has nobody at the keyboard, so it takes the provider of the target,
     * or the one provider who has the licence number; without either, the query is never sent.
     */
    private void requireProvider(String providerNo, String licenseNumber) {
        if (providerNo != null) {
            if (providerDao.getActiveProviders().stream().noneMatch(active -> providerNo.equals(active.getProviderNo()))) {
                throw new RefusedPollTargetException("TARGET_PROVIDER_UNKNOWN");
            }
        } else if (licenseNumber == null || providerDao.getProviderByPractitionerNo(licenseNumber) == null) {
            throw new RefusedPollTargetException("TARGET_PROVIDER_REQUIRED");
        }
    }

    private void persistPollTarget(ValidatedPollTarget target, String actor) {
        OlisProviderPollState state = pollStateDao
                .findByTargetKey(target.scopeType(), target.licenseType(), target.licenseNumber())
                .orElseGet(OlisProviderPollState::new);
        state.setScopeType(target.scopeType());
        state.setLicenseType(target.licenseType());
        state.setLicenseNumber(target.licenseNumber());
        state.setProviderNo(target.providerNo());
        state.setEnabled(target.enabled());
        state.setLastUpdateUser(actor == null ? "SYSTEM" : actor);
        state.setLastUpdateDate(clock.instant());
        pollStateDao.saveOrUpdate(state);
    }

    private static boolean parseCheckbox(String raw) {
        if (raw == null) {
            return false;
        }
        String v = raw.trim().toLowerCase(java.util.Locale.ROOT);
        return "true".equals(v) || "on".equals(v) || "1".equals(v);
    }

    private static int parseIntOrDefault(String raw, int defaultVal) {
        if (raw == null || raw.isBlank()) {
            return defaultVal;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            throw new OlisValidationException("Invalid numeric configuration field");
        }
    }

    private static String defaultIfBlank(String raw, String fallback) {
        return (raw == null || raw.isBlank()) ? fallback : raw.trim();
    }

    private static String trimToNull(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}

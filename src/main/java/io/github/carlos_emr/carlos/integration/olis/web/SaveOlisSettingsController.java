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
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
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
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Objects;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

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
@PageController
public class SaveOlisSettingsController extends PageSupport {

    private static final long serialVersionUID = 1L;
    private static final Logger LOGGER = MiscUtils.getLogger();
    /** The first version of the OLIS interface specification is of August 2005. */
    private static final int FIRST_OLIS_YEAR = 2005;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OlisFeatureAvailability featureAvailability;
    private final ObjectProvider<OlisCredentialVaultService> vaultService;
    private final ObjectProvider<OlisProviderPollStateDao> pollStateDao;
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
    public SaveOlisSettingsController(
            SecurityInfoManager securityInfoManager,
            OlisFeatureAvailability featureAvailability,
            ObjectProvider<OlisCredentialVaultService> vaultService,
            ObjectProvider<OlisProviderPollStateDao> pollStateDao,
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
    @RequestMapping(path = "/admin/olis/settings/save", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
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
            OlisProviderPollState pollTarget = featureAvailability.isHl7TransportOffered()
                    ? readPollTarget(request) : null;
            vaultService.getObject().saveConfig(loggedInInfo, update);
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

    /** A polling target that cannot be saved; the page explains the outcome to the administrator. */
    private static final class RefusedPollTargetException extends OlisValidationException {
        private static final long serialVersionUID = 1L;
        private final String outcome;

        private RefusedPollTargetException(String outcome) {
            super("Polling target refused: " + outcome);
            this.outcome = outcome;
        }
    }

    /**
     * Reads the polling target of the form, a new one or one that is stored already, and checks that OLIS can be asked
     * for its reports. A stored target can always be switched off, whatever an earlier version accepted for it.
     *
     * @return OlisProviderPollState the target to store, or {@code null} when the form has none
     */
    private OlisProviderPollState readPollTarget(HttpServletRequest request) {
        String providerNo = trimToNull(request.getParameter("pollTargetProviderNo"));
        String start = trimToNull(request.getParameter("pollTargetStart"));
        boolean enabled = parseCheckbox(request.getParameter("pollTargetEnabled"));
        String storedId = trimToNull(request.getParameter("pollTargetId"));
        OlisProviderPollState target = storedId != null
                ? storedTarget(storedId) : enteredTarget(request, providerNo == null && start == null);
        if (target == null) {
            return null;
        }
        boolean facility = OlisProviderPollState.SCOPE_FACILITY_Z06.equals(target.getScopeType());
        boolean polled = enabled || target.getId() == null;
        // OLIS refuses every query with a type that it does not define, so such a target would only raise alerts.
        if (polled && !facility && OlisHl7RequestingHic.publishedLicenceType(target.getLicenseType()).isEmpty()) {
            throw new RefusedPollTargetException("TARGET_LICENSE_TYPE");
        }
        if (polled && facility && !OlisHl7RequestingHic.isOrganizationIdentifier(target.getLicenseNumber())) {
            throw new RefusedPollTargetException("TARGET_FACILITY_NUMBER");
        }
        if (polled || !Objects.equals(providerNo, target.getProviderNo())) {
            requireProvider(providerNo, facility ? null : target.getLicenseNumber());
        }
        if (start != null) {
            target.setLastPollTimestamp(parseStart(start));
            // The pointer continues an answer to the query with the earlier start.
            target.setContinuationPointer(null);
        } else if (polled && target.getLastPollTimestamp() == null) {
            throw new RefusedPollTargetException("TARGET_START_MISSING");
        }
        target.setProviderNo(providerNo);
        target.setEnabled(enabled);
        return target;
    }

    private OlisProviderPollState storedTarget(String rawId) {
        Integer id = OlisWebReplies.parsePositiveInt(rawId);
        OlisProviderPollState stored = id == null ? null : pollStateDao.getObject().find(Long.valueOf(id));
        if (stored == null) {
            throw new OlisValidationException("The polling target of the form does not exist");
        }
        return stored;
    }

    /** The target that scope, licence type and number describe; the scope alone does not describe one. */
    private OlisProviderPollState enteredTarget(HttpServletRequest request, boolean nothingElseEntered) {
        String scopeType = trimToNull(request.getParameter("pollTargetScopeType"));
        String licenseType = trimToNull(request.getParameter("pollTargetLicenseType"));
        String licenseNumber = trimToNull(request.getParameter("pollTargetLicenseNumber"));
        if (licenseType == null && licenseNumber == null && nothingElseEntered) {
            return null;
        }
        boolean facility = OlisProviderPollState.SCOPE_FACILITY_Z06.equals(scopeType);
        if (scopeType == null || licenseNumber == null || (licenseType == null && !facility)) {
            throw new RefusedPollTargetException("TARGET_INCOMPLETE");
        }
        if (!facility && !OlisProviderPollState.SCOPE_PROVIDER_Z04.equals(scopeType)) {
            throw new OlisValidationException("Unsupported polling target scope type");
        }
        if (licenseNumber.length() > 64) {
            throw new OlisValidationException("Polling target identifier exceeds maximum column length");
        }
        String storedType = facility
                ? OlisProviderPollState.LICENSE_TYPE_FACILITY : OlisHl7RequestingHic.publishedLicenceType(licenseType);
        return pollStateDao.getObject().findByTargetKey(scopeType, storedType, licenseNumber).orElseGet(() -> {
            OlisProviderPollState entered = new OlisProviderPollState();
            entered.setScopeType(scopeType);
            entered.setLicenseType(storedType);
            entered.setLicenseNumber(licenseNumber);
            return entered;
        });
    }

    /** A mistyped year would make every poll ask for centuries, month by month. */
    private Instant parseStart(String raw) {
        try {
            LocalDateTime clinicTime = LocalDateTime.parse(raw);
            Instant start = clinicTime.atZone(ZoneId.systemDefault()).toInstant();
            if (clinicTime.getYear() >= FIRST_OLIS_YEAR && !start.isAfter(clock.instant())) {
                return start;
            }
        } catch (DateTimeParseException notADateAndTime) {
            LOGGER.debug("The start of the polling target is not a date and time");
        }
        throw new RefusedPollTargetException("TARGET_START_INVALID");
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

    private void persistPollTarget(OlisProviderPollState target, String actor) {
        target.setLastUpdateUser(actor == null ? "SYSTEM" : actor);
        target.setLastUpdateDate(clock.instant());
        pollStateDao.getObject().saveOrUpdate(target);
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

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
package io.github.carlos_emr.carlos.integration.ereferral.web;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralPartnerCredentialService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartOriginValidator;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RedirectValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code POST /admin/ereferral/saveSettings}: POST-only admin mutator persisting validated
 * Ontario eReferral/eConsult configuration flags and HTTPS endpoint URLs ({@code _admin.ereferral w}).
 *
 * @since 2026-12-21
 */
@PageController
public class SaveEReferralSettingsController extends PageSupport {

    private static final long serialVersionUID = 1L;

    /** Result that shows the settings page again after a refused save. */
    private static final String INVALID = "invalid";

    private static final String REFUSED_ADDRESS = "ereferral.admin.error.address";

    private final transient SecurityInfoManager securityInfoManager;
    private final transient SmartFeatureAvailability availability;
    private final transient EReferralConfigDao configDao;
    private final transient EReferralMessageLogDao messageLogDao;
    private final transient EReferralPartnerCredentialService credentialService;
    private final transient SmartOriginValidator originValidator;
    private final transient SmartAuditService auditService;
    private final transient Clock clock;
    private transient TransactionTemplate transactionTemplate;

    @FormField
    private boolean enabled;
    @FormField
    private boolean directMessagingEnabled;
    @FormField
    private boolean contextualLaunchEnabled;
    @FormField
    private String fhirBaseUrl;
    @FormField
    private String pccgEndpointUrl;
    @FormField
    private String otnhubLaunchUrl;
    @FormField
    private String allowedPartnerOrigins;
    @FormField
    private int maxRetryAttempts = 5;
    @FormField
    private String partnerCredential;

    public SaveEReferralSettingsController(
            SecurityInfoManager securityInfoManager,
            SmartFeatureAvailability availability,
            EReferralConfigDao configDao,
            EReferralMessageLogDao messageLogDao,
            EReferralPartnerCredentialService credentialService,
            SmartOriginValidator originValidator,
            SmartAuditService auditService,
            @Qualifier("smartClock") Clock clock) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.availability = Objects.requireNonNull(availability, "availability");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.messageLogDao = Objects.requireNonNull(messageLogDao, "messageLogDao");
        this.credentialService = Objects.requireNonNull(credentialService, "credentialService");
        this.originValidator = originValidator != null ? originValidator : new SmartOriginValidator();
        this.auditService = auditService;
        this.clock = clock != null ? clock : Clock.systemUTC();
        PlatformTransactionManager txMgr = resolveOptionalBean(PlatformTransactionManager.class);
        this.transactionTemplate = txMgr != null ? new TransactionTemplate(txMgr) : null;
    }

    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.transactionTemplate = transactionManager != null ? new TransactionTemplate(transactionManager) : null;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public void setDirectMessagingEnabled(boolean directMessagingEnabled) {
        this.directMessagingEnabled = directMessagingEnabled;
    }

    public void setContextualLaunchEnabled(boolean contextualLaunchEnabled) {
        this.contextualLaunchEnabled = contextualLaunchEnabled;
    }

    public void setFhirBaseUrl(String fhirBaseUrl) {
        this.fhirBaseUrl = fhirBaseUrl;
    }

    public void setPccgEndpointUrl(String pccgEndpointUrl) {
        this.pccgEndpointUrl = pccgEndpointUrl;
    }

    public void setOtnhubLaunchUrl(String otnhubLaunchUrl) {
        this.otnhubLaunchUrl = otnhubLaunchUrl;
    }

    public void setAllowedPartnerOrigins(String allowedPartnerOrigins) {
        this.allowedPartnerOrigins = allowedPartnerOrigins;
    }

    public void setMaxRetryAttempts(int maxRetryAttempts) {
        this.maxRetryAttempts = maxRetryAttempts;
    }

    public void setPartnerCredential(String partnerCredential) {
        this.partnerCredential = partnerCredential;
    }

    @RequestMapping(path = "/admin/ereferral/saveSettings", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "invalid", view = "/WEB-INF/jsp/integration/ereferral/adminSettings.jsp")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.EREFERRAL_ADMIN, "w", null)) {
            throw new SecurityException("missing required sec object (" + SmartPrivileges.EREFERRAL_ADMIN + ")");
        }
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!availability.isOntarioBillingRegion()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        // Form field to the text key of the reason it was refused.
        Map<String, String> refused = new HashMap<>();
        checkAddress("fhirBaseUrl", fhirBaseUrl, refused);
        if ((contextualLaunchEnabled || directMessagingEnabled) && trimToNull(fhirBaseUrl) == null) {
            refused.put("fhirBaseUrl", "ereferral.admin.error.fhirBaseUrlRequired");
        }
        checkAddress("otnhubLaunchUrl", otnhubLaunchUrl, refused);
        if (pccgEndpointUrl != null && pccgEndpointUrl.trim().startsWith("/")) {
            refused.put("pccgEndpointUrl", "ereferral.admin.error.gatewayPath");
        } else {
            checkAddress("pccgEndpointUrl", pccgEndpointUrl, refused);
        }
        String normalizedAllowedOrigins = null;
        try {
            normalizedAllowedOrigins = validateOptionalAllowedOrigins(allowedPartnerOrigins);
        } catch (SmartProtocolException invalid) {
            refused.put("allowedPartnerOrigins", REFUSED_ADDRESS);
        }

        String credential = trimToNull(partnerCredential);
        String sealedCredential = null;
        if (credential != null) {
            // The credential travels in an HTTP header, which cannot carry spaces, line breaks or accents.
            if (!credential.matches("[\\x21-\\x7E]{1,8192}")) {
                refused.put("partnerCredential", "ereferral.admin.error.partnerCredentialInvalid");
            } else {
                try {
                    sealedCredential = credentialService.seal(credential);
                } catch (IllegalStateException noUsableKey) {
                    refused.put("partnerCredential", "ereferral.admin.error.partnerCredentialNotStored");
                }
            }
        } else if (directMessagingEnabled && !credentialService.isStored()) {
            refused.put("partnerCredential", "ereferral.admin.error.partnerCredentialRequired");
        }
        String actor = loggedInInfo.getLoggedInProviderNo();
        if (!refused.isEmpty()) {
            return showAgain(request, response, refused);
        }

        persistSettingsAtomically(loggedInInfo, normalizedAllowedOrigins, sealedCredential);

        if (auditService != null) {
            if (sealedCredential != null) {
                auditService.record(
                        actor, null,
                        "EREFERRAL_PARTNER_CREDENTIAL_STORED", "ADMIN", null,
                        "SUCCESS", UUID.randomUUID().toString(), null);
            }
            auditService.record(
                    actor, null,
                    "EREFERRAL_ADMIN_SETTINGS_SAVED", "ADMIN", null,
                    "SUCCESS", UUID.randomUUID().toString(), null);
        }

        redirectToSettings(request, response);
        return NONE;
    }

    /** Shows the form again with the entries, except the credential, and the reason beside each refused field. */
    private String showAgain(HttpServletRequest request, HttpServletResponse response, Map<String, String> refused) {
        EReferralConfig entries = new EReferralConfig();
        copyEntriesTo(entries);
        entries.setAllowedPartnerOrigins(allowedPartnerOrigins);
        ViewEReferralSettingsController.fillPage(
                request, entries, messageLogDao.findDeadLettered(50), credentialService.isStored(), true);
        request.setAttribute("ereferralSettingsErrors", refused);
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        return INVALID;
    }

    private void copyEntriesTo(EReferralConfig config) {
        config.setEnabled(enabled);
        config.setDirectMessagingEnabled(directMessagingEnabled);
        config.setContextualLaunchEnabled(contextualLaunchEnabled);
        // Not on the page: the events have no destination, and one that comes later needs a new decision.
        config.setCwmAnalyticsEnabled(false);
        config.setFhirBaseUrl(trimToNull(fhirBaseUrl));
        config.setPccgEndpointUrl(trimToNull(pccgEndpointUrl));
        config.setOtnhubLaunchUrl(trimToNull(otnhubLaunchUrl));
        config.setMaxRetryAttempts(Math.max(1, Math.min(maxRetryAttempts, 10)));
    }

    /** Every setting of the page but the credential, by its name. */
    private static Map<String, Object> settingsOf(EReferralConfig config) {
        Map<String, Object> settings = new LinkedHashMap<>();
        settings.put("enabled", config.isEnabled());
        settings.put("directMessagingEnabled", config.isDirectMessagingEnabled());
        settings.put("contextualLaunchEnabled", config.isContextualLaunchEnabled());
        settings.put("cwmAnalyticsEnabled", config.isCwmAnalyticsEnabled());
        settings.put("fhirBaseUrl", config.getFhirBaseUrl());
        settings.put("pccgEndpointUrl", config.getPccgEndpointUrl());
        settings.put("otnhubLaunchUrl", config.getOtnhubLaunchUrl());
        settings.put("allowedPartnerOrigins", config.getAllowedPartnerOrigins());
        settings.put("maxRetryAttempts", config.getMaxRetryAttempts());
        return settings;
    }

    /** The row is overwritten, so the log is what keeps the old value. A change that cannot be recorded is not made. */
    private static void recordChange(LoggedInInfo administrator, String setting, String change) {
        LogAction.addLogStrict(
                administrator, LogConst.UPDATE, LogConst.CON_EREFERRAL_SETTINGS, setting, null, change);
    }

    private void persistSettingsAtomically(LoggedInInfo administrator, String normalizedAllowedOrigins,
            String sealedCredential) {
        String actor = administrator.getLoggedInProviderNo();
        Runnable saveWork = () -> {
            Optional<EReferralConfig> existing = configDao.findSingletonForUpdate();
            if (existing.isEmpty()) {
                existing = configDao.findSingleton();
            }
            EReferralConfig config = existing.orElseGet(() -> {
                EReferralConfig created = new EReferralConfig();
                created.setId(EReferralConfig.SINGLETON_ID);
                return created;
            });
            Map<String, Object> before = settingsOf(config);
            copyEntriesTo(config);
            config.setAllowedPartnerOrigins(normalizedAllowedOrigins);
            config.setLastUpdateUser(actor);
            config.setLastUpdateDate(clock.instant());
            configDao.saveOrUpdate(config);
            settingsOf(config).forEach((setting, value) -> {
                if (!Objects.equals(before.get(setting), value)) {
                    recordChange(administrator, setting, before.get(setting) + " -> " + value);
                }
            });
            if (sealedCredential != null) {
                recordChange(administrator, "partnerCredential", credentialService.isStored()
                        ? "replaced, the values are not recorded" : "entered, the value is not recorded");
                credentialService.store(sealedCredential, actor);
            }
        };
        if (transactionTemplate != null) {
            transactionTemplate.executeWithoutResult(status -> saveWork.run());
        } else {
            saveWork.run();
        }
    }

    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT",
            justification = "Same-application context-relative redirect to fixed eReferral settings route validated by RedirectValidationUtils")
    private static void redirectToSettings(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        String ctx = request.getContextPath() != null ? request.getContextPath() : "";
        String target = ctx + "/admin/ereferral/viewSettings?saved=1";
        if (!RedirectValidationUtils.isValidRelativeRedirect(target)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", target);
    }

    private static <T> T resolveOptionalBean(Class<T> type) {
        try {
            return SpringUtils.getBean(type);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private void checkAddress(String field, String address, Map<String, String> refused) {
        if (trimToNull(address) == null) {
            return;
        }
        try {
            var validated = originValidator.validateHttpsUri(address.trim(), field);
            if ("pccgEndpointUrl".equals(field) && validated.getRawQuery() != null) {
                refused.put(field, REFUSED_ADDRESS);
            }
        } catch (SmartProtocolException invalid) {
            refused.put(field, REFUSED_ADDRESS);
        }
    }

    private String validateOptionalAllowedOrigins(String raw) {
        String trimmed = trimToNull(raw);
        if (trimmed == null) {
            return null;
        }
        String[] tokens = trimmed.split("[\\s,;]+");
        java.util.List<String> canonical = new java.util.ArrayList<>();
        for (String token : tokens) {
            if (token.isBlank()) {
                continue;
            }
            java.net.URI validated = originValidator.validateHttpsUri(token.trim(), "allowed_partner_origins");
            canonical.add(originValidator.canonicalOrigin(validated));
        }
        return canonical.isEmpty() ? null : String.join("\n", canonical);
    }

    private static String trimToNull(String raw) {
        return (raw == null || raw.isBlank()) ? null : raw.trim();
    }
}

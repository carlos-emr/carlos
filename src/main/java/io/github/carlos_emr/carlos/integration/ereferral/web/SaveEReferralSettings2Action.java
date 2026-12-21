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

import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartOriginValidator;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.Objects;
import java.util.UUID;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.annotation.Qualifier;

/**
 * {@code POST /admin/ereferral/saveSettings}: POST-only admin mutator persisting validated
 * Ontario eReferral/eConsult configuration flags and HTTPS endpoint URLs ({@code _admin.ereferral w}).
 *
 * @since 2026-12-21
 */
public class SaveEReferralSettings2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient SmartFeatureAvailability availability;
    private final transient SmartPlatformConfigDao configDao;
    private final transient SmartOriginValidator originValidator;
    private final transient SmartAuditService auditService;
    private final transient Clock clock;

    private boolean enabled;
    private boolean smartEnabled;
    private boolean directMessagingEnabled;
    private boolean contextualLaunchEnabled;
    private boolean cwmAnalyticsEnabled;
    private String fhirBaseUrl;
    private String pccgEndpointUrl;
    private String otnhubLaunchUrl;
    private String allowedPartnerOrigins;
    private int maxRetryAttempts = 5;

    public SaveEReferralSettings2Action(
            SecurityInfoManager securityInfoManager,
            SmartFeatureAvailability availability,
            SmartPlatformConfigDao configDao,
            SmartOriginValidator originValidator,
            SmartAuditService auditService,
            @Qualifier("smartClock") Clock clock) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.availability = Objects.requireNonNull(availability, "availability");
        this.configDao = Objects.requireNonNull(configDao, "configDao");
        this.originValidator = originValidator != null ? originValidator : new SmartOriginValidator();
        this.auditService = auditService;
        this.clock = clock != null ? clock : Clock.systemUTC();
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public void setSmartEnabled(boolean smartEnabled) {
        this.smartEnabled = smartEnabled;
    }

    public void setDirectMessagingEnabled(boolean directMessagingEnabled) {
        this.directMessagingEnabled = directMessagingEnabled;
    }

    public void setContextualLaunchEnabled(boolean contextualLaunchEnabled) {
        this.contextualLaunchEnabled = contextualLaunchEnabled;
    }

    public void setCwmAnalyticsEnabled(boolean cwmAnalyticsEnabled) {
        this.cwmAnalyticsEnabled = cwmAnalyticsEnabled;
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

    @Override
    public String execute() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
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

        String normalizedPccg;
        String normalizedAllowedOrigins;
        try {
            validateOptionalHttps(fhirBaseUrl, "fhir_base_url");
            validateOptionalHttps(otnhubLaunchUrl, "otnhub_launch_url");
            normalizedPccg = validateOptionalPccgEndpoint(pccgEndpointUrl);
            normalizedAllowedOrigins = validateOptionalAllowedOrigins(allowedPartnerOrigins);
        } catch (io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException invalid) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        SmartPlatformConfig config = configDao.findSingleton().orElseGet(() -> {
            SmartPlatformConfig created = new SmartPlatformConfig();
            created.setId(SmartPlatformConfig.SINGLETON_ID);
            return created;
        });
        config.setEnabled(enabled);
        config.setSmartEnabled(smartEnabled);
        config.setDirectMessagingEnabled(directMessagingEnabled);
        config.setContextualLaunchEnabled(contextualLaunchEnabled);
        config.setCwmAnalyticsEnabled(cwmAnalyticsEnabled);
        config.setFhirBaseUrl(trimToNull(fhirBaseUrl));
        config.setPccgEndpointUrl(normalizedPccg);
        config.setOtnhubLaunchUrl(trimToNull(otnhubLaunchUrl));
        config.setAllowedPartnerOrigins(normalizedAllowedOrigins);
        config.setMaxRetryAttempts(Math.max(1, Math.min(maxRetryAttempts, 10)));
        config.setLastUpdateUser(loggedInInfo.getLoggedInProviderNo());
        config.setLastUpdateDate(clock.instant());
        configDao.merge(config);

        if (auditService != null) {
            auditService.record(
                    loggedInInfo.getLoggedInProviderNo(), null,
                    "EREFERRAL_ADMIN_SETTINGS_SAVED", "ADMIN", null,
                    "SUCCESS", UUID.randomUUID().toString(), null);
        }

        String ctx = request.getContextPath() != null ? request.getContextPath() : "";
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", ctx + "/admin/ereferral/viewSettings?saved=1");
        return NONE;
    }

    private void validateOptionalHttps(String url, String fieldName) {
        if (url != null && !url.isBlank()) {
            originValidator.validateHttpsUri(url.trim(), fieldName);
        }
    }

    private String validateOptionalPccgEndpoint(String raw) {
        String trimmed = trimToNull(raw);
        if (trimmed == null) {
            return null;
        }
        if (trimmed.startsWith("/")) {
            if (trimmed.startsWith("//")
                    || trimmed.contains("..")
                    || !trimmed.matches("^/[A-Za-z0-9._~:/@!$&'()*+,;=-]{1,500}$")) {
                throw new io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException(
                        400, "invalid_request", "Invalid relative pccg_endpoint_url path");
            }
            return trimmed;
        }
        originValidator.validateHttpsUri(trimmed, "pccg_endpoint_url");
        return trimmed;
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

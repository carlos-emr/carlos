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
package io.github.carlos_emr.carlos.integration.ereferral.service;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores the settings of eReferral, the credential of the partner and what the log says about the change: all of it
 * or nothing.
 *
 * @since 2026-12-31
 */
@Service
@Lazy
public class EReferralSettingsService {

    private final EReferralConfigDao settings;
    private final EReferralPartnerCredentialService credentials;
    private final SmartAuditService audit;
    private final Clock clock;

    public EReferralSettingsService(EReferralConfigDao settings, EReferralPartnerCredentialService credentials,
            SmartAuditService audit, @Qualifier("smartClock") Clock clock) {
        this.settings = settings;
        this.credentials = credentials;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * @param entered          the checked settings
     * @param sealedCredential the new credential, encrypted, or {@code null} to keep the stored one
     */
    @Transactional
    public void save(EReferralConfig entered, String sealedCredential, LoggedInInfo administrator) {
        String actor = administrator.getLoggedInProviderNo();
        EReferralConfig stored = settings.findSingletonForUpdate().orElseGet(EReferralConfig::new);
        Map<String, Object> before = settingsOf(stored);
        stored.setEnabled(entered.isEnabled());
        stored.setDirectMessagingEnabled(entered.isDirectMessagingEnabled());
        stored.setContextualLaunchEnabled(entered.isContextualLaunchEnabled());
        // Not on the page: the events have no destination, and one that comes later needs a new decision.
        stored.setCwmAnalyticsEnabled(false);
        stored.setFhirBaseUrl(entered.getFhirBaseUrl());
        stored.setPccgEndpointUrl(entered.getPccgEndpointUrl());
        stored.setOtnhubLaunchUrl(entered.getOtnhubLaunchUrl());
        stored.setAllowedPartnerOrigins(entered.getAllowedPartnerOrigins());
        stored.setMaxRetryAttempts(entered.getMaxRetryAttempts());
        stored.setLastUpdateUser(actor);
        stored.setLastUpdateDate(clock.instant());
        settings.saveOrUpdate(stored);
        settingsOf(stored).forEach((setting, value) -> {
            if (!Objects.equals(before.get(setting), value)) {
                recordChange(administrator, setting, before.get(setting) + " -> " + value);
            }
        });
        if (sealedCredential != null) {
            recordChange(administrator, "partnerCredential", credentials.isStored()
                    ? "replaced, the values are not recorded" : "entered, the value is not recorded");
            credentials.store(sealedCredential, actor);
            recordEvent(actor, "EREFERRAL_PARTNER_CREDENTIAL_STORED");
        }
        recordEvent(actor, "EREFERRAL_ADMIN_SETTINGS_SAVED");
    }

    /** Every setting of the page but the credential, by its name. */
    private static Map<String, Object> settingsOf(EReferralConfig config) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("enabled", config.isEnabled());
        values.put("directMessagingEnabled", config.isDirectMessagingEnabled());
        values.put("contextualLaunchEnabled", config.isContextualLaunchEnabled());
        values.put("cwmAnalyticsEnabled", config.isCwmAnalyticsEnabled());
        values.put("fhirBaseUrl", config.getFhirBaseUrl());
        values.put("pccgEndpointUrl", config.getPccgEndpointUrl());
        values.put("otnhubLaunchUrl", config.getOtnhubLaunchUrl());
        values.put("allowedPartnerOrigins", config.getAllowedPartnerOrigins());
        values.put("maxRetryAttempts", config.getMaxRetryAttempts());
        return values;
    }

    /** The row is overwritten, so the log is what keeps the old value. A change that cannot be recorded is not made. */
    private static void recordChange(LoggedInInfo administrator, String setting, String change) {
        LogAction.addLogStrict(
                administrator, LogConst.UPDATE, LogConst.CON_EREFERRAL_SETTINGS, setting, null, change);
    }

    private void recordEvent(String actor, String event) {
        audit.recordInTransaction(
                actor, null, event, "ADMIN", null, "SUCCESS", UUID.randomUUID().toString(), null);
    }
}

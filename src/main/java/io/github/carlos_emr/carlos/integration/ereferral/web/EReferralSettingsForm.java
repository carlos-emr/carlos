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

import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;

import org.apache.commons.lang3.StringUtils;

/**
 * The settings of eReferral as the administrator enters them.
 *
 * @param partnerCredential a new credential of the partner; empty to keep the stored one
 * @since 2026-12-31
 */
public record EReferralSettingsForm(boolean enabled, boolean directMessagingEnabled, boolean contextualLaunchEnabled,
        String fhirBaseUrl, String pccgEndpointUrl, String otnhubLaunchUrl, String allowedPartnerOrigins,
        Integer maxRetryAttempts, String partnerCredential) {

    private static final int USUAL_RETRIES = 5;
    private static final int MOST_RETRIES = 10;

    /** The entries as settings, without the credential: a page never shows it again. */
    EReferralConfig toSettings() {
        EReferralConfig settings = new EReferralConfig();
        settings.setEnabled(enabled);
        settings.setDirectMessagingEnabled(directMessagingEnabled);
        settings.setContextualLaunchEnabled(contextualLaunchEnabled);
        settings.setFhirBaseUrl(StringUtils.trimToNull(fhirBaseUrl));
        settings.setPccgEndpointUrl(StringUtils.trimToNull(pccgEndpointUrl));
        settings.setOtnhubLaunchUrl(StringUtils.trimToNull(otnhubLaunchUrl));
        settings.setAllowedPartnerOrigins(allowedPartnerOrigins);
        settings.setMaxRetryAttempts(maxRetryAttempts == null
                ? USUAL_RETRIES : Math.clamp(maxRetryAttempts, 1, MOST_RETRIES));
        return settings;
    }

    /** Names no value: the form carries a credential. */
    @Override
    public String toString() {
        return "EReferralSettingsForm";
    }
}

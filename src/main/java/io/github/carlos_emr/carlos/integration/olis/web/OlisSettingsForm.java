/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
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

import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisConfigUpdateRequest;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import org.apache.commons.lang3.StringUtils;

/**
 * The settings of OLIS as the administration page sends them. A password, a key store or a client secret that is left
 * empty stays as it is stored; the page never gets one back.
 *
 * @param clearCustomClientSecret forget the stored client secret
 */
public record OlisSettingsForm(boolean enabled, boolean fhirEnabled, boolean hl7SoapEnabled, String fhirServiceCode,
                               String fhirEndpointPath, String soapEndpointUrl, String sendingApplication,
                               String sendingFacility, String hicId, String hicName, String pollIntervalMinutes,
                               String connectTimeoutSeconds, String readTimeoutSeconds, String maxResponseBytes,
                               String outageAlertThreshold, String pcoiToolbarKey, String fhirIssuerToolbarKey,
                               String mtlsKeystoreBase64, String mtlsPassword, String wssKeystoreBase64,
                               String wssPassword, String customClientSecret, boolean clearCustomClientSecret,
                               String truststorePem) {

    /**
     * What is to be stored: an empty field is the value CARLOS comes with, or none.
     *
     * @throws OlisValidationException if a number cannot be read
     */
    OlisConfigUpdateRequest toUpdate() {
        OlisConfigUpdateRequest update = new OlisConfigUpdateRequest();
        update.setEnabled(enabled);
        update.setFhirEnabled(fhirEnabled);
        update.setHl7SoapEnabled(hl7SoapEnabled);
        update.setFhirServiceCode(defaultIfBlank(fhirServiceCode,
                OlisConfig.DEFAULT_FHIR_SERVICE_CODE));
        update.setFhirEndpointPath(defaultIfBlank(fhirEndpointPath,
                OlisConfig.DEFAULT_FHIR_ENDPOINT_PATH));
        update.setSoapEndpointUrl(StringUtils.trimToNull(soapEndpointUrl));
        update.setSendingApplication(StringUtils.trimToNull(sendingApplication));
        update.setSendingFacility(StringUtils.trimToNull(sendingFacility));
        update.setHicId(StringUtils.trimToNull(hicId));
        update.setHicName(StringUtils.trimToNull(hicName));
        update.setPollIntervalMinutes(parseIntOrDefault(pollIntervalMinutes,
                OlisConfig.DEFAULT_POLL_INTERVAL_MINUTES));
        update.setConnectTimeoutSeconds(parseIntOrDefault(connectTimeoutSeconds,
                OlisConfig.DEFAULT_CONNECT_TIMEOUT_SECONDS));
        update.setReadTimeoutSeconds(parseIntOrDefault(readTimeoutSeconds,
                OlisConfig.DEFAULT_READ_TIMEOUT_SECONDS));
        update.setMaxResponseBytes(parseIntOrDefault(maxResponseBytes,
                OlisConfig.DEFAULT_MAX_RESPONSE_BYTES));
        update.setOutageAlertThreshold(parseIntOrDefault(outageAlertThreshold,
                OlisConfig.DEFAULT_OUTAGE_ALERT_THRESHOLD));
        update.setPcoiToolbarKey(defaultIfBlank(pcoiToolbarKey,
                OlisConfig.DEFAULT_PCOI_TOOLBAR_KEY));
        update.setFhirIssuerToolbarKey(defaultIfBlank(fhirIssuerToolbarKey,
                OlisConfig.DEFAULT_FHIR_ISSUER_TOOLBAR_KEY));
        update.setMtlsKeystoreBase64(StringUtils.trimToNull(mtlsKeystoreBase64));
        update.setMtlsPassword(StringUtils.trimToNull(mtlsPassword));
        update.setWssKeystoreBase64(StringUtils.trimToNull(wssKeystoreBase64));
        update.setWssPassword(StringUtils.trimToNull(wssPassword));
        update.setCustomClientSecret(StringUtils.trimToNull(customClientSecret));
        update.setClearCustomClientSecret(clearCustomClientSecret);
        update.setTruststorePem(StringUtils.trimToNull(truststorePem));
        return update;
    }

    private static int parseIntOrDefault(String raw, int defaultVal) {
        if (raw == null || raw.isBlank()) {
            return defaultVal;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException _) {
            throw new OlisValidationException("Invalid numeric configuration field");
        }
    }

    private static String defaultIfBlank(String raw, String fallback) {
        return (raw == null || raw.isBlank()) ? fallback : raw.trim();
    }
}

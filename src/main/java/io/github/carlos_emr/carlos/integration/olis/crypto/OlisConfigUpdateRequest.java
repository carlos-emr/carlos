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
package io.github.carlos_emr.carlos.integration.olis.crypto;

import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;

/**
 * Administrative configuration and credential update payload accepted by
 * {@link OlisCredentialVaultService}.
 *
 * <p>{@link #toString()} strictly redacts all keystore payloads, passwords, and secrets.</p>
 *
 * @since 2026-12-20
 */
public class OlisConfigUpdateRequest {

    private boolean enabled;
    private boolean fhirEnabled;
    private boolean hl7SoapEnabled;
    private String fhirServiceCode = OlisConfig.DEFAULT_FHIR_SERVICE_CODE;
    private String fhirEndpointPath = OlisConfig.DEFAULT_FHIR_ENDPOINT_PATH;
    private String soapEndpointUrl;
    private String sendingApplication;
    private String sendingFacility;
    private String hicId;
    private String hicName;
    private int pollIntervalMinutes = OlisConfig.DEFAULT_POLL_INTERVAL_MINUTES;
    private int connectTimeoutSeconds = OlisConfig.DEFAULT_CONNECT_TIMEOUT_SECONDS;
    private int readTimeoutSeconds = OlisConfig.DEFAULT_READ_TIMEOUT_SECONDS;
    private int maxResponseBytes = OlisConfig.DEFAULT_MAX_RESPONSE_BYTES;
    private int outageAlertThreshold = OlisConfig.DEFAULT_OUTAGE_ALERT_THRESHOLD;
    private String pcoiToolbarKey = OlisConfig.DEFAULT_PCOI_TOOLBAR_KEY;
    private String fhirIssuerToolbarKey = OlisConfig.DEFAULT_FHIR_ISSUER_TOOLBAR_KEY;
    private String mtlsKeystoreBase64;
    private String mtlsPassword;
    private String wssKeystoreBase64;
    private String wssPassword;
    private String customClientSecret;
    private boolean clearCustomClientSecret;
    private String truststorePem;

    /** Default constructor. */
    public OlisConfigUpdateRequest() {
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isFhirEnabled() {
        return fhirEnabled;
    }

    public void setFhirEnabled(boolean fhirEnabled) {
        this.fhirEnabled = fhirEnabled;
    }

    public boolean isHl7SoapEnabled() {
        return hl7SoapEnabled;
    }

    public void setHl7SoapEnabled(boolean hl7SoapEnabled) {
        this.hl7SoapEnabled = hl7SoapEnabled;
    }

    public String getFhirServiceCode() {
        return fhirServiceCode;
    }

    public void setFhirServiceCode(String fhirServiceCode) {
        this.fhirServiceCode = fhirServiceCode;
    }

    public String getFhirEndpointPath() {
        return fhirEndpointPath;
    }

    public void setFhirEndpointPath(String fhirEndpointPath) {
        this.fhirEndpointPath = fhirEndpointPath;
    }

    public String getSoapEndpointUrl() {
        return soapEndpointUrl;
    }

    public void setSoapEndpointUrl(String soapEndpointUrl) {
        this.soapEndpointUrl = soapEndpointUrl;
    }

    public String getSendingApplication() {
        return sendingApplication;
    }

    public void setSendingApplication(String sendingApplication) {
        this.sendingApplication = sendingApplication;
    }

    public String getSendingFacility() {
        return sendingFacility;
    }

    public void setSendingFacility(String sendingFacility) {
        this.sendingFacility = sendingFacility;
    }

    public String getHicId() {
        return hicId;
    }

    public void setHicId(String hicId) {
        this.hicId = hicId;
    }

    public String getHicName() {
        return hicName;
    }

    public void setHicName(String hicName) {
        this.hicName = hicName;
    }

    public int getPollIntervalMinutes() {
        return pollIntervalMinutes;
    }

    public void setPollIntervalMinutes(int pollIntervalMinutes) {
        this.pollIntervalMinutes = pollIntervalMinutes;
    }

    public int getConnectTimeoutSeconds() {
        return connectTimeoutSeconds;
    }

    public void setConnectTimeoutSeconds(int connectTimeoutSeconds) {
        this.connectTimeoutSeconds = connectTimeoutSeconds;
    }

    public int getReadTimeoutSeconds() {
        return readTimeoutSeconds;
    }

    public void setReadTimeoutSeconds(int readTimeoutSeconds) {
        this.readTimeoutSeconds = readTimeoutSeconds;
    }

    public int getMaxResponseBytes() {
        return maxResponseBytes;
    }

    public void setMaxResponseBytes(int maxResponseBytes) {
        this.maxResponseBytes = maxResponseBytes;
    }

    public int getOutageAlertThreshold() {
        return outageAlertThreshold;
    }

    public void setOutageAlertThreshold(int outageAlertThreshold) {
        this.outageAlertThreshold = outageAlertThreshold;
    }

    public String getPcoiToolbarKey() {
        return pcoiToolbarKey;
    }

    public void setPcoiToolbarKey(String pcoiToolbarKey) {
        this.pcoiToolbarKey = pcoiToolbarKey;
    }

    public String getFhirIssuerToolbarKey() {
        return fhirIssuerToolbarKey;
    }

    public void setFhirIssuerToolbarKey(String fhirIssuerToolbarKey) {
        this.fhirIssuerToolbarKey = fhirIssuerToolbarKey;
    }

    public String getMtlsKeystoreBase64() {
        return mtlsKeystoreBase64;
    }

    public void setMtlsKeystoreBase64(String mtlsKeystoreBase64) {
        this.mtlsKeystoreBase64 = mtlsKeystoreBase64;
    }

    public String getMtlsPassword() {
        return mtlsPassword;
    }

    public void setMtlsPassword(String mtlsPassword) {
        this.mtlsPassword = mtlsPassword;
    }

    public String getWssKeystoreBase64() {
        return wssKeystoreBase64;
    }

    public void setWssKeystoreBase64(String wssKeystoreBase64) {
        this.wssKeystoreBase64 = wssKeystoreBase64;
    }

    public String getWssPassword() {
        return wssPassword;
    }

    public void setWssPassword(String wssPassword) {
        this.wssPassword = wssPassword;
    }

    public String getCustomClientSecret() {
        return customClientSecret;
    }

    public void setCustomClientSecret(String customClientSecret) {
        this.customClientSecret = customClientSecret;
    }

    public boolean isClearCustomClientSecret() {
        return clearCustomClientSecret;
    }

    public void setClearCustomClientSecret(boolean clearCustomClientSecret) {
        this.clearCustomClientSecret = clearCustomClientSecret;
    }

    public String getTruststorePem() {
        return truststorePem;
    }

    public void setTruststorePem(String truststorePem) {
        this.truststorePem = truststorePem;
    }

    @Override
    public String toString() {
        return "OlisConfigUpdateRequest{"
                + "enabled=" + enabled
                + ", fhirEnabled=" + fhirEnabled
                + ", hl7SoapEnabled=" + hl7SoapEnabled
                + ", fhirServiceCode='" + fhirServiceCode + '\''
                + ", pollIntervalMinutes=" + pollIntervalMinutes
                + ", mtlsKeystore=<REDACTED>, wssKeystore=<REDACTED>, customClientSecret=<REDACTED>"
                + '}';
    }
}

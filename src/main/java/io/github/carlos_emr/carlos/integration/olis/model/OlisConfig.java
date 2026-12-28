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
package io.github.carlos_emr.carlos.integration.olis.model;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Singleton OntarioMD OLIS configuration and encrypted credential vault row mapped to
 * {@code olis_config} (primary key {@link #SINGLETON_ID}).
 *
 * <p>All sensitive cryptographic material ({@code encryptedMtlsKeystore},
 * {@code encryptedMtlsPassword}, {@code encryptedWssKeystore}, {@code encryptedWssPassword},
 * {@code encryptedClientSecret}) is stored strictly as authenticated
 * {@link io.github.carlos_emr.carlos.utility.EncryptionUtils} ciphertexts and omitted from
 * {@link #toString()}.</p>
 *
 * @since 2026-12-20
 */
@Entity
@Table(name = "olis_config")
public class OlisConfig extends AbstractModel<Integer> {

    private static final long serialVersionUID = 1L;

    /** Primary key of the singleton configuration row. */
    public static final Integer SINGLETON_ID = Integer.valueOf(1);

    /** Default ONE Access Gateway service code for OLIS FHIR R4 queries. */
    public static final String DEFAULT_FHIR_SERVICE_CODE = "OLIS";

    /** Default relative FHIR R4 endpoint path for DiagnosticReport queries. */
    public static final String DEFAULT_FHIR_ENDPOINT_PATH = "/DiagnosticReport";

    /** Default polling interval in minutes. */
    public static final int DEFAULT_POLL_INTERVAL_MINUTES = 30;

    /** Default HTTP/SOAP connect timeout in seconds. */
    public static final int DEFAULT_CONNECT_TIMEOUT_SECONDS = 10;

    /** Default HTTP/SOAP read timeout in seconds. */
    public static final int DEFAULT_READ_TIMEOUT_SECONDS = 45;

    /** Default maximum response payload ceiling in bytes (10 MiB). */
    public static final int DEFAULT_MAX_RESPONSE_BYTES = 10 * 1024 * 1024;

    /** Default consecutive poll failures before raising a {@code POLL_OUTAGE} alert. */
    public static final int DEFAULT_OUTAGE_ALERT_THRESHOLD = 3;

    /** Default ONE ID toolbar key carrying the PCOI consent viewlet URL. */
    public static final String DEFAULT_PCOI_TOOLBAR_KEY = "PCOI_url";

    /** Default ONE ID toolbar key carrying the FHIR issuer URL. */
    public static final String DEFAULT_FHIR_ISSUER_TOOLBAR_KEY = "FHIR_iss";

    @Id
    private Integer id = SINGLETON_ID;

    @Column(name = "enabled", nullable = false)
    private boolean enabled;

    @Column(name = "fhir_enabled", nullable = false)
    private boolean fhirEnabled;

    @Column(name = "hl7_soap_enabled", nullable = false)
    private boolean hl7SoapEnabled;

    @Column(name = "fhir_service_code", nullable = false, length = 32)
    private String fhirServiceCode = DEFAULT_FHIR_SERVICE_CODE;

    @Column(name = "fhir_endpoint_path", nullable = false, length = 255)
    private String fhirEndpointPath = DEFAULT_FHIR_ENDPOINT_PATH;

    @Column(name = "soap_endpoint_url", length = 512)
    private String soapEndpointUrl;

    @Column(name = "sending_application", length = 64)
    private String sendingApplication;

    @Column(name = "sending_facility", length = 64)
    private String sendingFacility;

    @Column(name = "hic_id", length = 64)
    private String hicId;

    @Column(name = "hic_name", length = 128)
    private String hicName;

    @Column(name = "poll_interval_minutes", nullable = false)
    private int pollIntervalMinutes = DEFAULT_POLL_INTERVAL_MINUTES;

    @Column(name = "connect_timeout_seconds", nullable = false)
    private int connectTimeoutSeconds = DEFAULT_CONNECT_TIMEOUT_SECONDS;

    @Column(name = "read_timeout_seconds", nullable = false)
    private int readTimeoutSeconds = DEFAULT_READ_TIMEOUT_SECONDS;

    @Column(name = "max_response_bytes", nullable = false)
    private int maxResponseBytes = DEFAULT_MAX_RESPONSE_BYTES;

    @Column(name = "outage_alert_threshold", nullable = false)
    private int outageAlertThreshold = DEFAULT_OUTAGE_ALERT_THRESHOLD;

    @Column(name = "consecutive_failure_count", nullable = false)
    private int consecutiveFailureCount;

    @Column(name = "encrypted_mtls_keystore", columnDefinition = "MEDIUMTEXT")
    private String encryptedMtlsKeystore;

    @Column(name = "encrypted_mtls_password", columnDefinition = "TEXT")
    private String encryptedMtlsPassword;

    @Column(name = "encrypted_wss_keystore", columnDefinition = "MEDIUMTEXT")
    private String encryptedWssKeystore;

    @Column(name = "encrypted_wss_password", columnDefinition = "TEXT")
    private String encryptedWssPassword;

    @Column(name = "encrypted_client_secret", columnDefinition = "TEXT")
    private String encryptedClientSecret;

    @Column(name = "truststore_pem", columnDefinition = "MEDIUMTEXT")
    private String truststorePem;

    @Column(name = "pcoi_toolbar_key", nullable = false, length = 64)
    private String pcoiToolbarKey = DEFAULT_PCOI_TOOLBAR_KEY;

    @Column(name = "fhir_issuer_toolbar_key", nullable = false, length = 64)
    private String fhirIssuerToolbarKey = DEFAULT_FHIR_ISSUER_TOOLBAR_KEY;

    @Column(name = "last_success_at")
    private Instant lastSuccessAt;

    @Column(name = "last_failure_at")
    private Instant lastFailureAt;

    @Column(name = "last_failure_category", length = 64)
    private String lastFailureCategory;

    @Column(name = "lastUpdateUser", length = 16)
    private String lastUpdateUser;

    @Column(name = "lastUpdateDate", nullable = false)
    private Instant lastUpdateDate;

    /** Default JPA constructor. */
    public OlisConfig() {
        // Required by JPA
    }

    @Override
    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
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

    public int getConsecutiveFailureCount() {
        return consecutiveFailureCount;
    }

    public void setConsecutiveFailureCount(int consecutiveFailureCount) {
        this.consecutiveFailureCount = consecutiveFailureCount;
    }

    public String getEncryptedMtlsKeystore() {
        return encryptedMtlsKeystore;
    }

    public void setEncryptedMtlsKeystore(String encryptedMtlsKeystore) {
        this.encryptedMtlsKeystore = encryptedMtlsKeystore;
    }

    public String getEncryptedMtlsPassword() {
        return encryptedMtlsPassword;
    }

    public void setEncryptedMtlsPassword(String encryptedMtlsPassword) {
        this.encryptedMtlsPassword = encryptedMtlsPassword;
    }

    public String getEncryptedWssKeystore() {
        return encryptedWssKeystore;
    }

    public void setEncryptedWssKeystore(String encryptedWssKeystore) {
        this.encryptedWssKeystore = encryptedWssKeystore;
    }

    public String getEncryptedWssPassword() {
        return encryptedWssPassword;
    }

    public void setEncryptedWssPassword(String encryptedWssPassword) {
        this.encryptedWssPassword = encryptedWssPassword;
    }

    public String getEncryptedClientSecret() {
        return encryptedClientSecret;
    }

    public void setEncryptedClientSecret(String encryptedClientSecret) {
        this.encryptedClientSecret = encryptedClientSecret;
    }

    public String getTruststorePem() {
        return truststorePem;
    }

    public void setTruststorePem(String truststorePem) {
        this.truststorePem = truststorePem;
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

    public Instant getLastSuccessAt() {
        return lastSuccessAt;
    }

    public void setLastSuccessAt(Instant lastSuccessAt) {
        this.lastSuccessAt = lastSuccessAt;
    }

    public Instant getLastFailureAt() {
        return lastFailureAt;
    }

    public void setLastFailureAt(Instant lastFailureAt) {
        this.lastFailureAt = lastFailureAt;
    }

    public String getLastFailureCategory() {
        return lastFailureCategory;
    }

    public void setLastFailureCategory(String lastFailureCategory) {
        this.lastFailureCategory = lastFailureCategory;
    }

    public String getLastUpdateUser() {
        return lastUpdateUser;
    }

    public void setLastUpdateUser(String lastUpdateUser) {
        this.lastUpdateUser = lastUpdateUser;
    }

    public Instant getLastUpdateDate() {
        return lastUpdateDate;
    }

    public void setLastUpdateDate(Instant lastUpdateDate) {
        this.lastUpdateDate = lastUpdateDate;
    }

    @Override
    public String toString() {
        return "OlisConfig{"
                + "id=" + id
                + ", enabled=" + enabled
                + ", fhirEnabled=" + fhirEnabled
                + ", hl7SoapEnabled=" + hl7SoapEnabled
                + ", fhirServiceCode='" + fhirServiceCode + '\''
                + ", pollIntervalMinutes=" + pollIntervalMinutes
                + ", consecutiveFailureCount=" + consecutiveFailureCount
                + '}';
    }
}

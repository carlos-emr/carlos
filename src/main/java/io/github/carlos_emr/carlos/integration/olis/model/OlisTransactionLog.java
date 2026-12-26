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
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * PHIPA-compliant clinical and operational transaction audit log mapped to
 * {@code olis_transaction_log}. Stores strictly correlation identifiers, counts, outcomes,
 * and fixed non-PHI error/diagnostic categories.
 *
 * @since 2026-12-20
 */
@Entity
@Table(name = "olis_transaction_log")
public class OlisTransactionLog extends AbstractModel<Long> {

    private static final long serialVersionUID = 1L;

    /** Transport protocol used for the OLIS exchange. */
    public enum Transport {
        FHIR_R4,
        HL7_SOAP
    }

    /** Normalized transaction outcome persisted to {@code olis_transaction_log.outcome}. */
    public enum Outcome {
        SUCCESS,
        TRUNCATED,
        BLOCKED_320,
        BLOCKED_920,
        UNAUTHORIZED,
        CLIENT_ERROR,
        SERVER_ERROR,
        TIMEOUT,
        TRANSPORT_ERROR
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "provider_no", nullable = false, length = 16)
    private String providerNo;

    @Column(name = "requesting_practitioner", length = 96)
    private String requestingPractitioner;

    @Column(name = "demographic_no")
    private Integer demographicNo;

    @Column(name = "transport", nullable = false, length = 16)
    private String transport;

    @Column(name = "query_profile", nullable = false, length = 32)
    private String queryProfile;

    @Column(name = "outcome", nullable = false, length = 32)
    private String outcome;

    @Column(name = "http_status")
    private Integer httpStatus;

    @Column(name = "x_request_id", length = 64)
    private String xRequestId;

    @Column(name = "x_correlation_id", length = 128)
    private String xCorrelationId;

    @Column(name = "x_gtwy_tx_id", length = 128)
    private String xGtwyTxId;

    @Column(name = "x_lob_tx_id", length = 128)
    private String xLobTxId;

    @Column(name = "consent_block_code", length = 16)
    private String consentBlockCode;

    @Column(name = "consent_override_used", nullable = false)
    private boolean consentOverrideUsed;

    @Column(name = "result_count", nullable = false)
    private int resultCount;

    @Column(name = "duration_ms", nullable = false)
    private long durationMs;

    @Column(name = "error_category", length = 64)
    private String errorCategory;

    @Column(name = "diagnostic_code", length = 64)
    private String diagnosticCode;

    @Column(name = "lastUpdateUser", length = 16)
    private String lastUpdateUser;

    @Column(name = "lastUpdateDate", nullable = false)
    private Instant lastUpdateDate;

    /** Default JPA constructor. */
    public OlisTransactionLog() {
        // Required by JPA
    }

    @Override
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    /**
     * For whom OLIS was asked. {@link #getProviderNo()} is who started the query, which is {@code SYSTEM} when
     * CARLOS fetches the results of a practitioner by itself.
     *
     * @return String the provider number of the practitioner or, when the clinic registered none, the licence
     *         (type and number, for example {@code MDL:12345}) or facility that was sent to OLIS; {@code null}
     *         in entries from before CARLOS recorded it
     */
    public String getRequestingPractitioner() {
        return requestingPractitioner;
    }

    public void setRequestingPractitioner(String requestingPractitioner) {
        this.requestingPractitioner = requestingPractitioner;
    }

    public Integer getDemographicNo() {
        return demographicNo;
    }

    public void setDemographicNo(Integer demographicNo) {
        this.demographicNo = demographicNo;
    }

    public String getTransport() {
        return transport;
    }

    public void setTransport(String transport) {
        this.transport = transport;
    }

    public String getQueryProfile() {
        return queryProfile;
    }

    public void setQueryProfile(String queryProfile) {
        this.queryProfile = queryProfile;
    }

    public String getOutcome() {
        return outcome;
    }

    public void setOutcome(String outcome) {
        this.outcome = outcome;
    }

    public Integer getHttpStatus() {
        return httpStatus;
    }

    public void setHttpStatus(Integer httpStatus) {
        this.httpStatus = httpStatus;
    }

    public String getXRequestId() {
        return xRequestId;
    }

    public void setXRequestId(String xRequestId) {
        this.xRequestId = xRequestId;
    }

    public String getXCorrelationId() {
        return xCorrelationId;
    }

    public void setXCorrelationId(String xCorrelationId) {
        this.xCorrelationId = xCorrelationId;
    }

    public String getXGtwyTxId() {
        return xGtwyTxId;
    }

    public void setXGtwyTxId(String xGtwyTxId) {
        this.xGtwyTxId = xGtwyTxId;
    }

    public String getXLobTxId() {
        return xLobTxId;
    }

    public void setXLobTxId(String xLobTxId) {
        this.xLobTxId = xLobTxId;
    }

    public String getConsentBlockCode() {
        return consentBlockCode;
    }

    public void setConsentBlockCode(String consentBlockCode) {
        this.consentBlockCode = consentBlockCode;
    }

    public boolean isConsentOverrideUsed() {
        return consentOverrideUsed;
    }

    public void setConsentOverrideUsed(boolean consentOverrideUsed) {
        this.consentOverrideUsed = consentOverrideUsed;
    }

    public int getResultCount() {
        return resultCount;
    }

    public void setResultCount(int resultCount) {
        this.resultCount = resultCount;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public void setDurationMs(long durationMs) {
        this.durationMs = durationMs;
    }

    public String getErrorCategory() {
        return errorCategory;
    }

    public void setErrorCategory(String errorCategory) {
        this.errorCategory = errorCategory;
    }

    public String getDiagnosticCode() {
        return diagnosticCode;
    }

    public void setDiagnosticCode(String diagnosticCode) {
        this.diagnosticCode = diagnosticCode;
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
}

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
package io.github.carlos_emr.carlos.integration.dhdr.model;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;

/**
 * One interaction with the DHDR EHR Service, successful or failed ({@code dhdr_transaction_log}).
 *
 * <p>Meets OntarioMD DHDR15.01 items a to j and ONE Access Gateway OAG04.02. There is one row per
 * gateway call, so a paged search writes one row per page, and one row for a search that was
 * refused before anything was sent.</p>
 *
 * <p>The row identifies the patient by {@code demographicNo} only. It never holds a name, a health
 * card number, a date of birth, a request query string, a FHIR body or a token. {@code issues}
 * holds each returned code, severity and length-bounded text with long digit runs removed.</p>
 *
 * @since 2026-12-08
 */
@Entity
@Table(name = "dhdr_transaction_log")
public class DhdrTransactionLog extends AbstractModel<Long> {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "ehr_service", nullable = false, length = 64)
    private String ehrService;

    @Column(name = "transaction_type", nullable = false, length = 32)
    private String transactionType;

    /** The {@code X-Request-Id} CARLOS sent. */
    @Column(name = "emr_transaction_id", length = 64)
    private String emrTransactionId;

    /** The {@code X-Request-Id} the gateway returned. */
    @Column(name = "gateway_transaction_id", length = 128)
    private String gatewayTransactionId;

    /** The returned {@code X-Correlation-Id}. */
    @Column(name = "correlation_id", length = 128)
    private String correlationId;

    /** The returned {@code X-LobTxId}, the DHDR service's own transaction identifier. */
    @Column(name = "ehr_transaction_id", length = 128)
    private String ehrTransactionId;

    @Column(name = "gateway_client_id", length = 255)
    private String gatewayClientId;

    @Column(name = "provider_no", nullable = false, length = 6)
    private String providerNo;

    @Column(name = "demographic_no", nullable = false)
    private Integer demographicNo;

    @Column(name = "uao", length = 128)
    private String uao;

    @Column(name = "status", nullable = false, length = 16)
    private String status;

    @Column(name = "http_status")
    private Integer httpStatus;

    @Column(name = "outcome", nullable = false, length = 32)
    private String outcome;

    @Column(name = "issues", columnDefinition = "TEXT")
    private String issues;

    @Column(name = "emr_message", length = 512)
    private String emrMessage;

    @Column(name = "search_mode", length = 16)
    private String searchMode;

    @Column(name = "search_from")
    private LocalDate searchFrom;

    @Column(name = "search_to")
    private LocalDate searchTo;

    @Column(name = "result_count")
    private Integer resultCount;

    @Column(name = "bundle_id", length = 128)
    private String bundleId;

    @Column(name = "document_ids", columnDefinition = "MEDIUMTEXT")
    private String documentIds;

    @Column(name = "dispense_refs", columnDefinition = "MEDIUMTEXT")
    private String dispenseRefs;

    @Column(name = "support_ref", nullable = false, length = 64)
    private String supportRef;

    /** Provider number of the user whose request last wrote this row. */
    @Column(name = "lastUpdateUser", nullable = false, length = 6)
    private String lastUpdateUser;

    /** When this row was last written. */
    @Column(name = "lastUpdateDate", nullable = false)
    private Instant lastUpdateDate;

    @Override
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(Instant startedAt) {
        this.startedAt = startedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }

    public String getEhrService() {
        return ehrService;
    }

    public void setEhrService(String ehrService) {
        this.ehrService = ehrService;
    }

    public String getTransactionType() {
        return transactionType;
    }

    public void setTransactionType(String transactionType) {
        this.transactionType = transactionType;
    }

    public String getEmrTransactionId() {
        return emrTransactionId;
    }

    public void setEmrTransactionId(String emrTransactionId) {
        this.emrTransactionId = emrTransactionId;
    }

    public String getGatewayTransactionId() {
        return gatewayTransactionId;
    }

    public void setGatewayTransactionId(String gatewayTransactionId) {
        this.gatewayTransactionId = gatewayTransactionId;
    }

    public String getCorrelationId() {
        return correlationId;
    }

    public void setCorrelationId(String correlationId) {
        this.correlationId = correlationId;
    }

    public String getEhrTransactionId() {
        return ehrTransactionId;
    }

    public void setEhrTransactionId(String ehrTransactionId) {
        this.ehrTransactionId = ehrTransactionId;
    }

    public String getGatewayClientId() {
        return gatewayClientId;
    }

    public void setGatewayClientId(String gatewayClientId) {
        this.gatewayClientId = gatewayClientId;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    public Integer getDemographicNo() {
        return demographicNo;
    }

    public void setDemographicNo(Integer demographicNo) {
        this.demographicNo = demographicNo;
    }

    public String getUao() {
        return uao;
    }

    public void setUao(String uao) {
        this.uao = uao;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Integer getHttpStatus() {
        return httpStatus;
    }

    public void setHttpStatus(Integer httpStatus) {
        this.httpStatus = httpStatus;
    }

    public String getOutcome() {
        return outcome;
    }

    public void setOutcome(String outcome) {
        this.outcome = outcome;
    }

    public String getIssues() {
        return issues;
    }

    public void setIssues(String issues) {
        this.issues = issues;
    }

    public String getEmrMessage() {
        return emrMessage;
    }

    public void setEmrMessage(String emrMessage) {
        this.emrMessage = emrMessage;
    }

    public String getSearchMode() {
        return searchMode;
    }

    public void setSearchMode(String searchMode) {
        this.searchMode = searchMode;
    }

    public LocalDate getSearchFrom() {
        return searchFrom;
    }

    public void setSearchFrom(LocalDate searchFrom) {
        this.searchFrom = searchFrom;
    }

    public LocalDate getSearchTo() {
        return searchTo;
    }

    public void setSearchTo(LocalDate searchTo) {
        this.searchTo = searchTo;
    }

    public Integer getResultCount() {
        return resultCount;
    }

    public void setResultCount(Integer resultCount) {
        this.resultCount = resultCount;
    }

    public String getBundleId() {
        return bundleId;
    }

    public void setBundleId(String bundleId) {
        this.bundleId = bundleId;
    }

    public String getDocumentIds() {
        return documentIds;
    }

    public void setDocumentIds(String documentIds) {
        this.documentIds = documentIds;
    }

    public String getDispenseRefs() {
        return dispenseRefs;
    }

    public void setDispenseRefs(String dispenseRefs) {
        this.dispenseRefs = dispenseRefs;
    }

    public String getSupportRef() {
        return supportRef;
    }

    public void setSupportRef(String supportRef) {
        this.supportRef = supportRef;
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

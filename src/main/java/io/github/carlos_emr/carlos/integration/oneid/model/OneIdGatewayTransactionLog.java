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
package io.github.carlos_emr.carlos.integration.oneid.model;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * JPA entity mapped to {@code oneid_gateway_transaction_log}, storing PHI-free, secret-free
 * Ontario ONE Access Provider Gateway transaction audit records per Gateway Transport Spec v1.0.
 *
 * <p>{@code endpointPath} is always stripped of query parameters and fragments before persistence
 * so patient identifiers in FHIR GET search queries never enter this audit table.</p>
 *
 * @since 2026-12-05
 */
@Entity
@Table(name = "oneid_gateway_transaction_log")
public class OneIdGatewayTransactionLog extends AbstractModel<Long> {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "duration_ms")
    private Long durationMs;

    @Column(name = "deployment_id", nullable = false, length = 64, columnDefinition = "VARBINARY(64)")
    private byte[] deploymentId;

    @Column(name = "profile_generation", nullable = false)
    private long profileGeneration;

    @Column(name = "security_no", nullable = false)
    private Integer securityNo;

    @Column(name = "initiating_provider_no", nullable = false, length = 6)
    private String initiatingProviderNo;

    @Column(name = "grant_id", nullable = false)
    private Long grantId;

    @Column(name = "selected_uao_upi", length = 128)
    private String selectedUaoUpi;

    @Column(name = "demographic_no")
    private Integer demographicNo;

    @Column(name = "service_code", nullable = false, length = 32)
    private String serviceCode;

    @Column(name = "operation_name", nullable = false, length = 128)
    private String operationName;

    @Column(name = "http_method", nullable = false, length = 16)
    private String httpMethod;

    @Column(name = "endpoint_origin", nullable = false, length = 255)
    private String endpointOrigin;

    @Column(name = "endpoint_path", nullable = false, length = 512)
    private String endpointPath;

    @Column(name = "http_status")
    private Integer httpStatus;

    @Column(name = "outcome_category", nullable = false, length = 32)
    private String outcomeCategory;

    @Column(name = "token_seconds_remaining")
    private Long tokenSecondsRemaining;

    @Column(name = "x_request_id", nullable = false, length = 64)
    private String xRequestId;

    @Column(name = "x_correlation_id", length = 64)
    private String xCorrelationId;

    @Column(name = "x_gtwy_tx_id", length = 128)
    private String xGtwyTxId;

    @Column(name = "x_lob_tx_id", length = 128)
    private String xLobTxId;

    @Column(name = "fhir_issue_code", length = 64)
    private String fhirIssueCode;

    @Column(name = "support_ref", nullable = false, length = 64)
    private String supportRef;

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

    public Long getDurationMs() {
        return durationMs;
    }

    public void setDurationMs(Long durationMs) {
        this.durationMs = durationMs;
    }

    public byte[] getDeploymentId() {
        return OneIdExactBytes.copy(deploymentId);
    }

    public void setDeploymentId(byte[] deploymentId) {
        this.deploymentId = OneIdExactBytes.copy(deploymentId);
    }

    public long getProfileGeneration() {
        return profileGeneration;
    }

    public void setProfileGeneration(long profileGeneration) {
        this.profileGeneration = profileGeneration;
    }

    public Integer getSecurityNo() {
        return securityNo;
    }

    public void setSecurityNo(Integer securityNo) {
        this.securityNo = securityNo;
    }

    public String getInitiatingProviderNo() {
        return initiatingProviderNo;
    }

    public void setInitiatingProviderNo(String initiatingProviderNo) {
        this.initiatingProviderNo = initiatingProviderNo;
    }

    public Long getGrantId() {
        return grantId;
    }

    public void setGrantId(Long grantId) {
        this.grantId = grantId;
    }

    public String getSelectedUaoUpi() {
        return selectedUaoUpi;
    }

    public void setSelectedUaoUpi(String selectedUaoUpi) {
        this.selectedUaoUpi = selectedUaoUpi;
    }

    public Integer getDemographicNo() {
        return demographicNo;
    }

    public void setDemographicNo(Integer demographicNo) {
        this.demographicNo = demographicNo;
    }

    public String getServiceCode() {
        return serviceCode;
    }

    public void setServiceCode(String serviceCode) {
        this.serviceCode = serviceCode;
    }

    public String getOperationName() {
        return operationName;
    }

    public void setOperationName(String operationName) {
        this.operationName = operationName;
    }

    public String getHttpMethod() {
        return httpMethod;
    }

    public void setHttpMethod(String httpMethod) {
        this.httpMethod = httpMethod;
    }

    public String getEndpointOrigin() {
        return endpointOrigin;
    }

    public void setEndpointOrigin(String endpointOrigin) {
        this.endpointOrigin = endpointOrigin;
    }

    public String getEndpointPath() {
        return endpointPath;
    }

    public void setEndpointPath(String endpointPath) {
        this.endpointPath = endpointPath;
    }

    public Integer getHttpStatus() {
        return httpStatus;
    }

    public void setHttpStatus(Integer httpStatus) {
        this.httpStatus = httpStatus;
    }

    public String getOutcomeCategory() {
        return outcomeCategory;
    }

    public void setOutcomeCategory(String outcomeCategory) {
        this.outcomeCategory = outcomeCategory;
    }

    public Long getTokenSecondsRemaining() {
        return tokenSecondsRemaining;
    }

    public void setTokenSecondsRemaining(Long tokenSecondsRemaining) {
        this.tokenSecondsRemaining = tokenSecondsRemaining;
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

    public String getFhirIssueCode() {
        return fhirIssueCode;
    }

    public void setFhirIssueCode(String fhirIssueCode) {
        this.fhirIssueCode = fhirIssueCode;
    }

    public String getSupportRef() {
        return supportRef;
    }

    public void setSupportRef(String supportRef) {
        this.supportRef = supportRef;
    }
}

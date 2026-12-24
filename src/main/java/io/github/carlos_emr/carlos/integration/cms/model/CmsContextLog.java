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
package io.github.carlos_emr.carlos.integration.cms.model;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * One attempt to set or clear context in the Context Management Service ({@code cms_context_log}).
 *
 * <p>Meets OntarioMD Context Management CM07.01 and ONE Access Gateway OAG04.02. Every attempt is
 * logged, including each automatic retry, with its own {@code X-Request-Id}. The row holds no
 * context payload: the patient is recorded by {@code demographicNo} only, and messages returned
 * by CMS are length-bounded with long digit runs removed.</p>
 *
 * @since 2026-12-08
 */
@Entity
@Table(name = "cms_context_log")
public class CmsContextLog extends AbstractModel<Long> {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "provider_no", nullable = false, length = 6)
    private String providerNo;

    @Column(name = "service_name", nullable = false, length = 64)
    private String serviceName;

    @Column(name = "action", nullable = false, length = 64)
    private String action;

    @Column(name = "attempt_no", nullable = false)
    private int attemptNo = 1;

    @Column(name = "hub_topic", length = 255)
    private String hubTopic;

    @Column(name = "status", nullable = false, length = 16)
    private String status;

    @Column(name = "http_status")
    private Integer httpStatus;

    @Column(name = "error_codes", length = 512)
    private String errorCodes;

    @Column(name = "cms_message", length = 1024)
    private String cmsMessage;

    @Column(name = "emr_message", length = 512)
    private String emrMessage;

    @Column(name = "x_request_id", length = 64)
    private String xRequestId;

    @Column(name = "x_correlation_id", length = 128)
    private String xCorrelationId;

    @Column(name = "x_lob_tx_id", length = 128)
    private String xLobTxId;

    @Column(name = "gateway_client_id", length = 255)
    private String gatewayClientId;

    @Column(name = "demographic_no")
    private Integer demographicNo;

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

    public String getServiceName() {
        return serviceName;
    }

    public void setServiceName(String serviceName) {
        this.serviceName = serviceName;
    }

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = action;
    }

    public int getAttemptNo() {
        return attemptNo;
    }

    public void setAttemptNo(int attemptNo) {
        this.attemptNo = attemptNo;
    }

    public String getHubTopic() {
        return hubTopic;
    }

    public void setHubTopic(String hubTopic) {
        this.hubTopic = hubTopic;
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

    public String getErrorCodes() {
        return errorCodes;
    }

    public void setErrorCodes(String errorCodes) {
        this.errorCodes = errorCodes;
    }

    public String getCmsMessage() {
        return cmsMessage;
    }

    public void setCmsMessage(String cmsMessage) {
        this.cmsMessage = cmsMessage;
    }

    public String getEmrMessage() {
        return emrMessage;
    }

    public void setEmrMessage(String emrMessage) {
        this.emrMessage = emrMessage;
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

    public String getXLobTxId() {
        return xLobTxId;
    }

    public void setXLobTxId(String xLobTxId) {
        this.xLobTxId = xLobTxId;
    }

    public String getGatewayClientId() {
        return gatewayClientId;
    }

    public void setGatewayClientId(String gatewayClientId) {
        this.gatewayClientId = gatewayClientId;
    }

    public Integer getDemographicNo() {
        return demographicNo;
    }

    public void setDemographicNo(Integer demographicNo) {
        this.demographicNo = demographicNo;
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

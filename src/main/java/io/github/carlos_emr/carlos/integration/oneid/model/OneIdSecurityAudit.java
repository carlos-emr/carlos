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
 * JPA entity mapped to {@code oneid_security_audit}, storing structured, PHI-free, secret-free
 * Ontario ONE ID identity security audit events.
 *
 * @since 2026-12-05
 */
@Entity
@Table(name = "oneid_security_audit")
public class OneIdSecurityAudit extends AbstractModel<Long> {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "event_time", nullable = false)
    private Instant eventTime;

    @Column(name = "deployment_id", nullable = false, length = 64, columnDefinition = "VARBINARY(64)")
    private byte[] deploymentId;

    @Column(name = "event_type", nullable = false, length = 64)
    private String eventType;

    @Column(name = "outcome", nullable = false, length = 32)
    private String outcome;

    @Column(name = "reason_code", length = 64)
    private String reasonCode;

    @Column(name = "security_no")
    private Integer securityNo;

    @Column(name = "actor_security_no")
    private Integer actorSecurityNo;

    @Column(name = "grant_id")
    private Long grantId;

    @Column(name = "client_ip_sha256", length = 64)
    private String clientIpSha256;

    @Column(name = "support_ref", nullable = false, length = 64)
    private String supportRef;

    @Column(name = "detail_summary", length = 512)
    private String detailSummary;

    @Override
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Instant getEventTime() {
        return eventTime;
    }

    public void setEventTime(Instant eventTime) {
        this.eventTime = eventTime;
    }

    public byte[] getDeploymentId() {
        return OneIdExactBytes.copy(deploymentId);
    }

    public void setDeploymentId(byte[] deploymentId) {
        this.deploymentId = OneIdExactBytes.copy(deploymentId);
    }

    public String getEventType() {
        return eventType;
    }

    public void setEventType(String eventType) {
        this.eventType = eventType;
    }

    public String getOutcome() {
        return outcome;
    }

    public void setOutcome(String outcome) {
        this.outcome = outcome;
    }

    public String getReasonCode() {
        return reasonCode;
    }

    public void setReasonCode(String reasonCode) {
        this.reasonCode = reasonCode;
    }

    public Integer getSecurityNo() {
        return securityNo;
    }

    public void setSecurityNo(Integer securityNo) {
        this.securityNo = securityNo;
    }

    public Integer getActorSecurityNo() {
        return actorSecurityNo;
    }

    public void setActorSecurityNo(Integer actorSecurityNo) {
        this.actorSecurityNo = actorSecurityNo;
    }

    public Long getGrantId() {
        return grantId;
    }

    public void setGrantId(Long grantId) {
        this.grantId = grantId;
    }

    public String getClientIpSha256() {
        return clientIpSha256;
    }

    public void setClientIpSha256(String clientIpSha256) {
        this.clientIpSha256 = clientIpSha256;
    }

    public String getSupportRef() {
        return supportRef;
    }

    public void setSupportRef(String supportRef) {
        this.supportRef = supportRef;
    }

    public String getDetailSummary() {
        return detailSummary;
    }

    public void setDetailSummary(String detailSummary) {
        this.detailSummary = detailSummary;
    }
}

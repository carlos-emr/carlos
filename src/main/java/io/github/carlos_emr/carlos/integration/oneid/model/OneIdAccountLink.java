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
 * JPA entity mapped to {@code oneid_account_link}, holding active 1-to-1 bindings between a
 * byte-exact Ontario ONE ID {@code (deployment_id, issuer_exact, subject_exact)} identity and a
 * local CARLOS {@code security_no} / {@code expected_provider_no}.
 *
 * @since 2026-12-05
 */
@Entity
@Table(name = "oneid_account_link")
public class OneIdAccountLink extends AbstractModel<Long> {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "deployment_id", nullable = false, length = 64, columnDefinition = "VARBINARY(64)")
    private byte[] deploymentId;

    @Column(name = "issuer_exact", nullable = false, length = 512, columnDefinition = "VARBINARY(512)")
    private byte[] issuerExact;

    @Column(name = "subject_exact", nullable = false, length = 512, columnDefinition = "VARBINARY(512)")
    private byte[] subjectExact;

    @Column(name = "security_no", nullable = false)
    private Integer securityNo;

    @Column(name = "expected_provider_no", nullable = false, length = 6)
    private String expectedProviderNo;

    @Column(name = "link_generation", nullable = false)
    private long linkGeneration = 1L;

    @Column(name = "subject_fingerprint", nullable = false, length = 64)
    private String subjectFingerprint;

    @Column(name = "enrollment_verification_mode", nullable = false, length = 32)
    private String enrollmentVerificationMode;

    @Column(name = "verified_by_security_no")
    private Integer verifiedBySecurityNo;

    @Column(name = "linked_at", nullable = false)
    private Instant linkedAt;

    @Override
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public byte[] getDeploymentId() {
        return OneIdExactBytes.copy(deploymentId);
    }

    public void setDeploymentId(byte[] deploymentId) {
        this.deploymentId = OneIdExactBytes.copy(deploymentId);
    }

    public byte[] getIssuerExact() {
        return OneIdExactBytes.copy(issuerExact);
    }

    public void setIssuerExact(byte[] issuerExact) {
        this.issuerExact = OneIdExactBytes.copy(issuerExact);
    }

    public byte[] getSubjectExact() {
        return OneIdExactBytes.copy(subjectExact);
    }

    public void setSubjectExact(byte[] subjectExact) {
        this.subjectExact = OneIdExactBytes.copy(subjectExact);
    }

    public Integer getSecurityNo() {
        return securityNo;
    }

    public void setSecurityNo(Integer securityNo) {
        this.securityNo = securityNo;
    }

    public String getExpectedProviderNo() {
        return expectedProviderNo;
    }

    public void setExpectedProviderNo(String expectedProviderNo) {
        this.expectedProviderNo = expectedProviderNo;
    }

    public long getLinkGeneration() {
        return linkGeneration;
    }

    public void setLinkGeneration(long linkGeneration) {
        this.linkGeneration = linkGeneration;
    }

    public String getSubjectFingerprint() {
        return subjectFingerprint;
    }

    public void setSubjectFingerprint(String subjectFingerprint) {
        this.subjectFingerprint = subjectFingerprint;
    }

    public String getEnrollmentVerificationMode() {
        return enrollmentVerificationMode;
    }

    public void setEnrollmentVerificationMode(String enrollmentVerificationMode) {
        this.enrollmentVerificationMode = enrollmentVerificationMode;
    }

    public Integer getVerifiedBySecurityNo() {
        return verifiedBySecurityNo;
    }

    public void setVerifiedBySecurityNo(Integer verifiedBySecurityNo) {
        this.verifiedBySecurityNo = verifiedBySecurityNo;
    }

    public Instant getLinkedAt() {
        return linkedAt;
    }

    public void setLinkedAt(Instant linkedAt) {
        this.linkedAt = linkedAt;
    }
}

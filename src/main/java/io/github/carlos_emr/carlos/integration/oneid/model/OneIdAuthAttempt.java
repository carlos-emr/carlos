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
 * JPA entity mapped to {@code oneid_auth_attempt}, storing single-use OIDC launch and
 * {@code form_post} continuation state using only {@code SHA-256} hashes and {@code {ONEID1}}
 * authenticated ciphertexts.
 *
 * @since 2026-12-05
 */
@Entity
@Table(name = "oneid_auth_attempt")
public class OneIdAuthAttempt extends AbstractModel<Long> {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "deployment_id", nullable = false, length = 64, columnDefinition = "VARBINARY(64)")
    private byte[] deploymentId;

    @Column(name = "attempt_hex8", nullable = false, length = 8)
    private String attemptHex8;

    @Column(name = "flow_type", nullable = false, length = 32)
    private String flowType;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "correlation_cookie_sha256", nullable = false, length = 64)
    private String correlationCookieSha256;

    @Column(name = "state_sha256", nullable = false, length = 64)
    private String stateSha256;

    @Column(name = "continuation_token_sha256", length = 64)
    private String continuationTokenSha256;

    @Column(name = "client_ip_sha256", nullable = false, length = 64)
    private String clientIpSha256;

    @Column(name = "intended_security_no")
    private Integer intendedSecurityNo;

    @Column(name = "intended_provider_no", length = 6)
    private String intendedProviderNo;

    @Column(name = "profile_generation", nullable = false)
    private long profileGeneration;

    @Column(name = "expected_issuer_exact", nullable = false, length = 512, columnDefinition = "VARBINARY(512)")
    private byte[] expectedIssuerExact;

    @Column(name = "expected_client_id", nullable = false, length = 255)
    private String expectedClientId;

    @Column(name = "return_destination", nullable = false, length = 64)
    private String returnDestination;

    @Column(name = "requested_scopes", nullable = false, length = 1024)
    private String requestedScopes;

    @Column(name = "requested_uao_upi", length = 128)
    private String requestedUaoUpi;

    @Column(name = "encrypted_pkce_verifier", nullable = false, columnDefinition = "TEXT")
    private String encryptedPkceVerifier;

    @Column(name = "encrypted_nonce", nullable = false, columnDefinition = "TEXT")
    private String encryptedNonce;

    @Column(name = "encrypted_staged_payload", columnDefinition = "LONGTEXT")
    private String encryptedStagedPayload;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "claimed_at")
    private Instant claimedAt;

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

    public String getAttemptHex8() {
        return attemptHex8;
    }

    public void setAttemptHex8(String attemptHex8) {
        this.attemptHex8 = attemptHex8;
    }

    public String getFlowType() {
        return flowType;
    }

    public void setFlowType(String flowType) {
        this.flowType = flowType;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getCorrelationCookieSha256() {
        return correlationCookieSha256;
    }

    public void setCorrelationCookieSha256(String correlationCookieSha256) {
        this.correlationCookieSha256 = correlationCookieSha256;
    }

    public String getStateSha256() {
        return stateSha256;
    }

    public void setStateSha256(String stateSha256) {
        this.stateSha256 = stateSha256;
    }

    public String getContinuationTokenSha256() {
        return continuationTokenSha256;
    }

    public void setContinuationTokenSha256(String continuationTokenSha256) {
        this.continuationTokenSha256 = continuationTokenSha256;
    }

    public String getClientIpSha256() {
        return clientIpSha256;
    }

    public void setClientIpSha256(String clientIpSha256) {
        this.clientIpSha256 = clientIpSha256;
    }

    public Integer getIntendedSecurityNo() {
        return intendedSecurityNo;
    }

    public void setIntendedSecurityNo(Integer intendedSecurityNo) {
        this.intendedSecurityNo = intendedSecurityNo;
    }

    public String getIntendedProviderNo() {
        return intendedProviderNo;
    }

    public void setIntendedProviderNo(String intendedProviderNo) {
        this.intendedProviderNo = intendedProviderNo;
    }

    public long getProfileGeneration() {
        return profileGeneration;
    }

    public void setProfileGeneration(long profileGeneration) {
        this.profileGeneration = profileGeneration;
    }

    public byte[] getExpectedIssuerExact() {
        return OneIdExactBytes.copy(expectedIssuerExact);
    }

    public void setExpectedIssuerExact(byte[] expectedIssuerExact) {
        this.expectedIssuerExact = OneIdExactBytes.copy(expectedIssuerExact);
    }

    public String getExpectedClientId() {
        return expectedClientId;
    }

    public void setExpectedClientId(String expectedClientId) {
        this.expectedClientId = expectedClientId;
    }

    public String getReturnDestination() {
        return returnDestination;
    }

    public void setReturnDestination(String returnDestination) {
        this.returnDestination = returnDestination;
    }

    public String getRequestedScopes() {
        return requestedScopes;
    }

    public void setRequestedScopes(String requestedScopes) {
        this.requestedScopes = requestedScopes;
    }

    public String getRequestedUaoUpi() {
        return requestedUaoUpi;
    }

    public void setRequestedUaoUpi(String requestedUaoUpi) {
        this.requestedUaoUpi = requestedUaoUpi;
    }

    public String getEncryptedPkceVerifier() {
        return encryptedPkceVerifier;
    }

    public void setEncryptedPkceVerifier(String encryptedPkceVerifier) {
        this.encryptedPkceVerifier = encryptedPkceVerifier;
    }

    public String getEncryptedNonce() {
        return encryptedNonce;
    }

    public void setEncryptedNonce(String encryptedNonce) {
        this.encryptedNonce = encryptedNonce;
    }

    public String getEncryptedStagedPayload() {
        return encryptedStagedPayload;
    }

    public void setEncryptedStagedPayload(String encryptedStagedPayload) {
        this.encryptedStagedPayload = encryptedStagedPayload;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }

    public Instant getClaimedAt() {
        return claimedAt;
    }

    public void setClaimedAt(Instant claimedAt) {
        this.claimedAt = claimedAt;
    }
}

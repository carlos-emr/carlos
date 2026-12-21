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
 * JPA entity mapped to {@code oneid_token_cleanup_queue}, quarantining {@code {ONEID1}}-encrypted
 * upstream tokens bound to the issuing profile's pinned revocation and end-session endpoints for
 * deterministic RFC 7009 revocation and OIDC §5.4.2 {@code id_token_hint} RP-initiated logout.
 *
 * @since 2026-12-05
 */
@Entity
@Table(name = "oneid_token_cleanup_queue")
public class OneIdTokenCleanupQueue extends AbstractModel<Long> {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "deployment_id", nullable = false, length = 64, columnDefinition = "VARBINARY(64)")
    private byte[] deploymentId;

    @Column(name = "grant_id")
    private Long grantId;

    @Column(name = "security_no")
    private Integer securityNo;

    @Column(name = "profile_generation", nullable = false)
    private long profileGeneration;

    @Column(name = "revocation_url", nullable = false, length = 512)
    private String revocationUrl;

    @Column(name = "end_session_url", length = 512)
    private String endSessionUrl;

    @Column(name = "client_id", nullable = false, length = 255)
    private String clientId;

    @Column(name = "revocation_assertion_audience", nullable = false, length = 512)
    private String revocationAssertionAudience;

    @Column(name = "signing_key_alias", nullable = false, length = 128)
    private String signingKeyAlias;

    @Column(name = "access_token_status", nullable = false, length = 32)
    private String accessTokenStatus;

    @Column(name = "encrypted_access_token", columnDefinition = "LONGTEXT")
    private String encryptedAccessToken;

    @Column(name = "refresh_token_status", nullable = false, length = 32)
    private String refreshTokenStatus = "NONE";

    @Column(name = "encrypted_refresh_token", columnDefinition = "LONGTEXT")
    private String encryptedRefreshToken;

    @Column(name = "encrypted_id_token_hint", columnDefinition = "LONGTEXT")
    private String encryptedIdTokenHint;

    @Column(name = "logout_state_sha256", length = 64)
    private String logoutStateSha256;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "next_retry_at")
    private Instant nextRetryAt;

    @Column(name = "retain_until", nullable = false)
    private Instant retainUntil;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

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

    public Long getGrantId() {
        return grantId;
    }

    public void setGrantId(Long grantId) {
        this.grantId = grantId;
    }

    public Integer getSecurityNo() {
        return securityNo;
    }

    public void setSecurityNo(Integer securityNo) {
        this.securityNo = securityNo;
    }

    public long getProfileGeneration() {
        return profileGeneration;
    }

    public void setProfileGeneration(long profileGeneration) {
        this.profileGeneration = profileGeneration;
    }

    public String getRevocationUrl() {
        return revocationUrl;
    }

    public void setRevocationUrl(String revocationUrl) {
        this.revocationUrl = revocationUrl;
    }

    public String getEndSessionUrl() {
        return endSessionUrl;
    }

    public void setEndSessionUrl(String endSessionUrl) {
        this.endSessionUrl = endSessionUrl;
    }

    public String getClientId() {
        return clientId;
    }

    public void setClientId(String clientId) {
        this.clientId = clientId;
    }

    public String getRevocationAssertionAudience() {
        return revocationAssertionAudience;
    }

    public void setRevocationAssertionAudience(String revocationAssertionAudience) {
        this.revocationAssertionAudience = revocationAssertionAudience;
    }

    public String getSigningKeyAlias() {
        return signingKeyAlias;
    }

    public void setSigningKeyAlias(String signingKeyAlias) {
        this.signingKeyAlias = signingKeyAlias;
    }

    public String getAccessTokenStatus() {
        return accessTokenStatus;
    }

    public void setAccessTokenStatus(String accessTokenStatus) {
        this.accessTokenStatus = accessTokenStatus;
    }

    public String getEncryptedAccessToken() {
        return encryptedAccessToken;
    }

    public void setEncryptedAccessToken(String encryptedAccessToken) {
        this.encryptedAccessToken = encryptedAccessToken;
    }

    public String getRefreshTokenStatus() {
        return refreshTokenStatus;
    }

    public void setRefreshTokenStatus(String refreshTokenStatus) {
        this.refreshTokenStatus = refreshTokenStatus;
    }

    public String getEncryptedRefreshToken() {
        return encryptedRefreshToken;
    }

    public void setEncryptedRefreshToken(String encryptedRefreshToken) {
        this.encryptedRefreshToken = encryptedRefreshToken;
    }

    public String getEncryptedIdTokenHint() {
        return encryptedIdTokenHint;
    }

    public void setEncryptedIdTokenHint(String encryptedIdTokenHint) {
        this.encryptedIdTokenHint = encryptedIdTokenHint;
    }

    public String getLogoutStateSha256() {
        return logoutStateSha256;
    }

    public void setLogoutStateSha256(String logoutStateSha256) {
        this.logoutStateSha256 = logoutStateSha256;
    }

    public int getAttemptCount() {
        return attemptCount;
    }

    public void setAttemptCount(int attemptCount) {
        this.attemptCount = attemptCount;
    }

    public Instant getNextRetryAt() {
        return nextRetryAt;
    }

    public void setNextRetryAt(Instant nextRetryAt) {
        this.nextRetryAt = nextRetryAt;
    }

    public Instant getRetainUntil() {
        return retainUntil;
    }

    public void setRetainUntil(Instant retainUntil) {
        this.retainUntil = retainUntil;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}

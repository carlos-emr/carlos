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
package io.github.carlos_emr.carlos.integration.smart.model;

import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.io.Serializable;
import java.time.Instant;

/**
 * SMART-on-FHIR v2.0 authorization grant, single-use authorization code, access token hash,
 * and rotating refresh token family record ({@code fhir_smart_authorization}).
 *
 * @since 2026-12-21
 */
@Entity
@Table(name = "fhir_smart_authorization")
public class SmartAuthorization extends AbstractModel<Long> implements Serializable {

    private static final long serialVersionUID = 1L;

    public static final String STATUS_CODE_ISSUED = "CODE_ISSUED";
    public static final String STATUS_ACTIVE = "ACTIVE";
    public static final String STATUS_ROTATED = "ROTATED";
    public static final String STATUS_REVOKED = "REVOKED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "grant_id", nullable = false, length = 64, unique = true)
    private String grantId;

    @Column(name = "client_id", nullable = false, length = 128)
    private String clientId;

    @Column(name = "provider_no", nullable = false, length = 16)
    private String providerNo;

    @Column(name = "security_no", nullable = false)
    private Integer securityNo;

    @Column(name = "demographic_no", nullable = false)
    private Integer demographicNo;

    @Column(name = "encounter_id", length = 64)
    private String encounterId;

    @Column(name = "service_request_id", length = 128)
    private String serviceRequestId;

    @Column(name = "oneid_browser_grant_id")
    private Long oneIdBrowserGrantId;

    @Column(name = "auth_method", nullable = false, length = 32)
    private String authMethod;

    @Column(name = "redirect_uri", nullable = false, length = 512)
    private String redirectUri;

    @Column(name = "granted_scopes", nullable = false, length = 1024)
    private String grantedScopes;

    @Column(name = "code_hash", length = 64, unique = true)
    private String codeHash;

    @Column(name = "code_challenge", nullable = false, length = 128)
    private String codeChallenge;

    @Column(name = "code_expires_at")
    private Instant codeExpiresAt;

    @Column(name = "code_consumed_at")
    private Instant codeConsumedAt;

    @Column(name = "access_token_hash", length = 64, unique = true)
    private String accessTokenHash;

    @Column(name = "access_expires_at")
    private Instant accessExpiresAt;

    @Column(name = "refresh_token_hash", length = 64, unique = true)
    private String refreshTokenHash;

    @Column(name = "refresh_family_id", length = 64)
    private String refreshFamilyId;

    @Column(name = "refresh_consumed_at")
    private Instant refreshConsumedAt;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "revocation_reason", length = 64)
    private String revocationReason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "lastUpdateUser", length = 100, nullable = false)
    private String lastUpdateUser;

    @Column(name = "lastUpdateDate", nullable = false)
    private Instant lastUpdateDate;

    @Override
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getGrantId() {
        return grantId;
    }

    public void setGrantId(String grantId) {
        this.grantId = grantId;
    }

    public String getClientId() {
        return clientId;
    }

    public void setClientId(String clientId) {
        this.clientId = clientId;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    public Integer getSecurityNo() {
        return securityNo;
    }

    public void setSecurityNo(Integer securityNo) {
        this.securityNo = securityNo;
    }

    public Integer getDemographicNo() {
        return demographicNo;
    }

    public void setDemographicNo(Integer demographicNo) {
        this.demographicNo = demographicNo;
    }

    public String getEncounterId() {
        return encounterId;
    }

    public void setEncounterId(String encounterId) {
        this.encounterId = encounterId;
    }

    public String getServiceRequestId() {
        return serviceRequestId;
    }

    public void setServiceRequestId(String serviceRequestId) {
        this.serviceRequestId = serviceRequestId;
    }

    public Long getOneIdBrowserGrantId() {
        return oneIdBrowserGrantId;
    }

    public void setOneIdBrowserGrantId(Long oneIdBrowserGrantId) {
        this.oneIdBrowserGrantId = oneIdBrowserGrantId;
    }

    public String getAuthMethod() {
        return authMethod;
    }

    public void setAuthMethod(String authMethod) {
        this.authMethod = authMethod;
    }

    public String getRedirectUri() {
        return redirectUri;
    }

    public void setRedirectUri(String redirectUri) {
        this.redirectUri = redirectUri;
    }

    public String getGrantedScopes() {
        return grantedScopes;
    }

    public void setGrantedScopes(String grantedScopes) {
        this.grantedScopes = grantedScopes;
    }

    public String getCodeHash() {
        return codeHash;
    }

    public void setCodeHash(String codeHash) {
        this.codeHash = codeHash;
    }

    public String getCodeChallenge() {
        return codeChallenge;
    }

    public void setCodeChallenge(String codeChallenge) {
        this.codeChallenge = codeChallenge;
    }

    public Instant getCodeExpiresAt() {
        return codeExpiresAt;
    }

    public void setCodeExpiresAt(Instant codeExpiresAt) {
        this.codeExpiresAt = codeExpiresAt;
    }

    public Instant getCodeConsumedAt() {
        return codeConsumedAt;
    }

    public void setCodeConsumedAt(Instant codeConsumedAt) {
        this.codeConsumedAt = codeConsumedAt;
    }

    public String getAccessTokenHash() {
        return accessTokenHash;
    }

    public void setAccessTokenHash(String accessTokenHash) {
        this.accessTokenHash = accessTokenHash;
    }

    public Instant getAccessExpiresAt() {
        return accessExpiresAt;
    }

    public void setAccessExpiresAt(Instant accessExpiresAt) {
        this.accessExpiresAt = accessExpiresAt;
    }

    public String getRefreshTokenHash() {
        return refreshTokenHash;
    }

    public void setRefreshTokenHash(String refreshTokenHash) {
        this.refreshTokenHash = refreshTokenHash;
    }

    public String getRefreshFamilyId() {
        return refreshFamilyId;
    }

    public void setRefreshFamilyId(String refreshFamilyId) {
        this.refreshFamilyId = refreshFamilyId;
    }

    public Instant getRefreshConsumedAt() {
        return refreshConsumedAt;
    }

    public void setRefreshConsumedAt(Instant refreshConsumedAt) {
        this.refreshConsumedAt = refreshConsumedAt;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(Instant expiresAt) {
        this.expiresAt = expiresAt;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }

    public void setRevokedAt(Instant revokedAt) {
        this.revokedAt = revokedAt;
    }

    public String getRevocationReason() {
        return revocationReason;
    }

    public void setRevocationReason(String revocationReason) {
        this.revocationReason = revocationReason;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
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
        return "SmartAuthorization[id=" + id + ", grantId=" + grantId + ", clientId=" + clientId
                + ", status=" + status + "]";
    }
}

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
import java.util.Objects;

/**
 * JPA entity mapped to {@code oneid_browser_grant}, storing browser-scoped authorization grants
 * across Direct ONE ID Login and post-login Step-Up modes without storing raw {@code JSESSIONID},
 * passwords, PINs, OTPs, or plaintext upstream tokens.
 *
 * @since 2026-12-05
 */
@Entity
@Table(name = "oneid_browser_grant")
public class OneIdBrowserGrant extends AbstractModel<Long> {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "deployment_id", nullable = false, length = 64, columnDefinition = "VARBINARY(64)")
    private byte[] deploymentId;

    @Column(name = "grant_handle_sha256", nullable = false, length = 64)
    private String grantHandleSha256;

    @Column(name = "assurance_cookie_sha256", length = 64)
    private String assuranceCookieSha256;

    @Column(name = "flow_mode", nullable = false, length = 32)
    private String flowMode;

    @Column(name = "status", nullable = false, length = 32)
    private String status;

    @Column(name = "security_no", nullable = false)
    private Integer securityNo;

    @Column(name = "expected_provider_no", nullable = false, length = 6)
    private String expectedProviderNo;

    @Column(name = "link_generation", nullable = false)
    private long linkGeneration;

    @Column(name = "account_generation", nullable = false)
    private long accountGeneration;

    @Column(name = "profile_generation", nullable = false)
    private long profileGeneration;

    @Column(name = "mode_generation", nullable = false)
    private long modeGeneration;

    @Column(name = "gateway_generation")
    private Long gatewayGeneration;

    @Column(name = "issuer_exact", nullable = false, length = 512, columnDefinition = "VARBINARY(512)")
    private byte[] issuerExact;

    @Column(name = "subject_exact", nullable = false, length = 512, columnDefinition = "VARBINARY(512)")
    private byte[] subjectExact;

    @Column(name = "broker_sid_exact", length = 512, columnDefinition = "VARBINARY(512)")
    private byte[] brokerSidExact;

    @Column(name = "selected_uao_upi", length = 128)
    private String selectedUaoUpi;

    @Column(name = "selected_uao_name", length = 255)
    private String selectedUaoName;

    @Column(name = "encrypted_entitlements", columnDefinition = "LONGTEXT")
    private String encryptedEntitlements;

    @Column(name = "encrypted_access_token", columnDefinition = "LONGTEXT")
    private String encryptedAccessToken;

    @Column(name = "access_token_expires_at")
    private Instant accessTokenExpiresAt;

    /**
     * Sealed launch context of the access token: the toolbar values, {@code authzid} and the
     * {@code rid} values that say where the token may be used. It has no use without the token,
     * so it never outlives it (see {@link #setEncryptedAccessToken}).
     */
    @Column(name = "encrypted_launch_context", columnDefinition = "LONGTEXT")
    private String encryptedLaunchContext;

    /**
     * The organisation ONE ID issued the access token for, as the token itself names it (its
     * {@code uao} claim). Written once, when a grant is created with the gateway enabled; null
     * when the gateway was off or the token named no organisation. A gateway call is refused
     * unless it equals {@link #selectedUaoUpi}, so nothing is sent or logged under an
     * organisation other than the token's.
     */
    @Column(name = "token_uao_upi", length = 128)
    private String tokenUaoUpi;

    @Column(name = "upstream_idp", length = 255)
    private String upstreamIdp;

    @Column(name = "acr_value", length = 128)
    private String acrValue;

    @Column(name = "amr_values", length = 255)
    private String amrValues;

    @Column(name = "broker_iat", nullable = false)
    private Instant brokerIat;

    @Column(name = "broker_auth_time")
    private Instant brokerAuthTime;

    @Column(name = "idle_expires_at", nullable = false)
    private Instant idleExpiresAt;

    @Column(name = "absolute_expires_at", nullable = false)
    private Instant absoluteExpiresAt;

    @Column(name = "broker_expires_at", nullable = false)
    private Instant brokerExpiresAt;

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

    public String getGrantHandleSha256() {
        return grantHandleSha256;
    }

    public void setGrantHandleSha256(String grantHandleSha256) {
        this.grantHandleSha256 = grantHandleSha256;
    }

    public String getAssuranceCookieSha256() {
        return assuranceCookieSha256;
    }

    public void setAssuranceCookieSha256(String assuranceCookieSha256) {
        this.assuranceCookieSha256 = assuranceCookieSha256;
    }

    public String getFlowMode() {
        return flowMode;
    }

    public void setFlowMode(String flowMode) {
        this.flowMode = flowMode;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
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

    public long getAccountGeneration() {
        return accountGeneration;
    }

    public void setAccountGeneration(long accountGeneration) {
        this.accountGeneration = accountGeneration;
    }

    public long getProfileGeneration() {
        return profileGeneration;
    }

    public void setProfileGeneration(long profileGeneration) {
        this.profileGeneration = profileGeneration;
    }

    public long getModeGeneration() {
        return modeGeneration;
    }

    public void setModeGeneration(long modeGeneration) {
        this.modeGeneration = modeGeneration;
    }

    public Long getGatewayGeneration() {
        return gatewayGeneration;
    }

    public void setGatewayGeneration(Long gatewayGeneration) {
        this.gatewayGeneration = gatewayGeneration;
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

    public byte[] getBrokerSidExact() {
        return OneIdExactBytes.copy(brokerSidExact);
    }

    public void setBrokerSidExact(byte[] brokerSidExact) {
        this.brokerSidExact = OneIdExactBytes.copy(brokerSidExact);
    }

    public String getSelectedUaoUpi() {
        return selectedUaoUpi;
    }

    public void setSelectedUaoUpi(String selectedUaoUpi) {
        this.selectedUaoUpi = selectedUaoUpi;
    }

    public String getSelectedUaoName() {
        return selectedUaoName;
    }

    public void setSelectedUaoName(String selectedUaoName) {
        this.selectedUaoName = selectedUaoName;
    }

    public String getEncryptedEntitlements() {
        return encryptedEntitlements;
    }

    public void setEncryptedEntitlements(String encryptedEntitlements) {
        this.encryptedEntitlements = encryptedEntitlements;
    }

    public String getEncryptedAccessToken() {
        return encryptedAccessToken;
    }

    /**
     * Sets, replaces or clears the sealed access token. The sealed launch context belongs to
     * one token, so clearing the token or putting another in its place also clears the launch
     * context: no path that drops or swaps the token can leave the earlier token's launch
     * context behind. Setting the token it already holds changes nothing.
     *
     * @param encryptedAccessToken String the sealed token, or null to clear it
     */
    public void setEncryptedAccessToken(String encryptedAccessToken) {
        if (!Objects.equals(this.encryptedAccessToken, encryptedAccessToken)) {
            this.encryptedLaunchContext = null;
        }
        this.encryptedAccessToken = encryptedAccessToken;
    }

    public String getEncryptedLaunchContext() {
        return encryptedLaunchContext;
    }

    /**
     * Sets the sealed launch context of the access token this grant holds. Call it after
     * {@link #setEncryptedAccessToken}: a grant without a token keeps no launch context, and
     * handing one to such a grant is a programming error, refused here so that the value is
     * never dropped without notice.
     *
     * @param encryptedLaunchContext String the sealed launch context, or null to clear it
     * @throws IllegalStateException if a launch context is given while the grant holds no token
     */
    public void setEncryptedLaunchContext(String encryptedLaunchContext) {
        if (encryptedLaunchContext != null && encryptedAccessToken == null) {
            throw new IllegalStateException("A launch context needs the access token it belongs to");
        }
        this.encryptedLaunchContext = encryptedLaunchContext;
    }

    public String getTokenUaoUpi() {
        return tokenUaoUpi;
    }

    public void setTokenUaoUpi(String tokenUaoUpi) {
        this.tokenUaoUpi = tokenUaoUpi;
    }

    public Instant getAccessTokenExpiresAt() {
        return accessTokenExpiresAt;
    }

    public void setAccessTokenExpiresAt(Instant accessTokenExpiresAt) {
        this.accessTokenExpiresAt = accessTokenExpiresAt;
    }

    public String getUpstreamIdp() {
        return upstreamIdp;
    }

    public void setUpstreamIdp(String upstreamIdp) {
        this.upstreamIdp = upstreamIdp;
    }

    public String getAcrValue() {
        return acrValue;
    }

    public void setAcrValue(String acrValue) {
        this.acrValue = acrValue;
    }

    public String getAmrValues() {
        return amrValues;
    }

    public void setAmrValues(String amrValues) {
        this.amrValues = amrValues;
    }

    public Instant getBrokerIat() {
        return brokerIat;
    }

    public void setBrokerIat(Instant brokerIat) {
        this.brokerIat = brokerIat;
    }

    public Instant getBrokerAuthTime() {
        return brokerAuthTime;
    }

    public void setBrokerAuthTime(Instant brokerAuthTime) {
        this.brokerAuthTime = brokerAuthTime;
    }

    public Instant getIdleExpiresAt() {
        return idleExpiresAt;
    }

    public void setIdleExpiresAt(Instant idleExpiresAt) {
        this.idleExpiresAt = idleExpiresAt;
    }

    public Instant getAbsoluteExpiresAt() {
        return absoluteExpiresAt;
    }

    public void setAbsoluteExpiresAt(Instant absoluteExpiresAt) {
        this.absoluteExpiresAt = absoluteExpiresAt;
    }

    public Instant getBrokerExpiresAt() {
        return brokerExpiresAt;
    }

    public void setBrokerExpiresAt(Instant brokerExpiresAt) {
        this.brokerExpiresAt = brokerExpiresAt;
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

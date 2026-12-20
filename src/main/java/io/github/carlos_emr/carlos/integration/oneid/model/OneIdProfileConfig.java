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
import jakarta.persistence.Version;

import java.time.Instant;

/**
 * JPA entity mapped to {@code oneid_profile_config}, holding the singleton-per-deployment
 * versioned Ontario ONE ID &amp; ONE Access Provider Gateway configuration, independent mode
 * switches, monotonic mode generations, and {@code {ONEID1}}-encrypted secret JSON.
 *
 * @since 2026-12-05
 */
@Entity
@Table(name = "oneid_profile_config")
public class OneIdProfileConfig extends AbstractModel<Long> {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "deployment_id", nullable = false, length = 64, columnDefinition = "VARBINARY(64)")
    private byte[] deploymentId;

    @Column(name = "active_profile_json", columnDefinition = "LONGTEXT")
    private String activeProfileJson;

    @Column(name = "draft_profile_json", columnDefinition = "LONGTEXT")
    private String draftProfileJson;

    @Column(name = "encrypted_secrets_json", columnDefinition = "LONGTEXT")
    private String encryptedSecretsJson;

    @Version
    @Column(name = "config_version", nullable = false)
    private Long configVersion = 1L;

    @Column(name = "profile_generation", nullable = false)
    private long profileGeneration = 1L;

    @Column(name = "profile_status", nullable = false, length = 32)
    private String profileStatus = "DRAFT";

    @Column(name = "direct_login_enabled", nullable = false)
    private boolean directLoginEnabled;

    @Column(name = "step_up_enabled", nullable = false)
    private boolean stepUpEnabled;

    @Column(name = "gateway_enabled", nullable = false)
    private boolean gatewayEnabled;

    @Column(name = "direct_mode_generation", nullable = false)
    private long directModeGeneration = 1L;

    @Column(name = "step_up_mode_generation", nullable = false)
    private long stepUpModeGeneration = 1L;

    @Column(name = "gateway_mode_generation", nullable = false)
    private long gatewayModeGeneration = 1L;

    @Column(name = "updated_by_security_no")
    private Integer updatedBySecurityNo;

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

    public String getDeploymentIdAsString() {
        return OneIdExactBytes.fromUtf8Bytes(deploymentId);
    }

    public void setDeploymentIdFromString(String deploymentId) {
        this.deploymentId = OneIdExactBytes.toUtf8Bytes(deploymentId);
    }

    public String getActiveProfileJson() {
        return activeProfileJson;
    }

    public void setActiveProfileJson(String activeProfileJson) {
        this.activeProfileJson = activeProfileJson;
    }

    public String getDraftProfileJson() {
        return draftProfileJson;
    }

    public void setDraftProfileJson(String draftProfileJson) {
        this.draftProfileJson = draftProfileJson;
    }

    public String getEncryptedSecretsJson() {
        return encryptedSecretsJson;
    }

    public void setEncryptedSecretsJson(String encryptedSecretsJson) {
        this.encryptedSecretsJson = encryptedSecretsJson;
    }

    public Long getConfigVersion() {
        return configVersion;
    }

    public void setConfigVersion(Long configVersion) {
        this.configVersion = configVersion;
    }

    public long getProfileGeneration() {
        return profileGeneration;
    }

    public void setProfileGeneration(long profileGeneration) {
        this.profileGeneration = profileGeneration;
    }

    public String getProfileStatus() {
        return profileStatus;
    }

    public void setProfileStatus(String profileStatus) {
        this.profileStatus = profileStatus;
    }

    public boolean isDirectLoginEnabled() {
        return directLoginEnabled;
    }

    public void setDirectLoginEnabled(boolean directLoginEnabled) {
        this.directLoginEnabled = directLoginEnabled;
    }

    public boolean isStepUpEnabled() {
        return stepUpEnabled;
    }

    public void setStepUpEnabled(boolean stepUpEnabled) {
        this.stepUpEnabled = stepUpEnabled;
    }

    public boolean isGatewayEnabled() {
        return gatewayEnabled;
    }

    public void setGatewayEnabled(boolean gatewayEnabled) {
        this.gatewayEnabled = gatewayEnabled;
    }

    public long getDirectModeGeneration() {
        return directModeGeneration;
    }

    public void setDirectModeGeneration(long directModeGeneration) {
        this.directModeGeneration = directModeGeneration;
    }

    public long getStepUpModeGeneration() {
        return stepUpModeGeneration;
    }

    public void setStepUpModeGeneration(long stepUpModeGeneration) {
        this.stepUpModeGeneration = stepUpModeGeneration;
    }

    public long getGatewayModeGeneration() {
        return gatewayModeGeneration;
    }

    public void setGatewayModeGeneration(long gatewayModeGeneration) {
        this.gatewayModeGeneration = gatewayModeGeneration;
    }

    public Integer getUpdatedBySecurityNo() {
        return updatedBySecurityNo;
    }

    public void setUpdatedBySecurityNo(Integer updatedBySecurityNo) {
        this.updatedBySecurityNo = updatedBySecurityNo;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}

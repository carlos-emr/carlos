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
import org.hibernate.annotations.DynamicUpdate;

/**
 * Registered confidential SMART-on-FHIR v2.0 client ({@code fhir_smart_client}).
 *
 * <p>Only changed columns are written, so that saving an application's entry cannot undo that another
 * administrator switched it off at the same moment.</p>
 *
 * @since 2026-12-21
 */
@Entity
@DynamicUpdate
@Table(name = "fhir_smart_client")
public class SmartClient extends AbstractModel<Long> implements Serializable {

    private static final long serialVersionUID = 1L;

    public static final String AUTH_PRIVATE_KEY_JWT = "private_key_jwt";
    public static final String AUTH_CLIENT_SECRET_BASIC = "client_secret_basic";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "client_id", nullable = false, length = 128, unique = true)
    private String clientId;

    @Column(name = "display_name", nullable = false, length = 128)
    private String displayName;

    @Column(name = "auth_method", nullable = false, length = 32)
    private String authMethod = AUTH_PRIVATE_KEY_JWT;

    @Column(name = "client_secret_hash", length = 255)
    private String clientSecretHash;

    @Column(name = "jwks_uri", length = 512)
    private String jwksUri;

    @Column(name = "jwks_json", columnDefinition = "MEDIUMTEXT")
    private String jwksJson;

    @Column(name = "redirect_uris_json", nullable = false, columnDefinition = "TEXT")
    private String redirectUrisJson;

    @Column(name = "allowed_scopes", nullable = false, length = 1024)
    private String allowedScopes;

    @Column(name = "enabled", nullable = false)
    private boolean enabled = true;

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

    public String getClientId() {
        return clientId;
    }

    public void setClientId(String clientId) {
        this.clientId = clientId;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String getAuthMethod() {
        return authMethod;
    }

    public void setAuthMethod(String authMethod) {
        this.authMethod = authMethod;
    }

    public String getClientSecretHash() {
        return clientSecretHash;
    }

    public void setClientSecretHash(String clientSecretHash) {
        this.clientSecretHash = clientSecretHash;
    }

    public String getJwksUri() {
        return jwksUri;
    }

    public void setJwksUri(String jwksUri) {
        this.jwksUri = jwksUri;
    }

    public String getJwksJson() {
        return jwksJson;
    }

    public void setJwksJson(String jwksJson) {
        this.jwksJson = jwksJson;
    }

    public String getRedirectUrisJson() {
        return redirectUrisJson;
    }

    public void setRedirectUrisJson(String redirectUrisJson) {
        this.redirectUrisJson = redirectUrisJson;
    }

    public String getAllowedScopes() {
        return allowedScopes;
    }

    public void setAllowedScopes(String allowedScopes) {
        this.allowedScopes = allowedScopes;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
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
        return "SmartClient[id=" + id + ", clientId=" + clientId + ", authMethod=" + authMethod
                + ", enabled=" + enabled + "]";
    }
}

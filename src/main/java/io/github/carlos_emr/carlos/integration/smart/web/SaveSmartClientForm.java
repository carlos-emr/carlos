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
package io.github.carlos_emr.carlos.integration.smart.web;

/**
 * The fields of a request to {@link SaveSmartClientController}.
 *
 * @since 2026-12-29
 */
public class SaveSmartClientForm {

    private String clientId;
    private String displayName;
    private String authMethod;
    private String clientSecret;
    private String jwksUri;
    private String jwksJson;
    private String redirectUris;
    private String allowedScopes;
    private Boolean enabled;
    private String actionMode;

    public void setClientId(String clientId) {
        this.clientId = clientId;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public void setAuthMethod(String authMethod) {
        this.authMethod = authMethod;
    }

    public void setClientSecret(String clientSecret) {
        this.clientSecret = clientSecret;
    }

    public void setJwksUri(String jwksUri) {
        this.jwksUri = jwksUri;
    }

    public void setJwksJson(String jwksJson) {
        this.jwksJson = jwksJson;
    }

    public void setRedirectUris(String redirectUris) {
        this.redirectUris = redirectUris;
    }

    public void setAllowedScopes(String allowedScopes) {
        this.allowedScopes = allowedScopes;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    public void setActionMode(String actionMode) {
        this.actionMode = actionMode;
    }

    public String getActionMode() {
        return actionMode;
    }

    public String getAllowedScopes() {
        return allowedScopes;
    }

    public String getAuthMethod() {
        return authMethod;
    }

    public String getClientId() {
        return clientId;
    }

    public String getClientSecret() {
        return clientSecret;
    }

    public String getDisplayName() {
        return displayName;
    }

    public Boolean getEnabled() {
        return enabled;
    }

    public String getJwksJson() {
        return jwksJson;
    }

    public String getJwksUri() {
        return jwksUri;
    }

    public String getRedirectUris() {
        return redirectUris;
    }
}

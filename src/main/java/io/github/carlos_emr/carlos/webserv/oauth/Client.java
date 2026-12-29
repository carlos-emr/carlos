/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for
 * Magenta Health
 * Toronto, Ontario, Canada
 */
/**
 * File: Client.java
 *
 * Purpose:
 *   Domain model representing an OAuth 1.0a client (consumer application).
 *   Encapsulates credentials, identifying information, and callback URIs.
 *
 * Responsibilities:
 *   • Store the client’s consumer key/secret pair used for OAuth signing.
 *   • Provide metadata such as application name, URI, and optional loginName.
 *   • Track callback URI used during the authorization flow.
 *   • Expose simple getters/setters for use in token and verification services.
 *
 * Context / Why Added:
 *   Used during signature verification and token issuance to validate
 *   client credentials and associate issued tokens with the correct
 *   consumer application.
 *
 * Notes:
 *   • consumerSecret must be stored securely and never logged.
 *   • Optional loginName field can be used to map to a providerNo in OSCAR.
 *   • Supports callback URI overrides, allowing per-client authorization
 *     redirect handling.
 */

package io.github.carlos_emr.carlos.webserv.oauth;

public class Client {
    private Integer id;
    private String consumerKey;
    private String secret;
    private String name;
    private String uri;
    private String loginName; // optional, used for storing providerNo
    private String callbackUri;

    public Client(String consumerKey, String secret, String name, String uri) {
        this.consumerKey = consumerKey;
        this.secret = secret;
        this.name = name;
        this.uri = uri;
    }

    /**
     * Returns the persisted {@code ServiceClient} identifier when backed by database storage.
     *
     * @return Integer the persisted client row ID, or {@code null} for transient test fixtures
     * @since 2026-11-28
     */
    public Integer getId() {
        return id;
    }

    /**
     * Records the persisted {@code ServiceClient} identifier.
     *
     * @param id Integer the persisted client row ID
     * @since 2026-11-28
     */
    public void setId(Integer id) {
        this.id = id;
    }

    public String getConsumerKey() {
        return consumerKey;
    }

    public String getSecret() {
        return secret;
    }

    public String getName() {
        return name;
    }

    public String getUri() {
        return uri;
    }

    public String getLoginName() {
        return loginName;
    }

    public void setLoginName(String loginName) {
        this.loginName = loginName;
    }

    public String getCallbackUri() { 
        return callbackUri; 
    }

    public void setCallbackUri(String v) { 
        this.callbackUri = v; 
    }

}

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
 * File: UserSubject.java
 *
 * Purpose:
 *   Lightweight domain model representing the OAuth 1.0a resource owner
 *   (end-user) bound to a token or request. Encapsulates only stable,
 *   non-sensitive identifiers and role hints.
 *
 * Responsibilities:
 *   • Identify the authenticated user who approved or owns a token.
 *   • Provide a stable loginName (e.g., providerNo, staffId, patientId).
 *   • Optionally carry a list of roles/permissions for downstream checks.
 *
 * Context / Why Added:
 *   Linked to RequestToken during authorization and carried forward in
 *   AccessToken to avoid re-querying session state on every request.
 *
 * Notes:
 *   • Keep immutable where possible for thread safety.
 *   • equals/hashCode should be based on stable IDs (not display fields).
 *   • Do not include secrets, session identifiers, or volatile data.
 *   • Limit PII; log only non-sensitive identifiers if needed.
 *   • Safe for token persistence/serialization, but version carefully if
 *     the model evolves.
 */

package io.github.carlos_emr.carlos.webserv.oauth;

import java.util.List;

public class UserSubject {

    // Stable identifier for the user (e.g., providerNo or username)
    private String loginName;
    
    // Optional list of roles/permissions associated with this subject
    private List<String> roles;

    public UserSubject(String loginName, List<String> roles) {
        this.loginName = loginName;
        this.roles = roles;
    }

    public String getLoginName() {
        return loginName;
    }

    public List<String> getRoles() {
        return roles;
    }
}

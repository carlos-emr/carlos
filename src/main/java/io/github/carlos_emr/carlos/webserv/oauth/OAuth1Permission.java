/**
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * File: OAuth1Permission.java
 *
 * Purpose:
 *   Domain model representing an OAuth 1.0a scope/permission granted to
 *   a client application. Encapsulates the identifier and optional
 *   descriptive text.
 *
 * Responsibilities:
 *   • Store the canonical scope identifier (e.g., "read", "write").
 *   • Optionally provide a description or constraints associated
 *     with the scope.
 *   • Used by request/authorization flows to track what a client
 *     is permitted to access.
 *
 * Context / Why Added:
 *   Supports fine-grained access control in OAuth 1.0a by attaching
 *   specific scopes to RequestTokens and AccessTokens.
 *
 * Notes:
 *   • Keep scope names canonical/consistent to avoid mismatches.
 *   • Validate or reject unknown scopes at request time to prevent
 *     accidental over-permissioning.
 */

package io.github.carlos_emr.carlos.webserv.oauth;

public class OAuth1Permission {
    private String permission;
    private String description;

    public OAuth1Permission(String permission, String description) {
        this.permission = permission;
        this.description = description;
    }

    public String getPermission() {
        return permission;
    }

    public String getDescription() {
        return description;
    }
}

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
 * File: OAuth1Exception.java
 *
 * Purpose:
 *   Custom unchecked exception type for signaling OAuth 1.0a failures.
 *   Couples an HTTP response code with a short error message that can be
 *   returned to clients.
 *
 * Responsibilities:
 *   • Wrap OAuth-related validation and processing errors (e.g. invalid
 *     signature, missing parameters, expired tokens).
 *   • Carry an HTTP status code so callers can map failures directly
 *     to appropriate responses (e.g. 400, 401).
 *   • Provide a message string suitable for client error bodies.
 *
 * Context / Why Added:
 *   Replaces generic exceptions to enforce consistent error handling
 *   across the OAuth request parsing, verification, and token services.
 *
 * Notes:
 *   • Use 401 for authentication/authorization failures.
 *   • Use 400 for malformed requests or unsupported parameters.
 *   • Avoid including consumer secrets, token secrets, or other sensitive
 *     data in exception messages.
 */

package io.github.carlos_emr.carlos.webserv.oauth;

public class OAuth1Exception extends RuntimeException {
    private final int httpCode;
    public OAuth1Exception(int httpCode, String message) {
        super(message);
        this.httpCode = httpCode;
    }
    public int getHttpCode() { return httpCode; }
}

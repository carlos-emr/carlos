/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.webserv.rest.util;

import org.springframework.http.ResponseEntity;

/**
 * HTTP 404 Not Found REST exception.
 *
 * @since 2026-12-27
 */
public class RestNotFoundException extends RestHttpException {

    private static final long serialVersionUID = 1L;

    /** Creates an HTTP 404 exception with an empty body. */
    public RestNotFoundException() {
        super(404);
    }

    /**
     * Creates an HTTP 404 exception with an internal diagnostic message and empty body.
     *
     * @param message String the internal diagnostic message
     */
    public RestNotFoundException(String message) {
        super(404, message);
    }

    /**
     * Creates an HTTP 404 exception carrying an explicit response.
     *
     * @param response ResponseEntity the explicit response
     */
    public RestNotFoundException(ResponseEntity<?> response) {
        super(response);
    }
}

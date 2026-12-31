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
package io.github.carlos_emr.carlos.integration.olis.web;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;

/**
 * A request of the OLIS search page that is answered with a "no": a status, a code for the script of the page and a
 * text for the user.
 */
final class OlisRefusedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final HttpStatus status;
    private final transient Map<String, Object> reply;

    OlisRefusedException(HttpStatus status, String errorCode, String message) {
        super("OLIS request refused: " + errorCode);
        this.status = status;
        this.reply = new LinkedHashMap<>();
        reply.put("ok", false);
        reply.put("errorCode", errorCode);
        reply.put("message", message);
    }

    /** Adds one more value for the script of the page. */
    OlisRefusedException with(String name, Object value) {
        reply.put(name, value);
        return this;
    }

    void answer(HttpServletResponse response) throws IOException {
        OlisWebReplies.writeJson(response, status.value(), reply);
    }
}

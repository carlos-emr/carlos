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

import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/**
 * Unchecked HTTP exception carrying an explicit {@link ResponseEntity} for CARLOS REST endpoints.
 *
 * <p>Preserves JAX-RS {@code WebApplicationException} semantics: constructors taking only a status
 * and diagnostic message keep the HTTP response body empty (the message stays on
 * {@link #getMessage()} only), while constructors taking a {@link ResponseEntity} carry the exact
 * status, headers, media type, and body.</p>
 *
 * @since 2026-12-27
 */
public class RestHttpException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final transient ResponseEntity<?> response;

    /**
     * Creates an exception carrying an empty response with the given HTTP status code.
     *
     * @param status int the HTTP status code
     */
    public RestHttpException(int status) {
        this("HTTP " + status, ResponseEntity.status(status).build(), null);
    }

    /**
     * Creates an exception carrying an empty response with the given HTTP status.
     *
     * @param status HttpStatus the HTTP status
     */
    public RestHttpException(HttpStatus status) {
        this(Objects.requireNonNull(status, "status").value());
    }

    /**
     * Creates an exception with a diagnostic message and an empty HTTP response body.
     *
     * @param status int the HTTP status code
     * @param message String the internal exception message (not written as the response body)
     */
    public RestHttpException(int status, String message) {
        this(message, ResponseEntity.status(status).build(), null);
    }

    /**
     * Creates an exception with a diagnostic message, cause, and an empty HTTP response body.
     *
     * @param status int the HTTP status code
     * @param message String the internal exception message (not written as the response body)
     * @param cause Throwable the underlying cause
     */
    public RestHttpException(int status, String message, Throwable cause) {
        this(message, ResponseEntity.status(status).build(), cause);
    }

    /**
     * Creates an exception carrying an explicit HTTP response.
     *
     * @param response ResponseEntity the response to write to the caller
     */
    public RestHttpException(ResponseEntity<?> response) {
        this("HTTP " + Objects.requireNonNull(response, "response").getStatusCode().value(), response, null);
    }

    /**
     * Creates an exception carrying an explicit HTTP response and underlying cause.
     *
     * @param response ResponseEntity the response to write to the caller
     * @param cause Throwable the underlying cause
     */
    public RestHttpException(ResponseEntity<?> response, Throwable cause) {
        this("HTTP " + Objects.requireNonNull(response, "response").getStatusCode().value(), response, cause);
    }

    /**
     * Creates an exception with a diagnostic message and an explicit HTTP response.
     *
     * @param message String the internal exception message
     * @param response ResponseEntity the response to write to the caller
     */
    public RestHttpException(String message, ResponseEntity<?> response) {
        this(message, response, null);
    }

    /**
     * Creates an exception with a diagnostic message, explicit HTTP response, and cause.
     *
     * @param message String the internal exception message
     * @param response ResponseEntity the response to write to the caller
     * @param cause Throwable the underlying cause
     */
    public RestHttpException(String message, ResponseEntity<?> response, Throwable cause) {
        super(message, cause);
        this.response = Objects.requireNonNull(response, "response");
    }

    /**
     * Builds an exception carrying a {@code text/plain} response body.
     *
     * @param status int the HTTP status code
     * @param body String the plain-text response body
     * @return RestHttpException the configured exception
     */
    public static RestHttpException text(int status, String body) {
        return new RestHttpException(ResponseEntity.status(status).contentType(MediaType.TEXT_PLAIN).body(body));
    }

    /**
     * Builds an exception carrying an {@code application/json} response body.
     *
     * @param status int the HTTP status code
     * @param body Object the JSON response body
     * @return RestHttpException the configured exception
     */
    public static RestHttpException json(int status, Object body) {
        return new RestHttpException(ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON).body(body));
    }

    /**
     * Returns the carried HTTP status code.
     *
     * @return int the HTTP status code
     */
    public int getStatus() {
        return response.getStatusCode().value();
    }

    /**
     * Returns the carried HTTP response.
     *
     * @return ResponseEntity the HTTP response
     */
    public ResponseEntity<?> getResponse() {
        return response;
    }
}

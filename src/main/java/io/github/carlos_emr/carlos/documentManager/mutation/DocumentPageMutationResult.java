/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager.mutation;

import jakarta.servlet.http.HttpServletResponse;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Immutable HTTP response envelope for {@code documentManager/SplitDocumentPages},
 * {@code documentManager/RotateDocument}, and {@code documentManager/RemoveFirstDocumentPage}.
 *
 * @param httpStatus HTTP status code
 * @param retryAfterHeader optional {@code Retry-After} header value (non-null only on pre-publication 503)
 * @param allowHeader optional {@code Allow} header value (non-null only on 405)
 * @param payload JSON response body map
 * @since 2026-12-19
 */
public record DocumentPageMutationResult(
        int httpStatus,
        String retryAfterHeader,
        String allowHeader,
        Map<String, Object> payload) {

    /**
     * Compact constructor ensuring an unmodifiable ordered JSON map.
     */
    public DocumentPageMutationResult {
        payload = payload == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(payload));
    }

    /**
     * Builds a confirmed HTTP 200 split response.
     *
     * @param sourceRevision verified source PDF SHA-256
     * @param newDocNum newly persisted split document number
     * @return immutable result
     */
    public static DocumentPageMutationResult splitSucceeded(String sourceRevision, int newDocNum) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("success", true);
        body.put("accepted", true);
        body.put("sourceRevision", sourceRevision);
        body.put("newDocNum", newDocNum);
        return new DocumentPageMutationResult(HttpServletResponse.SC_OK, null, null, body);
    }

    /**
     * Builds a confirmed HTTP 200 in-place mutation response.
     *
     * @param newRevision SHA-256 of the newly committed stored PDF bytes
     * @param pageCount committed page count
     * @param documentId modified document identifier
     * @return immutable result
     */
    public static DocumentPageMutationResult inPlaceSucceeded(
            String newRevision, int pageCount, int documentId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("success", true);
        body.put("accepted", true);
        body.put("sourceRevision", newRevision);
        body.put("pageCount", pageCount);
        body.put("document", documentId);
        return new DocumentPageMutationResult(HttpServletResponse.SC_OK, null, null, body);
    }

    /**
     * Builds an HTTP 405 Method Not Allowed response with {@code Allow: POST}.
     *
     * @return immutable result
     */
    public static DocumentPageMutationResult methodNotAllowed() {
        return error(HttpServletResponse.SC_METHOD_NOT_ALLOWED, false, false, false, null, "POST",
                "POST method is required.");
    }

    /**
     * Builds a pre-publication HTTP 409 conflict response with {@code sourceChanged: true}.
     *
     * @param message fixed non-empty refusal message
     * @return immutable result
     */
    public static DocumentPageMutationResult sourceConflict(String message) {
        return error(HttpServletResponse.SC_CONFLICT, false, false, true, null, null, message);
    }

    /**
     * Builds a pre-publication HTTP 503 busy response with {@code Retry-After: 1}.
     *
     * @param message fixed non-empty busy message
     * @return immutable result
     */
    public static DocumentPageMutationResult busy(String message) {
        return error(HttpServletResponse.SC_SERVICE_UNAVAILABLE, false, true, false, "1", null, message);
    }

    /**
     * Builds a post-publication uncertain HTTP 500 response ({@code accepted: true}, no {@code Retry-After}).
     *
     * @param message fixed non-empty uncertain-outcome message
     * @return immutable result
     */
    public static DocumentPageMutationResult uncertainPostPublication(String message) {
        return error(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, true, false, false, null, null, message);
    }

    /**
     * Builds a structured JSON error response.
     *
     * @param httpStatus HTTP status code
     * @param accepted whether on-disk publication occurred before the failure
     * @param retryable whether the client may safely retry the identical request
     * @param sourceChanged whether to include {@code sourceChanged: true}
     * @param retryAfter optional {@code Retry-After} header value
     * @param allow optional {@code Allow} header value
     * @param message fixed non-empty error message
     * @return immutable result
     */
    public static DocumentPageMutationResult error(
            int httpStatus,
            boolean accepted,
            boolean retryable,
            boolean sourceChanged,
            String retryAfter,
            String allow,
            String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("success", false);
        body.put("accepted", accepted);
        body.put("retryable", retryable);
        if (sourceChanged) {
            body.put("sourceChanged", true);
        }
        body.put("error", message);
        return new DocumentPageMutationResult(httpStatus, retryAfter, allow, body);
    }
}

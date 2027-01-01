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
package io.github.carlos_emr.carlos.documentManager.upload;

import jakarta.servlet.http.HttpServletResponse;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Sealed outcome hierarchy serialized by {@code documentManager/documentUpload}
 * as a 1-element JSON array, including refusals written by
 * {@code DocumentIntakeUploadController#refused}.
 *
 * @since 2026-12-19
 */
public sealed interface DocumentUploadOutcome {

    /**
     * Returns the HTTP status code to emit for this outcome.
     *
     * @return HTTP status code
     */
    int httpStatus();

    /**
     * Converts this outcome to the 1-element JSON array payload expected by the uploader UI.
     *
     * @return immutable single-element list of JSON object entries
     */
    List<Map<String, Object>> toJsonArray();

    /**
     * Confirmed upload result (HTTP 200).
     *
     * @param name stored or sanitized filename
     * @param size uploaded byte size
     */
    record Uploaded(String name, long size) implements DocumentUploadOutcome {
        @Override
        public int httpStatus() {
            return HttpServletResponse.SC_OK;
        }

        @Override
        public List<Map<String, Object>> toJsonArray() {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", name);
            item.put("size", size);
            return List.of(item);
        }
    }

    /**
     * The document is stored, but it did not reach the selected inbox or queue (HTTP 200). This is not an error
     * entry: the uploader keeps files with an error for another attempt, which would store the document twice.
     *
     * @param name stored or sanitized filename
     * @param size uploaded byte size
     * @param warning localized text telling the user that the document is saved and was not routed
     */
    record UploadedNotRouted(String name, long size, String warning) implements DocumentUploadOutcome {
        @Override
        public int httpStatus() {
            return HttpServletResponse.SC_OK;
        }

        @Override
        public List<Map<String, Object>> toJsonArray() {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", name);
            item.put("size", size);
            item.put("warning", warning);
            return List.of(item);
        }
    }

    /**
     * Authorization refusal during upload storage (HTTP 403).
     *
     * @param error fixed non-empty authorization refusal text
     */
    record Forbidden(String error) implements DocumentUploadOutcome {
        @Override
        public int httpStatus() {
            return HttpServletResponse.SC_FORBIDDEN;
        }

        @Override
        public List<Map<String, Object>> toJsonArray() {
            return List.of(Map.of("error", error));
        }
    }

    /**
     * Validation or I/O refusal surfaced with HTTP 200 for uploader client compatibility.
     *
     * @param error localized or fixed non-empty refusal message
     */
    record Rejected(String error) implements DocumentUploadOutcome {
        @Override
        public int httpStatus() {
            return HttpServletResponse.SC_OK;
        }

        @Override
        public List<Map<String, Object>> toJsonArray() {
            return List.of(Map.of("error", error));
        }
    }
}

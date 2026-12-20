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
package io.github.carlos_emr.carlos.integration.cms.dto;

import java.util.List;

/**
 * What a CMS reply body said. A reply may have no body at all (HTTP 204), and an error reply can
 * be CMS's own JSON ({@code status}, {@code code}, {@code reason}, {@code errorCodes}) or a FHIR
 * OperationOutcome.
 *
 * @param hasBody    boolean whether there was any body
 * @param readable   boolean whether the body was a JSON object
 * @param success    Boolean the reply's {@code success} flag, or {@code null} when it has none
 * @param hubTopic   String the {@code hub.topic} it named, unchecked, or {@code null}
 * @param status     String its {@code status}, or {@code null}
 * @param code       String its {@code code}, or {@code null}
 * @param reason     String its {@code reason}, already redacted, or {@code null}
 * @param errorCodes List&lt;String&gt; its error codes, each checked against the code pattern
 * @since 2026-12-08
 */
public record CmsReply(
        boolean hasBody,
        boolean readable,
        Boolean success,
        String hubTopic,
        String status,
        String code,
        String reason,
        List<String> errorCodes) {

    /** The reply of a call that returned no body. */
    public static final CmsReply EMPTY = new CmsReply(false, false, null, null, null, null, null, List.of());

    /** A body that was not a JSON object. */
    public static final CmsReply UNREADABLE = new CmsReply(true, false, null, null, null, null, null, List.of());

    /** Copies the list. */
    public CmsReply {
        errorCodes = errorCodes == null ? List.of() : List.copyOf(errorCodes);
    }

    /**
     * @return boolean whether the reply says, in any of its fields, that the event failed
     */
    public boolean saysFailed() {
        return Boolean.FALSE.equals(success) || !errorCodes.isEmpty();
    }

    /**
     * @return boolean whether the body is CMS's own description of an error
     */
    public boolean isServiceError() {
        return readable && (saysFailed() || reason != null || (code != null && !code.startsWith("2")));
    }
}

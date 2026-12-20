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
import java.util.Objects;

/**
 * One attempt to send a CMS event, or an event that could not be sent, as the context log
 * records it (CM07.01). Text from outside CARLOS is redacted and cut when the row is written.
 *
 * @param providerNo       String the signed-in user
 * @param action           String the event or transaction
 * @param attemptNo        int the attempt, counted from one
 * @param hubTopic         String the topic, or {@code null}
 * @param status           String how the attempt ended, as the log spells it
 * @param httpStatus       Integer the HTTP status, or {@code null}
 * @param errorCodes       List&lt;String&gt; the error codes CMS returned
 * @param cmsMessage       String the reason CMS returned, already redacted, or {@code null}
 * @param emrMessage       String what CARLOS concluded, or {@code null}
 * @param requestId        String the {@code X-Request-Id} sent, or {@code null}
 * @param correlationId    String the returned {@code X-Correlation-Id}, or {@code null}
 * @param lobTransactionId String the returned {@code X-LobTxId}, or {@code null}
 * @param gatewayClientId  String the gateway client identifier, or {@code null}
 * @param demographicNo    Integer the patient of a patient event, or {@code null}
 * @param supportRef       String the gateway call's support reference, or {@code null} for one
 *                         to be made
 * @since 2026-12-08
 */
public record CmsLogRecord(
        String providerNo,
        String action,
        int attemptNo,
        String hubTopic,
        String status,
        Integer httpStatus,
        List<String> errorCodes,
        String cmsMessage,
        String emrMessage,
        String requestId,
        String correlationId,
        String lobTransactionId,
        String gatewayClientId,
        Integer demographicNo,
        String supportRef) {

    /** Log status of an acknowledged attempt. */
    public static final String ACKNOWLEDGED = "ACKNOWLEDGED";

    /** Log status of an event that was not sent. */
    public static final String NOT_SENT = "NOT_SENT";

    /** Requires who, what and how it ended; copies the codes. */
    public CmsLogRecord {
        Objects.requireNonNull(providerNo, "providerNo");
        Objects.requireNonNull(action, "action");
        Objects.requireNonNull(status, "status");
        errorCodes = errorCodes == null ? List.of() : List.copyOf(errorCodes);
    }
}

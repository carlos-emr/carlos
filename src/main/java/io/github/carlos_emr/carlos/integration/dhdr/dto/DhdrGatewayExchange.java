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
package io.github.carlos_emr.carlos.integration.dhdr.dto;

import java.time.Instant;

/**
 * One call through the ONE Access Gateway in DHDR's own terms, so that no class but
 * {@code DhdrGatewayService} needs a gateway type. It carries everything the transaction log
 * records of the call (DHDR15.01, OAG04.02).
 *
 * @param kind               Kind how the call ended
 * @param httpStatus         Integer the HTTP status, or {@code null} when none was received
 * @param body               String the response body: the result of a success, or the retained
 *                           body of an error; {@code null} when there is none
 * @param requestIdSent      String the {@code X-Request-Id} CARLOS sent, or {@code null} when nothing was sent
 * @param requestIdReturned  String the {@code X-Request-Id} the gateway returned, or {@code null}
 * @param correlationId      String the returned {@code X-Correlation-Id}, or {@code null}
 * @param lobTransactionId   String the returned {@code X-LobTxId}, the service's own identifier, or {@code null}
 * @param supportRef         String the gateway call's support reference
 * @param reasonCode         String the gateway client's reason when it refused the call, or {@code null}
 * @param startedAt          Instant when the call was started
 * @param completedAt        Instant when it ended
 * @since 2026-12-08
 */
public record DhdrGatewayExchange(
        Kind kind,
        Integer httpStatus,
        String body,
        String requestIdSent,
        String requestIdReturned,
        String correlationId,
        String lobTransactionId,
        String supportRef,
        String reasonCode,
        Instant startedAt,
        Instant completedAt) {

    /** How a call ended, before the body is read. */
    public enum Kind {
        /** HTTP 200, 201 or 204. */
        SUCCESS,
        /** Any other HTTP status. */
        HTTP_ERROR,
        /** No answer within the timeout. */
        TIMEOUT,
        /** A connection, TLS or read failure. */
        TRANSPORT_ERROR,
        /** The reply was over the size limit and was discarded. */
        RESPONSE_TOO_LARGE,
        /** The gateway client's limit on simultaneous calls was reached; nothing was sent. */
        BUSY,
        /** No usable grant: connect ONE ID; nothing was sent. */
        CONNECT_REQUIRED,
        /** An organisation choice is pending; nothing was sent. */
        AUTHORITY_PENDING,
        /** The session's grant is no longer the one this action began under; nothing was sent. */
        CONNECTION_CHANGED,
        /** The gateway settings do not allow the call (origin, product, configuration); nothing was sent. */
        NOT_SET_UP,
        /** Refused by CARLOS for another reason (privilege, maintenance, start-up); nothing was sent. */
        REFUSED_LOCALLY
    }

    /**
     * @return boolean whether a request left CARLOS
     */
    public boolean wasSent() {
        return switch (kind) {
            case SUCCESS, HTTP_ERROR, TIMEOUT, TRANSPORT_ERROR, RESPONSE_TOO_LARGE -> true;
            case BUSY, CONNECT_REQUIRED, AUTHORITY_PENDING, CONNECTION_CHANGED, NOT_SET_UP, REFUSED_LOCALLY -> false;
        };
    }

    /** The body can hold patient data, so it is never printed. */
    @Override
    public String toString() {
        return "DhdrGatewayExchange[kind=" + kind + ", httpStatus=" + httpStatus
                + ", supportRef=" + supportRef + ", reasonCode=" + reasonCode + "]";
    }
}

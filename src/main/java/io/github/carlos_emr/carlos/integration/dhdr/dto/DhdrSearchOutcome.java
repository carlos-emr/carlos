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

/**
 * How a search ended. The name is stored in {@code dhdr_transaction_log.outcome}, and the
 * {@link #status()} in its {@code status} column (DHDR15.01 h).
 *
 * @since 2026-12-08
 */
public enum DhdrSearchOutcome {

    /** Events were returned. */
    RESULTS(Status.SUCCESS),
    /** The service answered and returned no event for the period. */
    NO_RECORDS(Status.SUCCESS),
    /** The patient has blocked access. */
    CONSENT_BLOCKED(Status.SUCCESS),

    /** The service answered with success, no event and an error of its own. */
    SERVICE_REPORTED_ERROR(Status.FAILURE),
    /** A success whose body CARLOS could not read as a FHIR result. */
    UNREADABLE_RESPONSE(Status.FAILURE),
    /** No answer within the timeout, or a transport failure. */
    NOT_RESPONDING(Status.FAILURE),
    /** The reply was larger than CARLOS accepts and was discarded. */
    RESPONSE_TOO_LARGE(Status.FAILURE),
    /** HTTP 5xx. */
    SERVICE_ERROR(Status.FAILURE),
    /** HTTP 400. */
    REQUEST_REJECTED(Status.FAILURE),
    /** HTTP 401: the ONE ID connection was refused. */
    UNAUTHORIZED(Status.FAILURE),
    /** HTTP 404 with a not-found error: the provincial registry does not know the health card number. */
    PATIENT_NOT_FOUND(Status.FAILURE),
    /** HTTP 403, 405, or any other 404: not available with the current settings. */
    NOT_AVAILABLE(Status.FAILURE),
    /** Any other HTTP status. */
    UNEXPECTED_STATUS(Status.FAILURE),

    /** The session holds no usable ONE ID connection; nothing was sent. */
    CONNECT_REQUIRED(Status.NOT_SENT),
    /** A ONE ID organisation choice was started and not finished; nothing was sent. */
    AUTHORITY_PENDING(Status.NOT_SENT),
    /** The ONE ID connection changed while the search was running; nothing more was sent. */
    CONNECTION_CHANGED(Status.NOT_SENT),
    /** The patient record lacks the Ontario health card number or the date of birth. */
    MISSING_PATIENT_DATA(Status.NOT_SENT),
    /** DHDR is enabled but a setting, a toolbar value or an allowed origin is missing. */
    NOT_SET_UP(Status.NOT_SENT),
    /** The gateway's limit on simultaneous calls was reached. */
    BUSY(Status.NOT_SENT),
    /** CARLOS refused the call for another reason of its own (for example, maintenance). */
    REFUSED_LOCALLY(Status.NOT_SENT),
    /** The request's own time budget was used up before the call could start. */
    OUT_OF_TIME(Status.NOT_SENT),
    /** The posted search period was not acceptable; never logged, answered 400. */
    INVALID_REQUEST(Status.NOT_SENT);

    /** The transaction status of DHDR15.01 h, with a third value for a search that never left. */
    public enum Status {
        /** The service answered the search. */
        SUCCESS,
        /** The search was sent and failed. */
        FAILURE,
        /** Nothing was sent. */
        NOT_SENT
    }

    private final Status status;

    DhdrSearchOutcome(Status status) {
        this.status = status;
    }

    /**
     * @return Status the transaction status this outcome is logged with
     */
    public Status status() {
        return status;
    }

    /**
     * @return boolean whether the remedy is to connect ONE ID again
     */
    public boolean isReconnect() {
        return this == CONNECT_REQUIRED || this == UNAUTHORIZED;
    }
}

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
package io.github.carlos_emr.carlos.integration.oneid.gateway;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Typed immutable response returned by {@link OneAccessGatewayClient}, preserving Ontario Health
 * gateway correlation headers ({@code X-Request-Id}, {@code X-Correlation-Id}, {@code X-GtwyTxId},
 * {@code X-LobTxId}), structural FHIR {@code OperationOutcome.issue.code}, and {@code 401}
 * re-authentication signaling without ever exposing payloads in {@link #toString()}.
 *
 * <p>Callers must map error responses via {@link #getOutcomeCategory()} and {@link #getSupportRef()}
 * rather than forwarding raw upstream error bodies directly to browser responses. An error body is
 * kept at all only when the request asked for it
 * ({@link OneAccessGatewayRequest.Builder#retainErrorBody(boolean)}), and then only behind
 * {@link #getErrorBodyBytes()}, for a caller that parses it.</p>
 *
 * @since 2026-12-05
 */
public final class OneAccessGatewayResponse {

    /** Categorized gateway execution outcome per Gateway Transport Spec v1.0 §5.2–§5.3. */
    public enum OutcomeCategory {
        /** HTTP 200/201/204 success. */
        SUCCESS,
        /** HTTP 400 malformed or invalid request. */
        CLIENT_ERROR,
        /** HTTP 401 unauthorized; grant access token was invalidated and fresh ONE ID login/step-up is required. */
        UNAUTHORIZED_REAUTH_REQUIRED,
        /** HTTP 403 forbidden by Ontario Health gateway or upstream LoB. */
        FORBIDDEN,
        /** HTTP 404 resource or endpoint not found. */
        NOT_FOUND,
        /** HTTP 405 HTTP method not allowed. */
        METHOD_NOT_ALLOWED,
        /** HTTP 5xx server/gateway error. */
        SERVER_ERROR,
        /** Socket/read/wall-clock timeout (zero automatic retries). */
        TIMEOUT,
        /** Denied during local pre-flight (non-ON, startup not ready, CDS maintenance, privilege, or grant check). */
        PREFLIGHT_DENIED,
        /** Per-service concurrency semaphore saturated. */
        CONCURRENCY_LIMITED,
        /** TLS/mTLS handshake, DNS, size ceiling, or I/O failure. */
        TRANSPORT_ERROR
    }

    private final OutcomeCategory outcomeCategory;
    private final Integer httpStatus;
    private final String contentType;
    private final byte[] bodyBytes;
    private final byte[] errorBodyBytes;
    private final String xRequestIdSent;
    private final String xRequestIdGateway;
    private final String xCorrelationId;
    private final String xGtwyTxId;
    private final String xLobTxId;
    private final String fhirIssueCode;
    private final String supportRef;
    private final String preflightReasonCode;
    private final boolean reauthRequired;
    private final long durationMs;

    private OneAccessGatewayResponse(Builder b) {
        this.outcomeCategory = b.outcomeCategory;
        this.httpStatus = b.httpStatus;
        this.contentType = b.contentType;
        this.bodyBytes = b.bodyBytes == null ? new byte[0] : Arrays.copyOf(b.bodyBytes, b.bodyBytes.length);
        // Never both: a success has no error body, whatever the builder was handed.
        this.errorBodyBytes = b.errorBodyBytes == null || b.outcomeCategory == OutcomeCategory.SUCCESS
                ? new byte[0] : Arrays.copyOf(b.errorBodyBytes, b.errorBodyBytes.length);
        this.xRequestIdSent = b.xRequestIdSent;
        this.xRequestIdGateway = b.xRequestIdGateway;
        this.xCorrelationId = b.xCorrelationId;
        this.xGtwyTxId = b.xGtwyTxId;
        this.xLobTxId = b.xLobTxId;
        this.fhirIssueCode = b.fhirIssueCode;
        this.supportRef = b.supportRef;
        this.preflightReasonCode = b.preflightReasonCode;
        this.reauthRequired = b.reauthRequired;
        this.durationMs = b.durationMs;
    }

    public static Builder builder(OutcomeCategory outcomeCategory) {
        return new Builder(outcomeCategory);
    }

    public boolean isSuccess() {
        return outcomeCategory == OutcomeCategory.SUCCESS;
    }

    public OutcomeCategory getOutcomeCategory() {
        return outcomeCategory;
    }

    public Integer getHttpStatus() {
        return httpStatus;
    }

    public String getContentType() {
        return contentType;
    }

    /**
     * Returns a defensive copy of the response body bytes for {@link OutcomeCategory#SUCCESS}
     * responses. For non-success responses returns an empty array so callers never accidentally
     * forward raw upstream error bodies to browsers.
     *
     * @return byte[] response body bytes (empty on error)
     */
    public byte[] getBodyBytes() {
        if (!isSuccess()) {
            return new byte[0];
        }
        return Arrays.copyOf(bodyBytes, bodyBytes.length);
    }

    /**
     * Returns the UTF-8 response body string for {@link OutcomeCategory#SUCCESS} responses,
     * or empty string on error.
     *
     * @return String UTF-8 payload on success, empty string otherwise
     */
    public String getBodyUtf8() {
        return isSuccess() ? new String(bodyBytes, StandardCharsets.UTF_8) : "";
    }

    /**
     * Returns a defensive copy of the body of a response that was not a success, when the request
     * asked for it with {@link OneAccessGatewayRequest.Builder#retainErrorBody(boolean)} and the
     * gateway returned one. Empty in every other case, including every success.
     *
     * <p>The bytes come from the provincial service unchanged. A caller parses them (for example a
     * FHIR {@code OperationOutcome}) and shows only what it has parsed and encoded; it never
     * forwards them to a browser or writes them to a log.</p>
     *
     * @return byte[] error response body bytes, or an empty array
     */
    public byte[] getErrorBodyBytes() {
        return Arrays.copyOf(errorBodyBytes, errorBodyBytes.length);
    }

    /**
     * Returns {@link #getErrorBodyBytes()} decoded as UTF-8.
     *
     * @return String UTF-8 error payload, or an empty string
     */
    public String getErrorBodyUtf8() {
        return new String(errorBodyBytes, StandardCharsets.UTF_8);
    }

    public String getXRequestIdSent() {
        return xRequestIdSent;
    }

    public String getXRequestIdGateway() {
        return xRequestIdGateway;
    }

    public String getXCorrelationId() {
        return xCorrelationId;
    }

    public String getXGtwyTxId() {
        return xGtwyTxId;
    }

    public String getXLobTxId() {
        return xLobTxId;
    }

    public String getFhirIssueCode() {
        return fhirIssueCode;
    }

    public String getSupportRef() {
        return supportRef;
    }

    /**
     * The reason code of a local refusal ({@link OutcomeCategory#PREFLIGHT_DENIED},
     * {@link OutcomeCategory#CONCURRENCY_LIMITED}), or the more precise reason of a
     * {@link OutcomeCategory#TRANSPORT_ERROR} when the client knows one:
     * {@code AUDIT_COMPLETION_FAILED} or {@link OneAccessGatewayClient#REASON_RESPONSE_TOO_LARGE}.
     *
     * @return String the reason code, or {@code null} when there is none
     */
    public String getPreflightReasonCode() {
        return preflightReasonCode;
    }

    public boolean isReauthRequired() {
        return reauthRequired;
    }

    public long getDurationMs() {
        return durationMs;
    }

    @Override
    public String toString() {
        return "OneAccessGatewayResponse{"
                + "outcomeCategory=" + outcomeCategory
                + ", httpStatus=" + httpStatus
                + ", xRequestIdSent='" + xRequestIdSent + '\''
                + ", xRequestIdGateway='" + xRequestIdGateway + '\''
                + ", xCorrelationId='" + xCorrelationId + '\''
                + ", xGtwyTxId='" + xGtwyTxId + '\''
                + ", xLobTxId='" + xLobTxId + '\''
                + ", fhirIssueCode='" + fhirIssueCode + '\''
                + ", supportRef='" + supportRef + '\''
                + ", reauthRequired=" + reauthRequired
                + ", durationMs=" + durationMs
                + '}';
    }

    /** Builder for {@link OneAccessGatewayResponse}. */
    public static final class Builder {
        private final OutcomeCategory outcomeCategory;
        private Integer httpStatus;
        private String contentType;
        private byte[] bodyBytes;
        private byte[] errorBodyBytes;
        private String xRequestIdSent;
        private String xRequestIdGateway;
        private String xCorrelationId;
        private String xGtwyTxId;
        private String xLobTxId;
        private String fhirIssueCode;
        private String supportRef;
        private String preflightReasonCode;
        private boolean reauthRequired;
        private long durationMs;

        private Builder(OutcomeCategory outcomeCategory) {
            this.outcomeCategory = outcomeCategory;
        }

        public Builder httpStatus(Integer httpStatus) {
            this.httpStatus = httpStatus;
            return this;
        }

        public Builder contentType(String contentType) {
            this.contentType = contentType;
            return this;
        }

        public Builder bodyBytes(byte[] bodyBytes) {
            this.bodyBytes = bodyBytes == null ? null : Arrays.copyOf(bodyBytes, bodyBytes.length);
            return this;
        }

        public Builder errorBodyBytes(byte[] errorBodyBytes) {
            this.errorBodyBytes = errorBodyBytes == null ? null : Arrays.copyOf(errorBodyBytes, errorBodyBytes.length);
            return this;
        }

        public Builder xRequestIdSent(String xRequestIdSent) {
            this.xRequestIdSent = xRequestIdSent;
            return this;
        }

        public Builder xRequestIdGateway(String xRequestIdGateway) {
            this.xRequestIdGateway = xRequestIdGateway;
            return this;
        }

        public Builder xCorrelationId(String xCorrelationId) {
            this.xCorrelationId = xCorrelationId;
            return this;
        }

        public Builder xGtwyTxId(String xGtwyTxId) {
            this.xGtwyTxId = xGtwyTxId;
            return this;
        }

        public Builder xLobTxId(String xLobTxId) {
            this.xLobTxId = xLobTxId;
            return this;
        }

        public Builder fhirIssueCode(String fhirIssueCode) {
            this.fhirIssueCode = fhirIssueCode;
            return this;
        }

        public Builder supportRef(String supportRef) {
            this.supportRef = supportRef;
            return this;
        }

        public Builder preflightReasonCode(String preflightReasonCode) {
            this.preflightReasonCode = preflightReasonCode;
            return this;
        }

        public Builder reauthRequired(boolean reauthRequired) {
            this.reauthRequired = reauthRequired;
            return this;
        }

        public Builder durationMs(long durationMs) {
            this.durationMs = durationMs;
            return this;
        }

        public OneAccessGatewayResponse build() {
            return new OneAccessGatewayResponse(this);
        }
    }
}

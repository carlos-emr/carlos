/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 */
package io.github.carlos_emr.carlos.integration.oneid.protocol;

import java.util.Objects;

/**
 * Fail-closed validation exception raised when a broker {@code id_token}, {@code access_token},
 * {@code logout_token}, or JWKS set violates Ontario Health OIDC or JOSE/JWT security invariants.
 *
 * <p>Messages never contain raw token contents, secrets, or user subjects.</p>
 *
 * @since 2026-12-05
 */
public final class OneIdTokenValidationException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * Structured validation failure reason for deterministic audit and test assertions.
     */
    public enum Reason {
        JWE_POLICY_VIOLATION,
        JWE_DECRYPTION_FAILED,
        MALFORMED_TOKEN,
        DUPLICATE_JSON_KEY,
        FORBIDDEN_JOSE_HEADER,
        UNSUPPORTED_ALGORITHM,
        TOKEN_TYPE_CONFUSION,
        JWKS_UNAVAILABLE,
        JWKS_INVALID,
        SIGNATURE_INVALID,
        CLAIM_ISSUER_MISMATCH,
        CLAIM_SUBJECT_INVALID,
        CLAIM_AUDIENCE_INVALID,
        CLAIM_AZP_MISMATCH,
        CLAIM_IDP_REJECTED,
        CLAIM_TIME_INVALID,
        CLAIM_NONCE_MISMATCH,
        CLAIM_HASH_MISMATCH,
        ACCESS_TOKEN_REPLAY_DETECTED,
        LOGOUT_TOKEN_INVALID,
        LOGOUT_TOKEN_REPLAY_DETECTED
    }

    private final Reason reason;

    /**
     * Constructs a token validation exception.
     *
     * @param reason  Reason structured failure category
     * @param message String non-sensitive diagnostic explanation
     */
    public OneIdTokenValidationException(Reason reason, String message) {
        super(message);
        this.reason = Objects.requireNonNull(reason, "reason");
    }

    /**
     * Constructs a token validation exception with an underlying cause.
     *
     * @param reason  Reason structured failure category
     * @param message String non-sensitive diagnostic explanation
     * @param cause   Throwable underlying parse or crypto failure
     */
    public OneIdTokenValidationException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = Objects.requireNonNull(reason, "reason");
    }

    /**
     * Returns the structured failure reason.
     *
     * @return Reason failure category
     */
    public Reason getReason() {
        return reason;
    }
}

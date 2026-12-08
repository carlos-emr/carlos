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
package io.github.carlos_emr.carlos.integration.oneid.service;

import java.util.Objects;

/**
 * Domain exception for Ontario ONE ID account linking and unlinking failures, carrying an HTTP
 * status mapping (for example {@code 409} on simultaneous duplicate-binding races without implicit
 * account transfer).
 *
 * @since 2026-12-05
 */
public final class OneIdAccountLinkException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /**
     * Structured account-link failure reason.
     */
    public enum Reason {
        RECENT_LOCAL_REAUTH_REQUIRED(403),
        AMBIENT_SSO_VERIFICATION_REQUIRED(403),
        VERIFIED_CONTACT_REQUIRED(400),
        SECURITY_ACCOUNT_INELIGIBLE(403),
        LINK_CONFLICT(409),
        LINK_NOT_FOUND(404),
        MANDATORY_REASON_REQUIRED(400);

        private final int httpStatus;

        Reason(int httpStatus) {
            this.httpStatus = httpStatus;
        }

        public int httpStatus() {
            return httpStatus;
        }
    }

    private final Reason reason;

    /**
     * Constructs an account-link exception.
     *
     * @param reason  Reason structured failure reason
     * @param message String sanitized non-sensitive message
     */
    public OneIdAccountLinkException(Reason reason, String message) {
        super(message);
        this.reason = Objects.requireNonNull(reason, "reason");
    }

    /**
     * Constructs an account-link exception with an underlying cause.
     *
     * @param reason  Reason structured failure reason
     * @param message String sanitized non-sensitive message
     * @param cause   Throwable underlying cause
     */
    public OneIdAccountLinkException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = Objects.requireNonNull(reason, "reason");
    }

    public Reason getReason() {
        return reason;
    }

    public int getHttpStatus() {
        return reason.httpStatus();
    }
}

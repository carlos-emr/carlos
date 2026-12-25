/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2023. Magenta Health. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for
 * Magenta Health
 * Toronto, Ontario, Canada
 */
package io.github.carlos_emr.carlos.utility;

public class EmailSendingException extends Exception {

    /** How an exchange with a mail service went wrong. */
    public enum Reason {
        /** No connection to the mail service. */
        UNREACHABLE,
        /** The mail service did not accept the credentials of the sender account. */
        SIGN_IN_REFUSED,
        /** The mail service refused the email and gave a reply code. */
        REFUSED,
        /** The mail service got the whole email but did not say whether it accepted it. */
        UNCONFIRMED,
        /** Any other failure before the mail service had the whole email. */
        OTHER
    }

    private final Reason reason;
    private final int replyCode;

    public EmailSendingException() {
        super();
        this.reason = null;
        this.replyCode = 0;
    }

    public EmailSendingException(String message) {
        super(message);
        this.reason = null;
        this.replyCode = 0;
    }

    public EmailSendingException(Throwable cause) {
        super(cause);
        this.reason = null;
        this.replyCode = 0;
    }

    public EmailSendingException(String message, Throwable cause) {
        super(message, cause);
        this.reason = null;
        this.replyCode = 0;
    }

    /**
     * @param reason how the exchange with the mail service went wrong
     * @param replyCode the SMTP or HTTP code of the refusal, or 0
     * @param message CARLOS's own words; never the reply of the mail service, which can name the recipient
     * @param cause the failure, or null
     */
    public EmailSendingException(Reason reason, int replyCode, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
        this.replyCode = replyCode;
    }

    /** @return the reason, or null when CARLOS stopped the send itself and the message says why */
    public Reason getReason() {
        return reason;
    }

    /** @return the SMTP or HTTP code of a refusal, or 0 */
    public int getReplyCode() {
        return replyCode;
    }
}

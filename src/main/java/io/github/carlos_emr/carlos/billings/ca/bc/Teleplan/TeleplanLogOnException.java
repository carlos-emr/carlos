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
 */
package io.github.carlos_emr.carlos.billings.ca.bc.Teleplan;

/**
 * Teleplan did not log the user on: it refused the credentials (its message says why), or it gave no reply with a
 * result, so nothing may be sent through the client.
 *
 * <p>Thrown by {@link TeleplanService#getTeleplanAPI} and {@link TeleplanService#getTeleplanAPIForSend}.</p>
 *
 * @since 2026-12-09
 */
public class TeleplanLogOnException extends Exception {

    private static final long serialVersionUID = 1L;

    /** Teleplan's result for the right user name and password when the password has to be changed first. */
    private static final String EXPIRED_PASSWORD = "EXPIRED.PASSWORD";

    /** Teleplan's result for the log on, or {@code null} when it did not answer. */
    private final String result;

    /** For a log on that Teleplan did not answer. */
    public TeleplanLogOnException(String message) {
        super(message);
        this.result = null;
    }

    /**
     * For a log on that Teleplan refused.
     *
     * @param result Teleplan's result, any but {@code SUCCESS}
     * @param teleplanMessage Teleplan's own message, which may be blank
     */
    public TeleplanLogOnException(String result, String teleplanMessage) {
        super(teleplanMessage);
        this.result = result;
    }

    /** Whether Teleplan answered and refused, so that the message is its own; otherwise it gave no answer. */
    public boolean isRefusal() {
        return result != null;
    }

    /** Whether Teleplan refused because the password has expired; it then refuses every log on until it is changed. */
    public boolean isPasswordExpired() {
        return EXPIRED_PASSWORD.equals(result);
    }
}

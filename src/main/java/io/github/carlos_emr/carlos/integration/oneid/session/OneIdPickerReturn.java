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
package io.github.carlos_emr.carlos.integration.oneid.session;

import jakarta.servlet.http.HttpSession;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;

/**
 * Where to send a user once the organisation picker has finished, for a "Connect ONE ID" that
 * named a return destination and had to stop at the picker first.
 *
 * <p>Without this the picker always ends on the ONE ID account page, so a reconnect started from
 * another feature (a provincial search, for example) would lose its way back whenever the user has
 * more than one organisation. The callback keeps the attempt's destination in the HTTP session when
 * it sends the user to the picker; the picker's last redirect reads it.</p>
 *
 * <p>What is kept is the <em>name</em> of a {@link OneIdReturnDestination}, never an address, so the
 * closed list still decides where a redirect can go. It is bound to one pending grant and expires
 * after {@link #LIFETIME}: an abandoned reconnect cannot redirect a later, unrelated use of the
 * picker, because by then the kept value names another grant or is too old. Callers discard it on
 * every outcome of a picker submission.</p>
 *
 * @since 2026-12-08
 */
public final class OneIdPickerReturn {

    /** Session attribute holding the kept destination, as one string. */
    static final String SESSION_ATTRIBUTE = "oneIdPickerReturn";

    /** How long a kept destination can be used. */
    static final Duration LIFETIME = Duration.ofMinutes(15);

    /** The picker's destination when nothing usable is kept. */
    static final OneIdReturnDestination DEFAULT_DESTINATION = OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT;

    private static final String SEPARATOR = "|";

    private OneIdPickerReturn() {
    }

    /**
     * Keeps a destination for the picker's last redirect, replacing any kept before.
     *
     * <p>Nothing is kept, and anything kept before is removed, when the destination is the
     * picker's default or the picker itself, or when the grant is not identified.</p>
     *
     * @param session            HttpSession the user's session, or {@code null}
     * @param destination        OneIdReturnDestination where the reconnect asked to end
     * @param grantHandleSha256  String SHA-256 (hex) of the pending grant's handle
     * @param now                Instant the current time
     */
    public static void keep(
            HttpSession session, OneIdReturnDestination destination, String grantHandleSha256, Instant now) {
        if (session == null) {
            return;
        }
        if (destination == null
                || destination == DEFAULT_DESTINATION
                || destination == OneIdReturnDestination.ONEID_UAO_SELECT
                || grantHandleSha256 == null
                || grantHandleSha256.isBlank()
                || grantHandleSha256.contains(SEPARATOR)
                || now == null) {
            discard(session);
            return;
        }
        long expiresAt = now.plus(LIFETIME).getEpochSecond();
        // A single string, so the attribute survives session persistence without a class of its own.
        session.setAttribute(SESSION_ATTRIBUTE,
                destination.name() + SEPARATOR + grantHandleSha256 + SEPARATOR + expiresAt);
    }

    /**
     * Returns where the picker should send the user: the kept destination when it was kept for
     * this grant and has not expired, otherwise the ONE ID account page. Removes nothing; the
     * caller discards the kept value when the submission ends.
     *
     * @param session            HttpSession the user's session, or {@code null}
     * @param grantHandleSha256  String SHA-256 (hex) of the handle of the grant the picker acted on
     * @param now                Instant the current time
     * @return OneIdReturnDestination never {@code null}
     */
    public static OneIdReturnDestination resolve(HttpSession session, String grantHandleSha256, Instant now) {
        if (session == null || grantHandleSha256 == null || grantHandleSha256.isBlank() || now == null) {
            return DEFAULT_DESTINATION;
        }
        Object kept;
        try {
            kept = session.getAttribute(SESSION_ATTRIBUTE);
        } catch (IllegalStateException invalidated) {
            return DEFAULT_DESTINATION;
        }
        if (!(kept instanceof String value)) {
            return DEFAULT_DESTINATION;
        }
        String[] parts = value.split("\\" + SEPARATOR, -1);
        if (parts.length != 3) {
            return DEFAULT_DESTINATION;
        }
        if (!MessageDigest.isEqual(
                parts[1].getBytes(StandardCharsets.UTF_8), grantHandleSha256.getBytes(StandardCharsets.UTF_8))) {
            return DEFAULT_DESTINATION;
        }
        long expiresAt;
        try {
            expiresAt = Long.parseLong(parts[2]);
        } catch (NumberFormatException malformed) {
            return DEFAULT_DESTINATION;
        }
        if (now.getEpochSecond() >= expiresAt) {
            return DEFAULT_DESTINATION;
        }
        OneIdReturnDestination destination;
        try {
            destination = OneIdReturnDestination.valueOf(parts[0]);
        } catch (IllegalArgumentException unknown) {
            return DEFAULT_DESTINATION;
        }
        return destination == OneIdReturnDestination.ONEID_UAO_SELECT ? DEFAULT_DESTINATION : destination;
    }

    /**
     * Removes any kept destination. Safe on a missing or already invalidated session.
     *
     * @param session HttpSession the user's session, or {@code null}
     */
    public static void discard(HttpSession session) {
        if (session == null) {
            return;
        }
        try {
            session.removeAttribute(SESSION_ATTRIBUTE);
        } catch (IllegalStateException invalidated) {
            // The session ended on the way; there is nothing left to remove.
        }
    }
}

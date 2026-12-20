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

import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchContext;

import java.time.Duration;

/**
 * The user's ONE ID connection as read once at the start of a search or a consent step. Every
 * gateway call of that action is bound to the grant in {@code context}, so the addresses, the
 * organisation and the audit rows of one action belong to one sign-in.
 *
 * @param state           State whether the connection can be used, and if not, why
 * @param context         OneIdLaunchContext the grant's launch context; {@code null} unless usable
 * @param gatewayClientId String the gateway client identifier of the active profile, for the
 *                        transaction log; {@code null} unless usable
 * @param wholeCall       Duration the longest one gateway call can take under the active profile;
 *                        {@code null} unless usable
 * @since 2026-12-08
 */
public record DhdrConnection(State state, OneIdLaunchContext context, String gatewayClientId, Duration wholeCall) {

    /** Whether the connection can be used. */
    public enum State {
        /** A live grant whose token confirms its organisation. */
        READY,
        /** No usable grant, or one whose token did not confirm its organisation: connect ONE ID. */
        CONNECT_REQUIRED,
        /** The user started choosing an organisation and has not finished. */
        AUTHORITY_PENDING
    }

    /**
     * @param state State one of the two states without a connection
     * @return DhdrConnection a connection that cannot be used
     */
    public static DhdrConnection unusable(State state) {
        if (state == State.READY) {
            throw new IllegalArgumentException("a usable connection needs its context");
        }
        return new DhdrConnection(state, null, null, null);
    }

    /**
     * @return boolean whether gateway calls can be made
     */
    public boolean isReady() {
        return state == State.READY;
    }
}

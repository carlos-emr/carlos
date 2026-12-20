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
package io.github.carlos_emr.carlos.integration.dhdr.command;

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes;

import java.util.Objects;

/**
 * {@code dhdr/consentDecision}: the user's answer to the consent prompt for one blocked search
 * (DHDR09.04).
 *
 * @param demographicNo       int the patient the request was authorised for
 * @param searchTransactionId long the {@code dhdr_transaction_log} row of the blocked search
 * @param decision            DhdrConsentCodes.Decision what the user chose
 * @param reason              String the user's reason, trimmed, at most 512 characters, or {@code null};
 *                            kept for Continue and Refuse only
 * @since 2026-12-08
 */
public record DhdrConsentDecisionCommand(
        int demographicNo, long searchTransactionId, DhdrConsentCodes.Decision decision, String reason) {

    /** The most characters a reason may hold: the length of its column. */
    public static final int MAX_REASON = 512;

    /** Requires a decision and a reason that fits its column; drops a reason a Cancel carries. */
    public DhdrConsentDecisionCommand {
        Objects.requireNonNull(decision, "decision");
        if (searchTransactionId <= 0) {
            throw new IllegalArgumentException("a decision names a logged search");
        }
        reason = reason == null || reason.isBlank() || decision == DhdrConsentCodes.Decision.CANCEL
                ? null : reason.trim();
        if (reason != null && reason.length() > MAX_REASON) {
            throw new IllegalArgumentException("a reason holds at most " + MAX_REASON + " characters");
        }
    }

    @Override
    public String toString() {
        return "DhdrConsentDecisionCommand[searchTransactionId=" + searchTransactionId + ", decision=" + decision
                + ", hasReason=" + (reason != null) + "]";
    }
}

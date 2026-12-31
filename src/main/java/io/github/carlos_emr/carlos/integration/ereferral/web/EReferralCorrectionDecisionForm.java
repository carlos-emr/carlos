/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.ereferral.web;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.Optional;

/**
 * What a clinician decides about a correction that waits beside a referral.
 *
 * @param decision           {@code accept} or {@code keep}
 * @param correctionReceived when the correction that the page showed had arrived
 * @param contentApplied     the time of the values that the page showed as the present ones; empty when it knew none
 * @since 2026-12-31
 */
public record EReferralCorrectionDecisionForm(String serviceRequestId, String decision, String correctionReceived,
        String contentApplied) {

    /** The decision, read. */
    record Decision(boolean accept, LocalDateTime received, LocalDateTime contentApplied) {
    }

    /** @return the decision, or empty when a value of the form cannot be read */
    Optional<Decision> read() {
        boolean accept = "accept".equals(decision);
        if (correctionReceived == null || !accept && !"keep".equals(decision)) {
            return Optional.empty();
        }
        try {
            LocalDateTime applied = contentApplied == null || contentApplied.isBlank()
                    ? null : LocalDateTime.parse(contentApplied);
            return Optional.of(new Decision(accept, LocalDateTime.parse(correctionReceived), applied));
        } catch (DateTimeParseException _) {
            return Optional.empty();
        }
    }
}

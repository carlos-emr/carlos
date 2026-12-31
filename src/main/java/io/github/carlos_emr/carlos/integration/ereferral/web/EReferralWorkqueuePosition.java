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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;

/**
 * The place of a row in the queue. The next page starts after that of the last row shown, so a referral that did not
 * change is never skipped when others change or close in the meantime.
 *
 * @param closed whether the row is in the section of the closed referrals, which comes after the open ones
 * @since 2026-12-31
 */
record EReferralWorkqueuePosition(boolean closed, LocalDateTime changed, long id) {

    private static final Pattern TEXT = Pattern.compile("(open|closed)_([\\dT:.-]{16,29})_([1-9]\\d{0,17})");

    static EReferralWorkqueuePosition of(EReferralRequest row, boolean closed) {
        return new EReferralWorkqueuePosition(closed, row.getLastUpdateDate(), row.getId());
    }

    /** Reads what {@link #toString()} has written into the address of the next page. */
    static Optional<EReferralWorkqueuePosition> parse(String text) {
        Matcher parts = TEXT.matcher(text);
        if (!parts.matches()) {
            return Optional.empty();
        }
        try {
            return Optional.of(new EReferralWorkqueuePosition("closed".equals(parts.group(1)),
                    LocalDateTime.parse(parts.group(2)), Long.parseLong(parts.group(3))));
        } catch (DateTimeParseException _) {
            return Optional.empty();
        }
    }

    @Override
    public String toString() {
        return (closed ? "closed_" : "open_") + changed + "_" + id;
    }
}

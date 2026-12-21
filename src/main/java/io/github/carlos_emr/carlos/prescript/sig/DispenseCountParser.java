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
package io.github.carlos_emr.carlos.prescript.sig;

import java.math.BigDecimal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static io.github.carlos_emr.carlos.prescript.sig.SigVocabulary.*;

/**
 * Reads the dispensing counts written in directions ({@code dispense 30 tablets}) and checks a
 * proposed quantity against them.
 *
 * @since 2026-12-20
 */
public final class DispenseCountParser {

    /** Shared stateless default instance. */
    public static final DispenseCountParser DEFAULT = new DispenseCountParser();

    private static final Pattern DISPENSING_UNIT = Pattern.compile(COUNTED_UNIT, Pattern.CASE_INSENSITIVE);

    private static final Pattern WRITTEN_DISPENSE_COUNT = Pattern.compile(
            "\\bdispensed?\\h++" + DISPENSE_COUNT + "(?=\\h++for\\h++[0-9]|\\h*+(?:[).;\\r\\n]|$"
                    + "|,\\h*+(?:no|[0-9]++)\\h++(?:repeats?|refills?)\\b))", Pattern.CASE_INSENSITIVE);

    /**
     * Returns {@code true} when the written instruction states an explicit dispensing count
     * (e.g. {@code dispense 30 tablets}) that disagrees with the proposed count.
     *
     * <p>Reads the {@link SigText} normal form. Directions above {@link SigText#MAX_LENGTH} are saved
     * as written with nothing parsed (owner decision D3), so no count is read from them and they
     * never conflict: this check runs before a prescription is issued and must not block that save.
     *
     * @param written  String written prescription text
     * @param proposed BigDecimal proposed quantity amount, or {@code null}
     * @param unit     String recorded dispensing unit (may be {@code null} for bare counts)
     * @return boolean {@code true} when a written tablet/capsule count conflicts with {@code proposed}
     */
    public boolean conflicts(String written, BigDecimal proposed, String unit) {
        if (written == null || proposed == null) {
            return false;
        }
        SigText sigText = SigText.of(written);
        if (sigText.tooLong()) {
            return false;
        }
        Matcher supply = WRITTEN_DISPENSE_COUNT.matcher(sigText.text());
        if (!supply.find()) {
            return false;
        }
        if (unit != null && !DISPENSING_UNIT.matcher(unit).matches()) {
            return false;
        }
        do {
            if (proposed.compareTo(new BigDecimal(supply.group(1))) != 0) {
                return true;
            }
        } while (supply.find());
        return false;
    }

    /**
     * Returns {@code true} when {@code written} contains any explicit {@code dispense N tabs/caps} count.
     *
     * @param written String written prescription text
     * @return boolean {@code true} if an explicit dispense count is present
     */
    public boolean hasWrittenCount(String written) {
        return written != null && WRITTEN_DISPENSE_COUNT.matcher(written).find();
    }
}

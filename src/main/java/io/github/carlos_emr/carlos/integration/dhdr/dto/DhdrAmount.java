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

import java.math.BigDecimal;

/**
 * A number with its unit, as DHDR returned it: a quantity, a dose, a days' supply.
 *
 * @param value BigDecimal the number, or {@code null} when only a unit was returned
 * @param unit  String the unit as returned, or {@code null}
 * @since 2026-12-08
 */
public record DhdrAmount(BigDecimal value, String unit) {

    /**
     * The most digits a number may have after the point, or zeros before it, to be written out in
     * full. Past it the number is written with an exponent: a reply's "1e999999999" would otherwise
     * become a string of a billion characters.
     */
    private static final int PLAIN_SCALE_LIMIT = 20;

    /**
     * @param number BigDecimal a number DHDR returned, not {@code null}
     * @return String the number without trailing zeros, written out in full ("0.5", "1000") while
     *         that stays short, and with an exponent ("1E+40") beyond it
     */
    public static String plainText(BigDecimal number) {
        BigDecimal stripped = number.stripTrailingZeros();
        int scale = stripped.scale();
        // Two comparisons rather than Math.abs, which leaves Integer.MIN_VALUE negative.
        return scale > PLAIN_SCALE_LIMIT || scale < -PLAIN_SCALE_LIMIT ? stripped.toString() : stripped.toPlainString();
    }

    /**
     * @return String the number without trailing zeros, then the unit, for example "500 mg";
     *         empty when neither is present
     */
    public String display() {
        StringBuilder text = new StringBuilder();
        if (value != null) {
            text.append(plainText(value));
        }
        if (unit != null && !unit.isBlank()) {
            if (text.length() > 0) {
                text.append(' ');
            }
            text.append(unit.trim());
        }
        return text.toString();
    }
}

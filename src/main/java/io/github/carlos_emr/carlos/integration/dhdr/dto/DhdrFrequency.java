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
 * How often a dose is taken, as the structured timing of a dosage instruction gives it:
 * {@code count} times (up to {@code countMax}) in every {@code period} (up to {@code periodMax})
 * of {@code periodUnit}. The page words it; nothing here is display text except {@code code}.
 *
 * @param count      Integer how many times, or {@code null}
 * @param countMax   Integer the upper number of times, or {@code null}
 * @param period     BigDecimal the length of the period, or {@code null}
 * @param periodMax  BigDecimal the upper length of the period, or {@code null}
 * @param periodUnit String the FHIR unit of time ({@code s}, {@code min}, {@code h}, {@code d},
 *                   {@code wk}, {@code mo}, {@code a}), or {@code null}
 * @param code       String the timing abbreviation or its text when one was returned (for example
 *                   "BID"), or {@code null}
 * @since 2026-12-08
 */
public record DhdrFrequency(
        Integer count,
        Integer countMax,
        BigDecimal period,
        BigDecimal periodMax,
        String periodUnit,
        String code) {

    /**
     * @return boolean whether nothing at all was returned
     */
    public boolean isEmpty() {
        return count == null && countMax == null && period == null && periodMax == null
                && periodUnit == null && code == null;
    }
}

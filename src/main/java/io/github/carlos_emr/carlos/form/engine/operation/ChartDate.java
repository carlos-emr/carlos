/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.operation;

import io.github.carlos_emr.carlos.commn.model.CdsTemporalPrecisionException;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsTemporalNativeDateDto;
import java.time.LocalDate;
import java.util.Date;
import java.util.Locale;

/**
 * Stored date with what is known of it. Only the year or the month of an event can be known; the stored day is then a
 * placeholder that must never be shown or calculated with.
 *
 * @param day  null when the day is not known
 * @param text the known part, for example {@code 2019-04}, or null
 */
record ChartDate(LocalDate day, String text) {
    static ChartDate of(Date stored, String partialFormat) {
        String normalized = partialFormat == null ? null : partialFormat.strip().toUpperCase(Locale.ROOT);
        try {
            var known = CdsTemporalNativeDateDto.from(stored, normalized);
            return new ChartDate(known.isExact() ? Row.day(stored) : null, known.getValue());
        } catch (CdsTemporalPrecisionException _) {
            // An unrecognized partial_date format must not crash chart reads or fabricate day 01.
            return new ChartDate(null, null);
        }
    }
}

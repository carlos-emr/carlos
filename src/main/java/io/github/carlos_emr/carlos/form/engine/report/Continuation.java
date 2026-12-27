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
package io.github.carlos_emr.carlos.form.engine.report;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** What the sheets could not show: listed on the pages behind them, or a reason to refuse the report. */
final class Continuation {
    /** @param reference mark on the sheet that leads here, empty when the sheet has none */
    record Entry(String reference, String label, String text) { }

    final List<Entry> overflowing = new ArrayList<>();
    final List<Entry> notOnChart = new ArrayList<>();
    /** Words behind the signs that the package puts beside its marks. */
    final Set<String> notes = new LinkedHashSet<>();
    final Set<String> refused = new LinkedHashSet<>();

    /** Keeps the complete text and returns the reference to print in its place. An answer that several sheets show is listed once. */
    String keep(String label, String text) {
        for (Entry known : overflowing) {
            if (known.label().equals(label) && known.text().equals(text)) return known.reference();
        }
        String reference = "(" + letters(overflowing.size()) + ")";
        overflowing.add(new Entry(reference, label, text));
        return reference;
    }

    /** a to z, then aa, ab and so on. Never a digit: a sign with a number beside a printed unit would be read as a value. */
    static String letters(int index) {
        String last = Character.toString('a' + index % 26);
        return index < 26 ? last : letters(index / 26 - 1) + last;
    }
}

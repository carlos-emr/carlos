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
package io.github.carlos_emr.carlos.form.engine.store;

import io.github.carlos_emr.carlos.form.engine.plan.KeptGroup;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord.Undisplayed;

/**
 * A stored value that is not the answer of a question. A record that continues elsewhere carries all of them, also the
 * empty ones and those that nobody is shown.
 *
 * @param label wording of the package for it, or null
 * @param text exact stored text, null for SQL NULL
 * @param binary {@code text} is the content as hexadecimal digits
 * @param noDate a date column holds something that is no date, for example 0000-00-00
 * @param disclosed whether it says something that the clinician has to see
 * @param list where the clinician sees it
 * @param group repeating group and {@code row} key it belongs to, null for the record itself
 */
record KeptValue(String column, String label, String text, boolean binary, boolean noDate, boolean disclosed, KeptGroup list,
                 String group, String row) {
    Undisplayed shown() {
        return new Undisplayed(column, label, binary ? "[" + text.length() / 2 + " bytes]" : text, noDate, list);
    }

    @Override
    public String toString() {
        return "KeptValue[" + column + "]";
    }
}

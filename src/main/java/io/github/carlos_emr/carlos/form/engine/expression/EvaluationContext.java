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
package io.github.carlos_emr.carlos.form.engine.expression;

import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Values that one evaluation can read. Implementations return {@code null} for a missing value. */
public interface EvaluationContext {
    Object item(String linkId);

    List<Object> column(String linkId);

    /**
     * Text of a current answer outside repeating groups exactly as it was written or stored, also when it is no value of its
     * type and {@link #item} is therefore missing.
     */
    default String written(String linkId) {
        throw new UnsupportedOperationException("This context does not know the text of an answer");
    }

    /** Answer in the revision that was opened. */
    Object stored(String linkId);

    Object fact(String name);

    Object derived(String name);

    /** Output field of an operation, or all its rows when {@code field} is null. */
    Object result(String operation, String field);

    Object parameter(String name);

    Object variable(String name);

    /**
     * {@code isNew}, {@code isReadOnly}, {@code created}, {@code edited}, {@code author}, {@code id}, {@code isLatest}, {@code page},
     * {@code origin} of the first revision, and {@code firstRelease}: the release that saved the first revision, which for a new record is the release of the package itself.
     * It is an empty text for the earlier program, and null when it could not be read.
     */
    Object record(String name);

    String submission();

    /** Rows of a repeating group in order, by link id. */
    List<Map<String, Object>> rows(String group);

    /** The same context with the answers of one row in front. */
    EvaluationContext at(Map<String, Object> row);

    ZoneId zone();

    Locale locale();

    /** What is left of the request's work limit. By default every evaluation has the whole limit. */
    default WorkLimit work() {
        return new WorkLimit();
    }
}

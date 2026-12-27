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

import java.util.List;
import java.util.regex.Pattern;

/** Release of a package: three whole numbers without leading zeros. The first part that differs decides, so that 1.10.0 follows 1.9.12. */
public record Release(List<String> parts) implements Comparable<Release> {
    private static final Pattern PARTS = Pattern.compile("(0|[1-9][0-9]*)[.](0|[1-9][0-9]*)[.](0|[1-9][0-9]*)");

    /** Null when the text is not a release. */
    public static Release of(String text) {
        if (text == null) return null;
        var parts = PARTS.matcher(text);
        return parts.matches() ? new Release(List.of(parts.group(1), parts.group(2), parts.group(3))) : null;
    }

    @Override
    public int compareTo(Release other) {
        for (int i = 0; i < parts.size(); i++) {
            var part = parts.get(i);
            var than = other.parts.get(i);
            // Of two numbers without leading zeros the longer one is greater. A part can be longer than any number type.
            int order = part.length() == than.length() ? part.compareTo(than) : Integer.compare(part.length(), than.length());
            if (order != 0) return order;
        }
        return 0;
    }
}

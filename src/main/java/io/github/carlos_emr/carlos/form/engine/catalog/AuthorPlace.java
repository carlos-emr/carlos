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
package io.github.carlos_emr.carlos.form.engine.catalog;

import java.util.regex.Pattern;

/**
 * Place of a problem in the files that an author writes. Packing puts {@code form.json} and {@code layout.json} into one
 * Questionnaire, so the place in the package would send the author to a file that does not exist in the authoring directory.
 */
final class AuthorPlace {
    private static final Pattern QUESTIONNAIRE = Pattern.compile("assets/questionnaire(?:-([^/]+))?\\.json(!native-layout)?");
    private static final Pattern FILE = Pattern.compile("assets/(?:([^/]+)/)?((?:registration|behaviour|storage|reports)\\.json|locale/[^/]+\\.json)");
    private static final Pattern PAGE = Pattern.compile("^/item(?=/\\d+)");
    private static final Pattern QUESTION = Pattern.compile("(?<=/\\d{1,9})/item(?=/\\d+|$)");
    private static final Pattern OPTION = Pattern.compile("/answerOption/(\\d+)/valueCoding");

    private AuthorPlace() { }

    /** @return for example {@code layout.json#/pages/0}, or null for a place that packing made */
    static String of(String file, String pointer) {
        var questionnaire = QUESTIONNAIRE.matcher(file);
        if (questionnaire.matches()) {
            boolean isLayout = questionnaire.group(2) != null;
            if (isLayout && !pointer.startsWith("/layout")) return null;
            return place(questionnaire.group(1), isLayout ? "layout.json" : "form.json", isLayout ? pointer.substring("/layout".length()) : question(pointer));
        }
        var other = FILE.matcher(file);
        return other.matches() ? place(other.group(1), other.group(2), pointer) : null;
    }

    private static String place(String alternate, String file, String pointer) {
        return (alternate == null ? "" : "alternates/" + alternate + '/') + file + (pointer.isEmpty() ? "" : '#' + pointer);
    }

    private static String question(String pointer) {
        String items = QUESTION.matcher(PAGE.matcher(pointer).replaceFirst("/pages")).replaceAll("/items");
        return OPTION.matcher(items).replaceFirst("/options/$1").replaceFirst("/linkId$", "/id").replaceFirst("/extension/\\d+/valueInteger$", "/max");
    }
}

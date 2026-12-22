/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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

import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import java.util.List;
import java.util.Set;

/**
 * Finds what a paper shows without the name of a question although it is made of answers that are not saved: a derived value, the number of
 * rows, the title. Nobody could tell there that the answer is not saved, so the whole paper needs the mark.
 *
 * @param items questions with an answer that is not saved
 */
record UnsavedValues(FormPlan plan, Set<String> items) {
    boolean areOn(Located report, List<Located> sheets) {
        // A plot stands beside the reports, and a document can name one in its text.
        boolean plots = sheets.stream().anyMatch(sheet -> sheet.has("body") || !sheet.node().findValues("plot").isEmpty());
        return plan.reports().expressions().entrySet().stream().anyMatch(entry -> {
            String place = entry.getKey();
            boolean title = isIn(place, report.at("title")) || isIn(place, report.at("continuation"));
            boolean used = title || sheets.stream().anyMatch(sheet -> isIn(place, sheet)) || plots && place.startsWith("/plots/");
            return used && isMadeOf(entry.getValue(), title);
        });
    }

    private static boolean isIn(String pointer, Located part) {
        return pointer.equals(part.pointer()) || pointer.startsWith(part.pointer() + "/");
    }

    /** @param nameless whether an answer that is read directly has no name on the paper either */
    private boolean isMadeOf(Expression expression, boolean nameless) {
        return expression != null && expression.references().stream().anyMatch(reference -> switch (reference.kind()) {
            case ITEM, WRITTEN, COLUMN -> nameless && items.contains(reference.name());
            case GROUP -> items.stream().anyMatch(item -> reference.name().equals(plan.questions().get(item).group()));
            case DERIVED -> plan.behaviour() != null && isMadeOf(plan.behaviour().derived().get(reference.name()), true);
            default -> false;
        });
    }
}

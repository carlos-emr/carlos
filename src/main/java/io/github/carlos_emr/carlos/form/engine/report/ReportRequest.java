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

import io.github.carlos_emr.carlos.form.engine.expression.EvaluationContext;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One report to render.
 *
 * @param selection ids of selections with a comma between them, null for what the report prints when nobody chooses
 * @param undisplayed recorded values without a visible question, all of them; a package cannot hide one
 * @param unavailable operations of the package that were not read, with the reason in the language of the form, and under
 *        {@link #stored} what the record holds in a form that nobody can read. The paper says so where it would show the result. Under
 *        {@link #unshown} is what a plot says about entries that it has no points for, such as those that this user may not see
 * @param remarks words in the language of the form that belong beside an answer, recorded or not: that a result is an earlier one, that a
 *        suggestion is not confirmed, that this site cannot store the answer
 * @param unsaved questions whose answer is not the one of the record. The paper is marked when one of them is on it, or a value that is made
 *        of one
 * @param correctedFrom release at capture for an explicitly corrected copy, null for all ordinary output
 * @param suggested those of them with a remark that says so. They need no mark where that can be read
 * @param referenceOnlyOnOverflow show just the reference to the complete answer on the continuation page, without repeating its first lines
 */
public record ReportRequest(FormPlan plan, String report, String selection, Answers answers, EvaluationContext context,
                            List<Kept> undisplayed, Map<String, String> unavailable, Map<Cell, String> remarks,
                            Set<String> unsaved, Set<String> suggested, String language, String correctedFrom, boolean referenceOnlyOnOverflow) {
    /**
     * Preserves the ordinary print layout by setting {@code referenceOnlyOnOverflow} to {@code false}.
     * A field may show the opening lines of an answer continued on a later page.
     *
     * @param plan {@link FormPlan} supplying the report
     * @param report String report identifier
     * @param selection String of comma-separated selection IDs or null for the default
     * @param answers {@link Answers} to print
     * @param context {@link EvaluationContext} for expressions on the page
     * @param undisplayed list of {@link Kept} values without a visible question
     * @param unavailable map from operation or stored field keys to localized reason strings
     * @param remarks map from {@link Cell} to localized remarks
     * @param unsaved set of question IDs with unsaved answers
     * @param suggested set of question IDs marked as suggestions
     * @param language String language code used for the form
     * @param correctedFrom String release digest at capture or null for ordinary output
     */
    public ReportRequest(FormPlan plan, String report, String selection, Answers answers, EvaluationContext context,
                         List<Kept> undisplayed, Map<String, String> unavailable, Map<Cell, String> remarks,
                         Set<String> unsaved, Set<String> suggested, String language, String correctedFrom) {
        this(plan, report, selection, answers, context, undisplayed, unavailable, remarks, unsaved, suggested, language, correctedFrom, false);
    }

    public ReportRequest(FormPlan plan, String report, String selection, Answers answers, EvaluationContext context,
                         List<Kept> undisplayed, Map<String, String> unavailable, Map<Cell, String> remarks,
                         Set<String> unsaved, Set<String> suggested, String language) {
        this(plan, report, selection, answers, context, undisplayed, unavailable, remarks, unsaved, suggested, language, null);
    }

    /** Key in {@code unavailable} of a question or repeating group whose stored text is damaged. No operation can have this name. */
    public static String stored(String linkId) {
        return "stored." + linkId;
    }

    /** Key in {@code unavailable} for an operation that left something out, whether or not it gave rows. No operation can have this name. */
    public static String unshown(String operation) {
        return "unshown." + operation;
    }

    /**
     * A stored value without a visible question.
     *
     * @param details only repeats the patient, the clinic, the clinician or technical details of the record; not printed, because the original did not either
     */
    public record Kept(String label, String text, boolean details) { }

    /** Answer of one question, in the row with this key of its repeating group. {@code row} is null outside a group. */
    public record Cell(String item, String row) { }
}

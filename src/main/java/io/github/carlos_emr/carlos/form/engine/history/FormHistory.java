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
package io.github.carlos_emr.carlos.form.engine.history;

import io.github.carlos_emr.carlos.form.engine.status.HandlerState;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import java.util.Set;

/** The one place that lists saved forms, for the chart, the forms page, consultations, exports and the API. */
public interface FormHistory {
    /**
     * Forms that can be started and saved records, newest edit first. The first record of a form with a chart number is its
     * {@link HistoryEntry#latest latest} one, also when a clock was wrong. Each form has a right that opens it. What the
     * user has no right for is in none of the three lists, with one exception: when the chart of an earlier number of a merged
     * patient is closed to the user, a problem of the state {@code WITHHELD} says that records are there, without a name or a number.
     *
     * @throws SecurityException when the user may not see any form of this patient
     */
    ChartForms chart(LoggedInInfo user, int demographicNo);

    /**
     * Records and problems of one form, by form id, source key or registered name. Records that the chart does not list
     * (direct and suppressed sources) are included. Nothing is offered. For a source these are its own records and those
     * that the form which opens it keeps itself: a number belongs to the source of its {@link HistoryEntry#ref reference}.
     *
     * @throws SecurityException when the user has the right of none of the forms behind this name
     */
    ChartForms form(LoggedInInfo user, int demographicNo, String formOrSource);

    /**
     * Records of one form or source in the same order. Those of merged charts are among them, under their own number. Whether the
     * user may not see others is a question for {@link #withheld}.
     *
     * @throws HistoryUnavailable when a part of them could not be read
     */
    default List<HistoryEntry> records(LoggedInInfo user, int demographicNo, String formOrSource) {
        ChartForms found = form(user, demographicNo, formOrSource);
        found.problems().stream().filter(problem -> problem.state() != HandlerState.WITHHELD).findFirst().ifPresent(problem -> {
            throw new HistoryUnavailable(problem);
        });
        return found.records();
    }

    /**
     * Charts, this one or merged ones, with records that {@link #records} leaves out because the user has no right for them.
     * For whatever draws several records together, such as a growth curve: without them it would look complete. A restricted
     * relation that holds nothing for the patient is not among the reasons, so nobody is told of a form that was never used.
     *
     * @throws SecurityException when the user has the right of none of the forms behind this name
     * @throws HistoryUnavailable when nobody can tell
     */
    Set<Integer> withheld(LoggedInInfo user, int demographicNo, String formOrSource);
}

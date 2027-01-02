/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: extracted from encounter/formlist.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import java.util.List;

/**
 * Immutable view model for the paginated chart Forms list ({@code encounter/formlist.jsp}).
 *
 * @param problems    form-handler problems that must be surfaced above the list
 * @param rows        visible rows for the requested page window
 * @param hasPrevious whether a previous page exists
 * @param hasNext     whether a next page exists
 * @param previousUrl encoded link to the previous page
 * @param nextUrl     encoded link to the next page
 */
public record CarlosFormListViewModel(
        List<Problem> problems,
        List<FormRow> rows,
        boolean hasPrevious,
        boolean hasNext,
        String previousUrl,
        String nextUrl) {

    public CarlosFormListViewModel {
        problems = List.copyOf(problems);
        rows = List.copyOf(rows);
    }

    /**
     * One problem alert displayed above the forms table.
     *
     * @param label    optional form or source label
     * @param clinical clinician-facing problem message
     */
    public record Problem(String label, String clinical) {
    }

    /**
     * One saved form row on the current page.
     *
     * @param formName   form display name
     * @param created    formatted creation date, or {@code null} when absent
     * @param edited     formatted edit timestamp, or empty when absent
     * @param problem    optional warning message when the record cannot be opened
     * @param windowName popup window name derived from the form, patient, and creation date
     * @param formUrl    application-relative URL that opens the form record
     * @param currentRow whether this row is the first entry for its creation date within its form type
     * @param rowClass   CSS class controlling the row highlight/stripe color
     */
    public record FormRow(
            String formName,
            String created,
            String edited,
            String problem,
            String windowName,
            String formUrl,
            boolean currentRow,
            String rowClass) {
    }
}

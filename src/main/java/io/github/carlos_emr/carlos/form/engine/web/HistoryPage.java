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
package io.github.carlos_emr.carlos.form.engine.web;

import java.util.List;

/**
 * Saved records of one form of one patient, for the page.
 *
 * @param patientNameAge formatted patient name, sex and age banner text
 * @param form name of the form, null when it is not known or may not be shown
 * @param problems name and sentence of everything that could not be read; without records this does not mean "none saved"
 * @param previousUrl null on the first page
 * @param nextUrl null on the last page
 * @param confidentiality statement of the clinic for the end of the paper, empty when it has set none
 */
public record HistoryPage(String language, int patient, String patientNameAge, String form, List<Row> rows, List<Problem> problems, int total, int page, int pages,
                          String previousUrl, String nextUrl, String formsUrl, String confidentiality) {
    public HistoryPage {
        patientNameAge = patientNameAge == null ? "" : patientNameAge;
        rows = List.copyOf(rows);
        problems = List.copyOf(problems);
    }

    public HistoryPage(String language, int patient, String form, List<Row> rows, List<Problem> problems, int total, int page, int pages,
                       String previousUrl, String nextUrl, String formsUrl, String confidentiality) {
        this(language, patient, "", form, rows, problems, total, page, pages, previousUrl, nextUrl, formsUrl, confidentiality);
    }

    /**
     * Addresses are from the application root.
     *
     * @param release blank for a record from before CARLOS noted the release
     * @param complete null when nobody recorded it
     * @param problem why the record cannot be opened, null when it can; {@code openUrl} then leads to the explanation
     * @param printUrl null when the record cannot be opened or no installed form prints it
     */
    public record Row(int number, String label, String created, String edited, String author, String release, Boolean complete, boolean latest,
                      String problem, String openUrl, String printUrl, String exportUrl) { }

    public record Problem(String label, String text) { }
}

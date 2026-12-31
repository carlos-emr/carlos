/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.casemgmt.web;

/**
 * Which of the patient's notes the chart asks for.
 *
 * @param offset           how many of the newest notes to leave out
 * @param numToReturn      how many notes to answer with
 * @param note_sort        the order of the notes
 * @param filter_roles     the numbers of the roles to show notes of
 * @param filter_providers the numbers of the providers to show notes of
 * @param filter_provider  the same from a page that names one provider
 * @param issues           the numbers of the issues to show notes for
 * @param formOpening      joins this read with the one of the forms panel of the same opening of the chart
 */
public record ChartNotesPageForm(String offset, String numToReturn, String note_sort, String[] filter_roles,
        String[] filter_providers, String[] filter_provider, String[] issues, String formOpening) {
}

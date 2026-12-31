/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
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

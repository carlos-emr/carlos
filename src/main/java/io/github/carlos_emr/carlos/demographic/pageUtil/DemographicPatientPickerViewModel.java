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
 * Modifications by CARLOS Contributors, 2026.
 * Derived from WEB-INF/jsp/demographic/demographicsearch2apptresults.jsp
 * and WEB-INF/jsp/demographic/demographicsearch2reportresults.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.List;

/**
 * Display state shared by the appointment and report patient-picker pages.
 *
 * @param keyword String current search keyword
 * @param searchMode String selected search mode
 * @param ptStatus String patient status filter
 * @param originalPage String validated relative destination action URL
 * @param caisi boolean whether selection returns values to an opener contact form
 * @param formName String opener form name when {@code caisi} is true
 * @param elementName String opener display-name input name when {@code caisi} is true
 * @param elementId String opener demographic-id input name when {@code caisi} is true
 * @param messageId String optional message identifier forwarded on selection
 * @param mobileOptimized boolean whether the session uses mobile styling
 * @param showRecentPatients boolean whether recent patients are displayed instead of keyword results
 * @param showTicklerReturn boolean whether to show the tickler draft return form
 * @param hasTaskTo boolean whether the tickler draft included {@code taskTo}
 * @param taskTo String tickler {@code taskTo} value
 * @param ticklerOriginalPatient String original tickler patient demographic number
 * @param offset int current offset
 * @param limit int page size
 * @param prevOffset int previous page offset
 * @param nextOffset int next page offset
 * @param hasPrevPage boolean whether a previous page button should render
 * @param hasNextPage boolean whether a next page button should render
 * @param showCreateNew boolean whether the empty-results create-patient form should render
 * @param hasNoResults boolean whether the DAO returned {@code null}
 * @param searchHiddenFields List of deduplicated pass-through hidden inputs for the search form
 * @param addFormHiddenFields List of pass-through hidden inputs for the selection form
 * @param nextHiddenFields List of pass-through hidden inputs for the pagination form
 * @param ticklerDraftFields List of hidden inputs for returning to a tickler draft
 * @param createNewFields List of hidden inputs forwarded to new patient creation
 * @param rows List of matching patient rows
 * @since 2027-01-01
 */
public record DemographicPatientPickerViewModel(
        String keyword,
        String searchMode,
        String ptStatus,
        String originalPage,
        boolean caisi,
        String formName,
        String elementName,
        String elementId,
        String messageId,
        boolean mobileOptimized,
        boolean showRecentPatients,
        boolean showTicklerReturn,
        boolean hasTaskTo,
        String taskTo,
        String ticklerOriginalPatient,
        int offset,
        int limit,
        int prevOffset,
        int nextOffset,
        boolean hasPrevPage,
        boolean hasNextPage,
        boolean showCreateNew,
        boolean hasNoResults,
        List<HiddenField> searchHiddenFields,
        List<HiddenField> addFormHiddenFields,
        List<HiddenField> nextHiddenFields,
        List<HiddenField> ticklerDraftFields,
        List<HiddenField> createNewFields,
        List<Row> rows) {

    /** Copies all lists so the view model remains immutable. */
    public DemographicPatientPickerViewModel {
        searchHiddenFields = List.copyOf(searchHiddenFields);
        addFormHiddenFields = List.copyOf(addFormHiddenFields);
        nextHiddenFields = List.copyOf(nextHiddenFields);
        ticklerDraftFields = List.copyOf(ticklerDraftFields);
        createNewFields = List.copyOf(createNewFields);
        rows = List.copyOf(rows);
    }

    /**
     * One hidden form field carrying a forwarded parameter.
     *
     * @param name String HTML input name
     * @param value String HTML input value
     */
    public record HiddenField(String name, String value) {
    }

    /**
     * One selectable patient row in either picker results table.
     *
     * @param demographicNo String patient demographic number
     * @param displayLastName String title-cased last name
     * @param displayFirstName String title-cased first name
     * @param displayFirstMiddle String title-cased first and middle names
     * @param encodedLastName String URI-encoded last name for picker callbacks
     * @param encodedFirstName String URI-encoded first name for picker callbacks
     * @param encodedChartNo String URI-encoded chart number for picker callbacks
     * @param age String patient age text
     * @param rosterStatus String roster status text
     * @param sex String patient sex code
     * @param dob String formatted date of birth
     * @param doctor String resolved MRP display label
     * @param providerNo String MRP provider number
     * @param alternateRow boolean whether to apply alternating row shading
     */
    public record Row(
            String demographicNo,
            String displayLastName,
            String displayFirstName,
            String displayFirstMiddle,
            String encodedLastName,
            String encodedFirstName,
            String encodedChartNo,
            String age,
            String rosterStatus,
            String sex,
            String dob,
            String doctor,
            String providerNo,
            boolean alternateRow) {
    }
}

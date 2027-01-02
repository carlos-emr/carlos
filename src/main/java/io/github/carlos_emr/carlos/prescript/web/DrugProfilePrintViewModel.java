/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.web;

import java.util.List;

/**
 * Immutable view model for {@code WEB-INF/jsp/rx/PrintDrugProfile2.jsp} and
 * {@code WEB-INF/jsp/carlosrx/PrintDrugProfile2.jsp}.
 *
 * @param demographicNo String active patient demographic identifier
 * @param chartContext String signed chart program context token
 * @param printedDate String formatted print date ({@code yyyy-MM-dd})
 * @param surname String patient surname
 * @param firstName String patient first name
 * @param address String patient street address
 * @param city String patient city
 * @param province String Canada Post province/territory abbreviation
 * @param postal String patient postal code
 * @param dobPresent boolean true when patient DOB is recorded
 * @param dobText String formatted DOB ({@code yyyy-MM-dd})
 * @param age int patient age in years
 * @param sex String patient sex
 * @param hin String patient health insurance number
 * @param userFirstName String signed-in user first name
 * @param userLastName String signed-in user last name
 * @param showAll boolean true when showing all prescriptions instead of current only
 * @param selectionActive boolean true when an {@code ids} filter is present
 * @param rawIds String raw comma-separated {@code ids} parameter, or null
 * @param allergySummary String joined active allergy summary, or empty string when omitted
 * @param omittedSelection boolean true when selected IDs included voided or superseded entries
 * @param rowsEmpty boolean true when no rows matched for printing
 * @param rows List<PrintDrugRow> rows to display in the printable table
 * @since 2027-01-01
 */
public record DrugProfilePrintViewModel(
        String demographicNo,
        String chartContext,
        String printedDate,
        String surname,
        String firstName,
        String address,
        String city,
        String province,
        String postal,
        boolean dobPresent,
        String dobText,
        int age,
        String sex,
        String hin,
        String userFirstName,
        String userLastName,
        boolean showAll,
        boolean selectionActive,
        String rawIds,
        String allergySummary,
        boolean omittedSelection,
        boolean rowsEmpty,
        List<PrintDrugRow> rows) {

    /**
     * Compact constructor defensively copying the row list.
     */
    public DrugProfilePrintViewModel {
        rows = rows == null ? List.of() : List.copyOf(rows);
    }

    /**
     * One row in the printable medication profile table.
     *
     * @param ownerDemographicNo String owning patient demographic identifier
     * @param regionalIdentifier String DIN / regional identifier
     * @param customName String custom medication name
     * @param brandName String brand name
     * @param rxDateText String displayed Rx date (partial-date aware in CARLOS Rx)
     * @param startDateUnknown boolean true when start date is unknown
     * @param outline String flattened medication outline
     * @param linkable boolean true when the outline links to {@code ViewStaticScript2}
     * @param longTerm boolean true when flagged long term
     * @param statusKind String status token for CARLOS Rx rendering
     * @param statusDateText String formatted end/status date ({@code yyyy-MM-dd}), or empty
     */
    public record PrintDrugRow(
            String ownerDemographicNo,
            String regionalIdentifier,
            String customName,
            String brandName,
            String rxDateText,
            boolean startDateUnknown,
            String outline,
            boolean linkable,
            boolean longTerm,
            String statusKind,
            String statusDateText) {
    }
}

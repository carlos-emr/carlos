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
 * Immutable view model for {@code WEB-INF/jsp/rx/ShowPreviousPrints.jsp} and
 * {@code WEB-INF/jsp/carlosrx/ShowPreviousPrints.jsp}.
 *
 * @param demographicNo String active patient demographic identifier
 * @param chartContext String signed chart program context token
 * @param printedDate String current print date ({@code yyyy-MM-dd})
 * @param patientFirstName String patient first name
 * @param patientSurname String patient surname
 * @param dobPresent boolean true when patient DOB is recorded
 * @param patientDob String formatted DOB ({@code yyyy-MM-dd})
 * @param originalPrintDate String formatted original print date
 * @param originalProviderName String provider formatted name (or provider number fallback)
 * @param reprints List<PrintEntry> subsequent reprint records
 * @since 2027-01-01
 */
public record PreviousPrintsViewModel(
        String demographicNo,
        String chartContext,
        String printedDate,
        String patientFirstName,
        String patientSurname,
        boolean dobPresent,
        String patientDob,
        String originalPrintDate,
        String originalProviderName,
        List<PrintEntry> reprints) {

    /**
     * Compact constructor defensively copying the reprint list.
     */
    public PreviousPrintsViewModel {
        reprints = reprints == null ? List.of() : List.copyOf(reprints);
    }

    /**
     * One recorded reprint entry.
     *
     * @param printDate String recorded reprint date text
     * @param providerName String provider formatted name (or empty/fallback)
     */
    public record PrintEntry(String printDate, String providerName) {
    }
}

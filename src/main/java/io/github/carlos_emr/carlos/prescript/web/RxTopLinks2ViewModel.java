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
 * Immutable view model for {@code WEB-INF/jsp/rx/TopLinks2.jspf} and
 * {@code WEB-INF/jsp/carlosrx/TopLinks2.jspf}.
 *
 * @param firstName String patient first name
 * @param surname String patient surname
 * @param sex String patient sex label
 * @param age int patient age in years
 * @param formattedDob String formatted patient date of birth
 * @param demographicNo String positive demographic identifier
 * @param loggedInProviderNo String provider number of the signed-in user
 * @param canWriteRx boolean true when the user holds write access to {@code _rx} for this patient
 * @param pharmacies List<PharmacyOption> preferred pharmacies for the dropdown selector
 * @param statusSettings StatusSettings JSON configuration for DrugRef status polling
 * @since 2027-01-01
 */
public record RxTopLinks2ViewModel(
        String firstName,
        String surname,
        String sex,
        int age,
        String formattedDob,
        String demographicNo,
        String loggedInProviderNo,
        boolean canWriteRx,
        List<PharmacyOption> pharmacies,
        StatusSettings statusSettings) {

    /**
     * Compact constructor defensively copying the pharmacy list.
     */
    public RxTopLinks2ViewModel {
        pharmacies = pharmacies == null ? List.of() : List.copyOf(pharmacies);
    }

    /**
     * One option in the preferred pharmacy selector.
     *
     * @param name String pharmacy display name
     * @param address String street address
     * @param city String city name
     * @param fax String fax number
     * @param json String Jackson-serialized pharmacy payload consumed by {@code populatePharmacy}
     */
    public record PharmacyOption(String name, String address, String city, String fax, String json) {
    }

    /**
     * Client-side configuration for the DrugRef status script.
     *
     * @param statusUrl String context-prefixed DrugRef status endpoint URL
     * @param msgUnavailable String localized unavailable message
     * @param msgUnavailableContact String localized unreachable message
     * @param msgUpdating String localized rebuilding message
     * @param supportsAutoRefresh boolean true for the classic Rx workspace cache-stagger poll
     */
    public record StatusSettings(
            String statusUrl,
            String msgUnavailable,
            String msgUnavailableContact,
            String msgUpdating,
            boolean supportsAutoRefresh) {
    }
}

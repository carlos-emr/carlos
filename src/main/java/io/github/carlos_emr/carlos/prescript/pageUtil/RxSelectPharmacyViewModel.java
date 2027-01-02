/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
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
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.util.List;

/**
 * Immutable view model for {@code SelectPharmacy2.jsp} under both {@code /rx} and {@code /carlosrx}.
 *
 * @param sessionValid whether the request has a valid authorized {@code RxSessionBean}
 * @param demographicNo authorized patient demographic number
 * @param chartContext optional originating chart program context token
 * @param surname patient surname
 * @param firstName patient first name
 * @param canEditPharmacy whether the caller holds {@code _rx.editPharmacy} write privilege
 * @param pharmacies clinic pharmacies with non-empty names
 * @param settings JSON-serialized settings consumed by {@code /js/rx/selectPharmacy.js}
 * @since 2027-01-01
 */
public record RxSelectPharmacyViewModel(
        boolean sessionValid,
        int demographicNo,
        String chartContext,
        String surname,
        String firstName,
        boolean canEditPharmacy,
        List<PharmacyRow> pharmacies,
        Settings settings) {

    public RxSelectPharmacyViewModel {
        pharmacies = pharmacies == null ? List.of() : List.copyOf(pharmacies);
    }

    /**
     * One clinic pharmacy table row.
     *
     * @param id pharmacy database identifier
     * @param name pharmacy name
     * @param address street address
     * @param city city name
     * @param postalCode postal code
     * @param phone1 primary telephone number
     * @param fax fax number
     */
    public record PharmacyRow(
            int id,
            String name,
            String address,
            String city,
            String postalCode,
            String phone1,
            String fax) {
    }

    /**
     * Client-side endpoints and localized messages for {@code selectPharmacy.js}.
     *
     * @param basePath route prefix ({@code "/rx"} or {@code "/carlosrx"})
     * @param patientPharmaciesUrl POST endpoint listing patient preferred pharmacies
     * @param unlinkPharmacyUrl POST endpoint unlinking a pharmacy from the patient
     * @param setPreferredPharmacyUrl POST endpoint adding or reordering a preferred pharmacy
     * @param countPharmacyPatientsUrl POST endpoint counting patients linked to a pharmacy
     * @param deletePharmacyUrl POST endpoint deleting a clinic pharmacy
     * @param addPharmacyUrl iframe URL for adding a clinic pharmacy
     * @param editPharmacyBaseUrl iframe URL prefix ending in {@code ID=}
     * @param viewPharmacyBaseUrl iframe URL prefix ending in {@code ID=}
     * @param returnUrl fallback return URL into the prescribing screen
     * @param returnUsesHistoryBack whether same-module referrer uses browser Back
     * @param referrerPrefix origin-relative path prefix identifying the Rx module
     * @param incompleteMessage alert message when a write may have partially committed
     * @param refusedMessage alert message when a request was refused
     */
    public record Settings(
            String basePath,
            String patientPharmaciesUrl,
            String unlinkPharmacyUrl,
            String setPreferredPharmacyUrl,
            String countPharmacyPatientsUrl,
            String deletePharmacyUrl,
            String addPharmacyUrl,
            String editPharmacyBaseUrl,
            String viewPharmacyBaseUrl,
            String returnUrl,
            boolean returnUsesHistoryBack,
            String referrerPrefix,
            String incompleteMessage,
            String refusedMessage) {
    }
}

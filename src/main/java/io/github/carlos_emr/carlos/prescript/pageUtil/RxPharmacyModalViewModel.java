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

/**
 * Immutable view model shared by {@code ManagePharmacy2.jsp} and {@code ViewPharmacy.jsp} under
 * both {@code /rx} and {@code /carlosrx}.
 *
 * @param sessionValid whether the request has a valid authorized {@code RxSessionBean}
 * @param demographicNo authorized patient demographic number
 * @param chartContext optional originating chart program context token
 * @param hasId whether a pharmacy {@code ID} parameter was supplied
 * @param submitDisabled whether the Save button starts disabled until details finish loading
 * @param settings JSON-serialized settings consumed by {@code managePharmacy.js} and {@code viewPharmacy.js}
 * @since 2027-01-01
 */
public record RxPharmacyModalViewModel(
        boolean sessionValid,
        int demographicNo,
        String chartContext,
        boolean hasId,
        boolean submitDisabled,
        Settings settings) {

    /**
     * Client-side configuration and localized messages for pharmacy modal scripts.
     *
     * @param basePath route prefix ({@code "/rx"} or {@code "/carlosrx"})
     * @param detailsUrl endpoint loading pharmacy details
     * @param saveUrl POST endpoint saving an edited pharmacy
     * @param addUrl POST endpoint creating a new pharmacy
     * @param editing whether the modal edits an existing pharmacy rather than adding one
     * @param shouldLoadDetails whether details should be fetched on page start
     * @param requestedId requested pharmacy identifier, or empty string
     * @param incompleteMessage alert message when a write may have partially committed
     * @param refusedMessage alert message when a request was refused
     * @param faxRequiredMessage alert message when fax number is missing
     */
    public record Settings(
            String basePath,
            String detailsUrl,
            String saveUrl,
            String addUrl,
            boolean editing,
            boolean shouldLoadDetails,
            String requestedId,
            String incompleteMessage,
            String refusedMessage,
            String faxRequiredMessage) {
    }
}

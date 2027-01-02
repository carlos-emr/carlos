/*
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prevention.web;

import java.util.List;

/**
 * View model for the add/edit prevention popup form.
 */
public record AddPreventionViewModel(
        String unavailableMessageKey,
        boolean dhirWarning,
        List<String> errors,
        boolean preventionNotFound,
        boolean catalogueUncertain,
        String submissionToken,
        String prevention,
        String displayName,
        String demographicNo,
        String providerNo,
        String providerName,
        String creatorName,
        String snomedId,
        String id,
        String layoutType,
        String summary,
        String nameAge,
        String genderLabel,
        String age,
        String loggedInProviderNo,
        boolean cvc,
        String completed,
        boolean never,
        String nextDate,
        String neverReason,
        String prevDateInput,
        boolean partialDate,
        String recordedDateHint,
        String comments,
        List<ProviderOption> providers,
        boolean otherProviderSelected,
        List<TradeNameOption> tradeNames,
        String nameValue,
        String location,
        boolean otherLocationSelected,
        String location2,
        String route,
        String customRoute,
        String din,
        String dose,
        String doseUnit,
        String customDoseUnit,
        String lot,
        List<LotOption> lotNumbers,
        String expiryDate,
        String manufacture,
        String h1n1Location,
        String h1n1Location2,
        String h1n1Route,
        String h1n1Dose,
        boolean dose1,
        boolean dose2,
        String chronic,
        boolean pregnant,
        boolean remote,
        String healthcareworker,
        boolean householdcontact,
        boolean firstresponderpolice,
        boolean firstresponderfire,
        boolean swineworker,
        boolean poultryworker,
        boolean firstnations,
        String prevResultDesc,
        String result,
        String reason,
        boolean showSaveAndSubmit,
        boolean showDelete,
        ClientSettings clientSettings) {

    /** Creates immutable copies of list fields. */
    public AddPreventionViewModel {
        errors = errors == null ? List.of() : List.copyOf(errors);
        providers = providers == null ? List.of() : List.copyOf(providers);
        tradeNames = tradeNames == null ? List.of() : List.copyOf(tradeNames);
        lotNumbers = lotNumbers == null ? List.of() : List.copyOf(lotNumbers);
    }

    /**
     * Returns whether the form cannot be displayed and only the unavailable message should render.
     *
     * @return true when {@code unavailableMessageKey} is non-null
     */
    public boolean isUnavailable() {
        return unavailableMessageKey != null;
    }

    /**
     * Returns whether the CVC trade-name dropdown should be displayed.
     *
     * @return true when one or more trade names are available
     */
    public boolean isHasTradeNames() {
        return !tradeNames.isEmpty();
    }

    /**
     * Provider dropdown option.
     *
     * @param providerNo provider identifier
     * @param label      provider display name ({@code lastName firstName})
     * @param selected   whether this provider is selected
     */
    public record ProviderOption(String providerNo, String label, boolean selected) {
    }

    /**
     * CVC vaccine trade-name option.
     *
     * @param snomedConceptId SNOMED concept identifier of the brand
     * @param displayName     brand display name
     * @param selected        whether this brand is selected
     */
    public record TradeNameOption(String snomedConceptId, String displayName, boolean selected) {
    }

    /**
     * Clinic lot number dropdown option.
     *
     * @param lotNumber lot number text
     * @param selected  whether this lot number is selected
     */
    public record LotOption(String lotNumber, boolean selected) {
    }

    /**
     * Configuration serialized into a DOM data attribute for {@code addPreventionData.js}.
     *
     * @param findVaccineLotsUrl   POST endpoint for looking up lots by brand SNOMED code
     * @param isCvc                whether this form uses CVC lot handling
     * @param foundByLotNumber     whether the form opened from a lot-number or catalogue lookup
     * @param initialBrandSnomedId existing brand SNOMED code to restore on edit
     */
    public record ClientSettings(
            String findVaccineLotsUrl,
            boolean isCvc,
            boolean foundByLotNumber,
            String initialBrandSnomedId) {
    }

    /**
     * Builds a minimal view model showing only an unavailable-record message.
     *
     * @param messageKey resource bundle key explaining why the popup cannot open
     * @return AddPreventionViewModel in unavailable state
     */
    public static AddPreventionViewModel unavailable(String messageKey) {
        return new AddPreventionViewModel(
                messageKey, false, List.of(), false, false,
                "", "", "", "", "", "", "", null, null, "default", "",
                "", "", "", "", false, "0", false, "", "", "", false, "", "",
                List.of(), false, List.of(), "", "", false, "", "", "", "", "", "", "",
                "", List.of(), "", "", "", "", "", "", false, false, "", false, false,
                "", false, false, false, false, false, false, "", "pending", "",
                false, false, new ClientSettings("", false, false, ""));
    }
}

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
 * Immutable view model for {@code WEB-INF/jsp/rx/StaticScript2.jsp} and
 * {@code WEB-INF/jsp/carlosrx/StaticScript2.jsp}.
 *
 * @param demographicNo String active patient demographic identifier
 * @param patientFirstName String patient first name
 * @param patientSurname String patient surname
 * @param canWriteRx boolean true when the caller holds {@code _rx} write privilege for this patient
 * @param rows List<StaticDrugRow> historical medication rows
 * @param settings ScriptSettings configuration for the external static-script handler
 * @since 2027-01-01
 */
public record StaticScriptViewModel(
        String demographicNo,
        String patientFirstName,
        String patientSurname,
        boolean canWriteRx,
        List<StaticDrugRow> rows,
        ScriptSettings settings) {

    /**
     * Compact constructor defensively copying the row list.
     */
    public StaticScriptViewModel {
        rows = rows == null ? List.of() : List.copyOf(rows);
    }

    /**
     * One prescription entry displayed on the static-script history page.
     *
     * @param archived boolean true when archived (renders strikethrough)
     * @param providerName String prescriber name
     * @param startDate String formatted start date, or empty when hidden sentinel
     * @param endDate String formatted end date
     * @param durationUnknown boolean true when end date is uncertain
     * @param writtenDate String partial-date formatted written date, or empty when hidden sentinel
     * @param localDrugId String local drug identifier, or empty
     * @param detailsClickable boolean true when medication details open the record popup
     * @param ownerDemographicNo String owning patient demographic identifier, or empty
     * @param showOwnerLink boolean true when row belongs to a linked chart
     * @param prescriptionDetails String flattened prescription text
     * @param cdsCurrentness String imported CDS currentness status, or null
     * @param cdsNonAuthoritativeText String display label for source non-authoritative flag
     * @param cdsSubstitutionNotAllowedText String display label for source no-substitution flag
     * @param cdsIncomplete boolean true when clinical reconciliation warning applies
     * @param nonAuthoritative boolean true for non-authoritative local prescriptions
     * @param showPickup boolean true when pick-up date should render
     * @param pickupDate String formatted pick-up date
     * @param pickupTime String formatted pick-up time, or empty for midnight/absent
     * @param eTreatmentTypeKey String resource key for treatment type label, or null
     * @param showETreatmentType boolean true when treatment type label prefix should render
     * @param rxStatus String prescription status text, or null when absent
     * @param showInfoLink boolean true when the DrugRef Info link should render
     * @param genericName String generic name passed to DrugRef
     * @param regionalIdentifier String DIN / regional identifier passed to DrugRef
     * @param hasValidDin boolean true when {@code regionalIdentifier} is non-blank and not {@code null}/{@code 0}
     * @param canReprescribe boolean true when the Represcribe button should render
     * @param canAddFavorite boolean true when the Add to Favorites button should render
     * @param favoriteSuggestedName String default name suggested in the favorite prompt
     * @param showExternalSearch boolean true when the external search-to-represcribe form should render
     * @param externalSearchString String search string prefilled for external re-prescribing
     */
    public record StaticDrugRow(
            boolean archived,
            String providerName,
            String startDate,
            String endDate,
            boolean durationUnknown,
            String writtenDate,
            String localDrugId,
            boolean detailsClickable,
            String ownerDemographicNo,
            boolean showOwnerLink,
            String prescriptionDetails,
            String cdsCurrentness,
            String cdsNonAuthoritativeText,
            String cdsSubstitutionNotAllowedText,
            boolean cdsIncomplete,
            boolean nonAuthoritative,
            boolean showPickup,
            String pickupDate,
            String pickupTime,
            String eTreatmentTypeKey,
            boolean showETreatmentType,
            String rxStatus,
            boolean showInfoLink,
            String genericName,
            String regionalIdentifier,
            boolean hasValidDin,
            boolean canReprescribe,
            boolean canAddFavorite,
            String favoriteSuggestedName,
            boolean showExternalSearch,
            String externalSearchString) {
    }

    /**
     * Client-side configuration consumed by {@code js/staticScript.js}.
     *
     * @param demographicNo String patient demographic identifier
     * @param workspacePrefix String {@code /rx} or {@code /carlosrx}
     * @param drugInfoUrl String context-prefixed DrugRef info endpoint
     * @param addFavoriteUrl String context-prefixed add-favorite POST endpoint
     * @param rePrescribeUrl String context-prefixed re-prescribe-to-stash POST endpoint
     * @param redirectAfterStageUrl String context-prefixed prescribing pad URL
     * @param searchDrugUrl String context-prefixed back-to-search URL
     * @param displayRecordUrl String context-prefixed display-Rx-record base URL
     * @param msgFavoritePrompt String prompt text for favorite name
     * @param msgFavoriteNameLength String localized max-length warning
     * @param msgRequestError String localized generic failure text
     * @param msgReRxRefused String localized re-prescribe refusal text
     * @param msgDoseRangeInvalid String localized dose-range review message
     * @param msgDispensingReview String localized dispensing review message
     */
    public record ScriptSettings(
            String demographicNo,
            String workspacePrefix,
            String drugInfoUrl,
            String addFavoriteUrl,
            String rePrescribeUrl,
            String redirectAfterStageUrl,
            String searchDrugUrl,
            String displayRecordUrl,
            String msgFavoritePrompt,
            String msgFavoriteNameLength,
            String msgRequestError,
            String msgReRxRefused,
            String msgDoseRangeInvalid,
            String msgDispensingReview) {
    }
}

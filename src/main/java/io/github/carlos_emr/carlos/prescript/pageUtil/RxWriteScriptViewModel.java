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
package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.util.List;

/**
 * View model for the retired legacy directions editor {@code WEB-INF/jsp/rx/WriteScript.jsp}.
 *
 * @param demographicNo patient demographic id
 * @param patientFirstName patient first name
 * @param patientSurname patient surname
 * @param hasPendingSubmission whether any staged card has an unconfirmed submission
 * @param stashDraftCards hidden draft revision and calculation ack tokens for every staged card
 * @param randomId active card random id (empty when none)
 * @param draftRevision active card draft revision (empty when none)
 * @param custom whether using the custom drug name editor
 * @param genericName generic name
 * @param brandName brand name
 * @param customName custom drug name
 * @param compString tooltip listing monograph components (empty when none)
 * @param regionalIdentifier product DIN
 * @param atcCode ATC code
 * @param gcnSeqNo GCN sequence number
 * @param dosage dosage text
 * @param rxDate formatted start date
 * @param writtenDate formatted written date
 * @param lastRefillDate formatted last refill date
 * @param endDateRequired whether favourite course end date is required
 * @param authoredFavoriteEndDate formatted favourite end date
 * @param stagedQuantity numeric staged quantity for favourite course checks
 * @param favoriteCourse whether this card is a favourite course
 * @param favoriteDuration favourite course duration
 * @param favoriteDurationUnit favourite course duration unit
 * @param takeMin minimum dose text
 * @param takeMax maximum dose text
 * @param exactTakeMin exact minimum dose text
 * @param exactTakeMax exact maximum dose text
 * @param drugForm drug form text
 * @param unit strength unit text
 * @param administrationUnit resolved administration unit
 * @param dispensingSites dispensing site count
 * @param calendarDependent whether frequency is calendar dependent
 * @param canRedraw whether directions can safely be redrawn from fields
 * @param dispensingPlace paired dispensing site label
 * @param prn PRN checkbox state
 * @param duration duration value
 * @param durationUnit duration unit code
 * @param showBlankDurationUnit whether favourite course lacks duration unit
 * @param quantity quantity text
 * @param autoQty whether auto-quantity starts checked
 * @param unitName dispensing unit text
 * @param sugQtyMin initial suggested minimum quantity
 * @param sugQtyMax initial suggested maximum quantity
 * @param quantityNotice initial quantity preview notice
 * @param recordedRepeat recorded repeat count (empty when null)
 * @param nosubs no-substitutions checkbox state
 * @param longTerm long-term flag string ({@code "true"}, {@code "false"}, or {@code ""})
 * @param pastMed past-med flag string
 * @param patientCompliance patient compliance flag string
 * @param dispenseInternal dispense internal flag string
 * @param shortTerm short-term flag string
 * @param customInstr custom instructions checkbox state
 * @param special directions text
 * @param outsideProviderName outside provider name
 * @param outsideProviderOhip outside provider OHIP number
 * @param showOdbLink whether {@code SHOW_ODB_LINK=yes}
 * @param odbPopupUrl legacy ODB formulary search URL
 * @param billRegionOntario whether {@code billregion=ON}
 * @param ontarioLookupUrl Ontario formulary search URL
 * @param limitedUseCodes Ontario limited use codes for the DIN
 * @param frequencyCodes frequency select options
 * @param specialInstructions preset special instruction options
 * @param allergyWarnings matched allergy warning banners
 * @param allergyCheckFailed whether allergy check failed
 * @param uncheckedAllergies allergies that could not be checked
 * @param stashRows staged cards listed in section 5
 * @param configJson JSON runtime configuration read by {@code js/rx/writeScript.js}
 * @since 2027-01-01
 */
public record RxWriteScriptViewModel(
        int demographicNo,
        String patientFirstName,
        String patientSurname,
        boolean hasPendingSubmission,
        List<DraftToken> stashDraftCards,
        String randomId,
        String draftRevision,
        boolean custom,
        String genericName,
        String brandName,
        String customName,
        String compString,
        String regionalIdentifier,
        String atcCode,
        String gcnSeqNo,
        String dosage,
        String rxDate,
        String writtenDate,
        String lastRefillDate,
        boolean endDateRequired,
        String authoredFavoriteEndDate,
        String stagedQuantity,
        boolean favoriteCourse,
        String favoriteDuration,
        String favoriteDurationUnit,
        String takeMin,
        String takeMax,
        String exactTakeMin,
        String exactTakeMax,
        String drugForm,
        String unit,
        String administrationUnit,
        String dispensingSites,
        String calendarDependent,
        String canRedraw,
        String dispensingPlace,
        boolean prn,
        String duration,
        String durationUnit,
        boolean showBlankDurationUnit,
        String quantity,
        boolean autoQty,
        String unitName,
        String sugQtyMin,
        String sugQtyMax,
        String quantityNotice,
        String recordedRepeat,
        boolean nosubs,
        String longTerm,
        String pastMed,
        String patientCompliance,
        String dispenseInternal,
        String shortTerm,
        boolean customInstr,
        String special,
        String outsideProviderName,
        String outsideProviderOhip,
        boolean showOdbLink,
        String odbPopupUrl,
        boolean billRegionOntario,
        String ontarioLookupUrl,
        List<LuCodeRow> limitedUseCodes,
        List<FrequencyOption> frequencyCodes,
        List<String> specialInstructions,
        List<AllergyWarning> allergyWarnings,
        boolean allergyCheckFailed,
        List<String> uncheckedAllergies,
        List<StashRow> stashRows,
        String configJson) {

    public record DraftToken(long randomId, String draftRevision, long calculationSequence) {
    }

    public record LuCodeRow(String useId, String text) {
    }

    public record FrequencyOption(String freqCode, String dailyMin, String dailyMax) {
    }

    public record AllergyWarning(String description, String reaction, String severity, String severityColor,
            String onset) {
    }

    public record StashRow(long randomId, String draftRevision, boolean selected, String rxDisplay,
            boolean customNote, String prescribingName, String genericName, String regionalIdentifier,
            String drugInfoUrl) {
    }
}

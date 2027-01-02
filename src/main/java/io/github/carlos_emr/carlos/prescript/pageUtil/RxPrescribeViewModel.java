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
 * View model for the {@code rx/prescribe.jsp} and {@code carlosrx/prescribe.jsp} card fragments.
 *
 * @param carlosRx {@code true} for {@code /carlosrx/prescribe.jsp}, {@code false} for {@code /rx/prescribe.jsp}
 * @param cards staged prescription cards rendered in order
 * @param stageErrorKey optional resource bundle key describing a staging refusal
 * @param autocompleteInstructions whether instruction history autocomplete is enabled
 * @param instructionsSuggestUrl endpoint for instruction autocomplete suggestions
 * @since 2027-01-01
 */
public record RxPrescribeViewModel(
        boolean carlosRx,
        List<CardView> cards,
        String stageErrorKey,
        boolean autocompleteInstructions,
        String instructionsSuggestUrl) {

    /**
     * One staged medication card rendered inside {@code #rxText}.
     *
     * @param rowId numeric stash key
     * @param drugReferenceId source drug id for renewals (0 for a new drug or replaced correction card)
     * @param unchangedIssuedRenewal whether this card is an unchanged issued renewal
     * @param calculationSequence server calculation acknowledgement sequence
     * @param restoredPolicy restored policy warning text
     * @param atcTitle tooltip string {@code "ATC: ..."} or empty
     * @param atcCode raw ATC code
     * @param regionalIdentifier product DIN
     * @param draftRevision optimistic draft version token
     * @param customDrug whether the custom name editor is used
     * @param customNote whether this card is a custom note
     * @param drugName raw stored drug name
     * @param genericName raw generic ingredient name (empty when blank or literal {@code "null"})
     * @param instructions editable directions preserving line breaks
     * @param instructionRows textarea row count (1..4)
     * @param specialInstruction special instructions text (empty when absent)
     * @param specInstPresent whether special instructions should start expanded
     * @param quantityText dispense quantity display text
     * @param priceQuantity quantity value used by the price estimator
     * @param quantityNotice calculation notice shown initially
     * @param policyNotice policy notice stored on the card
     * @param repeats repeats string
     * @param method method text
     * @param route route text
     * @param frequency frequency code
     * @param takeMin minimum dose text
     * @param takeMax maximum dose text
     * @param duration duration value
     * @param durationUnit duration unit code
     * @param prn whether PRN is enabled
     * @param longTerm {@code Boolean} long-term flag ({@code null} when unset)
     * @param shortTerm whether short-term flag is checked
     * @param pastMed {@code Boolean} past-med flag ({@code null} when unknown)
     * @param patientCompliance {@code Boolean} compliance flag ({@code null} when unset)
     * @param nonAuthoritative whether non-authoritative is checked
     * @param nosubs whether no-substitutions is checked
     * @param startDate formatted start date (partial date aware in CARLOS Rx)
     * @param startDateUnknown whether start date is unknown
     * @param lastRefillDate formatted last refill date
     * @param writtenDate formatted written date (partial date aware in CARLOS Rx)
     * @param protocol protocol reference
     * @param pickupDate formatted pickup date
     * @param pickupTime formatted pickup time
     * @param comment card comment
     * @param treatmentType eTreatmentType code
     * @param rxStatus rxStatus code
     * @param drugForm selected drug form
     * @param drugFormOptions selectable form options when multiple comma-separated forms exist
     * @param outsideProvider whether outside provider section starts visible and checked
     * @param outsideProviderName outside provider name
     * @param outsideProviderOhip outside provider OHIP number
     * @param refillDuration refill duration value
     * @param refillQuantity refill quantity value
     * @param dispenseInterval dispense interval text
     * @param pendingSubmissionPresent whether an unconfirmed submission banner should show
     * @param favoriteCourse whether this card came from a favourite course
     * @param favoriteEndDateRequired whether the favourite end date input starts visible
     * @param favoriteEndDate formatted favourite end date
     * @param renalDosingEnabled whether renal dosing lookup runs for this card
     * @param ontarioLucEnabled whether Ontario LU lookup runs for this card
     * @param initJson JSON initialization payload read by {@code js/rx/prescribeCards.js}
     */
    public record CardView(
            String rowId,
            int drugReferenceId,
            boolean unchangedIssuedRenewal,
            long calculationSequence,
            String restoredPolicy,
            String atcTitle,
            String atcCode,
            String regionalIdentifier,
            String draftRevision,
            boolean customDrug,
            boolean customNote,
            String drugName,
            String genericName,
            String instructions,
            int instructionRows,
            String specialInstruction,
            boolean specInstPresent,
            String quantityText,
            String priceQuantity,
            String quantityNotice,
            String policyNotice,
            String repeats,
            String method,
            String route,
            String frequency,
            String takeMin,
            String takeMax,
            String duration,
            String durationUnit,
            boolean prn,
            Boolean longTerm,
            boolean shortTerm,
            Boolean pastMed,
            Boolean patientCompliance,
            boolean nonAuthoritative,
            boolean nosubs,
            String startDate,
            boolean startDateUnknown,
            String lastRefillDate,
            String writtenDate,
            String protocol,
            String pickupDate,
            String pickupTime,
            String comment,
            String treatmentType,
            String rxStatus,
            String drugForm,
            List<String> drugFormOptions,
            boolean outsideProvider,
            String outsideProviderName,
            String outsideProviderOhip,
            int refillDuration,
            int refillQuantity,
            String dispenseInterval,
            boolean pendingSubmissionPresent,
            boolean favoriteCourse,
            boolean favoriteEndDateRequired,
            String favoriteEndDate,
            boolean renalDosingEnabled,
            boolean ontarioLucEnabled,
            String initJson) {
    }
}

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

import java.util.Date;
import java.util.List;

/**
 * Immutable view model for {@code WEB-INF/jsp/rx/ListDrugs.jsp} and
 * {@code WEB-INF/jsp/carlosrx/ListDrugs.jsp}, covering both the medication profile table and the
 * CARLOS Rx reprint-history fragment.
 *
 * @param historyMode boolean true when rendering the reprint history fragment
 * @param reprintGroups List<ReprintGroup> grouped prescriptions when {@code historyMode} is true
 * @param demographicNo String active patient demographic identifier
 * @param heading String raw section heading parameter, or null
 * @param headingKey String resource bundle key for a known CARLOS Rx section heading, or null
 * @param canWriteRx boolean true when the caller has {@code _rx} write privilege for the patient
 * @param canUpdateRx boolean true when the caller has {@code _rx} update privilege for the patient
 * @param showDeleteColumn boolean true when delete controls should be displayed
 * @param profileEmpty boolean true when the profile has no medication rows
 * @param rows List<DrugRow> ordered medication rows to render
 * @param settings ScriptSettings configuration for the external list script
 * @since 2027-01-01
 */
public record MedicationListViewModel(
        boolean historyMode,
        List<ReprintGroup> reprintGroups,
        String demographicNo,
        String heading,
        String headingKey,
        boolean canWriteRx,
        boolean canUpdateRx,
        boolean showDeleteColumn,
        boolean profileEmpty,
        List<DrugRow> rows,
        ScriptSettings settings) {

    /**
     * Compact constructor defensively copying nested lists.
     */
    public MedicationListViewModel {
        reprintGroups = reprintGroups == null ? List.of() : List.copyOf(reprintGroups);
        rows = rows == null ? List.of() : List.copyOf(rows);
    }

    /**
     * One grouped script entry in the CARLOS Rx reprint history.
     *
     * @param scriptEnteredDate Date script entry date, or null when unrecorded
     * @param scriptNo String script identifier
     * @param numPrints int recorded print count
     * @param localScript boolean true when the script belongs to the active chart
     * @param items List<ReprintItem> individual medication lines in the script
     */
    public record ReprintGroup(
            Date scriptEnteredDate,
            String scriptNo,
            int numPrints,
            boolean localScript,
            List<ReprintItem> items) {

        /**
         * Compact constructor defensively copying the item list.
         */
        public ReprintGroup {
            items = items == null ? List.of() : List.copyOf(items);
        }
    }

    /**
     * One medication line inside a {@link ReprintGroup}.
     *
     * @param scriptNo String script identifier
     * @param displayText String plain-text medication description
     * @param localScript boolean true when the script belongs to the active chart
     */
    public record ReprintItem(String scriptNo, String displayText, boolean localScript) {
    }

    /**
     * One medication row in the profile table.
     *
     * @param drugId int prescription drug identifier
     * @param ownerDemographicNo String owning patient demographic identifier
     * @param localRow boolean true when owned by the currently open chart
     * @param linkedToStaticScript boolean true when date and outline cells link to {@code ViewStaticScript2}
     * @param canWriteRow boolean true when write controls are enabled on this row
     * @param canUpdateRow boolean true when update controls are enabled on this row
     * @param canRetireRow boolean true when delete/discontinue controls are enabled on this row
     * @param archived boolean true when archived
     * @param discontinued boolean true when discontinued
     * @param archivedReason String discontinuation or archival reason text
     * @param longTerm boolean true when flagged long term
     * @param hideFromCpp boolean true when hidden from the CPP
     * @param rowVersion String optimistic-locking row version, or empty string
     * @param imported boolean true when originating from a CDS import
     * @param statusKey String key consumed by {@code rx-medication-status.jspf}
     * @param styleClasses String CSS classes matching the legacy status coloring rules
     * @param createDate String formatted creation date
     * @param startDateUnknown boolean true when start date is unknown
     * @param startDate String formatted start date (respecting partial precision)
     * @param showExpiry boolean true when days-to-expiry should be shown
     * @param daysToExpire long remaining days until expiry
     * @param switchId String unique DOM id for the LT toggle input/label pair
     * @param regionalIdentifier String DIN / regional identifier
     * @param customName String custom drug name
     * @param brandName String brand name
     * @param atc String ATC code
     * @param comment String raw prescription comment tooltip, or null
     * @param hasComment boolean true when {@code comment} is non-blank
     * @param fullOutline String flattened prescription text
     * @param headline String bold first segment for CARLOS Rx
     * @param instructions String remaining instruction segment for CARLOS Rx
     * @param reRxDisabled boolean true when the ReRx checkbox must be disabled
     * @param reRxChecked boolean true when the ReRx checkbox should be pre-checked
     * @param reasonTitle String plain-text tooltip of associated drug reasons
     * @param reasonText String visible reason label or abbreviated text
     * @param hasReasons boolean true when at least one active drug reason exists
     * @param pastMedState String one of {@code unknown}, {@code yes}, or {@code no}
     * @param hasOutsideProviderName boolean true when an outside provider name is non-blank
     * @param outsideProvider boolean true when prescribed by an outside provider
     * @param outsideProviderName String outside provider display name
     * @param moveDownNeighborId Integer neighbor drug id for move-down arrow, or null
     * @param moveUpNeighborId Integer neighbor drug id for move-up arrow, or null
     */
    public record DrugRow(
            int drugId,
            String ownerDemographicNo,
            boolean localRow,
            boolean linkedToStaticScript,
            boolean canWriteRow,
            boolean canUpdateRow,
            boolean canRetireRow,
            boolean archived,
            boolean discontinued,
            String archivedReason,
            boolean longTerm,
            boolean hideFromCpp,
            String rowVersion,
            boolean imported,
            String statusKey,
            String styleClasses,
            String createDate,
            boolean startDateUnknown,
            String startDate,
            boolean showExpiry,
            long daysToExpire,
            String switchId,
            String regionalIdentifier,
            String customName,
            String brandName,
            String atc,
            String comment,
            boolean hasComment,
            String fullOutline,
            String headline,
            String instructions,
            boolean reRxDisabled,
            boolean reRxChecked,
            String reasonTitle,
            String reasonText,
            boolean hasReasons,
            String pastMedState,
            boolean hasOutsideProviderName,
            boolean outsideProvider,
            String outsideProviderName,
            Integer moveDownNeighborId,
            Integer moveUpNeighborId) {
    }

    /**
     * Client-side configuration consumed by the external medication-list script.
     *
     * @param hideCppUrl String context-prefixed Hide-from-CPP POST URL
     * @param failureMessage String localized Hide-from-CPP save failure message
     * @param stagedMessage String localized staged-renewal conflict message (CARLOS Rx)
     */
    public record ScriptSettings(String hideCppUrl, String failureMessage, String stagedMessage) {
    }
}

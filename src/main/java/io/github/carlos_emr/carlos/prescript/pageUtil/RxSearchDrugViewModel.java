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

import java.util.Date;
import java.util.List;

/**
 * View model for {@code WEB-INF/jsp/rx/SearchDrug3.jsp} and {@code WEB-INF/jsp/carlosrx/SearchDrug.jsp}.
 *
 * @param carlosRx {@code true} for CARLOS Rx workspace, {@code false} for classic Rx workspace
 * @param demographicNo active authorised patient demographic id
 * @param patientSurname patient surname for page title and modal header
 * @param patientFirstName patient first name for modal header
 * @param chartContext chart program context token (empty when unset)
 * @param hasRxWriteAccess whether caller may write prescriptions for this patient
 * @param hasRxUpdateAccess whether caller may update prescriptions for this patient
 * @param hasRxPrintAccess whether caller holds {@code _rx} print/execute ({@code x}) right
 * @param showOntarioMdLink whether {@code ONTARIO_MD_INCOMINGREQUESTOR} property is set
 * @param showCurrent profile view flag
 * @param showAll profile view flag
 * @param active profile view flag
 * @param inactive profile view flag
 * @param longTermAcute profile view flag
 * @param longTermAcuteInactiveExternal profile view flag
 * @param hideProfileLegend whether {@code rx.profile_legend.hide=true}
 * @param hideDeleteDrug whether {@code rx.delete_drug.hide=true}
 * @param hasPharmacies whether patient pharmacy popup container should be rendered
 * @param showAllParam whether request parameter {@code show=all} was supplied
 * @param rxEnhanceClose whether {@code rx_enhance=true} and parameter {@code ID} is present
 * @param flashMessagesHtml HTML flash messages popped from session via {@code WebUtils.popErrorAndInfoMessagesAsHtml}
 * @param reprintGroups grouped historical prescriptions for the classic Rx reprint drawer
 * @param otherMedNotes non-locked, non-archived OMeds notes
 * @param configJson JSON runtime configuration read by {@code searchDrug.js}
 * @since 2027-01-01
 */
public record RxSearchDrugViewModel(
        boolean carlosRx,
        int demographicNo,
        String patientSurname,
        String patientFirstName,
        String chartContext,
        boolean hasRxWriteAccess,
        boolean hasRxUpdateAccess,
        boolean hasRxPrintAccess,
        boolean showOntarioMdLink,
        boolean showCurrent,
        boolean showAll,
        boolean active,
        boolean inactive,
        boolean longTermAcute,
        boolean longTermAcuteInactiveExternal,
        boolean hideProfileLegend,
        boolean hideDeleteDrug,
        boolean hasPharmacies,
        boolean showAllParam,
        boolean rxEnhanceClose,
        String flashMessagesHtml,
        List<ReprintGroup> reprintGroups,
        List<OtherMedNote> otherMedNotes,
        String configJson) {

    /**
     * One grouped prescription script in the classic Rx reprint drawer.
     *
     * @param scriptNo script number
     * @param enteredDate script entered date (read by {@code rx-script-entered-date.jspf})
     * @param numPrints print count
     * @param items medication display strings in this script
     */
    public record ReprintGroup(String scriptNo, Date enteredDate, int numPrints, List<String> items) {
    }

    /**
     * One non-locked, non-archived OMeds note row.
     *
     * @param dateFormatted {@code yyyy-MM-dd} creation date
     * @param noteText note text content
     */
    public record OtherMedNote(String dateFormatted, String noteText) {
    }
}

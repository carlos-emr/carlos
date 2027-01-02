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
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.web;

import java.util.List;

/**
 * Immutable page model for {@code WEB-INF/jsp/{rx,carlosrx}/ShowAllergies2.jsp} and
 * {@code WEB-INF/jsp/carlosrx/allergyRecords.jspf}.
 *
 * @param demoNo String patient demographic number
 * @param patientDemographicNo int owning patient demographic number
 * @param surname String patient surname
 * @param firstName String patient first name
 * @param sex String patient sex
 * @param age String patient age display text
 * @param view String active filter tab ({@code Active}, {@code Inactive}, or {@code All})
 * @param tabs List of navigation filter tabs
 * @param canAddAllergy boolean {@code true} when caller may add allergies in CARLOS Rx
 * @param canChangeAllergyStatus boolean {@code true} when caller may inactivate, reactivate, or modify rows
 * @param canRecordNkda boolean {@code true} when an NKDA declaration can currently be recorded
 * @param nkdaId int active NKDA record id, or 0 when absent/multiple
 * @param hasDrugAllergy boolean {@code true} when an active drug allergy exists
 * @param identifiersUnresolved boolean {@code true} when a saved brand allergen lacks resolved identifiers
 * @param chartContext String opaque chart/program context token
 * @param errorMessages List of flashed error messages popped from session
 * @param infoMessages List of flashed info messages popped from session
 * @param entries List of allergy records visible under the current view filter
 * @param settings Settings JSON configuration passed to {@code showAllergies.js}
 * @since 2027-01-01
 */
public record RxAllergyListViewModel(
        String demoNo,
        int patientDemographicNo,
        String surname,
        String firstName,
        String sex,
        String age,
        String view,
        List<Tab> tabs,
        boolean canAddAllergy,
        boolean canChangeAllergyStatus,
        boolean canRecordNkda,
        int nkdaId,
        boolean hasDrugAllergy,
        boolean identifiersUnresolved,
        String chartContext,
        List<String> errorMessages,
        List<String> infoMessages,
        List<AllergyEntry> entries,
        Settings settings) {

    public RxAllergyListViewModel {
        tabs = List.copyOf(tabs);
        errorMessages = List.copyOf(errorMessages);
        infoMessages = List.copyOf(infoMessages);
        entries = List.copyOf(entries);
    }

    /**
     * Filter tab metadata for the allergy list.
     *
     * @param name String tab identifier ({@code Active}, {@code Inactive}, or {@code All})
     * @param count int number of matching records
     * @param current boolean {@code true} when this tab is active
     */
    public record Tab(String name, int count, boolean current) {
    }

    /**
     * Client-side configuration consumed by {@code js/rx/showAllergies.js}.
     *
     * @param contextPath String servlet context path
     * @param addReactionUrl String endpoint for opening the reaction form
     * @param penicillinAllergen String canonical penicillin allergen label
     * @param penicillinAtc String ATC class code for penicillins
     * @param sulfaAllergen String canonical sulfonamide allergen label
     * @param sulfaAtc String ATC class code for sulfonamides
     * @param nkdaParam String query parameter fragment for NKDA label
     * @param collapserImgUrl String URL for the expanded section icon
     * @param expanderImgUrl String URL for the collapsed section icon
     * @param checkNkda boolean {@code true} when client pre-check enforces NKDA guard (classic Rx view)
     * @param scrollToDialogue boolean {@code true} when opening the reaction form scrolls it into view
     * @param disableStatusWhenEditing boolean {@code true} when status buttons disable while the reaction form is open
     */
    public record Settings(
            String contextPath,
            String addReactionUrl,
            String penicillinAllergen,
            String penicillinAtc,
            String sulfaAllergen,
            String sulfaAtc,
            String nkdaParam,
            String collapserImgUrl,
            String expanderImgUrl,
            boolean checkNkda,
            boolean scrollToDialogue,
            boolean disableStatusWhenEditing) {
    }

    /**
     * Display representation of one allergy row or card.
     *
     * @param allergyId int allergy primary key
     * @param ownerDemographicNo int demographic number that owns this record
     * @param ownRecord boolean {@code true} when owned by the currently open patient
     * @param archived boolean {@code true} when inactive/archived
     * @param statusLabel String {@code Active} or {@code Inactive}
     * @param actionLabel String {@code Inactivate} or {@code Reactivate}
     * @param statusUrl String POST endpoint for changing active status
     * @param statusParams String url-encoded status request parameters
     * @param modifyParams String url-encoded modify request parameters
     * @param typeMissing boolean {@code true} when the stored type code is null
     * @param canReactivate boolean {@code true} when an archived row can be reactivated without conflict
     * @param description String allergen description
     * @param din String DIN value for tooltip display
     * @param showDinTitle boolean {@code true} when a DIN tooltip should be rendered
     * @param entryDate String formatted entry date (partial-date aware)
     * @param startDate String formatted start date (partial-date aware)
     * @param lastUpdateDate String locale-formatted last update date
     * @param typeDescription String allergy type description
     * @param nonDrugNotSet boolean {@code true} when custom allergy lacks a non-drug indicator
     * @param nonDrugTrue boolean {@code true} when marked as non-drug
     * @param nonDrugLabel String human-readable non-drug label
     * @param severityDescription String severity label
     * @param severityClass String CSS class for the severity cell
     * @param articleClass String CSS class for the CARLOS Rx card article
     * @param rowClass String CSS class for the classic Rx table row
     * @param severeActive boolean {@code true} when active and severe
     * @param onsetDescription String reaction onset label
     * @param reaction String reaction description text
     * @param lifeStageDescription String life stage label
     * @param ageOfOnset String age of onset text
     */
    public record AllergyEntry(
            int allergyId,
            int ownerDemographicNo,
            boolean ownRecord,
            boolean archived,
            String statusLabel,
            String actionLabel,
            String statusUrl,
            String statusParams,
            String modifyParams,
            boolean typeMissing,
            boolean canReactivate,
            String description,
            String din,
            boolean showDinTitle,
            String entryDate,
            String startDate,
            String lastUpdateDate,
            String typeDescription,
            boolean nonDrugNotSet,
            boolean nonDrugTrue,
            String nonDrugLabel,
            String severityDescription,
            String severityClass,
            String articleClass,
            String rowClass,
            boolean severeActive,
            String onsetDescription,
            String reaction,
            String lifeStageDescription,
            String ageOfOnset) {
    }
}

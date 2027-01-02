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
 * Immutable page model for {@code WEB-INF/jsp/{rx,carlosrx}/AddReaction2.jsp}.
 *
 * @param demoNo String patient demographic number
 * @param chartContext String opaque chart/program context token
 * @param breadcrumbListUrl String URL back to the allergy list
 * @param searchDrugUrl String URL back to the drug search page
 * @param formActionUrl String POST endpoint for saving the allergy
 * @param name String allergen name
 * @param drugrefId String DrugRef identifier
 * @param typeCode String allergy type code
 * @param allergyToArchive String id of the existing allergy being amended, or empty
 * @param atc String ATC class code when applicable, or {@code null}
 * @param editing boolean {@code true} when amending an existing record
 * @param nkda boolean {@code true} when recording or editing NKDA
 * @param sidebarComplete boolean {@code true} when linked chart allergies could all be reviewed
 * @param localNkdaId int active NKDA record id on this chart
 * @param localNkdaCount int count of active NKDA records on this chart
 * @param nkdaConflict boolean {@code true} when recording NKDA conflicts with active records
 * @param linkedNkdaOwnerIds List of linked chart demographic numbers holding NKDA entries
 * @param saveToken String unique single-save retry token
 * @param reaction String reaction description text
 * @param startDate String formatted start date
 * @param ageOfOnset String age of onset text
 * @param lifeStage String life stage code
 * @param selectedSeverity String selected severity code
 * @param selectedOnset String selected onset code
 * @param showNonDrugSelect boolean {@code true} when the non-drug indicator dropdown is shown
 * @param keepUnknownNonDrugOption boolean {@code true} when amending an unclassified custom/ATC entry
 * @param nonDrugSelection String selected non-drug option value ({@code on}, {@code off}, or empty)
 * @param hiddenNonDrugOn boolean {@code true} when a coded non-drug flag must be preserved as a hidden field
 * @param submitLabel String submit button text
 * @since 2027-01-01
 */
public record RxAddReactionViewModel(
        String demoNo,
        String chartContext,
        String breadcrumbListUrl,
        String searchDrugUrl,
        String formActionUrl,
        String name,
        String drugrefId,
        int typeCode,
        String allergyToArchive,
        String atc,
        boolean editing,
        boolean nkda,
        boolean sidebarComplete,
        int localNkdaId,
        int localNkdaCount,
        boolean nkdaConflict,
        List<Integer> linkedNkdaOwnerIds,
        String saveToken,
        String reaction,
        String startDate,
        String ageOfOnset,
        String lifeStage,
        String selectedSeverity,
        String selectedOnset,
        boolean showNonDrugSelect,
        boolean keepUnknownNonDrugOption,
        String nonDrugSelection,
        boolean hiddenNonDrugOn,
        String submitLabel) {

    public RxAddReactionViewModel {
        linkedNkdaOwnerIds = List.copyOf(linkedNkdaOwnerIds);
    }
}

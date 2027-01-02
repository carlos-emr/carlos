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
 * Immutable page model for {@code WEB-INF/jsp/{rx,carlosrx}/ChooseAllergy2.jsp}.
 *
 * @param demoNo String patient demographic number
 * @param chartContext String opaque chart/program context token
 * @param searchUnavailable boolean {@code true} when DrugRef search failed or returned {@code null}
 * @param emptyResults boolean {@code true} when search succeeded with zero matches
 * @param classesIncomplete boolean {@code true} when drug class links could not be fetched for all brands
 * @param flatResults boolean {@code true} when clinic displays flat alphabetical results
 * @param nkdaDisabled boolean {@code true} when the NKDA shortcut should be disabled
 * @param flatChoices List of flat allergen choices
 * @param categoryGroups List of categorized allergen groups
 * @param backUrl String URL back to the allergy list
 * @param addReactionUrl String POST endpoint for opening the reaction form
 * @param searchUrl String POST endpoint for searching allergens
 * @param settings Settings JSON configuration consumed by {@code chooseAllergy.js}
 * @since 2027-01-01
 */
public record RxAllergySearchViewModel(
        String demoNo,
        String chartContext,
        boolean searchUnavailable,
        boolean emptyResults,
        boolean classesIncomplete,
        boolean flatResults,
        boolean nkdaDisabled,
        List<AllergyChoice> flatChoices,
        List<CategoryGroup> categoryGroups,
        String backUrl,
        String addReactionUrl,
        String searchUrl,
        Settings settings) {

    public RxAllergySearchViewModel {
        flatChoices = List.copyOf(flatChoices);
        categoryGroups = List.copyOf(categoryGroups);
    }

    /**
     * Client-side configuration consumed by {@code js/rx/chooseAllergy.js}.
     *
     * @param addReactionUrl String POST endpoint for opening the reaction form
     * @param backUrl String URL back to the allergy list
     * @param penicillinAllergen String canonical penicillin allergen label
     * @param penicillinAtc String ATC class code for penicillins
     * @param sulfaAllergen String canonical sulfonamide allergen label
     * @param sulfaAtc String ATC class code for sulfonamides
     * @param nkdaLabel String label posted for the NKDA shortcut
     * @param collapserImgUrl String URL for the expanded section icon
     * @param expanderImgUrl String URL for the collapsed section icon
     */
    public record Settings(
            String addReactionUrl,
            String backUrl,
            String penicillinAllergen,
            String penicillinAtc,
            String sulfaAllergen,
            String sulfaAtc,
            String nkdaLabel,
            String collapserImgUrl,
            String expanderImgUrl) {
    }

    /**
     * One selectable allergen entry and its associated drug classes.
     *
     * @param drugrefId String DrugRef identifier
     * @param typeCode String allergy type code
     * @param description String display name
     * @param drugClasses List of related AHFS drug class links
     */
    public record AllergyChoice(
            String drugrefId,
            String typeCode,
            String description,
            List<DrugClassChoice> drugClasses) {

        public AllergyChoice {
            drugClasses = List.copyOf(drugClasses);
        }
    }

    /**
     * One related drug class shortcut attached to a brand allergen.
     *
     * @param id String DrugRef class identifier
     * @param name String class display name
     */
    public record DrugClassChoice(String id, String name) {
    }

    /**
     * One collapsible category section for grouped allergen search results.
     *
     * @param typeCode String DrugRef category code
     * @param label String display heading
     * @param expanded boolean {@code true} when initial icon is the collapser
     * @param contentVisible boolean {@code true} when initial section body is visible
     * @param entries List of allergen choices in this category
     */
    public record CategoryGroup(
            String typeCode,
            String label,
            boolean expanded,
            boolean contentVisible,
            List<AllergyChoice> entries) {

        public CategoryGroup {
            entries = List.copyOf(entries);
        }
    }
}

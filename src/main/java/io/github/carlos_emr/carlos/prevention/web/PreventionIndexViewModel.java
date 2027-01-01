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
 * View model for the patient prevention index page.
 */
public record PreventionIndexViewModel(
        String demographicNo,
        String nameAge,
        List<String> errorMessages,
        List<String> infoMessages,
        List<SidebarItem> screenings,
        List<SidebarItem> immunizations,
        List<SidebarItem> others,
        boolean showOldImmunizations,
        String oldImmunizationsUrl,
        boolean printError,
        boolean printUnreadable,
        boolean showSsoWarning,
        boolean showIspaWarning,
        boolean showNonIspaWarning,
        boolean hasRecommendations,
        List<String> warnings,
        List<String> reminders,
        boolean dsProblems,
        boolean useCvcLookup,
        List<LegendItem> legend,
        boolean preventionsUnreadable,
        boolean classicView,
        List<PreventionSection> sections,
        List<PreventionSection> hiddenSections,
        List<ClassicSet> classicSets,
        ClientSettings clientSettings) {

    /** Creates immutable copies of all list fields. */
    public PreventionIndexViewModel {
        errorMessages = errorMessages == null ? List.of() : List.copyOf(errorMessages);
        infoMessages = infoMessages == null ? List.of() : List.copyOf(infoMessages);
        screenings = screenings == null ? List.of() : List.copyOf(screenings);
        immunizations = immunizations == null ? List.of() : List.copyOf(immunizations);
        others = others == null ? List.of() : List.copyOf(others);
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
        reminders = reminders == null ? List.of() : List.copyOf(reminders);
        legend = legend == null ? List.of() : List.copyOf(legend);
        sections = sections == null ? List.of() : List.copyOf(sections);
        hiddenSections = hiddenSections == null ? List.of() : List.copyOf(hiddenSections);
        classicSets = classicSets == null ? List.of() : List.copyOf(classicSets);
    }

    /** One sidebar quick-add link. */
    public record SidebarItem(
            String url,
            String windowName,
            String desc,
            String label,
            boolean ispa) {
    }

    /** One entry in the colour legend. */
    public record LegendItem(String colorClass, String label, String symbol) {
    }

    /** One prevention section row in either the default or classic view. */
    public record PreventionSection(
            String prevName,
            boolean catalogueUncertain,
            boolean hasRecords,
            String addUrl,
            String windowName,
            String desc,
            String displayName,
            boolean ispa,
            boolean offered,
            List<PreventionRecord> records) {

        /** Creates an immutable copy of the section's records. */
        public PreventionSection {
            records = records == null ? List.of() : List.copyOf(records);
        }
    }

    /** One recorded prevention item displayed inside a section. */
    public record PreventionRecord(
            String editUrl,
            String statusClass,
            boolean showOtherVaccineName,
            String vaccineName,
            String age,
            String result,
            boolean abnormalResult,
            String date,
            boolean showComments,
            String comments,
            boolean hasCommentsFootnote,
            String dhirStatus,
            boolean showNotSubmitted,
            String tooltipHeader,
            String tooltipBody) {
    }

    /** One collapsible set in the classic prevention view. */
    public record ClassicSet(
            String domId,
            String title,
            boolean catalogueReview,
            String effective,
            boolean hidden,
            List<PreventionSection> sections) {

        /** Creates an immutable copy of the set's sections. */
        public ClassicSet {
            sections = sections == null ? List.of() : List.copyOf(sections);
        }
    }

    /** Settings serialized to {@code js/prevention/index.js}. */
    public record ClientSettings(
            String demographicNo,
            String updatePreferenceUrl,
            String findVaccinesUrl,
            String customBrandsUrl,
            String bundledBrandsUrl,
            String addPreventionUrl,
            String disableWarningConfirm,
            String selectOneToPrintMessage,
            String printButtonLabel,
            String printImmunizationsOnlyLabel) {
    }
}

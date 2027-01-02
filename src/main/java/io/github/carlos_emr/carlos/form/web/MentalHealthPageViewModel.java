/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 */
package io.github.carlos_emr.carlos.form.web;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable view model for the Mental Health referral, assessment, outcome, print, and access-denied pages.
 *
 * @param link            JSP filename posted in {@code form_link}
 * @param demographicNo   patient demographic identifier
 * @param formId          saved form revision identifier, or {@code 0} for a new form
 * @param provNo          authenticated provider number used in sibling page links (preserving leading zeros)
 * @param providerNoParam {@code provNo} request parameter value posted in {@code provider_no}
 * @param lastVisited     page identifier posted in {@code c_lastVisited} ({@code referral}, {@code assessment}, or {@code outcome})
 * @param values          form field values keyed by column or parameter name
 * @param options         catalogue option lists keyed by input group prefix (e.g., {@code r_rps})
 * @param selectedLabels  resolved catalogue labels for print views keyed by field name (e.g., {@code r_rps1})
 * @param settings        localized client script configuration serialized into {@code data-settings}
 * @since 2027-01-01
 */
public record MentalHealthPageViewModel(
        String link,
        int demographicNo,
        int formId,
        String provNo,
        String providerNoParam,
        String lastVisited,
        Map<String, String> values,
        Map<String, List<OptionItem>> options,
        Map<String, String> selectedLabels,
        Settings settings) {

    public MentalHealthPageViewModel {
        values = values == null ? Map.of() : Map.copyOf(values);
        selectedLabels = selectedLabels == null ? Map.of() : Map.copyOf(selectedLabels);
        if (options == null || options.isEmpty()) {
            options = Map.of();
        } else {
            Map<String, List<OptionItem>> copy = new LinkedHashMap<>(options.size());
            for (Map.Entry<String, List<OptionItem>> entry : options.entrySet()) {
                copy.put(entry.getKey(), entry.getValue() == null ? List.of() : List.copyOf(entry.getValue()));
            }
            options = Collections.unmodifiableMap(copy);
        }
    }

    /**
     * Returns an empty model for the access-denied {@code formmentalhealth} view.
     *
     * @return MentalHealthPageViewModel empty view model
     */
    public static MentalHealthPageViewModel denied() {
        return new MentalHealthPageViewModel("", 0, 0, "", "", "", Map.of(), Map.of(), Map.of(), null);
    }

    /**
     * A single numbered catalogue entry displayed beside the Mental Health code boxes.
     *
     * @param number 1-based entry number matching the stored code value
     * @param label  entry display text
     */
    public record OptionItem(int number, String label) {
    }

    /**
     * Client-side configuration and localized messages serialized to {@code data-settings}.
     *
     * @param pageType             page key ({@code referral}, {@code assessment}, or {@code outcome})
     * @param rosterWarning        optional alert displayed on referral load for non-rostered patients
     * @param saveConfirm          confirmation message for Save
     * @param saveExitConfirm      confirmation message for Save and Exit
     * @param exitConfirm          confirmation message for Exit
     * @param numericAlert         alert displayed when a catalogue box is non-numeric
     * @param invalidDatePrefix    prefix used when date parsing throws unexpectedly
     * @param unsupportedCaseAlert alert displayed for an unexpected catalogue group
     * @param catalogueFields      field names validated as numeric before Save/Print
     */
    public record Settings(
            String pageType,
            String rosterWarning,
            String saveConfirm,
            String saveExitConfirm,
            String exitConfirm,
            String numericAlert,
            String invalidDatePrefix,
            String unsupportedCaseAlert,
            List<String> catalogueFields) {

        public Settings {
            catalogueFields = catalogueFields == null ? List.of() : List.copyOf(catalogueFields);
        }
    }
}

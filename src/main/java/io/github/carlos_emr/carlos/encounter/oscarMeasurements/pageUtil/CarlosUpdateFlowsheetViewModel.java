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
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.util.List;

/**
 * Immutable view model for {@code adminFlowsheet/UpdateFlowsheet.jsp}.
 *
 * @param flowsheet       flowsheet identifier
 * @param measurement     measurement key
 * @param demographic     demographic parameter value, or {@code ""}
 * @param hasDemographic  {@code true} when {@code demographic} parameter was supplied
 * @param scope           scope parameter value, or {@code ""}
 * @param hasScope        {@code true} when {@code scope} parameter was supplied
 * @param patientNameAge  formatted patient label for the page title
 * @param preventionType  item {@code prevention_type} attribute
 * @param measurementType item {@code measurement_type} attribute
 * @param displayName     item display name
 * @param guideline       item guideline text
 * @param graphable       {@code "yes"} or {@code "no"}
 * @param valueName       item value label
 * @param hasShippedMarks {@code true} when the item carries a {@code ds_rules} file
 * @param trackerReturn   Health Tracker return parameters
 * @param cancelUrl       application-relative Cancel link back to {@code ViewEditFlowsheet}
 * @param ruleRows        existing recommendation rows plus the trailing blank row
 * @param targetRows      existing target-colour rows plus the trailing blank row
 * @param settings        client-side validation messages serialized to {@code data-settings}
 * @since 2027-01-02
 */
public record CarlosUpdateFlowsheetViewModel(
        String flowsheet,
        String measurement,
        String demographic,
        boolean hasDemographic,
        String scope,
        boolean hasScope,
        String patientNameAge,
        String preventionType,
        String measurementType,
        String displayName,
        String guideline,
        String graphable,
        String valueName,
        boolean hasShippedMarks,
        CarlosHealthTrackerReturn trackerReturn,
        String cancelUrl,
        List<RuleRow> ruleRows,
        List<TargetRow> targetRows,
        Settings settings) {

    public CarlosUpdateFlowsheetViewModel {
        ruleRows = List.copyOf(ruleRows);
        targetRows = List.copyOf(targetRows);
    }

    /**
     * One {@code <option>} inside a strength, condition-type, or target-type dropdown.
     *
     * @param optionValue option value attribute
     * @param label       localized display label
     * @param selected    {@code true} when selected
     */
    public record ChoiceOption(String optionValue, String label, boolean selected) {
    }

    /**
     * One rule row, including its existing conditions and the trailing blank condition slot.
     *
     * @param rowIndex           1-based rule index
     * @param strengthOptions    strength choices with current selection preserved
     * @param ruleText           recommendation message text
     * @param conditions         existing condition rows
     * @param nextConditionIndex 1-based index for the trailing blank condition
     * @param nextTypeOptions    condition type choices for the trailing blank condition
     */
    public record RuleRow(
            int rowIndex,
            List<ChoiceOption> strengthOptions,
            String ruleText,
            List<RuleConditionRow> conditions,
            int nextConditionIndex,
            List<ChoiceOption> nextTypeOptions) {

        public RuleRow {
            strengthOptions = List.copyOf(strengthOptions);
            conditions = List.copyOf(conditions);
            nextTypeOptions = List.copyOf(nextTypeOptions);
        }
    }

    /**
     * One condition row inside a recommendation rule.
     *
     * @param condIndex   1-based condition index within the rule
     * @param typeOptions condition type choices with current selection preserved
     * @param paramText   parameter text
     * @param valueText   threshold/value text
     */
    public record RuleConditionRow(
            int condIndex,
            List<ChoiceOption> typeOptions,
            String paramText,
            String valueText) {

        public RuleConditionRow {
            typeOptions = List.copyOf(typeOptions);
        }
    }

    /**
     * One target-colour row, including existing conditions, trailing blank slot, and colour radios.
     *
     * @param rowIndex           1-based target index
     * @param conditions         existing target condition rows
     * @param nextConditionIndex 1-based index for the trailing blank target condition
     * @param nextTypeOptions    target condition type choices for the trailing blank condition
     * @param colourOptions      indicator colour radio choices
     */
    public record TargetRow(
            int rowIndex,
            List<TargetConditionRow> conditions,
            int nextConditionIndex,
            List<ChoiceOption> nextTypeOptions,
            List<ColourOption> colourOptions) {

        public TargetRow {
            conditions = List.copyOf(conditions);
            nextTypeOptions = List.copyOf(nextTypeOptions);
            colourOptions = List.copyOf(colourOptions);
        }
    }

    /**
     * One condition row inside a target colour definition.
     *
     * @param condIndex   1-based condition index within the target
     * @param typeOptions target condition type choices
     * @param paramText   parameter text
     * @param valueText   threshold/value text
     */
    public record TargetConditionRow(
            int condIndex,
            List<ChoiceOption> typeOptions,
            String paramText,
            String valueText) {

        public TargetConditionRow {
            typeOptions = List.copyOf(typeOptions);
        }
    }

    /**
     * One indicator colour radio option.
     *
     * @param keyName    indicator key name
     * @param safeColour validated CSS colour string
     * @param checked    {@code true} when selected for the target
     */
    public record ColourOption(String keyName, String safeColour, boolean checked) {
    }

    /**
     * Client-side validation messages for {@code carlosUpdateFlowsheet.js}.
     *
     * @param valueRefused  localized error message for invalid numeric/range thresholds
     * @param answerRefused localized error message for invalid Yes/No thresholds
     */
    public record Settings(String valueRefused, String answerRefused) {
    }
}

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

import java.util.ArrayList;
import java.util.Enumeration;
import java.util.Hashtable;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.FlowSheetItem;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosUpdateFlowsheetViewModel.ChoiceOption;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosUpdateFlowsheetViewModel.ColourOption;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosUpdateFlowsheetViewModel.RuleConditionRow;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosUpdateFlowsheetViewModel.RuleRow;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosUpdateFlowsheetViewModel.Settings;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosUpdateFlowsheetViewModel.TargetConditionRow;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosUpdateFlowsheetViewModel.TargetRow;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.Recommendation;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.RecommendationCondition;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.TargetColour;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.TargetCondition;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles {@link CarlosUpdateFlowsheetViewModel} for {@code adminFlowsheet/UpdateFlowsheet.jsp}.
 *
 * @since 2027-01-02
 */
@Component
public class CarlosUpdateFlowsheetViewModelAssembler {

    private static final List<String> STRENGTH_KEYS = List.of("recommendation", "warning", "hidden");
    private static final List<String> CONDITION_TYPE_KEYS = List.of(
            "monthrange", "lastValueAsInt", "patientAge", "isMale", "isFemale", "isDataEqualToYes", "-1");
    private static final List<ChoiceDefinition> TARGET_TYPES_EXISTING = List.of(
            new ChoiceDefinition("getDataAsDouble", "Number Value"),
            new ChoiceDefinition("isMale", "Is Male"),
            new ChoiceDefinition("isFemale", "Is Female"),
            new ChoiceDefinition("getNumberFromSplit", "Number Split"),
            new ChoiceDefinition("isDataEqualTo", "String"));
    private static final List<ChoiceDefinition> TARGET_TYPES_BLANK = List.of(
            new ChoiceDefinition("-1", "Not Set"),
            new ChoiceDefinition("getDataAsDouble", "Number Value"),
            new ChoiceDefinition("isMale", "Is Male"),
            new ChoiceDefinition("isFemale", "Is Female"),
            new ChoiceDefinition("getNumberFromSplit", "Number Split"),
            new ChoiceDefinition("isDataEqualTo", "String"));
    private static final String SAFE_COLOUR_REGEX = "^(#[0-9a-fA-F]{3,6}|[a-zA-Z]{3,20})$";

    private final DemographicManager demographicManager;

    /**
     * Creates the update-flowsheet view model assembler.
     *
     * @param demographicManager DemographicManager for formatting the patient title label
     */
    public CarlosUpdateFlowsheetViewModelAssembler(DemographicManager demographicManager) {
        this.demographicManager = demographicManager;
    }

    /**
     * Builds the view model for editing a measurement's rules and target colours.
     *
     * @param request    HttpServletRequest current request
     * @param user       LoggedInInfo authenticated caller
     * @param locale     Locale active user locale
     * @param mFlowsheet MeasurementFlowSheet resolved by the controller, or {@code null} when missing
     * @return CarlosUpdateFlowsheetViewModel immutable view model
     * @throws ResponseStatusException with 400 on malformed visit/demographic or 404 when the flowsheet is missing
     */
    public CarlosUpdateFlowsheetViewModel assemble(HttpServletRequest request,
                                                   LoggedInInfo user,
                                                   Locale locale,
                                                   MeasurementFlowSheet mFlowsheet) {
        CarlosHealthTrackerReturn trackerReturn = CarlosHealthTrackerReturn.fromRequest(request);
        String flowsheet = request.getParameter("flowsheet");
        String measurement = request.getParameter("measurement");
        String demographic = request.getParameter("demographic");
        String scope = request.getParameter("scope");
        boolean hasDemographic = demographic != null;
        boolean hasScope = scope != null;
        if (hasDemographic && !demographic.isEmpty()) {
            parsePatientId(demographic);
        }
        if (mFlowsheet == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }

        Map<String, String> h2 = mFlowsheet.getMeasurementFlowSheetInfo(measurement);
        if (h2 == null) {
            h2 = Map.of();
        }
        List<Recommendation> dsR = mFlowsheet.getDSElements(h2.get("measurement_type"));
        FlowSheetItem fsi = mFlowsheet.getFlowSheetItem(measurement);

        List<RuleRow> ruleRows = buildRuleRows(dsR, locale);
        List<TargetRow> targetRows = buildTargetRows(fsi, mFlowsheet.getIndicatorHashtable());

        LocalAddress cancelBase = LocalAddress.of("/encounter/oscarMeasurements/adminFlowsheet/ViewEditFlowsheet")
                .with("flowsheet", flowsheet);
        if (hasDemographic) {
            cancelBase.with("demographic", StringUtils.defaultString(demographic));
        }
        if (hasScope) {
            cancelBase.with("scope", scope);
        }
        String cancelUrl = trackerReturn.appendQuery(cancelBase);

        String valueRefused = StringUtils.defaultString(LocaleUtils.getMessage(locale, "flowsheet.rule.valueRefused"));
        String answerRefused = StringUtils.defaultString(LocaleUtils.getMessage(locale, "flowsheet.rule.answerRefused"));

        return new CarlosUpdateFlowsheetViewModel(
                StringUtils.defaultString(flowsheet),
                StringUtils.defaultString(measurement),
                StringUtils.defaultString(demographic),
                hasDemographic,
                StringUtils.defaultString(scope),
                hasScope,
                CarlosTemplateFlowsheetPrintViewModelAssembler.formatPatientNameAge(
                        demographicManager, user, demographic),
                String.valueOf(h2.get("prevention_type")),
                String.valueOf(h2.get("measurement_type")),
                cleanValue(h2.get("display_name")),
                cleanValue(h2.get("guideline")),
                String.valueOf(h2.get("graphable")),
                cleanValue(h2.get("value_name")),
                !cleanValue(h2.get("ds_rules")).isBlank(),
                trackerReturn,
                cancelUrl,
                ruleRows,
                targetRows,
                new Settings(valueRefused, answerRefused));
    }

    private static List<RuleRow> buildRuleRows(List<Recommendation> recommendations, Locale locale) {
        List<RuleRow> rows = new ArrayList<>();
        int count = 0;
        if (recommendations != null) {
            for (Recommendation rec : recommendations) {
                count++;
                List<RuleConditionRow> condRows = new ArrayList<>();
                int condCount = 0;
                List<RecommendationCondition> conds = rec.getRecommendationCondition();
                if (conds != null) {
                    for (RecommendationCondition cond : conds) {
                        condCount++;
                        condRows.add(new RuleConditionRow(
                                condCount,
                                ruleChoices(CONDITION_TYPE_KEYS, cond.getType(), locale),
                                cleanValue(cond.getParam()),
                                StringUtils.defaultString(cond.getValue())));
                    }
                }
                condCount++;
                rows.add(new RuleRow(
                        count,
                        ruleChoices(STRENGTH_KEYS, rec.getStrength(), locale),
                        StringUtils.defaultString(rec.getText()),
                        condRows,
                        condCount,
                        ruleChoices(CONDITION_TYPE_KEYS, "", locale)));
            }
        }
        count++;
        rows.add(new RuleRow(
                count,
                ruleChoices(STRENGTH_KEYS, "", locale),
                "",
                List.of(),
                1,
                ruleChoices(CONDITION_TYPE_KEYS, "", locale)));
        return rows;
    }

    private static List<ChoiceOption> ruleChoices(List<String> keys, String selectedValue, Locale locale) {
        List<ChoiceOption> options = new ArrayList<>(keys.size() + 1);
        boolean listed = selectedValue == null || selectedValue.isEmpty();
        for (String key : keys) {
            boolean selected = key.equals(selectedValue);
            if (selected) {
                listed = true;
            }
            String messageKey = "flowsheet.rule." + ("-1".equals(key) ? "notSet" : key);
            String rawLabel = LocaleUtils.getMessage(locale, messageKey);
            String label = rawLabel != null ? rawLabel : key;
            options.add(new ChoiceOption(key, label, selected));
        }
        if (!listed) {
            // Preserve unknown stored rule names so Update does not silently rewrite them.
            options.add(new ChoiceOption(selectedValue, selectedValue, true));
        }
        return options;
    }

    private static List<TargetRow> buildTargetRows(FlowSheetItem fsi, Hashtable<String, String> colourHash) {
        List<TargetRow> rows = new ArrayList<>();
        Hashtable<String, String> colours = colourHash == null ? new Hashtable<>() : colourHash;
        int targetCount = 0;
        List<TargetColour> list = fsi != null ? fsi.getTargetColour() : null;
        if (list != null) {
            for (TargetColour tc : list) {
                targetCount++;
                List<TargetConditionRow> condRows = new ArrayList<>();
                int condCount = 0;
                List<TargetCondition> conds = tc.getTargetConditions();
                if (conds != null) {
                    for (TargetCondition cond : conds) {
                        condCount++;
                        condRows.add(new TargetConditionRow(
                                condCount,
                                targetChoices(TARGET_TYPES_EXISTING, cond.getType()),
                                cleanValue(cond.getParam()),
                                StringUtils.defaultString(cond.getValue())));
                    }
                }
                condCount++;
                rows.add(new TargetRow(
                        targetCount,
                        condRows,
                        condCount,
                        targetChoices(TARGET_TYPES_BLANK, ""),
                        buildColours(colours, tc.getIndicationColor())));
            }
        }
        targetCount++;
        rows.add(new TargetRow(
                targetCount,
                List.of(),
                1,
                targetChoices(TARGET_TYPES_BLANK, ""),
                buildColours(colours, null)));
        return rows;
    }

    private static List<ChoiceOption> targetChoices(List<ChoiceDefinition> definitions, String selectedValue) {
        List<ChoiceOption> options = new ArrayList<>(definitions.size());
        for (ChoiceDefinition definition : definitions) {
            options.add(new ChoiceOption(
                    definition.value(),
                    definition.label(),
                    definition.value().equals(selectedValue)));
        }
        return options;
    }

    private static List<ColourOption> buildColours(Hashtable<String, String> colours, String selectedKey) {
        List<ColourOption> options = new ArrayList<>();
        Enumeration<String> en = colours.keys();
        while (en.hasMoreElements()) {
            String key = en.nextElement();
            String value = colours.get(key);
            String safeColour = (value != null && value.matches(SAFE_COLOUR_REGEX)) ? value : "#FFFFFF";
            boolean checked = key != null && key.equals(selectedKey);
            options.add(new ColourOption(StringUtils.defaultString(key), safeColour, checked));
        }
        return options;
    }

    private static String cleanValue(String value) {
        if (value == null || "null".equalsIgnoreCase(value)) {
            return "";
        }
        return value;
    }

    private static int parsePatientId(String demographic) {
        try {
            return Integer.parseInt(demographic);
        } catch (NumberFormatException invalid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
    }

    private record ChoiceDefinition(String value, String label) {
    }
}

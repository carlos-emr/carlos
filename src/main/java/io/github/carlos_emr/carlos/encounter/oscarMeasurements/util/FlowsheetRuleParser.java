/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026: rewritten from FlowSheetCustom2Action.java.
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.util;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;

/**
 * Reads the rules in the forms of the flowsheet editor. Their fields are numbered: {@code strength2} belongs to the second
 * rule, and {@code value2c3} to its third condition.
 *
 * @since 2026-12-31
 */
public final class FlowsheetRuleParser {

    /** Fields of the editor; the number of the rule follows. {@code monthrange} is a kind of condition as well. */
    private static final String MONTHS = "monthrange";
    private static final String STRENGTH = "strength";

    private static final String NOT_SET = "-1";

    private FlowsheetRuleParser() {
    }

    /** The rules for a new measurement, which know only the months since the last value. A line without months is left out. */
    public static List<Recommendation> monthRanges(Map<String, String> form, String measurement) {
        List<Recommendation> rules = new ArrayList<>();
        for (String line : lines(form, MONTHS)) {
            String months = form.get(MONTHS + line);
            if (!months.isBlank()) {
                rules.add(new Recommendation(measurement, months, form.get(STRENGTH + line), form.get("text" + line)));
            }
        }
        return rules;
    }

    /** The reminders and warnings. A rule without a condition is left out. */
    public static List<Recommendation> recommendations(Map<String, String> form) {
        List<Recommendation> rules = new ArrayList<>();
        for (String line : lines(form, STRENGTH)) {
            List<RecommendationCondition> conditions = new ArrayList<>();
            for (int number = 1; form.get("type" + line + "c" + number) != null; number++) {
                String type = form.get("type" + line + "c" + number);
                String param = form.get("param" + line + "c" + number);
                String value = form.get("value" + line + "c" + number);
                boolean untouched = StringUtils.isAllBlank(param, value) && Set.of(MONTHS, "lastValueAsInt").contains(type);
                if (!NOT_SET.equals(type) && !untouched) {
                    RecommendationCondition condition = new RecommendationCondition();
                    condition.setType(type);
                    condition.setParam(param);
                    condition.setValue(value);
                    conditions.add(condition);
                }
            }
            if (!conditions.isEmpty()) {
                Recommendation rule = new Recommendation();
                rule.setStrength(form.get(STRENGTH + line));
                rule.setText(form.get("text" + line));
                rule.setRecommendationCondition(conditions);
                rules.add(rule);
            }
        }
        return rules;
    }

    /** The colours that mark a value. A colour without a condition is left out. */
    public static List<TargetColour> targets(Map<String, String> form) {
        List<TargetColour> targets = new ArrayList<>();
        for (String line : lines(form, "col")) {
            List<TargetCondition> conditions = new ArrayList<>();
            for (int number = 1; form.get("targettype" + line + "c" + number) != null; number++) {
                String type = form.get("targettype" + line + "c" + number);
                String value = form.get("targetvalue" + line + "c" + number);
                if (!NOT_SET.equals(type)) {
                    TargetCondition condition = new TargetCondition();
                    condition.setType(type);
                    condition.setParam(form.get("targetparam" + line + "c" + number));
                    boolean needsNoValue = StringUtils.isBlank(value) && Set.of("isMale", "isFemale").contains(type);
                    condition.setValue(needsNoValue ? null : value);
                    conditions.add(condition);
                }
            }
            if (!conditions.isEmpty()) {
                TargetColour target = new TargetColour();
                target.setIndicationColor(form.get("col" + line));
                target.setTargetConditions(conditions);
                targets.add(target);
            }
        }
        return targets;
    }

    /**
     * The numbers of the lines that have this field, in the order of the page: the pages number their lines from top to
     * bottom. The order counts, because the last colour whose conditions are met is the one that a value gets.
     */
    private static List<String> lines(Map<String, String> form, String field) {
        return form.keySet().stream().filter(name -> name.startsWith(field)).map(name -> name.substring(field.length()))
                .filter(number -> number.matches("\\d{1,4}")).sorted(Comparator.comparingInt(Integer::parseInt)).toList();
    }
}

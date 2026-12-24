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
 */


package io.github.carlos_emr.carlos.encounter.oscarMeasurements.util;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Stores Conditions for target Colours
 *
 * <ruleset>
 * <rule indicationColor="HIGH">
 * <condition type="doubleValue"  value="&gt;=2.0"/>
 * <condition type="isfemale"/>
 * </rule>
 * &lt;rule consequence="m.setIndicationColor(\"HIGH\");"&gt;
 * <condition type="doubleValue"  value="&gt;=2.0"/>
 * <condition type="isMale"/>
 * </rule>
 * </ruleset>
 *
 * @author jaygallagher
 */
public class TargetCondition {
    public static final Set<String> TYPES = Set.of("getDataAsDouble", "isMale", "isFemale",
            "getNumberFromSplit", "isDataEqualTo");

    private String type = null;
    private String value = null;
    private String param = null;


//    public String toString(){
//         return "monthrange "+monthrange+" strength "+strength+" text "+text+" ruleName "+ruleName+" measurement "+measurement;
//    }

    public TargetCondition() {

    }

    public TargetCondition(XmlElement recowarn) {
        type = recowarn.getAttributeValue("type");
        value = recowarn.getAttributeValue("value");
        param = recowarn.getAttributeValue("param");

    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public void getRuleBaseElement(ArrayList<DSCondition> list) {
        if (type == null) {
            throw new InvalidRuleDefinitionException("Missing target condition type");
        }
        switch (type) {
            case "getDataAsDouble" -> RuleThreshold.addConditions(list, type, List.of(), value, false, false, false);
            case "isMale", "isFemale" -> {
                if (value != null && !value.isBlank() && !value.equalsIgnoreCase("true")) {
                    throw new InvalidRuleDefinitionException("Invalid gender condition value");
                }
                list.add(new DSCondition(type, "", "==", "true"));
            }
            case "getNumberFromSplit" -> addSplitConditions(list);
            case "isDataEqualTo" -> {
                if (value == null) {
                    throw new InvalidRuleDefinitionException("Missing target condition value");
                }
                list.add(DSCondition.withArguments(type, List.of(value), "", ""));
            }
            default -> throw new InvalidRuleDefinitionException("Unknown target condition type");
        }
    }

    private void addSplitConditions(List<DSCondition> list) {
        if (value == null) {
            throw new InvalidRuleDefinitionException("Missing split target value");
        }
        String[] parts = value.split("/", -1);
        if (parts.length > 2 || (parts[0].isBlank() && (parts.length == 1 || parts[1].isBlank()))) {
            throw new InvalidRuleDefinitionException("Invalid split target value");
        }
        for (int index = 0; index < parts.length; index++) {
            if (!parts[index].isBlank()) {
                RuleThreshold.addConditions(list, "numericComponent", List.of("/", index), parts[index], true, true, false);
            }
        }
    }

    public XmlElement getFlowsheetXML() {
        XmlElement e = new XmlElement("condition");
        e.setAttribute("type", type);
        if (param != null) {
            e.setAttribute("param", param);
        }
        if (value != null) {
            e.setAttribute("value", value);
        }

        return e;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getValue() {
        return value;
    }

    public void setValue(String value) {
        this.value = value;
    }

    public String getParam() {
        return param;
    }

    public void setParam(String param) {
        this.param = param;
    }
}

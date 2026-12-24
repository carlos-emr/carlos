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
public class RecommendationCondition {
    public static final Set<String> TYPES = Set.of("monthrange", "lastValueAsInt", "patientAge",
            "isMale", "isFemale", "isDataEqualToYes");

    private String type = null;
    private String value = null;
    private String param = null;


//    public String toString(){
//         return "monthrange "+monthrange+" strength "+strength+" text "+text+" ruleName "+ruleName+" measurement "+measurement;
//    }

    public RecommendationCondition() {

    }

    public RecommendationCondition(XmlElement recowarn) {
        type = recowarn.getAttributeValue("type");
        value = recowarn.getAttributeValue("value");
        param = recowarn.getAttributeValue("param");

    }

    public void getRuleBaseElement(ArrayList<DSCondition> list, String measurement) {
        if (type == null) {
            throw new InvalidRuleDefinitionException("Missing recommendation condition type");
        }
        String measurementParam = param == null || param.isBlank() ? measurement : param;
        switch (type) {
            case "monthrange" -> RuleThreshold.addConditions(list, "getLastDateRecordedInMonths",
                    measurementArgument(measurementParam), value, false, true, false);
            case "lastValueAsInt" -> RuleThreshold.addConditions(list, "getLastValueAsInt", measurementArgument(measurementParam),
                    value, false, true, true);
            case "patientAge" -> RuleThreshold.addConditions(list, "getAge", List.of(), value, true, true, true);
            case "isMale" -> list.add(new DSCondition("getGender", "M", "==", "true"));
            case "isFemale" -> list.add(new DSCondition("getGender", "F", "==", "true"));
            case "isDataEqualToYes" -> {
                if (value == null || value.isBlank()) {
                    throw new InvalidRuleDefinitionException("Missing recommendation condition value");
                }
                list.add(DSCondition.withArguments(type, measurementArgument(measurementParam), "==", "Yes".equals(value) ? "1" : "0"));
            }
            default -> throw new InvalidRuleDefinitionException("Unknown recommendation condition type");
        }
    }

    private static List<String> measurementArgument(String measurement) {
        if (measurement == null || measurement.isBlank()) {
            throw new InvalidRuleDefinitionException("Missing recommendation measurement");
        }
        return List.of(measurement);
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

    public static void main(String[] args) {
        //String filename = "/Users/jaygallagher/Desktop/PATIENT.D
        ArrayList<DSCondition> list = new ArrayList<DSCondition>();
        RecommendationCondition tc = new RecommendationCondition();
        tc.setType("monthrange");


        tc.setValue("4-6");
        tc.getRuleBaseElement(list, "test");


        tc.setValue(">6");
        tc.getRuleBaseElement(list, "test");

        tc.setType("lastValueAsInt");
        tc.setValue("3-4");
        tc.getRuleBaseElement(list, "test");


        tc.setValue("0");
        tc.getRuleBaseElement(list, "test");


    }

}

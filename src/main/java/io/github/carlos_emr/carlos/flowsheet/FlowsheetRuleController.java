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
package io.github.carlos_emr.carlos.flowsheet;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.FlowsheetRuleValidator;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.Recommendation;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.RecommendationCondition;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.TargetColour;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.TargetCondition;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Header.Item;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Header.Item.Rules;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Header.Item.Ruleset;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Header.Item.Ruleset.Rule;
import io.github.carlos_emr.carlos.flowsheets.FlowsheetDocument.Flowsheet.Indicator;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.ContentDigests;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;

/**
 * The rules of one item of a flowsheet: warnings that appear when an entry is due, and targets that colour a value.
 * A rule has no number. The pages name it by the hash of its parts.
 */
@Controller
public class FlowsheetRuleController {

    private final FlowsheetDefinitionService definitions;

    public FlowsheetRuleController(FlowsheetDefinitionService definitions) {
        this.definitions = definitions;
    }

    record Warning(String strength, String type, String param, String value, String hash) {

        static Warning of(Rules.Recommendation stored) {
            Rules.Recommendation.Condition condition = stored.getCondition();
            // The older flowsheets have the condition as an attribute, which the pages cannot show.
            String type = condition == null ? null : condition.getType();
            String param = condition == null ? null : condition.getParam();
            String value = condition == null ? null : condition.getValue();
            return new Warning(stored.getStrength(), type, param, value,
                    hashOf(stored.getStrength(), type, param, value));
        }
    }

    record Target(String indicator, String type, String param, String value, String hash) {

        static Target of(Rule rule, Rule.Condition condition) {
            return new Target(rule.getIndicationColor(), condition.getType(), condition.getParam(),
                    condition.getValue(), hashOf(rule.getIndicationColor(), condition.getType(), condition.getParam(),
                    condition.getValue()));
        }
    }

    @GetMapping("/admin/FlowsheetItemWarnings")
    @RequiresPrivilege({"_admin", "_admin.flowsheet"})
    public void listWarnings(@RequestParam int flowsheetId, @RequestParam FlowsheetItemKind kind,
                             @RequestParam String measurementType, HttpServletResponse response) throws IOException {
        Rules rules = item(flowsheetId, kind, measurementType).getRules();
        List<Warning> warnings = rules == null ? List.of()
                : Arrays.stream(rules.getRecommendationArray()).map(Warning::of).toList();
        JsonResponseWriter.write(response, Map.of("rules", warnings));
    }

    @PostMapping("/admin/FlowsheetItemWarningSave")
    @RequiresPrivilege(value = {"_admin", "_admin.flowsheet"}, level = SecurityInfoManager.WRITE)
    public void saveWarning(@RequestParam int flowsheetId, @RequestParam FlowsheetItemKind kind,
                            @ModelAttribute FlowsheetWarningForm form, HttpServletResponse response)
            throws IOException {
        RecommendationCondition condition = new RecommendationCondition();
        condition.setType(form.condition());
        condition.setParam(form.param());
        condition.setValue(form.value());
        Recommendation warning = new Recommendation();
        warning.setStrength(form.strength());
        warning.setText(form.message());
        warning.setRecommendationCondition(List.of(condition));

        change(flowsheetId, kind, form.measurementType(), item -> {
            FlowsheetRuleValidator.validate(warning, form.measurementType());
            append(child(item, "rules"), warning.getFlowsheetXML());
        });
        confirm(response);
    }

    @PostMapping("/admin/FlowsheetItemWarningRemove")
    @RequiresPrivilege(value = {"_admin", "_admin.flowsheet"}, level = SecurityInfoManager.WRITE)
    public void removeWarning(@RequestParam int flowsheetId, @RequestParam FlowsheetItemKind kind, @RequestParam String type,
                              @RequestParam String hash, HttpServletResponse response) throws IOException {
        definitions.change(flowsheetId, flowsheet -> {
            Rules rules = FlowsheetDefinitionService.item(flowsheet, kind, type).getRules();
            for (int position = rules == null ? -1 : rules.sizeOfRecommendationArray() - 1; position >= 0; position--) {
                if (hash.equals(Warning.of(rules.getRecommendationArray(position)).hash())) {
                    rules.removeRecommendation(position);
                }
            }
        });
        confirm(response);
    }

    /** The colours that a target can give to a value. */
    @GetMapping("/admin/FlowsheetIndicators")
    @RequiresPrivilege({"_admin", "_admin.flowsheet"})
    public void listIndicators(@RequestParam int flowsheetId, HttpServletResponse response) throws IOException {
        List<Map<String, String>> indicators = Arrays.stream(definitions.definition(flowsheetId).getIndicatorArray())
                .map(Indicator::getKey).map(key -> Map.of("key", key)).toList();
        JsonResponseWriter.write(response, Map.of("indicators", indicators));
    }

    @GetMapping("/admin/FlowsheetItemTargets")
    @RequiresPrivilege({"_admin", "_admin.flowsheet"})
    public void listTargets(@RequestParam int flowsheetId, @RequestParam FlowsheetItemKind kind,
                            @RequestParam String measurementType, HttpServletResponse response) throws IOException {
        Ruleset rules = item(flowsheetId, kind, measurementType).getRuleset();
        List<Target> targets = rules == null ? List.of() : Arrays.stream(rules.getRuleArray())
                .flatMap(rule -> Arrays.stream(rule.getConditionArray()).map(condition -> Target.of(rule, condition)))
                .toList();
        JsonResponseWriter.write(response, Map.of("rules", targets));
    }

    /** Adds the condition to the rule for the same indicator: all conditions of a rule must hold. */
    @PostMapping("/admin/FlowsheetItemTargetSave")
    @RequiresPrivilege(value = {"_admin", "_admin.flowsheet"}, level = SecurityInfoManager.WRITE)
    public void saveTarget(@RequestParam int flowsheetId, @RequestParam FlowsheetItemKind kind,
                           @ModelAttribute FlowsheetTargetForm form, HttpServletResponse response) throws IOException {
        TargetCondition condition = new TargetCondition();
        condition.setType(form.type());
        condition.setParam(form.param());
        boolean needsNoValue = "isMale".equals(form.type()) || "isFemale".equals(form.type());
        condition.setValue(needsNoValue && StringUtils.isBlank(form.value()) ? null : form.value());
        TargetColour target = new TargetColour();
        target.setIndicationColor(form.indicator());
        target.setTargetConditions(List.of(condition));

        change(flowsheetId, kind, form.measurementType(), item -> {
            FlowsheetRuleValidator.validate(target);
            XmlElement rule = ruleFor(form.indicator(), child(item, "ruleset"));
            append(rule, condition.getFlowsheetXML());
            FlowsheetRuleValidator.validate(new TargetColour(rule));
        });
        confirm(response);
    }

    @PostMapping("/admin/FlowsheetItemTargetRemove")
    @RequiresPrivilege(value = {"_admin", "_admin.flowsheet"}, level = SecurityInfoManager.WRITE)
    public void removeTarget(@RequestParam int flowsheetId, @RequestParam FlowsheetItemKind kind, @RequestParam String type,
                             @RequestParam String hash, HttpServletResponse response) throws IOException {
        definitions.change(flowsheetId, flowsheet -> {
            Ruleset rules = FlowsheetDefinitionService.item(flowsheet, kind, type).getRuleset();
            for (int position = rules == null ? -1 : rules.sizeOfRuleArray() - 1; position >= 0; position--) {
                removeConditions(rules.getRuleArray(position), hash);
                if (rules.getRuleArray(position).sizeOfConditionArray() == 0) {
                    rules.removeRule(position);
                }
            }
        });
        confirm(response);
    }

    private static void removeConditions(Rule rule, String hash) {
        for (int position = rule.sizeOfConditionArray() - 1; position >= 0; position--) {
            if (hash.equals(Target.of(rule, rule.getConditionArray(position)).hash())) {
                rule.removeCondition(position);
            }
        }
    }

    private Item item(int flowsheetId, FlowsheetItemKind kind, String type) {
        return FlowsheetDefinitionService.item(definitions.definition(flowsheetId), kind, type);
    }

    private void change(int flowsheetId, FlowsheetItemKind kind, String type, Consumer<XmlElement> change) {
        try {
            definitions.changeItemXml(flowsheetId, kind, type, change);
        } catch (IllegalArgumentException e) {
            // Either the rule could not be evaluated, or its text holds a character that XML cannot.
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid rule", e);
        }
    }

    private static XmlElement ruleFor(String indicator, XmlElement rules) {
        return rules.getChildren("rule", rules.getNamespace()).stream()
                .filter(rule -> indicator.equals(rule.getAttributeValue("indicationColor"))).findFirst()
                .orElseGet(() -> append(rules, new XmlElement("rule").setAttribute("indicationColor", indicator)));
    }

    private static XmlElement child(XmlElement parent, String name) {
        XmlElement child = parent.getChild(name, parent.getNamespace());
        return child == null ? append(parent, new XmlElement(name)) : child;
    }

    private static XmlElement append(XmlElement parent, XmlElement child) {
        child.setNamespace(parent.getNamespace());
        child.getChildren().forEach(part -> part.setNamespace(parent.getNamespace()));
        parent.addContent(child);
        return child;
    }

    private static String hashOf(String... parts) {
        return ContentDigests.sha256Hex(String.join(":", parts));
    }

    private static void confirm(HttpServletResponse response) throws IOException {
        JsonResponseWriter.write(response, Map.of("success", true));
    }
}

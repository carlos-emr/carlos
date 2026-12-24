/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.encounter.oscarMeasurements;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.Recommendation;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.TargetColour;
import io.github.carlos_emr.carlos.utility.XmlUtils;

/** Verifies that the rule-text boundary preserves shipped decision support.
 *
 * @since 2026-12-04
 */
@Tag("unit")
@Tag("drools")
class ShippedFlowsheetRuleTextGoldenUnitTest {
    private static final String FLOWSHEETS = "/oscar/encounter/oscarMeasurements/flowsheets";
    private static final Path GOLDEN = Path.of("src/test/resources/flowsheet/shipped-rule-text.golden.txt");

    @Test
    void shouldGenerateIdenticalRuleText_forEveryShippedFlowsheet() throws Exception {
        String ruleText = render();
        assertThat(ruleText).isNotBlank();
        if (Boolean.getBoolean("carlos.golden.update")) {
            Files.createDirectories(GOLDEN.getParent());
            Files.writeString(GOLDEN, ruleText, StandardCharsets.UTF_8);
        } else {
            assertThat(ruleText).isEqualTo(Files.readString(GOLDEN, StandardCharsets.UTF_8));
        }
    }

    private static String render() throws Exception {
        var directory = Path.of(ShippedFlowsheetRuleTextGoldenUnitTest.class.getResource(FLOWSHEETS).toURI());
        StringBuilder rules = new StringBuilder();
        try (var files = Files.list(directory)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".xml")).sorted().toList()) {
                XmlElement root;
                try (var in = Files.newInputStream(file)) {
                    root = XmlUtils.createSecureXmlTreeParser().parse(in).getRootElement();
                }
                renderItems(file.getFileName().toString(), root, rules);
            }
        }
        return rules.toString();
    }

    private static void renderItems(String file, XmlElement element, StringBuilder output) {
        for (XmlElement child : element.getChildren()) {
            if ("header".equals(child.getName())) {
                renderItems(file, child, output);
            } else if ("item".equals(child.getName())) {
                renderItem(file, child, output);
            }
        }
    }

    private static void renderItem(String file, XmlElement item, StringBuilder output) {
        String type = item.getAttributeValue("measurement_type", item.getAttributeValue("prevention_type"));
        if (type == null) {
            return;
        }
        XmlElement rules = item.getChild("rules");
        if (rules != null) {
            List<XmlElement> recommendations = rules.getChildren("recommendation");
            for (int index = 0; index < recommendations.size(); index++) {
                int ruleNumber = index + 1;
                output.append("## ").append(file).append(' ').append(type).append(" rec ").append(ruleNumber).append('\n');
                output.append(new Recommendation(recommendations.get(index), type + ruleNumber, type).getRuleBaseElement())
                        .append('\n');
            }
        }
        XmlElement ruleset = item.getChild("ruleset");
        if (ruleset != null) {
            List<XmlElement> targets = ruleset.getChildren("rule");
            for (int index = 0; index < targets.size(); index++) {
                output.append("## ").append(file).append(' ').append(type).append(" target ").append(index).append('\n');
                output.append(new TargetColour(targets.get(index)).getRuleBaseElement("DD" + index)).append('\n');
            }
        }
    }
}

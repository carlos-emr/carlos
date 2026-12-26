/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.drools;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Tracks the source locations that build or compile decision support rules.
 *
 * @since 2026-12-04
 */
@Tag("unit")
@Tag("drools")
@Tag("security")
class DrlGeneratorManifestUnitTest {
    private static final Path SOURCE = Path.of("src/main/java/io/github/carlos_emr/carlos");
    private static final Pattern BLOCK_COMMENT = Pattern.compile("/\\*.*?\\*/", Pattern.DOTALL);
    private static final Pattern RULE_ENTRY = Pattern.compile(
            "\\bgetRule(?:Base)?\\s*\\(|\\bKieServices\\s*\\.|\\bDroolsHelper\\s*\\.\\s*"
                    + "(?:createKieBaseFromDrl|loadFromInputStream|loadFromUrl|loadMeasurementRuleBase)\\s*\\(");
    private static final Set<String> REVIEWED = Set.of(
            "decisionSupport/model/impl/drools/DSGuidelineDrools.java",
            "decisionSupport/prevention/DSPreventionDrools.java",
            "drools/CompilerStartupListener.java",
            "drools/DroolsHelper.java",
            "drools/RuleBaseFactory.java",
            "encounter/oscarMeasurements/FlowSheetItem.java",
            "encounter/oscarMeasurements/MeasurementFlowSheet.java",
            // Hands an updated item the rules its flowsheet has compiled already; builds no rule text.
            "encounter/oscarMeasurements/MeasurementTemplateFlowSheetConfig.java",
            "encounter/oscarMeasurements/util/Recommendation.java",
            "encounter/oscarMeasurements/util/RuleBaseCreator.java",
            "encounter/oscarMeasurements/util/TargetColour.java",
            "prevention/PreventionDSImpl.java",
            "report/ClinicCompilerCheck.java",
            "report/ClinicalReports/DroolsNumerator.java",
            "report/ClinicalReports/DroolsNumerator2.java",
            "report/ClinicalReports/DroolsNumerator3.java",
            "report/ClinicalReports/DroolsNumerator4.java",
            "report/ClinicalReports/DroolsNumerator5.java",
            "workflow/WorkFlowDSFactory.java");

    @Test
    void shouldMatchReviewedList_forClassesThatBuildOrCompileRuleText() throws Exception {
        Set<String> actual = new TreeSet<>();
        try (var files = Files.walk(SOURCE)) {
            for (Path path : files.filter(file -> file.toString().endsWith(".java")).toList()) {
                String source = BLOCK_COMMENT.matcher(Files.readString(path)).replaceAll("");
                source = source.replaceAll("(?m)^\\s*//[^\\r\\n]*", "");
                if (RULE_ENTRY.matcher(source).find()) {
                    actual.add(SOURCE.relativize(path).toString().replace('\\', '/'));
                }
            }
        }

        assertThat(actual).as("Review new DRL entry points and route generated literals through DrlLiteral")
                .containsExactlyInAnyOrderElementsOf(REVIEWED);
    }
}

/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.decision;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import io.github.carlos_emr.carlos.decision.AntenatalRiskConfigService.InvalidConfigurationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AnnualReviewConfigUnitTest {
    @TempDir
    Path directory;

    @ParameterizedTest
    @EnumSource(AnnualReviewConfig.class)
    void shouldRoundTripBundledDocumentsAndKeepPriorFile_whenValidationFails(AnnualReviewConfig config) throws Exception {
        String name = config == AnnualReviewConfig.RISK ? "desannualreviewplannerrisk.xml" : "desannualreviewplannerriskchecklist.xml";
        String xml = Files.readString(Path.of("src/main/webapp/decision/annualreview", name));
        Path target = directory.resolve(name);
        config.save(xml, target);
        String saved = Files.readString(target);
        config.save(saved, target);
        assertThat(Files.readString(target)).isEqualTo(saved);
        for (String invalid : new String[]{xml.replaceFirst("href=", "unexpected="),
                xml.replaceFirst("href=\"[^\"]+\"", "href=\"unsupported:example\""),
                "<!DOCTYPE checklist><checklist/>", "<other/>", ""}) {
            assertThatThrownBy(() -> config.save(invalid, target)).isInstanceOf(InvalidConfigurationException.class);
            assertThat(Files.readString(target)).isEqualTo(saved);
        }
    }

    @Test
    void shouldEncodeTextAndRestrictMarkup_whenRenderingAnExistingOverride() throws Exception {
        Path checklist = directory.resolve("previous.xml");
        Files.writeString(checklist, """
                <checklist><section number="1"><section_title>Heading</section_title>
                <risk riskname="All"><item clname="one"><font color="red" unrecognized="no">
                &lt;clinical&gt; <a href="unsupported:example">link</a></font></item></risk></section></checklist>
                """);
        Properties risks = new Properties();
        risks.setProperty("All", "checked");
        String html = new DesAnnualReviewPlannerChecklist().doStuff(checklist.toUri().toString(), risks);
        assertThat(html).contains("checklist_one_done", "&lt;clinical&gt;", "color='red'")
                .doesNotContain("unrecognized", "unsupported:example", "<clinical>");
        assertThat(PlannerMarkup.link("https://example.org/resource")).contains("https://example.org/resource");
        assertThat(PlannerMarkup.link("relative.html")).contains("relative.html");
    }
}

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

class AnnualReviewConfigUnitTest extends io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase {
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
        String href = "https://example.org/resource?a=1&b=2";
        assertThat(PlannerMarkup.link(href)).isEqualTo("<a href='"
                + io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(href)
                + "' onclick=\"popupPage(400,500,this.href);return false;\">");
        assertThat(PlannerMarkup.link("relative.html")).startsWith("<a href='relative.html'");
    }

    @Test
    void shouldRejectOversizedInputBeforeRenderingPartialXml() {
        var input = new java.io.ByteArrayInputStream(new byte[AntenatalRiskConfigService.MAX_XML_BYTES + 2]);
        assertThatThrownBy(() -> AnnualReviewConfig.readComplete(input)).isInstanceOf(java.io.IOException.class);
    }

    @ParameterizedTest
    @EnumSource(AnnualReviewConfig.class)
    void shouldPreserveFirstSaveWhenAnotherAdministratorSubmitsAnOldCopy(AnnualReviewConfig config) throws Exception {
        String name = config == AnnualReviewConfig.RISK ? "desannualreviewplannerrisk.xml" : "desannualreviewplannerriskchecklist.xml";
        var properties = org.mockito.Mockito.mock(io.github.carlos_emr.CarlosProperties.class);
        org.mockito.Mockito.when(properties.getProperty("DOCUMENT_DIR")).thenReturn(directory.toString());
        var context = new org.springframework.mock.web.MockServletContext("src/main/webapp",
                new org.springframework.core.io.FileSystemResourceLoader());
        try (var mocked = org.mockito.Mockito.mockStatic(io.github.carlos_emr.CarlosProperties.class)) {
            mocked.when(io.github.carlos_emr.CarlosProperties::getInstance).thenReturn(properties);
            String xml = config.read(context);
            String revision = AnnualReviewConfig.revision(xml);
            assertThat(config.saveIfCurrent(context, revision, xml.replaceFirst("<section_title>", "<section_title>First "))).isTrue();
            String saved = Files.readString(directory.resolve(name));
            assertThat(saved).contains("First ");
            assertThat(config.saveIfCurrent(context, revision, xml)).isFalse();
            assertThat(Files.readString(directory.resolve(name))).isEqualTo(saved);
        }
    }

    @Test
    void shouldEscapePlannerFieldNamesAndLabelsForExistingRiskFiles() throws Exception {
        Path risk = directory.resolve("risk.xml");
        Files.writeString(risk, """
                <riskFactors><section>
                  <risk name="x&quot;" href="https://example.org/">A &lt; B</risk>
                  <entry name="entry">Label</entry>
                </section></riskFactors>
                """);
        String html = new DesAnnualReviewPlannerRisk().doStuff(risk.toUri().toString());
        assertThat(html).contains("risk_entry", "A &lt; B", "<a href=").doesNotContain("risk_x\"\"");

        Path checklist = directory.resolve("antenatal.xml");
        Files.writeString(checklist, """
                <recommendations><item name="choice" checkbox="yes">
                  <font color="red"><a href="https://example.org/">A &lt; B</a></font>
                </item></recommendations>
                """);
        Properties fields = new Properties();
        fields.setProperty("finalEDB", "2026-03-01");
        String rendered = new DesAntenatalPlannerChecklist_99_12().doStuff(checklist.toUri().toString(), fields);
        assertThat(rendered).contains("A &lt; B", "color='red'", "<a href=");
    }

    @Test
    void shouldRejectAnAbsentBundledConfiguration() {
        var context = org.mockito.Mockito.mock(jakarta.servlet.ServletContext.class);
        assertThatThrownBy(() -> AnnualReviewConfig.CHECKLIST.read(context)).isInstanceOf(java.io.IOException.class);
    }
}

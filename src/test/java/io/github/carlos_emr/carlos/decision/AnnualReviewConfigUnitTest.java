/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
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

import io.github.carlos_emr.carlos.commn.model.DesAnnualReviewPlan;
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
        org.mockito.Mockito.when(properties.getProperty("ANNUAL_REVIEW_CONFIG_DIR")).thenReturn(directory.toString());
        org.mockito.Mockito.when(properties.getProperty("DOCUMENT_DIR")).thenReturn(directory + "-documents");
        var context = new org.springframework.mock.web.MockServletContext("src/main/webapp",
                new org.springframework.core.io.FileSystemResourceLoader());
        try (var mocked = org.mockito.Mockito.mockStatic(io.github.carlos_emr.CarlosProperties.class)) {
            mocked.when(io.github.carlos_emr.CarlosProperties::getInstance).thenReturn(properties);
            assertThat(config.location(context)).endsWith(name);
            assertThat(config.saveIfCurrent(context, " ", "ignored")).isFalse();
            String xml = config.read(context);
            String revision = AnnualReviewConfig.revision(xml);
            assertThat(config.saveIfCurrent(context, revision, xml.replaceFirst("<section_title>", "<section_title>First "))).isTrue();
            assertThat(config.location(context)).isEqualTo(directory.resolve(name).toUri().toString());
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
    void shouldKeepRecordedItemsWithoutActivatingUnselectedRisks_whenRestoringAnAnnualPlan() {
        Path annual = Path.of("src/main/webapp/decision/annualreview");
        String location = annual.resolve("desannualreviewplannerrisk.xml").toUri().toString();
        var riskList = new DesAnnualReviewPlannerRisk();
        Properties configured = riskList.getRiskName(location);
        assertThat(riskList.doStuff(location)).contains("name=\"risk_Fall\"", "name=\"risk_OA\"");
        var checklist = new DesAnnualReviewPlannerChecklist();
        String checklistLocation = annual.resolve("desannualreviewplannerriskchecklist.xml").toUri().toString();
        assertThat(checklist.doStuff(checklistLocation, PlannerSelections.annualReview(configured, null)))
                .contains("checklist_0299901_done", "checklist_0200701_na", "checklist_0200801_done");

        var plan = new DesAnnualReviewPlan();
        plan.setRiskContent("<risk_Fall>checked</risk_Fall>");
        plan.setChecklistContent("<checklist_0200701_na>checked</checklist_0200701_na>");
        Properties selected = PlannerSelections.annualReview(configured, plan);
        assertThat(selected).containsKey("Fall").doesNotContainKeys("OA", "CHF");
        assertThat(checklist.doStuff(checklistLocation, selected))
                .contains("checklist_0299901_done", "checklist_0200701_na")
                .doesNotContain("checklist_0200801_done");

        plan.setRiskContent("");
        plan.setChecklistContent("<checklist_0299901_done>checked</checklist_0299901_done>");
        assertThat(checklist.doStuff(checklistLocation, PlannerSelections.annualReview(configured, plan)))
                .contains("checklist_0299901_done")
                .doesNotContain("checklist_0299902_done", "checklist_0200701_na");
    }

    @Test
    void shouldShowRoutineAndApplicableItems_whenOpeningOrPrintingBundledAnnualPlans() {
        Path annual = Path.of("src/main/webapp/decision/annualreview");
        Properties risks = new DesAnnualReviewPlannerRisk().getRiskName(
                annual.resolve("desannualreviewplannerrisk.xml").toUri().toString());
        String location = annual.resolve("desannualreviewplannerriskchecklist.xml").toUri().toString();
        var saved = new DesAnnualReviewPlan();
        saved.setRiskContent("<risk_Cog_intact>checked</risk_Cog_intact>");
        saved.setChecklistContent("");
        for (var plan : new DesAnnualReviewPlan[]{null, saved}) {
            var male = PlannerSelections.annualReview(risks, plan, 68, "M");
            var female = PlannerSelections.annualReview(risks, plan, 68, "f");
            assertThat(new DesAnnualReviewPlannerChecklist().doStuff(location, male))
                    .contains("0300301_done", "0399901_done", "0799902_done", "0399701_done", "0399702_done",
                            "0599601_done", "0699905_done", "0699909_done", "0699910_done")
                    .doesNotContain("0399801_done", "0399802_done", "0699904_done", "0899801_done");
            assertThat(new DesAnnualReviewPlannerChecklist().doStuff(location, female))
                    .contains("0300301_done", "0399901_done", "0799902_done", "0399801_done", "0399802_done",
                            "0699904_done", "0899801_done")
                    .doesNotContain("0399701_done", "0399702_done", "0599601_done", "0699905_done",
                            "0699909_done", "0699910_done");
        }
        assertThat(PlannerSelections.annualReview(risks, saved, 70, "M")).containsKey("997").doesNotContainKey("996");
        assertThat(PlannerSelections.annualReview(risks, saved, 85, null)).containsKeys("999", "All")
                .doesNotContainKeys("998", "997", "996");
        assertThat(PlannerSelections.annualReview(risks, saved, 86, "M")).doesNotContainKeys("999", "997");
        assertThat(PlannerSelections.annualReview(risks, saved, 64, "F")).doesNotContainKeys("999", "998");
    }

    @Test
    void shouldKeepTheOldFile_whenAnAnnualReviewStructureIsInvalid() throws Exception {
        Path target = directory.resolve("checklist.xml");
        String xml = "<checklist><section number='1'><risk riskname='Fall'><item clname='one'>"
                + "<font color='red'>Note</font></item></risk></section></checklist>";
        AnnualReviewConfig.CHECKLIST.save(xml, target);
        String original = Files.readString(target);
        for (String invalid : new String[] {
                "<checklist/>", "<?test unwanted?>" + xml, xml.replace("number='1'", ""),
                xml.replace("clname='one'", "clname='a b'"), xml.replace("red", "x".repeat(65)),
                xml.replace("<risk ", "unexpected <risk "), xml.replace("<font", "<font xmlns='urn:test'"),
                xml.replace("Note", "<b>".repeat(14) + "Note" + "</b>".repeat(14)),
                xml.replace("Note", "<unexpected/>")}) {
            assertThatThrownBy(() -> AnnualReviewConfig.CHECKLIST.save(invalid, target))
                    .isInstanceOf(InvalidConfigurationException.class);
            assertThat(Files.readString(target)).isEqualTo(original);
        }
    }

    @Test
    void shouldRoundTripNamedEntriesOnlyInRiskSections_whenEditingLegacyConfigurations() throws Exception {
        Path target = directory.resolve("risk.xml");
        String entry = "<entry name='score' href='score.html'>Score</entry>";
        String xml = "<riskFactors><section>" + entry + "</section></riskFactors>";
        AnnualReviewConfig.RISK.save(xml, target);
        String saved = Files.readString(target);
        AnnualReviewConfig.RISK.save(saved, target);
        assertThat(new DesAnnualReviewPlannerRisk().doStuff(target.toUri().toString()))
                .contains("risk_score", "Score", "href='score.html'");
        String score = "5'7\" & <6";
        var renderer = new DesAnnualReviewPlannerRisk();
        String form = renderer.doStuff(target.toUri().toString(), java.util.Map.of("risk_score", score));
        assertThat(org.jsoup.Jsoup.parse(form).select("input[name=risk_score]").val()).isEqualTo(score);
        assertThat(renderer.doStuff(target.toUri().toString())).contains("value=''");
        for (String invalid : new String[] {xml.replace("name='score'", ""), xml.replace("score'", "bad name'"),
                xml.replace("score.html", "unsupported:example"), xml.replace("entry", "unknown"),
                xml.replace("Score", "<b>Score</b>")}) {
            assertThatThrownBy(() -> AnnualReviewConfig.RISK.save(invalid, target))
                    .isInstanceOf(InvalidConfigurationException.class);
        }
        String checklist = "<checklist><section number='1'>" + entry + "</section></checklist>";
        assertThatThrownBy(() -> AnnualReviewConfig.CHECKLIST.save(checklist, target))
                .isInstanceOf(InvalidConfigurationException.class);
        assertThat(Files.readString(target)).isEqualTo(saved);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"var/lib/carlos-emr/CarlosDocument/carlos",
            "var/lib/CarlosDocument/carlos", "opt/clinic"})
    void shouldPersistOverridesOutsideUploadsAndApplication_whenDeployed(String installation) throws Exception {
        Path storage = Files.createDirectories(directory.resolve(installation));
        boolean custom = installation.startsWith("opt");
        Path docs = Files.createDirectory(storage.resolve(custom ? "scans" : "document"));
        Path root = storage.resolve(custom ? "planner" : "annual-review-config");
        var properties = org.mockito.Mockito.mock(io.github.carlos_emr.CarlosProperties.class);
        org.mockito.Mockito.when(properties.getProperty("DOCUMENT_DIR")).thenReturn(docs.toString());
        if (custom) org.mockito.Mockito.when(properties.getProperty("ANNUAL_REVIEW_CONFIG_DIR")).thenReturn(root.toString());
        var context = new org.springframework.mock.web.MockServletContext("src/main/webapp",
                new org.springframework.core.io.FileSystemResourceLoader());
        try (var mocked = org.mockito.Mockito.mockStatic(io.github.carlos_emr.CarlosProperties.class)) {
            mocked.when(io.github.carlos_emr.CarlosProperties::getInstance).thenReturn(properties);
            var config = AnnualReviewConfig.RISK;
            String name = "desannualreviewplannerrisk.xml";
            Files.writeString(docs.resolve(name), "ignored");
            String original = config.read(context);
            assertThat(original).contains("<riskFactors");
            assertThat(config.saveIfCurrent(context, AnnualReviewConfig.revision(original), original)).isTrue();
            assertThat(config.location(context)).isEqualTo(root.resolve(name).toUri().toString());
            assertThat(config.read(context)).isEqualTo(Files.readString(root.resolve(name)));
            assertThat(Files.readString(docs.resolve(name))).isEqualTo("ignored");
        }
    }

    @Test
    void shouldRefuseOverlappingOrLinkedConfiguration_whenSelectingStorage() throws Exception {
        Path docs = Files.createDirectory(directory.resolve("scans"));
        Path incoming = Files.createDirectory(directory.resolve("incoming"));
        Path web = Files.createDirectory(directory.resolve("application"));
        Path link = Files.createSymbolicLink(directory.resolve("alias"), docs);
        var context = org.mockito.Mockito.mock(jakarta.servlet.ServletContext.class);
        org.mockito.Mockito.when(context.getRealPath("/")).thenReturn(web.toString());
        var properties = org.mockito.Mockito.mock(io.github.carlos_emr.CarlosProperties.class);
        org.mockito.Mockito.when(properties.getProperty("DOCUMENT_DIR")).thenReturn(docs.toString());
        org.mockito.Mockito.when(properties.getProperty("INCOMINGDOCUMENT_DIR")).thenReturn(incoming.toString());
        try (var mocked = org.mockito.Mockito.mockStatic(io.github.carlos_emr.CarlosProperties.class)) {
            mocked.when(io.github.carlos_emr.CarlosProperties::getInstance).thenReturn(properties);
            for (Path path : java.util.List.of(docs, docs.resolve("review"), incoming, web, directory, link,
                    Path.of("relative"))) {
                org.mockito.Mockito.when(properties.getProperty("ANNUAL_REVIEW_CONFIG_DIR")).thenReturn(path.toString());
                assertThatThrownBy(() -> AnnualReviewConfig.RISK.read(context)).isInstanceOf(java.io.IOException.class);
                assertThatThrownBy(() -> AnnualReviewConfig.RISK.saveIfCurrent(context, "revision", "xml"))
                        .isInstanceOf(java.io.IOException.class);
            }
        }
    }

    @Test
    void shouldRejectAnAbsentBundledConfiguration() {
        var context = org.mockito.Mockito.mock(jakarta.servlet.ServletContext.class);
        assertThatThrownBy(() -> AnnualReviewConfig.CHECKLIST.read(context)).isInstanceOf(java.io.IOException.class);
    }
}

/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.decision;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Verifies structured XML parsing for the annual-review and antenatal planners.
 *
 * @since 2027-01-01
 */
@Tag("unit")
@Tag("decision")
@DisplayName("Structured planner XML reader")
class PlannerXmlReaderUnitTest {

    @TempDir
    Path directory;

    @Test
    @DisplayName("should parse risk rows, restore entry values, and drop unsafe links")
    void shouldParseRisks_withSavedValuesAndSafeLinks() throws Exception {
        Path risk = directory.resolve("risks.xml");
        Files.writeString(risk, """
                <riskFactors><section>
                  <section_title>FAKE Risks</section_title>
                  <subsection><subsection_title>Sub</subsection_title>
                    <heading>Heading</heading>
                    <risk name="r1" href="javascript:alert(1)">Unsafe link</risk>
                    <risk name="r2" href="https://example.test/info">Safe link</risk>
                    <entry name="e1" href="ar1risk_99_12.htm">Score</entry>
                  </subsection>
                </section></riskFactors>
                """);

        PlannerXmlReader.RiskListResult result = PlannerXmlReader.readRisks(
                risk.toUri().toString(), Map.of("risk_e1", "5'7\" < 6"), "RISK_ERR");

        assertThat(result.error()).isNull();
        assertThat(result.riskNames()).containsKeys("r1", "r2", "e1");
        assertThat(result.rows()).extracting(PlannerRiskRow::kind).containsExactly(
                PlannerRiskRow.Kind.SECTION_TITLE,
                PlannerRiskRow.Kind.SUBSECTION_TITLE,
                PlannerRiskRow.Kind.HEADING,
                PlannerRiskRow.Kind.RISK,
                PlannerRiskRow.Kind.RISK,
                PlannerRiskRow.Kind.ENTRY);
        assertThat(result.rows().get(3).href()).isNull();
        assertThat(result.rows().get(4).href()).isEqualTo("https://example.test/info");
        assertThat(result.rows().get(5).value()).isEqualTo("5'7\" < 6");
    }

    @Test
    @DisplayName("should filter annual checklist items and sanitize inline font styles")
    void shouldParseAnnualChecklist_byActiveRiskAndSavedItem() throws Exception {
        Path checklist = directory.resolve("annual-checklist.xml");
        Files.writeString(checklist, """
                <checklist><section number="2"><section_title>Assessment</section_title>
                  <risk riskname="Fall">
                    <item clname="one"><font color="red" size="2" face="Arial;background:url(x)"><b><i>Fall</i></b></font></item>
                  </risk>
                  <risk riskname="OA">
                    <item clname="two"><a href="javascript:alert(1)">OA item</a></item>
                    <item clname="three">Hidden item</item>
                  </risk>
                </section></checklist>
                """);
        Properties selected = new Properties();
        selected.setProperty("Fall", "checked");
        selected.setProperty("item:checklist_two_na", "checked");

        PlannerXmlReader.AnnualChecklistResult result = PlannerXmlReader.readAnnualChecklist(
                checklist.toUri().toString(), selected);

        assertThat(result.error()).isNull();
        assertThat(result.sections()).singleElement().satisfies(section -> {
            assertThat(section.heading()).isEqualTo("2. Assessment");
            assertThat(section.items()).hasSize(2);
            PlannerInlineSegment first = section.items().get(0).segments().get(0);
            assertThat(first.text()).isEqualTo("Fall");
            assertThat(first.bold()).isTrue();
            assertThat(first.italic()).isTrue();
            assertThat(first.style()).isEqualTo("color: red; font-size: small");
            assertThat(section.items().get(1).segments().get(0).href()).isNull();
        });
    }

    @Test
    @DisplayName("should compute antenatal week dates and fail cleanly on malformed week numbers")
    void shouldComputeAntenatalWeeks_byEstimatedDeliveryDate() throws Exception {
        Path checklist = directory.resolve("antenatal-checklist.xml");
        Files.writeString(checklist, """
                <checklist>
                  <recommendations><item>FAKE intro</item></recommendations>
                  <week number="0"><item name="w0" checkbox="yes">Initial</item></week>
                  <week number="40"><item name="w40" checkbox="yes" risk="r1"><font color="blue">Due</font></item></week>
                </checklist>
                """);
        Properties selected = new Properties();
        selected.setProperty("r1", "checked");

        PlannerXmlReader.AntenatalChecklistResult result = PlannerXmlReader.readAntenatalChecklist(
                checklist.toUri().toString(), "2026-10-08", selected);

        assertThat(result.error()).isNull();
        assertThat(result.weeks()).hasSize(3);
        assertThat(result.weeks().get(0).heading()).isNull();
        assertThat(result.weeks().get(1).heading()).isEqualTo("Initial Assessment - Week 0");
        assertThat(result.weeks().get(2).heading()).isEqualTo("October 8, 2026 - Week 40");
        assertThat(result.weeks().get(2).items().get(0).riskHighlighted()).isTrue();
        assertThat(result.weeks().get(2).items().get(0).doneFieldName()).isEqualTo("checklist_w40d");

        Files.writeString(checklist, "<checklist><week number=\"abc\"><item>Bad</item></week></checklist>");
        PlannerXmlReader.AntenatalChecklistResult invalid = PlannerXmlReader.readAntenatalChecklist(
                checklist.toUri().toString(), "2026-10-08", selected);
        assertThat(invalid.error()).isEqualTo("Error: unable to parse the checklist xml file");
    }
}

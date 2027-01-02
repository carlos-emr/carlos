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
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

package io.github.carlos_emr.carlos.encounter.oscarMeasurements;

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.MeasurementDropdownOptions;
import io.github.carlos_emr.carlos.utility.XmlUtils;

import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlNamespace;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the wiring of the Asthma Action Plan (AACP) Provided/Revised/Reviewed dropdown
 * (issue #3893, OntarioMD DE16.098) across the flowsheet, the Flyway migration that moves the
 * existing AACP row, the Add Measurement page that must keep legacy Yes/No readings visible, and
 * the Health Tracker card that must offer the three choices instead of a free-text input.
 */
@Tag("unit")
@Tag("fast")
@Tag("measurement")
@Tag("regression")
class AsthmaActionPlanDropdownRegressionTest {

    private static final String ASTHMA_FLOWSHEET =
            "/oscar/encounter/oscarMeasurements/flowsheets/omdAsthmaFlowsheet.xml";
    private static final Path AACP_MIGRATION = Path.of("database", "mysql", "migration", "common",
            "V1.0.33__aacp_provided_revised_reviewed_validation.sql");
    private static final Path ADD_MEASUREMENT_JSP = Path.of("src", "main", "webapp", "WEB-INF", "jsp",
            "encounter", "oscarMeasurements", "AddMeasurementData.jsp");
    private static final Path ADD_MEASUREMENT_ASSEMBLER = Path.of("src", "main", "java", "io", "github", "carlos_emr",
            "carlos", "encounter", "oscarMeasurements", "pageUtil", "CarlosAddMeasurementDataViewModelAssembler.java");
    private static final Path ADD_MEASUREMENT_JS = Path.of("src", "main", "webapp", "js", "encounter", "flowsheet",
            "carlosAddMeasurementData.js");
    private static final Path HEALTH_TRACKER_JSPF = Path.of("src", "main", "webapp", "WEB-INF", "jsp",
            "encounter", "oscarMeasurements", "HealthTrackerPage.jspf");

    @Test
    @DisplayName("should label the AACP value as Plan and declare the Provided/Revised/Reviewed rule")
    void shouldDeclarePlanLabelAndRule_forAacpFlowsheetItem() throws Exception {
        XmlElement root;
        try (InputStream in = getClass().getResourceAsStream(ASTHMA_FLOWSHEET)) {
            assertThat(in).isNotNull();
            root = XmlUtils.createSecureXmlTreeParser().parse(in).getRootElement();
        }

        // Items may sit under <header> groups, so search the whole document.
        XmlElement item = null;
        for (XmlElement candidate : root.getDescendants("item", XmlNamespace.NONE)) {
            if ("AACP".equals(candidate.getAttributeValue("measurement_type"))) {
                item = candidate;
                break;
            }
        }
        assertThat(item).as("AACP flowsheet item").isNotNull();
        assertThat(item.getAttributeValue("value_name")).isEqualTo("Plan");

        XmlElement rule = root.getChildren("measurement").stream()
                .filter(e -> "AACP".equals(e.getAttributeValue("type")))
                .findFirst()
                .orElseThrow()
                .getChild("validationRule");
        assertThat(rule.getAttributeValue("name")).isEqualTo("Provided/Revised/Reviewed");
        assertThat(rule.getAttributeValue("regularExp")).isEqualTo("Provided|Revised|Reviewed");
    }

    @Test
    @DisplayName("should point AACP at the new rule deterministically and keep customized instructions")
    void shouldGuardEveryStatement_forAacpMigration() throws Exception {
        String sql = Files.readString(AACP_MIGRATION, StandardCharsets.UTF_8);

        assertThat(sql)
                .contains("INSERT INTO `validations` (`name`, `regularExp`)")
                .contains("WHERE NOT EXISTS (")
                .contains("ORDER BY `id`")
                .contains("AND `measuringInstruction` = 'Yes/No';");
    }

    @Test
    @DisplayName("should render a legacy stored value as an encoded, selected, disabled option")
    void shouldRenderLegacyValue_asEncodedDisabledOption() throws Exception {
        String assembler = Files.readString(ADD_MEASUREMENT_ASSEMBLER, StandardCharsets.UTF_8);
        String jsp = Files.readString(ADD_MEASUREMENT_JSP, StandardCharsets.UTF_8);

        assertThat(assembler)
                .contains("MeasurementDropdownOptions.forValidation(validations)")
                .contains("legacyValue = MeasurementDropdownOptions.isLegacyValue(rawOptions, val);");
        assertThat(jsp)
                .contains("<c:if test=\"${row.legacyValue}\">")
                .contains("<option value=\"${carlos:forHtmlAttribute(row.textValue)}\" selected=\"selected\" disabled=\"disabled\"><carlos:encode value=\"${row.textValue}\"/></option>");
    }

    private static final Path HEALTH_TRACKER_ASSEMBLER = Path.of("src", "main", "java", "io", "github", "carlos_emr",
            "carlos", "encounter", "oscarMeasurements", "pageUtil", "CarlosHealthTrackerViewModelAssembler.java");

    @Test
    @DisplayName("should render a slash-named rule such as AACP as one radio per option on the tracker")
    void shouldRenderChoiceRadios_forProvidedRevisedReviewedOnHealthTracker() throws Exception {
        String assembler = Files.readString(HEALTH_TRACKER_ASSEMBLER, StandardCharsets.UTF_8);
        String jspf = Files.readString(HEALTH_TRACKER_JSPF, StandardCharsets.UTF_8);

        // The assembler derives the choices from the rule name through the same helper the Add
        // Measurement page uses, and only for rules the Yes/No and Review branches did not claim,
        // so Provided/Revised/Reviewed no longer falls through to the free-text input.
        assertThat(assembler)
                .contains("import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util"
                        + ".MeasurementDropdownOptions;")
                .contains("List<String> rawChoices = (yesNo || reviewOnly)")
                .contains(": MeasurementDropdownOptions.forValidationName(validationName);")
                .contains("inputKind = \"choice\";");

        assertThat(jspf)
                .contains("<c:when test=\"${card.inputKind == 'choice'}\">")
                .contains("<c:forEach items=\"${card.choiceOptions}\" var=\"choice\">")
                .contains("value=\"${carlos:forHtmlAttribute(choice.label)}\"")
                .contains("name=\"${carlos:forHtmlAttribute(card.fieldName)}\"")
                .contains("id=\"${carlos:forHtmlAttribute(choice.domId)}\"")
                .contains("<label class=\"form-check-label\" for=\"${carlos:forHtmlAttribute(choice.domId)}\"><carlos:encode value=\"${choice.label}\"/></label>");

        // The choice branch must sit before the free-text fallback, which stays for everything else.
        int choiceBranch = jspf.indexOf("<c:when test=\"${card.inputKind == 'choice'}\">");
        int freeTextBranch = jspf.indexOf("placeholder=\"Enter Data\"");
        assertThat(choiceBranch).isPositive();
        assertThat(freeTextBranch).isGreaterThan(choiceBranch);

        // And the helper does yield the three allowed AACP answers for that rule name.
        assertThat(MeasurementDropdownOptions.forValidationName("Provided/Revised/Reviewed"))
                .containsExactly("Provided", "Revised", "Reviewed");
    }

    @Test
    @DisplayName("should not submit or re-save a legacy value, and say so on the page")
    void shouldNotResubmitLegacyValue_whenShownForReference() throws Exception {
        String jsp = Files.readString(ADD_MEASUREMENT_JSP, StandardCharsets.UTF_8);
        String assembler = Files.readString(ADD_MEASUREMENT_ASSEMBLER, StandardCharsets.UTF_8);
        String script = Files.readString(ADD_MEASUREMENT_JS, StandardCharsets.UTF_8);

        assertThat(jsp).doesNotContain("type=\"hidden\" name=\"inputValue-")
                .contains("<span class=\"legacyValueNote\" id=\"legacyValueNote-${carlos:forHtmlAttribute(row.rowIndex)}\">"
                        + "Recorded under an earlier option list; shown for reference only and not saved again.</span>")
                .contains("<input type=\"hidden\" name=\"deleteCheckbox\" id=\"deleteCheck\"")
                .contains("<input type=\"hidden\" name=\"demographicNo\"")
                .contains("<input type=\"submit\" name=\"delete\" value=\"Delete\" id=\"deleteButton\"/>");
        assertThat(assembler).contains("saveAction = \"/encounter/oscarMeasurements/DeleteData\";");
        assertThat(script)
                .doesNotContain("Array.from(f.elements).forEach(function(el) { el.disabled = true; });")
                .contains("var isDataControl = /^(input|select|textarea|button)$/i.test(el.tagName) && el.type !== 'hidden';")
                .contains("if (isDataControl && el.id !== 'deleteButton') {");
    }
}

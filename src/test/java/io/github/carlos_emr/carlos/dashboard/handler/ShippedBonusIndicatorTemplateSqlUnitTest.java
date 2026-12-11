/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.dashboard.handler;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.w3c.dom.Document;

import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.dashboard.query.Parameter;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * Pins the corrected SQL of the shipped Ontario bonus indicator templates (#7154 D8).
 * <p>
 * The text checks read the raw template with all whitespace removed, so they hold however the
 * XML is indented. The bound-query check runs the real {@link IndicatorQueryHandler} so it proves
 * what JDBC receives, not only what the file says.
 *
 * @since 2026-12-10
 */
@DisplayName("Shipped Ontario bonus indicator template SQL")
@Tag("unit")
@Tag("dashboard")
class ShippedBonusIndicatorTemplateSqlUnitTest extends CarlosUnitTestBase {

    private static final Path TEMPLATE_DIR = Paths.get("src", "main", "resources", "indicatorXMLTemplates");
    private static final String PROVIDER_NO = "999998";
    private static final Pattern NESTED_DATE_ADD_INTERVAL = Pattern.compile("INTERVAL\\s+DATE_ADD\\(");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    @BeforeEach
    void registerHandlerBeans() {
        registerMock(DashboardManager.class, Mockito.mock(DashboardManager.class));
        registerMock(DemographicExtDao.class, Mockito.mock(DemographicExtDao.class));
    }

    @Test
    @DisplayName("should join the latest bill on its header id and group by patient in the childhood drill-down")
    void shouldJoinLatestBillOnHeaderId_forChildhoodImmunizationBonus() throws Exception {
        String sql = compactText("childhood_immunization_bonus.xml");

        assertThat(sql).contains("ON(boc2.id=boi.ch1_id)");
        assertThat(sql).contains("GROUPBYboc2.demographic_no");
        assertThat(sql).doesNotContain("boc2.id=boi.id)");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"breast_cancer_bonus.xml", "cervical_cancer_bonus.xml", "colorectal_cancer_bonus.xml"})
    @DisplayName("should test a dx exclusion by presence, not by comparing the code with a number")
    void shouldNotCompareDxCodeNumerically_forScreeningBonusTemplates(String template) throws Exception {
        String sql = compactText(template);

        assertThat(sql).doesNotContain("IFNULL(dxr.dxresearch_code,-1)>0");
        assertThat(sql).doesNotContain("IFNULL(dxr.dxresearch_code,-1)ASdxexclusion");
        assertThat(sql).contains("IF(dxr.dxresearch_codeISNULL,0,1)ASdxexclusion");
        // One in the status display column and one in the drill-down select.
        assertThat(count(sql, "ORdxr.dxresearch_codeISNOTNULL")).isEqualTo(2);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "breast_cancer_bonus.xml | fin.mam>0 | fin.dxexclusion>0ORfin.bexclusionLIKE${exclusionCode}",
            "cervical_cancer_bonus.xml | fin.pap>0 | fin.refused=2ORfin.dxexclusion>0ORfin.bexclusionLIKE${exclusionCode}",
            "colorectal_cancer_bonus.xml | fin.colo>0ORfin.fobt>0ORfin.fobtm>0"
                    + " | fin.refused=2ORfin.dxexclusion>0ORfin.bexclusionLIKE${exclusionCode}"
    })
    @DisplayName("should count each patient once, so Eligible and Ineligible add up to the patient count")
    void shouldCountEachPatientOnce_forScreeningBonusIndicators(String template, String screened, String excluded)
            throws Exception {
        String sql = WHITESPACE.matcher(load(template).getIndicatorQuery()).replaceAll("");
        String eligible = "(" + screened + ")ANDNOT(" + excluded + ")";

        // The old arithmetic subtracted every excluded patient from the screened count and added
        // them to the unscreened count, so an excluded patient with no test was counted twice.
        assertThat(sql).doesNotContain("))-SUM(IF(");
        assertThat(sql).doesNotContain("))+SUM(IF(");
        assertThat(sql).contains("IF(COUNT(fin.patient)>0,SUM(IF(" + eligible + ",1,0)),0)AS\"%Eligible\"");
        assertThat(sql).contains("IF(COUNT(fin.patient)>0,SUM(IF(" + eligible + ",0,1)),0)AS\"%Ineligible\"");
    }

    @Test
    @DisplayName("should never nest a DATE_ADD inside an INTERVAL in a shipped template")
    void shouldNotNestDateAddInInterval_forShippedTemplates() throws Exception {
        List<String> offenders;
        try (Stream<Path> files = Files.list(TEMPLATE_DIR)) {
            offenders = files.filter(p -> p.getFileName().toString().endsWith(".xml"))
                    .filter(p -> NESTED_DATE_ADD_INTERVAL.matcher(read(p)).find())
                    .map(p -> p.getFileName().toString())
                    .sorted()
                    .toList();
        }

        assertThat(offenders).as("templates with INTERVAL DATE_ADD(").isEmpty();
    }

    @Test
    @DisplayName("should bind the colorectal dx exclusions as LIKE patterns in the indicator query")
    void shouldBindColorectalExclusionsAsLikePatterns_whenBuildingBoundQuery() throws Exception {
        IndicatorTemplateXML xml = load("colorectal_cancer_bonus.xml");
        IndicatorQueryHandler handler = new IndicatorQueryHandler();
        handler.setParameters(xml.getIndicatorParameters());
        handler.setRanges(xml.getIndicatorRanges());

        AbstractQueryHandler.BoundQuery bound = handler.buildBoundQuery(xml.getIndicatorQuery());

        assertThat(bound.parameters()).contains("555%", "556%", "V1005");
        String sql = collapse(bound.sql());
        assertThat(sql).contains(
                "dxr.dxresearch_code LIKE ? OR dxr.dxresearch_code LIKE ? OR dxr.dxresearch_code LIKE ?");
        assertThat(sql).doesNotContain("dxr.dxresearch_code IN");
    }

    @Test
    @DisplayName("should bind the colorectal dx exclusions as LIKE patterns in the drill-down query too")
    void shouldBindColorectalExclusionsAsLikePatterns_whenBuildingDrilldownQuery() throws Exception {
        IndicatorTemplateXML xml = load("colorectal_cancer_bonus.xml");
        DrilldownQueryHandler handler = new DrilldownQueryHandler();
        handler.setColumns(xml.getDrilldownDisplayColumns());
        handler.setParameters(xml.getDrilldownParameters(null));
        handler.setRanges(xml.getDrilldownRanges());

        AbstractQueryHandler.BoundQuery bound = handler.buildBoundQuery(xml.getDrilldownQuery());

        assertThat(bound.parameters()).contains("555%", "556%", "V1005");
        String sql = collapse(bound.sql());
        assertThat(sql).contains(
                "dxr.dxresearch_code LIKE ? OR dxr.dxresearch_code LIKE ? OR dxr.dxresearch_code LIKE ?");
        assertThat(sql).doesNotContain("dxr.dxresearch_code IN");
        assertThat(sql).doesNotContain("${");
    }

    @Test
    @DisplayName("should give the colonoscopy Sept 30 column the same grace-period date as the FOBT branches")
    void shouldUseGracePeriodDate_forColorectalColonoscopySept30() throws Exception {
        String sql = compactText("colorectal_cancer_bonus.xml");
        String graceDate = "DATE_ADD(${upperLimit.date},INTERVAL${graceperiod}MONTH)";

        // Display column and drill-down select, one per section, for each of the three branches.
        assertThat(count(sql, "DATEDIFF(" + graceDate + ",DATE(COLO.prevention_date))")).isEqualTo(2);
        assertThat(count(sql, "DATEDIFF(" + graceDate + ",DATE(FOBT.prevention_date))")).isEqualTo(2);
        assertThat(count(sql, "DATEDIFF(" + graceDate + ",DATE(FOBTM.dateObserved))")).isEqualTo(2);
    }

    @ParameterizedTest(name = "{0} {1}")
    // The values keep their SQL single quotes, so the CSV quote character is the double quote.
    @CsvSource(quoteCharacter = '"', value = {
            "breast_cancer_bonus.xml, dxexclusion, 'V4571'",
            "cervical_cancer_bonus.xml, dxexclusion, 'V4577'",
            "colorectal_cancer_bonus.xml, dxexclusionCrohn, '555%'",
            "colorectal_cancer_bonus.xml, dxexclusionColitis, '556%'",
            "colorectal_cancer_bonus.xml, dxexclusionHistory, 'V1005'",
            "breast_cancer_bonus.xml, exclusionCode, 'Q141A'",
            "cervical_cancer_bonus.xml, exclusionCode, 'Q140A'",
            "colorectal_cancer_bonus.xml, exclusionCode, 'Q142A'"
    })
    @DisplayName("should keep the shipped clinical codes in both sections")
    void shouldKeepShippedClinicalCodes_forBonusTemplates(String template, String parameterId, String value)
            throws Exception {
        IndicatorTemplateXML xml = load(template);

        assertThat(valueOf(xml.getIndicatorParameters(), parameterId)).isEqualTo(value);
        assertThat(valueOf(xml.getDrilldownParameters(null), parameterId)).isEqualTo(value);
    }

    @Test
    @DisplayName("should keep the childhood immunization service and tracking codes")
    void shouldKeepServiceAndTrackingCodes_forChildhoodImmunizationBonus() throws Exception {
        IndicatorTemplateXML xml = load("childhood_immunization_bonus.xml");

        assertThat(valueOf(xml.getDrilldownParameters(null), "serviceCode"))
                .isEqualTo("G538A,G539A,G688A,G689A,G840A,G841A,G844A,G845A,G846A,G848A");
        assertThat(valueOf(xml.getDrilldownParameters(null), "trackingCode")).isEqualTo("'Q132A'");
    }

    private static String valueOf(List<Parameter> parameters, String id) {
        return parameters.stream()
                .filter(p -> id.equals(p.getId()))
                .map(p -> String.join(",", p.getValue()))
                .findFirst()
                .orElse(null);
    }

    private static int count(String text, String needle) {
        int found = 0;
        for (int at = text.indexOf(needle); at >= 0; at = text.indexOf(needle, at + needle.length())) {
            found++;
        }
        return found;
    }

    private static String compactText(String template) {
        return WHITESPACE.matcher(read(TEMPLATE_DIR.resolve(template))).replaceAll("");
    }

    private static String collapse(String sql) {
        return WHITESPACE.matcher(sql).replaceAll(" ");
    }

    private static String read(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read template " + path.getFileName(), e);
        }
    }

    private static IndicatorTemplateXML load(String template) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        Document document;
        try (InputStream in = Files.newInputStream(TEMPLATE_DIR.resolve(template))) {
            document = factory.newDocumentBuilder().parse(in);
        }
        IndicatorTemplateXML xml = new IndicatorTemplateXML(document);
        // Stands in for the logged-in provider alias so no LoggedInInfo is needed.
        xml.setProviderNo(PROVIDER_NO);
        return xml;
    }
}

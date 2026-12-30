/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
        assertThat(sql).contains("IF(DX.demographic_noISNULL,0,1)ASdxexclusion");
        // One in the status display column and one in the drill-down select.
        assertThat(count(sql, "ORDX.demographic_noISNOTNULL")).isEqualTo(2);
        assertThat(count(sql, "IFNULL(dxr.status,'A')!='D'")).isEqualTo(2);
        assertThat(count(sql, "THEN'Ineligible'")).isEqualTo(2);
        // Both status CASE expressions must test exclusions before any completed-test result.
        assertThat(sql.indexOf("THEN'Ineligible'")).isLessThan(sql.indexOf("THEN'Eligible'"));
        assertThat(sql.lastIndexOf("THEN'Ineligible'")).isLessThan(sql.lastIndexOf("THEN'Eligible'"));
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "breast_cancer_bonus.xml | fin.mam>0ANDfin.refusedIN(0,3) | fin.refused=2ORfin.dxexclusion>0ORfin.bexclusionLIKE${exclusionCode}",
            "cervical_cancer_bonus.xml | fin.pap>0ANDfin.refusedIN(0,3) | fin.refused=2ORfin.dxexclusion>0ORfin.bexclusionLIKE${exclusionCode}",
            "colorectal_cancer_bonus.xml | (fin.colo>0ANDfin.coloRefusedIN(0,3))OR(fin.fobt>0ANDfin.fobtRefusedIN(0,3))ORfin.fobtm>0"
                    + " | fin.coloRefused=2ORfin.fobtRefused=2ORfin.dxexclusion>0ORfin.bexclusionLIKE${exclusionCode}"
    })
    @DisplayName("should count each patient once at most, and an excluded patient in neither column")
    void shouldCountEachPatientOnce_forScreeningBonusIndicators(String template, String screened, String excluded)
            throws Exception {
        String sql = WHITESPACE.matcher(load(template).getIndicatorQuery()).replaceAll("");
        String eligible = "(" + screened + ")ANDNOT(" + excluded + ")";
        // The coverage rate of the bonus takes excluded patients out of the target population.
        String ineligible = "NOT(" + screened + ")ANDNOT(" + excluded + ")";

        // The old arithmetic subtracted every excluded patient from the screened count and added
        // them to the unscreened count, so an excluded patient with no test was counted twice.
        assertThat(sql).doesNotContain("))-SUM(IF(");
        assertThat(sql).doesNotContain("))+SUM(IF(");
        assertThat(sql).contains("IF(COUNT(fin.patient)>0,SUM(IF(" + eligible + ",1,0)),0)AS\"%Eligible\"");
        assertThat(sql).contains("IF(COUNT(fin.patient)>0,SUM(IF(" + ineligible + ",1,0)),0)AS\"%Ineligible\"");
    }

    @ParameterizedTest(name = "{0} {1} {2}")
    @CsvSource({
            "breast_cancer_bonus.xml, 0, A, Ineligible",
            "breast_cancer_bonus.xml, 0, D, Eligible",
            "breast_cancer_bonus.xml, 1, D, Refused",
            "breast_cancer_bonus.xml, 3, A, Ineligible",
            "breast_cancer_bonus.xml, 3, D, Eligible",
            "cervical_cancer_bonus.xml, 0, D, Eligible",
            "cervical_cancer_bonus.xml, 1, D, Refused",
            "cervical_cancer_bonus.xml, 3, D, Eligible",
            "colorectal_cancer_bonus.xml, 0, D, Eligible",
            "colorectal_cancer_bonus.xml, 1, D, Refused",
            "colorectal_cancer_bonus.xml, 3, D, Eligible"
    })
    void shouldAgreeOnCompletedScreening_whenTestAndRegistryStatesVary(
            String template, int refused, String diagnosisStatus, String expected) throws Exception {
        IndicatorTemplateXML xml = load(template);
        boolean colorectal = template.startsWith("colorectal");
        String diagnosis = colorectal ? "V1005" : template.startsWith("breast") ? "V4571" : "V4577";
        String alias = colorectal ? "COLO" : template.startsWith("breast") ? "MAM" : "PAP";

        // Execute the actual template's CASE and summary predicate over isolated synthetic rows.
        // Both dates are within the reporting window. A deleted registry entry must not join.
        String summary = collapse(xml.getIndicatorQuery().replaceAll("(?m)--[^\\r\\n]*", ""));
        var predicate = Pattern.compile("SUM\\( IF\\( (.+?), 1, 0\\)").matcher(summary);
        assertThat(predicate.find()).isTrue();
        String condition = predicate.group(1).replace("${exclusionCode}", "'Q141A'");
        String status = xml.getDrilldownDisplayColumns().stream()
                .filter(column -> column.getId().equals("status")).findFirst().orElseThrow().getName()
                .replaceAll("DATE_SUB\\( \\$\\{upperLimit.date}, INTERVAL \\$\\{lowerLimit.date} MONTH *\\)", "DATE '2024-01-01'")
                .replace("${upperLimit.date}", "DATE '2026-03-31'")
                .replace("${exclusionCode}", "'Q141A'");

        try (var connection = java.sql.DriverManager.getConnection("jdbc:h2:mem:;MODE=MySQL", "sa", "");
             var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE dxresearch (demographic_no INT, dxresearch_code VARCHAR(10), status CHAR(1))");
            try (var insert = connection.prepareStatement("INSERT INTO dxresearch VALUES (1, ?, ?)")) {
                insert.setString(1, diagnosis);
                insert.setString(2, diagnosisStatus);
                insert.executeUpdate();
            }
            var registryJoin = Pattern.compile("FROM demographic d (LEFT JOIN .+?) LEFT JOIN").matcher(summary);
            assertThat(registryJoin.find()).isTrue();
            String join = registryJoin.group(1);
            for (String parameter : List.of("dxexclusion", "dxexclusionCrohn", "dxexclusionColitis", "dxexclusionHistory")) {
                String value = valueOf(xml.getIndicatorParameters(), parameter);
                if (value != null) join = join.replace("${" + parameter + "}", value);
            }
            String joins = " FROM (SELECT 1 AS demographic_no) d " + join
                    + " CROSS JOIN (SELECT " + refused + " AS refused, DATE '2025-03-01' AS prevention_date) " + alias
                    + " CROSS JOIN (SELECT CAST(NULL AS VARCHAR) AS service_code, CAST(NULL AS DATE) AS exclusion_date) TRACK";
            if (colorectal) {
                joins += " CROSS JOIN (SELECT CAST(NULL AS INT) AS refused, CAST(NULL AS DATE) AS prevention_date) FOBT"
                        + " CROSS JOIN (SELECT CAST(NULL AS INT) AS id, CAST(NULL AS DATE) AS dateObserved) FOBTM"
                        + " CROSS JOIN (SELECT CAST(NULL AS DATE) AS prevention_date) RECENT";
            }
            try (var rows = statement.executeQuery("SELECT " + status + joins)) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getString(1)).isEqualTo(expected);
            }
            String fields = "1 AS mam, 1 AS pap, 1 AS colo, 0 AS fobt, 0 AS fobtm, "
                    + refused + " AS refused, " + refused + " AS coloRefused, -1 AS fobtRefused, "
                    + "CASE WHEN DX.demographic_no IS NULL THEN 0 ELSE 1 END AS dxexclusion, 'NONE' AS bexclusion";
            try (var rows = statement.executeQuery(
                    "SELECT CASE WHEN " + condition + " THEN 1 ELSE 0 END FROM (SELECT " + fields + joins + ") fin")) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getInt(1)).isEqualTo(expected.equals("Eligible") ? 1 : 0);
            }
        }
    }

    @ParameterizedTest(name = "{0} {1}")
    @CsvSource({
            "breast_cancer_bonus.xml, prevention, MAM",
            "cervical_cancer_bonus.xml, prevention, PAP",
            "colorectal_cancer_bonus.xml, colonoscopy, COLO",
            "colorectal_cancer_bonus.xml, preventionfobt, FOBT"
    })
    @DisplayName("should keep a completed screening when a patient later declines a repeat")
    void shouldKeepCompletedScreening_whenRepeatIsRefused(String template, String parameter, String alias)
            throws Exception {
        IndicatorTemplateXML xml = load(template);
        String placeholder = "${" + parameter + "}";
        try (var connection = java.sql.DriverManager.getConnection("jdbc:h2:mem:;MODE=MySQL", "sa", "");
             var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE preventions (id INT PRIMARY KEY, demographic_no INT, refused INT,"
                    + " prevention_date DATE, deleted INT DEFAULT 0, prevention_type VARCHAR DEFAULT 'SCREEN')");
            statement.execute("CREATE TABLE demographic (demographic_no INT PRIMARY KEY)");
            statement.execute("INSERT INTO demographic VALUES (101), (102), (103), (104), (105)");
            statement.execute("""
                    INSERT INTO preventions (id, demographic_no, refused, prevention_date) VALUES
                    (1, 101, 0, '2025-02-01'), (2, 101, 1, '2026-02-01'),
                    (3, 102, 1, '2026-02-01'),
                    (4, 103, 0, '2025-02-01'), (5, 103, 2, '2025-06-01'), (6, 103, 1, '2026-02-01'),
                    (7, 104, 2, '2025-02-01'), (8, 104, 0, '2025-06-01'), (9, 104, 1, '2026-02-01'),
                    (10, 105, 0, '2022-01-01'), (11, 105, 1, '2026-02-01')
                    """);
            for (String query : List.of(xml.getIndicatorQuery(), xml.getDrilldownQuery())) {
                String normalized = collapse(query.replaceAll("(?m)--[^\\r\\n]*", ""));
                int typeFilter = normalized.indexOf(placeholder, normalized.indexOf("FROM preventions p"));
                assertThat(typeFilter).as("type filter for %s", parameter).isNotNegative();
                String join = "LEFT JOIN ( ";
                int start = normalized.lastIndexOf(join, typeFilter) + join.length();
                int end = normalized.indexOf(") " + alias + " ", typeFilter);
                String sql = normalized.substring(start, end).replace(placeholder, "'SCREEN'")
                        .replaceAll("FLOOR\\( ABS\\( DATEDIFF\\(.+? >= \\$\\{lowerLimit\\.age}", "1 = 1")
                        .replace("DATE_SUB( ${upperLimit.date}, INTERVAL ${lowerLimit.date} MONTH )", "DATE '2023-10-01'")
                        .replace("${upperLimit.date}", "DATE '2026-03-31'");
                try (var rows = statement.executeQuery("SELECT id FROM (" + sql + ") ORDER BY demographic_no")) {
                    // A refusal alone remains visible. A later explicit exclusion or completion takes precedence.
                    for (int expectedId : List.of(1, 3, 5, 8, 11)) {
                        assertThat(rows.next()).isTrue();
                        assertThat(rows.getInt(1)).isEqualTo(expectedId);
                    }
                    assertThat(rows.next()).isFalse();
                }
            }
        }
    }

    @ParameterizedTest
    @CsvSource({
            "breast_cancer_bonus.xml, Q141A, Q131A",
            "cervical_cancer_bonus.xml, Q140A, Q130A"
    })
    void shouldUseTheExclusionRowsOwnDate_whenAnotherTrackingCodeIsLater(
            String template, String exclusion, String tracking) throws Exception {
        IndicatorTemplateXML xml = load(template);
        String query = collapse(xml.getDrilldownQuery());
        var projection = Pattern.compile(
                "LEFT JOIN \\( (SELECT boc\\.demographic_no, [^;]+?) \\) TRACK").matcher(query);
        assertThat(projection.find()).isTrue();
        String derived = projection.group(1)
                .replace("${trackingCode}", "('" + exclusion + "', '" + tracking + "')")
                .replace("${exclusionCode}", "'" + exclusion + "'");

        try (var connection = java.sql.DriverManager.getConnection("jdbc:h2:mem:;MODE=MySQL", "sa", "");
             var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE billing_on_cheader1 (id INT, demographic_no INT, status CHAR(1))");
            statement.execute("CREATE TABLE billing_on_item (ch1_id INT, service_code VARCHAR(6), service_date DATE, status CHAR(1))");
            statement.execute("INSERT INTO billing_on_cheader1 VALUES (1, 1, 'B'), (2, 1, 'B')");
            try (var insert = connection.prepareStatement("INSERT INTO billing_on_item VALUES (?, ?, ?, 'B')")) {
                insert.setInt(1, 1);
                insert.setString(2, exclusion);
                insert.setDate(3, java.sql.Date.valueOf("2026-01-01"));
                insert.executeUpdate();
                insert.setInt(1, 2);
                insert.setString(2, tracking);
                insert.setDate(3, java.sql.Date.valueOf("2026-03-01"));
                insert.executeUpdate();
            }
            try (var rows = statement.executeQuery("SELECT service_date, exclusion_date FROM (" + derived + ") TRACK")) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getDate("service_date")).isEqualTo(java.sql.Date.valueOf("2026-03-01"));
                assertThat(rows.getDate("exclusion_date")).isEqualTo(java.sql.Date.valueOf("2026-01-01"));
            }
        }
        String testAlias = template.startsWith("breast") ? "MAM" : "PAP";
        assertThat(count(collapse(read(TEMPLATE_DIR.resolve(template))),
                "DATE(TRACK.exclusion_date) >= DATE(" + testAlias + ".prevention_date)")).isEqualTo(2);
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

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"colorectal_cancer.xml", "colorectal_cancer_bonus.xml"})
    @DisplayName("should bind the colorectal dx exclusions as LIKE patterns in the indicator query")
    void shouldBindColorectalExclusionsAsLikePatterns_whenBuildingBoundQuery(String template) throws Exception {
        IndicatorTemplateXML xml = load(template);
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

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"colorectal_cancer.xml", "colorectal_cancer_bonus.xml"})
    @DisplayName("should bind the colorectal dx exclusions as LIKE patterns in the drill-down query too")
    void shouldBindColorectalExclusionsAsLikePatterns_whenBuildingDrilldownQuery(String template) throws Exception {
        IndicatorTemplateXML xml = load(template);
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

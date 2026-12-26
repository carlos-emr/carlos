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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */

package io.github.carlos_emr.carlos.eform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.sql.DriverManager;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import jakarta.xml.bind.JAXBContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.commn.dao.ClinicalDataRow;
import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.eform.data.DatabaseAP;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.eform.data.EFormApConfig;
import io.github.carlos_emr.carlos.eform.util.EFormApCacheForPdfGenerationServlet;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.report.data.ParameterizedSql;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.XmlUtils;

/** Validates the shipped AP catalog at the same parameterization and SQL-safety boundary as rendering. */
@Tag("unit")
class BundledDatabaseApSqlUnitTest extends CarlosUnitTestBase {
    private static final Pattern SQL_LITERAL = Pattern.compile("'((?:[^']|'')*)'|\"((?:[^\"]|\"\")*)\"");
    private final EFormValueDao values = mock(EFormValueDao.class);

    @BeforeEach
    void registerDependencies() {
        registerMock(NioFileManager.class, mock(NioFileManager.class));
        registerMock(EFormValueDao.class, values);
    }

    @Test
    void shouldAcceptEveryBundledReadQuery_afterRequestParameterization() throws Exception {
        List<String> failures = new ArrayList<>();
        int queries = 0;
        for (DatabaseAP ap : catalog()) {
            if (ap.getApSQL() == null || ap.getApSQL().isBlank()) continue;
            queries++;
            ParameterizedSql query = new EForm().parameterizeAllFields(ap.getApSQL());
            try {
                EFormSqlSafety.validateLegacySqlSafety(query.getSql());
            } catch (SecurityException error) {
                failures.add(ap.getApName() + ": " + error.getMessage());
            }
        }
        assertThat(queries).isGreaterThan(300);
        assertThat(failures).as("Every bundled AP must pass the unchanged render-time safety validator").isEmpty();
    }

    @ParameterizedTest(name = "{0} preserves its authored line separators")
    @MethodSource("newlineDefinitions")
    void shouldPreserveNewlineLiteralValues_withoutSqlModeDependentEscapes(String name, List<String> expected) throws Exception {
        DatabaseAP ap = definition(name);
        ParameterizedSql query = new EForm().parameterizeAllFields(ap.getApSQL());
        assertThatCode(() -> EFormSqlSafety.validateLegacySqlSafety(query.getSql())).doesNotThrowAnyException();
        var matcher = SQL_LITERAL.matcher(query.getSql());
        List<String> lineSeparators = new ArrayList<>();
        while (matcher.find()) {
            String literal = matcher.group(1) == null ? matcher.group(2) : matcher.group(1);
            if (literal.contains("\n")) lineSeparators.add(literal);
        }
        assertThat(lineSeparators).containsExactlyElementsOf(expected);
    }

    @ParameterizedTest(name = "latest lab value preserves {0} through SQL, JSON and HTML fields")
    @MethodSource("clinicalLabValues")
    void shouldPreserveClinicalLabValues_withoutChangingMeaningOrCreatingMarkup(String name, String input, String expected) throws Exception {
        DatabaseAP ap = definition("latest_lab_values");
        String sql = new EForm().parameterizeAllFields(ap.getApSQL()).getSql();
        assertThatCode(() -> EFormSqlSafety.validateLegacySqlSafety(sql)).doesNotThrowAnyException();
        // Execute the exact projection shipped in the AP, rather than a duplicate
        // expression in the test. Bind clinical strings, including hostile content.
        // A line scan rather than a regex: the projection is the one line ending "AS datafield,".
        String projectionSuffix = " AS datafield,";
        String projection = sql.lines()
                .map(String::strip)
                .filter(line -> line.length() > projectionSuffix.length() && line.regionMatches(true,
                        line.length() - projectionSuffix.length(), projectionSuffix, 0, projectionSuffix.length()))
                .map(line -> line.substring(0, line.length() - projectionSuffix.length()).strip())
                .findFirst()
                .orElse(null);
        assertThat(projection).isNotBlank();
        String json;
        try (var connection = DriverManager.getConnection("jdbc:h2:mem:bundled_latest_lab;MODE=MySQL");
             var statement = connection.prepareStatement("SELECT JSON_OBJECT('measurementValue': " + projection
                     + ") FROM (SELECT CAST(? AS VARCHAR) AS dataField) m")) {
            statement.setString(1, input);
            try (var rows = statement.executeQuery()) {
                assertThat(rows.next()).isTrue();
                json = rows.getString(1);
                assertThat(rows.next()).isFalse();
            }
        }
        var mapper = new ObjectMapper();
        var clinicalValue = mapper.readTree(json).get("measurementValue");
        if (expected == null) assertThat(clinicalValue.isNull()).isTrue();
        else assertThat(clinicalValue.textValue()).isEqualTo(expected);

        // The AP's JSON is data in either supported eForm container. Its quotes,
        // comparison operators and markup must survive as literal field content.
        for (String fieldType : List.of("hidden", "textarea")) {
            List<ParameterizedSql> executed = new ArrayList<>();
            try (var loader = mockStatic(EFormLoader.class)) {
                loader.when(EFormLoader::getMarker).thenReturn("oscarDB");
                loader.when(() -> EFormLoader.getAP("latest_lab_values")).thenReturn(ap);
                when(values.findDatabaseApValues(any(ParameterizedSql.class), anyList())).thenAnswer(invocation -> {
                    executed.add(invocation.getArgument(0));
                    return List.of(new ClinicalDataRow(Map.of("labvalues", json)));
                });
                EForm form = new EForm();
                form.setDemographicNo("7");
                form.setFormHtml(fieldType.equals("textarea")
                        ? "<form><textarea name=LabValues oscarDB=latest_lab_values></textarea></form>"
                        : "<form><input type=hidden name=LabValues oscarDB=latest_lab_values></form>");
                form.setDatabaseAPs();
                var document = Jsoup.parse(form.getFormHtml());
                assertThat(document.select("img,script,[onerror],[onclick]")).isEmpty();
                var field = document.selectFirst("[name=LabValues]");
                assertThat(field).isNotNull();
                String roundtrip = fieldType.equals("textarea") ? field.wholeText() : field.val();
                assertThat(roundtrip).isEqualTo(json);
                assertThat(mapper.readTree(roundtrip).get("measurementValue")).isEqualTo(clinicalValue);
                assertThat(executed).hasSize(1);
                assertThat(executed.getFirst().getParams()).containsExactly("7");
            }
        }
    }

    private static Stream<Arguments> clinicalLabValues() {
        return Stream.of(
                Arguments.of("negative decimal", "-4.25", "-4.25"),
                Arguments.of("less than", "<5", "<5"),
                Arguments.of("greater than", ">100", ">100"),
                Arguments.of("less or equal", "<=0.2", "<=0.2"),
                Arguments.of("greater or equal", ">=15", ">=15"),
                Arguments.of("negative exponent", "1.2e-3", "1.2e-3"),
                Arguments.of("positive exponent", "+2.5E+4", "+2.5E+4"),
                Arguments.of("Unicode minus", "−0.25", "−0.25"),
                Arguments.of("Unicode less or equal", "≤0.5", "≤0.5"),
                Arguments.of("Unicode greater or equal", "≥1.5", "≥1.5"),
                Arguments.of("ratio", "1:40", "1:40"),
                Arguments.of("Unicode range", "3–5", "3–5"),
                Arguments.of("scientific multiplication", "1×10^-3", "1×10^-3"),
                Arguments.of("qualitative result", "not detected / below limit", "not detected / below limit"),
                Arguments.of("outer spaces", "  -4.25  ", "-4.25"),
                Arguments.of("hostile markup", "</textarea><img src=x onerror=\"alert(1)\"><script>alert(1)</script>& \" ' \\\n",
                        "</textarea><img src=x onerror=\"alert(1)\"><script>alert(1)</script>& \" ' \\\n"),
                Arguments.of("quotes and newline", "1'\"\\\n<bad>", "1'\"\\\n<bad>"),
                Arguments.of("self-referencing marker", "${labvalues}", "${labvalues}"),
                Arguments.of("another AP marker", "${medicalHistory}", "${medicalHistory}"),
                Arguments.of("unfinished marker", "${unfinished", "${unfinished"),
                Arguments.of("NULL", null, null));
    }

    @Test
    void shouldPreserveLiteralCrossAliasData_inBothBatchCallersAndThePdfCache() throws Exception {
        DatabaseAP ap = new DatabaseAP("literal_output", "SELECT ${demographic}", "${first}|${second}|${first}");
        String first = "${second}", second = "${first} $1\\tail${unfinished";
        var values = new ArrayList<>(List.of(first, second, first));
        String expected = first + "|" + second + "|" + first;
        try (var loader = mockStatic(EFormLoader.class);
             var util = mockStatic(EFormUtil.class, CALLS_REAL_METHODS)) {
            loader.when(EFormLoader::getMarker).thenReturn("oscarDB");
            loader.when(() -> EFormLoader.getAP("literal_output")).thenReturn(ap);
            util.when(() -> EFormUtil.getValuesOrNull(anyList(), any(ParameterizedSql.class))).thenReturn(values);
            util.when(() -> EFormUtil.getValuesOrNull(anyList(), any(ParameterizedSql.class),
                    org.mockito.ArgumentMatchers.eq(7))).thenReturn(values);
            util.when(() -> EFormUtil.getValues(anyList(), any(ParameterizedSql.class))).thenReturn(values);
            assertThat(new APExecute().execute("literal_output", "7")).isEqualTo(expected);
            assertThat(new APExecute().execute("literal_output", "7", 19)).isEqualTo(expected);
            EForm form = new EForm(); form.setDemographicNo("7");
            form.setFormHtml("<form><input type=hidden name=Literal oscarDB=literal_output></form>");
            form.setDatabaseAPs();
            assertThat(Jsoup.parse(form.getFormHtml()).selectFirst("[name=Literal]").val()).isEqualTo(expected);
            var execute = EFormApCacheForPdfGenerationServlet.class.getDeclaredMethod("execute", EForm.class, DatabaseAP.class);
            execute.setAccessible(true);
            assertThat(execute.invoke(null, form, ap)).isEqualTo(expected);

            // Existing batch APIs ignore unused result columns for a constant output.
            ap.setApOutput("constant output");
            assertThat(new APExecute().execute("literal_output", "7")).isEqualTo("constant output");
            assertThat(new APExecute().execute("literal_output", "7", 19)).isEqualTo("constant output");
        }
    }

    @Test
    void shouldRenderMedicalHistory_insteadOfSilentlyClearingTheClinicalField() throws Exception {
        DatabaseAP ap = definition("medical_history");
        String history = "Synthetic first history\n Synthetic second & follow-up\n";
        List<ParameterizedSql> executed = new ArrayList<>();
        try (var loader = mockStatic(EFormLoader.class)) {
            loader.when(EFormLoader::getMarker).thenReturn("oscarDB");
            loader.when(() -> EFormLoader.getAP("medical_history")).thenReturn(ap);
            when(values.findDatabaseApValues(any(ParameterizedSql.class), anyList()))
                    .thenAnswer(invocation -> {
                        ParameterizedSql query = invocation.getArgument(0);
                        executed.add(query);
                        return List.of(new ClinicalDataRow(Map.of("medicalHistory", history)));
                    });
            EForm form = new EForm();
            form.setDemographicNo("7");
            form.setFormHtml("<form><textarea name=\"MedicalHistory\" oscarDB=medical_history></textarea></form>");
            form.setDatabaseAPs();
            // Misc.getString deliberately trims the result's outer whitespace;
            // the clinical paragraphs and embedded newline must survive unchanged.
            assertThat(Jsoup.parse(form.getFormHtml()).selectFirst("textarea[name=MedicalHistory]").wholeText()).isEqualTo(history.strip());
            assertThat(executed).hasSize(1);
            assertThat(executed.getFirst().getParams()).containsExactly("7", "7");
        }
    }

    @Test
    void shouldCoalesceNullFreqcodeAndOmitZeroDose_inDruglistTags() throws Exception {
        for (String name : List.of("druglist_generic", "druglist_line")) {
            String sql = definition(name).getApSQL();
            assertThat(sql)
                    .as(name)
                    .contains("COALESCE(CONCAT(' ', NULLIF(TRIM(d.freqcode), '')), '')")
                    .contains("CASE WHEN d.takemin > 0 AND d.takemax > d.takemin THEN CONCAT(' ', d.takemin, '-', d.takemax) "
                            + "WHEN d.takemin > 0 THEN CONCAT(' ', d.takemin) "
                            + "WHEN d.takemax > 0 THEN CONCAT(' ', d.takemax) ELSE '' END");

            int caseStart = sql.indexOf("CASE WHEN d.takemin > 0");
            int caseEnd = sql.indexOf("ELSE '' END", caseStart) + "ELSE '' END".length();
            String caseExpr = sql.substring(caseStart, caseEnd);
            try (var connection = DriverManager.getConnection("jdbc:h2:mem:bundled_druglist_case;MODE=MySQL");
                 var statement = connection.prepareStatement(
                         "SELECT " + caseExpr + " FROM (SELECT CAST(? AS DOUBLE) AS takemin, CAST(? AS DOUBLE) AS takemax) d")) {
                Object[][] cases = new Object[][] {
                        {1.0, 2.0, " 1-2"},
                        {1.0, 1.0, " 1"},
                        {2.0, 0.0, " 2"},
                        {0.0, 2.0, " 2"},
                        {-1.0, 2.0, " 2"},
                        {0.0, 0.0, ""},
                        {-1.0, -1.0, ""},
                        {null, null, ""},
                        {null, 2.0, " 2"},
                        {2.0, null, " 2"}
                };
                for (Object[] row : cases) {
                    if (row[0] == null) statement.setNull(1, java.sql.Types.DOUBLE);
                    else statement.setDouble(1, (Double) row[0]);
                    if (row[1] == null) statement.setNull(2, java.sql.Types.DOUBLE);
                    else statement.setDouble(2, (Double) row[1]);
                    try (var rs = statement.executeQuery()) {
                        assertThat(rs.next()).isTrue();
                        assertThat(rs.getString(1).replace(".0", ""))
                                .as("%s (%s, %s)", name, row[0], row[1])
                                .isEqualTo(row[2]);
                    }
                }
            }
        }
    }

    @ParameterizedTest(name = "{0} finds the next visit, which has no status, and no cancelled, missed, deleted or later one, nor another of its time")
    @ValueSource(strings = {"next_appt_date", "next_appt_time", "nextf_appt_date", "next_appt_provider_id",
            "next_appt_provider_name"})
    void shouldFindNextAppointment_whenItHasNoStatus(String name) throws Exception {
        // Read once, for the rows and for what is expected of them: midnight may pass between the two.
        LocalDate today = LocalDate.now();
        ParameterizedSql query = new EForm().parameterizeAllFields(definition(name).getApSQL());
        try (var connection = DriverManager.getConnection("jdbc:h2:mem:bundled_next_appt;MODE=MySQL");
             var schema = connection.createStatement()) {
            schema.execute("CREATE ALIAS DATE_FORMAT FOR '" + MySqlFunctions.class.getName() + ".dateFormat'");
            schema.execute("CREATE TABLE appointment (demographic_no INT, appointment_date DATE, start_time TIME, "
                    + "`status` CHAR(2), provider_no VARCHAR(6), appointment_no INT)");
            schema.execute("CREATE TABLE provider (provider_no VARCHAR(6), last_name VARCHAR(30), first_name VARCHAR(30), "
                    + "`status` CHAR(1))");
            for (String provider : List.of("101", "102", "103")) {
                schema.execute("INSERT INTO provider VALUES ('" + provider + "', 'FAKE-" + provider + "', 'FAKE-Doctor', '1')");
            }
            // The patient number the unset form asks with, so that the shipped query runs as it is.
            Object patient = query.getParams().getFirst();
            // The later visit of the day comes first: the lookup is for the earlier one. Of the two at
            // 10:00 it is for the lower number, so every lookup names the same one. The visit of the
            // third day is the earliest by the clock alone.
            for (String row : List.of("1, '09:00:00', 'C', '101', 1", "1, '09:15:00', 'CS', '101', 2",
                    "1, '09:30:00', 'NV', '101', 3", "1, '09:45:00', 'D', '101', 4", "2, '15:00:00', 't', '103', 5",
                    "2, '10:00:00', 't', '103', 8", "2, '10:00:00', NULL, '102', 6", "3, '08:00:00', 't', '103', 7")) {
                String[] visit = row.split(", ");
                try (var insert = connection.prepareStatement("INSERT INTO appointment VALUES (?, ?, "
                        + String.join(", ", List.of(visit).subList(1, visit.length)) + ")")) {
                    insert.setObject(1, patient == null || patient.toString().isBlank() ? 0 : patient);
                    insert.setObject(2, today.plusDays(Long.parseLong(visit[0])));
                    insert.executeUpdate();
                }
            }
            try (var lookup = connection.prepareStatement(query.getSql())) {
                for (int i = 0; i < query.getParams().size(); i++) {
                    lookup.setObject(i + 1, patient == null || patient.toString().isBlank() ? 0 : patient);
                }
                try (var rows = lookup.executeQuery()) {
                    assertThat(rows.next()).isTrue();
                    switch (name) {
                        case "next_appt_time" -> assertThat(rows.getString(1)).isEqualTo("10:00");
                        case "next_appt_provider_id" -> assertThat(rows.getString("provider_no")).isEqualTo("102");
                        case "next_appt_provider_name" -> assertThat(rows.getString("last_name")).isEqualTo("FAKE-102");
                        case "next_appt_date" -> assertThat(rows.getString(1) + " " + rows.getString("start_time"))
                                .isEqualTo(today.plusDays(2) + " 10:00:00");
                        // MySQL's %b: the English abbreviation, whatever language the server speaks.
                        default -> assertThat(rows.getString(1)).isEqualTo(
                                today.plusDays(2).format(DateTimeFormatter.ofPattern("uuuu-MMM-dd", Locale.ENGLISH)));
                    }
                }
            }
        }
    }

    /** What the lookups use of MySQL that H2 does not have. Public, so that H2 can call it. */
    public static final class MySqlFunctions {
        /** {@code DATE_FORMAT} in the two formats the lookups call it with; any other is an error. */
        public static String dateFormat(java.sql.Date date, String format) {
            String pattern = switch (format) {
                case "%Y-%m-%d" -> "uuuu-MM-dd";
                case "%Y-%b-%d" -> "uuuu-MMM-dd";
                default -> throw new IllegalArgumentException("DATE_FORMAT with " + format);
            };
            return date.toLocalDate().format(DateTimeFormatter.ofPattern(pattern, Locale.ENGLISH));
        }
    }

    private static Stream<Arguments> newlineDefinitions() {
        Map<String, List<String>> definitions = new LinkedHashMap<>();
        definitions.put("bc_referral_address", List.of("\n", "\n"));
        definitions.put("bc_family_doctor_address", List.of("\n", "\n"));
        for (String name : List.of("social_family_history", "other_medications_history", "family_history",
                "medical_history", "ongoingconcerns", "past_ocular_history", "today_notes", "druglist")) {
            definitions.put(name, List.of("\n"));
        }
        definitions.put("allergies_des", List.of(" \n", ",\n\t\t\t"));
        definitions.put("recent_rx", List.of("\n\n", " \n"));
        definitions.put("today_rx", List.of("\n\n", " \n"));
        definitions.put("current_rx", List.of("\n", "\n"));
        definitions.put("current_rx_lt", List.of("\n", "\n"));
        definitions.put("druglist_generic", List.of(" \n"));
        return definitions.entrySet().stream().map(entry -> Arguments.of(entry.getKey(), entry.getValue()));
    }

    private static DatabaseAP definition(String name) throws Exception {
        return catalog().stream().filter(ap -> name.equals(ap.getApName())).findFirst().orElseThrow();
    }

    private static List<DatabaseAP> catalog() throws Exception {
        try (var stream = BundledDatabaseApSqlUnitTest.class.getResourceAsStream("/oscar/eform/apconfig.xml")) {
            assertThat(stream).isNotNull();
            var unmarshaller = JAXBContext.newInstance(EFormApConfig.class).createUnmarshaller();
            return ((EFormApConfig) unmarshaller.unmarshal(XmlUtils.createSecureJaxbSource(stream))).getDatabaseAPs();
        }
    }
}

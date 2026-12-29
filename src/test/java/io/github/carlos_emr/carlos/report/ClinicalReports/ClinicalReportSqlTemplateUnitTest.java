/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.ClinicalReports;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Hashtable;
import java.util.Map;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The clinical report queries were written for OSCAR's textual substitution and quote their placeholders
 * ({@code m.demographicNo = '${demographic_no}'}). Binding must turn the whole quoted literal into one
 * marker, or the statement compares against the text {@code '?'} and every report counts 0 (#6942).
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("report")
@DisplayName("Clinical report query placeholders")
class ClinicalReportSqlTemplateUnitTest extends CarlosUnitTestBase {

    private static final Map<String, String> PATIENT = Map.of("demographic_no", "42");

    @Nested
    @DisplayName("binding a query")
    class Binding {

        @Test
        @DisplayName("should bind the whole literal when the placeholder is quoted")
        void shouldBindTheWholeLiteral_whenThePlaceholderIsQuoted() {
            var bound = ClinicalReportSqlTemplate.bind(
                    "select * from measurements m where m.demographicNo = '${demographic_no}' and m.type = 'A1C'",
                    PATIENT);

            assertThat(bound.sql())
                    .isEqualTo("select * from measurements m where m.demographicNo = ? and m.type = 'A1C'");
            assertThat(bound.parameters()).containsExactly("42");
        }

        @Test
        @DisplayName("should bind the value when the placeholder is not quoted")
        void shouldBindTheValue_whenThePlaceholderIsNotQuoted() {
            var bound = ClinicalReportSqlTemplate.bind(
                    "select demographic_no from demographic where demographic_no=${demographic_no}", PATIENT);

            assertThat(bound.sql()).isEqualTo("select demographic_no from demographic where demographic_no=?");
            assertThat(bound.parameters()).containsExactly("42");
        }

        @Test
        @DisplayName("should bind a double-quoted literal the same way")
        void shouldBindTheWholeLiteral_whenThePlaceholderIsDoubleQuoted() {
            var bound = ClinicalReportSqlTemplate.bind("select 1 from demographic where demographic_no = \"${demographic_no}\"",
                    PATIENT);

            assertThat(bound.sql()).isEqualTo("select 1 from demographic where demographic_no = ?");
            assertThat(bound.parameters()).containsExactly("42");
        }

        @Test
        @DisplayName("should fill every placeholder of a literal and bind it once")
        void shouldFillEveryPlaceholder_whenALiteralHoldsSeveral() {
            var bound = ClinicalReportSqlTemplate.bind("select 1 from appointment where appointment_date >= '${year}-${month}-01'",
                    Map.of("year", "2026", "month", "03"));

            assertThat(bound.sql()).isEqualTo("select 1 from appointment where appointment_date >= ?");
            assertThat(bound.parameters()).containsExactly("2026-03-01");
        }

        @Test
        @DisplayName("should keep the literal's own text, read as the database reads it")
        void shouldKeepTheLiteralText_aroundThePlaceholder() {
            var bound = ClinicalReportSqlTemplate.bind(
                    "select 1 from demographic where last_name like '%${name}%' and note = 'it''s ${name}'"
                            + " and code like 'a\\_${name}\\'s'",
                    Map.of("name", "FAKE"));

            assertThat(bound.sql()).isEqualTo("select 1 from demographic where last_name like ? and note = ? and code like ?");
            // A doubled quote and \' are one quote; \_ keeps its backslash, as MariaDB keeps it for LIKE.
            assertThat(bound.parameters()).containsExactly("%FAKE%", "it's FAKE", "a\\_FAKE's");
        }

        @Test
        @DisplayName("should bind in the order the placeholders appear")
        void shouldBindInOrder_whenQuotedAndBarePlaceholdersMix() {
            var bound = ClinicalReportSqlTemplate.bind(
                    "select 1 from demographic where a = '${first}' and b = ${second} and c = '${first}'",
                    Map.of("first", "F1", "second", "S2"));

            assertThat(bound.sql()).isEqualTo("select 1 from demographic where a = ? and b = ? and c = ?");
            assertThat(bound.parameters()).containsExactly("F1", "S2", "F1");
        }

        @Test
        @DisplayName("should leave a placeholder whose key has no value as written")
        void shouldLeaveThePlaceholder_whenItsKeyHasNoValue() {
            String sql = "select 1 from demographic where a = '${unknown}' and b = ${unknown}";

            var bound = ClinicalReportSqlTemplate.bind(sql, PATIENT);

            assertThat(bound.sql()).isEqualTo(sql);
            assertThat(bound.parameters()).isEmpty();
        }

        @Test
        @DisplayName("should leave literals without a placeholder alone, question marks included")
        void shouldLeaveALiteral_whenItHoldsNoPlaceholder() {
            var bound = ClinicalReportSqlTemplate.bind(
                    "select 'what?' as label, '${' as brace from demographic where demographic_no = ${demographic_no}",
                    PATIENT);

            assertThat(bound.sql())
                    .isEqualTo("select 'what?' as label, '${' as brace from demographic where demographic_no = ?");
            assertThat(bound.parameters()).containsExactly("42");
        }

        @Test
        @DisplayName("should bind nothing inside an unterminated literal")
        void shouldBindNothing_whenTheLiteralIsNotClosed() {
            String sql = "select 1 from demographic where demographic_no = '${demographic_no}";

            var bound = ClinicalReportSqlTemplate.bind(sql, PATIENT);

            assertThat(bound.sql()).isEqualTo(sql);
            assertThat(bound.parameters()).isEmpty();
        }

        @Test
        @DisplayName("should copy backtick identifiers and comments untouched")
        void shouldCopyIdentifiersAndComments_untouched() {
            var bound = ClinicalReportSqlTemplate.bind(
                    "select `it's` from demographic /* it's ${demographic_no} */ where demographic_no = '${demographic_no}'",
                    PATIENT);

            assertThat(bound.sql())
                    .isEqualTo("select `it's` from demographic /* it's ${demographic_no} */ where demographic_no = ?");
            assertThat(bound.parameters()).containsExactly("42");
        }

        @Test
        @DisplayName("should copy line comments untouched, to the end of their line")
        void shouldCopyLineComments_untouched() {
            var bound = ClinicalReportSqlTemplate.bind(
                    "select 1 from demographic -- it's ${demographic_no}\n# '${demographic_no}'\n"
                            + "where demographic_no = ${demographic_no} -- ${demographic_no}",
                    PATIENT);

            assertThat(bound.sql()).isEqualTo("select 1 from demographic -- it's ${demographic_no}\n# '${demographic_no}'\n"
                    + "where demographic_no = ? -- ${demographic_no}");
            assertThat(bound.parameters()).containsExactly("42");
        }

        @Test
        @DisplayName("should read a minus sign or a slash as an operator, not as the start of a comment")
        void shouldBindAfterOperators_whenTheyLookLikeCommentStarts() {
            var bound = ClinicalReportSqlTemplate.bind(
                    "select 4 - 1, 6 / 2 from demographic where demographic_no = ${demographic_no}", PATIENT);

            assertThat(bound.sql()).isEqualTo("select 4 - 1, 6 / 2 from demographic where demographic_no = ?");
            assertThat(bound.parameters()).containsExactly("42");
        }

        @Test
        @DisplayName("should bind nothing after an identifier, a comment or a placeholder that is never closed")
        void shouldBindNothing_whenASectionIsNotClosed() {
            for (String sql : new String[] {
                    "select `it ${demographic_no} from demographic",
                    "select 1 from demographic /* ${demographic_no}",
                    "select 1 from demographic where demographic_no = ${demographic_no",
                    "select 1 from demographic where note = '${demographic_no}\\"}) {
                var bound = ClinicalReportSqlTemplate.bind(sql, PATIENT);

                assertThat(bound.sql()).as(sql).isEqualTo(sql);
                assertThat(bound.parameters()).as(sql).isEmpty();
            }
        }

        @Test
        @DisplayName("should keep a placeholder with no value as written beside one it fills in the same literal")
        void shouldKeepTheUnknownPlaceholder_whenALiteralAlsoHoldsAKnownOne() {
            var bound = ClinicalReportSqlTemplate.bind(
                    "select 1 from demographic where chart_no = '${demographic_no}-${unknown}'", PATIENT);

            assertThat(bound.sql()).isEqualTo("select 1 from demographic where chart_no = ?");
            assertThat(bound.parameters()).containsExactly("42-${unknown}");
        }

        @Test
        @DisplayName("should read each backslash escape of a literal as MariaDB reads it")
        void shouldReadBackslashEscapes_asTheDatabaseReadsThem() {
            var bound = ClinicalReportSqlTemplate.bind(
                    "select 1 from demographic where note = '${name}\\0\\b\\n\\r\\t\\Z\\q\\\\'", Map.of("name", "FAKE"));

            assertThat(bound.sql()).isEqualTo("select 1 from demographic where note = ?");
            assertThat(bound.parameters()).containsExactly("FAKE\0\b\n\r\t" + (char) 26 + "q\\");
        }

        @Test
        @DisplayName("should bind an empty string for a key whose value is null")
        void shouldBindAnEmptyString_whenTheValueIsNull() {
            Map<String, String> values = new java.util.HashMap<>();
            values.put("demographic_no", null);

            var bound = ClinicalReportSqlTemplate.bind(
                    "select 1 from demographic where demographic_no = ${demographic_no} and chart_no = '${demographic_no}'",
                    values);

            assertThat(bound.sql()).isEqualTo("select 1 from demographic where demographic_no = ? and chart_no = ?");
            assertThat(bound.parameters()).containsExactly("", "");
        }
    }

    @Nested
    @DisplayName("the shipped report file")
    class ShippedReports {

        /** A quote, then a bind marker, then a quote: a marker the database reads as text. */
        private static final Pattern QUOTED_MARKER = Pattern.compile("['\"]\\s*\\?\\s*['\"]");

        @Test
        @DisplayName("should bind a marker for the patient in every SQL numerator")
        void shouldBindAMarkerForThePatient_inEverySqlNumerator() {
            var reports = ClinicalReportManager.getInstance();
            var numerators = reports.getNumeratorList().stream()
                    .map(listed -> reports.getNumeratorById(listed.getId()))
                    .filter(SQLNumerator.class::isInstance).map(SQLNumerator.class::cast).toList();

            assertThat(numerators).isNotEmpty();
            for (SQLNumerator numerator : numerators) {
                String template = numerator.sql;
                var bound = ClinicalReportSqlTemplate.bind(template, Map.of("demographic_no", "42"));
                assertThat(bound.sql()).as(numerator.getId()).doesNotContain("${");
                assertThat(QUOTED_MARKER.matcher(bound.sql()).find()).as(numerator.getId()).isFalse();
                assertThat(bound.parameters()).as(numerator.getId())
                        .hasSize(occurrences(template, "${demographic_no}"))
                        .hasSize(occurrences(bound.sql(), "?"));
            }
        }

        @Test
        @DisplayName("should bind a marker for the provider in every SQL denominator")
        void shouldBindAMarkerForTheProvider_inEverySqlDenominator() {
            var reports = ClinicalReportManager.getInstance();
            var denominators = reports.getDenominatorList().stream()
                    .map(listed -> reports.getDenominatorById(listed.getId()))
                    .filter(SQLDenominator.class::isInstance).map(SQLDenominator.class::cast).toList();
            Hashtable<String, String> provider = new Hashtable<>();
            provider.put("provider_no", "999998");

            assertThat(denominators).isNotEmpty();
            for (SQLDenominator denominator : denominators) {
                String template = denominator.sql;
                var bound = ClinicalReportSqlTemplate.bind(template, provider);
                assertThat(bound.sql()).as(denominator.getId()).doesNotContain("${");
                assertThat(QUOTED_MARKER.matcher(bound.sql()).find()).as(denominator.getId()).isFalse();
                assertThat(bound.parameters()).as(denominator.getId())
                        .hasSize(occurrences(template, "${provider_no}"))
                        .hasSize(occurrences(bound.sql(), "?"));
                // Only a denominator that names the provider asks the page for one.
                assertThat(denominator.hasReplaceableValues()).as(denominator.getId())
                        .isEqualTo(template.contains("${provider_no}"));
            }
        }

        private static int occurrences(String text, String part) {
            int count = 0;
            for (int i = text.indexOf(part); i >= 0; i = text.indexOf(part, i + part.length())) {
                count++;
            }
            return count;
        }
    }
}

/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.report.data;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** A report by a user who may not open some patients must hold one demographic row per result row. */
@Tag("unit")
class DemographicReportScopeUnitTest {

    @Test
    void shouldAcceptTheReport_forAPlainQueryOfTheDemographicTable() {
        assertThat(DemographicReportScope.hasIndependentlyScopedDemographicRows(
                "SELECT demographic_no, last_name\n\n\nFROM demographic\n\n\nWHERE sex = 'F'")).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {" ", "\n\n\n", "\r\n\n\n\n", "\n/\n", "\ngo\n", " $$ "})
    void shouldRefuseTheReport_whenAJoinFollowsTextTheParserMightStopAt(String between) {
        assertThat(DemographicReportScope.hasIndependentlyScopedDemographicRows(
                "SELECT y.demographic_no, x.last_name FROM demographic" + between
                        + "JOIN demographic x JOIN demographic y ON y.demographic_no = 1")).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT demographic_no FROM demographic WHERE (%s) IS UNKNOWN",
            "SELECT demographic_no FROM demographic WHERE last_name LIKE 'A' ESCAPE (%s)",
            "SELECT demographic_no, JSON_OBJECTAGG(sex, (%s)) FROM demographic"})
    void shouldRefuseTheReport_whenASubqueryReadsOtherPatients(String sql) {
        assertThat(DemographicReportScope.hasIndependentlyScopedDemographicRows(
                sql.formatted("SELECT x.last_name FROM demographic x LIMIT 1"))).isFalse();
    }
}

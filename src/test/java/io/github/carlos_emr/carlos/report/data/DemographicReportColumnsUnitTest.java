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
package io.github.carlos_emr.carlos.report.data;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The projection registry, report form and displayed titles use the same keys. */
@Tag("unit")
class DemographicReportColumnsUnitTest {
    @Test
    void shouldListExactlyThePageCheckboxes_forTheReportForm() throws IOException {
        Path page = Path.of(System.getProperty("basedir", "."),
                "src/main/webapp/WEB-INF/jsp/oscarReport/ReportDemographicReport.jsp");
        List<String> posted = Pattern.compile("type=\"checkbox\" name=\"select\"[^>]*? value=\"([^\"]+)\"")
                .matcher(Files.readString(page)).results().map(match -> match.group(1)).toList();
        assertThat(posted).hasSize(29);
        assertThat(DemographicReportColumns.keys()).containsExactlyInAnyOrderElementsOf(posted);
        RptDemographicColumnNames titles = new RptDemographicColumnNames();
        assertThat(posted).allSatisfy(key -> assertThat(titles.getColumnTitle(key)).isNotBlank());
    }

    @Test
    void shouldReturnFixedSql_forPlainAndSpecialColumns() {
        assertThat(DemographicReportColumns.projection("last_name")).isEqualTo("d.last_name");
        assertThat(DemographicReportColumns.projection("ver")).isEqualTo("CAST(d.ver as CHAR)");
        assertThat(DemographicReportColumns.projection("provider_name"))
                .isEqualTo("concat(p.last_name,', ',p.first_name) provider_name");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"LAST_NAME", "last_name ", "last_name, first_name", "unlisted_column"})
    void shouldRefuse_whenKeyIsNotAllowlisted(String key) {
        assertThatThrownBy(() -> DemographicReportColumns.requireKnown(new String[]{"demographic_no", key}))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Unknown demographic report column");
    }
}

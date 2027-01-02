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
package io.github.carlos_emr.carlos.report;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Guards the schema and fail-visible behavior required by the PHCP encounter report. */
@DisplayName("PHCP report migration regressions")
@Tag("unit")
@Tag("report")
class PhcpReportMigrationRegressionTest {

    private static final Path MIGRATION = Path.of("database", "mysql", "migration", "common",
            "V1.0.7__restore_phcp_diagnosis_groups.sql");
    private static final Path REPORT = Path.of("src", "main", "webapp", "WEB-INF", "jsp",
            "report", "reportonbilledphcp.jsp");
    private static final Path ASSEMBLER = Path.of("src", "main", "java", "io", "github",
            "carlos_emr", "carlos", "report", "gate", "BilledPhcpReportViewModelAssembler.java");

    @Test
    @DisplayName("should create and seed the PHCP diagnosis grouping lookup")
    void shouldCreateAndSeedPhcpDiagnosisGroups() throws IOException {
        String migration = Files.readString(MIGRATION, StandardCharsets.UTF_8);

        assertThat(migration)
                .contains("CREATE TABLE IF NOT EXISTS dxphcpgroup")
                .contains("dxcode varchar(5) NOT NULL")
                .contains("lastUpdateUser varchar(100) NOT NULL")
                .contains("lastUpdateDate timestamp NOT NULL")
                .contains("FROM diagnosticcode")
                .contains("WHERE diagnostic_code REGEXP '^[0-9]{1,5}$'")
                .contains("SELECT diagnostic_code AS dxcode")
                .contains("CAST(LEFT(diagnostic_code, 3) AS UNSIGNED) AS category_code")
                .contains("GROUP BY diagnostic_code")
                .contains("JOIN dxphcpgroup legacy")
                .contains("CAST(legacy.dxcode AS UNSIGNED) = codes.numeric_code")
                .contains("LEFT JOIN dxphcpgroup exact_mapping")
                .contains("WHEN codes.category_code <= 279 THEN '03 Endocrine")
                .contains("WHERE NOT EXISTS (")
                .contains("ICD-9 001-139", "ICD-9 800-999");
    }

    @Test
    @DisplayName("should fail visibly, tolerate alphanumeric codes, and encode category labels")
    void shouldRenderDiagnosisSearchesSafelyAndFailVisibly() throws IOException {
        String report = Files.readString(REPORT, StandardCharsets.UTF_8);
        String normalizedReport = report.replaceAll("\\s+", " ").trim();
        String assembler = Files.readString(ASSEMBLER, StandardCharsets.UTF_8);

        assertThat(normalizedReport)
                .contains("errorPage=\"/WEB-INF/jsp/error/errorpage.jsp\" buffer=\"64kb\"")
                .contains("<carlos:scriptPolicy/>")
                .contains("<carlos:encode value=\"${row.categoryLabel}\"/>")
                .contains("value=\"${carlos:forHtmlAttribute(provider.providerNo)}\"")
                .contains("<carlos:encode value=\"${provider.displayName}\"/>")
                .doesNotContain("<td colspan=\"24\"><%= curCatName %>")
                .doesNotContain("catch (Exception e)")
                .doesNotContain("request.getRequestDispatcher(\"/WEB-INF/jsp/error/errorpage.jsp\")");
        assertThat(assembler)
                .contains("reportDao.categories()")
                .contains("categoryByCode.get(code.code())")
                .doesNotContain("Integer.parseInt(serviceCode)")
                .contains("only unmapped diagnoses are gold")
                .doesNotContain("catch (Exception e)");
    }
}

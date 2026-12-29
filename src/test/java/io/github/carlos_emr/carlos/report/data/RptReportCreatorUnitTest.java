/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.ReportConfigDao;
import io.github.carlos_emr.carlos.commn.model.ReportConfig;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.ReportCapacityException;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@Tag("report")
@Tag("security")
class RptReportCreatorUnitTest {

    @Test
    @DisplayName("should accept bare report SQL identifiers when identifier is valid")
    void shouldAcceptReportSqlIdentifiers_whenIdentifierIsValid() {
        assertThat(RptReportCreator.requireValidReportIdentifier("formBCAR")).isEqualTo("formBCAR");
    }

    @Test
    @DisplayName("should reject dotted cross-schema report table identifiers")
    void shouldRejectReportSqlIdentifiers_whenIdentifierContainsSchemaDot() {
        assertThatThrownBy(() -> RptReportCreator.requireValidReportIdentifier("schema.formBCAR"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Invalid report SQL identifier");
    }

    @Test
    @DisplayName("should reject report SQL identifiers when identifier contains injection")
    void shouldRejectReportSqlIdentifiers_whenIdentifierContainsInjection() {
        assertThatThrownBy(() -> RptReportCreator.requireValidReportIdentifier("formBCAR;drop"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Invalid report SQL identifier");
    }

    @Test
    @DisplayName("should return trimmed bare report table identifier when value is padded")
    void shouldReturnTrimmedReportIdentifier_whenValueIsPadded() {
        assertThat(RptReportCreator.requireValidReportIdentifier("  formBCAR  ")).isEqualTo("formBCAR");
    }

    @Test
    @DisplayName("should reject report table identifiers with more than one dot")
    void shouldRejectReportIdentifiers_whenNameHasMultipleDots() {
        assertThatThrownBy(() -> RptReportCreator.requireValidReportIdentifier("db.schema.formBCAR"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Invalid report SQL identifier");
    }

    @Test
    @DisplayName("should accept simple report column identifiers")
    void shouldAcceptReportColumnIdentifiers_whenColumnIsSimple() {
        assertThat(RptReportCreator.requireValidReportColumnIdentifier("demographic_no")).isEqualTo("demographic_no");
    }

    @Test
    @DisplayName("should return trimmed report column identifier when value is padded")
    void shouldReturnTrimmedReportColumnIdentifier_whenValueIsPadded() {
        assertThat(RptReportCreator.requireValidReportColumnIdentifier("  demographic_no  ")).isEqualTo("demographic_no");
    }

    @Test
    @DisplayName("should reject dotted report column identifiers because the column is already qualified")
    void shouldRejectReportColumnIdentifiers_whenColumnIsDotted() {
        assertThatThrownBy(() -> RptReportCreator.requireValidReportColumnIdentifier("t.col"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Invalid report column SQL identifier");
    }

    @Test
    @DisplayName("should reject report column identifiers when value contains injection")
    void shouldRejectReportColumnIdentifiers_whenColumnContainsInjection() {
        assertThatThrownBy(() -> RptReportCreator.requireValidReportColumnIdentifier("col;drop"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Invalid report column SQL identifier");
    }

    @Test
    @DisplayName("should quote report aliases when alias contains SQL punctuation")
    void shouldQuoteReportAliases_whenAliasContainsSqlPunctuation() {
        assertThat(RptReportCreator.quoteSqlStringLiteral("Name\\'; drop table demographic; --"))
                .isEqualTo("'Name\\\\''; drop table demographic; --'");
    }

    @Test
    @DisplayName("should reject report aliases when alias contains null byte")
    void shouldRejectReportAliases_whenAliasContainsNullByte() {
        assertThatThrownBy(() -> RptReportCreator.quoteSqlStringLiteral("bad\0alias"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Invalid report SQL alias");
    }

    @Test
    @DisplayName("should fail closed in FROM/JOIN and SELECT when table is unlisted or metadata cannot be loaded")
    void shouldFailClosed_whenTableUnlistedOrColumnMetadataUnavailable() {
        io.github.carlos_emr.carlos.commn.dao.EncounterFormDao encounterFormDao =
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.EncounterFormDao.class);
        io.github.carlos_emr.carlos.commn.model.EncounterForm bcar =
                new io.github.carlos_emr.carlos.commn.model.EncounterForm();
        bcar.setFormTable("formBCAR");
        org.mockito.Mockito.when(encounterFormDao.findAll()).thenReturn(java.util.List.of(bcar));

        RptReportCreator creator = new RptReportCreator(encounterFormDao, sql -> {
            throw new java.sql.SQLException("metadata unavailable");
        });

        assertThat(creator.getWhereJoinClause("formBCAR", true))
                .isEqualTo("formBCAR.demographic_no=demographic.demographic_no");
        assertThatThrownBy(() -> creator.getWhereJoinClause("security", true))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("Invalid report SQL identifier");

        RptReportCreator noDaoCreator = new RptReportCreator(null, sql -> java.util.List.of("pg1_age"));
        assertThatThrownBy(() -> noDaoCreator.getWhereJoinClause("formBCAR", true))
                .isInstanceOf(SecurityException.class);
    }

    @Test
    @DisplayName("should log an unreadable column list once, without its SQL detail")
    void shouldLogOneError_whenColumnMetadataCannotBeRead() {
        assertThat(columnCheckErrors(new SQLException("FAKE detail")))
                .containsExactly("Unable to verify report column metadata (SQLException)");
    }

    @Test
    @DisplayName("should not log an error when others were using every report session")
    void shouldNotLogAnError_whenEveryReportSessionIsInUse() {
        assertThat(columnCheckErrors(new ReportCapacityException())).isEmpty();
    }

    /** Fails the column check, the first query of a form report, and returns what was logged. */
    private static List<String> columnCheckErrors(SQLException failure) {
        var column = new ReportConfig();
        column.setTableName("demographic");
        column.setName("last_name");
        var configuration = mock(ReportConfigDao.class);
        when(configuration.findByReportId(7)).thenReturn(List.of(column));
        var creator = new RptReportCreator(null, sql -> {
            throw failure;
        });
        try (var spring = mockStatic(SpringUtils.class); var log = LogCapture.forLogger(RptReportCreator.class)) {
            spring.when(() -> SpringUtils.getBean(ReportConfigDao.class)).thenReturn(configuration);
            assertThatThrownBy(() -> creator.getSelectField("7")).isInstanceOf(SecurityException.class).hasCause(failure);
            return log.messages();
        }
    }
}

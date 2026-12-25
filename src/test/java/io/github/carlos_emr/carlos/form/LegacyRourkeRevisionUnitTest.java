/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.form.model.BooleanValueForm;
import io.github.carlos_emr.carlos.form.model.FormRourke2017;
import io.github.carlos_emr.carlos.form.model.FormRourke2020;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("form")
class LegacyRourkeRevisionUnitTest {

    private static final String FLAGS = "form_boolean_value";
    private static final Set<String> REQUIRED = Set.of(FLAGS);

    private static Connection transaction(String product) throws SQLException {
        var connection = mock(Connection.class);
        var metadata = mock(DatabaseMetaData.class);
        when(connection.getMetaData()).thenReturn(metadata);
        when(metadata.getDatabaseProductName()).thenReturn(product);
        return connection;
    }

    @Test
    void shouldRequireAnUnsavedDraftAndPositiveChartBeforeAcquiringAnyLocks() {
        var transaction = mock(Connection.class);
        var missingChart = new FormRourke2020();
        var nonpositiveChart = new FormRourke2017();
        var existing = new FormRourke2017();
        existing.setDemographicNo(7);
        existing.setId(123);

        for (var invalid : new BooleanValueForm[]{missingChart, nonpositiveChart, existing}) {
            assertThatThrownBy(() -> LegacyRourkeRevision.requireCurrent(transaction, invalid, "123"))
                    .isInstanceOf(SecurityException.class);
        }
        verifyNoInteractions(transaction);
    }

    @Test
    void shouldRefuseAnotherBooleanFormBeforeConsultingTheChart() {
        var transaction = mock(Connection.class);
        var unrelated = mock(BooleanValueForm.class);
        assertThatThrownBy(() -> LegacyRourkeRevision.requireCurrent(transaction, unrelated, "0"))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(transaction, unrelated);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1\u0662", "１", "-0", "+1", "1 ", "001", "2147483648", "10000000000"})
    void shouldRejectNonCanonicalOrOutOfRangeIdentifiers(String input) {
        assertThatThrownBy(() -> LegacyRourkeRevision.identifier(input))
                .isInstanceOf(StaleFormRevisionException.class);
    }

    @Test
    void shouldPermitBothNewVisitSentinelsAndTheLargestStoredIdentifier() {
        assertThat(LegacyRourkeRevision.identifier("-1")).isZero();
        assertThat(LegacyRourkeRevision.identifier("0")).isZero();
        assertThat(LegacyRourkeRevision.identifier("2147483647")).isEqualTo(Integer.MAX_VALUE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"MariaDB", "MySQL"})
    void shouldRequireExactlyOneTransactionalBaseTableOnTheWritingConnection(String product) throws SQLException {
        var connection = transaction(product);
        var query = mock(PreparedStatement.class);
        var rows = mock(ResultSet.class);
        when(connection.prepareStatement(anyString())).thenReturn(query);
        when(query.executeQuery()).thenReturn(rows);
        when(rows.next()).thenReturn(true, true);

        assertThat(LegacyRourkeRevision.availableTables(connection, REQUIRED)).isFalse();
        var sql = ArgumentCaptor.forClass(String.class);
        verify(connection).prepareStatement(sql.capture());
        assertThat(sql.getValue()).contains("TABLE_SCHEMA = DATABASE()", "TABLE_NAME = ?",
                "TABLE_TYPE = 'BASE TABLE'", "ENGINE = 'InnoDB'").doesNotContain(FLAGS);
        verify(query).setString(1, FLAGS);
        verify(rows).close();
        verify(query).close();
    }

    @Test
    void shouldRefuseAnUnknownDatabaseBeforeAttemptingAnyStatement() throws SQLException {
        var connection = transaction("unknown");
        assertThatThrownBy(() -> LegacyRourkeRevision.availableTables(connection, REQUIRED))
                .isInstanceOf(IllegalStateException.class);
        verify(connection, never()).prepareStatement(anyString());
    }
}

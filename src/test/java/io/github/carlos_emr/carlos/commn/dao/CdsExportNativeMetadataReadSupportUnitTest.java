/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.CdsExportNativeMetadataReadSupport.Table;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column;
import jakarta.persistence.Query;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.util.List;
import org.hibernate.Session;
import org.hibernate.jdbc.ReturningWork;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("unit")
@Tag("cds-export")
class CdsExportNativeMetadataReadSupportUnitTest {
    @Test
    void shouldRejectMissingTable_beforeReadingMetadata() {
        assertThatThrownBy(() -> CdsExportNativeMetadataReadSupport.read(null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("CDS_EXPORT_RECEIPT_TABLE_INVALID");
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 4097})
    void shouldRejectInvalidDriverWidth_beforeFilteringArchivedFields(int width) throws Exception {
        var metadata = mock(ResultSetMetaData.class);
        when(metadata.getColumnCount()).thenReturn(width);
        assertThatThrownBy(() -> read(Table.CVC_IMMUNIZATION, metadata))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("CDS_EXPORT_RECEIPT_COLUMNS_REQUIRES_REVIEW");
    }

    @Test
    void shouldRespectTableBoundaries_whenFilteringReceiptColumns() throws Exception {
        var metadata = mock(ResultSetMetaData.class);
        when(metadata.getColumnCount()).thenReturn(2);
        when(metadata.getColumnName(1)).thenReturn("program_id");
        when(metadata.getColumnName(2)).thenReturn("import_archived_route");
        when(metadata.getColumnTypeName(2)).thenReturn("VARCHAR");

        // The local demographic key is excluded. A vaccine-only name on another
        // table must remain visible for review, even if it shares the archive prefix.
        assertThat(read(Table.DEMOGRAPHIC, metadata))
                .containsExactly(new Column("import_archived_route", "VARCHAR", 0, 0));
    }

    private static List<Column> read(Table table, ResultSetMetaData metadata) throws Exception {
        var session = mock(Session.class);
        var connection = mock(Connection.class);
        var statement = mock(PreparedStatement.class);
        var result = mock(ResultSet.class);
        when(session.unwrap(Session.class)).thenReturn(session);
        when(session.doReturningWork(any())).thenAnswer(invocation ->
                invocation.<ReturningWork<?>>getArgument(0).execute(connection));
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(result);
        when(result.getMetaData()).thenReturn(metadata);
        var query = mock(Query.class);
        try (var reads = mockStatic(CdsExportPatientTableReadSupport.class)) {
            reads.when(() -> CdsExportPatientTableReadSupport.query(eq(session), anyString()))
                    .thenReturn(query);
            return CdsExportNativeMetadataReadSupport.read(session, table);
        }
    }
}

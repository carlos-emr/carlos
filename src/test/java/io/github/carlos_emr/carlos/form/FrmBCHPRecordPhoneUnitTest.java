/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;
import io.github.carlos_emr.carlos.login.DBHelp;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.sql.ResultSet;
import java.util.Properties;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@Tag("unit")
class FrmBCHPRecordPhoneUnitTest {
    @Test
    void shouldPrefillNewAndCurrentChartPhones_inTheBCHPassport() throws Exception {
        FrmBCHPRecord record;
        try (var ignored = mockStatic(SpringUtils.class)) {
            record = new FrmBCHPRecord();
        }
        ResultSet current = mock(ResultSet.class);
        when(current.next()).thenReturn(true);
        when(current.getString("demographic_no")).thenReturn("42");
        when(current.getString("phone")).thenReturn("+14165550100;ext=22");
        when(current.getString("phone2")).thenReturn("+14165550101");
        String display = "416-555-0100 ext. 22  416-555-0101";
        try (var queries = mockStatic(LegacyJdbcQuery.class)) {
            queries.when(() -> LegacyJdbcQuery.getPreparedResultSet(anyString(), eq(42))).thenReturn(current);
            assertThat(record.getFormRecord(null, 42, 0)).containsEntry("pg1_phone", display);
        }
        Properties saved = new Properties();
        saved.setProperty("pg1_phone", "previous form text");
        try (var database = mockStatic(DBHelp.class);
             var forms = mockConstruction(FrmRecordHelp.class, (help, _) ->
                     when(help.getFormRecord(anyString(), eq(42), eq(1))).thenReturn(saved))) {
            database.when(() -> DBHelp.searchDBRecord(anyString(), eq(42))).thenReturn(current);
            assertThat(record.getFormRecord(null, 42, 1)).containsEntry("pg1_phone", "previous form text")
                    .containsEntry("pg1_phone_cur", display);
        }
    }
}

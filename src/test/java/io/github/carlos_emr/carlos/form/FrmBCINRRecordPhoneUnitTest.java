/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.form;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;
import io.github.carlos_emr.carlos.login.DBHelp;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.sql.ResultSet;
import java.util.Properties;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class FrmBCINRRecordPhoneUnitTest {
    @Test
    void shouldShowPhysicalChartPhones_withoutModifyingSavedFormText() throws Exception {
        FrmBCINRRecord record;
        try (var ignored = mockStatic(SpringUtils.class)) {
            record = new FrmBCINRRecord();
        }
        ResultSet current = mock(ResultSet.class);
        when(current.next()).thenReturn(true);
        when(current.getString("phone")).thenReturn("+14165550100;ext=22");
        when(current.getString("phone2")).thenReturn("+14165550101");
        when(current.getString("year_of_birth")).thenReturn("1990");
        when(current.getString("month_of_birth")).thenReturn("01");
        when(current.getString("date_of_birth")).thenReturn("01");
        try (var queries = mockStatic(LegacyJdbcQuery.class)) {
            queries.when(() -> LegacyJdbcQuery.getPreparedResultSet(org.mockito.ArgumentMatchers.anyString(),
                    org.mockito.ArgumentMatchers.eq(42))).thenReturn(current);
            assertThat(record.getFormRecord(null, 42, 0)).containsEntry("c_phone1", "416-555-0100 ext. 22")
                    .containsEntry("c_phone2", "416-555-0101");
        }
        Properties saved = new Properties();
        saved.setProperty("c_phone1", "previous form text");
        try (var database = mockStatic(DBHelp.class);
             var forms = mockConstruction(FrmRecordHelp.class, (help, _) ->
                     when(help.getFormRecord(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.eq(42),
                             org.mockito.ArgumentMatchers.eq(1))).thenReturn(saved))) {
            database.when(() -> DBHelp.searchDBRecord(org.mockito.ArgumentMatchers.anyString(),
                    org.mockito.ArgumentMatchers.eq(42))).thenReturn(current);
            assertThat(record.getFormRecord(null, 42, 1)).containsEntry("c_phone1", "previous form text")
                    .containsEntry("c_phone1_cur", "416-555-0100 ext. 22")
                    .containsEntry("c_phone2_cur", "416-555-0101");
        }
    }
}

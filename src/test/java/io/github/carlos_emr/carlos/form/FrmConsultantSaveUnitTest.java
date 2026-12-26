/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

/** An unselected referral is nullable even under MariaDB strict SQL mode. */
@Tag("form")
class FrmConsultantSaveUnitTest {
    private static final String REFERRAL = "billingreferral_no";

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  "})
    void writeSqlNullForAnUnselectedSpecialist(String value) throws SQLException {
        var posted = new Properties();
        posted.setProperty("comments", "\nFirst line\nSecond line");
        if (value != null) posted.setProperty(REFERRAL, value);
        var bound = bind(posted);
        verify(bound).updateNull(REFERRAL);
        verify(bound, never()).updateString(eq(REFERRAL), anyString());
        verify(bound).updateString("comments", posted.getProperty("comments"));
        assertEquals(value, posted.getProperty(REFERRAL));
    }

    @Test
    void keepTheChosenSpecialistNumber() throws SQLException {
        var posted = new Properties();
        posted.setProperty(REFERRAL, "001234");
        var bound = bind(posted);
        verify(bound).updateString(REFERRAL, "001234");
        verify(bound, never()).updateNull(REFERRAL);
    }

    private static ResultSet bind(Properties fields) throws SQLException {
        var result = mock(ResultSet.class);
        var meta = mock(ResultSetMetaData.class);
        when(result.getMetaData()).thenReturn(meta);
        when(meta.getColumnCount()).thenReturn(2);
        when(meta.getColumnName(1)).thenReturn(REFERRAL);
        when(meta.getColumnTypeName(1)).thenReturn("INT");
        when(meta.getColumnName(2)).thenReturn("comments");
        when(meta.getColumnTypeName(2)).thenReturn("MEDIUMTEXT");
        new FrmRecordHelp().updateResultSet(FrmConsultantRecord.insertProperties(fields), result, true);
        return result;
    }
}

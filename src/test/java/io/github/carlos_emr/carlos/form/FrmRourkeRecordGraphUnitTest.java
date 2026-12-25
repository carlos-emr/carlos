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
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.util.Properties;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mockStatic;

/** The values the original Rourke form hands to its two growth charts, read from a real row. */
@Tag("unit")
@Tag("form")
@DisplayName("Growth chart values of the original Rourke form")
class FrmRourkeRecordGraphUnitTest extends CarlosUnitTestBase {

    @Test
    @DisplayName("should give the charts every column under its name without the page prefix")
    void shouldNameEveryColumn_withoutItsPagePrefix() throws Exception {
        createAndRegisterMock(DemographicManager.class);
        createAndRegisterMock(DemographicExtDao.class);
        try (Connection db = DriverManager.getConnection("jdbc:h2:mem:rourkeGraph;CASE_INSENSITIVE_IDENTIFIERS=TRUE;DATABASE_TO_UPPER=FALSE");
             MockedStatic<LegacyJdbcQuery> queries = mockStatic(LegacyJdbcQuery.class)) {
            queries.when(() -> LegacyJdbcQuery.getPreparedResultSet(anyString(), any(Object[].class)))
                    .thenAnswer(call -> {
                        String sql = call.getArgument(0);
                        createRow(db, sql);
                        PreparedStatement query = db.prepareStatement(sql);
                        query.setInt(1, 7);
                        query.setInt(2, 3);
                        return query.executeQuery();
                    });

            Properties values = new FrmRourkeRecord().getGraph(7, 3);

            assertThat(values).containsEntry("birthDate", "2026/01/02")
                    .containsEntry("date1w", "2026/01/02").containsEntry("date2w", "2026/01/02")
                    .containsEntry("date2y", "2026/01/02")
                    .containsEntry("pName", "c_pName").containsEntry("length", "c_length")
                    .containsEntry("hc1w", "p1_hc1w").containsEntry("ht2y", "p3_ht2y");
            assertThat(values.stringPropertyNames()).noneMatch(name -> name.startsWith("_"));
        }
    }

    /** One row holding a date in each date column, and its own column name in each other one. */
    private static void createRow(Connection db, String sql) throws Exception {
        var columns = Pattern.compile("\\b(?:c|p\\d)_\\w+").matcher(sql).results().map(m -> m.group()).toList();
        try (var statement = db.createStatement()) {
            statement.execute("CREATE TABLE formRourke (demographic_no INT, ID INT, " + columns.stream()
                    .map(c -> c + (c.toLowerCase(java.util.Locale.ROOT).contains("date") ? " DATE" : " VARCHAR(50)"))
                    .collect(Collectors.joining(", ")) + ")");
            statement.execute("INSERT INTO formRourke VALUES (7, 3, " + columns.stream()
                    .map(c -> c.toLowerCase(java.util.Locale.ROOT).contains("date") ? "DATE '2026-01-02'" : "'" + c + "'")
                    .collect(Collectors.joining(", ")) + ")");
        }
    }
}

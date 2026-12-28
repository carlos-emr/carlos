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
import io.github.carlos_emr.carlos.commn.dao.forms.RourkeGrowthDao;
import io.github.carlos_emr.carlos.form.engine.FormJpa;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.sql.Connection;
import java.sql.DriverManager;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
             var jpa = FormJpa.h2(new SingleConnectionDataSource(db, true))) {
            var dao = new RourkeGrowthDao();
            ReflectionTestUtils.setField(dao, "em", jpa.em);
            registerMock(RourkeGrowthDao.class, dao);
            createRow(db);
            FrmRourkeRecord record = new FrmRourkeRecord();
            Properties values = record.getGraph(7, 3);
            assertThat(record.getGraph(7, 0)).isEmpty();
            assertThatThrownBy(() -> record.getGraph(8, 3)).isInstanceOf(IllegalStateException.class);

            assertThat(values).containsEntry("birthDate", "2026/01/02")
                    .containsEntry("date1w", "2026/01/02").containsEntry("date2w", "2026/01/02")
                    .containsEntry("date2y", "2026/01/02")
                    .containsEntry("pName", "c_pName").containsEntry("length", "c_length")
                    .containsEntry("hc1w", "p1_hc1w").containsEntry("ht2y", "p3_ht2y");
            assertThat(values.stringPropertyNames()).noneMatch(name -> name.startsWith("_"));
        }
    }

    /** One row holding a date in each date column, and its own column name in each other one. */
    private static void createRow(Connection db) throws Exception {
        var columns = new ArrayList<>(List.of("c_pName", "c_birthDate", "c_birthWeight", "c_headCirc", "c_length"));
        for (String visit : List.of("1_1w", "1_2w", "1_1m", "1_2m", "2_4m", "2_6m", "2_9m", "2_12m", "3_18m", "3_2y")) {
            String prefix = "p" + visit.substring(0, 2);
            String age = visit.substring(2);
            for (String type : List.of("date", "ht", "wt", "hc")) {
                if (!type.equals("hc") || !age.equals("2y")) columns.add(prefix + type + age);
            }
        }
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

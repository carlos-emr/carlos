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
package io.github.carlos_emr.carlos.commn.dao.forms;

import jakarta.persistence.EntityManager;
import org.hibernate.Session;
import org.hibernate.jdbc.ReturningWork;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.sql.DriverManager;
import java.util.List;
import java.util.StringJoiner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("unit")
class Rourke2009GraphReadUnitTest {
    @Test
    void selectsOnlyTheRequestedChartsRevisionIncludingTheFourYearVisit() throws Exception {
        try (var connection = DriverManager.getConnection("jdbc:h2:mem:;DATABASE_TO_UPPER=FALSE");
             var statement = connection.createStatement()) {
            var fields = new StringJoiner(", ");
            for (var visit : List.of("1_1w", "1_2w", "1_1m", "2_2m", "2_4m", "2_6m",
                    "3_9m", "3_12m", "3_15m", "4_18m", "4_24m", "4_48m")) {
                String prefix = "p" + visit.substring(0, 2);
                String age = visit.substring(2);
                fields.add(prefix + "date" + age + " DATE");
                fields.add(prefix + "ht" + age + " VARCHAR(5)");
                fields.add(prefix + "wt" + age + " VARCHAR(5)");
                if (!age.equals("48m")) fields.add(prefix + "hc" + age + " VARCHAR(5)");
            }
            statement.execute("CREATE TABLE formRourke2009 (ID INT PRIMARY KEY, demographic_no INT, "
                    + "c_pName VARCHAR(60), c_birthDate DATE, c_birthWeight VARCHAR(5), c_headCirc VARCHAR(5), "
                    + "c_length VARCHAR(5), p3_reachesNo TINYINT, " + fields + ")");
            statement.execute("""
                    INSERT INTO formRourke2009 (ID, demographic_no, c_birthDate, p4_date48m, p4_wt48m, p4_ht48m)
                    VALUES (1, 7, '2020-02-29', '2024-02-29', '20', '108'),
                           (2, 7, '2020-02-29', NULL, NULL, NULL)
                    """);
            var manager = mock(EntityManager.class);
            var session = mock(Session.class);
            when(manager.unwrap(Session.class)).thenReturn(session);
            when(session.doReturningWork(any())).thenAnswer(invocation ->
                    invocation.getArgument(0, ReturningWork.class).execute(connection));
            var dao = new Rourke2009DAO() {
                { entityManager = manager; }
            };
            assertThat(dao.findGrowthMeasurements(7, 1))
                    .containsEntry("p4_date48m", "2024-02-29")
                    .containsEntry("p4_wt48m", "20").containsEntry("p4_ht48m", "108")
                    .doesNotContainKey("p3_reachesNo");
            assertThat(dao.findGrowthMeasurements(7, 2))
                    .doesNotContainKeys("p4_date48m", "p4_wt48m", "p4_ht48m");
            assertThatThrownBy(() -> dao.findGrowthMeasurements(8, 1))
                    .isInstanceOf(SecurityException.class);
        }
    }
}

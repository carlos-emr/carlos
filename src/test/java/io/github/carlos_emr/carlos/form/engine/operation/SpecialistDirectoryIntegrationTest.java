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
package io.github.carlos_emr.carlos.form.engine.operation;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDaoImpl;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/** The searches of the referral directory on the server that clinics have. Everything is rolled back. */
@Tag("integration")
@DisplayName("Referral directory on MariaDB")
@EnabledIfSystemProperty(named = ChartLoadersIntegrationTest.PROPERTY, matches = "jdbc:mariadb:.+")
class SpecialistDirectoryIntegrationTest {
    private final OperationFixture fixture = new OperationFixture();

    private static void entry(MappedChart chart, int id, String last, String first, String specialty, String number, String address, boolean isHidden) {
        chart.sql.update("INSERT INTO professionalSpecialists (specId, lName, fName, specType, referralNo, address, hideFromView, deleted, lastUpdated, institutionId, departmentId) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, 0, '2026-01-02', 0, 0)", 987654400 + id, last, first, specialty, number, address, isHidden);
    }

    private static List<Object> names(OperationResult found) {
        assertThat(found.state()).isEqualTo(OperationResult.State.OK);
        return found.rows().stream().map(row -> row.get("formattedName")).toList();
    }

    @Test
    void shouldFindEntries_asTheClinicWroteThem() throws Exception {
        try (var chart = new MappedChart(ProfessionalSpecialist.class)) {
            entry(chart, 1, "FAKEX-Li", "Wei", "Cardiology", "012345", "1 Ville St", false);
            entry(chart, 2, "FAKEX-Li", "Wei", "Cardiology", "012345", "2 Town St", false);
            entry(chart, 3, "FAKEX-Li", "Old", "Cardiology", "012345", "3 Gone St", true);
            entry(chart, 4, "FAKEX-Ada", "Li", "Dermatology", "12345", null, false);
            entry(chart, 5, "FAKEX_100%", null, null, null, null, false);
            var directory = new SpecialistDirectoryOperation(fixture.security, chart.connect(new ProfessionalSpecialistDaoImpl()));

            assertThat(directory.execute(fixture.reading(), Map.of("number", "012345")).rows()).containsExactly(Map.of("number", "012345", "lastName", "FAKEX-Li", "firstName", "Wei",
                    "formattedName", "FAKEX-Li, Wei", "specialty", "Cardiology", "warning", "severalEntries"));
            assertThat(names(directory.execute(fixture.reading(), Map.of("number", "12345")))).containsExactly("FAKEX-Ada, Li");
            assertThat(directory.execute(fixture.reading(), Map.of("number", "0012345")).rows()).containsExactly(Map.of("number", "0012345", "warning", "sharedNumber"));

            assertThat(names(directory.execute(fixture.reading(), Map.of("query", "cardio fakex-li")))).containsExactly("FAKEX-Li, Wei", "FAKEX-Li, Wei");
            assertThat(names(directory.execute(fixture.reading(), Map.of("query", "fakex 1234")))).containsExactly("FAKEX-Ada, Li", "FAKEX-Li, Wei", "FAKEX-Li, Wei");
            assertThat(names(directory.execute(fixture.reading(), Map.of("query", "fakex, li")))).containsExactly("FAKEX-Ada, Li");
            assertThat(names(directory.execute(fixture.reading(), Map.of("query", "X_1 0%")))).containsExactly("FAKEX_100%");

            // Ontario begins with an empty directory, British Columbia with thousands of entries.
            int visible = chart.sql.queryForObject("SELECT COUNT(*) FROM professionalSpecialists WHERE hideFromView = 0 AND deleted = 0", Integer.class);
            var whole = directory.execute(fixture.reading(), Map.of());
            assertThat(names(whole)).hasSize(Math.min(200, visible)).doesNotContain("FAKEX-Li, Old");
            assertThat(whole.rows()).allSatisfy(row -> assertThat(row.get("more")).isEqualTo(visible > 200 ? true : null));
        }
    }
}

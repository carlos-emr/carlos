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
package io.github.carlos_emr.carlos.form.engine.operation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDaoImpl;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.commn.model.PreventionExt;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** States of preventions as old programs and imports left them in the table. Everything is rolled back. */
@Tag("integration")
@DisplayName("States of preventions on MariaDB")
@EnabledIfSystemProperty(named = ChartLoadersIntegrationTest.PROPERTY, matches = "jdbc:mariadb:.+")
class PreventionStatesIntegrationTest {
    private final OperationFixture fixture = new OperationFixture();

    /** {@code yes} is cut to one character by a server that is not strict. */
    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {"0, given, NULL", "1, refused, NULL", "3, external, NULL", "4, unknown, 4", "yes, unknown, y", "'', unknown, NULL", "NULL, unknown, NULL"})
    void shouldNeverSayGiven_whenTheStoredStateIsUnknown(String stored, String status, String text) throws Exception {
        try (var chart = new MappedChart(Prevention.class, PreventionExt.class)) {
            chart.sql.update("INSERT INTO preventions (id, demographic_no, creation_date, prevention_date, provider_no, prevention_type, deleted, refused, never) "
                    + "VALUES (987654401, ?, '2026-01-02 08:00:00', '2026-01-02 08:00:00', '-1', 'FAKE-vaccine', '0', ?, ?)", OperationFixture.PATIENT, stored, stored);
            var catalogue = mock(PreventionCatalogue.class);
            when(catalogue.find(any())).thenReturn(null);
            var list = new PreventionListOperation(fixture.security, chart.connect(new PreventionDaoImpl()), catalogue, mock(ProviderDao.class), mock(ChartDetailLoader.class));

            var result = list.execute(fixture.reading(), Map.of());

            assertThat(result.state()).isEqualTo(OperationResult.State.OK);
            assertThat(result.rows()).singleElement().satisfies(row -> {
                assertThat(row).containsEntry("status", status);
                assertThat(row.get("statusText")).isEqualTo(text);
                assertThat(row.get("never")).isEqualTo("0".equals(stored) ? Boolean.FALSE : "1".equals(stored) ? Boolean.TRUE : null);
            });
        }
    }
}

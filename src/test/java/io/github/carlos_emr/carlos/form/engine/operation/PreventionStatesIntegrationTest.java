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
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.PreventionDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.PreventionExtDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.WorkFlowDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.commn.model.PreventionExt;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.PreventionManagerImpl;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

/** States and dates of preventions as old programs, imports and the original screens leave them in the tables. Everything is rolled back. */
@Tag("integration")
@DisplayName("Preventions on MariaDB")
@EnabledIfSystemProperty(named = ChartLoadersIntegrationTest.PROPERTY, matches = "jdbc:mariadb:.+")
class PreventionStatesIntegrationTest {
    private final OperationFixture fixture = new OperationFixture();

    /** {@code yes} is cut to one character by a server that is not strict. */
    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {"0, given, NULL", "1, refused, NULL", "3, external, NULL", "4, unknown, 4", "yes, unknown, y", "'', unknown, NULL", "NULL, unknown, NULL"})
    void shouldNeverSayGiven_whenTheStoredStateIsUnknown(String stored, String status, String text) throws Exception {
        try (var chart = new MappedChart(Prevention.class, PreventionExt.class, PartialDate.class)) {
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
            assertThat(chart.connect(new PreventionDaoImpl()).findPreventionDTOsByDemographicId(OperationFixture.PATIENT)).singleElement()
                    .satisfies(row -> assertThat(row.isActive()).isEqualTo("0".equals(stored)));
        }
    }

    /** The import leaves an empty text, older programs can have left NULL, and the server gives a blank back as an empty text. */
    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {"'',", "NULL,", "' ',", "0, 0", "1, 1", "x, 0", "4, 0"})
    void shouldSayThatTheStatusIsNotKnown_whenNothingIsStored(String stored, String shown) throws Exception {
        try (var chart = new MappedChart(Prevention.class, PreventionExt.class, PartialDate.class); var beans = mockStatic(SpringUtils.class)) {
            var patients = mock(DemographicManager.class);
            when(patients.getDemographic(any(LoggedInInfo.class), any(Integer.class))).thenReturn(new Demographic());
            var preventions = chart.connect(new PreventionDaoImpl());
            var daos = Map.<String, Object>of("preventionDao", preventions, "preventionExtDao", chart.connect(new PreventionExtDaoImpl()), "partialDateDao", chart.connect(new PartialDateDaoImpl()));
            beans.when(() -> SpringUtils.getBean(any(Class.class))).thenAnswer(call -> call.getArgument(0) == DemographicManager.class ? patients
                    : daos.values().stream().filter(((Class<?>) call.getArgument(0))::isInstance).findFirst().orElse(null));
            var original = new HashMap<String, Object>();
            daos.keySet().forEach(name -> original.put(name, ReflectionTestUtils.getField(PreventionData.class, name)));
            chart.sql.update("INSERT INTO preventions (id, demographic_no, creation_date, prevention_date, provider_no, prevention_type, deleted, refused, never) "
                    + "VALUES (987654401, ?, '2026-01-02 08:00:00', '2026-01-02 08:00:00', '-1', 'FAKE-vaccine', '0', ?, '0')", OperationFixture.PATIENT, stored);
            var before = chart.sql.queryForObject("SELECT CONCAT(IFNULL(HEX(refused), 'NULL'), LENGTH(refused) IS NULL) FROM preventions WHERE id = 987654401", String.class);
            try {
                daos.forEach((name, dao) -> ReflectionTestUtils.setField(PreventionData.class, name, dao));

                // The list of the chart, its print and the reports read these rows.
                assertThat(PreventionData.getPreventionData(fixture.user, null, OperationFixture.PATIENT)).singleElement()
                        .satisfies(row -> assertThat(row).containsEntry("refused", shown == null ? "" : shown));
                assertThat(PreventionData.lacksOutcome(987654401)).as("the edit page").isEqualTo(shown == null);
            } finally {
                original.forEach((name, dao) -> ReflectionTestUtils.setField(PreventionData.class, name, dao));
            }
            var loaded = preventions.find(987654401);
            // FHIR, DHIR, the report rules and the block of the chart read the record itself.
            assertThat(loaded.lacksOutcome()).isEqualTo(shown == null);
            assertThat(loaded.isComplete()).isEqualTo("0".equals(shown));
            chart.entities.flush();
            assertThat(chart.sql.queryForObject("SELECT CONCAT(IFNULL(HEX(refused), 'NULL'), LENGTH(refused) IS NULL) FROM preventions WHERE id = 987654401", String.class))
                    .as("what is stored stays").isEqualTo(before);
        }
    }

    /** What one package adds, a package reads, and gives back when somebody corrects another detail of it. */
    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"2015, 2015-01-01 00:00:00, YYYY", "2015-03, 2015-03-01 00:00:00, YYYY-MM", "2015-03-01, 2015-03-01 00:00:00, none"})
    void shouldKeepWhatIsKnownOfTheDate_whenAPreventionIsCorrected(String text, String day, String format) throws Exception {
        try (var chart = new MappedChart(Prevention.class, PreventionExt.class, PartialDate.class); var audit = mockStatic(LogAction.class)) {
            var preventions = chart.connect(new PreventionDaoImpl());
            var catalogue = mock(PreventionCatalogue.class);
            when(catalogue.find(any())).thenReturn(null);
            var list = new PreventionListOperation(fixture.security, preventions, catalogue, mock(ProviderDao.class), new ChartDetailLoader(chart.sql.getDataSource()));
            var append = new PreventionAppendOperation(fixture.security, new PreventionManagerImpl(preventions, chart.connect(new PreventionExtDaoImpl()), null, null, null, fixture.security),
                    catalogue, mock(ProviderDao.class), mock(WorkFlowDao.class), chart.connect(new PartialDateDaoImpl()),
                    mock(io.github.carlos_emr.carlos.provider.model.PreventionManager.class));
            var retire = new PreventionRetireOperation(fixture.security, preventions, catalogue, mock(WorkFlowDao.class), mock(io.github.carlos_emr.carlos.provider.model.PreventionManager.class));
            var input = new HashMap<String, Object>(Map.of("type", "FAKE-partial", "unlisted", true, "status", "given", "provider", "-1", "extension.providerName", "FAKE Nurse", "dateText", text));

            for (int round = 1; round <= 2; round++) {
                fixture.write(append, input);
                chart.entities.flush();
                chart.entities.clear();
                var row = list.execute(fixture.reading(), Map.of("types", List.of("FAKE-partial"))).rows().getFirst();
                assertThat(row).containsEntry("dateText", text);
                assertThat(row.get("date")).isEqualTo(format == null ? LocalDate.of(2015, 3, 1) : null);
                assertThat(chart.sql.queryForMap("SELECT CAST(p.prevention_date AS CHAR) AS day, d.format FROM preventions p "
                        + "LEFT JOIN partial_date d ON d.table_name = 4 AND d.field_name = 7 AND d.table_id = p.id WHERE p.id = ?", row.get("id")))
                        .containsEntry("day", day).containsEntry("format", format);
                input.putAll(Map.of("dateText", row.get("dateText"), "extension.lot", "FAKE-" + round));
                fixture.write(retire, Map.of("id", row.get("id"), "types", List.of("FAKE-partial")));
                chart.entities.flush();
            }
            assertThat(list.execute(fixture.reading(), Map.of("types", List.of("FAKE-partial"))).rows()).isEmpty();
        }
    }
}

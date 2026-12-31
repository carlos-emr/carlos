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
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.PreventionDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.PreventionExtDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.WorkFlowDao;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.commn.model.PreventionExt;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.PreventionManagerImpl;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** States and dates of preventions as old programs, imports and the original screens leave them in the tables. Everything is rolled back. */
@Tag("integration")
@DisplayName("Preventions on MariaDB")
@EnabledIfSystemProperty(named = ChartLoadersIntegrationTest.PROPERTY, matches = "jdbc:mariadb:.+")
class PreventionStatesIntegrationTest {
    private final OperationFixture fixture = new OperationFixture();
    /** Knows none of these types. */
    private final PreventionCatalogue catalogue = mock(PreventionCatalogue.class, _ -> null);

    private static void stored(MappedChart chart, int id, int patient, String deleted, String refused, String never) {
        chart.sql.update("INSERT INTO preventions (id, demographic_no, creation_date, prevention_date, provider_no, prevention_type, deleted, refused, never, next_date, lastUpdateDate) "
                + "VALUES (?, ?, '2026-01-02 08:00:00', '2026-01-02 08:00:00', '-1', 'FAKE-vaccine', ?, ?, ?, '2027-01-02', '2026-01-02 08:00:00')", id, patient, deleted, refused, never);
    }

    private PreventionListOperation list(MappedChart chart) {
        return new PreventionListOperation(fixture.security, new StoredPreventionDao(OperationFixture.queries(chart.entities)), catalogue, mock(ProviderDao.class),
                new ChartDetailLoader(OperationFixture.queries(chart.entities)));
    }

    private PreventionRetireOperation retire(MappedChart chart) {
        return new PreventionRetireOperation(fixture.security, new StoredPreventionDao(OperationFixture.queries(chart.entities)), catalogue, mock(WorkFlowDao.class),
                mock(io.github.carlos_emr.carlos.provider.model.PreventionManager.class));
    }

    private PreventionAppendOperation append(MappedChart chart) {
        return new PreventionAppendOperation(fixture.security, new PreventionManagerImpl(chart.connect(new PreventionDaoImpl()), chart.connect(new PreventionExtDaoImpl()), null, null, null,
                fixture.security), catalogue, mock(ProviderDao.class), mock(WorkFlowDao.class), chart.connect(new PartialDateDaoImpl()),
                mock(io.github.carlos_emr.carlos.provider.model.PreventionManager.class), mock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class));
    }

    /** {@code yes} is cut to one character by a server that is not strict. The other prevention of the chart is always there and always given. */
    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {"0, given, NULL", "1, refused, NULL", "3, external, NULL", "4, unknown, 4", "yes, unknown, y", "'', unknown, NULL", "' ', unknown, NULL",
            "NULL, unknown, NULL"})
    void shouldNeverSayGiven_whenTheStoredStateIsUnknown(String stored, String status, String text) throws Exception {
        try (var chart = new MappedChart(Prevention.class, PreventionExt.class, PartialDate.class)) {
            stored(chart, 987654401, OperationFixture.PATIENT, "0", stored, stored);
            stored(chart, 987654402, OperationFixture.PATIENT, "0", "0", "0");

            var result = list(chart).execute(fixture.reading(), Map.of());

            assertThat(result.state()).isEqualTo(OperationResult.State.OK);
            assertThat(result.rows()).extracting(row -> row.get("id"), row -> row.get("status"), row -> row.get("statusText"), row -> row.get("never"))
                    .containsExactly(tuple("987654401", status, text, "0".equals(stored) ? Boolean.FALSE : "1".equals(stored) ? Boolean.TRUE : null), tuple("987654402", "given", null, false));
            assertThat(list(chart).execute(fixture.reading(), Map.of("status", "given")).rows()).hasSize("0".equals(stored) ? 2 : 1);
        }
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {"NULL", "''", "' '", "4"})
    void shouldLoadTheMappedRowWithoutCountingADose_whenStatusIsUnknown(String status) throws Exception {
        try (var chart = new MappedChart(Prevention.class, PreventionExt.class, PartialDate.class)) {
            stored(chart, 987654401, OperationFixture.PATIENT, "0", status, null);
            Prevention row = chart.entities.find(Prevention.class, 987654401);
            assertThat(row.isComplete()).isFalse();
            assertThat(row.isRefused()).isFalse();
            assertThat(row.isNever()).isFalse();
            assertThat(row.getRefusedRawValue()).isEqualTo(-1);
        }
    }

    /** An unknown status must not disrupt other chart operations. */
    @Test
    void shouldReadAddAndRetire_besideAPreventionWithoutAStatus() throws Exception {
        try (var chart = new MappedChart(Prevention.class, PreventionExt.class, PartialDate.class); var audit = mockStatic(LogAction.class)) {
            stored(chart, 987654401, OperationFixture.PATIENT, "0", null, null);
            stored(chart, 987654402, OperationFixture.PATIENT, "0", "0", "0");
            stored(chart, 987654403, OperationFixture.PATIENT, "1", "0", "0");
            stored(chart, 987654404, OperationFixture.PATIENT, null, "0", "0");
            stored(chart, 987654405, OperationFixture.PATIENT + 1, "0", "0", "0");
            stored(chart, 987654406, OperationFixture.PATIENT, "", "0", "0");
            for (int id = 987654401; id <= 987654406; id++) {
                for (var detail : List.of(new Object[] {id, "lot", " FAKE-old "}, new Object[] {id, "lot", " FAKE-" + id + ' '}, new Object[] {id, "providerName", "FAKE Nurse"},
                        new Object[] {id, "empty", " "}, new Object[] {id, null, "FAKE"})) {
                    chart.sql.update("INSERT INTO preventionsExt (prevention_id, keyval, val) VALUES (?, ?, ?)", detail);
                }
            }
            var types = List.of("FAKE-vaccine");

            var rows = list(chart).execute(fixture.reading(), Map.of("types", types)).rows();
            assertThat(rows).extracting(row -> row.get("id")).containsExactly("987654401", "987654402", "987654404", "987654406");
            assertThat(rows.getFirst()).containsExactlyInAnyOrderEntriesOf(Map.of("id", "987654401", "type", "FAKE-vaccine", "status", "unknown", "date", LocalDate.of(2026, 1, 2),
                    "dateText", "2026-01-02", "nextDate", LocalDate.of(2027, 1, 2), "providerNumber", "-1", "provider", "FAKE Nurse", "extension.lot", "FAKE-987654401",
                    "extension.providerName", "FAKE Nurse"));
            assertThat(rows.get(1)).containsEntry("id", "987654402").containsEntry("status", "given").containsEntry("extension.lot", "FAKE-987654402");

            var added = fixture.write(append(chart), Map.of("type", "FAKE-vaccine", "unlisted", true, "status", "refused", "provider", "-1", "date", LocalDate.of(2026, 1, 3))).rows()
                    .getFirst().get("id");
            for (var id : List.of("987654403", "987654405", "987654499")) {
                OperationFixture.assertRefused(() -> fixture.write(retire(chart), Map.of("id", id, "types", types)), "entry.gone");
            }
            for (var id : List.of("987654401", "987654404", "987654406")) {
                fixture.write(retire(chart), Map.of("id", id, "types", types));
            }
            OperationFixture.assertRefused(() -> fixture.write(retire(chart), Map.of("id", "987654401", "types", types)), "entry.gone");

            // The next decision of the same save already has to know it.
            assertThat(list(chart).execute(fixture.reading(), Map.of("types", types)).rows()).extracting(row -> row.get("id"), row -> row.get("status"))
                    .containsExactly(tuple("987654402", "given"), tuple(added, "refused"));
            assertThat(chart.sql.queryForList("SELECT CONCAT_WS(' ', id, IFNULL(deleted, 'NULL'), IFNULL(refused, 'NULL'), IFNULL(never, 'NULL'), prevention_date, next_date, "
                    + "lastUpdateDate > '2026-01-02 08:00:00') FROM preventions WHERE id BETWEEN 987654401 AND 987654406 ORDER BY id", String.class)).containsExactly(
                    "987654401 1 NULL NULL 2026-01-02 08:00:00 2027-01-02 1", "987654402 0 0 0 2026-01-02 08:00:00 2027-01-02 0", "987654403 1 0 0 2026-01-02 08:00:00 2027-01-02 0",
                    "987654404 1 0 0 2026-01-02 08:00:00 2027-01-02 1", "987654405 0 0 0 2026-01-02 08:00:00 2027-01-02 0",
                    "987654406 1 0 0 2026-01-02 08:00:00 2027-01-02 1");
        }
    }

    /** What one package adds, a package reads, and gives back when somebody corrects another detail of it. */
    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"2015, 2015-01-01 00:00:00, YYYY", "2015-03, 2015-03-01 00:00:00, YYYY-MM", "2015-03-01, 2015-03-01 00:00:00, none"})
    void shouldKeepWhatIsKnownOfTheDate_whenAPreventionIsCorrected(String text, String day, String format) throws Exception {
        try (var chart = new MappedChart(Prevention.class, PreventionExt.class, PartialDate.class); var audit = mockStatic(LogAction.class)) {
            var input = new HashMap<String, Object>(Map.of("type", "FAKE-partial", "unlisted", true, "status", "given", "provider", "-1", "extension.providerName", "FAKE Nurse", "dateText", text));

            for (int round = 1; round <= 2; round++) {
                fixture.write(append(chart), input);
                var row = list(chart).execute(fixture.reading(), Map.of("types", List.of("FAKE-partial"))).rows().getFirst();
                assertThat(row).containsEntry("dateText", text);
                assertThat(row.get("date")).isEqualTo(format == null ? LocalDate.of(2015, 3, 1) : null);
                assertThat(chart.sql.queryForMap("SELECT CAST(p.prevention_date AS CHAR) AS day, d.format FROM preventions p "
                        + "LEFT JOIN partial_date d ON d.table_name = 4 AND d.field_name = 7 AND d.table_id = p.id WHERE p.id = ?", row.get("id")))
                        .containsEntry("day", day).containsEntry("format", format);
                input.putAll(Map.of("dateText", row.get("dateText"), "extension.lot", "FAKE-" + round));
                fixture.write(retire(chart), Map.of("id", row.get("id"), "types", List.of("FAKE-partial")));
            }
            assertThat(list(chart).execute(fixture.reading(), Map.of("types", List.of("FAKE-partial"))).rows()).isEmpty();
        }
    }
}

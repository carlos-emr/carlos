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
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryPlanner.Group;
import io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportReviewException;
import java.time.ZoneId;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

/** Detached assembly only. Reuses the existing owned-database guard and complete CDS capture. */
@Tag("integration")
@Tag("cds-export")
@EnabledIfSystemProperty(named = "cds.export.test.properties", matches = ".+")
final class CdsExportPartitionMariaDbIntegrationTest {
    private final CdsExportDataSummaryMariaDbIntegrationTest harness = new CdsExportDataSummaryMariaDbIntegrationTest();

    @BeforeEach
    void setup() throws Exception {
        harness.setup();
    }

    @AfterEach
    void cleanup() throws Exception {
        harness.closeRehearsal();
    }

    private int mountedId() {
        var sql = harness.rehearsalDatabase();
        var boundary = sql.queryForObject("""
                SELECT AUTO_INCREMENT FROM information_schema.TABLES WHERE TABLE_SCHEMA=DATABASE()
                  AND TABLE_NAME='formRourke2009_archive'
                """, Integer.class);
        assertThat(boundary).isGreaterThan(734017);
        var id = sql.queryForObject("SELECT ID FROM native_rourke2009 WHERE demographic_no=555005", Integer.class);
        assertThat(id).isGreaterThanOrEqualTo(boundary);
        return id;
    }

    @Test
    void shouldCaptureArchiveAndGuidesAsOneHistory_withoutOtherChartRows() throws Exception {
        String mounted = Integer.toString(mountedId());
        var captured = harness.capture(555005);
        var historical = captured.rows().get("formRourke2009_archive");
        assertThat(historical).extracting(row -> row.text("ID")).containsExactly("734001", "734017");
        assertThat(historical).extracting(row -> row.text("c_birthRemarks"))
                .containsExactly("Suivi de l'enfant à jour 0", "Suivi de l'enfant à jour 2");
        assertThat(historical).extracting(row -> row.text("p1_pConcern1w")).containsExactly(null, " ");
        var physical = harness.rehearsalDatabase().query(
                "SELECT * FROM formRourke2009_archive WHERE demographic_no=555005 ORDER BY ID",
                (result, ignored) -> {
                    var values = new java.util.TreeMap<String, String>();
                    var metadata = result.getMetaData();
                    for (int column = 1; column <= metadata.getColumnCount(); column++)
                        values.put(metadata.getColumnName(column), result.getString(column));
                    return values;
                });
        assertThat(physical).hasSameSizeAs(historical);
        for (int index = 0; index < physical.size(); index++) {
            var row = historical.get(index);
            assertThat(row.values().keySet()).isEqualTo(physical.get(index).keySet());
            physical.get(index).forEach((name, value) -> assertThat(row.text(name)).as(name).isEqualTo(value));
        }
        if (historical.getFirst().values().containsKey("p1_stoolUrine1wNo")) {
            assertThat(historical).allMatch(row -> row.values().size() == 813);
            var latest = historical.getLast();
            assertThat(latest.text("p1_hemoScreen1w")).isNull();
            assertThat(latest.text("p1_hepatitisVaccine1m")).isEqualTo("0");
            assertThat(latest.text("p1_hepatitisVaccine1w")).isEqualTo("1");
            assertThat(latest.text("p2_tb6m")).isEqualTo("7");
        } else {
            assertThat(historical).allMatch(row -> row.values().size() == 1227);
        }
        assertThat(captured.rows().get("native_rourke2009")).extracting(row -> row.text("c_birthRemarks"))
                .containsExactly("Saved follow-up été");
        assertThat(captured.rows().get("native_rourke2009_p1")).extracting(row -> row.text("p1_pConcern1w"))
                .containsExactly("Updated ☃");
        var groups = CdsExportDataSummaryPlanner.plan(captured.rows(), ZoneId.of("America/Toronto"));
        assertThat(groups).noneMatch(Group::detached);
        assertThat(groups).extracting(Group::id).containsExactly("734001", "734017", mounted);
        assertThat(groups).extracting(Group::subClass).containsExactly(
                "formRourke2009 revision 1 of 3", "formRourke2009 revision 2 of 3",
                "formRourke2009 revision 3 of 3");
        assertThat(groups.getLast().rows()).hasSize(5).allMatch(row -> mounted.equals(row.text("ID")));
        assertThat(groups.getLast().rows().stream().mapToInt(row -> row.values().size()).sum()).isEqualTo(1231);
        assertThat(harness.emit(groups, 555005)).isEqualTo(3L);

        var other = harness.capture(555006);
        var otherGroups = CdsExportDataSummaryPlanner.plan(other.rows(), ZoneId.of("America/Toronto"));
        assertThat(otherGroups).extracting(Group::id).containsExactly("734009");
        assertThat(otherGroups.getFirst().rows()).hasSize(1);
        assertThat(otherGroups.getFirst().root().text("p1_pConcern1w")).isEmpty();
        assertThat(harness.emit(otherGroups, 555006)).isEqualTo(1L);
    }

    @Test
    void shouldRefuseCrossChartAncestry_bothAtPreflightAndDirectGuideRead() {
        var sql = harness.rehearsalDatabase();
        int mounted = mountedId();
        String change = """
                UPDATE native_form_ledger SET source_id=?
                WHERE native_table='formRourke2009' AND demographic_no=555005 AND record_id=?
                  AND editor_id='f172800e-d815-4281-8fdc-3b8fd7c4521b'
                  AND command_sha256=UNHEX(SHA2('synthetic-cds-rehearsal',256)) AND source_id=?
                """;
        assertThat(sql.update(change, 734009, mounted, 734017)).isOne();
        try {
            assertThatThrownBy(() -> harness.capture(555005)).isInstanceOf(CdsExportReviewException.class);
            assertThatThrownBy(() -> harness.readRehearsalPage(555005)).isInstanceOf(CdsExportReviewException.class);
        } finally {
            assertThat(sql.update(change, 734017, mounted, 734009)).isOne();
        }
    }
}

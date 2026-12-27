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
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.commn.dao.CdsExportDataSummaryReadDao;
import io.github.carlos_emr.carlos.commn.dao.CdsExportO19ArchiveReadSupport;
import io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport;
import io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto;
import io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto.Column;
import io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportSourceCatalogue;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The accepted schema digests of a capture scope are derived from the packaged contracts once and
 * then reused by every read; a scope the contracts refuse is refused on every read.
 */
@Tag("unit")
@Tag("cds-export")
class CdsExportSourceSchemaValidatorUnitTest {
    private final CdsExportSourceSchemaValidator validator = new CdsExportSourceSchemaValidator();

    @Test
    void shouldBindEveryRourke2009Answer_toItsOwnProvincialSchema() throws Exception {
        String table = "formRourke2009";
        var registered = new CdsExportDataSummarySourceReader(
                new CdsExportDataSummaryReadDao(), CdsExportDataSummaryReadDao.plan(table));
        var profiles = CdsExportSourceCatalogue.current().profiles();
        var ontario = profiles.getFirst().tables().get(table);
        var bc = profiles.getLast().tables().get(table);
        var onFields = registered.columns();
        var bcFields = new HashSet<String>();
        bc.columns().forEach(column -> bcFields.add(column.name()));
        assertThat(onFields).hasSize(1227).doesNotContain("p1_2ndSmokeNo");
        assertThat(bcFields).hasSize(1515).containsAll(onFields)
                .contains("p1_2ndSmokeNo", "p4_weanPacifier18mNo");

        var reader = registered.forColumns(bcFields);
        assertThat(reader.columns()).isEqualTo(bcFields);
        assertThat(reader.plan().keys()).containsExactly("ID");
        assertThat(reader.categories()).isEqualTo(registered.categories());
        assertThat(registered.columns()).isEqualTo(onFields);
        var onHash = validator.verify(table, ontario, onFields);
        var bcHash = validator.verify(table, bc, bcFields);
        assertThat(onHash).isNotEqualTo(bcHash);
        assertThat(validator.acceptedSha256(table, onFields)).containsExactly(onHash);
        assertThat(validator.acceptedSha256(table, bcFields)).containsExactly(bcHash);
        assertThatThrownBy(() -> validator.verify(table, bc, onFields)).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> validator.verify(table, ontario, bcFields)).isInstanceOf(IOException.class);
        var mixed = new CdsExportTableSchemaDto(table, ontario.engine(), bc.columns(), bc.primaryKeyColumns());
        assertThatThrownBy(() -> validator.verify(table, mixed, bcFields)).isInstanceOf(IOException.class);

        bcFields.remove("p1_2ndSmokeNo");
        assertThatThrownBy(() -> registered.forColumns(bcFields)).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> validator.acceptedSha256(table, bcFields)).isInstanceOf(IOException.class);
        bcFields.add("unreviewedColumn");
        assertThatThrownBy(() -> registered.forColumns(bcFields)).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> validator.acceptedSha256(table, bcFields)).isInstanceOf(IOException.class);
    }

    @Test
    void shouldReturnTheSameDigests_onEveryReadOfAScope() throws Exception {
        var columns = Set.copyOf(CdsExportDataSummaryReadDao.plan("tickler").columns());
        var first = validator.acceptedSha256("tickler", columns);
        // Another equal set, in another order and of another class, finds the same digests.
        var again = validator.acceptedSha256("tickler", new HashSet<>(columns));

        assertThat(first).isNotEmpty().allMatch(digest -> digest.matches("[0-9a-f]{64}"));
        assertThat(again).isEqualTo(first);
    }

    @Test
    void shouldAcceptTheInstalledDrugTable_forEachProvincialSchema() throws Exception {
        for (var profile : io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportSourceCatalogue.current().profiles()) {
            var drugs = profile.tables().get("drugs");
            var columns = drugs.columns().stream().map(column -> column.name()).collect(java.util.stream.Collectors.toSet());
            assertThat(validator.verify(drugs, columns)).matches("[0-9a-f]{64}");
        }
    }

    @Test
    void shouldAcceptOnlyReviewedOscarColumns_forBothProvincialSchemas() throws Exception {
        var fields = Set.copyOf(CdsExportPatientTableReadSupport.Plan.CVC_IMMUNIZATION.columns());
        String route = "import_archived_route";
        var location = new Column("import_archived_contentLocation", "varchar(255)", "YES",
                "latin1", "latin1_swedish_ci", null);
        for (var profile : CdsExportSourceCatalogue.current().profiles()) {
            var dhir = profile.tables().get("DHIRSubmissionLog");
            var status = new Column("import_archived_status", "varchar(255)", "YES",
                    "latin1", "latin1_swedish_ci", null);
            assertThat(CdsExportO19ArchiveReadSupport.nativeSchema(withColumn(withColumn(dhir, location), status)))
                    .isEqualTo(dhir);
            var form = profile.tables().get("formRourke2017");
            var id = new Column("import_archived_ID", "int(10)", "YES", null, null, null);
            assertThat(CdsExportO19ArchiveReadSupport.nativeSchema(withColumn(form, id))).isEqualTo(form);
            var unexpected = new Column("import_archived_ID", "int(10)", "NO", null, null, null);
            assertThat(CdsExportO19ArchiveReadSupport.nativeSchema(withColumn(form, unexpected)))
                    .isEqualTo(withColumn(form, unexpected));
            var queue = profile.tables().get("erefer_attachment");
            var flag = new Column("import_archived_archived", "tinyint(1)", "YES", null, null, null);
            assertThat(CdsExportO19ArchiveReadSupport.nativeSchema(withColumn(queue, flag))).isEqualTo(queue);
            var stock = profile.tables().get("CVCImmunization");
            var digest = validator.verify(stock, fields);
            var archived = new Column(route, "varchar(10)", "YES", "utf8mb4", "utf8mb4_general_ci", null);
            var imported = withColumn(stock, archived);
            assertThat(validator.verify(imported, fields)).isEqualTo(digest);
            var overreach = new HashSet<>(fields);
            overreach.add(route);
            assertThatThrownBy(() -> validator.verify(imported, overreach))
                    .hasMessage("CDS_EXPORT_SOURCE_SCHEMA_REQUIRES_REVIEW");
            // The import copies the type and encoding of the clinic's own column.
            for (var copied : List.of(
                    new Column(route, "varchar(255)", "YES", "latin1", "latin1_swedish_ci", null),
                    new Column(route, "varchar(10)", "YES", "latin1", "latin1_bin", null)))
                assertThat(validator.verify(withColumn(stock, copied), fields)).isEqualTo(digest);
            for (var unreviewed : List.of(
                    location,
                    new Column("import_archived_clinicField", "varchar(10)", "YES", "latin1", "latin1_swedish_ci", null),
                    new Column(route, "varchar(10)", "NO", "latin1", "latin1_swedish_ci", null),
                    new Column(route, "varchar(10)", "YES", "latin1", "latin1_swedish_ci", "displayName"))) {
                var drift = withColumn(stock, unreviewed);
                assertThatThrownBy(() -> validator.verify(drift, fields))
                        .hasMessage("CDS_EXPORT_SOURCE_SCHEMA_REQUIRES_REVIEW");
            }
        }
    }

    @Test
    void shouldAcceptTheImportedRourke2017Table_forEachProvincialSchema() throws Exception {
        for (var profile : CdsExportSourceCatalogue.current().profiles()) {
            var form = profile.tables().get("formRourke2017");
            var fields = Set.copyOf(CdsExportDataSummaryReadDao.plan("formRourke2017").columns());
            var imported = withColumn(form, new Column("import_archived_ID", "int(10)", "YES", null, null, null));

            var digest = validator.verify("formRourke2017", form, fields);
            assertThat(validator.verify("formRourke2017", imported, fields)).isEqualTo(digest);
            assertThat(validator.acceptedSha256("formRourke2017", fields)).contains(digest);

            for (var unreviewed : List.of(
                    new Column("import_archived_clinicField", "int(10)", "YES", null, null, null),
                    new Column("import_archived_ID", "int(10)", "NO", null, null, null))) {
                var drift = withColumn(form, unreviewed);
                assertThatThrownBy(() -> validator.verify("formRourke2017", drift, fields))
                        .hasMessage("CDS_EXPORT_SOURCE_SCHEMA_REQUIRES_REVIEW");
            }
            var overreach = new HashSet<>(fields);
            overreach.add("import_archived_ID");
            assertThatThrownBy(() -> validator.verify("formRourke2017", imported, overreach))
                    .hasMessage("CDS_EXPORT_SOURCE_SCHEMA_REQUIRES_REVIEW");
        }
    }

    private static CdsExportTableSchemaDto withColumn(CdsExportTableSchemaDto stock, Column column) {
        var fields = new ArrayList<>(stock.columns());
        fields.add(column);
        fields.sort(java.util.Comparator.comparing(Column::name));
        return new CdsExportTableSchemaDto(stock.table(), stock.engine(), fields, stock.primaryKeyColumns());
    }

    @Test
    void shouldRefuseAScopeOutsideItsContract_onEveryRead() throws Exception {
        var columns = new HashSet<>(CdsExportDataSummaryReadDao.plan("tickler").columns());
        columns.add("not_a_column");
        for (int read = 0; read < 2; read++)
            assertThatThrownBy(() -> validator.acceptedSha256("tickler", columns))
                    .isInstanceOf(IOException.class)
                    .hasMessage("CDS_EXPORT_SOURCE_SCHEMA_REQUIRES_REVIEW");
        for (int read = 0; read < 2; read++)
            assertThatThrownBy(() -> validator.acceptedSha256("not_a_reviewed_table", Set.of("id")))
                    .isInstanceOf(IOException.class);
    }
}

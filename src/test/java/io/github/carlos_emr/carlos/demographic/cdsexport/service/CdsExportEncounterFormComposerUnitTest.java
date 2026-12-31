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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.commn.dao.CdsExportDataSummaryReadDao;
import io.github.carlos_emr.carlos.commn.dao.CdsExportPhysicalSchemaReadSupport;
import io.github.carlos_emr.carlos.commn.dao.CdsExportPrintedFormReadDao;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportCapturedTableDto;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportCapturedTableDto.ReportRendering;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryPlanner.Group;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryPlanner.Row;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryPlanner.Value;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryRegistry.Kind;
import io.github.carlos_emr.carlos.demographic.cdsexport.support.CdsExportSourceCatalogue;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.compiler.SampleRourke;
import io.github.carlos_emr.carlos.form.engine.lifecycle.CapturedReportService;
import io.github.carlos_emr.carlos.form.engine.lifecycle.ReportCommand;
import io.github.carlos_emr.carlos.form.engine.store.CapturedRecord;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.form.model.FormRourke2017;
import io.github.carlos_emr.carlos.form.model.FormRourke2020;
import jakarta.persistence.Column;
import jakarta.persistence.Transient;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.demographic.cdsexport.dto.CdsExportCapturedTableDto.ReportRevision;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

/**
 * The current Rourke 2017 or 2020 revision prints only through an approved installed package, from
 * the captured revision, checkbox and note rows. With no package there is no PDF, only a reason.
 */
@Tag("unit")
@Tag("cds-export")
@Tag("report")
class CdsExportEncounterFormComposerUnitTest extends CarlosUnitTestBase {

    @Test
    void reportRevisionRoundTripsWithoutPrivateLedgerMetadataAndPreservesOldManifestShape() throws Exception {
        var json = new ObjectMapper();
        var columns = Set.of("ID", "demographic_no");
        String sha = "a".repeat(64);
        var pin = new ReportRevision(27, "formRourke2017", 12, "rourke-2017", "2017", sha);
        var table = new CdsExportCapturedTableDto(columns, 1, sha, List.of(), List.of(), pin);
        String encoded = json.writeValueAsString(table);
        assertThat(encoded).contains("reportRevision").doesNotContain("editor", "provider", "security", "command");
        assertThat(json.readValue(encoded, CdsExportCapturedTableDto.class)).isEqualTo(table);
        var legacy = new CdsExportCapturedTableDto(columns, 1, sha);
        String original = json.writeValueAsString(legacy);
        assertThat(original).doesNotContain("reportRevision", "formRevisions");
        assertThat(json.readValue(original, CdsExportCapturedTableDto.class)).isEqualTo(legacy);
    }

    @Test
    void shouldRoundTripOnePinPerEngineHistory_andRefuseDuplicateOrUnboundPins() throws Exception {
        var json = new ObjectMapper();
        var columns = Set.of("revision_id", "demographic_no", "snapshot", "snapshot_sha256");
        String sha = "e".repeat(64);
        String table = CdsExportDataSummaryRegistry.ENGINE_REVISIONS;
        var first = new ReportRevision(27, table, 1, "route", "spring", sha);
        var second = new ReportRevision(27, table, 3, "diary", "winter", sha);
        var scope = new CdsExportCapturedTableDto(columns, 3, sha, List.of(), List.of(), null, List.of(first, second));
        assertThat(json.readValue(json.writeValueAsBytes(scope), CdsExportCapturedTableDto.class)).isEqualTo(scope);
        for (var invalid : List.of(List.of(first, first), List.of(new ReportRevision(27, table, 2, null, null, null)))) {
            assertThatThrownBy(() -> new CdsExportCapturedTableDto(columns, 3, sha, List.of(), List.of(), null, invalid))
                    .isInstanceOf(IllegalArgumentException.class).hasMessage("CDS_EXPORT_CAPTURE_REPORT_REVISION_INVALID");
        }
    }

    @Test
    void shouldRejectRenderingPins_whenIncompleteOrContradictory() {
        String digest = "a".repeat(64);
        String table = "formRourke2017";
        var visit = new ReportRevision(27, table, 12, null, null, null);
        assertThatThrownBy(() -> new ReportRevision(27, table, 12, "rourke-2017", "2017", null))
                .isInstanceOf(IllegalArgumentException.class);
        var missingPatientColumn = Set.of("ID");
        assertThatThrownBy(() -> new CdsExportCapturedTableDto(missingPatientColumn, 1, digest, null, null, visit))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("CDS_EXPORT_CAPTURE_REPORT_REVISION_INVALID");
        assertThatThrownBy(() -> new ReportRendering("rourke-2017", "2017", digest, table, "print", "growth,other", null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ReportRendering("rourke-2017", "2017", digest, table, "print", "all", "FORM_RELEASE_MISSING"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ReportRendering.refused("private details")).isInstanceOf(IllegalArgumentException.class);
        var rendering = new ReportRendering("rourke-2017", "2017", digest, table, "print", "all", null);
        assertThat(visit.withRendering(rendering).toString()).doesNotContain(table, digest);
        assertThat(rendering.toString()).doesNotContain(table, digest);
    }

    @ParameterizedTest
    @CsvSource({"2017,legacy", "2020,legacy", "2017,saved", "2020,saved", "2017,earlier", "2020,earlier"})
    void shouldPrintTheCapturedVisit_withTheEngineForTheReaderOfTheExport(String year, String kind, @TempDir Path temp) throws Exception {
        var planSpec = SampleRourke.plan(temp.resolve("installed"), year);
        String table = "formRourke" + year;
        var group = group(table, 1, 1, Map.of("ID", "12", "demographic_no", "27", "provider_no", "101",
                "formCreated", "2024-02-01", "c_pName", "SAVED NAME"));
        var demographic = demographic("CHANGED");
        var reader = new LoggedInInfo();
        var reports = mock(CapturedReportService.class);
        var catalog = mock(FormCatalog.class);
        var directory = mock(RecordDirectory.class);
        var source = CdsExportEngineFormComposerUnitTest.source(table, table);
        when(directory.source(table)).thenReturn(Optional.of(source));
        when(directory.sources()).thenReturn(List.of(source));
        when(catalog.release(planSpec.manifest())).thenReturn(Optional.of(planSpec));
        when(catalog.reader(table)).thenReturn(Optional.of(planSpec));
        var engine = CdsExportEngineFormComposerUnitTest.engine(reports, catalog, directory);
        ReportRevision original = switch (kind) {
            case "legacy" -> new ReportRevision(27, table, 12, null, null, null);
            case "saved" -> new ReportRevision(27, table, 12, planSpec.id(), year, planSpec.manifest());
            default -> new ReportRevision(27, table, 12, "earlier", year, "d".repeat(64));
        };
        var revision = original.withRendering(engine.resolve(original));
        var plan = new CdsExportDataSummaryOccurrenceService.Plan(
                List.of(group), CdsExportDataSummaryHtmlComposer.Patient.of(demographic), List.of(), Map.of(),
                demographic, null, Map.of(table, revision));
        var command = new ReportCommand(planSpec.id(), 27, "12", table, null, null, "print", "all");
        when(reports.render(eq(reader), eq(planSpec), eq(command), any())).thenAnswer(call -> {
            CapturedRecord captured = call.getArgument(3);
            assertThat(captured.table()).isEqualTo(table);
            assertThat(captured.manifest()).isEqualTo(original.digest());
            assertThat(captured.record()).containsEntry("c_pName", "SAVED NAME");
            assertThat(captured.children().get("form_boolean_value")).singleElement()
                    .satisfies(row -> assertThat(row).containsEntry("form_name", table).containsEntry("value", "1"));
            return "%PDF of the engine".getBytes(StandardCharsets.US_ASCII);
        });

        var printed = composer(engine).print(group, plan, () -> reader);
        assertThat(printed.pdf()).asString(StandardCharsets.US_ASCII).isEqualTo("%PDF of the engine");
        assertThat(printed.author()).isEqualTo("PEDIATRIC, Pat");
        assertThat(printed.event().lexical()).isEqualTo("2024-02-01");
        assertThatThrownBy(() -> composer(engine).print(group, plan)).isInstanceOf(SecurityException.class);
    }

    @ParameterizedTest
    @CsvSource({"2017,true,true,FORM_RELEASE_MISSING", "2020,true,true,FORM_RELEASE_MISSING",
            "2017,true,false,FORM_PACKAGE_NOT_INSTALLED", "2020,true,false,FORM_PACKAGE_NOT_INSTALLED",
            "2017,false,true,FORM_ENGINE_NOT_RUNNING", "2020,false,true,FORM_ENGINE_NOT_RUNNING",
            "2017,false,false,FORM_ENGINE_NOT_RUNNING", "2020,false,false,FORM_ENGINE_NOT_RUNNING"})
    void shouldRefuseByName_whenNoPackageCanPrintTheVisit(String year, boolean running, boolean ledger, String reason) {
        var group = group("formRourke" + year, 1, 1, Map.of("ID", "12", "demographic_no", "27"));
        var engine = running ? CdsExportEngineFormComposerUnitTest.engine(mock(FormCatalog.class), mock(RecordDirectory.class))
                : CdsExportEngineFormComposerUnitTest.engine();
        var demographic = demographic("FIXTURE");
        var visit = ledger ? new ReportRevision(27, group.table(), 12, "example", year, "b".repeat(64))
                : new ReportRevision(27, group.table(), 12, null, null, null);
        // The reason is the same from the capture and for a visit that was never resolved.
        for (var revision : List.of(visit, visit.withRendering(engine.resolve(visit)))) {
            var plan = new CdsExportDataSummaryOccurrenceService.Plan(
                    List.of(group), CdsExportDataSummaryHtmlComposer.Patient.of(demographic), List.of(), Map.of(),
                    demographic, null, Map.of(group.table(), revision));
            assertThatThrownBy(() -> composer(engine).print(group, plan, LoggedInInfo::new))
                    .isInstanceOf(CdsExportDataSummaryOccurrenceService.PrintRefusal.class).hasMessage(reason);
        }
    }

    @Test
    void shouldRefuseBinaryAnswers_beforeConvertingFieldsToText() {
        String table = "formRourke2017";
        var original = revision(table, Map.of("ID", "12", "demographic_no", "27"));
        var fields = new LinkedHashMap<>(original.values());
        fields.put("c_pName", new Value(CdsExportDataSummaryPlanner.Storage.BINARY, null, 1, "a".repeat(64), null));
        var row = new Row(table, original.recordKey(), fields);
        var group = new Group(Kind.ENCOUNTER_FORM, table, "12", List.of(row), 1, 1, null, false);
        assertThatThrownBy(() -> composer().print(group, plan(group, "FIXTURE")))
                .isInstanceOf(CdsExportDataSummaryOccurrenceService.PrintRefusal.class).hasMessage("FORM_MAPPING_MISMATCH");
    }

    @Test
    void shouldAuthorizeUnclaimedBinaryMetadata_withoutSendingItToAPackage() throws Exception {
        String table = "formBPMH";
        var original = revision(table, Map.of("ID", "12", "demographic_no", "27", "provider_no", "101"));
        var fields = new LinkedHashMap<>(original.values());
        fields.put("allergies", new Value(CdsExportDataSummaryPlanner.Storage.BINARY, null, 1, "a".repeat(64), null));
        var row = new Row(table, original.recordKey(), fields);
        var group = new Group(Kind.ENCOUNTER_FORM, table, "12", List.of(row), 1, 1, null, false);
        var reports = mock(CapturedReportService.class);
        var engine = CdsExportEngineFormComposerUnitTest.engine(reports, mock(FormCatalog.class), mock(RecordDirectory.class));
        var visit = new ReportRevision(27, table, 12, null, null, null);
        var demographic = demographic("FIXTURE");
        var export = new CdsExportDataSummaryOccurrenceService.Plan(
                List.of(group), CdsExportDataSummaryHtmlComposer.Patient.of(demographic), List.of(), Map.of(),
                demographic, null, Map.of(table, visit.withRendering(engine.resolve(visit))));
        var reader = new LoggedInInfo();
        assertThat(composer(engine).answers(group, export, reader)).isEmpty();
        verify(reports).requireSourceAccess(reader, 27, new CapturedRecord(table, null, row.assessed().fields(), Map.of()));
    }

    @Test
    void shouldRequireTheCapturedSnapshotDigest_beforePassingAnEngineRevisionToTheReader() throws Exception {
        String table = CdsExportDataSummaryRegistry.ENGINE_REVISIONS;
        var fields = new LinkedHashMap<String, Value>();
        fields.put("revision_id", Value.text("12"));
        fields.put("demographic_no", Value.text("27"));
        fields.put("snapshot", Value.text("{}"));
        var revision = new ReportRevision(27, table, 12, "example", "first", "e".repeat(64));
        var reader = new LoggedInInfo();
        var engine = mock(CdsExportEngineFormComposer.class);
        for (int length : List.of(0, 12, 32)) {
            if (length != 0) fields.put("snapshot_sha256", new Value(CdsExportDataSummaryPlanner.Storage.BINARY, null,
                    length, "a".repeat(64), null));
            var row = new Row(table, CdsExportPatientTableSourceReader.key(12), fields);
            var group = new Group(Kind.ENCOUNTER_FORM, table, "12", List.of(row), 1, 1, null, false);
            var demographic = demographic("FIXTURE");
            var export = new CdsExportDataSummaryOccurrenceService.Plan(
                    List.of(group), CdsExportDataSummaryHtmlComposer.Patient.of(demographic), List.of(), Map.of(),
                    demographic, null, Map.of(table + "#12", revision));
            if (length == 32) {
                composer(engine).answers(group, export, reader);
                var snapshot = new CapturedRecord(table, revision.digest(), row.assessed().fields(), Map.of(), true);
                verify(engine).answers(reader, revision, snapshot, export.zone());
            } else {
                assertThatThrownBy(() -> composer(engine).answers(group, export, reader))
                        .isInstanceOf(CdsExportDataSummaryOccurrenceService.PrintRefusal.class).hasMessage("FORM_MAPPING_MISMATCH");
                verifyNoInteractions(engine);
            }
        }
    }

    @Test
    void shouldRefuseTheVisit_whenItsRevisionIsMissingOrMismatched() {
        var group = group("formRourke2017", 1, 1, Map.of("ID", "12", "demographic_no", "27"));
        var demographic = demographic("FIXTURE");
        for (var pins : List.of(Map.<String, ReportRevision>of(),
                Map.of(group.table(), new ReportRevision(27, "formRourke2020", 12, null, null, null)),
                Map.of(group.table(), new ReportRevision(28, group.table(), 12, null, null, null)),
                Map.of(group.table(), new ReportRevision(27, group.table(), 13, null, null, null)))) {
            var plan = new CdsExportDataSummaryOccurrenceService.Plan(
                    List.of(group), CdsExportDataSummaryHtmlComposer.Patient.of(demographic), List.of(), Map.of(),
                    demographic, null, pins);
            assertThatThrownBy(() -> composer().print(group, plan))
                    .isInstanceOf(CdsExportDataSummaryOccurrenceService.PrintRefusal.class).hasMessage("FORM_MAPPING_MISMATCH");
        }
    }

    @Test
    void shouldRefuseAnUnrelatedCapturedRow_beforeRequestingAPrint() {
        var engine = mock(CdsExportEngineFormComposer.class);
        var printer = composer(engine);
        String table = "formRourke2017";
        var expected = group(table, 1, 1, Map.of("ID", "12", "demographic_no", "27"));
        var export = plan(expected, "FIXTURE");
        for (var row : List.of(
                revision(table, Map.of("ID", "12")),
                revision(table, Map.of("ID", "12", "demographic_no", "28")),
                revision(table, Map.of("ID", "13", "demographic_no", "27")),
                revision("formRourke2020", Map.of("ID", "12", "demographic_no", "27")))) {
            var captured = expected.withRows(List.of(row));
            assertThatThrownBy(() -> printer.print(captured, export))
                    .isInstanceOf(CdsExportDataSummaryOccurrenceService.PrintRefusal.class).hasMessage("FORM_MAPPING_MISMATCH");
        }
        verifyNoInteractions(engine);
    }

    @Test
    void shouldKeepPackageIdentitiesOutOfPrinting_whenAddingFormsOrEditions() throws Exception {
        Path root = Path.of("src/main/java/io/github/carlos_emr/carlos");
        var service = root.resolve("demographic/cdsexport/service");
        for (var file : List.of(service.resolve("CdsExportEncounterFormComposer.java"),
                service.resolve("CdsExportEngineFormComposer.java"),
                root.resolve("demographic/cdsexport/dto/CdsExportCapturedTableDto.java"),
                root.resolve("form/engine/lifecycle/CapturedReportService.java"),
                root.resolve("form/engine/store/CapturedRecordReader.java"),
                root.resolve("commn/dao/CdsExportDataSummaryReadDao.java"))) {
            String code = Files.readString(file);
            if (file.endsWith("CdsExportDataSummaryReadDao.java"))
                code = code.substring(code.indexOf("public List<ReportRevision> engineRevisions("), code.indexOf("public boolean continuesAnotherChart("));
            assertThat(code).as(file.toString()).doesNotContainIgnoringCase("rourke")
                    .doesNotContainPattern("(?i)(?<!@since )\\b(?:19|20)[0-9]{2}\\b(?! CARLOS Contributors)|page[0-9]+");
            for (String table : CdsExportDataSummaryRegistry.FORMS) {
                assertThat(code).as(file.toString()).doesNotContainIgnoringCase(table);
                for (String child : CdsExportDataSummaryRegistry.formChildren(table)) {
                    assertThat(code).doesNotContainIgnoringCase(child);
                }
            }
        }
    }

    /** The guides are licensed work. An export may print them only from the installed package. */
    @Test
    void shouldNeverReferToTheBundledGuides_inAnyExportSource() throws Exception {
        try (var sources = Files.walk(Path.of("src/main/java/io/github/carlos_emr/carlos/demographic/cdsexport"))) {
            var files = sources.filter(path -> path.toString().endsWith(".java")).toList();
            assertThat(files).isNotEmpty();
            for (var file : files) {
                assertThat(Files.readString(file)).as(file.toString())
                        .doesNotContain("Rourke2017PdfReport", "Rourke2020PdfReport", "PrintJasperPdf", "oscar/form/rourke", "/form/Rourke20");
            }
        }
    }

    private static Set<String> columns(String table) {
        var result = new TreeSet<String>();
        for (var column : CdsExportSourceCatalogue.current().physical(table).orElseThrow().columns())
            result.add(column.name());
        return result;
    }

    /**
     * A saved revision as the form stores one: text columns empty, numbers and dates absent, and
     * the save time set.
     */
    private static Row revision(String table, Map<String, String> values) {
        var row = new LinkedHashMap<String, Value>();
        for (var column : CdsExportSourceCatalogue.current().physical(table).orElseThrow().columns())
            row.put(column.name(), column.type().matches("(?:var)?char.*|(?:tiny|medium|long)?text")
                    ? Value.text("") : Value.sqlNull());
        row.put("formEdited", Value.text("2024-02-01 10:00:00"));
        values.forEach((column, value) -> row.put(column, Value.text(value)));
        return new Row(table, CdsExportPatientTableSourceReader.key(12), row);
    }

    private static Row checkbox(String table, String field, String value) {
        var row = new LinkedHashMap<String, Value>();
        row.put("form_name", Value.text(table));
        row.put("form_id", Value.text("12"));
        row.put("field_name", Value.text(field));
        row.put("value", value == null ? Value.sqlNull() : Value.text(value));
        return new Row("form_boolean_value", "00000000000000000001" + field, row);
    }

    private static Group group(String table, int revision, int revisions, Map<String, String> values) {
        var rows = new ArrayList<Row>();
        rows.add(revision(table, values));
        rows.add(checkbox(table, "p1_breastFeeding1wOk", "1"));
        return new Group(Kind.ENCOUNTER_FORM, table, "12", rows, revision, revisions, null, false);
    }

    private static Map<String, String> demographic(String lastName) {
        var demographic = new HashMap<String, String>();
        demographic.putAll(Map.of("demographic_no", "27", "last_name", lastName, "first_name", "BABY",
                "year_of_birth", "2024", "month_of_birth", "01", "date_of_birth", "15", "postal", "M5V 2T6"));
        return demographic;
    }

    private static CdsExportDataSummaryOccurrenceService.Plan plan(Group group, String lastName) {
        var demographic = demographic(lastName);
        return new CdsExportDataSummaryOccurrenceService.Plan(
                List.of(group), CdsExportDataSummaryHtmlComposer.Patient.of(demographic), List.of(), Map.of(),
                demographic, null, Map.of(group.table(), new ReportRevision(27, group.table(), 12, null, null, null)));
    }

    private static CdsExportEncounterFormComposer composer() {
        return composer(CdsExportEngineFormComposerUnitTest.engine());
    }

    private static CdsExportEncounterFormComposer composer(CdsExportEngineFormComposer engine) {
        var references = mock(CdsExportPrintedFormReadDao.class);
        when(references.provider("101")).thenReturn(new CdsExportPrintedFormReadDao.Provider("Pat", "PEDIATRIC", "1"));
        return new CdsExportEncounterFormComposer(references, engine);
    }

    @ParameterizedTest
    @ValueSource(strings = {"formRourke2017", "formRourke2020"})
    void shouldMapEveryPersistentFormField_toAStoredColumn(String table) {
        Class<?> type = table.equals("formRourke2017") ? FormRourke2017.class : FormRourke2020.class;
        var physical = columns(table);
        var missing = new ArrayList<String>();
        for (var field : type.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || field.isAnnotationPresent(Transient.class)
                    || Map.class.isAssignableFrom(field.getType())) continue;
            var column = field.getAnnotation(Column.class);
            String name = column != null && !column.name().isEmpty() ? column.name() : field.getName();
            if (!physical.contains(name)) missing.add(name);
        }
        assertThat(missing).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"formRourke2017", "formRourke2020"})
    void shouldHandOverTheStoredValuesUnchanged_whenTheCurrentChartDiffers(String table) throws Exception {
        var group = group(table, 1, 1, Map.of("ID", "12", "demographic_no", "27", "c_pName", "OLD, NAME",
                "c_birthWeight", "3.4", "p1_date1w", "2024-01-22", "c_fsa", "H0H"));
        var rows = new ArrayList<>(List.of(group.rows().getFirst()));
        var codes = new LinkedHashMap<String, String>();
        codes.put("p1_breastFeeding1wOk", null);
        codes.put("p1_breastFeeding1wNo", "0");
        codes.put("p1_breastFeeding1wOkConcerns", "1");
        codes.put("p1_unknown", "2");
        codes.forEach((field, value) -> rows.add(checkbox(table, field, value)));

        var captured = handedOver(group.withRows(rows));

        assertThat(captured.record()).containsEntry("c_pName", "OLD, NAME").containsEntry("c_birthWeight", "3.4")
                .containsEntry("p1_date1w", "2024-01-22").containsEntry("c_fsa", "H0H");
        // A blank stays blank and an absent date stays absent. Neither is filled from the present chart.
        assertThat(captured.record()).containsEntry("c_birthDate", null).containsEntry("c_length", "");
        var flags = new LinkedHashMap<String, String>();
        captured.children().get("form_boolean_value").forEach(row -> flags.put(row.get("field_name"), row.get("value")));
        assertThat(flags).isEqualTo(codes);
    }

    /** What the engine receives for a visit whose patient now has another name. */
    private static CapturedRecord handedOver(Group group) throws Exception {
        var engine = mock(CdsExportEngineFormComposer.class);
        when(engine.print(any(), any(), any())).thenReturn(new CdsExportEngineFormComposer.Paper("%PDF".getBytes(StandardCharsets.US_ASCII), "FAKE"));
        composer(engine).print(group, plan(group, "NEW"));
        var captured = ArgumentCaptor.forClass(CapturedRecord.class);
        verify(engine).print(any(), any(), captured.capture());
        return captured.getValue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"formRourke2017", "formRourke2020"})
    void shouldPrintOnlyTheLatestRevision_forTheFormReadRight(String table) {
        assertThat(composer().prints(group(table, 3, 3, Map.of("ID", "12")))).isTrue();
        assertThat(composer().prints(group(table, 2, 3, Map.of("ID", "12")))).isFalse();
        assertThat(composer().prints(group("formRourke2009", 1, 1, Map.of()))).isTrue();
        assertThat(composer().prints(group("formRourke2009", 1, 2, Map.of()))).isFalse();
        assertThat(composer().readObject()).isEqualTo("_form");
    }

    @Test
    void shouldHandOverOnlyTheMatchingNotes_whenBothEditionsShareTheSameNumericId() throws Exception {
        String oldTable = "formRourke2017";
        String table = "formRourke2020";
        var old = revision(oldTable, Map.of("ID", "12", "demographic_no", "27", "c_pName", "OLD, NAME"));
        var saved = revision(table, Map.of("ID", "12", "demographic_no", "27", "c_pName", "SAVED, NAME",
                "p3_immunization", "Third 2020", "p4_immunization", "Fourth 2020"));
        var note = capturedNote("Rourke2017", "27", "12", "p3_immunization", "Third 2017");
        var flag = checkbox(table, "p1_breastFeeding1wOk", "1");
        var rows = Map.of(oldTable, List.of(old), table, List.of(saved),
                note.table(), List.of(new Row(note.table(), CdsExportPatientTableSourceReader.key(1), note.values())),
                flag.table(), List.of(new Row(flag.table(), CdsExportPatientTableSourceReader.key(2), flag.values())));
        var groups = CdsExportDataSummaryPlanner.plan(rows, ZoneOffset.UTC);
        assertThat(groups).hasSize(2);
        var earlier = groups.stream().filter(group -> group.table().equals(oldTable)).findFirst().orElseThrow();
        var current = groups.stream().filter(group -> group.table().equals(table)).findFirst().orElseThrow();
        var first = handedOver(earlier);
        assertThat(first.record()).containsEntry("c_pName", "OLD, NAME");
        assertThat(first.children().get("native_form_note")).singleElement()
                .satisfies(row -> assertThat(row).containsEntry("note_text", "Third 2017").containsEntry("form_id", "12"));
        assertThat(first.children().get("form_boolean_value")).isEmpty();
        var second = handedOver(current);
        assertThat(second.record()).containsEntry("c_pName", "SAVED, NAME")
                .containsEntry("p3_immunization", "Third 2020").containsEntry("p4_immunization", "Fourth 2020");
        assertThat(second.children()).containsOnlyKeys("form_boolean_value");
        assertThat(second.children().get("form_boolean_value")).singleElement()
                .satisfies(row -> assertThat(row).containsEntry("field_name", "p1_breastFeeding1wOk"));
    }

    @Test
    void shouldRequireNoteStorageWhenCapturingA2017Revision() {
        var plan = CdsExportDataSummaryReadDao.plan("formRourke2017");
        var pass = mock(CdsExportPhysicalSchemaReadSupport.Pass.class);
        var dao = new CdsExportDataSummaryReadDao();
        try (var scope = mockStatic(CdsExportPhysicalSchemaReadSupport.class)) {
            scope.when(CdsExportPhysicalSchemaReadSupport::current).thenReturn(pass);
            when(pass.named("native_form_ledger")).thenReturn(List.of(
                    new CdsExportPhysicalSchemaReadSupport.Table("native_form_ledger", "InnoDB", List.of(), List.of())));
            when(pass.named("native_form_note")).thenReturn(List.of());
            assertThatThrownBy(() -> dao.reportRevision(plan, 27))
                    .isInstanceOf(IllegalStateException.class).hasMessage("CDS_EXPORT_NATIVE_SOURCE_INVALID");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"formRourke2017", "formRourke2020"})
    void shouldRequireInnoDbLedgerWhenCapturingARevision(String table) {
        var plan = CdsExportDataSummaryReadDao.plan(table);
        var pass = mock(CdsExportPhysicalSchemaReadSupport.Pass.class);
        var dao = new CdsExportDataSummaryReadDao();
        try (var scope = mockStatic(CdsExportPhysicalSchemaReadSupport.class)) {
            scope.when(CdsExportPhysicalSchemaReadSupport::current).thenReturn(pass);
            when(pass.named("native_form_ledger")).thenReturn(List.of(
                    new CdsExportPhysicalSchemaReadSupport.Table("native_form_ledger", "Aria", List.of(), List.of())));
            assertThatThrownBy(() -> dao.reportRevision(plan, 27))
                    .isInstanceOf(IllegalStateException.class).hasMessage("CDS_EXPORT_NATIVE_SOURCE_INVALID");
        }
    }

    private static Row capturedNote(String edition, String chart, String visit, String key, String text) {
        return CdsExportDataSummaryPlannerUnitTest.row("native_form_note", key, "form_class", edition,
                "demographic_no", chart, "form_id", visit, "note_key", key, "note_text", text);
    }

    @Test
    void shouldRefuseRowsOfAnUnknownRelation_beforeAskingTheEngine() {
        var current = group("formRourke2020", 1, 1, Map.of("ID", "12", "demographic_no", "27"));
        var rows = new ArrayList<>(current.rows());
        rows.add(capturedNote("Rourke2017", "27", "12", "p3_immunization", "Another edition"));
        assertThatThrownBy(() -> composer().print(current.withRows(rows), plan(current, "STORED")))
                .isInstanceOf(CdsExportDataSummaryOccurrenceService.PrintRefusal.class)
                .hasMessage("FORM_MAPPING_MISMATCH");
    }
}

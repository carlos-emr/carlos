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
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The current Rourke 2017 or 2020 revision prints through the form's own Jasper pages from the
 * captured revision and checkbox rows, with the saved name, birth date and FSA, in the bundled
 * DejaVu fonts; a value the pages cannot hold refuses the printed chart with its category.
 */
@Tag("unit")
@Tag("cds-export")
@Tag("report")
class CdsExportRourkeChartComposerUnitTest extends CarlosUnitTestBase {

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
        assertThat(original).doesNotContain("reportRevision");
        assertThat(json.readValue(original, CdsExportCapturedTableDto.class)).isEqualTo(legacy);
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
        assertThatThrownBy(() -> new ReportRendering("rourke-2017", "2017", digest, table, "print", "growth", null))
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
    @CsvSource({"true, FORM_RELEASE_MISSING", "false, FORM_ENGINE_NOT_RUNNING"})
    void shouldRefuseByName_whenNobodyKnowsTheReleaseOfTheVisit(boolean running, String reason) {
        var group = group("formRourke2020", 1, 1, Map.of("ID", "12", "demographic_no", "27"));
        var engine = running ? CdsExportEngineFormComposerUnitTest.engine(mock(FormCatalog.class), mock(RecordDirectory.class))
                : CdsExportEngineFormComposerUnitTest.engine();
        var demographic = demographic("FIXTURE");
        var revision = new ReportRevision(27, group.table(), 12, "example", "2020", "b".repeat(64));
        var plan = new CdsExportDataSummaryOccurrenceService.Plan(
                List.of(group), CdsExportDataSummaryHtmlComposer.Patient.of(demographic), List.of(), Map.of(),
                demographic, null, Map.of(group.table(), revision));
        assertThatThrownBy(() -> composer(engine).print(group, plan, LoggedInInfo::new))
                .isInstanceOf(CdsExportDataSummaryOccurrenceService.PrintRefusal.class).hasMessage(reason);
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
    void shouldRefuseLegacyFallback_whenRevisionIsMissingOrMismatched() {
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

    private static Set<String> columns(String table) {
        var result = new TreeSet<String>();
        for (var column : CdsExportSourceCatalogue.current().physical(table).orElseThrow().columns())
            result.add(column.name());
        return result;
    }

    /**
     * A saved revision as the form stores one: text columns empty, numbers and dates absent, and
     * the save time set (the 2020 form's properties need one).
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

    private static CdsExportRourkeChartComposer composer() {
        return composer(CdsExportEngineFormComposerUnitTest.engine());
    }

    private static CdsExportRourkeChartComposer composer(CdsExportEngineFormComposer engine) {
        var references = mock(CdsExportPrintedFormReadDao.class);
        when(references.provider("101")).thenReturn(new CdsExportPrintedFormReadDao.Provider("Pat", "PEDIATRIC", "1"));
        return new CdsExportRourkeChartComposer(references, engine);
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
    void shouldKeepTheSavedIdentity_evenWhenCurrentDemographicsDiffer(String table) throws Exception {
        var group = group(table, 1, 1, Map.of("ID", "12", "demographic_no", "27", "provider_no", "101",
                "formCreated", "2024-02-01", "formEdited", "2024-02-01 10:00:00", "c_pName", "OLD, NAME",
                "c_birthWeight", "3.4", "p1_date1w", "2024-01-22", "c_birthDate", "2024-01-11",
                "c_fsa", "H0H"));

        var props = CdsExportRourkeChartComposer.properties(group, demographic("FIXTURE"));

        assertThat(props.getProperty("c_pName")).isEqualTo("OLD, NAME");
        assertThat(props.getProperty("c_birthDate")).isEqualTo("11/01/2024");
        assertThat(props.getProperty("c_fsa")).isEqualTo("H0H");
        assertThat(props.getProperty("c_birthWeight")).isEqualTo("3.4");
        assertThat(props.getProperty("p1_date1w")).isEqualTo("22/01/2024");
        assertThat(props.getProperty("p1_breastFeeding1wOk")).isEqualTo("checked='checked'");
    }

    @ParameterizedTest
    @ValueSource(strings = {"formRourke2017", "formRourke2020"})
    void shouldPrintTheCurrentRevision_throughTheFormsJasperPages(String table) throws Exception {
        var group = group(table, 2, 2, Map.of("ID", "12", "demographic_no", "27", "provider_no", "101",
                "formCreated", "2024-02-01", "c_birthWeight", "3.4", "c_pName", "STORED, NAME"));

        var printed = composer().print(group, plan(group, "FIXTURE"));

        assertThat(printed.subClass()).startsWith("Rourke Baby Record 20");
        assertThat(printed.event().lexical()).isEqualTo("2024-02-01");
        assertThat(printed.author()).isEqualTo("PEDIATRIC, Pat");
        assertThat(printed.metadata()).containsOnlyKeys("formCreated", "provider_no");
        try (var pdf = Loader.loadPDF(printed.pdf())) {
            assertThat(pdf.getNumberOfPages()).isGreaterThanOrEqualTo(4);
            if ("formRourke2017".equals(table)) assertThat(pdf.getNumberOfPages()).isEqualTo(4);
            String text = new PDFTextStripper().getText(pdf);
            assertThat(text).contains("STORED, NAME", "3.4").doesNotContain("FIXTURE, BABY");
            // A value the revision does not hold (here every visit date) prints blank, never the
            // word "null": the 2017 pages' text fields lacked blankWhenNull (census finding).
            assertThat(text).doesNotContainPattern("\\bnull\\b");
        }        // The same revision printed again gives the same bytes once made reproducible.
        var again = composer().print(group, plan(group, "FIXTURE"));
        String seed = "c".repeat(64);
        assertThat(CdsExportPrintedPdf.reproducible(again.pdf(), seed))
                .isEqualTo(CdsExportPrintedPdf.reproducible(printed.pdf(), seed));
    }

    @ParameterizedTest
    @ValueSource(strings = {"formRourke2017", "formRourke2020"})
    void shouldPrintTheCompleteName_onAnAddedSheet(String table) throws Exception {
        // Longer than its box in the smallest letters. The export must neither cut it nor leave out the visit.
        String name = "LONG".repeat(60);
        var group = group(table, 1, 1, Map.of("ID", "12", "demographic_no", "27",
                "formCreated", "2024-02-01", "c_pName", name));

        var printed = composer().print(group, plan(group, name));

        try (var pdf = Loader.loadPDF(printed.pdf())) {
            var text = new PDFTextStripper();
            text.setEndPage(1);
            // The box keeps the beginning of the name in letters that can be read, and says where the rest is.
            assertThat(text.getText(pdf)).contains("LONGLONG", "\u2026 (a)").doesNotContain("LONG".repeat(20));
            text.setStartPage(pdf.getNumberOfPages());
            text.setEndPage(pdf.getNumberOfPages());
            assertThat(text.getText(pdf).replaceAll("\\s", "")).contains("(a)", name);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"formRourke2017", "formRourke2020"})
    void shouldPrintOnlyTheLatestRevision_forTheFormReadRight(String table) {
        assertThat(composer().prints(group(table, 3, 3, Map.of("ID", "12")))).isTrue();
        assertThat(composer().prints(group(table, 2, 3, Map.of("ID", "12")))).isFalse();
        assertThat(composer().prints(group("formRourke2009", 1, 1, Map.of()))).isFalse();
        assertThat(composer().readObject()).isEqualTo("_form");
    }

    @ParameterizedTest
    @ValueSource(strings = {"formRourke2017", "formRourke2020"})
    void shouldRefuseThePrintedChart_whenAStoredColumnIsMissing(String table) {
        var whole = revision(table, Map.of("ID", "12"));
        var values = new LinkedHashMap<>(whole.values());
        values.remove("c_birthWeight");
        var group = new Group(Kind.ENCOUNTER_FORM, table, "12", List.of(new Row(table, whole.recordKey(), values)),
                1, 1, null, false);

        assertThatThrownBy(() -> CdsExportRourkeChartComposer.properties(group, demographic("FIXTURE")))
                .isInstanceOf(CdsExportDataSummaryOccurrenceService.PrintRefusal.class)
                .hasMessage("FORM_MAPPING_MISMATCH");
    }

    @Test
    void shouldKeep2020BirthDateAndGestationConsistentForCapturedProperties() throws Exception {
        var group = group("formRourke2020", 1, 1, Map.of("ID", "12", "demographic_no", "27",
                "c_pName", "SAVED, NAME", "c_birthDate", "2024-01-11", "c_fsa", "H0H",
                "start_of_gestation", "2023-04-10", "p3_immunization", "Third", "p4_immunization", "Fourth"));
        var chart = demographic("NEW");
        chart.put("postal", "  A   ");
        var fixed = CdsExportRourkeChartComposer.properties(group, chart);
        assertThat(fixed).containsEntry("c_pName", "SAVED, NAME").containsEntry("c_birthDate", "11/01/2024")
                .containsEntry("c_fsa", "H0H").containsEntry("c_gestationalAge", "39 weeks")
                .containsEntry("p3_immunization", "Third").containsEntry("p4_immunization", "Fourth");
    }

    @Test
    void shouldNeverFillAnImportedBlankFromThePresentChart() throws Exception {
        var group = group("formRourke2020", 1, 1, Map.of("ID", "12", "demographic_no", "27",
                "start_of_gestation", "2023-04-10"));
        var props = CdsExportRourkeChartComposer.properties(group, demographic("NEW"));
        assertThat(props.getProperty("c_birthDate", "")).isEmpty();
        assertThat(props).containsEntry("c_fsa", "").containsEntry("c_pName", "").containsEntry("c_gestationalAge", "");
    }

    @ParameterizedTest
    @ValueSource(strings = {"formRourke2017", "formRourke2020"})
    void shouldSendOnlyPositiveFlagsToJasperAndRetainRawCodesInTheSummary(String table) throws Exception {
        var group = group(table, 1, 1, Map.of("ID", "12", "demographic_no", "27"));
        var root = group.rows().getFirst();
        String ok = "p1_breastFeeding1wOk";
        String concerns = "p1_breastFeeding1wOkConcerns";
        for (String code : new String[]{null, "0"}) {
            var rows = List.of(root, checkbox(table, ok, code), checkbox(table, concerns, "1"));
            var props = CdsExportRourkeChartComposer.properties(group.withRows(rows), demographic("NEW"));
            assertThat(props).doesNotContainKey(ok).containsEntry(concerns, "checked='checked'");
            assertThat(rows.get(1).text("value")).isEqualTo(code);
        }
        for (String code : List.of("2", "-1")) {
            var invalid = group.withRows(List.of(root, checkbox(table, ok, code)));
            assertThatThrownBy(() -> composer().print(invalid, plan(invalid, "NEW")))
                    .isInstanceOf(CdsExportDataSummaryOccurrenceService.PrintRefusal.class)
                    .hasMessage("FORM_MAPPING_MISMATCH");
            assertThat(invalid.rows().getLast().text("value")).isEqualTo(code);
        }
    }

    @Test
    void shouldJoinOnlyTheMatchingGuideNotesWhenBothEditionsShareTheSameNumericId() throws Exception {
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
        assertThat(CdsExportRourkeChartComposer.properties(earlier, demographic("NEW")))
                .containsEntry("p3_immunization", "Third 2017").doesNotContainKey("p1_breastFeeding1wOk");
        var props = CdsExportRourkeChartComposer.properties(current, demographic("NEW"));
        assertThat(props).containsEntry("p1_breastFeeding1wOk", "checked='checked'")
                .containsEntry("p3_immunization", "Third 2020").containsEntry("p4_immunization", "Fourth 2020");
        var printed = composer().print(current, plan(current, "NEW"));
        try (var pdf = Loader.loadPDF(printed.pdf())) {
            var text = new PDFTextStripper().getText(pdf);
            assertThat(text).contains("SAVED, NAME").doesNotContain("NEW, BABY", "OLD, NAME", "Third 2017")
                    .containsOnlyOnce("Third 2020").containsOnlyOnce("Fourth 2020")
                    .containsSubsequence("Page III notes", "Third 2020", "Page IV notes", "Fourth 2020");
        }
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
    void shouldPrintCaptured2017NotesOnceOnTheirOwnJasperGuides() throws Exception {
        var group = group("formRourke2017", 1, 1, Map.of("ID", "12", "demographic_no", "27",
                "c_pName", "STORED, NAME", "formCreated", "2024-02-01"));
        var rows = new ArrayList<>(group.rows());
        rows.add(capturedNote("Rourke2017", "27", "12", "p3_immunization", "QA third guide"));
        rows.add(capturedNote("Rourke2017", "27", "12", "p4_immunization", "QA fourth guide"));
        var captured = group.withRows(rows);
        var printed = composer().print(captured, plan(captured, "NEW"));
        try (var pdf = Loader.loadPDF(printed.pdf())) {
            assertThat(pdf.getNumberOfPages()).isEqualTo(6);
            var text = new PDFTextStripper().getText(pdf);
            assertThat(text).containsOnlyOnce("QA third guide").containsOnlyOnce("QA fourth guide")
                    .containsSubsequence("Page III notes", "QA third guide", "Page IV notes", "QA fourth guide")
                    .contains("STORED, NAME").doesNotContain("NEW, BABY");
        }
    }

    @Test
    void shouldRefuseUnrelatedOrAmbiguousFallbackNotes() {
        var group = group("formRourke2017", 1, 1, Map.of("ID", "12", "demographic_no", "27"));
        var valid = capturedNote("Rourke2017", "27", "12", "p3_immunization", "Retained");
        for (var invalid : List.of(
                capturedNote("Rourke2020", "27", "12", "p4_immunization", "Wrong edition"),
                capturedNote("Rourke2017", "28", "12", "p4_immunization", "Different chart"),
                capturedNote("Rourke2017", "27", "13", "p4_immunization", "Different visit"),
                capturedNote("Rourke2017", "27", "12", "p5_immunization", "Unknown key"),
                capturedNote("Rourke2017", "27", "12", "p4_immunization", null),
                capturedNote("Rourke2017", "27", "12", "p3_immunization", "Conflict"))) {
            var rows = new ArrayList<>(group.rows());
            rows.add(valid);
            rows.add(invalid);
            assertThatThrownBy(() -> composer().print(group.withRows(rows), plan(group, "STORED")))
                    .isInstanceOf(CdsExportDataSummaryOccurrenceService.PrintRefusal.class)
                    .hasMessage("FORM_MAPPING_MISMATCH");
        }
        var current = group("formRourke2020", 1, 1, Map.of("ID", "12", "demographic_no", "27"));
        var rows = new ArrayList<>(current.rows());
        rows.add(valid);
        assertThatThrownBy(() -> composer().print(current.withRows(rows), plan(current, "STORED")))
                .isInstanceOf(CdsExportDataSummaryOccurrenceService.PrintRefusal.class)
                .hasMessage("FORM_MAPPING_MISMATCH");
    }

    @Test
    void shouldPrintBothCapturedNotesAndStoredDemographics_onlyForTheirOriginalRevision() throws Exception {
        var group = group("formRourke2017", 1, 1, Map.of("ID", "12", "demographic_no", "27",
                "c_pName", "STORED, NAME", "c_birthDate", "2024-01-15", "start_of_gestation", "2023-04-10"));
        var rows = new ArrayList<>(group.rows());
        for (String key : List.of("p3_immunization", "p4_immunization")) {
            rows.add(CdsExportDataSummaryPlannerUnitTest.row("native_form_note", key,
                    "form_class", "Rourke2017", "demographic_no", "27", "form_id", "12",
                    "note_key", key, "note_text", "Synthetic " + key));
        }
        var props = CdsExportRourkeChartComposer.properties(group.withRows(rows), demographic("NEW"));
        assertThat(props.getProperty("c_pName")).isEqualTo("STORED, NAME");
        assertThat(props.getProperty("c_gestationalAge")).isEqualTo("40 weeks");
        assertThat(props.getProperty("p3_immunization")).isEqualTo("Synthetic p3_immunization");
        assertThat(props.getProperty("p4_immunization")).isEqualTo("Synthetic p4_immunization");
        rows.add(CdsExportDataSummaryPlannerUnitTest.row("native_form_note", "other",
                "form_class", "Rourke2017", "demographic_no", "28", "form_id", "12",
                "note_key", "p4_immunization", "note_text", "Other chart"));
        assertThatThrownBy(() -> CdsExportRourkeChartComposer.properties(group.withRows(rows), demographic("NEW")))
                .isInstanceOf(CdsExportDataSummaryOccurrenceService.PrintRefusal.class)
                .hasMessage("FORM_MAPPING_MISMATCH");
    }
}

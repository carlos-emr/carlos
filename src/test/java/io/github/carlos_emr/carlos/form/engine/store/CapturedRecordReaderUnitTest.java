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
package io.github.carlos_emr.carlos.form.engine.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.documentManager.htmlpdf.service.HtmlPdfTestServices;
import io.github.carlos_emr.carlos.form.engine.availability.FormAccess;
import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.compiler.SampleRourke;
import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.lifecycle.CapturedReportService;
import io.github.carlos_emr.carlos.form.engine.lifecycle.MessageComposer;
import io.github.carlos_emr.carlos.form.engine.lifecycle.ReportCommand;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.report.PdfReportRenderer;
import io.github.carlos_emr.carlos.form.engine.report.PrintedPdf;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource.Relation;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Path;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** End-to-end from captured SQL text to the visible words of a real PDF. No live row reader or ledger is present. */
@Tag("unit")
class CapturedRecordReaderUnitTest {
    private static final String FLAGS = "form_boolean_value";
    private static final String NOTES = "native_form_note";
    private static final String LONG_NOTE = "FAKE first " + "continued ".repeat(170) + "endMarker";
    @TempDir Path directory;

    private static Map<String, String> note(String key, String text) {
        return Map.of("form_class", "Rourke2017", "form_id", "42", "demographic_no", "7", "note_key", key, "note_text", text,
                "lastUpdateUser", "5", "lastUpdateDate", "2026-01-04 10:00:00");
    }

    private static final class Visit {
        final Map<String, LiveTable> metadata = new HashMap<>();
        final FormPlan plan;
        final HistorySource source;
        final CapturedRecordReader reader;
        final Map<String, String> root = new HashMap<>();
        final Map<String, List<Map<String, String>>> children = new HashMap<>();

        Visit(FormPlan plan) {
            this(plan, plan.numbering(), mock(FormPersistence.class));
        }

        Visit(FormPlan plan, String physicalTable, FormPersistence persistence) {
            this.plan = plan;
            String table = plan.numbering();
            var relations = new HashMap<String, Relation>();
            relations.put("record", new Relation(physicalTable, "ID", "demographic_no", null, "formCreated", "formEdited", "provider_no", Map.of()));
            relations.put("flags", new Relation(FLAGS, null, null, "form_id", null, null, null, Map.of("form_name", table)));
            root.putAll(Map.of("ID", "42", "demographic_no", "7", "provider_no", "5", "formCreated", "2026-01-01",
                    "formEdited", "2026-01-04 10:00:00", "c_pName", "FAKE Saved", "c_birthDate", "2025-12-25"));
            children.put(FLAGS, List.of(Map.of("form_name", table, "form_id", "42", "field_name", "p1_birthRemarksr1", "value", "1")));
            if ("2017".equals(plan.edition())) {
                relations.put("notes", new Relation(NOTES, null, "demographic_no", "form_id", null, null, null, Map.of("form_class", "Rourke2017")));
                children.put(NOTES, List.of(note("p3_immunization", LONG_NOTE), note("p4_immunization", "FAKE second")));
            } else {
                root.put("p3_immunization", LONG_NOTE);
                root.put("p4_immunization", "FAKE second");
            }
            source = new HistorySource(table, "FAKE", Set.of(), "carlos", relations, true, null, HistorySource.Listing.LISTED, HistorySource.Write.NONE, 0);
            metadata.put(physicalTable, table(physicalTable, root));
            children.forEach((name, rows) -> metadata.put(name, table(name, rows.getFirst())));
            reader = new CapturedRecordReader(new LiveTableLoader(persistence) {
                @Override void load(Collection<String> names) { }
                @Override Optional<LiveTable> find(String name) { return Optional.ofNullable(metadata.get(name)); }
            });
        }

        private static LiveTable table(String name, Map<String, String> row) {
            var columns = new HashMap<String, LiveTable.Column>();
            for (String key : row.keySet()) {
                String type = switch (key) {
                    case "ID", "demographic_no", "form_id", "value", "position", "walk_id", "hasPain" -> "int";
                    case "formCreated", "c_birthDate", "day", "visitDate", "reviewedOn" -> "date";
                    case "formEdited", "lastUpdateDate" -> "datetime";
                    default -> "text";
                };
                columns.put(key, new LiveTable.Column(key, type, false, true, null, "ID".equals(key), false, "utf8mb4", 65535, 65535, 0, 0));
            }
            return new LiveTable(name, true, columns);
        }

        CapturedRecord capture(String digest) {
            return new CapturedRecord(source.key(), digest, root, children);
        }

        StoredRecord read() throws StorageMismatch {
            return reader.read(plan, source, 7, 42, capture(null));
        }
    }

    @ParameterizedTest
    @CsvSource({"2017,false", "2020,false", "2017,true", "2020,true"})
    void shouldPrintOnlyTheFourGuidesAndContinuation_fromTheCapture(String edition, boolean pinned) throws Exception {
        var plan = SampleRourke.plan(directory, edition);
        var visit = new Visit(plan);
        var capture = visit.capture(pinned ? plan.manifest() : null);
        visit.root.put("c_pName", "FAKE changed");
        visit.root.put("p3_immunization", "FAKE changed");
        visit.children.clear();

        var user = new LoggedInInfo();
        user.setLoggedInProvider(new Provider("5"));
        var security = mock(SecurityInfoManager.class);
        var granted = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(granted.hasPrivilege(any(), eq("r"), eq("7"))).thenReturn(true);
        when(granted.isAllowedAccessToPatientRecord(7)).thenReturn(true);
        when(security.readOnlySnapshot(eq(user), any())).thenReturn(granted);
        var catalog = mock(FormCatalog.class);
        when(catalog.release(plan.manifest())).thenReturn(Optional.of(plan));
        when(catalog.grantedSources(plan.manifest())).thenReturn(Set.of(plan.numbering()));
        var sources = mock(RecordDirectory.class);
        when(sources.source(plan.numbering())).thenReturn(Optional.of(visit.source));
        var service = new CapturedReportService(new FormAccess(security), catalog, sources, new PdfReportRenderer(HtmlPdfTestServices.newService()),
                new MessageComposer(), visit.reader, mock(ProviderDao.class));
        var command = new ReportCommand(plan.id(), 7, "42", plan.numbering(), null, null, "print", "all");
        List<String> pages = PrintedPdf.pages(service.render(user, plan, command, capture));
        assertThat(pages.size()).isGreaterThan(4);
        String text = String.join(" ", pages);
        for (int i = 1; i <= 4; i++) assertThat(text).containsOnlyOnce("FAKE Guide " + i);
        assertThat(text).containsOnlyOnce("FAKE Tick").containsOnlyOnce("FAKE first").containsOnlyOnce("endMarker")
                .containsOnlyOnce("FAKE second").contains("FAKE Saved", "2025-12-25").doesNotContain("FAKE Growth", "FAKE changed");
        assertThat(capture.toString()).doesNotContain("FAKE Saved", LONG_NOTE);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldPrintAnUnfamiliarQuestionnaire_withOrWithoutAReport(boolean layout) throws Exception {
        var sample = SamplePackage.of("first-form")
                .edit("manifest.json", file -> file.put("id", "lantern").put("title", "Evening walk").put("edition", "autumn"))
                .edit(SamplePackage.QUESTIONNAIRE, file -> {
                    file.put("url", "https://carlos-emr.github.io/native-forms/Questionnaire/lantern").put("title", "Evening walk");
                    file.set("item", SamplePackage.parse("""
                            [{'linkId':'page-1','text':'Walk','type':'group','item':[
                              {'linkId':'path','type':'string','text':'Which path did you take?'},
                              {'linkId':'light','type':'boolean','text':'Did you need a light?'},
                              {'linkId':'notes','type':'text','text':'What did you notice?'}]}]
                            """));
                })
                .layout(file -> file.removeAll().putArray("pages").addObject().put("id", "walk").put("label", "Walk"))
                .edit("assets/behaviour.json", file -> file.removeAll().put("format", 1))
                .edit("assets/registration.json", file -> {
                    file.removeAll().put("format", 1).putArray("entries").addObject().put("id", "lantern").put("label", "Evening walk");
                    if (layout) file.putObject("chartExport").put("report", "trail").put("selection", "saved");
                });
        if (layout) {
            sample.set("reports", "/reports", """
                    {'trail':{'title':'Evening route','file':'walk',
                      'sheets':[{'id':'route','body':[{'kind':'element','tag':'h1','items':['Route log']},
                           {'kind':'element','tag':'p','items':['Trail: ',{'kind':'field','item':'path'}]},
                           {'kind':'element','tag':'p','items':['Light: ',{'kind':'field','item':'light'}]},
                           {'kind':'element','tag':'p','items':['Observations: ',{'kind':'field','item':'notes'}]}]},
                           {'id':'unused','body':[{'kind':'element','tag':'p','items':['Do not export']}]}],
                      'selections':{'saved':{'label':'Record','sheets':['route']}}}}
                    """);
        } else {
            sample.remove("assets/reports.json").attachment(SamplePackage.QUESTIONNAIRE,
                    file -> ((com.fasterxml.jackson.databind.node.ObjectNode) file.get("companions")).remove("reports"));
        }
        sample.write(directory);
        FormPlan plan = SamplePackage.compiler().compile(directory);
        String note = "Along the river. ".repeat(900) + "lastMarker";
        var snapshot = Snapshot.of(new Answers(Map.of("path", Answer.of("River loop"), "light", Answer.NO,
                "notes", Answer.of(note)), Map.of()), List.of()).json(plan);
        String digest = org.apache.commons.codec.digest.DigestUtils.sha256Hex(Fingerprint.sha256(snapshot));
        var row = Map.of("revision_id", "42", "demographic_no", "7", "provider_no", "5",
                "snapshot", snapshot, "snapshot_sha256", "sha256:" + digest);
        var completed = new HashMap<>(row);
        completed.putAll(Map.of("instance_id", "21", "revision_no", "3", "is_complete", "1", "recorded_at", "2026-03-02 09:30:00"));
        String created = "2026-02-01 11:00:00.000000";
        var capture = new CapturedRecord("native_form_revision", plan.manifest(), completed, Map.of(), true, created, Map.of());
        var stored = new CapturedRecordReader(mock(LiveTableLoader.class)).read(plan, null, 7, 42, capture);
        assertThat(stored.created()).isEqualTo("2026-02-01T11:00:00");
        assertThat(stored.edited()).isEqualTo("2026-03-02T09:30:00");
        var user = new LoggedInInfo();
        user.setLoggedInProvider(new Provider("5"));
        var security = mock(SecurityInfoManager.class);
        var granted = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(granted.hasPrivilege(any(), eq("r"), eq("7"))).thenReturn(true);
        when(granted.isAllowedAccessToPatientRecord(7)).thenReturn(true);
        when(security.readOnlySnapshot(eq(user), any())).thenReturn(granted);
        var catalog = mock(FormCatalog.class);
        when(catalog.release(plan.manifest())).thenReturn(Optional.of(plan));
        var service = new CapturedReportService(new FormAccess(security), catalog, mock(RecordDirectory.class),
                new PdfReportRenderer(HtmlPdfTestServices.newService()), new MessageComposer(),
                new CapturedRecordReader(mock(LiveTableLoader.class)), mock(ProviderDao.class));
        var choice = plan.chartExport().orElseThrow();
        var command = new ReportCommand(plan.id(), 7, "42", plan.numbering(), null, null, choice.report(), choice.selection());
        var pages = PrintedPdf.pages(service.render(user, plan, command, capture));
        byte[] json = service.answers(user, plan, command, capture, java.time.ZoneId.of("America/Toronto"));
        var answer = new com.fasterxml.jackson.databind.ObjectMapper().readTree(json);
        assertThat(answer.path("resourceType").asText()).isEqualTo("QuestionnaireResponse");
        assertThat(answer.path("status").asText()).isEqualTo("completed");
        var earlier = new HashMap<>(completed);
        earlier.putAll(Map.of("revision_id", "40", "revision_no", "1"));
        for (boolean changed : List.of(false, true)) {
            if (changed) {
                String prior = snapshot.replace("River loop", "Other route");
                earlier.put("snapshot", prior);
                earlier.put("snapshot_sha256", "sha256:" + org.apache.commons.codec.digest.DigestUtils.sha256Hex(Fingerprint.sha256(prior)));
            }
            var history = new CapturedRecord(capture.table(), plan.manifest(), completed, Map.of(), true, created, earlier);
            var response = service.answers(user, plan, command, history, java.time.ZoneOffset.UTC);
            assertThat(new com.fasterxml.jackson.databind.ObjectMapper().readTree(response).path("status").asText())
                    .isEqualTo(changed ? "amended" : "completed");
        }
        earlier.put("instance_id", "22");
        assertThatThrownBy(() -> CapturedRecordReader.amended(new CapturedRecord(capture.table(), plan.manifest(), completed,
                Map.of(), true, created, earlier))).isInstanceOf(StorageMismatch.class);
        assertThat(answer.path("extension").toString()).contains(plan.manifest(), "Evening walk", "autumn");
        assertThat(answer.path("item").toString()).contains("River loop", "lastMarker", "valueBoolean");
        String text = String.join(" ", pages);
        assertThat(pages.size()).isGreaterThan(1);
        assertThat(text).containsOnlyOnce("River loop").containsOnlyOnce("lastMarker").doesNotContain("Do not export");
        if (layout) assertThat(text).contains("Route log");
        else assertThat(text).containsSubsequence("Which path did you take?", "River loop", "Did you need a light?", "No", "What did you notice?");
    }

    private static FormPersistence server(Integer mode) {
        return new FormPersistence() {
            @Override
            <T> T scalar(String statement, List<?> values, Class<T> type) {
                assertThat(statement).isEqualTo("SELECT @@lower_case_table_names");
                if (mode == null) throw new StoreRefusal(StoreRefusal.Code.UNAVAILABLE, "FAKE unavailable server setting");
                return type.cast(mode);
            }
        };
    }

    @Test
    void shouldRestoreRepeatedChildAnswers_inTheMappedNumericOrder() throws Exception {
        SamplePackage.of("first-form").file("assets/storage.json", """
                {"format":1,"backend":"mapped","source":"routes",
                 "record":{"id":"ID","patient":"demographic_no","author":{"column":"provider_no"},
                 "created":{"column":"formCreated"},"edited":{"column":"formEdited"}},
                 "children":{"days":{"kind":"rows","owner":"walk_id","order":"position","group":"walks"}},
                 "fields":{"visitDate":{"column":"visitDate"},"weight":{"column":"weight"},"hasPain":{"column":"hasPain"},
                   "painWhere":{"column":"painWhere"},"remarks":{"column":"remarks"},"totalMinutes":{"column":"totalMinutes"},
                   "reviewedOn":{"column":"reviewedOn"},"walkDay":{"child":"days","key":["day"]},
                   "walkMinutes":{"child":"days","key":["minutes"]}}}""".getBytes(java.nio.charset.StandardCharsets.UTF_8)).write(directory);
        var plan = SamplePackage.compiler().compile(directory);
        var root = new HashMap<String, String>();
        root.putAll(Map.of("ID", "42", "demographic_no", "7", "provider_no", "5", "formCreated", "2026-01-01", "formEdited", "2026-01-01 11:00:00"));
        for (String name : List.of("visitDate", "weight", "hasPain", "painWhere", "remarks", "totalMinutes", "reviewedOn")) root.put(name, null);
        var days = List.of(Map.of("ID", "3", "walk_id", "42", "position", "10", "day", "2026-01-10", "minutes", "21"),
                Map.of("ID", "4", "walk_id", "42", "position", "2", "day", "2026-01-02", "minutes", "12"));
        var source = new HistorySource("routes", "Fake", Set.of(), "carlos", Map.of(
                "record", new Relation("routes", "ID", "demographic_no", null, "formCreated", "formEdited", "provider_no", Map.of()),
                "days", new Relation("days", null, null, "walk_id", null, null, null, Map.of())),
                true, null, HistorySource.Listing.LISTED, HistorySource.Write.NONE, 0);
        var tables = new LiveTableLoader(mock(FormPersistence.class)) {
            @Override void load(Collection<String> names) { }
            @Override Optional<LiveTable> find(String name) { return Optional.of(Visit.table(name, name.equals("days") ? days.getFirst() : root)); }
        };
        var capture = new CapturedRecord("routes", null, root, Map.of("days", days));
        var saved = new CapturedRecordReader(tables).read(plan, source, 7, 42, capture);
        assertThat(saved.answers().rows().get("walks")).extracting(Answers.Row::key).containsExactly("4", "3");

        // A database using case-insensitive ordering can return 'apple' before 'Zebra'.
        var textDays = days.stream().map(day -> {
            Map<String, String> text = new HashMap<>(day);
            text.put("position", "3".equals(day.get("ID")) ? "apple" : "Zebra");
            return text;
        }).toList();
        var columns = new HashMap<>(Visit.table("days", textDays.getFirst()).columns());
        var position = new LiveTable.Column("position", "varchar", false, true, null, false, false, "utf8mb4", 32, 128, 0, 0);
        columns.put("position", position);
        var textTables = new LiveTableLoader(mock(FormPersistence.class)) {
            @Override void load(Collection<String> names) { }
            @Override Optional<LiveTable> find(String name) {
                return Optional.of(name.equals("days") ? new LiveTable(name, true, columns) : Visit.table(name, root));
            }
        };
        var live = textDays.stream().sorted(MappedRowLoader.repeatedOrder(position, columns.get("ID"))).map(day -> day.get("ID")).toList();
        assertThat(live).containsExactly("4", "3");
        var textCapture = new CapturedRecord("routes", null, root, Map.of("days", textDays));
        assertThat(new CapturedRecordReader(textTables).read(plan, source, 7, 42, textCapture).answers().rows().get("walks"))
                .extracting(Answers.Row::key).containsExactlyElementsOf(live);
    }

    @Test
    void shouldAcceptCaseVariants_whenTheServerFoldsTableNames() throws Exception {
        var plan = SampleRourke.plan(directory, "2017");
        for (int mode : List.of(1, 2)) {
            var visit = new Visit(plan, "formrourke2017", server(mode));
            assertThat(visit.read().answers().values()).containsEntry("p3_immunization", Answer.of(LONG_NOTE));
            // The table name is an identifier. The flag discriminator is a stored value and remains exact.
            visit.children.put(FLAGS, List.of(Map.of("form_name", "formrourke2017", "form_id", "42", "field_name", "p1_birthRemarksr1", "value", "1")));
            assertThatThrownBy(visit::read).isInstanceOf(StorageMismatch.class);
        }
        for (String different : List.of("formRourke2020", "formRour\u212ae2017")) {
            var visit = new Visit(plan, different, server(1));
            assertThatThrownBy(visit::read).isInstanceOf(StorageMismatch.class);
        }
    }

    @Test
    void shouldRefuseCaseVariants_whenTheServerIsCaseSensitiveOrItsModeIsUnknown() throws Exception {
        var plan = SampleRourke.plan(directory, "2017");
        var distinct = new Visit(plan, "formrourke2017", server(0));
        assertThatThrownBy(distinct::read).isInstanceOf(StorageMismatch.class);
        for (var persistence : List.of(server(3), server(null), mock(FormPersistence.class))) {
            var visit = new Visit(plan, "formrourke2017", persistence);
            assertThatThrownBy(visit::read).isInstanceOfSatisfying(StorageMismatch.class,
                    failure -> assertThat(failure.reason()).isEqualTo(StorageMismatch.Reason.UNAVAILABLE));
        }
    }

    @Test
    void shouldKeepSqlNullBlankAndUnknownDistinct_whenReadingAnUnpinnedVisit() throws Exception {
        var visit = new Visit(SampleRourke.plan(directory, "2020"));
        visit.root.put("c_pName", "");
        visit.root.put("c_birthDate", "0000-00-00");
        visit.root.put("p4_immunization", null);
        var record = visit.read();
        assertThat(record.readOnly()).isTrue();
        assertThat(record.manifest()).isNull();
        assertThat(record.answers().values()).containsEntry("c_pName", Answer.BLANK).containsEntry("p4_immunization", Answer.NULL)
                .containsEntry("c_birthDate", new Answer(Answer.State.UNREPRESENTED, "0000-00-00"));
    }

    @Test
    void shouldIgnoreOnlyTheImportersNullableRecoveryId_whenResolvingCapturedColumns() throws Exception {
        var visit = new Visit(SampleRourke.plan(directory, "2017"));
        String table = visit.source.key();
        var original = visit.metadata.get(table).columns();
        for (String name : List.of("import_archived_id", "IMPORT_ARCHIVED_ID", "import_archived_\u0131d", "import_archived_other")) {
            var columns = new HashMap<>(original);
            columns.put(name, new LiveTable.Column(name, "int", false, true, null, false, false, null, 0, 0, 0, 0));
            visit.metadata.put(table, new LiveTable(table, true, columns));
            if (name.equals("import_archived_id") || name.equals("IMPORT_ARCHIVED_ID")) assertThat(visit.read().ref().id()).isEqualTo(42);
            else assertThatThrownBy(visit::read).isInstanceOf(StorageMismatch.class);
        }
    }

    @Test
    void shouldRefuseCapture_whenEditionPatientNotesOrColumnsDoNotMatch() throws Exception {
        var visit = new Visit(SampleRourke.plan(directory, "2017"));
        var flags = visit.children.remove(FLAGS);
        assertThatThrownBy(visit::read).isInstanceOf(StorageMismatch.class);
        visit.children.put(FLAGS, List.of(Map.of("form_name", "formRourke2020", "form_id", "42", "field_name", "p1_birthRemarksr1", "value", "1")));
        assertThatThrownBy(visit::read).isInstanceOf(StorageMismatch.class);
        visit.children.put(FLAGS, flags);
        var note = new HashMap<>(visit.children.get(NOTES).getFirst());
        visit.children.put(NOTES, List.of(note, note));
        assertThatThrownBy(visit::read).isInstanceOf(StorageMismatch.class);
        visit.children.put(NOTES, List.of(note));
        for (var other : Map.of("demographic_no", "8", "form_id", "43", "form_class", "Rourke2020").entrySet()) {
            var original = note.put(other.getKey(), other.getValue());
            assertThatThrownBy(visit::read).as(other.getKey()).isInstanceOf(StorageMismatch.class);
            note.put(other.getKey(), original);
        }
        note.remove("note_text");
        assertThatThrownBy(visit::read).isInstanceOf(StorageMismatch.class);
        visit.children.put(NOTES, List.of());
        visit.root.remove("c_birthDate");
        assertThatThrownBy(visit::read).isInstanceOf(StorageMismatch.class);
    }
}

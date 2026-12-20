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
package io.github.carlos_emr.carlos.form.structured.row;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.FrmRourke2006Record;
import io.github.carlos_emr.carlos.form.FrmRourkeRecord;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Field;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.Opening;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.io.IOException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.Month;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Exercise both historical route families against the complete, same-width in-memory table. */
@Tag("integration")
@Tag("form")
class NativeVisitRowIntegrationTest {
    private static final int PATIENT = 22;
    private static final NativeVisitTable TABLE = NativeVisitTable.ORIGINAL;

    @Test
    void onlyRegisteredPageMarkersAreUsed() {
        assertEquals(7, TABLE.routes.size());
        assertEquals(425, TABLE.schema.columns().size());
        assertEquals(400, TABLE.schema.columns().keySet().stream().filter(k -> TABLE.visible(k, false)).count());
        assertEquals(419, TABLE.schema.columns().keySet().stream().filter(k -> TABLE.visible(k, true)).count());
        for (var view : TABLE.routes.subList(1, TABLE.routes.size())) {
            assertEquals(view, TABLE.page(TABLE.marker(view)));
        }
        assertThrows(IllegalArgumentException.class, () -> TABLE.marker(TABLE.entry));
        assertThrows(IllegalArgumentException.class, () -> TABLE.marker("formrourkep9"));
        assertEquals("formrourkep1", TABLE.page(null));
        assertEquals("formrourkep1", TABLE.page("unrecognized"));
        var adapter = NativeVisitRowAdapter.original();
        assertTrue(adapter.supports(TABLE.entry, TABLE.formClass, TABLE.schema.table()));
        assertFalse(adapter.supports("formrourke2006", TABLE.formClass, TABLE.schema.table()));
        assertFalse(adapter.supports(TABLE.entry, "Rourke2006", TABLE.schema.table()));
        assertFalse(adapter.supports(TABLE.entry, TABLE.formClass, "formRourke2006"));
    }

    private static String ddl(NativeRowForm.Column c) {
        if (c.name().equals("ID")) return c.quoted() + " INTEGER AUTO_INCREMENT PRIMARY KEY";
        return c.quoted() + " " + switch (c.type()) {
            case "int(10)" -> "INTEGER";
            case "mediumtext", "text" -> "CLOB";
            case "tinyint(1)" -> "TINYINT";
            default -> c.type();
        };
    }

    private static void install(Connection db) throws SQLException {
        try (var statement = db.createStatement()) {
            statement.execute("CREATE TABLE demographic (demographic_no INTEGER PRIMARY KEY)");
            statement.execute("INSERT INTO demographic VALUES (22), (23)");
            var ddl = TABLE.schema.columns().values().stream().map(NativeVisitRowIntegrationTest::ddl)
                    .collect(Collectors.joining(","));
            statement.execute("CREATE TABLE formRourke (" + ddl + ")");
        }
    }

    private static Map<String, String> imported(String marker) {
        var row = new HashMap<String, String>();
        int i = 0;
        for (var c : TABLE.schema.columns().values()) {
            String value = switch (c.name()) {
                case "ID", "formEdited" -> null;
                case "demographic_no" -> Integer.toString(PATIENT);
                case "provider_no" -> "17";
                case "c_lastVisited" -> marker;
                case "c_birthDate" -> "2020-02-29";
                case "formCreated" -> "2021-01-01";
                case "p1_date1w" -> "2024-02-29";
                case "p1_hib2m" -> "2";
                case "c_birthRemarks" -> "Clinique — français";
                case "c_riskFactors" -> "";
                default -> switch (c.type()) {
                    case "date" -> null;
                    case "tinyint(1)" -> ++i % 2 == 0 ? "0" : null;
                    default -> ++i % 2 == 0 ? "" : null;
                };
            };
            row.put(c.name(), value);
        }
        return row;
    }

    private static Field field(String name, Kind kind) {
        return new Field(name, kind, 1, name.equals("c_birthDate"), null, List.of());
    }

    @ParameterizedTest
    @ValueSource(strings = {"p1", "1"})
    void sparseSavePreservesRawValuesAcrossPageFamiliesAndProtectsRecordOwnership(String marker) throws Exception {
        var bindings = new FormBindings("rourke-2000", "2000", List.of(
                field("c_birthDate", Kind.TEXT), field("c_birthRemarks", Kind.TEXTAREA),
                field("c_riskFactors", Kind.TEXTAREA), field("p1_date1w", Kind.TEXT),
                field("p1_hib2m", Kind.CHECKBOX)), List.of());
        try (var db = DriverManager.getConnection("jdbc:h2:mem:;MODE=MySQL;DATABASE_TO_UPPER=FALSE")) {
            install(db);
            db.setAutoCommit(false);
            var store = new NativeRowStore(db, TABLE.schema);
            store.verify();
            int old = store.append(PATIENT, 0, imported(marker));
            db.commit();
            var original = store.read(PATIENT, old, false);
            assertThrows(SecurityException.class, () -> store.read(23, old, false));
            var view = TABLE.page(marker);
            var snapshot = new NativeVisitSnapshot(TABLE, view, PATIENT, old, old, original, "Female");
            var shown = snapshot.opening(bindings).values().columns();
            assertEquals("2024/02/29", shown.get("p1_date1w"));
            assertEquals("2020/02/29", shown.get("c_birthDate"));
            assertEquals("Clinique — français", shown.get("c_birthRemarks"));
            assertEquals("", shown.get("c_riskFactors"));
            assertEquals("2", original.get("p1_hib2m"));
            for (String field : List.of("c_birthDate", "p1_date1w", "c_lastVisited", "ID")) {
                var invalidEdit = Map.of(field, "2023/02/29");
                assertThrows(IllegalArgumentException.class,
                        () -> snapshot.apply(bindings, invalidEdit, "18"));
            }
            if (marker.equals("p1")) {
                var unexpectedFlag = Map.of("p1_hib2m", "on");
                assertThrows(IllegalArgumentException.class,
                        () -> snapshot.apply(bindings, unexpectedFlag, "18"));
            } else {
                assertEquals("1", snapshot.apply(bindings, Map.of("p1_hib2m", "on"), "18").get("p1_hib2m"));
            }
            var edited = snapshot.apply(bindings, Map.of("p1_date1w", "2024/03/01", "c_riskFactors", "Révision"), "18");
            int revision = store.append(PATIENT, old, edited);
            db.commit();
            var saved = store.read(PATIENT, revision, false);
            assertEquals("2024-03-01", saved.get("p1_date1w"));
            assertEquals("18", saved.get("provider_no"));
            assertEquals("Révision", saved.get("c_riskFactors"));
            assertEquals(original, store.read(PATIENT, old, false));
            var modified = Set.of("ID", "provider_no", "formEdited", "p1_date1w", "c_riskFactors");
            original.forEach((key, value) -> {
                if (!modified.contains(key)) assertEquals(value, saved.get(key), key);
            });
            var stale = new NativeVisitSnapshot(TABLE, view, PATIENT, old, revision, original, "Female");
            assertNotEquals(snapshot.fingerprint(), stale.fingerprint());
            var last = marker.equals("p1") ? "p3" : "3";
            var mirror = new NativeVisitSnapshot(TABLE, TABLE.page(last), PATIENT, revision, revision, saved, "Female");
            var otherPageEdit = Map.of("p1_date1w", "");
            assertThrows(IllegalArgumentException.class,
                    () -> mirror.apply(bindings, otherPageEdit, "18"));
            var corrected = mirror.apply(bindings, Map.of("c_riskFactors", "Correction"), "18");
            assertEquals("Correction", corrected.get("c_riskFactors"));
            assertEquals(last, corrected.get("c_lastVisited"));
            store.append(PATIENT, revision, corrected);
            db.rollback();
            assertEquals(revision, store.latest(PATIENT, false));
        }
    }

    private static int latest(LoggedInInfo actor) {
        return NativeRowTransaction.authorized(actor, PATIENT, false,
                (connection, _) -> new NativeRowStore(connection, TABLE.schema).latest(PATIENT, false));
    }

    private static Definition definition(String view) {
        var bindings = new FormBindings("rourke-2000", "2000", List.of(
                field("c_birthDate", Kind.TEXT), field("c_birthRemarks", Kind.TEXTAREA),
                field("c_riskFactors", Kind.TEXTAREA), field("p1_date1w", Kind.TEXT),
                new Field("c_pName", Kind.TEXT, 1, true, null, List.of())), List.of());
        return new Definition("native-visit-row", view, TABLE.formClass, TABLE.schema.table(), bindings,
                "a".repeat(64), "Rourke", "{}", Map.of(), null, TABLE.routes);
    }

    private static Demographic chart(int number) {
        var chart = mock(Demographic.class);
        when(chart.getDemographicNo()).thenReturn(number);
        when(chart.getFirstName()).thenReturn("Sam");
        when(chart.getLastName()).thenReturn("DEMO");
        when(chart.getYearOfBirth()).thenReturn("2020");
        when(chart.getMonthOfBirth()).thenReturn("02");
        when(chart.getDateOfBirth()).thenReturn("29");
        when(chart.getSex()).thenReturn("F");
        return chart;
    }

    @Test
    void protectedLongNameMatchesDisplayStorageAndFingerprintEvenWithSupplementaryCharacters() {
        var chart = chart(PATIENT);
        var family = "A".repeat(50);
        String given = "B".repeat(6) + "𐐀" + "C".repeat(42);
        String full = family + ", " + given;
        when(chart.getLastName()).thenReturn(family);
        when(chart.getFirstName()).thenReturn(given);
        var four = NativeVisitTable.FOUR_GUIDE;
        var today = LocalDate.of(2026, Month.JANUARY, 1);
        var first = new NativeVisitSnapshot(four, four.pages.getFirst(), PATIENT, 0, 0,
                NativeVisitSnapshot.fresh(four, chart, today), "Female");
        var bindings = new FormBindings("rourke-2006", "2006", List.of(
                new Field("c_pName", Kind.TEXT, 1, true, null, List.of())), List.of());
        String projected = family + ", " + "B".repeat(6) + "𐐀…";
        var opened = first.opening(bindings);
        assertEquals(projected, opened.values().columns().get("c_pName"));
        var candidate = first.forEdit(opened.fingerprint()).apply(bindings, Map.of(), "18");
        assertEquals(projected, candidate.get("c_pName"));
        assertTrue(four.schema.columns().get("c_pName").fits(projected));
        assertEquals(full, NativeVisitSnapshot.storedName(TABLE, full));
        String exact = "é".repeat(60);
        assertEquals(exact, NativeVisitSnapshot.storedName(four, exact));
        when(chart.getFirstName()).thenReturn(given.substring(0, given.length() - 1) + "D");
        var changed = new NativeVisitSnapshot(four, four.pages.getFirst(), PATIENT, 0, 0,
                NativeVisitSnapshot.fresh(four, chart, today), "Female");
        var fingerprint = opened.fingerprint();
        assertThrows(ConcurrentModificationException.class, () -> changed.forEdit(fingerprint));
    }

    @Test
    void fourPageGuideKeepsItsOwnPrintChoicesAndRejectsUndatedRoutes() {
        var adapter = NativeVisitRowAdapter.fourGuide();
        assertEquals(Set.of("graph"), adapter.legacyReports());
        assertEquals(4, adapter.screenCount());
        assertTrue(adapter.capabilities().containsAll(Set.of("growth-graph", "print-selection", "template-print")));
        assertFalse(adapter.capabilities().contains("browser-print"));
        assertEquals("formrourke2006", adapter.legacyRoute(mock(FrmRourke2006Record.class)));
        assertNull(adapter.legacyRoute(mock(FrmRourkeRecord.class)));
        assertEquals("formRourke2006", adapter.legacyTable("formrourke2006p4"));
        assertNull(adapter.legacyTable("formrourke20061"));
        assertNull(adapter.legacyTable("formrourkep1"));
    }

    @Test
    void registeredAdapterBindsOnlyTheApprovedPagesAndHistoricalAliases() throws Exception {
        var entry = definition(TABLE.entry);
        var adapter = assertInstanceOf(NativeVisitRowAdapter.class, entry.adapter());
        assertEquals(TABLE.pages, adapter.bindViews(entry).views());
        assertEquals(3, adapter.screenCount());
        assertTrue(adapter.capabilities().contains("growth-graph"));
        assertNull(adapter.legacyTable("other"));
        assertEquals("formRourke", adapter.legacyTable("formrourke1"));
        assertEquals(TABLE.entry, adapter.legacyRoute(mock(FrmRourkeRecord.class)));
        assertNull(adapter.legacyRoute(null));
        var first = adapter.bindViews(definition(TABLE.pages.getFirst()));
        assertEquals(TABLE.pages.get(1) + ".jsp", first.pageLink("2"));
        assertThrows(IOException.class, () -> adapter.bindViews(first));
        assertThrows(IOException.class, () -> adapter.bindViews(definition(TABLE.alternate.getFirst())));
        assertThrows(IOException.class, () -> adapter.verify(first));
        assertThrows(IOException.class, () -> adapter.open(null, first, PATIENT, 0, TABLE.entry));
    }

    @Test
    void explicitNumericVisitKeepsItsControlsGeometryAndLinksWhenReopened() throws IOException {
        var original = definition("formrourke2");
        String layout = """
                {"schema":1,"profile":"simple","id":"rourke-2000","edition":"2000","locale":"en",
                 "title":"Numeric visit","license":"Test","fields":{
                   "p1_hib2m":{"type":"checkbox","page":1},
                   "p2_varicella12m":{"type":"checkbox","page":2},
                   "p3_polio4y":{"type":"checkbox","page":3}},
                 "pages":[{"label":"First","items":[{"kind":"field","key":"p1_hib2m"}]},
                          {"label":"Second","items":[{"kind":"field","key":"p2_varicella12m"}]},
                          {"label":"Third","items":[{"kind":"field","key":"p3_polio4y"}]}]}
                """;
        var assets = Map.of("assets/numeric-pages.json", layout,
                "assets/geometry-numeric.json", "{\"pages\":[1,2,3]}",
                "assets/geometry.json", "{}", "assets/presentation.json", "{}");
        var mounted = new Definition(original.family(), original.view(), original.formClass(), original.table(),
                original.bindings(), original.digest(), original.title(), original.json(), assets,
                "current", TABLE.routes);
        var selected = mounted.adapter().bindViews(mounted);
        assertEquals(mounted.release(), selected.release());
        assertEquals("current", selected.unmarked());
        assertEquals("Numeric visit", selected.title());
        assertEquals(TABLE.alternate, selected.views());
        assertEquals("formrourke3.jsp", selected.pageLink("3"));
        assertEquals(List.of("p1_hib2m", "p2_varicella12m", "p3_polio4y"),
                selected.bindings().fields().stream().map(Field::key).toList());
        assertEquals(3, selected.asset("assets/geometry.json").path("pages").size());
        assertFalse(selected.assets().containsKey("assets/presentation.json"));
        assertSame(selected, NativeFormRegistry.initialView(mock(LoggedInInfo.class), selected, PATIENT, 7));
    }

    @Test
    void browserPrintedVisitRejectsFourGuideReportsBeforeOpeningTheChart() throws IOException {
        var adapter = NativeVisitRowAdapter.original();
        var page = adapter.bindViews(definition("formrourkep1"));
        var actor = mock(LoggedInInfo.class);
        var preview = Map.of("submit", "preview");
        assertTrue(adapter.legacyReports().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> adapter.preview(actor, page, PATIENT, 7, "unused", preview));
        assertThrows(IllegalArgumentException.class, () -> adapter.savedReport(actor, page, PATIENT, 7));
        assertThrows(IllegalArgumentException.class, () -> adapter.savedReport(actor, page, PATIENT, 7, true));
    }

    @Test
    void newAndImportedRevisionsUseTheSpringTransactionAndEnforceOwnershipAndStaleness() throws Exception {
        try (var db = DriverManager.getConnection("jdbc:h2:mem:;MODE=MySQL;DATABASE_TO_UPPER=FALSE");
             var beans = mockStatic(SpringUtils.class)) {
            install(db);
            var source = new SingleConnectionDataSource(db, true);
            var manager = new DataSourceTransactionManager(source);
            var transaction = new TransactionTemplate(manager);
            var security = mock(SecurityInfoManager.class);
            var demographics = mock(DemographicManager.class);
            var actor = mock(LoggedInInfo.class);
            when(actor.getLoggedInProviderNo()).thenReturn("18");
            for (int patient : List.of(PATIENT, 23)) {
                String number = Integer.toString(patient);
                when(security.hasPrivilege(actor, "_form", "r", number)).thenReturn(true);
                when(security.hasPrivilege(actor, "_form", "w", number)).thenReturn(true);
                when(security.hasPrivilege(actor, "_demographic", "r", number)).thenReturn(true);
                when(security.isAllowedAccessToPatientRecord(actor, patient)).thenReturn(true);
                var patientChart = chart(patient);
                when(demographics.getDemographic(actor, patient)).thenReturn(patientChart);
            }
            beans.when(() -> SpringUtils.getBean(PlatformTransactionManager.class)).thenReturn(manager);
            beans.when(() -> SpringUtils.getBean(DataSource.class)).thenReturn(source);
            beans.when(() -> SpringUtils.getBean(SecurityInfoManager.class)).thenReturn(security);
            beans.when(() -> SpringUtils.getBean(DemographicManager.class)).thenReturn(demographics);

            var entry = definition(TABLE.entry);
            var adapter = entry.adapter();
            var first = adapter.bindViews(definition(TABLE.pages.getFirst()));
            var last = adapter.bindViews(definition(TABLE.pages.getLast()));
            var firstView = first.view();
            var fresh = openFreshVisit(adapter, actor, entry, first, last);
            var patch = Map.of("c_birthRemarks", "Birth note");
            var freshFingerprint = fresh.fingerprint();
            assertThrows(IllegalStateException.class,
                    () -> adapter.save(actor, first, PATIENT, 0, freshFingerprint, patch));
            var yesterday = LocalDate.now().minusDays(1);
            var beforeMidnight = new NativeVisitSnapshot(TABLE, first.view(), PATIENT, 0, 0,
                    NativeVisitSnapshot.fresh(TABLE, chart(PATIENT), yesterday), "Female").opening(first.bindings());
            assertThrows(ConcurrentModificationException.class, () -> transaction.execute(_ ->
                    adapter.save(actor, first, PATIENT, 0, "not-a-date:invalid", patch)));
            int created = transaction.execute(_ ->
                    adapter.save(actor, first, PATIENT, 0, beforeMidnight.fingerprint(), patch));
            assertThrows(ConcurrentModificationException.class, () -> transaction.execute(_ ->
                    adapter.save(actor, first, PATIENT, 0, freshFingerprint, patch)));
            var store = new NativeRowStore(db, TABLE.schema);
            var birth = store.read(PATIENT, created, false);
            assertNewRevision(birth, yesterday);
            assertThrows(SecurityException.class, () -> adapter.open(actor, first, 23, created, firstView));
            assertThrows(SecurityException.class, () -> transaction.execute(_ ->
                    adapter.save(actor, first, 23, created, freshFingerprint, patch)));

            // Reproduce an unmarked row imported by the clinic's migration before any native edit.
            int old = transaction.execute(_ -> NativeRowTransaction.authorized(actor, PATIENT, true,
                    (connection, _) -> new NativeRowStore(connection, TABLE.schema).append(PATIENT, created, imported("3"))));
            var original = store.read(PATIENT, old, false);
            assertEquals("formrourke3", adapter.initialView(actor, entry, PATIENT, old));
            var historical = adapter.open(actor, last, PATIENT, old, last.view());
            assertImportedOpening(historical, old);
            var edit = Map.of("c_riskFactors", "Révision");
            transaction.executeWithoutResult(status -> {
                int pending = adapter.save(actor, last, PATIENT, old, historical.fingerprint(), edit);
                assertTrue(pending > old);
                status.setRollbackOnly();
            });
            assertEquals(old, latest(actor));
            int saved = transaction.execute(_ -> adapter.save(actor, last, PATIENT, old, historical.fingerprint(), edit));
            assertEquals(saved, latest(actor));
            var revision = store.read(PATIENT, saved, false);
            assertEditedRevision(revision);
            assertEquals(original, store.read(PATIENT, old, false));
            assertEquals(birth, store.read(PATIENT, created, false));
            var superseded = adapter.open(actor, last, PATIENT, old, last.view());
            assertTrue(superseded.readOnly());
            assertFalse(adapter.open(actor, last, PATIENT, saved, last.view()).readOnly());
            assertThrows(ConcurrentModificationException.class, () -> transaction.execute(_ ->
                    adapter.save(actor, last, PATIENT, old, superseded.fingerprint(), edit)));
            assertEquals(revision, store.read(PATIENT, saved, false));
            assertThrows(ConcurrentModificationException.class, () -> transaction.execute(_ ->
                    adapter.save(actor, last, PATIENT, old, historical.fingerprint(), edit)));
            assertEquals(saved, latest(actor));
            when(security.hasPrivilege(actor, "_form", "w", "22")).thenReturn(false);
            var reopened = adapter.open(actor, last, PATIENT, saved, last.view());
            assertThrows(SecurityException.class, () -> transaction.execute(_ ->
                    adapter.save(actor, last, PATIENT, saved, reopened.fingerprint(), edit)));
            assertEquals(saved, latest(actor));
            assertThrows(IllegalArgumentException.class, () -> adapter.open(null, first, PATIENT, 0, firstView));
        }
    }

    private static Opening openFreshVisit(NativeFormAdapter adapter, LoggedInInfo actor, Definition entry,
                                          Definition first, Definition last) throws IOException {
        assertEquals(first.view(), adapter.initialView(actor, entry, PATIENT, 0));
        assertEquals(last.view(), adapter.initialView(actor, last, PATIENT, 0));
        var fresh = adapter.open(actor, first, PATIENT, 0, first.view());
        assertEquals("DEMO, Sam", fresh.values().columns().get("c_pName"));
        assertEquals("2020/02/29", fresh.values().columns().get("c_birthDate"));
        assertEquals("Female", fresh.context().get("sex"));
        return fresh;
    }

    private static void assertNewRevision(Map<String, String> birth, LocalDate created) {
        assertEquals("Birth note", birth.get("c_birthRemarks"));
        assertEquals(created.toString(), birth.get("formCreated"));
        assertEquals("18", birth.get("provider_no"));
        assertEquals("2020-02-29", birth.get("c_birthDate"));
    }

    private static void assertImportedOpening(Opening historical, int source) {
        assertEquals("Clinique — français", historical.values().columns().get("c_birthRemarks"));
        assertEquals("/form/graphHeadCirc?demographic_no=22&formId=" + source, historical.context().get("headUrl"));
    }

    private static void assertEditedRevision(Map<String, String> revision) {
        assertEquals("p3", revision.get("c_lastVisited"));
        assertEquals("Révision", revision.get("c_riskFactors"));
        assertEquals("2", revision.get("p1_hib2m"));
    }
}

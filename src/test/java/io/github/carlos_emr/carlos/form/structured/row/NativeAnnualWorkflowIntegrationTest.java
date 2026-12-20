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

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.time.LocalDate;
import java.time.Month;
import java.util.List;
import java.util.Map;

import static io.github.carlos_emr.carlos.form.structured.row.NativeRowStorageIntegrationTest.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("integration")
@Tag("form")
class NativeAnnualWorkflowIntegrationTest {
    private static final LocalDate TODAY = LocalDate.of(2024, Month.FEBRUARY, 29);

    private static NativeRowSnapshot open(NativeRowForm form, Map<String, String> row, int source, int page, String sex) {
        return new NativeRowSnapshot(form, 22, source, source, row, Map.of("chartSex", sex),
                false, false, Map.of(), page);
    }

    @ParameterizedTest
    @EnumSource(value = NativeRowForm.class, names = {"ANNUAL", "ANNUAL_V2"})
    void chartAndHistoricalDirectLinksRetainCaseAndResolveToTheSameRecord(NativeRowForm form) throws IOException {
        var adapter = NativeRowAdapter.variants();
        String suffix = form == NativeRowForm.ANNUAL ? "" : "V2";
        String entry = "formannual" + suffix;
        String female = "formannualfemale" + suffix;
        String male = "formannualmale" + suffix;
        assertEquals(List.of(entry, female, male), form.routes());
        assertEquals(female, NativeAnnualWorkflow.landing(form, " F "));
        assertEquals(male, NativeAnnualWorkflow.landing(form, "M"));
        assertEquals(male, NativeAnnualWorkflow.landing(form, null));
        assertEquals(male, NativeAnnualWorkflow.landing(form, "X"));
        assertFalse(adapter.hasPageLinks());
        assertFalse(NativeRowAdapter.paged().supports(entry, form.formClass, form.table));
        for (String route : form.routes()) {
            assertEquals(entry, NativeFormRegistry.legacyEditorRoute(route));
            var d = new Definition(adapter.family(), route, form.formClass, form.table, bindings(form),
                    "a".repeat(64), form.id, "{}", Map.of(), null, form.routes());
            var mounted = adapter.bindViews(d);
            assertEquals(List.of(female, male), mounted.views());
            assertEquals(female + ".jsp", mounted.pageLink("1"));
            assertEquals(male + ".jsp", mounted.pageLink("2"));
            assertThrows(IllegalArgumentException.class, () -> mounted.pageLink("3"));
            if (!entry.equals(route)) assertEquals(route, adapter.initialView(null, mounted, 22, 9));
        }
    }

    @ParameterizedTest
    @EnumSource(value = NativeRowForm.class, names = {"ANNUAL", "ANNUAL_V2"})
    void ambiguousChartSexProvidesAnAlternativeWithoutGuessingHistoricalProvenance(NativeRowForm form) {
        var person = new Demographic(22, "Ada", "Example");
        person.setYearOfBirth("1990");
        person.setMonthOfBirth("03");
        person.setDateOfBirth("09");
        var row = NativeRowPrefill.fresh(form, person, null, TODAY);
        var expected = open(form, row, 0, 1, "F");
        assertEquals("Example, Ada", row.get("pName"));
        assertEquals("2024-02-29", row.get("formDate"));
        assertFalse(expected.opening().context().containsKey("alternateUrl"));
        assertFalse(open(form, row, 0, 2, "M").opening().context().containsKey("variantWarning"));
        for (String sex : List.of("", "X", "F")) {
            var other = open(form, row, 0, 2, sex);
            assertNotEquals(expected.fingerprint(), other.fingerprint());
            assertTrue(other.opening().context().containsKey("variantWarning"));
            assertEquals("/form/" + form.pages().getFirst() + "?demographic_no=22&formId=0",
                    other.opening().context().get("alternateUrl"));
        }
        assertNotEquals(expected.fingerprint(), open(form, row, 0, 1, "M").fingerprint());
    }

    @ParameterizedTest
    @EnumSource(value = NativeRowForm.class, names = {"ANNUAL", "ANNUAL_V2"})
    void alternateVariantEditsPreserveImportedAnswersAndReportOnlyFields(NativeRowForm form) throws Exception {
        try (var db = database()) {
            install(db, form);
            var store = new NativeRowStore(db, form);
            var row = imported(form);
            String note = form == NativeRowForm.ANNUAL ? "assessment" : "impressionPlan";
            String longNote = "Follow-up, café\n".repeat(2000);
            row.put(note, longNote);
            row.put("lmp", "2018-10-31");
            if (form == NativeRowForm.ANNUAL) {
                row.put("mammogram", "-1");
                row.put("femaleOther1", "Recorded detail");
                row.put("maleOther2", "Earlier note");
            } else {
                row.put("toDoProstateCancer", null);
            }
            int originalId = store.append(22, 0, row);
            db.commit();
            var original = store.read(22, originalId, false);
            var secondary = open(form, original, originalId, 2, "M");
            var screen = secondary.opening();
            assertTrue(screen.context().containsKey("variantWarning"));
            assertEquals("2019/02/24", screen.values().columns().get("formDate_2"));
            assertEquals(longNote, screen.values().columns().get(note + "_2"));
            var fields = bindings(form);
            for (String key : List.of("lmp", "pName_2", "age_2", "formDate", "femaleOther1")) {
                var invalidEdit = Map.of(key, "unexpected");
                assertThrows(IllegalArgumentException.class, () -> secondary.apply(fields, invalidEdit, "15"));
            }
            var update = secondary.apply(fields, Map.of("formDate_2", "2024/02/29", "signature_2", "Signed"), "15");
            int id = store.append(22, originalId, update);
            var actual = store.read(22, id, false);
            assertEquals("2024-02-29", actual.get("formDate"));
            assertEquals("Signed", actual.get("signature"));
            assertEquals("2018-10-31", actual.get("lmp"));
            assertEquals(longNote, actual.get(note));
            assertEquals(original, store.read(22, originalId, false));
            var first = open(form, actual, id, 1, "F");
            assertEquals("Signed", first.opening().values().columns().get("signature"));
            if (form == NativeRowForm.ANNUAL) {
                var report = (Map<?, ?>) first.opening().context().get("savedDetails");
                assertEquals(11, report.size());
                assertEquals("-1", report.get("mammogram"));
                assertEquals("Recorded detail", report.get("femaleOther1"));
                assertEquals("Earlier note", actual.get("maleOther2"));
                assertFalse(screen.context().containsKey("savedDetails"));
            } else {
                assertNull(actual.get("toDoProstateCancer"));
                assertFalse(first.opening().context().containsKey("savedDetails"));
                assertTrue(first.opening().context().containsKey("variantWarning"));
            }
        }
    }

    @Test
    void onlyEditedFixedWidthTextLosesMariaDbSpacePadding() throws Exception {
        var form = NativeRowForm.ANNUAL;
        try (var db = database()) {
            install(db, form);
            var store = new NativeRowStore(db, form);
            var imported = imported(form);
            imported.put("bprBottom", "75");
            imported.put("bplBottom", null);
            int old = store.append(22, 0, imported);
            var original = store.read(22, old, false);
            var historical = open(form, original, old, 1, "F");
            var fields = bindings(form);
            var edits = Map.of("bprBottom", "80 ", "bprTop", " 90", "bplTop", "9  ",
                    "menopause", "   ", "pulse", "70 ", "signature", "Dr. A ");
            var candidate = historical.apply(fields, edits, "15");

            // The embedded fixture models CHAR as VARCHAR, so it cannot hide a mismatch by trimming for us.
            assertEquals("80", candidate.get("bprBottom"));
            int saved = store.append(22, old, candidate);
            var stored = store.read(22, saved, false);
            var reopened = open(form, stored, saved, 1, "F").opening().values().columns();
            assertEquals("80", reopened.get("bprBottom"));
            assertEquals(" 90", reopened.get("bprTop"));
            assertEquals("9", reopened.get("bplTop"));
            assertEquals("", reopened.get("menopause"));
            assertNull(stored.get("bplBottom"));
            assertEquals("70 ", reopened.get("pulse"));
            assertEquals("Dr. A ", reopened.get("signature"));
            assertEquals(original, store.read(22, old, false));

            var alternate = open(form, stored, saved, 2, "M");
            var update = alternate.apply(fields, Map.of("bprBottom_2", "81 ", "bprTop_2", "8\u00a0 "), "15");
            assertEquals("81", update.get("bprBottom"));
            assertEquals("8\u00a0", update.get("bprTop"));
            var tooLong = Map.of("bprBottom", "123 ");
            assertThrows(IllegalArgumentException.class, () -> historical.apply(fields, tooLong, "15"));
        }
    }

    @Test
    void consultationLaunchRequiresChartAndPatientSpecificConsultationRights() {
        var actor = mock(LoggedInInfo.class);
        var access = mock(SecurityInfoManager.class);
        var form = NativeRowForm.ANNUAL_V2;
        when(access.hasPrivilege(actor, "_eChart", "r", null)).thenReturn(true);
        when(access.hasPrivilege(actor, "_con", "r", "22")).thenReturn(true);
        assertEquals("false", NativeAnnualWorkflow.details(form, actor, access, 22, "F").get("consultation"));
        when(access.hasPrivilege(actor, "_con", "w", "22")).thenReturn(true);
        assertEquals("true", NativeAnnualWorkflow.details(form, actor, access, 22, "F").get("consultation"));
        assertEquals("false", NativeAnnualWorkflow.details(form, actor, access, 23, "F").get("consultation"));
        assertEquals("false", NativeAnnualWorkflow.details(NativeRowForm.ANNUAL, actor, access, 22, "F").get("consultation"));
    }

    @Test
    void packagesCannotAddAHistoricalReportOrClinicalLaunchToOtherForms() {
        var mapper = new ObjectMapper();
        var screen = mapper.createObjectNode();
        screen.putObject("navigation").put("consultationLabel", "Consult");
        assertThrows(IOException.class, () -> NativeAnnualWorkflow.verifyGeometry(NativeRowForm.ALPHA, screen));
        var workflow = mapper.createObjectNode();
        workflow.putArray("savedDetails").add("provider_no");
        assertThrows(IOException.class, () -> NativeAnnualWorkflow.verifyWorkflow(NativeRowForm.ANNUAL, workflow));
        assertThrows(IOException.class, () -> NativeAnnualWorkflow.verifyWorkflow(NativeRowForm.ANNUAL_V2, workflow));
    }
}

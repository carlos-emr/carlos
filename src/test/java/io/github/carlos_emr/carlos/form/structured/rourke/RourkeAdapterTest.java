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
package io.github.carlos_emr.carlos.form.structured.rourke;

import io.github.carlos_emr.carlos.form.FrmRourke2017Record;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.Month;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static io.github.carlos_emr.carlos.form.structured.rourke.RourkeSchema.*;
import static org.junit.jupiter.api.Assertions.*;

@Tag("unit")
class RourkeAdapterTest {
    private static final FormBindings BINDINGS = new FormBindings("rourke-2017", "2017",
            List.of(new FormBindings.Field("c_pName", FormBindings.Kind.TEXT, 1, true, null, List.of()),
                    new FormBindings.Field("c_birthRemarks", FormBindings.Kind.TEXTAREA, 1, false, null, List.of()),
                    new FormBindings.Field("p3_immunization", FormBindings.Kind.TEXTAREA, 3, false, null, List.of()),
                    new FormBindings.Field("p4_immunization", FormBindings.Kind.TEXTAREA, 4, false, null, List.of()),
                    new FormBindings.Field("a", FormBindings.Kind.RADIO, 1, false, "g", List.of()),
                    new FormBindings.Field("b", FormBindings.Kind.RADIO, 1, false, "g", List.of())),
            List.of(Set.of("a", "b")), List.of(), 2, List.of(FormBindings.Action.SAVE),
            new FormBindings.Completion(0, 0));

    private static RourkeSnapshot prior() {
        var flags = new HashMap<String, Boolean>();
        flags.put("a", false);
        flags.put("b", null);
        flags.put("imported_flag", true);
        var values = new LegacyFormValues(Map.of("c_pName", "Historical", "c_birthRemarks", "Old"),
                flags, Map.of("p3_immunization", "Previous"));
        return new RourkeSnapshot(1, 3, 5, values, Map.of());
    }

    private static Map<String, String> submission() {
        return new HashMap<>(Map.of("formCreated", "", "studyID", "", "confirmedIncomplete", ""));
    }

    @Test void incompleteHeaderCannotBeAbsentOrNull() {
        var before = prior();
        var posted = submission();
        posted.remove("confirmedIncomplete");
        var fingerprint = before.fingerprint();
        assertEquals("Invalid native headers", assertThrows(IllegalArgumentException.class,
                () -> before.patch(BINDINGS, fingerprint, posted)).getMessage());
        posted.put("confirmedIncomplete", null);
        assertThrows(IllegalArgumentException.class, () -> before.patch(BINDINGS, fingerprint, posted));
        posted.put("confirmedIncomplete", "true");
        posted.put("c_birthRemarks", "Current");
        assertEquals("Current", before.patch(BINDINGS, fingerprint, posted).values().columns().get("c_birthRemarks"));
    }

    @Test void sparseEditsKeepHistoryAndAllFlagStates() {
        var before = prior();
        var post = submission();
        post.put("p4_immunization", "line one\n'quoted' & <more>");
        post.put("c_birthRemarks", "");
        var result = before.patch(BINDINGS, before.fingerprint(), post).values();
        assertEquals(before.values().flags(), result.flags());
        assertEquals("Historical", result.columns().get("c_pName"));
        assertEquals("", result.columns().get("c_birthRemarks"));
        assertEquals("Previous", result.extensions().get("p3_immunization"));
        assertEquals(post.get("p4_immunization"), result.extensions().get("p4_immunization"));
        assertFalse(before.values().extensions().containsKey("p4_immunization"));
        assertEquals("Old", before.values().columns().get("c_birthRemarks"));
    }

    @Test void requireCompleteExclusiveSelectionsAndAnUnchangedOpening() {
        var before = prior();
        var post = submission();
        post.put("a", "on");
        var fingerprint = before.fingerprint();
        assertThrows(IllegalArgumentException.class, () -> before.patch(BINDINGS, fingerprint, post));
        post.put("b", "on");
        assertThrows(IllegalArgumentException.class, () -> before.patch(BINDINGS, fingerprint, post));
        post.put("b", "");
        var result = before.patch(BINDINGS, fingerprint, post).values();
        assertEquals(Map.of("a", true, "b", false, "imported_flag", true), result.flags());
        var stale = new RourkeSnapshot(1, 3, 6, before.values(), Map.of());
        assertThrows(RehabSubmission.Stale.class, () -> stale.patch(BINDINGS, fingerprint, post));
        post.put("c_pName", "tampered");
        assertThrows(IllegalArgumentException.class, () -> before.patch(BINDINGS, fingerprint, post));
    }

    @Test void rejectsUnrecognizedFlagsAndChartKeysAndRedactsBothVersions() {
        var before = prior();
        var fingerprint = before.fingerprint();
        var posted = submission();
        var result = before.patch(BINDINGS, fingerprint, posted);
        assertEquals("RourkeSnapshot[redacted]", before.toString());
        assertEquals("Revision[redacted]", result.toString());
        var invalidChart = Map.of("c_birthRemarks", "Not a chart field");
        assertThrows(IllegalArgumentException.class, () -> before.patch(BINDINGS, fingerprint, posted, invalidChart));
        posted.put("a", "7");
        assertThrows(IllegalArgumentException.class, () -> before.patch(BINDINGS, fingerprint, posted));
    }

    @Test void datesAreCivilAndLimitsAreEnforcedBeforeSql() {
        assertEquals(161, TYPES.size());
        assertEquals("29/02/2024", normalize("c_startOfGestation", "2024-02-29"));
        assertThrows(IllegalArgumentException.class, () -> normalize("c_startOfGestation", "29/02/2025"));
        assertThrows(IllegalArgumentException.class, () -> normalize("p1_ht1w", "123456"));
        var oversized = "é".repeat(32768);
        assertThrows(IllegalArgumentException.class, () -> normalize("c_birthRemarks", oversized));
        assertThrows(IllegalArgumentException.class, () -> normalize("p4_immunization", "a\u0000b"));
        assertEquals("0000-00-00", display("p1_date1w", "0000-00-00"));
        LocalDate birth = LocalDate.of(2026, Month.JANUARY, 16);
        assertEquals(40, FrmRourke2017Record.gestationalAgeInWeeks(
                java.sql.Date.valueOf(birth.minusDays(280)), java.sql.Date.valueOf(birth)));
    }

    @Test void reportsUseOnlyApprovedParametersAndTrueFlags() {
        var props = prior().report(BINDINGS);
        assertEquals("Historical", props.getProperty("c_pName"));
        assertEquals("Previous", props.getProperty("p3_immunization"));
        for (String field : List.of("a", "b", "imported_flag")) assertFalse(props.containsKey(field));
    }
}

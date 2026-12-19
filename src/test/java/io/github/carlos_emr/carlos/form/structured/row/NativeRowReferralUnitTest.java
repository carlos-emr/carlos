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

import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.Month;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@Tag("form")
class NativeRowReferralUnitTest {
    private static final NativeRowForm FORM = NativeRowForm.LETTERHEAD;
    private static final String ID = NativeRowReferral.KEY;
    private static final String CODE = "001234";

    private static ProfessionalSpecialist match() {
        var provider = new ProfessionalSpecialist();
        provider.setReferralNo(CODE);
        provider.setFirstName("A");
        provider.setLastName("Example");
        provider.setStreetAddress("1 Main St");
        return provider;
    }

    private static Map<String, String> initial() {
        var chart = new Demographic(22, "Polly", "Patient");
        chart.setYearOfBirth("1976");
        chart.setMonthOfBirth("02");
        chart.setDateOfBirth("09");
        chart.setHin("12345");
        chart.setVer("X");
        var clinic = new Clinic();
        clinic.setClinicName("Test Clinic");
        var raw = NativeRowPrefill.fresh(FORM, chart, clinic, LocalDate.of(2026, Month.AUGUST, 18));
        raw.put("doc_name", "Dr. Original Author");
        return raw;
    }

    private static FormBindings fields() {
        return new FormBindings(FORM.id, "legacy", FORM.controls.values().stream()
                .map(c -> new FormBindings.Field(c.key(), c.kind(), 1, false, null, List.of())).toList(), List.of());
    }

    @Test
    void prefillUsesTheExactDirectoryIdentifierAndKeepsAMissingSelectionNullable() {
        var raw = initial();
        assertNull(raw.get(ID));
        assertEquals("Patient, Polly", raw.get("p_name"));
        assertEquals("1976/02/09", raw.get("p_birthdate"));
        assertEquals("12345 X", raw.get("p_healthcard"));
        assertTrue(NativeRowReferral.prefill(raw, CODE, true, key -> {
            assertEquals(CODE, key);
            return List.of(match());
        }));
        assertEquals("1234", raw.get(ID));
        assertEquals("Dr. A Example", raw.get("t_name"));
        assertEquals("1 Main St", raw.get("t_address1"));
        assertEquals("", raw.get("t_phone"));
        assertEquals("", raw.get("t_fax"));
        var origin = new NativeRowSnapshot(FORM, 22, 0, 0, raw, NativeRowPrefill.details(FORM, raw), true, false);
        var editor = origin.opening();
        assertEquals("2026/08/18", editor.values().columns().get("consultTime"));
        assertEquals(NativeRowReferral.URL, editor.context().get("referralUrl"));
        assertEquals("Dr. Original Author", origin.details().get("providerName"));
        assertEquals("Test Clinic", origin.details().get("clinicName"));
        assertNull(origin.apply(fields(), Map.of(ID, ""), "8").get(ID));
    }

    @Test
    void unresolvedOrAmbiguousReferralsDoNotFillPartialRecipientData() {
        var raw = initial();
        var expected = new HashMap<>(raw);
        assertFalse(NativeRowReferral.prefill(raw, CODE, false, _ -> fail("Unauthorised read")));
        assertFalse(NativeRowReferral.prefill(raw, CODE, true, _ -> null));
        assertFalse(NativeRowReferral.prefill(raw, CODE, true, _ -> List.of(match(), match())));
        assertFalse(NativeRowReferral.prefill(raw, "11", true, _ -> List.of(match())));
        assertFalse(NativeRowReferral.prefill(raw, "invalid", true, _ -> fail("Bad code reached lookup")));
        var over = match();
        over.setStreetAddress("A".repeat(171));
        assertFalse(NativeRowReferral.prefill(raw, CODE, true, _ -> List.of(over)));
        assertEquals(expected, raw);
        var unavailable = new NativeRowSnapshot(FORM, 22, 0, 0, raw, NativeRowPrefill.details(FORM, raw), false, true);
        assertEquals(true, unavailable.opening().context().get("referralUnavailable"));
        assertFalse(unavailable.opening().context().containsKey("referralUrl"));
        var bindings = fields();
        var requestedReferral = Map.of(ID, CODE);
        assertThrows(SecurityException.class, () -> unavailable.apply(bindings, requestedReferral, "7"));
        assertNull(unavailable.apply(fields(), Map.of("comments", "Only the letter"), "7").get(ID));
    }

    @Test
    void selectionMustFitTheNumericTableColumnAndBeAuthorizedAndCurrent() {
        assertEquals("2147483647", NativeRowReferral.number("2147483647"));
        for (var code : List.of("2147483648", "99999999999", "9a", "0", "-3", " 123")) {
            assertThrows(IllegalArgumentException.class, () -> NativeRowReferral.number(code));
        }
        assertThrows(SecurityException.class, () ->
                NativeRowReferral.validateSelection(CODE, false, _ -> fail("Unauthorised read")));
        assertThrows(IllegalArgumentException.class, () ->
                NativeRowReferral.validateSelection(CODE, true, _ -> List.of()));
        NativeRowReferral.validateSelection(CODE, true, _ -> List.of(match()));
        NativeRowReferral.validateSelection("1234", true, _ -> List.of(match()));
        var unpadded = match();
        unpadded.setReferralNo("1234");
        NativeRowReferral.validateSelection(CODE, true, _ -> List.of(unpadded));
        assertEquals(NativeRowReferral.spellings(CODE), NativeRowReferral.spellings("1234"));
        assertTrue(NativeRowReferral.spellings(CODE).contains("0000001234"));
        assertThrows(IllegalArgumentException.class, () -> NativeRowReferral.validateSelection(
                CODE, true, _ -> List.of(unpadded, match())));
        assertThrows(IllegalArgumentException.class, () -> NativeRowReferral.validateSelection(
                "1235", true, _ -> List.of(match())));
    }

    @Test
    void revisionKeepsTheOriginalSignerBodyAndDirectoryCodeWithoutCallingTheLiveDirectory() {
        var raw = initial();
        raw.put("ID", "12");
        raw.put("provider_no", "5");
        raw.put(ID, "1234");
        raw.put("comments", "\nFirst line\nSecond line\n");
        var saved = new NativeRowSnapshot(FORM, 22, 12, 12, raw, NativeRowPrefill.details(FORM, raw));
        var edited = saved.apply(fields(), Map.of("t_phone", "123"), "42");
        assertEquals("1234", edited.get(ID));
        assertEquals("5", edited.get("provider_no"));
        assertEquals("Dr. Original Author", edited.get("doc_name"));
        assertEquals(raw.get("comments"), edited.get("comments"));
        assertEquals("123", edited.get("t_phone"));
    }
}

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
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege.PrivilegeRow;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.LocalDate;
import java.time.Month;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static io.github.carlos_emr.carlos.form.structured.row.NativeRowStorageIntegrationTest.bindings;
import static org.junit.jupiter.api.Assertions.*;

@Tag("form")
class NativeMentalHealthUnitTest {
    private static final NativeRowForm FORM = NativeRowForm.MENTAL_HEALTH;
    private static final LocalDate TODAY = LocalDate.of(2024, Month.FEBRUARY, 29);

    private static Map<String, String> fresh() {
        var chart = new Demographic(12, "Ada", "Example");
        chart.setYearOfBirth("1992");
        chart.setMonthOfBirth("2");
        chart.setDateOfBirth("29");
        chart.setAddress("3 Road");
        chart.setCity("Ottawa");
        chart.setProvince("ON");
        chart.setPostal("A1A 1A1");
        return NativeRowPrefill.fresh(FORM, chart, null, TODAY);
    }

    private static NativeRowSnapshot stage(Map<String, String> row, int page) {
        var details = NativeMentalHealth.details(page, "RO", row, 0, 0, TODAY);
        return new NativeRowSnapshot(FORM, 12, 0, 0, row, details, false, false, Map.of(), page);
    }

    @Test
    void additionalExclusionUsesTheNativeRoleAndProviderRule() {
        var roles = List.of("doctor");
        var provider = new PrivilegeRow("_formMentalHealth", "42", "|o|", 0);
        var role = new PrivilegeRow("_formMentalHealth", "doctor", "o", 0);
        var global = new PrivilegeRow("_formMentalHealth", "_all", "o", 0);
        var grant = new PrivilegeRow("_formMentalHealth", "doctor", "r", 10);
        NativeMentalHealth.checkExclusion(List.of(), "42", roles);
        NativeMentalHealth.checkExclusion(List.of(provider, grant), "43", roles);
        for (var rows : List.of(List.of(provider, grant), List.of(role), List.of(global))) {
            assertThrows(SecurityException.class, () -> NativeMentalHealth.checkExclusion(rows, "42", roles));
        }
        assertThrows(SecurityException.class, () -> NativeMentalHealth.checkExclusion(List.of(), "", roles));
    }

    @Test
    void slashSuffixedStageMarkersAndUnknownRowsResolveLikeNative() {
        assertEquals("formmhreferral", NativeRowAdapter.landing(FORM, null));
        assertEquals("formmhreferral", NativeRowAdapter.landing(FORM, "not-a-stage"));
        assertEquals("formmhassessment", NativeRowAdapter.landing(FORM, " assessment/ "));
        assertEquals("formmhoutcome", NativeRowAdapter.landing(FORM, "outcome///"));
    }

    @Test
    void immutableHeadersAndEarlierStageAnswersSurviveAnAssessmentAndOutcome() {
        var row = fresh();
        assertEquals("Example, Ada", row.get("c_pName"));
        assertEquals("1992-02-29", row.get("c_birthDate"));
        assertEquals("3 Road, Ottawa, ON A1A 1A1", row.get("c_address"));
        assertNull(row.get("a_formDate"));
        var fields = bindings(FORM);
        var referral = stage(row, 1).apply(fields, Map.of("r_rps1", "27", "c_referredBy", "Original"), "12");
        assertEquals("referral", referral.get("c_lastVisited"));
        var assessment = stage(referral, 2);
        assertNotEquals(assessment.fingerprint(), stage(referral, 1).fingerprint());
        assertEquals("Original", assessment.opening().values().columns().get("c_referredBy_2"));
        assertEquals("2024/02/29", assessment.opening().values().columns().get("c_referralDate_2"));
        for (String other : List.of("c_referredBy_2", "c_pName_2", "r_rps1", "o_pe3")) {
            var unexpectedField = Map.of(other, "1");
            assertThrows(IllegalArgumentException.class, () -> assessment.apply(fields, unexpectedField, "13"));
        }
        var next = assessment.apply(fields, Map.of("a_formDate", "2024/02/29", "a_tp2", "9"), "13");
        assertEquals("assessment", next.get("c_lastVisited"));
        var outcome = stage(next, 3).apply(fields, Map.of("o_pns2", "6", "o_numVisits", "5"), "14");
        assertEquals("outcome", outcome.get("c_lastVisited"));
        assertEquals("Original", outcome.get("c_referredBy"));
        assertEquals("27", outcome.get("r_rps1"));
        assertEquals("9", outcome.get("a_tp2"));
        assertEquals("2024-02-29", outcome.get("a_formDate"));
        assertEquals("6", outcome.get("o_pns2"));
        assertEquals("14", outcome.get("provider_no"));
    }

    @Test
    void unknownImportedCatalogueAnswersRemainVisibleAndPersistUntilExplicitlyCorrected() {
        var row = fresh();
        row.put("r_rmpi1", "99");
        row.put("r_rmpi2", null);
        var referral = stage(row, 1);
        assertTrue(referral.opening().issues().containsKey("r_rmpi1"));
        assertEquals("99", referral.opening().values().columns().get("r_rmpi1"));
        var unchanged = referral.apply(bindings(FORM), Map.of("r_refComments", "Follow up"), "12");
        assertEquals("99", unchanged.get("r_rmpi1"));
        assertNull(unchanged.get("r_rmpi2"));
        for (String value : List.of("8", "-1", "0", "01", "99")) {
            var bindings = bindings(FORM);
            var invalidChoice = Map.of("r_rmpi1", value);
            assertThrows(IllegalArgumentException.class,
                    () -> referral.apply(bindings, invalidChoice, "12"));
        }
        assertEquals("7", referral.apply(bindings(FORM), Map.of("r_rmpi1", "7"), "12").get("r_rmpi1"));
    }

    @Test
    void rosterWarningIsStageSpecificAndAssessmentDateIsOnlyAnEditableSuggestion() {
        var row = fresh();
        var context = new HashMap<String, Object>();
        NativeMentalHealth.project(context, NativeMentalHealth.details(1, "UN", row, 0, 0, TODAY));
        assertTrue(context.get("rosterWarning").toString().contains("UN"));
        assertFalse(stage(row, 1).opening().context().containsKey("rosterWarning"));
        var second = stage(row, 2).opening();
        assertEquals(Map.of("a_formDate", "2024/02/29"), second.context().get("initialAnswers"));
        assertNull(second.values().columns().get("a_formDate"));
        assertTrue(NativeMentalHealth.details(2, null, row, 10, 11, TODAY).isEmpty());
        assertTrue(NativeMentalHealth.details(3, "UN", row, 0, 0, TODAY).isEmpty());
        row.put("a_formDate", "0000-00-00");
        assertTrue(NativeMentalHealth.details(2, null, row, 11, 11, TODAY).isEmpty());
    }

    @Test
    void packageCannotSwapClinicalCataloguesOrReuseThemInAnotherForm() throws IOException {
        var mapper = new ObjectMapper();
        var workflow = mapper.createObjectNode();
        workflow.set("catalogues", mapper.valueToTree(stage(fresh(), 1).opening().context().get("catalogues")));
        NativeMentalHealth.verify(workflow, FORM);
        assertThrows(IOException.class, () -> NativeMentalHealth.verify(workflow, NativeRowForm.ALPHA));
        ((com.fasterxml.jackson.databind.node.ObjectNode) workflow.at("/catalogues/0")).put("other", "r_irOther");
        assertThrows(IOException.class, () -> NativeMentalHealth.verify(workflow, FORM));
    }
}

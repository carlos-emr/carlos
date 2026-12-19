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
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Field;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.form.structured.persistence.NativePartition;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.StorageUnavailable;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("unit")
@Tag("form")
class NativeWideVisitSnapshotUnitTest {
    private static final String YES = "p1_breastFeeding1wOk";
    private static final String NO = "p1_breastFeeding1wNo";
    private static final FormBindings FORM = new FormBindings("rourke-2009", "2009", List.of(
            new Field(YES, Kind.RADIO, 1, false, "feeding", List.of()),
            new Field(NO, Kind.RADIO, 1, false, "feeding", List.of()),
            new Field("p2_pConcern4m", Kind.TEXTAREA, 2, false, null, List.of()),
            new Field("c_pName", Kind.TEXT, 1, true, null, List.of()),
            new Field("c_birthDate", Kind.TEXT, 1, true, null, List.of())), List.of(Set.of(YES, NO)));

    static Map<String, String> chart() {
        var chart = new Demographic();
        chart.setDemographicNo(17);
        chart.setFirstName("Test");
        chart.setLastName("Patient");
        chart.setPostal("H0H 0H0");
        chart.setYearOfBirth("2025");
        chart.setMonthOfBirth("01");
        chart.setDateOfBirth("07");
        return NativeWideVisitSnapshot.newChart(chart, LocalDate.of(2026, 3, 5));
    }

    static NativeWideVisitSnapshot stored(int latest, String previous) {
        var raw = chart();
        raw.put("ID", "5");
        raw.put("p2_pConcern4m", previous);
        raw.put("p3_reachesOk", "1");
        raw.put("c_famHistory", "Historical");
        raw.put(YES, null);
        raw.put(NO, "1");
        return new NativeWideVisitSnapshot(17, 5, latest, new NativePartitionedStore.Source(raw, true), chart(), "Female");
    }

    @Test void marksNewGroupsAbsentAndHistoricalNullDistinctly() {
        var fresh = new NativeWideVisitSnapshot(17, 0, 0, new NativePartitionedStore.Source(chart(), false), chart(), "Female");
        var opening = fresh.opening(FORM, new HashMap<>());
        assertThat(opening.values().flags()).isEmpty();
        assertThat(opening.values().columns()).containsEntry("c_birthDate", "07/01/2025");
        assertThat(opening.context()).containsEntry("birthDate", "2025-01-07");
        assertThat(fresh.selected().raw()).containsEntry("c_fsa", "H0H");
        var stored = stored(5, null).opening(FORM, new HashMap<>());
        assertThat(stored.values().flags()).containsEntry(YES, null).containsEntry(NO, true);
    }

    @Test void sparseEditsCarryEveryOtherColumnAndRequireExclusiveAnswers() {
        var visit = stored(5, null);
        var version = visit.opening(FORM, new HashMap<>()).fingerprint();
        assertThatThrownBy(() -> visit.apply(FORM, version, "8", Map.of(YES, "on")))
                .isInstanceOf(IllegalArgumentException.class);
        var changed = visit.apply(FORM, version, "8", Map.of(YES, "on", NO, "", "p2_pConcern4m", ""));
        var expected = new HashMap<>(visit.selected().raw());
        expected.putAll(Map.of(YES, "1", NO, "0", "p2_pConcern4m", "", "provider_no", "8"));
        assertThat(changed).hasSize(1227).isEqualTo(expected);
        assertThat(visit.selected().raw()).containsEntry(YES, null).containsEntry(NO, "1");
        for (String protectedKey : List.of("c_pName", "c_birthDate", "p3_reachesOk", "c_famHistory", "ID")) {
            assertThatThrownBy(() -> visit.apply(FORM, version, "8", Map.of(protectedKey, "new")))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test void rejectsChangedSourceAndSupersededEditor() {
        var baseline = stored(5, null).opening(FORM, new HashMap<>());
        assertThatThrownBy(() -> stored(5, "").apply(FORM, baseline.fingerprint(), "8", Map.of()))
                .isInstanceOf(ConcurrentModificationException.class);
        var prior = stored(7, null);
        var history = prior.opening(FORM, new HashMap<>());
        assertThat(history.readOnly()).isTrue();
        assertThatThrownBy(() -> prior.apply(FORM, history.fingerprint(), "8", Map.of()))
                .isInstanceOf(ConcurrentModificationException.class);
    }

    @Test void includesEveryBcSourceFlagInTheFingerprintWithoutChangingClinicalAnswers() {
        var physical = NativeWideArchive.OSCAR_BC.columns(NativeWideVisitAdapter.CONTRACT);
        var flags = new java.util.LinkedHashMap<String, String>();
        for (var key : physical.keySet()) {
            if (!NativeWideVisitAdapter.CONTRACT.columns().containsKey(key)) flags.put(key, null);
        }
        assertThat(flags).hasSize(288);
        assertThatThrownBy(() -> new NativeWideArchive.Supplement(5, Map.of())).isInstanceOf(StorageUnavailable.class);
        var initial = new NativeWideArchive.Supplement(5, flags);
        var previous = stored(5, null).selected().raw();
        var old = new NativeWideVisitSnapshot(17, 5, 5, new NativePartitionedStore.Source(previous, true, initial),
                chart(), "Female");
        var opening = old.opening(FORM, new HashMap<>());
        assertThat(opening.context()).containsKey("launchWarnings");
        assertThat(opening.values().flags()).doesNotContainKey("p1_carSeatNo");
        assertThatThrownBy(() -> old.apply(FORM, opening.fingerprint(), "8", Map.of("p1_carSeatNo", "on")))
                .isInstanceOf(IllegalArgumentException.class);
        flags.put("p1_carSeatNo", "9");
        assertThat(initial.values()).containsEntry("p1_carSeatNo", null);
        var revised = new NativeWideArchive.Supplement(5, flags);
        assertThat(revised.disclosure()).contains("1 unrecognized");
        assertThat(revised.toString()).doesNotContain("p1_carSeatNo");
        var changed = new NativeWideVisitSnapshot(17, 5, 5, new NativePartitionedStore.Source(previous, true, revised),
                chart(), "Female");
        assertThatThrownBy(() -> changed.apply(FORM, opening.fingerprint(), "8", Map.of()))
                .isInstanceOf(ConcurrentModificationException.class);
    }

    @Test void rejectsTamperedContractAndValidatesEveryPhysicalTarget() {
        var profile = NativePartition.FOUR_VISITS;
        assertThatThrownBy(() -> NativePartitionedStore.Contract.load(profile, "/native-forms/rourke2009-columns.tsv", "bad"))
                .isInstanceOf(StorageUnavailable.class);
        assertThat(new NativeWideVisitAdapter().childTables()).hasSize(5).containsExactlyInAnyOrderElementsOf(profile.tables());
        assertThat(NativeWideVisitAdapter.CONTRACT.insert()).extracting(List::size).containsExactly(17, 258, 279, 313, 363);
    }
}

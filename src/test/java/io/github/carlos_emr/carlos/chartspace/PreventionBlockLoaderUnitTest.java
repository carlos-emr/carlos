/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
package io.github.carlos_emr.carlos.chartspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.chartspace.PreventionBlockDto.State;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prevention.Prevention;
import io.github.carlos_emr.carlos.prevention.PreventionDS;
import io.github.carlos_emr.carlos.prevention.dto.PreventionDateDTO;
import io.github.carlos_emr.carlos.prevention.dto.PreventionSourceUnavailableException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Unit tests for {@link PreventionBlockLoader}: the legacy Preventions box's rows, states and order
 * as ChartSpace JSON. The prevention reads are a test seam; no Spring context or database.
 *
 * @since 2026-11-30
 */
@Tag("unit")
@DisplayName("PreventionBlockLoader")
class PreventionBlockLoaderUnitTest {

    private SecurityInfoManager security;
    private LoggedInInfo info;
    private FakeReads reads;
    private PreventionBlockLoader loader;

    /** In-memory prevention reads: the configured list, each type's records and the due ones. */
    private static final class FakeReads implements PreventionBlockLoader.PreventionReads {
        final List<Map<String, String>> configured = new ArrayList<>();
        final Map<String, List<Map<String, Object>>> records = new HashMap<>();
        final Map<String, Map<String, String>> extras = new HashMap<>();
        final Set<String> due = new java.util.HashSet<>();
        final Set<String> notApplicable = new java.util.HashSet<>();
        boolean unreadable;
        boolean noWarningTable;
        int recordReads;

        @Override
        public Prevention patientPrevention(LoggedInInfo info, int demographicNo) {
            if (noWarningTable) {
                var prevention = mock(Prevention.class);
                when(prevention.getWarningMsgs()).thenReturn(null);
                return prevention;
            }
            return new Prevention(String.valueOf(demographicNo));
        }

        @Override
        public void applyDecisionSupport(Prevention prevention) {
            due.forEach(name -> prevention.addWarning(name, "FAKE due"));
        }

        @Override
        public List<Map<String, String>> configuredPreventions() {
            return configured;
        }

        @Override
        public Map<String, List<Map<String, Object>>> recordsByType(LoggedInInfo info, int demographicNo) {
            recordReads++;
            if (unreadable) {
                throw new PreventionSourceUnavailableException(new IllegalStateException("FAKE read failure"));
            }
            return records;
        }

        int patientReads;

        @Override
        public io.github.carlos_emr.carlos.commn.model.Demographic patient(LoggedInInfo info, int demographicNo) {
            patientReads++;
            return new io.github.carlos_emr.carlos.commn.model.Demographic(demographicNo, "FAKE-Given", "FAKE-Family");
        }

        int hiddenReads;

        @Override
        public java.util.function.Predicate<String> hiddenTypes() {
            hiddenReads++;
            return name -> false;
        }

        @Override
        public boolean applies(Map<String, String> configured, io.github.carlos_emr.carlos.commn.model.Demographic patient,
                               int count, java.util.function.Predicate<String> hidden) {
            assertThat(patient.getDemographicNo()).isEqualTo(2);
            return !notApplicable.contains(configured.get("name"));
        }

        @Override
        public Map<String, String> recordExtras(String recordId) {
            return extras.getOrDefault(recordId, Map.of());
        }

        int unreadableLogged;

        @Override
        public void logUnreadable(int demographicNo) {
            unreadableLogged++;
        }

        void configure(String... names) {
            for (String name : names) {
                Map<String, String> row = new LinkedHashMap<>();
                row.put("name", name);
                row.put("desc", name + " description");
                configured.add(row);
            }
        }
    }

    private static Map<String, Object> record(String id, int year, int month, int day) {
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.set(year, month - 1, day);
        Map<String, Object> row = new HashMap<>();
        row.put("id", id);
        row.put("prevention_date_asDate", calendar.getTime());
        row.put("refused", "0");
        return row;
    }

    @BeforeEach
    void setUp() {
        security = mock(SecurityInfoManager.class);
        info = mock(LoggedInInfo.class);
        reads = new FakeReads();
        loader = new PreventionBlockLoader(security, reads);
        when(security.hasPrivilege(any(), eq("_prevention"), eq("r"), eq("2"))).thenReturn(true);
    }

    @Test
    @DisplayName("should answer NO_ACCESS without reading any prevention when _prevention read is missing")
    void shouldReturnNoAccess_whenPreventionReadMissing() {
        when(security.hasPrivilege(any(), eq("_prevention"), eq("r"), eq("2"))).thenReturn(false);
        reads.configure("Flu");

        assertThat(loader.load(info, 2).status()).isEqualTo(BlockStatus.NO_ACCESS);
        assertThat(reads.recordReads).isZero();
    }

    @Test
    @DisplayName("should read the patient's prevention records once, however many types are configured")
    void shouldReadRecordsOnce_forAllConfiguredTypes() {
        reads.configure("Flu", "HPV", "Tdap", "PAP");
        reads.records.put("Flu", List.of(record("1", 2025, 10, 21)));

        loader.load(info, 2);

        assertThat(reads.recordReads).isEqualTo(1);
        assertThat(reads.hiddenReads).as("the hidden types are read once too").isEqualTo(1);
    }

    @Test
    @DisplayName("should list a type with the rows stored under the code it retired, as the legacy box does")
    void shouldJoinRetiredCodeRows_toTheirCurrentType() {
        // Flu is the retired code of Inf (#6987): a clinic configured either way sees both rows.
        reads.configure("Inf", "HPV");
        reads.records.put("Inf", List.of(record("1", 2024, 10, 1)));
        reads.records.put("Flu", List.of(record("2", 2025, 10, 21)));
        reads.records.put("HPV Vaccine", List.of(record("3", 2020, 1, 1)));

        PreventionBlockDto dto = loader.load(info, 2);

        assertThat(dto.items()).extracting(PreventionBlockDto.Item::name, PreventionBlockDto.Item::date)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("Inf", "2025-10-21"),
                        org.assertj.core.groups.Tuple.tuple("HPV", "2020-01-01"));
        assertThat(PreventionBlockLoader.byCurrentCode(reads.records).get("Inf")).hasSize(2);
    }

    @Test
    @DisplayName("should answer EMPTY when no configured prevention applies to the patient")
    void shouldReturnEmpty_whenNothingApplies() {
        reads.configure("Flu", "HPV");
        reads.notApplicable.addAll(Set.of("Flu", "HPV"));

        assertThat(loader.load(info, 2).status()).isEqualTo(BlockStatus.EMPTY);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @org.junit.jupiter.params.provider.ValueSource(strings = {" ", "-1"})
    void shouldFlagUnknownStatus_whenTheNewestRecordHasNoOutcome(String status) {
        reads.configure("Flu");
        var unknown = record("1", 2025, 10, 21);
        unknown.put("refused", status);
        var external = record("2", 2024, 10, 1);
        external.put("refused", "3");
        reads.records.put("Flu", List.of(unknown, external));

        var item = loader.load(info, 2).items().getFirst();
        assertThat(item.state()).isEqualTo(State.STATUS_UNKNOWN);
        assertThat(item.date()).isEqualTo("2025-10-21");

        reads.configured.getFirst().put("catalogueUncertain", "true");
        assertThat(loader.load(info, 2).items().getFirst()).isEqualTo(item);
        reads.configured.getFirst().remove("catalogueUncertain");
        reads.records.put("Flu", List.of(external));
        assertThat(loader.load(info, 2).items().getFirst().state()).isEqualTo(State.UP_TO_DATE);
    }

    @Test
    @DisplayName("should map the newest record to the legacy box's state")
    void shouldMapNewestRecord_toLegacyState() {
        reads.configure("Flu", "Tdap", "HPV", "PAP", "MAM");
        reads.records.put("Flu", List.of(record("1", 2025, 10, 21), record("2", 2024, 10, 1)));
        Map<String, Object> declined = record("3", 2023, 5, 1);
        declined.put("refused", "1");
        reads.records.put("Tdap", List.of(declined));
        Map<String, Object> ineligible = record("4", 2022, 1, 1);
        ineligible.put("refused", "2");
        reads.records.put("HPV", List.of(ineligible));
        reads.records.put("PAP", List.of(record("5", 2021, 3, 3)));
        reads.extras.put("5", Map.of("result", "Pending"));

        PreventionBlockDto dto = loader.load(info, 2);

        assertThat(dto.status()).isEqualTo(BlockStatus.OK);
        assertThat(dto.items()).extracting(PreventionBlockDto.Item::name, PreventionBlockDto.Item::state,
                        PreventionBlockDto.Item::date)
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("MAM", State.NOT_DOCUMENTED, ""),
                        org.assertj.core.groups.Tuple.tuple("Flu", State.UP_TO_DATE, "2025-10-21"),
                        org.assertj.core.groups.Tuple.tuple("Tdap", State.DECLINED, "2023-05-01"),
                        org.assertj.core.groups.Tuple.tuple("HPV", State.INELIGIBLE, "2022-01-01"),
                        org.assertj.core.groups.Tuple.tuple("PAP", State.PENDING, "2021-03-03"));
        assertThat(dto.items().get(1).description()).isEqualTo("Flu description");
        assertThat(reads.patientReads).as("the patient is read once per load, not once per prevention").isEqualTo(1);
    }

    @Test
    @DisplayName("should list due preventions first, in the configured order, keeping their dates")
    void shouldListDueFirst_inConfiguredOrder() {
        reads.configure("Flu", "MAM", "Td");
        reads.records.put("Flu", List.of(record("1", 2025, 10, 21)));
        reads.records.put("Td", List.of(record("2", 2010, 1, 1)));
        reads.due.addAll(Set.of("Td", "MAM"));

        PreventionBlockDto dto = loader.load(info, 2);

        assertThat(dto.items()).extracting(PreventionBlockDto.Item::name)
                .containsExactly("MAM", "Td", "Flu");
        assertThat(dto.items().get(1).state()).isEqualTo(State.DUE);
        assertThat(dto.items().get(1).date()).isEqualTo("2010-01-01");
    }

    @Test
    void shouldKeepTheRecordedStatus_whenDecisionSupportHasNoWarningTable() {
        reads.noWarningTable = true;
        reads.configure("HPV");
        reads.records.put("HPV", List.of(record("1", 2022, 10, 21)));
        assertThat(loader.load(info, 2).items().getFirst().state()).isEqualTo(State.UP_TO_DATE);
    }

    @Test
    void shouldKeepTheNameAndDateButRequireCatalogueReview_whenTheStoredNameIsAmbiguous() {
        reads.configure("HPV", "Generic influenza");
        reads.configured.get(1).put("catalogueUncertain", "true");
        reads.records.put("Generic influenza", List.of(record("1", 2022, 10, 21)));
        reads.due.add("Generic influenza");

        var item = loader.load(info, 2).items().getFirst();

        assertThat(item.name()).isEqualTo("Generic influenza");
        assertThat(item.date()).isEqualTo("2022-10-21");
        assertThat(item.state()).isEqualTo(State.CATALOGUE_REVIEW);
    }

    @Test
    @DisplayName("should give an imported record with an inexact date no date and no status, only timing review")
    void shouldFlagTimingReview_whenImportedDateIsNotExact() {
        reads.configure("Flu");
        Map<String, Object> imported = record("1", 2019, 1, 1);
        imported.put("cds_imported", Boolean.TRUE);
        imported.put("prevention_date_info", PreventionDateDTO.from((Date) imported.get("prevention_date_asDate"),
                PartialDate.YEARONLY));
        reads.records.put("Flu", List.of(imported, record("2", 2025, 10, 21)));
        // Even a due warning does not replace the timing review.
        reads.due.add("Flu");

        PreventionBlockDto.Item item = loader.load(info, 2).items().get(0);

        assertThat(item.state()).isEqualTo(State.TIMING_REVIEW);
        assertThat(item.date()).isEmpty();
    }

    @Test
    @DisplayName("should answer ERROR, never a partial list, when a prevention read fails")
    void shouldReturnError_whenAPreventionReadFails() {
        reads.configure("Flu", "HPV");
        reads.unreadable = true;

        PreventionBlockDto dto = loader.load(info, 2);

        assertThat(dto.status()).isEqualTo(BlockStatus.ERROR);
        assertThat(dto.items()).isEmpty();
        assertThat(reads.unreadableLogged).isEqualTo(1);
    }

    @Test
    @DisplayName("should read hidden types once per block and refresh them on the next load")
    void shouldRefreshHiddenTypes_whenTheClinicChangesItsSetting() {
        PreventionManager manager = mock(PreventionManager.class);
        when(manager.getCustomPreventionItems()).thenReturn("Flu ,  HPV", "Td");
        var legacy = new PreventionBlockLoader.LegacyPreventionReads(
                mock(DemographicManager.class), mock(PreventionDS.class), manager);

        var first = legacy.hiddenTypes();
        assertThat(first.test("Flu")).isTrue();
        assertThat(first.test("HPV")).isTrue();
        assertThat(first.test("Td")).isFalse();
        org.mockito.Mockito.verify(manager).getCustomPreventionItems();

        var next = legacy.hiddenTypes();
        assertThat(next.test("Flu")).isFalse();
        assertThat(next.test("Td")).isTrue();
        assertThat(first.test("Flu")).isTrue();
        org.mockito.Mockito.verify(manager, org.mockito.Mockito.times(2)).getCustomPreventionItems();
    }

    @Test
    @DisplayName("should keep an accepted prevention up to date when its result is absent or complete")
    void shouldRetainRecordedState_whenResultIsNotPending() {
        var accepted = record("1", 2025, 10, 21);
        assertThat(PreventionBlockLoader.recordState(accepted, null)).isEqualTo(State.UP_TO_DATE);
        assertThat(PreventionBlockLoader.recordState(accepted, Map.of("result", "complete")))
                .isEqualTo(State.UP_TO_DATE);
    }

    @Test
    @DisplayName("should split the hidden prevention setting as hideItem does, at commas with the spaces around them dropped")
    void shouldSplitHiddenNames_asHideItemSplitsThem() {
        // The values String.split("\\s*,\\s*") gives for each, without the empty entries.
        assertThat(PreventionBlockLoader.hiddenPreventionNames("Flu,HPV")).containsExactlyInAnyOrder("Flu", "HPV");
        assertThat(PreventionBlockLoader.hiddenPreventionNames("Flu ,\t HPV\r\n,  Td"))
                .containsExactlyInAnyOrder("Flu", "HPV", "Td");
        // Spaces inside a name stay, and so do those before the first name and after the last.
        assertThat(PreventionBlockLoader.hiddenPreventionNames(" Flu shot , HPV-9 "))
                .containsExactlyInAnyOrder(" Flu shot", "HPV-9 ");
        assertThat(PreventionBlockLoader.hiddenPreventionNames("Flu, ,,HPV,")).containsExactlyInAnyOrder("Flu", "HPV");
        // A non-breaking space is not \s, so it is part of the name.
        assertThat(PreventionBlockLoader.hiddenPreventionNames("Flu\u00A0, HPV")).containsExactlyInAnyOrder("Flu\u00A0", "HPV");
        assertThat(PreventionBlockLoader.hiddenPreventionNames("")).isEmpty();
        assertThat(PreventionBlockLoader.hiddenPreventionNames(null)).isEmpty();
    }
}

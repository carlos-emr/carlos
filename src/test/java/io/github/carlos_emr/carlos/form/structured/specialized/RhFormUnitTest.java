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
package io.github.carlos_emr.carlos.form.structured.specialized;

import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionDao;
import io.github.carlos_emr.carlos.commn.dao.PreventionExtDao;
import io.github.carlos_emr.carlos.form.structured.row.PregnancyRecord.Active;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.sql.Date;
import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

@Tag("unit")
@Tag("form")
class RhFormUnitTest extends CarlosUnitTestBase {
    private static final Active ACTIVE = new Active("91", "1", "2026-10-08", "24");

    @BeforeEach
    void provideLegacyDependencies() {
        registerMock(PreventionDao.class, mock(PreventionDao.class));
        registerMock(PreventionExtDao.class, mock(PreventionExtDao.class));
        registerMock(PartialDateDao.class, mock(PartialDateDao.class));
    }

    private static Map<String, Object> entry(int id, String status) {
        var row = new HashMap<String, Object>();
        row.put("demographicNo", 42);
        row.put("preventionType", "RH");
        row.put("id", id);
        row.put("refused", status);
        row.put("providerName", "Clinician " + id);
        row.put("preventionDate", "2026-01-15");
        row.put("prevention_date_asDate", Date.valueOf("2026-01-15"));
        return row;
    }

    @Test
    void shouldProjectDistinctEventsForThisPatientAndWorkflowWithTheirRecordedStatusesAndProviders() {
        try (var data = mockStatic(PreventionData.class)) {
            var rows = new ArrayList<Map<String, Object>>();
            rows.add(Map.of("demographicNo", 43, "preventionType", "RH"));
            rows.add(Map.of("demographicNo", 42, "preventionType", "Other"));
            for (int i = 0; i < 4; i++) {
                String id = Integer.toString(10 + i);
                rows.add(entry(10 + i, Integer.toString(i)));
                data.when(() -> PreventionData.getPreventionKeyValues(id))
                        .thenReturn(Map.of("workflowId", "91", "lot", "L" + id, "providerName", "Wrong source",
                                "location", "Site " + id, "product", "P" + id, "dosage", "0",
                                "reason", i == 2 ? "Reason 12" : ""));
            }
            rows.add(entry(10, "1"));
            data.when(() -> PreventionData.getPreventionDataFromExt("workflowId", "91")).thenReturn(rows);
            var events = RhForm.events(42, ACTIVE);
            assertThat(events).extracting(event -> event.get("status"))
                    .containsExactly("given", "refused", "ineligible", "external");
            assertThat(events).extracting(event -> event.get("provider"))
                    .containsExactly("Clinician 10", "Clinician 11", "Clinician 12", "Clinician 13");
            assertThat(events.getFirst()).containsEntry("weeks", "2").containsEntry("id", "10")
                    .containsEntry("lot", "L10").containsEntry("reason", "");
            assertThat(events.get(2)).containsEntry("status", "ineligible").containsEntry("lot", "L12")
                    .containsEntry("location", "Site 12").containsEntry("product", "P12")
                    .containsEntry("dosage", "0").containsEntry("reason", "Reason 12");
        }
    }

    /** Imported and older records can lack the status. The form opens, the entry can be corrected or removed, and it is never listed as given. */
    @ParameterizedTest
    @NullAndEmptySource
    void shouldListTheEventAsUnknown_whenNoStatusIsRecorded(String status) {
        try (var data = mockStatic(PreventionData.class)) {
            var rows = new ArrayList<Map<String, Object>>();
            rows.add(entry(10, status));
            data.when(() -> PreventionData.getPreventionDataFromExt("workflowId", "91")).thenReturn(rows);
            data.when(() -> PreventionData.getPreventionKeyValues("10")).thenReturn(Map.of("workflowId", "91", "lot", "L10"));
            assertThat(RhForm.events(42, ACTIVE)).singleElement()
                    .satisfies(event -> assertThat(event).containsEntry("id", "10").containsEntry("status", "unknown").containsEntry("lot", "L10"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"4", "yes"})
    void shouldRejectUnknownStatusesInsteadOfReportingAdministration(String status) {
        try (var data = mockStatic(PreventionData.class)) {
            var rows = new ArrayList<Map<String, Object>>();
            rows.add(entry(10, status));
            data.when(() -> PreventionData.getPreventionDataFromExt("workflowId", "91")).thenReturn(rows);
            data.when(() -> PreventionData.getPreventionKeyValues("10")).thenReturn(Map.of("workflowId", "91"));
            assertThatThrownBy(() -> RhForm.events(42, ACTIVE))
                    .isInstanceOf(IllegalStateException.class).hasMessage("Unsupported prevention status");
        }
    }

    @Test
    void shouldAvoidAnUnlinkedSearchAndRejectAChangedPregnancyAssociation() {
        try (var data = mockStatic(PreventionData.class)) {
            assertThat(RhForm.events(42, new Active("", "", "", ""))).isEmpty();
            data.verifyNoInteractions();
            var rows = new ArrayList<Map<String, Object>>();
            rows.add(entry(10, "0"));
            data.when(() -> PreventionData.getPreventionDataFromExt("workflowId", "91")).thenReturn(rows);
            data.when(() -> PreventionData.getPreventionKeyValues("10")).thenReturn(Map.of("workflowId", "92"));
            assertThatThrownBy(() -> RhForm.events(42, ACTIVE)).isInstanceOf(ConcurrentModificationException.class);
        }
    }
}

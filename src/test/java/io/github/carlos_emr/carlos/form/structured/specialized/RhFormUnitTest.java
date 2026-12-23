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
import io.github.carlos_emr.carlos.form.engine.operation.StoredPreventionDao;
import io.github.carlos_emr.carlos.form.engine.operation.StoredPreventionDao.Stored;
import io.github.carlos_emr.carlos.form.structured.row.PregnancyRecord.Active;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.sql.Timestamp;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("form")
class RhFormUnitTest extends CarlosUnitTestBase {
    private static final Active ACTIVE = new Active("91", "1", "2026-10-08", "24");

    private final StoredPreventionDao preventions = mock(StoredPreventionDao.class);

    @BeforeEach
    void provideTheChart() {
        registerMock(StoredPreventionDao.class, preventions);
        registerMock(PartialDateDao.class, mock(PartialDateDao.class));
    }

    private static Stored entry(int id, String type, String status, String pregnancy) {
        return new Stored(id, type, null, Timestamp.valueOf("2026-01-15 00:00:00"), null, "-1", status, "0", Map.of("workflowId", pregnancy, "lot", "L" + id,
                "providerName", "Clinician " + id, "location", "Site " + id, "product", "P" + id, "dosage", "0", "reason", "Reason " + id));
    }

    @Test
    void shouldListTheInjectionsOfThisPregnancy_withTheirRecordedStates() {
        when(preventions.ofPatient(42)).thenReturn(List.of(entry(10, "RH", "0", "91"), entry(11, "RH", "1", "91"), entry(12, "RH", "2", "91"), entry(13, "RH", "3", "91"),
                entry(14, "Other", "0", "91"), entry(15, "RH", "0", "92"), new Stored(16, "RH", null, null, null, "-1", "0", "0", Map.of("workflowId", "91"))));

        var events = RhForm.events(42, ACTIVE);

        assertThat(events).extracting(event -> event.get("id"), event -> event.get("status"), event -> event.get("provider"), event -> event.get("date"), event -> event.get("weeks"))
                .containsExactly(tuple("10", "given", "Clinician 10", "2026-01-15 00:00", "2"), tuple("11", "refused", "Clinician 11", "2026-01-15 00:00", "2"),
                        tuple("12", "ineligible", "Clinician 12", "2026-01-15 00:00", "2"), tuple("13", "external", "Clinician 13", "2026-01-15 00:00", "2"),
                        tuple("16", "given", "", "Unknown", "Unknown"));
        assertThat(events.get(2)).containsEntry("lot", "L12").containsEntry("location", "Site 12").containsEntry("product", "P12").containsEntry("dosage", "0")
                .containsEntry("reason", "Reason 12");
        assertThat(events.getLast()).containsEntry("lot", "").containsEntry("reason", "");
    }

    /** Imported and older records can lack the status. The form opens and never lists the entry as given. */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "4", "y"})
    void shouldListTheEventAsUnknown_whenNobodyKnowsItsStatus(String status) {
        when(preventions.ofPatient(42)).thenReturn(List.of(entry(10, "RH", status, "91"), entry(11, "RH", "0", "91")));
        assertThat(RhForm.events(42, ACTIVE)).extracting(event -> event.get("id"), event -> event.get("status")).containsExactly(tuple("10", "unknown"), tuple("11", "given"));
    }

    @Test
    void shouldNotReadTheChart_withoutAPregnancy() {
        assertThat(RhForm.events(42, new Active("", "", "", ""))).isEmpty();
        verifyNoInteractions(preventions);
    }
}

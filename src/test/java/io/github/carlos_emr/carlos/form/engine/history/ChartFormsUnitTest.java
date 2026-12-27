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
package io.github.carlos_emr.carlos.form.engine.history;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.status.HandlerState;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@Tag("form")
class ChartFormsUnitTest {
    private static final HandlerProblem GONE = HandlerProblem.of(HandlerState.RELEASE_MISSING, "note", "FAKE note", "x");

    @Test
    void shouldAddNewestReadableRecord_whenNewestCannotBeOpened() {
        ChartForms forms = forms(entry(9, "note", GONE), entry(8, "map", null), entry(7, "note", GONE), entry(6, "note", null), entry(5, "note", null),
                entry(4, "map", null));

        assertThat(forms.started()).extracting(record -> record.ref().id()).containsExactly(9, 8, 6);
    }

    @Test
    void shouldGroupRecordsByForm_inTheWantedOrder() {
        ChartForms forms = forms(entry(9, "note", GONE), entry(8, "map", null), entry(7, "zone", null), entry(6, "note", null));

        assertThat(forms.byForm(Comparator.reverseOrder())).extracting(records -> records.stream().map(record -> record.ref().id()).toList())
                .containsExactly(List.of(7), List.of(9, 6), List.of(8));
    }

    @Test
    void shouldOpenLaterRevision_onlyFromNewestReadableRecord() {
        assertThat(new HistoryEntry(new RecordRef("old", 12), 7, "no te", "", null, null, null, true, null, null, "/x?formId=12").latestUrl())
                .isEqualTo("/form/native?form=no+te&demographic_no=7&formId=latest");
        assertThat(new HistoryEntry(new RecordRef("old", 12), 7, null, "", null, null, null, true, null, null, "/x?a=12&formId=12").latestUrl())
                .isEqualTo("/x?a=12&formId=latest");
        assertThat(entry(12, "note", null).latestUrl()).isEqualTo("/x?formId=12");
        assertThat(new HistoryEntry(new RecordRef("old", 12), 7, null, "", null, null, null, true, null, GONE, "/x?formId=12").latestUrl())
                .isEqualTo("/x?formId=12");
    }

    private static ChartForms forms(HistoryEntry... records) {
        return new ChartForms(List.of(), List.of(records), List.of());
    }

    private static HistoryEntry entry(int id, String form, HandlerProblem problem) {
        return new HistoryEntry(new RecordRef(form, id), 7, problem == null ? form : null, form, null, null, null, false, null, problem, "/x?formId=" + id);
    }
}

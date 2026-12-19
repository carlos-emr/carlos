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

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Map;

import static io.github.carlos_emr.carlos.form.structured.row.NativeRowStorageIntegrationTest.bindings;
import static io.github.carlos_emr.carlos.form.structured.row.NativeRowStorageIntegrationTest.database;
import static io.github.carlos_emr.carlos.form.structured.row.NativeRowStorageIntegrationTest.install;
import static org.junit.jupiter.api.Assertions.*;

@Tag("integration")
@Tag("form")
class NativeAntenatalStorageIntegrationTest {
    @ParameterizedTest
    @EnumSource(value = NativeRowForm.class, names = {"BCAR2007", "BCAR2012"})
    void preservesOlderRowsAndRoundTripsNullAndZeroScreeningAnswers(NativeRowForm form) throws Exception {
        try (var connection = database()) {
            install(connection, form);
            var store = new NativeRowStore(connection, form);
            store.verify();
            var fields = bindings(form);
            var draft = NativeAntenatalWorkflowUnitTest.sample(form, 2, Map.of("pg3_comment1", "untouched"));
            var inserted = draft.apply(fields, Map.of("ar2_EPDS3_4", "on", "ar2_tweakT", "003",
                    "ar2_tweakW", "Yes", "ar2_topVbac", "on", "pg2_date1", "19/11/2023"), "17");
            int first = store.append(22, store.latest(22, true), inserted);
            connection.commit();
            var raw = store.read(22, first, false);
            assertEquals("0", raw.get("ar2_EPDS3"));
            assertEquals("0", raw.get("ar2_EPDSscore"));
            assertNull(raw.get("ar2_EPDS1"));
            assertEquals("1", raw.get("ar2_topVBAC"));
            assertEquals("4", raw.get("pg1_tweakScore"));
            assertEquals("2023-11-19", raw.get("pg2_date1"));
            var snapshot = new NativeRowSnapshot(form, 22, first, first, raw, Map.of(), false, false, Map.of(), 2);
            var before = snapshot.opening().values();
            assertEquals(Boolean.TRUE, before.flags().get("ar2_EPDS3_4"));
            assertNull(before.flags().get("ar2_EPDS1"));
            assertEquals("4", before.columns().get("pg1_tweakScore_2"));
            var changed = snapshot.apply(fields, Map.of("ar2_EPDS3_4", "", "ar2_EPDS4_3", "on"), "18");
            int second = store.append(22, store.latest(22, true), changed);
            var latest = store.read(22, second, false);
            assertNull(latest.get("ar2_EPDS3"));
            assertEquals("2", latest.get("ar2_EPDS4"));
            assertEquals("2", latest.get("ar2_EPDSscore"));
            assertEquals("untouched", latest.get("pg3_comment1"));
            var edit = new NativeRowSnapshot(form, 22, second, second, latest, Map.of(), false, false, Map.of(), 2);
            var noAnswers = edit.apply(fields, Map.of("ar2_EPDS4_3", "", "ar2_tweakW", "", "ar2_tweakT", ""), "18");
            int third = store.append(22, store.latest(22, true), noAnswers);
            var cleared = store.read(22, third, false);
            assertNull(cleared.get("ar2_EPDS4"));
            assertNull(cleared.get("ar2_EPDSscore"));
            assertNull(cleared.get("ar2_tweakT"));
            assertEquals("", cleared.get("pg1_tweakScore"));
            assertEquals(latest, store.read(22, second, false));
            assertEquals(raw, store.read(22, first, false));
            assertThrows(SecurityException.class, () -> store.read(23, second, false));
            connection.rollback();
            assertEquals(first, store.latest(22, false));
        }
    }
}

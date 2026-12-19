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

import io.github.carlos_emr.carlos.form.Growth0To36FormService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Properties;

import static io.github.carlos_emr.carlos.form.structured.row.NativeRowStorageIntegrationTest.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("form")
@Tag("integration")
class NativeGrowthStorageIntegrationTest {
    @Test
    void existingInfantServiceReceivesEveryUnchangedValueAndTheOriginalVersion() throws Exception {
        var form = NativeRowForm.GROWTH_INFANT;
        try (var db = database(); var spring = mockStatic(SpringUtils.class)) {
            install(db, form);
            var store = new NativeRowStore(db, form);
            var row = imported(form);
            row.put("weight_1", " 4.50");
            row.put("length_3", null);
            row.put("comment_4", "");
            int original = store.append(22, 0, row);
            db.commit();
            var before = new NativeRowSnapshot(form, 22, original, original, store.read(22, original, true),
                    Map.of("sex", "F", "birthDate", "2018/02/03"));
            var candidate = before.apply(bindings(form), Map.of("weight_20", "9.5"), "44");
            var actor = mock(LoggedInInfo.class);
            var service = mock(Growth0To36FormService.class);
            spring.when(() -> SpringUtils.getBean(Growth0To36FormService.class)).thenReturn(service);
            when(service.saveVersion(eq(actor), eq(22), eq(original), any(Properties.class))).thenAnswer(request -> {
                Properties values = request.getArgument(3);
                assertFalse(values.containsKey(form.primary));
                assertFalse(values.containsKey("length_3"));
                assertEquals("", values.getProperty("comment_4"));
                assertEquals(" 4.50", values.getProperty("weight_1"));
                assertEquals("9.5", values.getProperty("weight_20"));
                return store.append(22, original, candidate);
            });
            int id = NativeGrowthWorkflow.appendInfant(actor, before, store, candidate);
            assertTrue(id > original);
            verify(service).saveVersion(eq(actor), eq(22), eq(original), any(Properties.class));
            assertEquals("9.5", store.read(22, id, true).get("weight_20"));
            assertEquals(before.raw(), store.read(22, original, false));
            var inconsistent = before.apply(bindings(form), Map.of("weight_20", "9.6"), "44");
            doReturn(id).when(service).saveVersion(eq(actor), eq(22), eq(original), any(Properties.class));
            assertThrows(IllegalStateException.class,
                    () -> NativeGrowthWorkflow.appendInfant(actor, before, store, inconsistent));
            db.rollback();
            assertEquals(original, store.latest(22, true));
        }
    }
}

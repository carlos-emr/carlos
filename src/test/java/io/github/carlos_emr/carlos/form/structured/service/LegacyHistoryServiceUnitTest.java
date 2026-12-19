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
package io.github.carlos_emr.carlos.form.structured.service;

import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.service.LegacyHistoryService.Key;
import io.github.carlos_emr.carlos.form.structured.service.LegacyHistoryService.PatientId;
import io.github.carlos_emr.carlos.form.structured.service.LegacyHistoryService.RecordId;
import io.github.carlos_emr.carlos.form.structured.service.LegacyHistoryService.Revision;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@Tag("form")
@Tag("unit")
class LegacyHistoryServiceUnitTest {
    private static final PatientId PATIENT = new PatientId(42);
    private static final RecordId RECORD = new RecordId(17);
    private static final Key KEY = new Key(PATIENT, "screen", "2017", RECORD);

    @Test
    void readsTheExactRevisionWithoutReplacingMissingNullOrEmptyAnswers() {
        var columns = new HashMap<String, String>();
        columns.put("nullable", null);
        columns.put("blank", "");
        columns.put("notes", "  déjà vu\r\n");
        var values = new LegacyFormValues(columns, Collections.singletonMap("choice", null),
                Map.of("notes", "separate"));
        var revision = new Revision(KEY, values);
        var history = new LegacyHistoryService(request -> {
            assertEquals(KEY, request);
            return Optional.of(revision);
        });

        var result = history.load(KEY);
        assertEquals(columns, result.columns());
        assertFalse(result.columns().containsKey("missing"));
        assertTrue(result.flags().containsKey("choice"));
        assertNull(result.flags().get("choice"));
        assertEquals("separate", result.extensions().get("notes"));
        assertEquals("Revision[redacted]", revision.toString());
        assertEquals("Key[redacted]", KEY.toString());
        assertEquals("PatientId[redacted]", PATIENT.toString());
        assertEquals("RecordId[redacted]", RECORD.toString());
    }

    @Test
    void neverFallsBackToAnotherPatientFormEditionOrRevision() {
        var values = new LegacyFormValues(Map.of(), Map.of(), Map.of());
        for (Key wrong : List.of(new Key(new PatientId(43), "screen", "2017", RECORD),
                new Key(PATIENT, "other", "2017", RECORD), new Key(PATIENT, "screen", "2020", RECORD),
                new Key(PATIENT, "screen", "2017", new RecordId(18)))) {
            var history = new LegacyHistoryService(_ -> Optional.of(new Revision(wrong, values)));
            assertThrows(NoSuchElementException.class, () -> history.load(KEY));
        }
    }

    @Test
    void distinguishesAnAbsentRevisionFromAStorageFailure() {
        var empty = new LegacyHistoryService(_ -> Optional.empty());
        assertThrows(NoSuchElementException.class, () -> empty.load(KEY));
        var failure = new IllegalStateException("storage unavailable");
        var broken = new LegacyHistoryService(_ -> { throw failure; });
        assertSame(failure, assertThrows(IllegalStateException.class, () -> broken.load(KEY)));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    void requiresPositiveExplicitIdentifiers(int id) {
        assertThrows(IllegalArgumentException.class, () -> new PatientId(id));
        assertThrows(IllegalArgumentException.class, () -> new RecordId(id));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" "})
    void rejectsIncompleteHistoryKeys(String missing) {
        assertThrows(IllegalArgumentException.class, () -> new Key(PATIENT, missing, "2017", RECORD));
        assertThrows(IllegalArgumentException.class, () -> new Key(PATIENT, "screen", missing, RECORD));
    }
}

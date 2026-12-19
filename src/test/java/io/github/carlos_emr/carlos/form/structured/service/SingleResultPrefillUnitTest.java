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

import io.github.carlos_emr.carlos.form.structured.service.FormLifecycleService.Actor;
import io.github.carlos_emr.carlos.form.structured.service.FormLifecycleService.Backend;
import io.github.carlos_emr.carlos.form.structured.service.FormLifecycleService.Context;
import io.github.carlos_emr.carlos.form.structured.service.FormLifecycleService.Scope;
import io.github.carlos_emr.carlos.form.structured.service.SingleResultPrefill.Failure;
import io.github.carlos_emr.carlos.form.structured.service.SingleResultPrefill.Lookup;
import io.github.carlos_emr.carlos.form.structured.service.SingleResultPrefill.Rejected;
import io.github.carlos_emr.carlos.form.structured.service.SingleResultPrefill.Row;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@Tag("form")
@Tag("unit")
class SingleResultPrefillUnitTest {
    private final Context context = new Context(
            new Scope("clinic", 42, "screen", "2017", "digest", Backend.LEGACY, UUID.randomUUID()),
            new Actor(7, "provider", "site", null));
    private final Row<String> answer = new Row<>("clinic", 42, "  école\r\n");

    private SingleResultPrefill<String> prefill(Lookup<String> lookup) {
        return new SingleResultPrefill<>(lookup, value -> !value.isBlank());
    }

    @Test
    void returnsTheOriginalValueOnlyForOneAuthorizedMatch() {
        var source = prefill(request -> {
            assertSame(context, request);
            return List.of(answer);
        });
        assertEquals(answer.value(), source.forNewRecord(context).orElseThrow());
        assertEquals("Row[redacted]", answer.toString());
        assertTrue(prefill(_ -> List.of()).forNewRecord(context).isEmpty());
    }

    @Test
    void neverDefaultsOnAmbiguityScopeMismatchOrInvalidData() {
        rejects(Failure.AMBIGUOUS, prefill(_ -> List.of(answer, answer)));
        rejects(Failure.WRONG_SCOPE, prefill(_ -> List.of(new Row<>("elsewhere", 42, "value"))));
        rejects(Failure.WRONG_SCOPE, prefill(_ -> List.of(new Row<>("clinic", 43, "value"))));
        rejects(Failure.INVALID_VALUE, prefill(_ -> Collections.singletonList(null)));
        rejects(Failure.INVALID_VALUE, prefill(_ -> List.of(new Row<>("clinic", 42, null))));
        rejects(Failure.INVALID_VALUE, prefill(_ -> List.of(new Row<>("clinic", 42, " "))));
        rejects(Failure.UNAVAILABLE, prefill(_ -> null));
    }

    @Test
    void reportsTheFailureStageWithoutExposingTheUnderlyingMessage() {
        var failure = new IllegalStateException("synthetic private value");
        var read = prefill(_ -> { throw failure; });
        var validation = new SingleResultPrefill<>(_ -> List.of(answer), _ -> { throw failure; });
        assertSame(failure, rejects(Failure.UNAVAILABLE, read).getCause());
        assertSame(failure, rejects(Failure.INVALID_VALUE, validation).getCause());
    }

    private Rejected rejects(Failure reason, SingleResultPrefill<String> source) {
        var error = assertThrows(Rejected.class, () -> source.forNewRecord(context));
        assertEquals(reason, error.reason());
        assertEquals(reason.name(), error.getMessage());
        return error;
    }
}

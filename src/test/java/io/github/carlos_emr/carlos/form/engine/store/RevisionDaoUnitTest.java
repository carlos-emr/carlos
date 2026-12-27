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
package io.github.carlos_emr.carlos.form.engine.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.model.nativeforms.NativeFormInstance;
import io.github.carlos_emr.carlos.form.model.nativeforms.NativeFormRevision;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** An insert without a usable identity must stop before the next write or read-back. */
@Tag("unit")
class RevisionDaoUnitTest {
    private final FormPersistence persistence = mock(FormPersistence.class);
    private final RevisionDao revisions = new RevisionDao(persistence);
    private final FormPlan plan = mock(FormPlan.class);
    private final LocalDateTime now = LocalDateTime.of(2026, 1, 12, 10, 0);
    private final Revision revision = new Revision(7, null, Answers.EMPTY, AnswerPatch.NONE, Map.of(), "101", 12, null, now, "save", false, "en");

    @Test
    void shouldDetectChangedAnswers_andIgnoreCountersAndUnansweredItems() {
        var row = new Answers.Row("r1", Map.of("detail", Answer.YES));
        var before = new Snapshot(Map.of("note", Answer.of("FAKE")), Map.of("group", List.of(row)), Map.of("group", 2), List.of());
        var noChange = new Snapshot(Map.of("note", Answer.of("FAKE"), "blank", Answer.BLANK, "absent", Answer.NULL),
                before.rows(), Map.of("group", 3), List.of());
        var changed = new Answers.Row("r1", Map.of("detail", Answer.NO));
        var after = new Snapshot(before.values(), Map.of("group", List.of(changed)), before.nextKeys(), List.of());

        assertThat(RevisionDao.differentAnswers(before, noChange)).isFalse();
        assertThat(RevisionDao.differentAnswers(before, after)).isTrue();
        assertThat(RevisionDao.differentAnswers(before, new Snapshot(before.values(), Map.of(), Map.of(), List.of()))).isTrue();
        assertThat(RevisionDao.differentAnswers(before, new Snapshot(Map.of(), before.rows(), Map.of(), List.of()))).isTrue();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0, -1})
    void shouldRefuseInstance_whenGeneratedIdentityIsMissingOrInvalid(Integer id) {
        var entity = mock(NativeFormInstance.class);
        when(entity.instanceId()).thenReturn(id);
        when(persistence.insert(any(NativeFormInstance.class))).thenReturn(entity);
        var failure = catchThrowableOfType(StoreRefusal.class, () -> revisions.insertInstance(plan, revision, now, null, null));
        assertThat(failure.code()).isEqualTo(StoreRefusal.Code.ALTERED);
        assertThat(failure).hasMessageContaining("instance identifier");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0, -1})
    void shouldRefuseRevision_whenGeneratedIdentityIsMissingOrInvalid(Integer id) {
        var entity = mock(NativeFormRevision.class);
        when(entity.revisionId()).thenReturn(id);
        when(persistence.insert(any(NativeFormRevision.class))).thenReturn(entity);
        var failure = catchThrowableOfType(StoreRefusal.class, () -> revisions.insert(plan, revision, 1, 1, 1, null, 0, Snapshot.EMPTY));
        assertThat(failure.code()).isEqualTo(StoreRefusal.Code.ALTERED);
        assertThat(failure).hasMessageContaining("revision identifier");
    }
}

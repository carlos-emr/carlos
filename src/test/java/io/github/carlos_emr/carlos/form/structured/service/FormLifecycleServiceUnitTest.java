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
import io.github.carlos_emr.carlos.form.structured.service.FormLifecycleService.*;
import io.github.carlos_emr.carlos.form.structured.service.LegacyPatchService.ColumnEdit;
import io.github.carlos_emr.carlos.form.structured.service.LegacyPatchService.ExtensionEdit;
import io.github.carlos_emr.carlos.form.structured.service.LegacyPatchService.FlagEdit;
import io.github.carlos_emr.carlos.form.structured.service.LegacyPatchService.State;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

@Tag("form")
@Tag("unit")
class FormLifecycleServiceUnitTest {
    private static final LegacyFormValues INITIAL = new LegacyFormValues(Map.of("note", "initial"),
            Map.of("choice", true), Map.of("extra", ""));
    private final Store store = new Store();
    private final Context legacy = context(Backend.LEGACY);
    private final Context modern = context(Backend.V2);
    private final FormLifecycleService service = new FormLifecycleService(store,
            new LegacyPatchService(Set.of("note"), Set.of("choice"), List.of(), Set.of("extra")),
            (before, after, firstSave, confirmed) -> {
                if (firstSave && after.columns().get("note").isBlank() && !confirmed) {
                    throw new IllegalArgumentException("Confirmation required");
                }
            });

    private static Context context(Backend backend) {
        var scope = new Scope("clinic", 42, "screen", "2017", "digest", backend, UUID.randomUUID());
        return new Context(scope, new Actor(7, "provider", "site", null));
    }

    private Editor start(Context context) {
        return service.openNew(context, () -> INITIAL);
    }

    private Receipt submit(Editor editor, Operation operation, String note) {
        return service.submit(editor.opening().context(), editor, UUID.randomUUID(), operation,
                List.of(new ColumnEdit("note", note)), false);
    }

    @Test
    void restoresTheOriginalEditorAndReplaysAnIdenticalRequestEvenAfterDemographicsChange() {
        var editor = start(legacy);
        assertEquals(0, store.lastRevision());
        var restored = FormLifecycleService.restore(editor.opening(), INITIAL);
        assertEquals(editor.id(), restored.id());
        assertSame(INITIAL, restored.values());
        var request = UUID.randomUUID();
        var edits = List.of(new ColumnEdit("note", "  déjà vu\r\n"), new FlagEdit("choice", State.SQL_NULL),
                new ExtensionEdit("extra", null));
        var first = service.submit(legacy, restored, request, Operation.SAVE, edits, false);
        store.version = "updated";
        assertEquals(first, service.submit(legacy, editor, request, Operation.SAVE, edits, false));
        assertEquals(1, store.lastRevision());
        var saved = service.read(legacy, first.revision());
        assertEquals("  déjà vu\r\n", saved.columns().get("note"));
        assertTrue(saved.flags().containsKey("choice"));
        assertNull(saved.flags().get("choice"));
        assertTrue(saved.extensions().containsKey("extra"));
        assertNull(saved.extensions().get("extra"));
        rejects(Failure.REQUEST_REUSED,
                () -> service.submit(legacy, editor, request, Operation.SAVE, edits, true));
        rejects(Failure.REQUEST_REUSED,
                () -> service.submit(legacy, editor, request, Operation.SAVE, List.of(), false));
        store.rows.clear();
        rejects(Failure.INCOMPLETE_WRITE,
                () -> service.submit(legacy, editor, request, Operation.SAVE, edits, false));
    }

    @Test
    void continuesAnOlderLegacyRecordWithoutChangingTheChartOrMutatingEitherOriginal() {
        submit(start(legacy), Operation.SAVE, "old");
        var stale = service.openCurrent(legacy);
        submit(service.openCurrent(legacy), Operation.AUTOSAVE, "current");
        rejects(Failure.STALE, () -> submit(stale, Operation.SAVE, "overwrite"));
        rejects(Failure.WRONG_OPERATION, () -> service.openHistorical(legacy, 2));
        var prior = service.openHistorical(legacy, 1);
        rejects(Failure.WRONG_OPERATION, () -> submit(prior, Operation.SAVE, "overwrite"));
        var result = submit(prior, Operation.CONTINUE_HISTORY, "correction");
        assertEquals(Status.HISTORICAL, result.status());
        var row = store.load(result.revision());
        assertEquals(1, row.parent());
        assertEquals(2, row.base());
        assertEquals("old", service.read(legacy, 1).columns().get("note"));
        assertEquals("current", service.openCurrent(legacy).values().columns().get("note"));
        assertEquals("correction", service.read(legacy, 3).columns().get("note"));
        rejects(Failure.STALE, () -> submit(prior, Operation.CONTINUE_HISTORY, "late"));
        rejects(Failure.WRONG_OPERATION, () -> service.resumeDraft(legacy));
    }

    @Test
    void draftIsPrivateUntilPublishedAndACollidingTabCannotOverwriteIt() {
        var first = start(modern);
        var second = start(modern);
        var draft = submit(first, Operation.AUTOSAVE, "draft");
        assertEquals(Status.DRAFT, draft.status());
        assertEquals(0, store.chartRevision());
        rejects(Failure.UNAVAILABLE, () -> service.read(modern, draft.revision()));
        var other = new Context(modern.scope(), new Actor(8, "other", "site", 1));
        rejects(Failure.UNAVAILABLE, () -> service.resumeDraft(other));
        rejects(Failure.DRAFT_EXISTS, () -> submit(second, Operation.PUBLISH, "overwrite"));
        var resume = service.resumeDraft(modern);
        assertEquals("draft", resume.values().columns().get("note"));
        var published = submit(resume, Operation.PUBLISH, "signed");
        assertEquals(Status.PUBLISHED, published.status());
        assertEquals(0, store.draftRevision());
        assertEquals("signed", service.read(modern, published.revision()).columns().get("note"));
        rejects(Failure.STALE, () -> submit(resume, Operation.PUBLISH, "late"));
        rejects(Failure.WRONG_OPERATION, () -> service.openHistorical(modern, 1));
    }

    @Test
    void discardsOnlyAnUnmodifiedDraftCommandAndNeverPublishesIt() {
        var editor = start(modern);
        rejects(Failure.WRONG_OPERATION, () -> submit(editor, Operation.DISCARD, "discard"));
        rejects(Failure.WRONG_OPERATION, () -> submit(editor, Operation.SAVE, "legacy"));
        submit(editor, Operation.AUTOSAVE, "unsaved");
        var draft = service.resumeDraft(modern);
        store.version = "changed";
        rejects(Failure.PREFILL_CHANGED, () -> submit(draft, Operation.PUBLISH, "late"));
        rejects(Failure.WRONG_OPERATION, () -> submit(draft, Operation.DISCARD, "edit"));
        var receipt = service.submit(modern, draft, UUID.randomUUID(), Operation.DISCARD, List.of(), false);
        assertEquals(Status.DISCARDED, receipt.status());
        assertEquals(0, store.chartRevision());
        assertEquals(0, store.draftRevision());
        rejects(Failure.UNAVAILABLE, () -> service.read(modern, receipt.revision()));
    }

    @Test
    void rechecksAuthorizationBeforePrefillWriteAndReplay() {
        store.permissions.remove(Operation.READ);
        rejects(Failure.DENIED, () -> service.openNew(legacy, () -> fail("Unauthorized lookup")));
        store.permissions.add(Operation.READ);
        var editor = start(legacy);
        rejects(Failure.DENIED,
                () -> service.submit(modern, editor, UUID.randomUUID(), Operation.SAVE, List.of(), false));
        store.permissions.remove(Operation.CREATE);
        rejects(Failure.DENIED, () -> submit(editor, Operation.SAVE, "late"));
        store.permissions.add(Operation.CREATE);
        var request = UUID.randomUUID();
        service.submit(legacy, editor, request, Operation.SAVE, List.of(), false);
        store.permissions.remove(Operation.SAVE);
        rejects(Failure.DENIED, () -> service.submit(legacy, editor, request, Operation.SAVE, List.of(), false));
        rejects(Failure.UNAVAILABLE, () -> service.read(context(Backend.LEGACY), 1));
        assertEquals(1, store.lastRevision());
    }

    @Test
    void rejectsChangedPrefillsAlteredSnapshotsAndUnacknowledgedWrites() {
        rejects(Failure.PREFILL_CHANGED, () -> service.openNew(legacy, () -> {
            store.version = "changed";
            return INITIAL;
        }));
        var editor = start(legacy);
        rejects(Failure.INVALID_CONTEXT, () -> FormLifecycleService.restore(editor.opening(),
                new LegacyFormValues(Map.of(), Map.of(), Map.of())));
        store.version = "changed-again";
        rejects(Failure.PREFILL_CHANGED, () -> submit(editor, Operation.SAVE, "late"));
        var current = start(legacy);
        store.ignoreWrites = true;
        rejects(Failure.INCOMPLETE_WRITE, () -> submit(current, Operation.SAVE, "updated"));
        assertEquals(0, store.lastRevision());
    }

    @Test
    void confirmationIsRequiredBeforeAppendingAnIncompleteRecord() {
        var editor = start(legacy);
        assertThrows(IllegalArgumentException.class, () -> submit(editor, Operation.SAVE, ""));
        assertEquals(0, store.lastRevision());
        var receipt = service.submit(legacy, editor, UUID.randomUUID(), Operation.SAVE,
                List.of(new ColumnEdit("note", "")), true);
        assertEquals("", service.read(legacy, receipt.revision()).columns().get("note"));
        rejects(Failure.STALE, () -> start(legacy));
    }

    @Test
    void rejectsInvalidScopeAndRevisionRelationships() {
        rejects(Failure.INVALID_CONTEXT, () -> new Actor(1, "provider", "site", 0));
        rejects(Failure.INVALID_CONTEXT, () -> new Context(null, legacy.actor()));
        rejects(Failure.INVALID_REVISION, () -> new Revision(legacy, 1, 1, 0, Status.PUBLISHED, "v", INITIAL));
        rejects(Failure.INVALID_REVISION, () -> new Revision(legacy, 1, 0, 0, Status.DRAFT, "v", INITIAL));
        rejects(Failure.INVALID_REVISION, () -> new Revision(modern, 3, 1, 2, Status.HISTORICAL, "v", INITIAL));
        rejects(Failure.INVALID_REVISION, () -> new Revision(legacy, 3, 1, 1, Status.HISTORICAL, "v", INITIAL));
    }

    private static void rejects(Failure reason, Executable operation) {
        assertEquals(reason, assertThrows(Rejected.class, operation).reason());
    }

    /** Minimal in-memory revision pointers for testing the policy independently of persistence. */
    private static final class Store implements Repository, Session {
        final Map<Long, Revision> rows = new HashMap<>();
        final Map<UUID, Receipt> receipts = new HashMap<>();
        final Set<Operation> permissions = EnumSet.allOf(Operation.class);
        String version = "v1";
        long chart;
        long draft;
        boolean ignoreWrites;

        @Override public <T> T locked(Context context, Function<Session, T> work) { return work.apply(this); }
        @Override public boolean allowed(Operation operation) { return permissions.contains(operation); }
        @Override public String demographicVersion() { return version; }
        @Override public long lastRevision() { return rows.size(); }
        @Override public long chartRevision() { return chart; }
        @Override public long draftRevision() { return draft; }
        @Override public Revision load(long revision) { return rows.get(revision); }
        @Override public Optional<Receipt> receipt(UUID requestId) { return Optional.ofNullable(receipts.get(requestId)); }

        @Override public void append(Revision revision, Receipt receipt) {
            if (ignoreWrites) return;
            rows.put(revision.number(), revision);
            receipts.put(receipt.requestId(), receipt);
            switch (revision.status()) {
                case DRAFT -> draft = revision.number();
                case PUBLISHED -> {
                    chart = revision.number();
                    draft = 0;
                }
                case DISCARDED -> draft = 0;
                case HISTORICAL -> {
                    // Historical versions do not move the chart or draft pointer.
                }
            }
        }
    }
}

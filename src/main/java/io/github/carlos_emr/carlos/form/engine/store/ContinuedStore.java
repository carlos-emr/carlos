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

import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Backend;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch.Reason;
import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal.Code;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Records of a source that is no longer written. Its rows stay as they are. The first edit of one of them starts a record in
 * the engine tables, and new identifiers continue above the last one of the source, so both parts are one list.
 */
@Component
class ContinuedStore implements FormBackend {
    private final FormPersistence persistence;
    private final SourceInventory inventory;
    private final MappedStore mapped;
    private final GenericStore generic;
    private final RevisionDao revisions;
    private final FormLedgerDao ledger;

    ContinuedStore(FormPersistence persistence, SourceInventory inventory, MappedStore mapped, GenericStore generic, RevisionDao revisions, FormLedgerDao ledger) {
        this.persistence = persistence;
        this.inventory = inventory;
        this.mapped = mapped;
        this.generic = generic;
        this.revisions = revisions;
        this.ledger = ledger;
    }

    @Override
    public boolean supports(FormPlan plan) {
        return plan.storage().backend() == Backend.CONTINUED;
    }

    @Override
    public void verify(FormPlan plan) throws StorageMismatch {
        mapped.withFreshTables(plan, () -> MappedStore.verifyComplete(layout(plan)));
        generic.verifyTables();
    }

    /** What the source never had can still be answered in a continuation. */
    @Override
    public Set<String> unavailable(FormPlan plan) {
        return persistence.read(() -> {
            var layout = readable(plan);
            return layout.lost().isEmpty() ? Set.of() : layout.unavailable();
        });
    }

    @Override
    public void verifyReadable(FormPlan plan) throws StorageMismatch {
        layout(plan);
        generic.verifyTables();
    }

    private MappedLayout layout(FormPlan plan) throws StorageMismatch {
        var layout = mapped.layout(plan);
        HistorySource source = layout.source();
        MappedLayout.requireWritable(plan.storage(), source.write(), source.key());
        try {
            verifyFrozen(persistence, layout.record(), source);
        } catch (StoreRefusal database) {
            throw new StorageMismatch(Reason.UNAVAILABLE, database.getMessage());
        }
        return layout;
    }

    /** A row above the mark would have the same address as a continuation, so nothing is shown until the site has settled it. */
    static void verifyFrozen(FormPersistence persistence, MappedLayout.Scope rows, HistorySource source) throws StorageMismatch {
        String id = rows.owner().quoted();
        boolean above = persistence.read(() -> !persistence.rows("SELECT 1 FROM " + rows.table().quoted() + " WHERE " + id + " >= ? LIMIT 1", List.of(source.firstNewId())).isEmpty());
        if (above) throw new StorageMismatch(Reason.UNAVAILABLE, "Source " + source.key() + " has rows above its frozen mark");
    }

    private MappedLayout readable(FormPlan plan) {
        try {
            return layout(plan);
        } catch (StorageMismatch mismatch) {
            throw StoreRefusal.unavailable(mismatch);
        }
    }

    private static boolean isContinuation(MappedLayout layout, int id) {
        return id >= layout.source().firstNewId();
    }

    @Override
    public Optional<StoredRecord> latest(FormPlan plan, int demographicNo) {
        return persistence.read(() -> {
            var layout = readable(plan);
            return latest(plan, layout, demographicNo);
        });
    }

    /** The source takes no more rows. What this engine has saved is therefore newer than all of them, also when an old row has a date in the future. */
    private Optional<StoredRecord> latest(FormPlan plan, MappedLayout layout, int demographicNo) {
        return revisions.latest(plan.id(), demographicNo, layout.source().key()).map(row -> continuation(plan, layout, demographicNo, row, true, false))
                .or(() -> mapped.latestId(layout, demographicNo).flatMap(id -> mapped.read(plan, layout, demographicNo, id, false, any -> true)));
    }

    @Override
    public Optional<RecordRef> latestRef(FormPlan plan, int demographicNo) {
        return persistence.read(() -> {
            var layout = readable(plan);
            String source = layout.source().key();
            return revisions.latest(plan.id(), demographicNo, source).map(RevisionDao.Row::record).or(() -> mapped.latestId(layout, demographicNo))
                    .map(id -> new RecordRef(source, id));
        });
    }

    @Override
    public Optional<StoredRecord> read(FormPlan plan, int demographicNo, RecordRef ref) {
        return persistence.read(() -> read(plan, readable(plan), demographicNo, ref, false));
    }

    @Override
    public boolean amended(FormPlan plan, StoredRecord record) {
        if (!Boolean.TRUE.equals(record.complete()) || !record.ref().source().equals(plan.storage().source())) return false;
        return persistence.read(() -> isContinuation(readable(plan), record.ref().id())
                && revisions.amended(plan.id(), record, record.ref().source()));
    }

    @Override
    public Optional<StoredRecord> lock(FormPlan plan, int demographicNo, RecordRef ref) {
        return persistence.write(() -> read(plan, readable(plan), demographicNo, ref, true));
    }

    private Optional<StoredRecord> read(FormPlan plan, MappedLayout layout, int demographicNo, RecordRef ref, boolean lock) {
        if (!ref.source().equals(layout.source().key())) return Optional.empty();
        if (!isContinuation(layout, ref.id())) return mapped.read(plan, layout, demographicNo, ref.id(), lock, id -> newestId(plan, layout, demographicNo, id) == id);
        return revisions.find(plan.id(), demographicNo, ref.source(), ref.id()).map(row -> {
            if (lock) revisions.lock(row.id());
            return continuation(plan, layout, demographicNo, row, newestId(plan, layout, demographicNo, ref.id()) == ref.id(), lock);
        });
    }

    private StoredRecord continuation(FormPlan plan, MappedLayout layout, int demographicNo, RevisionDao.Row row, boolean latest, boolean lock) {
        return generic.record(plan, demographicNo, row, latest, originalReadOnly(layout, demographicNo, row, lock));
    }

    /** What continues a row of another chart can hold the answers of another patient, whoever has moved the one or the other. */
    private boolean originalReadOnly(MappedLayout layout, int demographicNo, RevisionDao.Row row, boolean lock) {
        if (row.continued() == 0) return false;
        var rows = layout.record();
        int elsewhere = persistence.scalar("SELECT COUNT(*) FROM " + rows.table().quoted() + " WHERE " + rows.owner().quoted() + " = ? AND NOT (" + rows.patient().quoted() + " <=> ?)",
                List.of(row.continued(), demographicNo), Number.class).intValue();
        if (elsewhere > 0) throw new StoreRefusal(Code.UNAVAILABLE, "The record continues a row of source " + layout.source().key() + " that is in another chart");
        // An import or a correction to the source can have revealed an archive marker after this continuation began.
        var columns = layout.archiveColumns();
        if (columns.isEmpty()) return false;
        var original = persistence.textRows(rows.recordColumns(columns, row.continued(), demographicNo, List.of(), lock));
        if (original.size() != 1) return true;
        boolean engineRow = ledger.pin(rows.table().name(), demographicNo, row.continued()).map(FormLedgerDao.Pin::origin).filter(RecordChain.OWN::equals).isPresent();
        for (int i = 0; i < columns.size(); i++) {
            if (MappedLayout.blocksEdit(columns.get(i).name(), original.getFirst().get(i, String.class), engineRow)) return true;
        }
        return false;
    }

    @Override
    public RecordRef newest(FormPlan plan, int demographicNo, RecordRef ref) {
        return persistence.read(() -> new RecordRef(ref.source(), newestId(plan, readable(plan), demographicNo, ref.id())));
    }

    private int newestId(FormPlan plan, MappedLayout layout, int demographicNo, int id) {
        if (plan.registration().longitudinal()) return latest(plan, layout, demographicNo).map(record -> record.ref().id()).orElse(id);
        String source = layout.source().key();
        int last = isContinuation(layout, id) ? id : ledger.chain(layout.record().table().name(), demographicNo).newest(id);
        Optional<Integer> instance = isContinuation(layout, last) ? revisions.find(plan.id(), demographicNo, source, last).map(RevisionDao.Row::instance) : revisions.continuation(source, last);
        return instance.flatMap(number -> revisions.newest(plan.id(), demographicNo, number)).map(RevisionDao.Row::record).orElse(last);
    }

    @Override
    public StoredRecord append(FormPlan plan, Revision revision) {
        return persistence.write(() -> {
            WriterBindings.checkWriter(persistence, plan);
            var layout = mapped.current(plan);
            try {
                HistorySource frozenSource = layout.source();
                MappedLayout.requireWritable(plan.storage(), frozenSource.write(), frozenSource.key());
                verifyFrozen(persistence, layout.record(), frozenSource);
                MappedStore.verifyComplete(layout);
                generic.verifyTables();
            } catch (StorageMismatch mismatch) {
                throw StoreRefusal.unavailable(mismatch);
            }
            String source = layout.source().key();
            StoredRecord base = revision.base();
            if (base == null) return generic.begin(plan, revision, revision.recorded(), source, null, inventory.nextId(source), Snapshot.EMPTY);
            if (isContinuation(layout, base.ref().id())) {
                revisions.find(plan.id(), revision.demographicNo(), source, base.ref().id()).ifPresent(row -> {
                    if (originalReadOnly(layout, revision.demographicNo(), row, true)) throw new StoreRefusal(Code.READ_ONLY, "The source record is read-only");
                });
                return generic.proceed(plan, revision, source, inventory.nextId(source));
            }
            var rows = mapped.base(plan, layout, revision);
            if (newestId(plan, layout, revision.demographicNo(), base.ref().id()) != base.ref().id()) throw new StoreRefusal(Code.ALTERED, "The base record is not the newest revision any more");
            LocalDateTime created = base.created() == null ? revision.recorded() : base.created();
            return generic.begin(plan, withAnswers(revision, continued(plan, revision.answers())), created, source, base.ref().id(), inventory.nextId(source),
                    Snapshot.of(continued(plan, base.answers()), MappedRowLoader.kept(plan, layout, rows)));
        });
    }

    /**
     * What stands beside the list of an old record says something about that record, such as who has written it. The continuation
     * has its own author, so it keeps such a value among the values without a question, where the clinician can still read it.
     */
    private static Answers continued(FormPlan plan, Answers answers) {
        var values = new LinkedHashMap<>(answers.values());
        values.keySet().removeAll(beside(plan));
        return new Answers(values, answers.rows());
    }

    private static Set<String> beside(FormPlan plan) {
        return plan.storage().children().values().stream().flatMap(child -> child.beside().keySet().stream()).collect(Collectors.toSet());
    }

    private static Revision withAnswers(Revision r, Answers answers) {
        return new Revision(r.demographicNo(), r.base(), answers, r.patch(), r.values(), r.providerNo(), r.securityNo(), r.appointmentNo(), r.recorded(), r.submission(), r.complete(), r.language(), r.page(), r.openedOn());
    }

    @Override
    public List<Difference> unexplained(FormPlan plan, Revision revision, List<Difference> differences) {
        if (differences.isEmpty() || revision.base() == null) return differences;
        var beside = beside(plan);
        return differences.stream().filter(difference -> !beside.contains(difference.linkId()) || difference.stored() != null
                || !difference.sent().equals(revision.base().answers().values().get(difference.linkId()))).toList();
    }
}

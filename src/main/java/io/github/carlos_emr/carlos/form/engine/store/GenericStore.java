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

import io.github.carlos_emr.carlos.form.engine.plan.Behaviour;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Backend;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch.Reason;
import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal.Code;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Records of new forms, entirely in the engine tables. */
@Component
class GenericStore implements FormBackend {
    private final FormPersistence persistence;
    private final LiveTableLoader tables;
    private final SourceInventory inventory;
    private final WriterBindings bindings;
    private final RevisionDao revisions;
    private final ReleaseDao releases;
    private final FormLedgerDao ledger;

    GenericStore(FormPersistence persistence, LiveTableLoader tables, SourceInventory inventory, RevisionDao revisions, ReleaseDao releases, FormLedgerDao ledger) {
        this.persistence = persistence;
        this.tables = tables;
        this.inventory = inventory;
        this.bindings = new WriterBindings(persistence, tables, inventory);
        this.revisions = revisions;
        this.releases = releases;
        this.ledger = ledger;
    }

    @Override
    public boolean supports(FormPlan plan) {
        return plan.storage().backend() == Backend.GENERIC;
    }

    @Override
    public void verify(FormPlan plan) throws StorageMismatch {
        verifyTables();
        try {
            if (plan.storage().source() != null && inventory.find(plan.storage().source()).isEmpty()) {
                throw new StorageMismatch(Reason.NOT_GRANTED, "The site has no source " + plan.storage().source());
            }
        } catch (StoreRefusal database) {
            throw new StorageMismatch(Reason.UNAVAILABLE, database.getMessage());
        }
    }

    void verifyTables() throws StorageMismatch {
        tables.withFreshTables(RevisionDao.TABLES, this::checkTables);
    }

    private void checkTables() throws StorageMismatch {
        try {
            tables.load(RevisionDao.TABLES);
            for (String name : RevisionDao.TABLES) {
                LiveTable table = tables.find(name).orElseThrow(() -> new StorageMismatch(Reason.RELATION_MISSING, "Relation " + name + " does not exist"));
                if (!table.transactional()) throw new StorageMismatch(Reason.ENGINE, "Relation " + name + " cannot take part in a transaction");
            }
        } catch (StoreRefusal database) {
            throw new StorageMismatch(Reason.UNAVAILABLE, database.getMessage());
        }
    }

    @Override
    public Optional<StoredRecord> latest(FormPlan plan, int demographicNo) {
        return persistence.read(() -> revisions.latest(plan.id(), demographicNo, null).map(row -> record(plan, demographicNo, row, true)));
    }

    @Override
    public Optional<RecordRef> latestRef(FormPlan plan, int demographicNo) {
        return persistence.read(() -> revisions.latest(plan.id(), demographicNo, null).map(row -> row.ref(plan.id())));
    }

    @Override
    public Optional<StoredRecord> read(FormPlan plan, int demographicNo, RecordRef ref) {
        if (!ref.source().equals(plan.id())) return Optional.empty();
        return persistence.read(() -> revisions.find(plan.id(), demographicNo, null, ref.id()).map(row -> record(plan, demographicNo, row, isLatest(plan, demographicNo, row))));
    }

    @Override
    public boolean amended(FormPlan plan, StoredRecord record) {
        return Boolean.TRUE.equals(record.complete()) && record.ref().source().equals(plan.id())
                && persistence.read(() -> revisions.amended(plan.id(), record, null));
    }

    private boolean isLatest(FormPlan plan, int demographicNo, RevisionDao.Row row) {
        return newest(plan, demographicNo, row.ref(plan.id())).id() == row.id();
    }

    @Override
    public RecordRef newest(FormPlan plan, int demographicNo, RecordRef ref) {
        return persistence.read(() -> {
            var row = plan.registration().longitudinal() ? revisions.latest(plan.id(), demographicNo, null)
                    : revisions.find(plan.id(), demographicNo, null, ref.id()).flatMap(found -> revisions.newest(plan.id(), demographicNo, found.instance()));
            return row.map(found -> found.ref(plan.id())).orElse(ref);
        });
    }

    @Override
    public Optional<StoredRecord> lock(FormPlan plan, int demographicNo, RecordRef ref) {
        return persistence.write(() -> {
            revisions.lock(ref.id());
            return read(plan, demographicNo, ref);
        });
    }

    @Override
    public StoredRecord append(FormPlan plan, Revision revision) {
        return persistence.write(() -> {
            WriterBindings.checkWriter(persistence, plan);
            if (revision.base() == null) bindings.checkFirstSharedSave(plan.id());
            try {
                verify(plan);
            } catch (StorageMismatch mismatch) {
                throw StoreRefusal.unavailable(mismatch);
            }
            if (revision.base() == null) return begin(plan, revision, time(revision), null, null, 0, Snapshot.EMPTY);
            return proceed(plan, revision, null, 0);
        });
    }

    /**
     * Starts a record.
     *
     * @param source frozen source whose numbering the record continues, or null
     * @param origin record of that source that was edited, null for a new record
     * @param number identifier of the revision in that source
     */
    StoredRecord begin(FormPlan plan, Revision revision, LocalDateTime created, String source, Integer origin, int number, Snapshot start) {
        Snapshot content = start.edited(plan, revision.answers());
        int release = releases.register(plan, revision.providerNo());
        int instance = revisions.insertInstance(plan, revision, created, source, origin);
        return written(plan, revision, revisions.insert(plan, at(revision), instance, 1, release, source, number, content), content);
    }

    /** Adds the next revision of the base record's instance. */
    StoredRecord proceed(FormPlan plan, Revision revision, String source, int number) {
        StoredRecord base = revision.base();
        if (base.demographicNo() != revision.demographicNo() || !base.ref().source().equals(source == null ? plan.id() : source)) {
            throw new IllegalArgumentException("The base record is of another patient or form");
        }
        RevisionDao.Row row = revisions.find(plan.id(), revision.demographicNo(), source, base.ref().id()).orElseThrow(() -> new StoreRefusal(Code.ALTERED, "The base record no longer exists"));
        revisions.lock(row.id());
        StoredRecord now = record(plan, revision.demographicNo(), row, true);
        if (row.number() != row.newest() || !now.fingerprint().equals(base.fingerprint())) throw new StoreRefusal(Code.ALTERED, "The base record is not the newest revision any more");
        if (now.readOnly()) throw new StoreRefusal(Code.READ_ONLY, "The base record is read-only");
        Snapshot content = Snapshot.parse(row.snapshot()).edited(plan, revision.answers());
        int release = releases.register(plan, revision.providerNo());
        return written(plan, revision, revisions.insert(plan, at(revision), row.instance(), row.number() + 1, release, source, number, content), content);
    }

    private StoredRecord written(FormPlan plan, Revision revision, RevisionDao.Row row, Snapshot expected) {
        StoredRecord stored = record(plan, revision.demographicNo(), row, true);
        if (!stored.answers().equals(expected.view(plan).answers())) throw new StoreRefusal(Code.ALTERED, "Stored content differs from the submitted revision: answers");
        return stored;
    }

    private static LocalDateTime time(Revision revision) {
        return revision.recorded().truncatedTo(ChronoUnit.MICROS);
    }

    private static Revision at(Revision r) {
        return new Revision(r.demographicNo(), r.base(), r.answers(), r.patch(), r.values(), r.providerNo(), r.securityNo(), r.appointmentNo(), time(r), r.submission(), r.complete(), r.language(), r.page(), r.openedOn());
    }

    private StoredRecord record(FormPlan plan, int demographicNo, RevisionDao.Row row, boolean latest) {
        return record(plan, demographicNo, row, latest, false);
    }

    StoredRecord record(FormPlan plan, int demographicNo, RevisionDao.Row row, boolean latest, boolean originalReadOnly) {
        Snapshot snapshot = Snapshot.parse(row.snapshot());
        Snapshot.View view = snapshot.view(plan);
        Behaviour.Submission submission = plan.behaviour().submissions().get(row.submission());
        var chain = row.continued() == 0 ? null : chain(demographicNo, row);
        // Older snapshots can contain a marker, even when the original column is no longer on this site.
        boolean readOnly = originalReadOnly || plan.behaviour().lifecycle().readOnlyAfterSave() || submission != null && submission.readOnlyAfter();
        if (chain != null) {
            boolean engineRow = RecordChain.OWN.equals(chain.revisionOrigin(row.continued()));
            readOnly |= snapshot.retained().stream().anyMatch(value -> MappedLayout.blocksEdit(value.column(), value.text(), engineRow));
        }
        return new StoredRecord(row.ref(plan.id()), demographicNo, row.provider(), AnswerText.moment(row.created()), AnswerText.moment(row.recorded()), row.manifest(),
                chain == null ? RecordChain.OWN : chain.origin(row.continued()), view.answers(), view.undisplayed(), row.fingerprint(), latest, readOnly, row.complete(),
                chain == null ? row.first() : chain.beginning(row.continued()), null, Set.of(), RecordChain.OWN);
    }

    /** A record that continues a source row began where that row began. */
    private RecordChain chain(int demographicNo, RevisionDao.Row row) {
        String table = inventory.find(row.source()).map(source -> source.relations().get("record").table())
                .orElseThrow(() -> new StoreRefusal(Code.UNAVAILABLE, "NOT_GRANTED: no source " + row.source()));
        return ledger.chain(table, demographicNo);
    }
}

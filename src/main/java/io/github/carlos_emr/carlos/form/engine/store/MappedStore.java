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
import io.github.carlos_emr.carlos.form.engine.plan.Storage;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Backend;
import io.github.carlos_emr.carlos.form.engine.store.LiveTable.Kind;
import io.github.carlos_emr.carlos.form.engine.store.MappedRowLoader.Rows;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch.Reason;
import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord.Beginning;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.IntPredicate;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/** Every revision is a complete new row, with its child rows, in the relations that the original form used. */
@Component
class MappedStore implements FormBackend {
    /** Two revisions of a patient cannot have the same second in some relations. The later one then gets the next free second. */
    private static final int LATER_SECONDS = MappedRowPersister.CLOCK_TOLERANCE_SECONDS + 1;
    private final FormPersistence persistence;
    private final LiveTableLoader tables;
    private final SourceInventory inventory;
    private final MappedRowLoader loader;
    private final MappedRowPersister persister;
    private final FormLedgerDao ledger;
    private final ReleaseDao releases;

    MappedStore(FormPersistence persistence, LiveTableLoader tables, SourceInventory inventory, MappedRowLoader loader, MappedRowPersister persister, FormLedgerDao ledger, ReleaseDao releases) {
        this.persistence = persistence;
        this.tables = tables;
        this.inventory = inventory;
        this.loader = loader;
        this.persister = persister;
        this.ledger = ledger;
        this.releases = releases;
    }

    @Override
    public boolean supports(FormPlan plan) {
        return plan.storage().backend() == Backend.MAPPED;
    }

    @Override
    public void verify(FormPlan plan) throws StorageMismatch {
        tables.withFreshTables(sourceTables(plan), () -> verifyLayout(plan, layout(plan)));
    }

    private void verifyLayout(FormPlan plan, MappedLayout layout) throws StorageMismatch {
        MappedLayout.requireWritable(plan.storage(), layout.source().write(), layout.source().key());
        for (LiveTable table : layout.tables()) {
            if (!table.transactional()) throw new StorageMismatch(Reason.ENGINE, "Relation " + table.name() + " cannot take part in a transaction");
        }
        verifyComplete(layout);
        verifyReadOnly(plan);
        if (!layout.unstored().isEmpty()) throw new StorageMismatch(Reason.COLUMN_MISSING, "No column for question " + layout.unstored().iterator().next());
        for (var child : layout.children().values()) {
            if (!layout.groups().isEmpty() && child.child().group() != null && child.identity() == null && child.order() == null) {
                throw new StorageMismatch(Reason.COLUMN_MISSING, "Relation " + child.table().name() + " has no column that tells its rows apart");
            }
        }
        MappedRowPersister.verifyDefaults(layout);
    }

    void withFreshTables(FormPlan plan, LiveTableLoader.Verification action) throws StorageMismatch {
        tables.withFreshTables(sourceTables(plan), action);
    }

    private List<String> sourceTables(FormPlan plan) {
        try {
            return inventory.find(plan.storage().source())
                    .map(source -> source.relations().values().stream().map(HistorySource.Relation::table).toList())
                    .orElse(List.of());
        } catch (StoreRefusal _) {
            return List.of();
        }
    }

    /** An original relation does not tell how a row was saved, so without a column for it a finished record could be edited again. */
    private static void verifyReadOnly(FormPlan plan) throws StorageMismatch {
        if (plan.behaviour().lifecycle().readOnlyAfterSave() || plan.storage().record().readOnlyColumn() != null) return;
        for (var submission : plan.behaviour().submissions().values()) {
            if (submission.readOnlyAfter()) throw new StorageMismatch(Reason.COLUMN_MISSING, "No column tells that a record is read-only after " + submission.name());
        }
    }

    /** A new revision would look complete although the answers in the missing relation are not in it. */
    static void verifyComplete(MappedLayout layout) throws StorageMismatch {
        if (!layout.lost().isEmpty()) throw new StorageMismatch(Reason.RELATION_MISSING, "The granted relation for " + String.join(", ", layout.lost()) + " does not exist");
    }

    @Override
    public Set<String> unavailable(FormPlan plan) {
        return persistence.read(() -> readable(plan).unavailable());
    }

    @Override
    public void verifyReadable(FormPlan plan) throws StorageMismatch {
        layout(plan);
    }

    /** The mapping against the live schema. A mismatch is checked once more with fresh descriptions of the relations. */
    MappedLayout layout(FormPlan plan) throws StorageMismatch {
        try {
            HistorySource source = inventory.find(plan.storage().source())
                    .orElseThrow(() -> new StorageMismatch(Reason.NOT_GRANTED, "The site has no source " + plan.storage().source()));
            var names = source.relations().values().stream().map(HistorySource.Relation::table).toList();
            return tables.withFreshTables(names, () -> MappedLayout.resolve(plan, source, tables));
        } catch (StoreRefusal database) {
            throw new StorageMismatch(Reason.UNAVAILABLE, database.getMessage());
        }
    }

    private MappedLayout readable(FormPlan plan) {
        try {
            return layout(plan);
        } catch (StorageMismatch mismatch) {
            throw StoreRefusal.unavailable(mismatch);
        }
    }

    @Override
    public Optional<StoredRecord> latest(FormPlan plan, int demographicNo) {
        return persistence.read(() -> {
            var layout = readable(plan);
            return latestId(layout, demographicNo).flatMap(id -> read(plan, layout, demographicNo, id, false, any -> true));
        });
    }

    @Override
    public Optional<RecordRef> latestRef(FormPlan plan, int demographicNo) {
        return persistence.read(() -> {
            var layout = readable(plan);
            return latestId(layout, demographicNo).map(id -> new RecordRef(layout.source().key(), id));
        });
    }

    /** The record that was edited last. A revision that the engine has continued is never the latest, whatever its clock said. */
    Optional<Integer> latestId(MappedLayout layout, int demographicNo) {
        var table = layout.record().table();
        ledger.chain(table.name(), demographicNo).requireOrder();
        var record = layout.storage().record();
        var granted = layout.source().relations().get("record");
        String name = record.edited() == null ? granted.edited() : record.edited().item() == null ? record.edited().column() : null;
        var edited = name == null ? null : layout.column(name);
        String id = "t." + layout.record().owner().quoted();
        boolean dated = edited != null && (edited.kind() == Kind.DATE || edited.kind() == Kind.DATETIME);
        var match = layout.record().match();
        var values = new ArrayList<Object>(List.of(demographicNo));
        match.forEach((column, value) -> values.addAll(column.isValues(value)));
        values.add(table.name());
        values.add(demographicNo);
        values.add(layout.source().key());
        values.add(demographicNo);
        return persistence.optionalScalar("SELECT " + id + " FROM " + table.quoted() + " t WHERE t." + layout.record().patient().quoted() + " = ?"
                + String.join("", match.keySet().stream().map(column -> " AND " + column.is()).toList())
                + " AND NOT EXISTS (SELECT 1 FROM native_form_ledger l WHERE l.native_table = ? AND l.demographic_no = ? AND l.source_id = " + id + ")"
                + " AND NOT EXISTS (SELECT 1 FROM native_form_instance i WHERE i.source_key = ? AND i.source_record_id = " + id + " AND i.demographic_no = ?)"
                + " ORDER BY " + (dated ? "t." + edited.quoted() + " DESC, " : "") + id + " DESC LIMIT 1", values, Number.class).map(Number::intValue);
    }

    @Override
    public Optional<StoredRecord> read(FormPlan plan, int demographicNo, RecordRef ref) {
        return persistence.read(() -> read(plan, readable(plan), demographicNo, ref, false));
    }

    @Override
    public Optional<StoredRecord> lock(FormPlan plan, int demographicNo, RecordRef ref) {
        return persistence.write(() -> read(plan, readable(plan), demographicNo, ref, true));
    }

    private Optional<StoredRecord> read(FormPlan plan, MappedLayout layout, int demographicNo, RecordRef ref, boolean lock) {
        return ref.source().equals(layout.source().key()) ? read(plan, layout, demographicNo, ref.id(), lock, id -> newestId(plan, layout, demographicNo, id) == id) : Optional.empty();
    }

    Optional<StoredRecord> read(FormPlan plan, MappedLayout layout, int demographicNo, int id, boolean lock, IntPredicate isLatest) {
        return loader.load(layout, demographicNo, id, lock)
                .map(rows -> loader.record(plan, layout, rows, demographicNo, id, isLatest.test(id)));
    }

    @Override
    public RecordRef newest(FormPlan plan, int demographicNo, RecordRef ref) {
        return persistence.read(() -> new RecordRef(ref.source(), newestId(plan, readable(plan), demographicNo, ref.id())));
    }

    @Override
    public Map<RecordRef, Excerpt> excerpts(FormPlan plan, int demographicNo, List<RecordRef> refs, Set<String> linkIds) {
        return persistence.read(() -> {
            var layout = readable(plan);
            boolean inRecord = linkIds.stream().allMatch(linkId -> layout.answers().containsKey(linkId) || layout.unavailable().contains(linkId));
            // An answer in a child relation needs the rules of a complete record.
            return inRecord ? loader.excerpts(layout, demographicNo, Set.copyOf(refs), linkIds) : FormBackend.super.excerpts(plan, demographicNo, refs, linkIds);
        });
    }

    private int newestId(FormPlan plan, MappedLayout layout, int demographicNo, int id) {
        if (plan.registration().longitudinal()) return latestId(layout, demographicNo).orElse(id);
        return ledger.chain(layout.record().table().name(), demographicNo).newest(id);
    }

    @Override
    public Set<String> withheld(FormPlan plan, Map<String, String> values) {
        return persistence.read(() -> readable(plan).withheld(values));
    }

    @Override
    public StoredRecord append(FormPlan plan, Revision revision) {
        return persistence.write(() -> {
            WriterBindings.checkWriter(persistence, plan);
            var layout = current(plan);
            try {
                verifyLayout(plan, layout);
            } catch (StorageMismatch mismatch) {
                throw StoreRefusal.unavailable(mismatch);
            }
            releases.register(plan, revision.providerNo());
            var stored = persister.append(plan, layout, revision, revision.base() == null ? null : base(plan, layout, revision));
            var submission = plan.behaviour().submissions().get(revision.submission());
            if (submission != null && submission.readOnlyAfter() && !stored.readOnly()) {
                throw new StoreRefusal(Code.UNAVAILABLE, "The stored record is not read-only after " + submission.name());
            }
            // The caller writes the ledger row in this transaction. The record is the one that a later read gives.
            var chain = revision.base() == null ? null : ledger.chain(layout.record().table().name(), revision.demographicNo());
            var beginning = chain == null ? new Beginning(plan.manifest(), plan.release()) : chain.beginning(revision.base().ref().id());
            String origin = chain == null ? RecordChain.OWN : chain.origin(revision.base().ref().id());
            return new StoredRecord(stored.ref(), stored.demographicNo(), stored.author(), stored.created(), stored.edited(), plan.manifest(), origin, stored.answers(), stored.undisplayed(),
                    stored.fingerprint(), stored.latest(), stored.readOnly(), stored.complete(), beginning, stored.page(), stored.unreadable(), RecordChain.OWN, stored.oneDigitTexts());
        });
    }

    /**
     * The mapping for a write, with the columns of this moment: a column that was added while CARLOS runs has to be copied too.
     * Opening a relation in the transaction keeps its definition as it is until the end.
     */
    MappedLayout current(FormPlan plan) {
        for (LiveTable table : readable(plan).tables()) persistence.rows("SELECT 1 FROM " + table.quoted() + " LIMIT 0", List.of());
        tables.refresh(inventory.find(plan.storage().source()).orElseThrow().relations().values().stream().map(HistorySource.Relation::table).toList());
        return readable(plan);
    }

    @Override
    public String supported(FormPlan plan, String linkId, String text) {
        String supported = text;
        for (AnswerColumn column : columns(plan, persistence.read(() -> readable(plan)), linkId).toList()) supported = column.supported(supported);
        return supported;
    }

    @Override
    public List<Difference> unexplained(FormPlan plan, Revision revision, List<Difference> differences) {
        return unexplained(plan, revision, null, differences);
    }

    @Override
    public List<Difference> unexplained(FormPlan plan, Revision revision, StoredRecord saved, List<Difference> differences) {
        return differences.isEmpty() ? differences : unexplained(plan, persistence.read(() -> readable(plan)), revision, saved, differences);
    }

    static List<Difference> unexplained(FormPlan plan, MappedLayout layout, Revision revision, List<Difference> differences) {
        return unexplained(plan, layout, revision, null, differences);
    }

    static List<Difference> unexplained(FormPlan plan, MappedLayout layout, Revision revision, StoredRecord saved, List<Difference> differences) {
        return differences.stream().filter(difference -> !isStamped(layout, revision, saved, difference) && !isSavedPage(layout.storage().record().page(), revision, difference)
                && columns(plan, layout, difference.linkId()).noneMatch(column -> column.makes(difference.sent(), difference.stored(), difference.isNew()))).toList();
    }

    /** The question that shows the page of the last save has the code of this one now. Without a code a copy keeps what it had, and a new row has the default of its column. */
    private static boolean isSavedPage(Storage.SavedPage page, Revision revision, Difference difference) {
        if (page == null || !difference.linkId().equals(page.item())) return false;
        String code = revision.page() == null ? null : page.codes().get(revision.page());
        Answer stored = difference.stored();
        if (code != null) return stored != null && code.equals(stored.text());
        return revision.base() == null || Objects.equals(stored, revision.base().answers().values().get(page.item()));
    }

    /**
     * The dates that a save gives to a new record, and to an edited one when the package lets every revision have them. A date of
     * creation that the clinician has emptied stays empty.
     */
    private static boolean isStamped(MappedLayout layout, Revision revision, StoredRecord saved, Difference difference) {
        if (difference.stored() == null) return false;
        var record = layout.storage().record();
        LocalDateTime recorded = revision.recorded();
        LocalDate today = recorded.toLocalDate();
        LocalDateTime edited = saved != null && saved.edited() != null ? saved.edited() : recorded;
        LocalDate editedDay = edited.toLocalDate();
        int editedWindow = saved != null && saved.edited() != null ? 0 : LATER_SECONDS;
        if (revision.base() != null) {
            if (MappedRowPersister.isEdited(revision.base().answers().values().get(difference.linkId()), difference.sent())) return false;
            return record.created() != null && record.created().perRevision() && isMoment(record.created(), difference, recorded, today, 0)
                    || record.edited() != null && record.edited().perRevision() && isMoment(record.edited(), difference, edited, editedDay, editedWindow);
        }
        if (difference.sent() != null && difference.sent().state() == Answer.State.VALUE) return false;
        boolean opened = revision.openedOn() != null && record.created() != null && MappedRowPersister.hasDayOnly(layout, record.created());
        return difference.sent() == null && isMoment(record.created(), difference, recorded, opened ? revision.openedOn() : today, 0)
                || isMoment(record.edited(), difference, edited, editedDay, editedWindow);
    }

    private static boolean isMoment(Storage.Moment moment, Difference difference, LocalDateTime recorded, LocalDate day, int laterSeconds) {
        LocalDateTime stored = AnswerText.moment(difference.stored().text());
        if (moment == null || stored == null || !difference.linkId().equals(moment.item())) return false;
        LocalDateTime first = recorded.truncatedTo(ChronoUnit.SECONDS);
        LocalDateTime last = first.plusSeconds(laterSeconds);
        boolean isDay = difference.stored().text().length() == 10 || "date".equals(moment.codec()) && stored.toLocalTime().equals(LocalTime.MIDNIGHT);
        if (!isDay) return !stored.isBefore(first) && !stored.isAfter(last);
        return stored.toLocalDate().equals(day) || laterSeconds > 0 && stored.toLocalDate().equals(last.toLocalDate());
    }

    private static Stream<AnswerColumn> columns(FormPlan plan, MappedLayout layout, String linkId) {
        String group = plan.questions().get(linkId).group();
        if (group != null) return layout.groups().containsKey(group) ? Stream.ofNullable(layout.groups().get(group).columns().get(linkId)) : Stream.empty();
        return layout.cells().containsKey(linkId) ? layout.cells().get(linkId).columns().values().stream() : Stream.ofNullable(layout.answers().get(linkId));
    }

    /** The base rows as they are now, under a lock. */
    Rows base(FormPlan plan, MappedLayout layout, Revision revision) {
        StoredRecord base = revision.base();
        if (base.demographicNo() != revision.demographicNo() || !base.ref().source().equals(layout.source().key())) throw new IllegalArgumentException("The base record is of another patient or source");
        Rows rows = loader.load(layout, revision.demographicNo(), base.ref().id(), true).orElseThrow(() -> new StoreRefusal(Code.ALTERED, "The base record no longer exists"));
        StoredRecord now = loader.record(plan, layout, rows, revision.demographicNo(), base.ref().id(), true);
        if (!now.fingerprint().equals(base.fingerprint())) throw new StoreRefusal(Code.ALTERED, "The base record has changed");
        if (now.readOnly()) throw new StoreRefusal(Code.READ_ONLY, "The base record is read-only");
        return rows;
    }
}

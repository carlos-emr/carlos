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

import io.github.carlos_emr.carlos.form.engine.store.HistorySource.Relation;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource.Write;
import io.github.carlos_emr.carlos.form.engine.store.LiveTable.Column;
import io.github.carlos_emr.carlos.form.engine.store.MappedLayout.Scope;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch.Reason;
import jakarta.persistence.Tuple;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Lists records from the engine tables, the ledger and the relations of the inventory. */
@Repository
class RecordDirectoryDao implements RecordDirectory {
    private static final Comparator<RecordSummary> NEWEST_FIRST = Comparator.comparing(RecordSummary::edited, Comparator.nullsFirst(Comparator.<LocalDateTime>naturalOrder()))
            .thenComparing(record -> record.ref().id()).reversed();
    private final FormPersistence persistence;
    private final LiveTableLoader tables;
    private final SourceInventory inventory;
    private final RevisionDao revisions;
    private final ReleaseDao releases;
    private final FormLedgerDao ledger;
    /** Original tables protected by a saved record, in lower case. No record is ever taken away, so the answer stays the same. */
    private final Set<String> written = ConcurrentHashMap.newKeySet();

    RecordDirectoryDao(FormPersistence persistence, LiveTableLoader tables, SourceInventory inventory, RevisionDao revisions, ReleaseDao releases, FormLedgerDao ledger) {
        this.persistence = persistence;
        this.tables = tables;
        this.inventory = inventory;
        this.revisions = revisions;
        this.releases = releases;
        this.ledger = ledger;
    }

    /** A source whose relation and columns exist. The date and author columns are null when the relation has none. */
    private record Listable(HistorySource source, Scope scope, Column created, Column edited, Column author) {
        String table() {
            return scope.table().name();
        }

        String select(int position) {
            return "SELECT " + position + " AS position, " + scope.owner().quoted() + " AS id, " + text(created) + " AS created, " + text(edited) + " AS edited, " + text(author)
                    + " AS author FROM " + scope.table().quoted() + where();
        }

        String where() {
            return " WHERE " + scope.patient().quoted() + " = ?" + String.join("", scope.match().keySet().stream().map(column -> " AND " + column.is()).toList());
        }

        List<Object> values(int demographicNo) {
            var values = new ArrayList<Object>(List.of(demographicNo));
            scope.match().forEach((column, value) -> values.addAll(column.isValues(value)));
            return values;
        }

        private static String text(Column column) {
            return column == null ? "CAST(NULL AS CHAR)" : "CONVERT(CAST(" + column.quoted() + " AS CHAR) USING utf8mb4) COLLATE utf8mb4_bin";
        }
    }

    private record Listed(int position, int id, String created, String edited, String author) { }

    @Override
    public List<HistorySource> sources() {
        return inventory.all();
    }

    @Override
    public Optional<HistorySource> source(String key) {
        return inventory.find(key);
    }

    @Override
    public Set<String> siteSources() {
        return inventory.siteKeys();
    }

    @Override
    public boolean confirmedAbsent(HistorySource source) {
        try {
            return tables.confirmedAbsent(source.relations().get("record").table());
        } catch (StoreRefusal unavailable) {
            return false;
        }
    }

    @Override
    public List<RecordSummary> engineRecords(int demographicNo) {
        return persistence.read(() -> revisions.list(demographicNo, List.of()).stream().map(RevisionDao.Listed::summary).toList());
    }

    @Override
    public Optional<RecordSummary> engineRecord(int demographicNo, RecordRef ref) {
        return persistence.read(() -> revisions.findSummary(demographicNo, ref));
    }

    @Override
    public List<RecordSummary> sourceRecords(HistorySource source, int demographicNo) throws StorageMismatch {
        try {
            SourceRecords found = records(List.of(listable(source)), demographicNo).get(source.key());
            if (found.failure() != null) throw found.failure();
            return found.records();
        } catch (StoreRefusal database) {
            tables.forget();
            throw new StorageMismatch(Reason.UNAVAILABLE, database.getMessage());
        }
    }

    @Override
    public boolean isWrittenByEngine(String table) {
        record Known(String table, boolean frozen, boolean shared) { }
        String remembered = table.toLowerCase(Locale.ROOT);
        if (written.contains(remembered)) return true;
        return persistence.read(() -> {
            // A generic binding names the original sources before the first save. Only a shared revision
            // closes their original pages. It may have been saved by a later release of the same form.
            // Original writers hold the shared source lock until commit. Use a current read in the
            // subquery too: a repeatable-read transaction may have started before the first shared save.
            String lock = TransactionSynchronizationManager.isActualTransactionActive()
                    && !TransactionSynchronizationManager.isCurrentTransactionReadOnly() ? " LOCK IN SHARE MODE" : "";
            var known = persistence.rows("""
                    SELECT JSON_VALUE(s.relations, '$.record.table'), s.write_mode = 'frozen',
                           EXISTS (SELECT 1 FROM native_form_binding b
                                   STRAIGHT_JOIN native_form_release r ON r.form_key = b.form_key
                                   STRAIGHT_JOIN native_form_revision v ON v.release_id = r.release_id
                                   WHERE b.backend = 'GENERIC' AND v.source_key IS NULL
                                     AND JSON_CONTAINS(JSON_KEYS(b.evidence, '$.sources'), JSON_QUOTE(s.source_key))%s)
                      FROM native_form_source s
                     WHERE LOWER(JSON_VALUE(s.relations, '$.record.table')) = LOWER(?)%s
                    """.formatted(lock, lock), List.of(table)).stream().map(row -> new Known(row.get(0, String.class),
                            row.get(1, Number.class).intValue() != 0, row.get(2, Number.class).intValue() != 0)).toList();
            if (known.stream().anyMatch(Known::frozen)) return true;
            // The ledger has the exact name, and is asked through its index: a few rows for each release. One name at a time, because the index is not used for two.
            var names = new HashSet<>(Set.of(table));
            known.forEach(source -> names.add(source.table()));
            // The structured forms of earlier CARLOS releases write the same kind of row. Only this engine registers its release with every save.
            // A no is never remembered, also not for a moment: another server can save the first record at any time.
            boolean found = known.stream().anyMatch(Known::shared) || names.stream().anyMatch(name -> !persistence.rows("""
                    SELECT 1 FROM native_form_release r STRAIGHT_JOIN native_form_ledger l ON l.manifest_sha256 = r.manifest_sha256
                                    WHERE l.native_table = ? AND l.origin = 'MOUNTED' LIMIT 1""", List.of(name)).isEmpty());
            if (found) rememberWritten(remembered);
            return found;
        });
    }

    private void rememberWritten(String remembered) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            written.add(remembered);
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    written.add(remembered);
                }
            });
        }
    }

    @Override
    public void forgetWritten() {
        written.clear();
    }

    @Override
    public Map<String, SourceRecords> chartRecords(Collection<HistorySource> sources, int demographicNo) {
        var found = new LinkedHashMap<String, SourceRecords>();
        var listable = new ArrayList<Listable>();
        try {
            tables.load(sources.stream().map(source -> source.relations().get("record").table()).toList());
            for (HistorySource source : sources) {
                try {
                    listable.add(listable(source));
                } catch (StorageMismatch mismatch) {
                    found.put(source.key(), new SourceRecords(List.of(), mismatch));
                }
            }
            if (!listable.isEmpty()) found.putAll(records(listable, demographicNo));
            return found;
        } catch (StoreRefusal oneOfThem) {
            // A damaged relation fails the whole statement. The others must still be shown.
            tables.forget();
            return RecordDirectory.super.chartRecords(sources, demographicNo);
        }
    }

    private Listable listable(HistorySource source) throws StorageMismatch {
        return tables.withFreshTables(List.of(source.relations().get("record").table()), () -> resolveListable(source));
    }

    private Listable resolveListable(HistorySource source) throws StorageMismatch {
        Relation relation = source.relations().get("record");
        LiveTable table = tables.find(relation.table()).orElseThrow(() -> new StorageMismatch(Reason.RELATION_MISSING, "Relation " + relation.table() + " does not exist"));
        var exact = new Relation(relation.table(), spelled(table, relation.id()), spelled(table, relation.patient()), null, null, null, null, relation.match());
        return new Listable(source, MappedLayout.scope(table, exact), named(table, relation.created()), named(table, relation.edited()), named(table, relation.author()));
    }

    /** Relations that no inventory describes yet can come with another case in their column names. */
    private static String spelled(LiveTable table, String name) {
        if (name == null || table.columns().containsKey(name)) return name;
        return table.columns().keySet().stream().filter(name::equalsIgnoreCase).findFirst().orElse(name);
    }

    private static Column named(LiveTable table, String name) throws StorageMismatch {
        if (name == null) return null;
        Column column = table.columns().get(spelled(table, name));
        if (column == null) throw new StorageMismatch(Reason.COLUMN_MISSING, "Relation " + table.name() + " has no column " + name);
        return column;
    }

    private Map<String, SourceRecords> records(List<Listable> sources, int demographicNo) {
        return persistence.read(() -> {
            var selects = new ArrayList<String>();
            var values = new ArrayList<Object>();
            for (Listable source : sources) {
                selects.add(source.select(selects.size()));
                values.addAll(source.values(demographicNo));
            }
            var rows = new LinkedHashMap<Integer, List<Listed>>();
            persistence.rows(String.join(" UNION ALL ", selects), values).stream()
                    .map(row -> new Listed(row.get(0, Number.class).intValue(), row.get(1, Number.class).intValue(),
                            row.get(2, String.class), row.get(3, String.class), row.get(4, String.class)))
                    .forEach(row -> rows.computeIfAbsent(row.position(), unused -> new ArrayList<>()).add(row));
            var pins = ledger.pins(sources.stream().map(Listable::table).distinct().toList(), demographicNo);
            var frozen = sources.stream().map(Listable::source).filter(source -> source.write() == Write.FROZEN).map(HistorySource::key).toList();
            var continued = frozen.isEmpty() ? List.<RevisionDao.Listed>of() : revisions.list(demographicNo, frozen);
            var found = new LinkedHashMap<String, SourceRecords>();
            for (int i = 0; i < sources.size(); i++) {
                Listable source = sources.get(i);
                String key = source.source().key();
                found.put(key, records(source.source(), rows.getOrDefault(i, List.of()), pins.getOrDefault(source.table(), List.of()),
                        continued.stream().filter(revision -> revision.summary().ref().source().equals(key)).toList()));
            }
            return found;
        });
    }

    private static SourceRecords records(HistorySource source, List<Listed> rows, List<FormLedgerDao.Pin> pins, List<RevisionDao.Listed> continued) {
        if (source.write() == Write.FROZEN && rows.stream().anyMatch(row -> row.id() >= source.firstNewId())) {
            return new SourceRecords(List.of(), new StorageMismatch(Reason.UNAVAILABLE, "Source " + source.key() + " has rows above its frozen mark"));
        }
        var pinned = new LinkedHashMap<Integer, FormLedgerDao.Pin>();
        Set<Integer> superseded = new HashSet<>();
        pins.forEach(pin -> {
            pinned.put(pin.record(), pin);
            superseded.add(pin.base());
        });
        continued.forEach(revision -> {
            superseded.add(revision.origin());
            if (!revision.newest()) superseded.add(revision.summary().ref().id());
        });
        var chain = new RecordChain(source.relations().get("record").table(), pins.stream().map(pin -> new RecordChain.Link(pin.record(), pin.base(), pin.origin(), null)).toList());
        var records = new ArrayList<RecordSummary>();
        for (Listed row : rows) {
            var pin = Optional.ofNullable(pinned.get(row.id()));
            records.add(new RecordSummary(new RecordRef(source.key(), row.id()), pin.map(FormLedgerDao.Pin::formKey).orElse(null), AnswerText.moment(row.created()), AnswerText.moment(row.edited()),
                    row.author(), pin.map(FormLedgerDao.Pin::manifest).orElse(null), origin(chain, row.id()), null, false));
        }
        continued.forEach(revision -> records.add(revision.origin() == 0 ? revision.summary() : revision.summary().from(origin(chain, revision.origin()))));
        // A frozen source takes no more rows, so the records of this engine are newer than all of them, whatever date an old row has.
        records.sort(Comparator.comparing((RecordSummary record) -> source.write() != Write.FROZEN || record.ref().id() < source.firstNewId()).thenComparing(NEWEST_FIRST));
        // A damaged ledger row cannot say what is newest. The records stay in the list, but none of them is called the latest.
        var damaged = pins.stream().filter(pin -> pin.base() >= pin.record()).map(FormLedgerDao.Pin::record).collect(Collectors.toSet());
        superseded.addAll(damaged);
        var newest = records.stream().map(record -> record.ref().id()).filter(id -> !superseded.contains(id)).toList();
        boolean latestUnclear = source.countsRevisions() && !damaged.isEmpty();
        // Where every row is a record of its own, each of them is its own newest revision.
        Set<Integer> latest = source.countsRevisions() ? Set.copyOf(newest.stream().limit(damaged.isEmpty() ? 1 : 0).toList()) : Set.copyOf(newest);
        return new SourceRecords(records.stream().map(record -> new RecordSummary(record.ref(), record.formKey(), record.created(), record.edited(), record.author(), record.manifest(),
                record.origin(), record.complete(), latest.contains(record.ref().id()))).toList(), null, latestUnclear);
    }

    /** The list must also show records whose ledger rows are damaged. */
    private static String origin(RecordChain chain, int record) {
        try {
            return chain.origin(record);
        } catch (StoreRefusal unclear) {
            return RecordChain.UNKNOWN;
        }
    }

    @Override
    public Optional<String> releaseLabel(String formKey) {
        return persistence.read(() -> releases.label(formKey));
    }

    @Override
    public Optional<HistorySource.Access> releaseAccess(String formKey) {
        return persistence.read(() -> releases.access(formKey)).map(SourceInventory::access);
    }

    @Override
    public Optional<HistorySource.Access> releaseAccess(String formKey, String manifest) {
        return persistence.read(() -> {
            Optional<String> byManifest = manifest == null ? Optional.empty() : releases.accessByManifest(manifest);
            return byManifest.or(() -> formKey == null ? Optional.empty() : releases.access(formKey));
        }).map(SourceInventory::access);
    }

    @Override
    public Map<String, String> columns(HistorySource source, int id, int demographicNo, List<String> names) throws StorageMismatch {
        try {
            var scope = listable(source).scope();
            var columns = new ArrayList<Column>();
            for (String name : names) columns.add(named(scope.table(), name));
            return persistence.read(() -> persistence.textRows(scope.recordColumns(columns, id, demographicNo, List.of(), false)).stream().map(row -> {
                        var values = new LinkedHashMap<String, String>();
                        for (int i = 0; i < names.size(); i++) {
                            String value = columns.get(i).exact(row.get(i, String.class));
                            if (value != null) values.put(names.get(i), value);
                        }
                        return (Map<String, String>) values;
                    }).reduce((first, duplicate) -> { throw new StoreRefusal(StoreRefusal.Code.ALTERED, "Duplicate source row"); })).orElseThrow(() -> new StorageMismatch(Reason.UNAVAILABLE, "Source " + source.key() + " does not have this row"));
        } catch (StoreRefusal database) {
            tables.forget();
            throw new StorageMismatch(Reason.UNAVAILABLE, database.getMessage());
        }
    }

    @Override
    public Usage usage(HistorySource source) throws StorageMismatch {
        try {
            var listable = listable(source);
            var match = listable.scope().match();
            var values = new ArrayList<Object>();
            match.forEach((column, value) -> values.addAll(column.isValues(value)));
            values.add(source.key());
            String edited = Listable.text(listable.edited());
            return persistence.read(() -> persistence.rows("SELECT SUM(records), MAX(saved) FROM (SELECT COUNT(*) AS records, MAX(" + edited + ") AS saved FROM " + listable.scope().table().quoted()
                    + (match.isEmpty() ? "" : " WHERE " + String.join(" AND ", match.keySet().stream().map(Column::is).toList()))
                    + " UNION ALL SELECT COUNT(*), CONVERT(CAST(MAX(recorded_at) AS CHAR) USING utf8mb4) COLLATE utf8mb4_bin FROM native_form_revision WHERE source_key = ?) parts", values)
                    .stream().map(row -> new Usage(row.get(0, Number.class).longValue(), AnswerText.moment(row.get(1, String.class)))).toList().getFirst());
        } catch (StoreRefusal database) {
            tables.forget();
            throw new StorageMismatch(Reason.UNAVAILABLE, database.getMessage());
        }
    }

    @Override
    public Map<String, Usage> releaseUsage() {
        return ledgerUsage(true);
    }

    @Override
    public Map<String, Usage> earlierUsage() {
        return ledgerUsage(false);
    }

    /** @param registered whether to count the releases that this engine has saved with, or all others that the ledger names */
    private Map<String, Usage> ledgerUsage(boolean registered) {
        var usage = new LinkedHashMap<String, Usage>();
        persistence.read(() -> persistence.rows("""
                SELECT LOWER(HEX(l.manifest_sha256)), COUNT(*), CAST(MAX(l.created_at) AS CHAR)
                  FROM native_form_ledger l LEFT JOIN native_form_release r ON r.manifest_sha256 = l.manifest_sha256
                 GROUP BY l.manifest_sha256 HAVING (COUNT(r.release_id) > 0) = ?""", List.of(registered))
                .stream().map(row -> Map.entry(row.get(0, String.class), new Usage(row.get(1, Number.class).longValue(), AnswerText.moment(row.get(2, String.class))))).toList())
                .forEach(release -> usage.put(release.getKey(), release.getValue()));
        return usage;
    }

    @Override
    public Map<String, SavedRelease> savedReleases() {
        return persistence.read(releases::all);
    }

    @Override
    public Map<String, Long> deliveries() {
        var states = new LinkedHashMap<String, Long>();
        persistence.read(() -> persistence.em.createQuery("""
                select d.deliveryState, count(d) from NativeFormDelivery d where d.deliveryState <> 'ACKNOWLEDGED'
                group by d.deliveryState order by d.deliveryState
                """, Tuple.class).getResultList()).forEach(row -> states.put(row.get(0, String.class), row.get(1, Long.class)));
        return states;
    }
}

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
package io.github.carlos_emr.carlos.form.engine.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.plan.Question.Type;
import io.github.carlos_emr.carlos.form.engine.plan.Storage;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Backend;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Codec;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource.Access;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource.Listing;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource.Relation;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource.Write;
import io.github.carlos_emr.carlos.form.engine.store.LiveTable.Column;
import io.github.carlos_emr.carlos.form.engine.store.StorageMismatch.Reason;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Tag("unit")
@DisplayName("Table cache recovery after DDL repairs")
class MappedStoreCacheRecoveryUnitTest {
    private static final String TABLE = "formFakeRecover";
    private static final String SOURCE_KEY = "fakeRecover";

    private StoreJdbc jdbc;
    private SourceInventory inventory;
    private InMemoryTableLoader tables;
    private MappedStore mapped;
    private GenericStore generic;
    private ContinuedStore continued;
    private RecordDirectoryDao directory;
    private HistorySource source;
    private FormPlan plan;

    private static final class InMemoryTableLoader extends LiveTableLoader {
        final Map<String, LiveTable> live = new ConcurrentHashMap<>();
        final Map<String, LiveTable> cached = new ConcurrentHashMap<>();
        final AtomicInteger forgets = new AtomicInteger();

        InMemoryTableLoader(StoreJdbc jdbc) {
            super(jdbc);
        }

        @Override
        void forget() {
            forgets.incrementAndGet();
            cached.clear();
        }

        @Override
        void forget(Collection<String> names) {
            if (names == null || names.isEmpty()) return;
            forgets.incrementAndGet();
            names.forEach(cached::remove);
        }

        @Override
        Optional<LiveTable> find(String name) {
            LiveTable found = cached.get(name);
            if (found != null) return Optional.of(found);
            LiveTable fresh = live.get(name);
            if (fresh != null) cached.put(name, fresh);
            return Optional.ofNullable(fresh);
        }

        @Override
        void load(Collection<String> names) {
            for (String name : names) {
                if (!cached.containsKey(name)) {
                    LiveTable fresh = live.get(name);
                    if (fresh != null) cached.put(name, fresh);
                }
            }
        }

        @Override
        void refresh(Collection<String> names) {
            names.forEach(cached::remove);
            load(names);
        }
    }

    private static Column intCol(String name, boolean automatic, boolean nullable, String defaultValue) {
        return new Column(name, "int", false, nullable, defaultValue, automatic, false, null, 0, 0, 10, 0);
    }

    private static Column textCol(String name, boolean nullable, String defaultValue) {
        return new Column(name, "varchar", false, nullable, defaultValue, false, false, "utf8mb4", 50, 200, 0, -1);
    }

    private static Column dateCol(String name) {
        return new Column(name, "date", false, true, null, false, false, null, 0, 0, 0, -1);
    }

    private static Column timestampCol(String name) {
        return new Column(name, "timestamp", false, false, "current_timestamp()", false, false, null, 0, 0, 0, -1);
    }

    private static LiveTable table(String name, boolean transactional, boolean includeNote, boolean includeDemographic) {
        var columns = new LinkedHashMap<String, Column>();
        columns.put("ID", intCol("ID", true, false, null));
        if (includeDemographic) columns.put("demographic_no", intCol("demographic_no", false, false, "0"));
        columns.put("provider_no", textCol("provider_no", true, null));
        columns.put("formCreated", dateCol("formCreated"));
        columns.put("formEdited", timestampCol("formEdited"));
        if (includeNote) columns.put("note", textCol("note", true, null));
        return new LiveTable(name, transactional, columns);
    }

    @BeforeEach
    void setUp() {
        jdbc = mock(StoreJdbc.class);
        inventory = mock(SourceInventory.class);
        tables = new InMemoryTableLoader(jdbc);
        mapped = new MappedStore(jdbc, tables, inventory, mock(MappedRowLoader.class), mock(MappedRowPersister.class),
                mock(FormLedgerDao.class), mock(ReleaseDao.class));
        generic = new GenericStore(jdbc, tables, inventory, mock(RevisionDao.class), mock(ReleaseDao.class), mock(FormLedgerDao.class));
        continued = new ContinuedStore(jdbc, inventory, mapped, generic, mock(RevisionDao.class), mock(FormLedgerDao.class));
        directory = new RecordDirectoryDao(jdbc, tables, inventory, mock(RevisionDao.class), mock(ReleaseDao.class), mock(FormLedgerDao.class));

        source = new HistorySource(SOURCE_KEY, "FAKE recover", Set.of(SOURCE_KEY), "legacy",
                Map.of("record", new Relation(TABLE, "ID", "demographic_no", null, "formCreated", "formEdited", "provider_no", Map.of())),
                false, new Access(List.of(), Set.of(), false), Listing.LISTED, Write.APPEND, 0);
        when(inventory.find(SOURCE_KEY)).thenReturn(Optional.of(source));

        Question note = FakePlans.question("note", Type.STRING);
        Storage.RecordColumns record = FakePlans.wideRecord(new Storage.Moment("formCreated", "date", false, false, null), null);
        Storage storage = new Storage(Backend.MAPPED, SOURCE_KEY, record, Map.of(),
                Map.of("note", FakePlans.field("note", Codec.TEXT, "null", "null")), Map.of(), List.of(), false);
        plan = FakePlans.with(SamplePackage.plan("shape-map"), "ab".repeat(32), List.of(note), storage);
    }

    @Test
    void shouldRecoverMappedVerify_afterTableEngineRepairedWithoutManualForget() throws Exception {
        tables.live.put(TABLE, table(TABLE, false, true, true));

        // Read-only opening caches the non-transactional table snapshot.
        mapped.verifyReadable(plan);
        assertThat(tables.cached).containsKey(TABLE);

        assertThatThrownBy(() -> mapped.verify(plan))
                .isInstanceOfSatisfying(StorageMismatch.class, mismatch -> assertThat(mismatch.reason()).isEqualTo(Reason.ENGINE));
        assertThat(tables.cached).as("failed verify clears stale cache").isEmpty();

        // Another read-only opening caches the MyISAM snapshot again before the DBA alters the engine.
        mapped.verifyReadable(plan);
        assertThat(tables.cached.get(TABLE).transactional()).isFalse();

        // Simulate ALTER TABLE ... ENGINE=InnoDB without restarting Tomcat or calling tables.forget().
        tables.live.put(TABLE, table(TABLE, true, true, true));

        mapped.verify(plan);
        assertThat(tables.cached.get(TABLE).transactional()).isTrue();
    }

    @Test
    void shouldRecoverMappedVerify_afterMissingColumnOrDefaultRepairedWithoutManualForget() throws Exception {
        // Missing mapped column fails layout() and clears stale cache so adding the column recovers immediately.
        tables.live.put(TABLE, table(TABLE, true, false, true));
        assertThatThrownBy(() -> mapped.verifyReadable(plan))
                .isInstanceOfSatisfying(StorageMismatch.class, mismatch -> assertThat(mismatch.reason()).isEqualTo(Reason.COLUMN_MISSING));
        assertThat(tables.cached).isEmpty();
        tables.live.put(TABLE, table(TABLE, true, true, true));
        mapped.verify(plan);
        assertThat(tables.cached.get(TABLE).columns()).containsKey("note");

        // An unmapped NOT NULL date column without default passes verifyReadable() (caching it) and fails verifyDefaults().
        var brokenCols = new LinkedHashMap<>(table(TABLE, true, true, true).columns());
        brokenCols.put("x_required_day", new Column("x_required_day", "date", false, false, null, false, false, null, 0, 0, 0, -1));
        tables.live.put(TABLE, new LiveTable(TABLE, true, brokenCols));
        tables.forget();
        mapped.verifyReadable(plan);
        assertThatThrownBy(() -> mapped.verify(plan))
                .isInstanceOfSatisfying(StorageMismatch.class, mismatch -> assertThat(mismatch.reason()).isEqualTo(Reason.COLUMN_TYPE));

        // Read-only caches the broken schema again before DDL makes x_required_day nullable.
        mapped.verifyReadable(plan);
        var fixedCols = new LinkedHashMap<>(brokenCols);
        fixedCols.put("x_required_day", dateCol("x_required_day"));
        tables.live.put(TABLE, new LiveTable(TABLE, true, fixedCols));

        mapped.verify(plan);
        assertThat(tables.cached.get(TABLE).columns().get("x_required_day").nullable()).isTrue();
    }

    @Test
    void shouldRecoverGenericVerifyTables_afterEngineRepairedWithoutManualForget() throws Exception {
        for (String name : RevisionDao.TABLES) {
            tables.live.put(name, table(name, !name.equals("native_form_revision"), true, true));
        }
        tables.load(RevisionDao.TABLES);

        assertThatThrownBy(() -> generic.verifyTables())
                .isInstanceOfSatisfying(StorageMismatch.class, mismatch -> assertThat(mismatch.reason()).isEqualTo(Reason.ENGINE));
        assertThat(tables.cached).isEmpty();

        // Cache broken metadata again, then repair without manual forget.
        tables.load(RevisionDao.TABLES);
        tables.live.put("native_form_revision", table("native_form_revision", true, true, true));

        generic.verifyTables();
        assertThat(tables.cached.get("native_form_revision").transactional()).isTrue();
    }

    @Test
    void shouldRecoverRecordDirectory_afterRequiredColumnAddedWithoutManualForget() {
        tables.live.put(TABLE, table(TABLE, true, true, false));
        tables.load(List.of(TABLE));

        var failed = directory.chartRecords(List.of(source), 42);
        assertThat(failed.get(SOURCE_KEY).failure()).isNotNull();
        assertThat(failed.get(SOURCE_KEY).failure().reason()).isEqualTo(Reason.COLUMN_MISSING);
        assertThat(tables.cached).isEmpty();

        // Cache broken metadata again, then add demographic_no without manual forget.
        tables.load(List.of(TABLE));
        tables.live.put(TABLE, table(TABLE, true, true, true));
        when(jdbc.read(any())).thenReturn(Map.of(SOURCE_KEY, new RecordDirectory.SourceRecords(List.of(), null)));

        var recovered = directory.chartRecords(List.of(source), 42);
        assertThat(recovered.get(SOURCE_KEY).failure()).isNull();
        assertThat(tables.cached.get(TABLE).columns()).containsKey("demographic_no");
    }

    @Test
    void shouldRecoverContinuedVerify_afterGenericTableEngineRepairedWithoutManualForget() throws Exception {
        var frozen = new HistorySource(SOURCE_KEY, "FAKE recover", Set.of(SOURCE_KEY), "legacy",
                Map.of("record", new Relation(TABLE, "ID", "demographic_no", null, "formCreated", "formEdited", "provider_no", Map.of())),
                false, new Access(List.of(), Set.of(), false), Listing.LISTED, Write.FROZEN, 100);
        when(inventory.find(SOURCE_KEY)).thenReturn(Optional.of(frozen));
        when(jdbc.read(any())).thenReturn(0);
        Storage.RecordColumns record = FakePlans.wideRecord(new Storage.Moment("formCreated", "date", false, false, null), null);
        Storage storage = new Storage(Backend.CONTINUED, SOURCE_KEY, record, Map.of(),
                Map.of("note", FakePlans.field("note", Codec.TEXT, "null", "null")), Map.of(), List.of(), false);
        FormPlan continuedPlan = FakePlans.with(SamplePackage.plan("shape-map"), "cd".repeat(32), List.of(FakePlans.question("note", Type.STRING)), storage);

        tables.live.put(TABLE, table(TABLE, true, true, true));
        for (String name : RevisionDao.TABLES) {
            tables.live.put(name, table(name, !name.equals("native_form_revision"), true, true));
        }
        tables.load(RevisionDao.TABLES);

        assertThatThrownBy(() -> continued.verify(continuedPlan))
                .isInstanceOfSatisfying(StorageMismatch.class, mismatch -> assertThat(mismatch.reason()).isEqualTo(Reason.ENGINE));

        // Cache broken metadata again, then repair without manual forget.
        tables.load(RevisionDao.TABLES);
        tables.live.put("native_form_revision", table("native_form_revision", true, true, true));

        continued.verify(continuedPlan);
        assertThat(tables.cached.get("native_form_revision").transactional()).isTrue();
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldCacheWrittenTable_onlyAfterCommitAndResetOnForget() {
        var hasEngineRow = new AtomicBoolean(true);
        var ledgerLookups = new AtomicInteger();

        var sourceSpec = mock(JdbcClient.StatementSpec.class);
        var sourceQuery = mock(JdbcClient.MappedQuerySpec.class);
        when(sourceSpec.param(any())).thenReturn(sourceSpec);
        when(sourceSpec.query(any(RowMapper.class))).thenReturn(sourceQuery);
        when(sourceQuery.list()).thenReturn(List.of());

        var ledgerSpec = mock(JdbcClient.StatementSpec.class);
        var ledgerQuery = mock(JdbcClient.MappedQuerySpec.class);
        when(ledgerSpec.param(any())).thenReturn(ledgerSpec);
        when(ledgerSpec.query(Boolean.class)).thenReturn(ledgerQuery);
        when(ledgerQuery.single()).thenAnswer(invocation -> {
            ledgerLookups.incrementAndGet();
            return hasEngineRow.get();
        });

        when(jdbc.read(any())).thenAnswer(invocation -> ((Supplier<?>) invocation.getArgument(0)).get());
        when(jdbc.sql(any(String.class))).thenAnswer(invocation -> {
            String sql = invocation.getArgument(0);
            return sql.contains("native_form_source") ? sourceSpec : ledgerSpec;
        });

        // 1. Rolled-back transaction must NOT poison the written cache.
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertThat(directory.isWrittenByEngine(TABLE)).isTrue();
            assertThat(ledgerLookups.get()).isEqualTo(1);
            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
            }
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
        hasEngineRow.set(false);
        assertThat(directory.isWrittenByEngine(TABLE)).isFalse();
        assertThat(ledgerLookups.get()).isEqualTo(2);

        // 2. Committed transaction populates the cache after commit.
        hasEngineRow.set(true);
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertThat(directory.isWrittenByEngine(TABLE)).isTrue();
            assertThat(ledgerLookups.get()).isEqualTo(3);
            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCommit();
                sync.afterCompletion(TransactionSynchronization.STATUS_COMMITTED);
            }
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
        hasEngineRow.set(false);
        assertThat(directory.isWrittenByEngine(TABLE.toUpperCase(Locale.ROOT))).isTrue();
        assertThat(ledgerLookups.get()).isEqualTo(3);

        // 3. forgetWritten() clears the cache so the next check re-reads the database.
        directory.forgetWritten();
        assertThat(directory.isWrittenByEngine(TABLE)).isFalse();
        assertThat(ledgerLookups.get()).isEqualTo(4);

        // 4. Outside a transaction, a positive finding is cached immediately.
        hasEngineRow.set(true);
        assertThat(directory.isWrittenByEngine(TABLE)).isTrue();
        assertThat(directory.isWrittenByEngine(TABLE)).isTrue();
        assertThat(ledgerLookups.get()).isEqualTo(5);

        // 5. Active transaction without synchronization does not cache prematurely.
        directory.forgetWritten();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertThat(directory.isWrittenByEngine(TABLE)).isTrue();
            assertThat(ledgerLookups.get()).isEqualTo(6);
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
        hasEngineRow.set(false);
        assertThat(directory.isWrittenByEngine(TABLE)).isFalse();
        assertThat(ledgerLookups.get()).isEqualTo(7);

        // 6. Default RecordDirectory.forgetWritten() is a safe no-op.
        RecordDirectory minimal = new RecordDirectory() {
            @Override public List<HistorySource> sources() { return List.of(); }
            @Override public Optional<HistorySource> source(String key) { return Optional.empty(); }
            @Override public List<RecordSummary> engineRecords(int demographicNo) { return List.of(); }
            @Override public List<RecordSummary> sourceRecords(HistorySource s, int demographicNo) { return List.of(); }
            @Override public Optional<String> releaseLabel(String formKey) { return Optional.empty(); }
        };
        minimal.forgetWritten();
    }
}

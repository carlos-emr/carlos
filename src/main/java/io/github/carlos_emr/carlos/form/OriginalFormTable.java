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
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.form.engine.catalog.FormCatalog;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import java.sql.SQLException;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps the writers of the original form pages away from a table that belongs to the forms engine. The engine recognises
 * the revisions of a record by its ledger. A row that an original writer adds beside it would look like another record, or
 * like a newer answer than the last one that the engine saved.
 *
 * <p>The addresses of such a form normally lead to the engine, so that no original writer is reached at all. This check
 * is for the cases in which they do not: an address that the package does not name, a window that was opened before the
 * change, or a server that cannot read its form packages. A table with records of the engine is known from the database
 * alone, without any package.
 */
@Service
public class OriginalFormTable {
    private final RecordDirectory records;
    private final FormCatalog catalog;

    public OriginalFormTable(RecordDirectory records, FormCatalog catalog) {
        this.records = records;
        this.catalog = catalog;
    }

    /**
     * Called before a writer of an original page adds a row. A failure to find out is thrown as well, so nothing is ever
     * saved on a guess.
     *
     * @param table table of the record, in any case
     * @throws StaleFormRevisionException when only the engine may add rows; the callers answer that nothing was saved
     */
    public void requireWritable(String table) {
        if (table == null || table.isBlank()) throw new IllegalStateException("The table of a form record is not known");
        // The catalog may activate packages in a separate transaction on first use. Let it finish
        // before taking the source lock that guards the original insert.
        if (isTakenOver(table) || records.isWrittenByEngine(table)) throw new StaleFormRevisionException();
    }

    @FunctionalInterface
    public interface Write<E extends Exception> {
        void run() throws E;
    }

    /** Keep the source lock through the insert for legacy callers that have no surrounding transaction. */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = Exception.class)
    public <E extends Exception> void requireWritable(String table, Write<E> insert) throws E {
        requireWritable(table);
        insert.run();
    }

    @FunctionalInterface
    public interface JdbcWrite {
        int run(OriginalFormTable originals) throws SQLException;
    }

    /**
     * An updatable result set identifies its table only after the SELECT. Start the transaction
     * before borrowing the connection so the source check, insert and generated ID use one session.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED, rollbackFor = SQLException.class)
    public int writeRecord(JdbcWrite save) throws SQLException {
        return save.run(this);
    }

    /** An installed package opens these records, or would do so if it had no fault. It may not have saved any yet. */
    private boolean isTakenOver(String table) {
        return records.sources().stream().filter(source -> table.equalsIgnoreCase(source.relations().get("record").table())).map(HistorySource::key)
                .anyMatch(source -> catalog.reader(source).isPresent() || catalog.sourceProblem(source).isPresent());
    }

    /**
     * For the readers that know nothing but the original table. The engine continues the records of a frozen table in its
     * own tables, so the newest revision of a visit can be there.
     *
     * @param table table of the record, in any case
     * @return false when the engine has a revision of this patient elsewhere, and also when that cannot be found out
     */
    public boolean hasEveryRevision(String table, int demographicNo) {
        List<HistorySource> frozen = records.sources().stream()
                .filter(source -> source.write() == HistorySource.Write.FROZEN && source.relations().get("record").table().equalsIgnoreCase(table)).toList();
        if (frozen.isEmpty()) return true;
        var found = records.chartRecords(frozen, demographicNo);
        return frozen.stream().allMatch(source -> {
            var list = found.get(source.key());
            return list != null && list.failure() == null && list.records().stream().noneMatch(record -> record.ref().id() >= source.firstNewId());
        });
    }
}

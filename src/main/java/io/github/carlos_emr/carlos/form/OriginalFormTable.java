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
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.form.engine.store.HistorySource;
import io.github.carlos_emr.carlos.form.engine.store.RecordDirectory;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.util.List;

/**
 * Keeps the writers of the original form pages away from a table in which the forms engine already keeps records. The
 * engine recognises the revisions of a record by its ledger. A row that an original writer adds beside it would look
 * like another record, or like a newer answer than the last one that the engine saved.
 *
 * <p>The addresses of such a form normally lead to the engine, so that no original writer is reached at all. This check
 * is for the case in which they do not: a window that was opened before the change, or a server that cannot read its
 * form packages. The question is answered by the database alone and needs no package.
 */
public final class OriginalFormTable {
    private OriginalFormTable() { }

    /** For the writers that Spring does not create. */
    public static void requireWritable(String table) {
        requireWritable(SpringUtils.getBean(RecordDirectory.class), table);
    }

    /**
     * Called before a writer of an original page adds a row. A failure to find out is thrown as well, so nothing is ever
     * saved on a guess.
     *
     * @param table table of the record, in any case
     * @throws RehabSubmission.Stale when only the engine may add rows; the callers answer that nothing was saved
     */
    public static void requireWritable(RecordDirectory records, String table) {
        if (table == null || table.isBlank()) throw new IllegalStateException("The table of a form record is not known");
        if (records.isWrittenByEngine(table)) throw new RehabSubmission.Stale();
    }

    /**
     * For the readers that know nothing but the original table. The engine continues the records of a frozen table in its
     * own tables, so the newest revision of a visit can be there.
     *
     * @param table table of the record, in any case
     * @return false when the engine has a revision of this patient elsewhere, and also when that cannot be found out
     */
    public static boolean hasEveryRevision(String table, int demographicNo) {
        RecordDirectory records = SpringUtils.getBean(RecordDirectory.class);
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

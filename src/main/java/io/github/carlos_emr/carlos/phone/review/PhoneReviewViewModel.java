/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.review;

import io.github.carlos_emr.carlos.phone.PhoneFields;
import io.github.carlos_emr.carlos.phone.PhoneStorageState;
import java.util.List;
import java.util.Objects;

/** Only one page of the requested list crosses into the JSP. */
public record PhoneReviewViewModel(Query query, List<Row> rows, boolean more, long through,
                                   boolean writable, String editor, boolean noRun, long waiting) {

    public PhoneReviewViewModel {
        rows = List.copyOf(rows);
    }

    public enum ListName {
        toReview, corrected, typosFixed, areaCodeAdded, notesMoved, notesNotKept,
        rangeUnrecognised, plainAmbiguous, multipleMarked, extensionDiffers, leftoverDropped, extensionAtLimit,
        clinicSql, conversion;

        public boolean notes() {
            return this == notesMoved || this == notesNotKept;
        }

        public boolean run() {
            return this == clinicSql || this == conversion;
        }

        public String marker() {
            if (!notes()) throw new IllegalArgumentException("Only note lists have seen markers");
            return "phoneReview.seen." + name();
        }
    }

    public List<ListName> lists() {
        return List.of(ListName.values());
    }

    public List<String> tables() {
        return PhoneFields.contact().stream().map(f -> f.table()).distinct().toList();
    }

    public record Query(ListName list, int page, boolean includeDeleted, boolean group,
                        boolean history, String table, String record) {
        public Query {
            Objects.requireNonNull(list);
            if (page < 1 || page > Integer.MAX_VALUE / 50) throw new IllegalArgumentException();
            if (table != null && PhoneFields.contact().stream().noneMatch(f -> table.equals(f.table()))) {
                throw new IllegalArgumentException();
            }
            if (record != null) {
                if (list != ListName.toReview || table == null || record.isBlank() || record.length() > 64) {
                    throw new IllegalArgumentException();
                }
                // Provider numbers are text. Clinic identifiers are signed INT, including zero.
                if (!"provider".equals(table) && !Integer.toString(Integer.parseInt(record)).equals(record)) {
                    throw new IllegalArgumentException();
                }
            }
            if (list != ListName.toReview && table != null) throw new IllegalArgumentException();
        }
    }

    /** Row values have already passed both object-level and chart-level checks. */
    public record Row(String table, String field, String id, String before, String after, String reason,
                      String detail, String source, long count, boolean hidden) {
        Row another() {
            return new Row(table, field, id, before, after, reason, detail, source, count + 1, hidden);
        }

        @Override public String toString() {
            return "Phone review row [protected]";
        }
    }

    static PhoneReviewViewModel page(Query query, List<Row> rows, boolean more, long through,
                                     boolean writable, String editor) {
        return new PhoneReviewViewModel(query, rows, more, through, writable, editor,
                PhoneStorageState.status() == PhoneStorageState.Status.NO_RUN_RECORD, PhoneStorageState.waitingCount());
    }
}

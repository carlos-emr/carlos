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

import java.io.Serial;
import java.sql.SQLException;
import java.util.List;
import java.util.Set;

/**
 * Storage refuses a save or cannot answer. The caller's transaction must roll back. The message and the items never
 * contain an answer, and the database's own message is dropped because it can quote one.
 */
public final class StoreRefusal extends RuntimeException {
    @Serial
    private static final long serialVersionUID = 1L;
    /** Errors of the server for a value that a column cannot hold: out of range, truncated, wrong type or character, too long. */
    private static final Set<Integer> REFUSED_VALUE = Set.of(1264, 1265, 1292, 1366, 1406);
    private final Code code;
    private int databaseCode;
    private final transient List<Item> items;

    /** What the caller can tell the clinician. */
    public enum Code {
        /** Missing or non-transactional storage, or a database error. */
        UNAVAILABLE,
        /** This record or this source cannot be edited. */
        READ_ONLY,
        /** Some answers do not fit their place. See {@link #items()}. */
        NOT_STORABLE,
        /** The base record changed since it was locked, or the stored revision is not what was submitted. */
        ALTERED
    }

    /** Why an answer does not fit. */
    public enum Reason { TOO_LONG, WRONG_TYPE, NOT_AN_OPTION, OUT_OF_RANGE, UNSUPPORTED_CHARACTER, CANNOT_BE_EMPTY, NOT_AVAILABLE }

    /**
     * How long a text is and how long it may be.
     *
     * @param inBytes the text is short enough in characters, but some of them need more than one byte
     */
    public record Size(long actual, long allowed, boolean inBytes) { }

    /**
     * @param rowKey row of a repeating group, null otherwise
     * @param size null unless the answer is too long for its column
     */
    public record Item(String linkId, String rowKey, Reason reason, Size size) {
        public Item(String linkId, String rowKey, Reason reason) {
            this(linkId, rowKey, reason, null);
        }
    }

    public StoreRefusal(Code code, String message) {
        this(code, message, List.of());
    }

    public StoreRefusal(Code code, String message, List<Item> items) {
        super(message);
        this.code = code;
        this.items = List.copyOf(items);
    }

    static int vendorCode(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql) return sql.getErrorCode();
        }
        return 0;
    }

    static StoreRefusal database(RuntimeException failure) {
        int vendor = vendorCode(failure);
        var refusal = new StoreRefusal(REFUSED_VALUE.contains(vendor) ? Code.NOT_STORABLE : Code.UNAVAILABLE, "Form storage failed (" + failure.getClass().getSimpleName() + ", database code " + vendor + ")");
        refusal.databaseCode = vendor;
        return refusal;
    }

    boolean tableDefinitionChanged() {
        return databaseCode == 1684 || databaseCode == 1412;
    }

    boolean recordChanged() {
        return databaseCode == 1020;
    }

    static StoreRefusal unavailable(StorageMismatch mismatch) {
        return new StoreRefusal(Code.UNAVAILABLE, mismatch.reason() + ": " + mismatch.getMessage());
    }

    public Code code() {
        return code;
    }

    public List<Item> items() {
        return items;
    }
}

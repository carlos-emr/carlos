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

import io.github.carlos_emr.carlos.form.structured.service.FormLifecycleService.Context;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Resolve an optional, server-owned initial value in the authorized openNew supplier.
 * The adapter includes this source in the version checked on first save. It supplies
 * any native default only for a successful empty result. Existing records and resumed
 * drafts always use their stored values, even when the current source has changed.
 *
 * @param <T> immutable value type selected by the trusted adapter
 */
public final class SingleResultPrefill<T> {
    /** Scope comes from the selected database and returned row, never from a request. */
    public record Row<T>(String clinic, int patient, T value) {
        @Override public String toString() { return "Row[redacted]"; }
    }

    @FunctionalInterface
    public interface Lookup<T> {
        /**
         * Verify clinic and patient scope before querying in the caller's transaction.
         * Return the first two rows when more than one matches to expose ambiguity.
         * An empty list means the authorized read succeeded with no matching row.
         * Propagate access, conversion, and storage failures as exceptions.
         */
        List<Row<T>> find(Context context);
    }

    public enum Failure { UNAVAILABLE, AMBIGUOUS, WRONG_SCOPE, INVALID_VALUE }

    /** Only the reason code may cross a controller boundary. */
    public static final class Rejected extends IllegalStateException {
        private static final long serialVersionUID = 1L;
        private final Failure reason;

        private Rejected(Failure reason, Throwable cause) {
            super(reason.name(), cause);
            this.reason = reason;
        }

        public Failure reason() { return reason; }
    }

    private final Lookup<T> lookup;
    private final Predicate<? super T> valid;

    public SingleResultPrefill(Lookup<T> lookup, Predicate<? super T> valid) {
        this.lookup = Objects.requireNonNull(lookup);
        this.valid = Objects.requireNonNull(valid);
    }

    /**
     * Run the authorized lookup in the caller's open-new transaction.
     * @param context authorized clinic, patient, form and actor
     * @return the sole validated value, or an empty optional only after a successful zero-row lookup
     * @throws NullPointerException if the context is null
     * @throws Rejected for failed or null lookup results, multiple matches, a scope mismatch,
     *         a null row or value, or a failed or throwing validator
     */
    public Optional<T> forNewRecord(Context context) {
        var scope = Objects.requireNonNull(context).scope();
        final List<Row<T>> rows;
        try {
            rows = lookup.find(context);
        } catch (RuntimeException cause) {
            throw new Rejected(Failure.UNAVAILABLE, cause);
        }
        if (rows == null) throw new Rejected(Failure.UNAVAILABLE, null);
        if (rows.isEmpty()) return Optional.empty();
        if (rows.size() != 1) throw new Rejected(Failure.AMBIGUOUS, null);
        var row = rows.getFirst();
        if (row == null) throw new Rejected(Failure.INVALID_VALUE, null);
        if (!scope.clinic().equals(row.clinic()) || scope.patient() != row.patient()) {
            throw new Rejected(Failure.WRONG_SCOPE, null);
        }
        final boolean accepted;
        try {
            accepted = row.value() != null && valid.test(row.value());
        } catch (RuntimeException cause) {
            throw new Rejected(Failure.INVALID_VALUE, cause);
        }
        if (!accepted) throw new Rejected(Failure.INVALID_VALUE, null);
        return Optional.of(row.value());
    }
}

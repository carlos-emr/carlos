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

import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;

import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;

/**
 * Read one exact native revision without applying today's demographic defaults.
 * The caller must authorize the chart and operation, select the correct clinic's
 * reader and resolve the trusted form and edition before requesting a revision.
 */
public final class LegacyHistoryService {
    public record PatientId(int value) {
        public PatientId {
            if (value <= 0) throw new IllegalArgumentException("Expected a positive patient ID");
        }

        @Override public String toString() { return "PatientId[redacted]"; }
    }

    public record RecordId(int value) {
        public RecordId {
            if (value <= 0) throw new IllegalArgumentException("Expected an explicit historical ID");
        }

        @Override public String toString() { return "RecordId[redacted]"; }
    }

    /** In a native append-only form, the record ID identifies the specific saved version. */
    public record Key(PatientId patient, String form, String edition, RecordId record) {
        public Key {
            Objects.requireNonNull(patient);
            Objects.requireNonNull(record);
            if (form == null || form.isBlank() || edition == null || edition.isBlank()) {
                throw new IllegalArgumentException("Missing form or edition");
            }
        }

        @Override public String toString() { return "Key[redacted]"; }
    }

    public record Revision(Key key, LegacyFormValues values) {
        public Revision {
            Objects.requireNonNull(key);
            Objects.requireNonNull(values);
        }

        @Override public String toString() { return "Revision[redacted]"; }
    }

    @FunctionalInterface
    public interface Reader {
        /**
         * Scope the query by all key components. Return the actual stored identity
         * with the complete row, flags and extensions from one consistent read.
         * Propagate query failures. An empty result means no matching revision.
         */
        Optional<Revision> find(Key key);
    }

    private final Reader reader;

    /**
     * @param reader exact-revision reader already scoped to the authorized clinic
     * @throws NullPointerException if the reader is null
     */
    public LegacyHistoryService(Reader reader) {
        this.reader = Objects.requireNonNull(reader);
    }

    /**
     * @param key authorized patient, form, edition and revision identity
     * @return the matching stored values, preserving missing and null answers
     * @throws NoSuchElementException if the reader returns no row or a different identity
     * @throws NullPointerException if the key is null
     * @throws RuntimeException if the reader fails. Query errors propagate unchanged.
     */
    public LegacyFormValues load(Key key) {
        Objects.requireNonNull(key);
        return reader.find(key)
                .filter(revision -> key.equals(revision.key()))
                .map(Revision::values)
                .orElseThrow(() -> new NoSuchElementException("Historical revision unavailable"));
    }
}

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

import java.util.Optional;
import java.util.UUID;

/**
 * Receipt and release pin of every record that the engine wrote, whatever the backend. All methods join the
 * transaction of the caller and fail without one. The caller has checked access.
 */
public interface FormLedger {
    /**
     * Locks the chart row until the transaction ends. Every writer takes this lock first, so the saves of one patient
     * follow each other.
     *
     * @throws SecurityException when the patient does not exist
     */
    void lockPatient(int demographicNo);

    /** What was committed under a receipt before. The caller compares it with the request. */
    Optional<Receipt> receipt(UUID id);

    /** Writes the receipt and the release pin of {@code receipt.result()} as one immutable row. */
    void write(Receipt receipt);

    /**
     * One committed save.
     *
     * @param base identifier of the revision that was edited, 0 for a new record
     * @param manifest release that wrote the record
     * @param command lower-case SHA-256 of the complete request
     */
    record Receipt(UUID id, int securityNo, String providerNo, int demographicNo, RecordRef result, int base,
                   String formId, String edition, String manifest, String command) {
        @Override
        public String toString() {
            return "Receipt[" + id + "]";
        }
    }
}

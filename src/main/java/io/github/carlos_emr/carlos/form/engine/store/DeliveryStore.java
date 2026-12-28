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

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Clinical writes that need their own receipt: an operation that a clinician confirmed without saving the form, and
 * work for another system. One row for each receipt and effect. All methods join the transaction of the caller.
 */
public interface DeliveryStore {
    /** Everything recorded under one receipt, in the order in which it was written. */
    List<Delivery> find(UUID receipt);

    /** The newest entry of one effect for one saved record. */
    Optional<Delivery> find(int demographicNo, RecordRef record, String effect);

    void write(Delivery delivery);

    /** Whether the other side has it. Work that is finished in this transaction is {@code ACKNOWLEDGED}. */
    enum State { PENDING, SENT, ACKNOWLEDGED, FAILED }

    /**
     * @param effect effect id, or name of the operation use of a confirmed operation; unique within the receipt
     * @param operation operation id with version
     * @param record revision that caused it, null when nothing was saved with it
     * @param command lower-case SHA-256 of the request
     * @param payload JSON for the other system, null when the work is finished
     * @param result JSON rows that a repeated request returns: identifiers, and the sentences that the clinician was told about the write
     */
    record Delivery(UUID receipt, String effect, String operation, int demographicNo, int securityNo, String providerNo, RecordRef record,
                    State state, String command, String payload, String result) {
        @Override
        public String toString() {
            return "Delivery[" + operation + ", " + state + "]";
        }
    }
}

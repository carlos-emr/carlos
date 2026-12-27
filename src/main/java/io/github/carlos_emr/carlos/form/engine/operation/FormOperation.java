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
package io.github.carlos_emr.carlos.form.engine.operation;

import io.github.carlos_emr.carlos.form.engine.contract.OperationContract;
import java.util.Map;

/**
 * A reusable clinical operation. Spring collects all implementations; the id with its version is what packages name.
 * An implementation must not know any form.
 */
public interface FormOperation extends OperationContract {
    /**
     * What the clinician has to know about the entry of an earlier save of the same record, after the answers behind it were
     * changed or removed. It is asked in the transaction of the save that changes them, after its writes. An operation that says
     * something here must accept that the same entry is made again.
     *
     * @param before input for the earlier answers
     * @param now input of this save, null when it makes no entry in the place of the earlier one
     * @return null when nothing has to be said, for example because the chart does not have such an entry
     */
    default OperationResult.Remark leftBehind(OperationContext context, Map<String, Object> before, Map<String, Object> now) {
        return null;
    }

    /**
     * An input that the package gives but that has no value, such as an unanswered question, is an entry with the value null.
     * It is never the same as an input that the package does not give: a filter without a value must not read everything, and
     * a write must not turn a missing answer into a statement.
     *
     * <p>A read or lookup answers {@code DENIED} or {@code FAILED} without rows. A write throws, so that the save it belongs to
     * is rolled back: {@link SecurityException} without the privilege, {@link OperationFailure} when it is refused.
     *
     * @throws OperationFailure with a message for the clinician that contains no patient data
     */
    OperationResult execute(OperationContext context, Map<String, Object> input) throws OperationFailure;

    /** Entry for an exact name, or for the longest declared {@code prefix.*} that it starts with, or null. */
    static <T> T named(Map<String, T> declared, String name) {
        return OperationContract.named(declared, name);
    }
}

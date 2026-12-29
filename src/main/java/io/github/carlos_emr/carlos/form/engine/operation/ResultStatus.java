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

import io.github.carlos_emr.carlos.form.engine.operation.OperationResult.Remark;
import java.util.Locale;
import java.util.Map;

/**
 * What a laboratory says about one of its results.
 *
 * @param name for a package: {@code final}, {@code corrected}, {@code unfinished}, {@code withdrawn} or {@code unknown}
 * @param words for the clinician: a {@link Remark}, or the stored text of a status that nobody here understands. Null when the result is final
 *              or corrected, or when there is no status
 */
record ResultStatus(String name, Object words) {
    /** Where the filing of a report keeps the status beside a measurement. All laboratories are filed under it, not only OLIS. */
    static final String KEY = "olis_status";
    static final String UNKNOWN = "unknown";
    static final String UNFINISHED = "unfinished";
    static final String WITHDRAWN = "withdrawn";
    private static final ResultStatus FINAL = new ResultStatus("final", null);
    private static final ResultStatus CORRECTED = new ResultStatus("corrected", null);
    private static final ResultStatus PENDING = new ResultStatus(UNFINISHED, Remark.of("status.pending"));
    private static final ResultStatus PRELIMINARY = new ResultStatus(UNFINISHED, Remark.of("status.preliminary"));
    private static final ResultStatus UNVERIFIED = new ResultStatus(UNFINISHED, Remark.of("status.unverified"));
    private static final ResultStatus PARTIAL = new ResultStatus(UNFINISHED, Remark.of("status.partial"));
    private static final ResultStatus UNOBTAINABLE = new ResultStatus(WITHDRAWN, Remark.of("status.unobtainable"));
    /**
     * The codes of HL7 table 0085, and the words that several message handlers store instead. A code that is missing here is
     * unknown: {@code A} is a partial result in one laboratory, and {@code N} no result status in another.
     */
    private static final Map<String, ResultStatus> STORED = Map.ofEntries(Map.entry("F", FINAL), Map.entry("FINAL", FINAL), Map.entry("U", FINAL),
            Map.entry("CHANGED TO FINAL", FINAL), Map.entry("C", CORRECTED), Map.entry("CORRECTED", CORRECTED), Map.entry("EDITED", CORRECTED),
            Map.entry("I", PENDING), Map.entry("PENDING", PENDING), Map.entry("P", PRELIMINARY), Map.entry("PRELIMINARY", PRELIMINARY),
            Map.entry("R", UNVERIFIED), Map.entry("ENTERED - NOT VERIFIED", UNVERIFIED), Map.entry("S", PARTIAL), Map.entry("PARTIAL", PARTIAL),
            Map.entry("O", new ResultStatus(UNFINISHED, Remark.of("status.detail"))), Map.entry("D", new ResultStatus(WITHDRAWN, Remark.of("status.deleted"))),
            Map.entry("W", new ResultStatus(WITHDRAWN, Remark.of("status.wrong"))), Map.entry("X", UNOBTAINABLE),
            // One message handler has these letters for all three codes above.
            Map.entry("DNS", new ResultStatus(WITHDRAWN, Remark.of("status.hidden"))));

    /** @param stored the text beside the result, or null when the laboratory sent none */
    static ResultStatus of(String stored) {
        var text = Row.blankToNull(stored);
        var known = text == null ? null : STORED.get(text.toUpperCase(Locale.ROOT));
        return known == null ? new ResultStatus(UNKNOWN, text) : known;
    }

    Remark quoted() {
        return Remark.quoted(words);
    }

    boolean isUnfinished() {
        return UNFINISHED.equals(name);
    }

    /** Final or corrected. Without a status nobody knows it. */
    boolean isFinished() {
        return equals(FINAL) || isCorrected();
    }

    boolean isCorrected() {
        return equals(CORRECTED);
    }

    /** The laboratory itself says that this is no result. */
    boolean isWithdrawn() {
        return WITHDRAWN.equals(name);
    }

    /** HL7 0085 {@code X}: results cannot be obtained for this observation, rather than actively retracting a sibling result. */
    boolean isUnobtainable() {
        return equals(UNOBTAINABLE);
    }

    /** An active retraction ({@code D}, {@code W}, or {@code DNS}) that withdraws an earlier result. */
    boolean isRetraction() {
        return isWithdrawn() && !isUnobtainable();
    }

    /** For a withdrawn result, as part of a sentence. */
    Remark withdrawal() {
        return Remark.of("result.marked", quoted());
    }
}

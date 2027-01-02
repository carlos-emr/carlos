/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.web;

import java.util.List;

/**
 * Immutable view model for {@code WEB-INF/jsp/rx/displayMedHistory.jsp} and
 * {@code WEB-INF/jsp/carlosrx/displayMedHistory.jsp}.
 *
 * @param renderedHistory boolean true when a matching draft card and history list were resolved
 * @param serverError boolean true when an unexpected error occurred (CARLOS Rx renders alert with HTTP 500)
 * @param randomId String trimmed card random identifier
 * @param drugName String prescribing name of the draft card
 * @param hasVisibleRows boolean true when at least one row has instruction or special instruction text
 * @param rows List<InstructionRow> historical instruction rows
 * @since 2027-01-01
 */
public record MedHistoryViewModel(
        boolean renderedHistory,
        boolean serverError,
        String randomId,
        String drugName,
        boolean hasVisibleRows,
        List<InstructionRow> rows) {

    /**
     * Compact constructor defensively copying the row list.
     */
    public MedHistoryViewModel {
        rows = rows == null ? List.of() : List.copyOf(rows);
    }

    /**
     * One instruction / special-instruction example row.
     *
     * @param rowIndex int original iteration index preserving {@code mhInst_*}/{@code mhSpecInst_*} IDs
     * @param instruction String instruction text, or null
     * @param specialInstruction String special instruction text, or null
     * @param hasInstruction boolean true when instruction text is present and not {@code "null"}
     * @param hasSpecialInstruction boolean true when special instruction text is present and not {@code "null"}
     */
    public record InstructionRow(
            int rowIndex,
            String instruction,
            String specialInstruction,
            boolean hasInstruction,
            boolean hasSpecialInstruction) {
    }
}

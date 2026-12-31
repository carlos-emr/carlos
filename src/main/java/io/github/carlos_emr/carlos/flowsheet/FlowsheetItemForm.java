/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.flowsheet;

/**
 * The form for one item of a flowsheet.
 *
 * @param measurementType the code of the measurement or the name of the prevention that the item shows
 * @param validations the number of the validation that was chosen, or {@code null} to keep the one the item has
 */
public record FlowsheetItemForm(String measurementType, String displayName, String guideline,
                                String graphable, String measuringInstruction, Integer validations) {
}

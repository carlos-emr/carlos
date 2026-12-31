/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.flowsheet;

/**
 * The form for a warning or a recommendation about an item, which appears when its condition holds.
 *
 * @param measurementType the code of the measurement or the name of the prevention that the item shows
 */
public record FlowsheetWarningForm(String measurementType, String strength, String message,
                                   String condition, String param, String value) {
}

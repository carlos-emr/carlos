/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.flowsheet;

/**
 * The form for a target: a condition under which a value of the item is shown in the colour of the indicator.
 *
 * @param type what the condition looks at, for example {@code getDataAsDouble} or {@code isMale}
 */
public record FlowsheetTargetForm(String measurementType, String indicator, String type,
                                  String param, String value) {
}

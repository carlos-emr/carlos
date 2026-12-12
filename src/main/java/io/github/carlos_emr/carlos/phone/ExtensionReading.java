/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

/**
 * What the reader made of an extension box. A refused box is always
 * {@link PhoneRefusal#EXTENSION_NOT_DIGITS}.
 *
 * @param outcome empty, digits ({@code NUMBER}) or refused
 * @param digits 1 to 10 ASCII digits, leading zeros kept; empty unless the outcome is {@code NUMBER}
 * @param fix the typo fix used (only B), or null
 * @param movedText text moved out of the box, or null
 */
public record ExtensionReading(PhoneReading.Outcome outcome, String digits, PhoneFix fix, String movedText) {
}

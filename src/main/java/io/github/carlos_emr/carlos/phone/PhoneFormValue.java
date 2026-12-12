/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

/**
 * One form control and its optional companion controls. The caller supplies what the page
 * showed, including a fallback value, separately from what the request carries. A missing
 * number has {@code present == false}. A missing Ext control has {@code extensionPosted == null};
 * its shown value still matters when a new inline extension would disagree with it.
 * {@code preferredName} identifies a patient preference control (home, work or cell).
 */
public record PhoneFormValue(PhoneField field, String inputName, boolean present, String shown, String posted,
                             String extensionInputName, String extensionShown, String extensionPosted,
                             String preferredName, boolean preferredTicked) {
}

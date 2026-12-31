/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This file is part of CARLOS EMR.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.form.pageUtil;

/**
 * Which form of which patient a link opens.
 *
 * @param formname the name of the form in the list of forms of the clinic, encoded as in an address
 * @param formId   the record; nothing or {@code latest} for the newest one, {@code 0} for a new one
 */
public record FormShortcutForm(String demographic_no, String formname, String formId, String appointmentNo,
        String provNo) {
}

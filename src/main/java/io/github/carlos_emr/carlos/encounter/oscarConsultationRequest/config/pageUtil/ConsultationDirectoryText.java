/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;

/** Checks the texts of the consultation directory. */
final class ConsultationDirectoryText {

    private ConsultationDirectoryText() {
    }

    /**
     * Says so if a text is wider than its column, because the database cuts it without a word.
     *
     * @param label the key of the name that the page gives the field
     */
    static void requireFits(PageMessages messages, String label, String value, int width) {
        if (value != null && value.codePointCount(0, value.length()) > width) {
            messages.addError("Appointment.textTooLong", messages.text(label), width);
        }
    }
}

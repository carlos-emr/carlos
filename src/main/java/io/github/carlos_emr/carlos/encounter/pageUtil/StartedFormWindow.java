/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.form.engine.history.HistoryEntry;
import java.time.format.DateTimeFormatter;

/**
 * The browser window of a form that was started for a patient. The list of forms in the chart and the check before a
 * new form both name it, so that the same form is not opened in two windows.
 */
final class StartedFormWindow {

    private StartedFormWindow() {
    }

    static String name(HistoryEntry form, String patient) {
        return NavBarDisplayDAO.popupWindowHash(form.label() + patient + edited(form)) + "started";
    }

    /** When the form was last edited, as the list shows it; empty if that is unknown. */
    static String edited(HistoryEntry form) {
        return form.edited() == null ? "" : form.edited().format(DateTimeFormatter.ofPattern(EctFormData.DATETIME_FORMAT));
    }
}

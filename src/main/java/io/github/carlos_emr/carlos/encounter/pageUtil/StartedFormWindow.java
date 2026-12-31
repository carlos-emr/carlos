/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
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

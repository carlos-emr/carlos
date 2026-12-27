/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.web;

import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.stereotype.Component;

/**
 * One audit row for each open, save, print, export, refusal and missing handler: form, record, patient and outcome. An
 * answer, a name or the text of a refusal never gets here.
 */
@Component
public class FormAudit {
    /** What happened, with the action name that the audit report groups by. */
    public enum Event {
        OPENED(LogConst.READ), SAVED(LogConst.ADD), REPLAYED(LogConst.ADD), PRINTED(LogConst.REPRINT), PRINTED_UNSAVED(LogConst.REPRINT),
        PRINTED_CORRECTION(LogConst.REPRINT),
        EXPORTED(LogConst.EXPORT), INVOKED(LogConst.READ), REFUSED(LogConst.REFUSED), UNAVAILABLE(LogConst.REFUSED);
        private final String action;

        Event(String action) {
            this.action = action;
        }

        static Event of(FormRefusal refusal) {
            return refusal.code() == FormRefusal.Code.UNAVAILABLE ? UNAVAILABLE : REFUSED;
        }
    }

    /** Word for the log. The browser hears of a hidden record only that there is none; the log says that it was refused. */
    static String detail(FormRefusal refusal) {
        return refusal.isHidden() ? "denied" : JsonReply.code(refusal.code());
    }

    /** Best effort, like every other audit row of the forms: a full audit queue must not lose a save that is committed. */
    void write(LoggedInInfo user, Event event, FormAddress address, String detail) {
        write(user, event, address.form(), address.source(), address.namesRecord() ? address.record() : null, address.patient(), detail);
    }

    /** @param detail a fixed word such as the refusal code or the name of a report or submission, null for none */
    void write(LoggedInInfo user, Event event, String form, String source, String record, int patient, String detail) {
        var data = new StringBuilder("form=").append(form == null ? "" : form);
        if (source != null) data.append(" source=").append(source);
        data.append(" outcome=").append(event.name().toLowerCase(java.util.Locale.ROOT));
        if (detail != null) data.append(" detail=").append(detail);
        LogAction.addLog(user, event.action, LogConst.CON_FORM, record, patient > 0 ? Integer.toString(patient) : null, data.toString());
    }
}

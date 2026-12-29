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
package io.github.carlos_emr.carlos.form.engine.operation;

import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Patient, user and record of one call. Built by the server from the editor or the opened record.
 *
 * @param record saved revision that a write belongs to, null for a read before the first save
 * @param receipt identity of the save request; a write is recorded under it. A read has one only when it runs in the transaction of
 *                that save. An error of the database must then pass, because the save cannot be committed any more
 * @param isEntered whether the clinician entered or changed in this window what a write consists of, since it was last carried
 *                  out. False when the form only repeats what its record already said
 * @param right security object that opens the form
 */
public record OperationContext(LoggedInInfo user, String formId, int demographicNo, Integer appointmentNo, LocalDate today, ZoneId zone,
                               RecordRef record, String receipt, boolean isEntered, String right) {
    public OperationContext(LoggedInInfo user, String formId, int demographicNo, Integer appointmentNo, LocalDate today, ZoneId zone,
                            RecordRef record, String receipt, boolean isEntered) {
        this(user, formId, demographicNo, appointmentNo, today, zone, record, receipt, isEntered, Registration.FORM);
    }

    /** Without knowledge about the window a write counts as entered, so that nothing is left out. */
    public OperationContext(LoggedInInfo user, String formId, int demographicNo, Integer appointmentNo, LocalDate today, ZoneId zone, RecordRef record, String receipt) {
        this(user, formId, demographicNo, appointmentNo, today, zone, record, receipt, true);
    }

    public OperationContext entered(boolean isEntered) {
        return new OperationContext(user, formId, demographicNo, appointmentNo, today, zone, record, receipt, isEntered, right);
    }
}

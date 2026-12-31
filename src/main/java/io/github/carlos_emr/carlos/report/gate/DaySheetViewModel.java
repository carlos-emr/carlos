/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
package io.github.carlos_emr.carlos.report.gate;

import java.util.List;

import io.github.carlos_emr.carlos.appointment.service.DaySheetQuery;
import io.github.carlos_emr.carlos.commn.dao.AppointmentDaySheetRow;

/**
 * What the page of the day sheet shows.
 *
 * @param query what was asked for
 * @param rows the appointments, in the order of the page
 * @param mayAcknowledge whether the user may acknowledge new appointments
 * @param skipped how many of the appointments shown before were not acknowledged, {@code null} if nobody asked for it
 * @param withBirthDate whether the clinic wants the date of birth in place of the roster status
 * @param printedAt when the page was made
 */
public record DaySheetViewModel(DaySheetQuery query, List<AppointmentDaySheetRow> rows, boolean mayAcknowledge,
                                Integer skipped, boolean withBirthDate, String printedAt) {

    public boolean acknowledged() {
        return skipped != null;
    }

    /** Whether the page has the button for the appointments that it lists. */
    public boolean offersAcknowledgement() {
        return query.newOnly() && mayAcknowledge && !acknowledged() && !rows.isEmpty();
    }
}

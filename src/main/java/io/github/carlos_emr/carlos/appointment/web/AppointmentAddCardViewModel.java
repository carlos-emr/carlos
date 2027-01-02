/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/appointment/appointmentaddrecordcard.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.appointment.web;

import java.util.List;

/**
 * Immutable display model for {@code appointmentaddrecordcard.jsp}.
 *
 * @param saved       true when the appointment was created or updated
 * @param patientName name stored on the saved appointment
 * @param rows        upcoming appointment rows shown on the printable card
 * @since 2027-01-01
 */
public record AppointmentAddCardViewModel(boolean saved, String patientName, List<Row> rows) {

    /** Creates the view model with an immutable copy of the card rows. */
    public AppointmentAddCardViewModel {
        rows = rows == null ? List.of() : List.copyOf(rows);
    }

    /**
     * One row on the appointment card.
     *
     * @param date         formatted appointment date
     * @param time         formatted appointment start time
     * @param providerName formatted provider label, or empty for an unassigned patient booking
     */
    public record Row(String date, String time, String providerName) {
    }
}

/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.appointment.service;

import io.github.carlos_emr.carlos.commn.model.Provider;
import java.util.List;

/**
 * What the page for a group of providers shows: a time, and what each provider of the group has then.
 *
 * @param date  as in {@code 2031-05-14}
 * @param start as in {@code 09:00}
 * @param end   as in {@code 09:14}
 * @param name  the name that the schedule shows for the appointment; empty if it has none
 * @param lines first the providers who work on this day
 * @since 2026-12-31
 */
public record AppointmentGroupSlot(String date, String start, String end, String name, List<Line> lines) {

    /** @param available whether the provider works on this day */
    public record Line(Provider provider, boolean available, List<Booking> bookings) {

        /** @return the appointment that the page changes, as booked with this provider; null if there is none */
        public Booking own() {
            return bookings.stream().filter(Booking::own).reduce((_, later) -> later).orElse(null);
        }

        public boolean bookedForThePatient() {
            return bookings.stream().anyMatch(booking -> booking.own() && booking.withPatient());
        }

        public boolean bookedWithoutPatient() {
            return bookings.stream().anyMatch(booking -> booking.own() && !booking.withPatient());
        }
    }

    /**
     * An appointment at this time.
     *
     * @param version     what the page shows, for the check whether it is still so
     * @param withPatient whether it belongs to the record of a patient
     * @param name        empty if it has none
     * @param own         whether it is the appointment that the page changes: same time and same name
     */
    public record Booking(Integer appointmentNo, String version, String start, String end, boolean withPatient, String name,
                          boolean own) {
    }
}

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

import io.github.carlos_emr.carlos.appointment.service.AppointmentGroupSlot.Booking;
import io.github.carlos_emr.carlos.appointment.service.AppointmentGroupSlot.Line;
import io.github.carlos_emr.carlos.appointment.web.AppointmentForm;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

/**
 * Finds what the providers of a group have at the time of an appointment.
 *
 * @since 2026-12-31
 */
@Service
public class AppointmentGroupSlotLoader {
    private static final String LAST_MINUTE_OF_THE_DAY = "23:59";

    private final OscarAppointmentDao appointments;
    private final MyGroupDao groups;
    private final ScheduleDateDao schedules;

    public AppointmentGroupSlotLoader(OscarAppointmentDao appointments, MyGroupDao groups, ScheduleDateDao schedules) {
        this.appointments = appointments;
        this.groups = groups;
        this.schedules = schedules;
    }

    /**
     * The time and the name come from the stored appointment of the form, or from the form when it has none. Whether a
     * provider works is asked for the day of the form.
     */
    public AppointmentGroupSlot load(AppointmentForm form, String group) {
        Appointment stored = form.appointment_no() == null ? null : appointments.find(form.appointment_no());
        Date day = stored == null ? form.day() : stored.getAppointmentDate();
        String start = ConversionUtils.toTimeStringNoSeconds(stored == null ? form.start() : stored.getStartTime());
        String end = ConversionUtils.toTimeStringNoSeconds(stored == null ? form.end() : stored.getEndTime());
        String name = StringUtils.defaultString(stored == null ? form.keyword() : stored.getName());

        // An appointment that ends after midnight takes the rest of its day.
        Date firstMinute = ConversionUtils.fromTimeStringNoSeconds(start);
        Date lastMinute = ConversionUtils.fromTimeStringNoSeconds(end.compareTo(start) < 0 ? LAST_MINUTE_OF_THE_DAY : end);
        Map<String, List<Booking>> bookings = new HashMap<>();
        for (Appointment other : appointments.findOverlapping(day, firstMinute, lastMinute)) {
            String otherStart = ConversionUtils.toTimeStringNoSeconds(other.getStartTime());
            String otherEnd = ConversionUtils.toTimeStringNoSeconds(other.getEndTime());
            String otherName = StringUtils.defaultString(other.getName());
            boolean own = stored != null && start.equals(otherStart) && end.equals(otherEnd) && name.equals(otherName);
            bookings.computeIfAbsent(other.getProviderNo(), _ -> new ArrayList<>()).add(new Booking(other.getId(),
                    other.getEditVersion(), otherStart, otherEnd, other.getDemographicNo() != 0, otherName, own));
        }

        Date shownDay = ConversionUtils.fromDateString(form.appointment_date());
        List<Line> lines = new ArrayList<>();
        for (Provider provider : groups.search_groupprovider(group)) {
            lines.add(new Line(provider, schedules.findByProviderNoAndDate(provider.getProviderNo(), shownDay) != null,
                    bookings.getOrDefault(provider.getProviderNo(), List.of())));
        }
        lines.sort(Comparator.comparing(Line::available).reversed());
        return new AppointmentGroupSlot(ConversionUtils.toDateString(day), start, end, name, lines);
    }
}

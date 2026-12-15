/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.appointment.search.filters;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Map;

import io.github.carlos_emr.carlos.appointment.search.SearchConfig;
import io.github.carlos_emr.carlos.appointment.search.TimeSlot;
import io.github.carlos_emr.carlos.managers.DayWorkSchedule;


public class SufficientContiguousTimeFilter implements AvailableTimeSlotFilter {

    @Override
    public List<TimeSlot> filterAvailableTimeSlots(SearchConfig clinic, String mrp, String providerId,
            Long appointmentTypeId, DayWorkSchedule schedule, List<TimeSlot> slots, Calendar date, Map<String, String> params) {
        List<TimeSlot> results = new ArrayList<>();
        if (schedule == null) return results;
        int slotMinutes = schedule.requireTimeSlotDurationMin();
        for (int i = 0; i < slots.size(); i++) {
            TimeSlot slot = slots.get(i);
            Integer duration = clinic.getAppointmentDuration(mrp, providerId, appointmentTypeId, slot.getCode());
            if (lastSlot(slots, i, slotMinutes, duration) >= 0) {
                results.add(slot);
            }
        }
        return results;
    }

    /** Return the final required grid index, or -1 if the visit would cross a gap. */
    static int lastSlot(List<TimeSlot> slots, int first, int slotMinutes, Integer duration) {
        TimeSlot start = slots.get(first);
        int minutes = start.occupiedClockMinutes(duration);
        // Skip spring gaps and intervals that cannot be stored as increasing clock times.
        if (minutes < 1 || minutes > duration) return -1;
        int last = first + (minutes - 1) / slotMinutes;
        if (last >= slots.size()) return -1;
        var expected = start.clockStart();
        for (int i = first + 1; i <= last; i++) {
            expected = expected.plusMinutes(slotMinutes);
            if (!expected.equals(slots.get(i).clockStart())) return -1;
        }
        return last;
    }
}

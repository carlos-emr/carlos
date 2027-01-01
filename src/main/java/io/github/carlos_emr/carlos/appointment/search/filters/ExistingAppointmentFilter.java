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
package io.github.carlos_emr.carlos.appointment.search.filters;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Calendar;
import java.util.List;
import java.util.Map;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.appointment.search.SearchConfig;
import io.github.carlos_emr.carlos.appointment.search.TimeSlot;
import io.github.carlos_emr.carlos.managers.DayWorkSchedule;
import io.github.carlos_emr.carlos.managers.ScheduleManager;

/**
 * Filters candidate appointment start times against occupied minutes for a provider day.
 *
 * <p>Callers holding a precomputed occupancy snapshot (such as {@code AppointmentSearchManagerImpl})
 * may instantiate via the no-arg constructor and invoke {@link #filterStarts(List, BitSet)}.
 * Direct calls to {@link #filterAvailableTimeSlots} require a {@link ScheduleManager} supplied
 * through {@link #ExistingAppointmentFilter(ScheduleManager)}.</p>
 */
public class ExistingAppointmentFilter implements AvailableTimeSlotFilter {

    private static final Logger logger = MiscUtils.getLogger();

    private final ScheduleManager scheduleManager;

    /**
     * Creates a filter instance for {@code FilterRegistry} and {@link #filterStarts(List, BitSet)} usage.
     */
    public ExistingAppointmentFilter() {
        this(null);
    }

    /**
     * Creates a filter instance backed by the supplied {@link ScheduleManager}.
     *
     * @param scheduleManager ScheduleManager used by {@link #filterAvailableTimeSlots} to load occupied minutes
     */
    public ExistingAppointmentFilter(ScheduleManager scheduleManager) {
        this.scheduleManager = scheduleManager;
    }

    @Override
    public List<TimeSlot> filterAvailableTimeSlots(SearchConfig clinic, String mrp, String providerId, Long appointmentTypeId, DayWorkSchedule dayWorkScheduleTransfer, List<TimeSlot> currentlyAllowedTimeSlots, Calendar date, Map<String, String> params) {
        if (scheduleManager == null) {
            throw new IllegalStateException("ScheduleManager is required for filterAvailableTimeSlots; use filterStarts with an occupied-minutes snapshot");
        }
        try {
            return filterStarts(currentlyAllowedTimeSlots, scheduleManager.getOccupiedMinutes(providerId, date.getTime()));
        } catch (Exception e) {
            logger.error("Unable to check occupied appointment minutes", e);
            return List.of();
        }
    }

    /** Retain the configured filter order while sharing the search's provider-day snapshot. */
    public List<TimeSlot> filterStarts(List<TimeSlot> currentlyAllowedTimeSlots, BitSet occupied) {
        List<TimeSlot> free = new ArrayList<>();
        for (TimeSlot slot : currentlyAllowedTimeSlots) {
            Calendar start = slot.getAvailableApptTime();
            int minute = start.get(Calendar.HOUR_OF_DAY) * 60 + start.get(Calendar.MINUTE);
            if (!occupied.get(minute)) free.add(slot);
        }
        return free;
    }
}

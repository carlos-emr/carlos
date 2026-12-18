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

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Map;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.appointment.search.SearchConfig;
import io.github.carlos_emr.carlos.appointment.search.TimeSlot;
import io.github.carlos_emr.carlos.managers.DayWorkSchedule;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.webserv.transfer_objects.CalendarScheduleCodePairTransfer;


public class OpenAccessFilter implements AvailableTimeSlotFilter {
    private static Logger logger = MiscUtils.getLogger();

    @Override
    public List<TimeSlot> filterAvailableTimeSlots(SearchConfig clinic, String mrp, String providerId, Long appointmentTypeId, DayWorkSchedule dayWorkScheduleTransfer, List<TimeSlot> currentlyAllowedTimeSlots, Calendar date, Map<String, String> params) {
        ArrayList<TimeSlot> filteredResults = new ArrayList<TimeSlot>();
        for (TimeSlot entry : currentlyAllowedTimeSlots) {
            if (isAllowedTime(dayWorkScheduleTransfer, entry.getAvailableApptTime(), params)) {
                filteredResults.add(entry);
            }
        }
        return (filteredResults);
    }

    private boolean isAllowedTime(DayWorkSchedule dayWorkScheduleTransfer, Calendar timeSlot, Map<String, String> params) {

        for (CalendarScheduleCodePairTransfer entry : CalendarScheduleCodePairTransfer.toTransfer(dayWorkScheduleTransfer.getTimeSlots())) {
            if (entry.getDate().equals(timeSlot)) {
                return isAllowedTime(entry.getScheduleCode(), timeSlot, params);
            }
        }
        return true;
    }

    /** Reuse the same rolling 24-hour window at search and confirmation. */
    public boolean isAllowedTime(char code, Calendar timeSlot, Map<String, String> params) {
        String codes = params == null || params.get("codes") == null ? "o" : params.get("codes");
        return codes.indexOf(code) < 0
                || timeSlot.getTimeInMillis() < getCurrentTimeMillis(params) + java.time.Duration.ofDays(1).toMillis();
    }

    //Used for testing to be able to adjust when "now" is
    public long getCurrentTimeMillis(Map<String, String> params) {
        String nowDate = null;
        if (params != null && params.get("nowDate") != null) {
            try {
                nowDate = params.get("nowDate");
                SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
                return sdf.parse(nowDate).getTime();
            } catch (Exception e) {
                logger.error("Now Date " + nowDate + " is not parsing correctly. Needs to be in format yyyy-MM-dd HH:mm:ss ", e);
            }
        }
        return System.currentTimeMillis();
    }
}
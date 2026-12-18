/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.managers;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;

import io.github.carlos_emr.carlos.appointment.search.SearchConfig;
import io.github.carlos_emr.carlos.appointment.search.TimeSlot;
import io.github.carlos_emr.carlos.appointment.search.AppointmentType;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.transfer_objects.CalendarScheduleCodePairTransfer;

public interface AppointmentSearchManager {
    //Right now these two methods return the same but in the future this could be customized based on the demographic
    public List<AppointmentType> getAppointmentTypes(SearchConfig config, Integer demographicNo);

    public List<AppointmentType> getAppointmentTypes(SearchConfig config, String providerNo);

    /**
     * Load the current provider configuration for a search.
     *
     * @param providerNo provider who owns the configuration
     * @return a fresh configuration or null if the schedule or deployment key is unavailable or invalid
     */
    public SearchConfig getProviderSearchConfig(String providerNo);

    /**
     * Confirm against the current configuration under the same database transaction as the insert.
     *
     * @param providerNo provider who owns the configuration
     * @param confirm booking operation, called only with a valid locked configuration
     * @param <T> confirmation type
     * @return the confirmation
     * @throws AppointmentSearchException if the configuration is unavailable
     */
    <T> T withBookingConfig(String providerNo, java.util.function.Function<SearchConfig, T> confirm);

    public List<TimeSlot> findAppointment(LoggedInInfo loggedInInfo, SearchConfig config, Integer demographicNo, Long appointmentTypeId, Calendar startDate);

    /**
     * Thrown when appointment search filter resolution fails due to
     * misconfiguration or an unauthorized filter key.
     *
     * <p>Callers should handle this as a configuration or system error.</p>
     *
     * @since 2026-04-10
     */
    public static class AppointmentSearchException extends RuntimeException {
        /**
         * Constructs a new exception with the specified detail message.
         *
         * @param message String the detail message describing the instantiation failure
         */
        public AppointmentSearchException(String message) {
            super(message);
        }

        /**
         * Constructs a new exception with the specified detail message and cause.
         *
         * @param message String the detail message describing the instantiation failure
         * @param cause Throwable the underlying reflective operation failure
         */
        public AppointmentSearchException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    public static List<TimeSlot> getAllowedTimesByType(DayWorkSchedule dayWorkSchedule, Character[] codes, String providerNo) {
        ArrayList<TimeSlot> allowedTimesFilteredByType = new ArrayList<TimeSlot>();
        for (CalendarScheduleCodePairTransfer entry : CalendarScheduleCodePairTransfer.toTransfer(dayWorkSchedule.getTimeSlots())) {
            char c = entry.getScheduleCode();
            if (Arrays.binarySearch(codes, c) >= 0) {
                allowedTimesFilteredByType.add(new TimeSlot(providerNo, null, entry.getDate(), c));
            }
        }
        return allowedTimesFilteredByType;
    }
}

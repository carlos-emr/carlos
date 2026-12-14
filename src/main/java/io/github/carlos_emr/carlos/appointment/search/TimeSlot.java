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
package io.github.carlos_emr.carlos.appointment.search;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Calendar;
import java.util.Comparator;

import io.github.carlos_emr.carlos.managers.AppointmentSearchManager.AppointmentSearchException;

public class TimeSlot {
    String providerNo = null;
    private Integer demographicNo = null;
    String providerName = null;
    Calendar availableApptTime = null;
    Character code = null;
    Long appointmentType = null;
    private Integer durationMinutes;

    /** Elapsed minutes offered by the selected provider on this patient's care team. */
    public Integer getDurationMinutes() {
        return durationMinutes;
    }

    public void setDurationMinutes(Integer durationMinutes) {
        this.durationMinutes = durationMinutes;
    }

    public TimeSlot() {
    }

    public TimeSlot(String providerNo, String providerName, Calendar cal) {
        this.providerNo = providerNo;
        this.providerName = providerName;
        this.availableApptTime = cal;
    }

    public TimeSlot(String providerNo, String providerName, Calendar cal, Character code) {
        this.providerNo = providerNo;
        this.providerName = providerName;
        this.availableApptTime = cal;
        this.code = code;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public void setProviderNo(String providerNo) {
        this.providerNo = providerNo;
    }

    public String getProviderName() {
        return providerName;
    }

    public void setProviderName(String providerName) {
        this.providerName = providerName;
    }

    public Calendar getAvailableApptTime() {
        return availableApptTime;
    }

    public void setAvailableApptTime(Calendar availableApptTime) {
        this.availableApptTime = availableApptTime;
    }

    /** The provider grid and appointment TIME columns use local wall time. */
    public LocalDateTime clockStart() {
        return availableApptTime.toInstant().atZone(availableApptTime.getTimeZone().toZoneId()).toLocalDateTime();
    }

    /** Apply elapsed time as BookingWs does, then count through the last stored minute.
     * A clock transition exactly at the exclusive end belongs to the next visit.
     */
    public int occupiedClockMinutes(Integer elapsedMinutes) {
        if (elapsedMinutes == null || elapsedMinutes < 1 || elapsedMinutes > 24 * 60) {
            throw new AppointmentSearchException("Invalid appointment duration");
        }
        var start = availableApptTime.toInstant().atZone(availableApptTime.getTimeZone().toZoneId());
        var last = start.plusMinutes(elapsedMinutes - 1L).toOffsetDateTime();
        // Apply the provider zone's transition first. The schedule stores clock labels, so count
        // both labels on the same offset without moving the last minute a second time.
        var lastOnGrid = last.withOffsetSameLocal(start.getOffset());
        return Math.toIntExact(ChronoUnit.MINUTES.between(start.toOffsetDateTime(), lastOnGrid) + 1);
    }

    public Character getCode() {
        return code;
    }

    public void setCode(Character code) {
        this.code = code;
    }

    public Long getAppointmentType() {
        return appointmentType;
    }

    public void setAppointmentType(Long appointmentType) {
        this.appointmentType = appointmentType;
    }

    private static final Comparator<TimeSlot> TIMESLOT_DATE_COMPARATOR = new Comparator<TimeSlot>() {
        @Override
        public int compare(TimeSlot arg0, TimeSlot arg1) {
            if (arg0 == null) return 1;
            if (arg1 == null) return -1;

            if (arg0.getAvailableApptTime().before(arg1.getAvailableApptTime())) return -1;
            if (arg1.getAvailableApptTime().before(arg0.getAvailableApptTime())) return 1;
            return 0;
        }
    };

    public static Comparator<TimeSlot> getTimeSlotComparator() {
        return TIMESLOT_DATE_COMPARATOR;
    }

    public Integer getDemographicNo() {
        return demographicNo;
    }

    public void setDemographicNo(Integer demographicNo) {
        this.demographicNo = demographicNo;
    }

}

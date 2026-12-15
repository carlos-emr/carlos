/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.managers;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Map;

/** Offers Master Record visits using the same clinic clock, schedule and occupied minutes as booking. */
public final class QuickBookingService {
    private static final int DAY = 24 * 60;

    private QuickBookingService() { }

    /** CARLOS stores the last occupied minute, inclusive. */
    public record Offer(String start, String through, String code, int duration) { }

    /**
     * Find available starts in one provider's active schedule. Confirmation still rechecks availability.
     *
     * @param schedules booking service
     * @param provider provider number
     * @param day local clinic date
     * @param durations template codes and visit lengths in minutes
     * @return eligible visits, in local clock order
     */
    public static List<Offer> offers(ScheduleManager schedules, String provider, LocalDate day,
                                     Map<String, String> durations) {
        if (provider == null || provider.isBlank() || durations.isEmpty()) return List.of();
        Calendar midnight = GregorianCalendar.from(day.atStartOfDay(ZoneId.systemDefault()));
        DayWorkSchedule work = schedules.getDayWorkSchedule(provider, midnight);
        if (work == null || work.isHoliday() || work.getTimeSlots().isEmpty()) return List.of();
        Integer interval = work.getTimeSlotDurationMin();
        if (interval == null || interval < 1 || DAY % interval != 0) return List.of();

        BitSet open = new BitSet(DAY);
        for (var entry : work.getTimeSlots().entrySet()) {
            if (length(durations.get(String.valueOf(entry.getValue()))) > 0) {
                int from = minute(entry.getKey());
                open.set(from, from + interval);
            }
        }
        open.andNot(schedules.getOccupiedMinutes(provider, java.sql.Date.valueOf(day)));
        List<Offer> offers = new ArrayList<>();
        for (var entry : work.getTimeSlots().entrySet()) {
            String code = String.valueOf(entry.getValue());
            int duration = length(durations.get(code));
            int from = minute(entry.getKey());
            if (duration <= 0 || duration > DAY - from || open.nextClearBit(from) < from + duration) continue;
            LocalTime start = LocalTime.ofSecondOfDay(from * 60L);
            LocalTime through = start.plusMinutes(duration - 1L);
            if (!ScheduleManagerImpl.crossesClockGap(day.atTime(start), day.atStartOfDay().plusMinutes((long) from + duration))) {
                offers.add(new Offer(start.toString(), through.toString(), code, duration));
            }
        }
        return offers;
    }

    private static int minute(Calendar slot) {
        return 60 * slot.get(Calendar.HOUR_OF_DAY) + slot.get(Calendar.MINUTE);
    }

    private static int length(String value) {
        if (value == null) return 0;
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ex) {
            return 0;
        }
    }
}

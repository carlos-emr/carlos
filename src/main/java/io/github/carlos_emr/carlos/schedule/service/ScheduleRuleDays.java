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
package io.github.carlos_emr.carlos.schedule.service;

import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.GregorianCalendar;
import java.util.List;

import io.github.carlos_emr.RscheduleBean;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;

/**
 * The dates on which a provider works by the days of the week of a rule.
 *
 * @since 2026-12-31
 */
public final class ScheduleRuleDays {
    /** A rule may have no end that anybody waits for. */
    private static final int MOST_DAYS = 365 * 10;

    private ScheduleRuleDays() {
    }

    /** @return one entry for each working day from the first to the last date, for ten years at the most */
    public static List<ScheduleDate> of(RscheduleBean rule, LocalDate first, LocalDate last) {
        List<ScheduleDate> days = new ArrayList<>();
        for (LocalDate date = first; !date.isAfter(last) && date.isBefore(first.plusDays(MOST_DAYS)); date = date.plusDays(1)) {
            GregorianCalendar calendar = new GregorianCalendar(date.getYear(), date.getMonthValue() - 1, date.getDayOfMonth());
            if (rule.getDateAvail(calendar)) {
                ScheduleDate day = new ScheduleDate();
                day.setDate(Date.valueOf(date));
                day.setProviderNo(rule.provider_no);
                day.setAvailable('1');
                day.setPriority('b');
                day.setReason(rule.getSiteAvail(calendar));
                day.setHour(rule.getDateAvailHour(calendar));
                day.setCreator(rule.creator);
                day.setStatus(rule.active.charAt(0));
                days.add(day);
            }
        }
        return days;
    }
}

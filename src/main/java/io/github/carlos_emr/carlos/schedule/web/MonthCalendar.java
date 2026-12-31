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
package io.github.carlos_emr.carlos.schedule.web;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The days of a month as a calendar shows them. */
final class MonthCalendar {
    private static final int DAYS_OF_A_WEEK = 7;

    private MonthCalendar() {
    }

    /** The month so many months after this one; without a year or a month, after the current one. */
    static YearMonth monthOf(Integer year, Integer month, int delta) {
        YearMonth start = year == null || month == null ? YearMonth.now() : YearMonth.of(year, 1).plusMonths(month - 1L);
        return start.plusMonths(delta);
    }

    /** @return the weeks from Sunday to Saturday; null stands for a day of another month */
    static List<List<LocalDate>> weeksOf(YearMonth month) {
        int blanks = month.atDay(1).getDayOfWeek().getValue() % DAYS_OF_A_WEEK;
        List<List<LocalDate>> weeks = new ArrayList<>();
        for (int sunday = 1 - blanks; sunday <= month.lengthOfMonth(); sunday += DAYS_OF_A_WEEK) {
            LocalDate[] week = new LocalDate[DAYS_OF_A_WEEK];
            for (int i = 0; i < DAYS_OF_A_WEEK; i++) {
                week[i] = month.isValidDay(sunday + i) ? month.atDay(sunday + i) : null;
            }
            weeks.add(Arrays.asList(week));
        }
        return weeks;
    }
}

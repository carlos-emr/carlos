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
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.HScheduleDate;
import io.github.carlos_emr.carlos.appt.ApptUtil;
import io.github.carlos_emr.carlos.commn.model.Site;

/**
 * The calendar of one month of a provider's schedule.
 *
 * @since 2026-12-31
 */
final class ScheduleMonth {
    private ScheduleMonth() {
    }

    /**
     * @param open     the rule of the provider and the days that were set by hand
     * @param holidays the names of the holidays of the clinic
     * @param sites    all sites; null in a clinic with one site
     * @return the weeks from Sunday to Saturday; null stands for a day of another month
     */
    static List<List<ScheduleDayViewModel>> weeksOf(YearMonth month, ScheduleCalendarCache.Month open,
                                                    Map<LocalDate, String> holidays, List<Site> sites) {
        List<List<ScheduleDayViewModel>> weeks = new ArrayList<>();
        for (List<LocalDate> dates : MonthCalendar.weeksOf(month)) {
            List<ScheduleDayViewModel> week = new ArrayList<>();
            for (LocalDate date : dates) {
                week.add(date == null ? null : day(date, open, holidays.get(date), sites));
            }
            weeks.add(week);
        }
        return weeks;
    }

    private static ScheduleDayViewModel day(LocalDate date, ScheduleCalendarCache.Month open, String holiday, List<Site> sites) {
        GregorianCalendar calendar = new GregorianCalendar(date.getYear(), date.getMonthValue() - 1, date.getDayOfMonth());
        boolean works = open.rule().getDateAvail(calendar);
        String colour = works ? "white" : "navy";
        String template = works ? open.rule().getDateAvailHour(calendar) : null;
        String site = works && sites != null ? open.rule().getSiteAvail(calendar) : null;
        if (holiday != null) {
            colour = "pink";
        }
        if (open.days().get(date.toString()) instanceof HScheduleDate setByHand) {
            colour = "0".equals(setByHand.available) ? "navy" : "gold";
            template = setByHand.hour;
            site = setByHand.reason;
        }
        if (sites == null || StringUtils.isBlank(site)) {
            return new ScheduleDayViewModel(date.getDayOfMonth(), colour, holiday, template, site, null);
        }
        return new ScheduleDayViewModel(date.getDayOfMonth(), colour, holiday, template,
                ApptUtil.getShortNameFromLocation(sites, site), ApptUtil.getColorFromLocation(sites, site));
    }
}

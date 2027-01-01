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

import java.time.DateTimeException;
import java.time.LocalDate;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.RscheduleBean;

/**
 * The week setting that Next applies: the days of the week on which the provider works from the first to the last date,
 * and the template of each day. A provider who works every other week differently has a second set of days.
 *
 * @param alternate    {@code checked} if the setting has two sets of days
 * @param available    {@code A} for two sets of days, {@code 1} for one
 * @param day_of_week  the numbers of the days, Sunday is 1, with a blank between them
 * @param avail_hour   the template of each day as elements {@code <SUN>} to {@code <SAT>}
 * @param day_of_weekB the days of the second week
 * @param avail_hourB  the templates of the second week
 * @since 2026-12-31
 */
record WeekSettingForm(
        String provider_no,
        String provider_name,
        String alternate,
        @NotNull(message = "error.refusal.scheduleDateInvalid") Integer syear,
        @NotNull(message = "error.refusal.scheduleDateInvalid")
        @Min(value = 1, message = "error.refusal.scheduleDateInvalid")
        @Max(value = 12, message = "error.refusal.scheduleDateInvalid") Integer smonth,
        @NotNull(message = "error.refusal.scheduleDateInvalid")
        @Min(value = 1, message = "error.refusal.scheduleDateInvalid")
        @Max(value = 31, message = "error.refusal.scheduleDateInvalid") Integer sday,
        @NotNull(message = "error.refusal.scheduleDateInvalid") Integer eyear,
        @NotNull(message = "error.refusal.scheduleDateInvalid")
        @Min(value = 1, message = "error.refusal.scheduleDateInvalid")
        @Max(value = 12, message = "error.refusal.scheduleDateInvalid") Integer emonth,
        @NotNull(message = "error.refusal.scheduleDateInvalid")
        @Min(value = 1, message = "error.refusal.scheduleDateInvalid")
        @Max(value = 31, message = "error.refusal.scheduleDateInvalid") Integer eday,
        @NotBlank(message = "error.refusal.scheduleDateInvalid") String available,
        @NotNull(message = "error.refusal.scheduleDateInvalid") String day_of_week,
        String avail_hour,
        String day_of_weekB,
        String avail_hourB) {

    /** @return null if the form has no such date */
    LocalDate start() {
        return date(syear, smonth, sday);
    }

    /** @return null if the form has no such date */
    LocalDate end() {
        return date(eyear, emonth, eday);
    }

    @AssertTrue(message = "error.refusal.scheduleDateInvalid")
    public boolean isComplete() {
        LocalDate start = start();
        LocalDate end = end();
        return StringUtils.isNotBlank(available) && day_of_week != null && start != null && end != null
                && !end.isBefore(start);
    }

    RscheduleBean rule(String creator) {
        String days = "checked".equals(alternate) ? day_of_week + "|" + day_of_weekB : day_of_week;
        return new RscheduleBean(provider_no, start().toString(), end().toString(), available, days, avail_hourB, avail_hour,
                creator);
    }

    private static LocalDate date(Integer year, Integer month, Integer day) {
        if (year == null || month == null || day == null) {
            return null;
        }
        try {
            return LocalDate.of(year, month, day);
        } catch (DateTimeException noSuchDay) {
            return null;
        }
    }
}

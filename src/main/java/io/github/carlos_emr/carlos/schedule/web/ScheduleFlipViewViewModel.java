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
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/schedule/scheduleflipview.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.schedule.web;

import java.util.List;

/**
 * View model for the multi-week provider availability grid ({@code scheduleflipview.jsp}).
 *
 * @param providerNo            active provider number
 * @param demographicNo         optional patient carried across navigation (empty when none)
 * @param originalPage          preserved {@code originalpage} parameter for provider switches and month links
 * @param startDateParam        preserved {@code startDate} parameter (empty when omitted on the request)
 * @param multisites            {@code true} when multisite scheduling is enabled
 * @param prevMonthUrl          address for the previous-month links
 * @param nextMonthUrl          address for the next-month links
 * @param changeProviderBaseUrl base {@code /schedule/FlipView} address
 * @param addAppointmentBaseUrl base {@code /appointment/addappointment} address
 * @param dayPageUrl            address for the Day Page link
 * @param providers             provider selector entries with the active provider first
 * @param hourHeaders           column headers across the configured display hours
 * @param days                  31 daily schedule rows
 * @since 2026-12-31
 */
public record ScheduleFlipViewViewModel(
        String providerNo,
        String demographicNo,
        String originalPage,
        String startDateParam,
        boolean multisites,
        String prevMonthUrl,
        String nextMonthUrl,
        String changeProviderBaseUrl,
        String addAppointmentBaseUrl,
        String dayPageUrl,
        List<ProviderOption> providers,
        List<String> hourHeaders,
        List<DayRow> days) {

    /** Creates a view model with immutable copies of option, header, and day lists. */
    public ScheduleFlipViewViewModel {
        providers = List.copyOf(providers);
        hourHeaders = List.copyOf(hourHeaders);
        days = List.copyOf(days);
    }

    /**
     * One entry in the provider selector.
     *
     * @param providerNo provider identifier
     * @param label      abbreviated provider display name
     * @param selected   {@code true} for the currently shown provider
     */
    public record ProviderOption(String providerNo, String label, boolean selected) {
    }

    /**
     * One row (one calendar day) in the availability grid.
     *
     * @param rowColor      row background color
     * @param siteColor     validated CSS color for the site badge in multisite mode
     * @param siteShortName short site label in multisite mode
     * @param dayUrl        address opening the day sheet for this date
     * @param dateLabel     localized date text
     * @param slots         time-slot cells across the display window
     */
    public record DayRow(String rowColor, String siteColor, String siteShortName, String dayUrl,
                         String dateLabel, List<Slot> slots) {

        /** Creates a day row with an immutable copy of its slots. */
        public DayRow {
            slots = List.copyOf(slots);
        }
    }

    /**
     * One bookable time-slot cell in the grid.
     *
     * @param bgColor      cell background color, or empty when unstyled
     * @param title        tooltip text ({@code H:mm})
     * @param year         booking year
     * @param month        booking month (1-12)
     * @param day          booking day of month
     * @param startTime    formatted start time ({@code HH:mm})
     * @param endTime      formatted end time ({@code H:m}, matching legacy popup argument)
     * @param duration     template code duration
     * @param confirm      booking confirmation mode ({@code Yes}, {@code Day}, {@code Wk}, {@code Onc}, etc.)
     * @param allowDay     {@code Yes} or {@code No} for same-day booking check
     * @param allowWeek    {@code Yes} or {@code No} for same-week booking check
     * @param codeLabel    slot character ({@code -}, {@code |}, {@code ||}, or template code)
     * @param emptyCode    {@code true} when the slot has no scheduled template code
     * @param bookingsText number of active bookings in this slot, or empty when zero
     * @param bookingLimit booking limit for the template code, or empty when absent
     */
    public record Slot(String bgColor, String title, int year, int month, int day, String startTime,
                       String endTime, String duration, String confirm, String allowDay, String allowWeek,
                       String codeLabel, boolean emptyCode, String bookingsText, String bookingLimit) {
    }
}

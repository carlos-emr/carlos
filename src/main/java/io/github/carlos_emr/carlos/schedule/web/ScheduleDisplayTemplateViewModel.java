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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/schedule/scheduleDisplayTemplate.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.schedule.web;

import java.util.List;

/**
 * View model for the schedule template preview fragment ({@code scheduleDisplayTemplate.jsp}).
 *
 * @param slots immutable list of rendered time slots within the provider's display hours
 * @since 2026-12-31
 */
public record ScheduleDisplayTemplateViewModel(List<Slot> slots) {

    /** Creates a view model with an immutable copy of the slot list. */
    public ScheduleDisplayTemplateViewModel {
        slots = List.copyOf(slots);
    }

    /**
     * One rendered slot row in the preview table.
     *
     * @param timeLabel       formatted slot time ({@code HH:mm})
     * @param hourRow         {@code true} when the slot falls on the top of an hour
     * @param backgroundColor slot cell background color
     * @param textColor       slot cell foreground text color
     * @param description     template code description for the cell tooltip
     * @param code            single-character template code
     */
    public record Slot(String timeLabel, boolean hourRow, String backgroundColor, String textColor,
                       String description, String code) {
    }
}

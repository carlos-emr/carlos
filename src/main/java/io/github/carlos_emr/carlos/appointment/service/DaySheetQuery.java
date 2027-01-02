/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.appointment.service;

import java.time.LocalDate;
import java.util.Set;

/**
 * Which appointments a day sheet lists, and in which order.
 *
 * @param provider the number of a provider, {@value #GROUP} with the name of a group, or {@value #EVERYBODY}
 * @param start the first day, tomorrow without one
 * @param end the last day, which counts only for a list of all appointments
 * @param fromHour the hour from which the appointments begin, as it was sent
 * @param untilHour the hour before which they end, as it was sent
 * @param sort the column by which they are sorted
 * @param nonRosteredOnly whether rostered patients are left out
 * @param newOnly whether only new appointments are listed
 */
public record DaySheetQuery(String provider, String start, String end, String fromHour, String untilHour, String sort,
                            boolean nonRosteredOnly, boolean newOnly) {
    private static final String GROUP = "_grp_";
    private static final String EVERYBODY = "*";
    /** A sort key becomes a name in the SQL, so only the columns of the page count. */
    private static final Set<String> SORTS =
            Set.of("start_time", "name", "phone", "sex", "hin", "ver", "chart_no", "roster_status");

    public DaySheetQuery {
        start = start == null ? LocalDate.now().plusDays(1).toString() : start;
        end = end == null ? "" : end;
        sort = sort != null && SORTS.contains(sort) ? sort : "start_time";
    }

    public String fromTime() {
        return fromHour == null ? "00:00:00" : fromHour + ":00:00";
    }

    public String untilTime() {
        return untilHour == null ? "24:00:00" : untilHour + ":00:00";
    }

    /** @return the name of the group, or {@code null} if none was chosen */
    public String group() {
        return provider.startsWith(GROUP) ? provider.substring(GROUP.length()) : null;
    }

    /** @return the number of the provider, or {@code null} for a group and for everybody */
    public String singleProvider() {
        return group() != null || EVERYBODY.equals(provider) ? null : provider;
    }
}

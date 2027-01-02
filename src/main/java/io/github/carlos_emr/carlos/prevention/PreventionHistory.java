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


package io.github.carlos_emr.carlos.prevention;

import java.util.Calendar;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Map;

/**
 * What the chart reads from the records of one prevention: the newest one, its clinical date, and whether the
 * dates are exact enough to be shown.
 *
 * @since 2026-12-29
 */
public final class PreventionHistory {

    private PreventionHistory() {
    }

    /**
     * Selects the newest clinical date across primary and merged histories, breaking ties by ID.
     * Undated records sort before dated records; an undated row never borrows another row's date.
     *
     * @param records the combined prevention history
     * @return the newest record, or null for an empty history
     */
    public static Map<String, Object> newestPrevention(List<Map<String, Object>> records) {
        if (hasUncertainTiming(records)) {
            throw new io.github.carlos_emr.carlos.prevention.dto.PreventionDatePrecisionException();
        }
        Comparator<Map<String, Object>> order = Comparator.comparing(
                PreventionHistory::preventionDate, Comparator.nullsFirst(Comparator.naturalOrder()));
        return records.stream().max(order.thenComparingLong(record -> Long.parseLong(record.get("id").toString())))
                .orElse(null);
    }

    /**
     * Whether any record is a CDS import whose date is not exact, so no row may show a date or
     * status for it. Shared with the ChartSpace Preventions block, which must apply the same rule.
     *
     * @param records the combined prevention history
     * @return {@code true} when the history's timing needs review
     */
    public static boolean hasUncertainTiming(List<Map<String, Object>> records) {
        return records.stream().anyMatch(row -> Boolean.TRUE.equals(row.get("cds_imported")) && row.get("prevention_date_info")
                instanceof io.github.carlos_emr.carlos.prevention.dto.PreventionDateDTO date && !date.isExact());
    }

    /** Returns the clinical date from either legacy date representation, or null if it is absent. */
    public static Date preventionDate(Map<String, Object> record) {
        Object value = record.get("prevention_date_asDate");
        if (value instanceof Date date) {
            return date;
        }
        if (value instanceof Calendar calendar) {
            return calendar.getTime();
        }
        return null;
    }
}

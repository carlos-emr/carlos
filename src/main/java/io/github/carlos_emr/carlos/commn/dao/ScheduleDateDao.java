/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.commn.model.ScheduleDate;

public interface ScheduleDateDao extends AbstractDao<ScheduleDate> {
    /** Returns the active day with highest priority (manual c before generated b/a), newest ID for ties. */
    ScheduleDate findByProviderNoAndDate(String providerNo, Date date);

    /** A provider day whose highest-priority active schedule is available. */
    record AvailableDay(String providerNo, Date date) { }

    /** Applies the same priority and tie break as findByProviderNoAndDate to an inclusive range. */
    List<AvailableDay> findAvailableDays(Date start, Date end, List<String> providerNos);

    /**
     * Locks the provider's row ({@code select ... for update}) until the current transaction ends,
     * so that schedule override changes for one provider run one at a time.
     *
     * <p>The provider row exists before the provider's first override, so it serializes even the
     * first insert for a date, which no lock on the {@code scheduledate} rows could (#5297).</p>
     *
     * @param providerNo the provider whose schedule is about to change
     * @return whether the provider exists
     */
    boolean lockProviderForScheduleChange(String providerNo);

    /**
     * Every active override of the provider for the date, oldest first, read with a write lock.
     * Normally there is at most one, but a date can hold more from before the replacement was
     * serialized.
     */
    List<ScheduleDate> findActiveForUpdate(String providerNo, Date date);

    /** Rule-made rows to retire and active custom overrides to preserve during generation. */
    List<ScheduleDate> findRuleDaysForUpdate(String providerNo, Date from, Date through);

    List<ScheduleDate> findByProviderPriorityAndDateRange(String providerNo, char priority, Date date, Date date2);

    List<ScheduleDate> findByProviderAndDateRange(String providerNo, Date date, Date date2);

    List<ScheduleDate> search_scheduledate_c(String providerNo);

    List<ScheduleDate> search_numgrpscheduledate(String myGroupNo, Date sDate);

    List<Object[]> search_appttimecode(Date sDate, String providerNo);

    /** A matching timecode, keyed by the scheduled provider even for a public template. */
    record TemplateTimecode(String providerNo, Date date, String timecode) { }

    /** All matches of search_appttimecode for one provider batch and an inclusive date range. */
    List<TemplateTimecode> findTemplateTimecodes(Date start, Date end, List<String> providerNos);

    List<ScheduleDate> search_scheduledate_teamp(Date date, Date date2, Character status, List<String> providerNos);

    List<ScheduleDate> search_scheduledate_datep(Date date, Date date2, Character status);

    List<ScheduleDate> findByProviderStartDateAndPriority(String providerNo, Date apptDate, String priority);
}

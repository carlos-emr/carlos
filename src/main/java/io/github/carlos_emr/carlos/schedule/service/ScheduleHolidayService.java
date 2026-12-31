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

import io.github.carlos_emr.carlos.commn.dao.ScheduleHolidayDao;
import io.github.carlos_emr.carlos.commn.model.ScheduleHoliday;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The holidays of the clinic: at most one for each day. */
@Service
public class ScheduleHolidayService {
    private final ScheduleHolidayDao holidays;

    public ScheduleHolidayService(ScheduleHolidayDao holidays) {
        this.holidays = holidays;
    }

    /** The names of all holidays by their day. */
    @Transactional(readOnly = true)
    public Map<LocalDate, String> names() {
        return holidays.findAll().stream().collect(Collectors.toMap(
                holiday -> LocalDate.parse(ConversionUtils.toDateString(holiday.getId())),
                holiday -> StringUtils.defaultString(holiday.getHolidayName())));
    }

    /** Gives each of the days this name. */
    @Transactional
    public void save(List<LocalDate> days, String name) {
        for (LocalDate day : days) {
            ScheduleHoliday stored = holidays.find(Date.valueOf(day));
            ScheduleHoliday holiday = stored == null ? new ScheduleHoliday() : stored;
            holiday.setHolidayName(name);
            if (stored == null) {
                holiday.setId(Date.valueOf(day));
                holidays.persist(holiday);
            } else {
                holidays.merge(holiday);
            }
        }
    }

    @Transactional
    public void delete(List<LocalDate> days) {
        days.forEach(day -> holidays.remove(Date.valueOf(day)));
    }
}

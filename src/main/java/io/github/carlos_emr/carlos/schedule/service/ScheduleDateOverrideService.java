/**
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

import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;
import io.github.carlos_emr.carlos.util.ConversionUtils;

/**
 * Replaces a provider's schedule dates from the date popup and the weekly template editor.
 *
 * <p>The current active override is retired (status {@code D}) and its replacement, if any, is
 * inserted in one transaction. The popup used to retire the current override from the JSP and
 * then validate and insert the replacement as separate DAO calls, so a rejected or failed Save
 * left the date with no override at all (#5297).</p>
 *
 * <p>Changes for one provider are serialized on the provider's row, which exists before the
 * date's first override. Without that, two overlapping Saves for a date with no override both
 * found nothing to retire and both inserted an active override. Every active override for the
 * date is then retired, so a date that already holds two is left with exactly the
 * replacement.</p>
 *
 * @since 2026-11-19
 */
@Service
public class ScheduleDateOverrideService {

    private final ScheduleDateDao scheduleDateDao;

    public ScheduleDateOverrideService(ScheduleDateDao scheduleDateDao) {
        this.scheduleDateDao = scheduleDateDao;
    }

    /**
     * Retires the provider's active overrides for the date and inserts the replacement, atomically
     * and one change per provider at a time.
     *
     * @param providerNo the provider whose schedule is changed
     * @param date the schedule date
     * @param replacement the new active override, or {@code null} to leave the date with none
     * @return {@code false}, with nothing written, when no such provider exists
     */
    @Transactional
    public boolean replaceOverride(String providerNo, Date date, ScheduleDate replacement) {
        if (!scheduleDateDao.lockProviderForScheduleChange(providerNo)) {
            return false;
        }
        // Read under the lock, so a change that committed while this one waited is seen and retired.
        for (ScheduleDate current : scheduleDateDao.findActiveForUpdate(providerNo, date)) {
            current.setStatus('D');
            scheduleDateDao.merge(current);
        }
        if (replacement != null) {
            scheduleDateDao.persist(replacement);
        }
        return true;
    }

    /**
     * Rebuilds the rule-made dates through the later of the old and new end dates. The provider
     * lock and locking read observe every popup Save or Delete that committed before generation.
     * The session's rendering cache can therefore be refreshed independently of these writes.
     *
     * @param providerNo the provider whose template is being applied
     * @param from the first date of the rule
     * @param retireThrough the last date whose old rule-made rows are retired, inclusive
     * @param generatedDays the rule's candidate dates, including those with custom overrides
     * @return whether the provider exists
     */
    @Transactional
    public boolean replaceRuleDays(String providerNo, Date from, Date retireThrough, List<ScheduleDate> generatedDays) {
        if (!lockProviderForChange(providerNo)) {
            return false;
        }
        replaceLockedRuleDays(providerNo, from, retireThrough, generatedDays);
        return true;
    }

    /** The enclosing template transaction holds this same provider lock through its header update. */
    boolean lockProviderForChange(String providerNo) {
        return scheduleDateDao.lockProviderForScheduleChange(providerNo);
    }

    /** Called with the provider row locked: retires every date of the range, whether a rule or a person set it. */
    void retireLockedDays(String providerNo, Date from, Date through) {
        for (ScheduleDate day : scheduleDateDao.findByProviderAndDateRange(providerNo, from, through)) {
            day.setStatus('D');
            scheduleDateDao.merge(day);
        }
    }

    /** Called with the provider row locked by either the bulk date command or the template command. */
    void replaceLockedRuleDays(String providerNo, Date from, Date retireThrough, List<ScheduleDate> generatedDays) {
        Set<String> customDates = new HashSet<>();
        for (ScheduleDate existing : scheduleDateDao.findRuleDaysForUpdate(providerNo, from, retireThrough)) {
            if (existing.getPriority() == 'c') {
                customDates.add(ConversionUtils.toDateString(existing.getDate()));
            } else {
                existing.setStatus('D');
                scheduleDateDao.merge(existing);
            }
        }
        for (ScheduleDate candidate : generatedDays) {
            if (!providerNo.equals(candidate.getProviderNo()) || candidate.getPriority() != 'b'
                    || candidate.getDate().before(from) || candidate.getDate().after(retireThrough)) {
                throw new IllegalArgumentException("Generated schedule day does not belong to the provider's rule range");
            }
            if (!customDates.contains(ConversionUtils.toDateString(candidate.getDate()))) {
                scheduleDateDao.persist(candidate);
            }
        }
    }

    /**
     * The provider's committed active override for the date, so a caller can show the value that
     * won rather than the one it wrote. A custom ({@code c}) override is returned ahead of a
     * rule-made ({@code b}) one.
     *
     * @param providerNo the provider whose schedule is read
     * @param date the schedule date
     * @return the active override, or {@code null} when the date has none
     */
    @Transactional(readOnly = true)
    public ScheduleDate currentOverride(String providerNo, Date date) {
        return scheduleDateDao.findByProviderNoAndDate(providerNo, date);
    }
}

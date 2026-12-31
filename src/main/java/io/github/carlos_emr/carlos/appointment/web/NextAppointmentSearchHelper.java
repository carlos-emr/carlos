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


package io.github.carlos_emr.carlos.appointment.web;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplatePrimaryKey;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleShiftLoader;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleWallClock;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.stereotype.Service;

@Service
public class NextAppointmentSearchHelper {
    public static final int MAX_DAYS_TO_SEARCH = 180;

    private static final Logger logger = MiscUtils.getLogger();

    private final ProviderDao providerDao;
    private final ScheduleDateDao scheduleDateDao;
    private final ScheduleTemplateDao scheduleTemplateDao;
    private final ScheduleTemplateCodeDao scheduleTemplateCodeDao;
    private final OscarAppointmentDao oscarAppointmentDao;

    public NextAppointmentSearchHelper(ProviderDao providerDao, ScheduleDateDao scheduleDateDao,
                                       ScheduleTemplateDao scheduleTemplateDao, ScheduleTemplateCodeDao scheduleTemplateCodeDao,
                                       OscarAppointmentDao oscarAppointmentDao) {
        this.providerDao = providerDao;
        this.scheduleDateDao = scheduleDateDao;
        this.scheduleTemplateDao = scheduleTemplateDao;
        this.scheduleTemplateCodeDao = scheduleTemplateCodeDao;
        this.oscarAppointmentDao = oscarAppointmentDao;
    }

    /**
     * Search against schedule for next appointment.
     * <p>
     * This implementation searches day by day until searchBean.numberOfResults is realized or MAX_DAYS_TO_SEARCH is reached
     *
     * @param searchBean
     */
    public List<NextAppointmentSearchResult> search(NextAppointmentSearchBean searchBean) {
        List<NextAppointmentSearchResult> results = new ArrayList<NextAppointmentSearchResult>();

        Calendar c = Calendar.getInstance();
        int curHour = c.get(Calendar.HOUR_OF_DAY);

        int endTimeHour = Integer.parseInt(searchBean.getEndTimeOfDay());

        //can we search today?
        if ((endTimeHour - curHour) >= 1) {
            results.addAll(searchDay(c.getTime(), true, searchBean));
        }

        //main loop..each from tomorrow onward
        int daysSearched = 0;
        while (daysSearched < MAX_DAYS_TO_SEARCH) {
            c.add(Calendar.DAY_OF_MONTH, 1);
            results.addAll(searchDay(c.getTime(), false, searchBean));
            if (results.size() >= searchBean.getNumResults()) {
                break;
            }
            daysSearched++;
        }


        return results;
    }

    /**
     * Break it up by providers..it doesn't really make sense to search all providers, but could be modified to do groups
     * of providers.
     *
     * @param day
     * @param today
     * @param searchBean
     * @return
     */
    private List<NextAppointmentSearchResult> searchDay(Date day, boolean today, NextAppointmentSearchBean searchBean) {
        List<NextAppointmentSearchResult> results = new ArrayList<NextAppointmentSearchResult>();

        Calendar c = Calendar.getInstance();
        c.setTime(day);
        if (searchBean.getDayOfWeek().length() > 0) {
            if (searchBean.getDayOfWeek().equals("daily")) {
                if (c.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY || c.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) {
                    return results;
                }
            } else {
                if (c.get(Calendar.DAY_OF_WEEK) != Integer.parseInt(searchBean.getDayOfWeek())) {
                    return results;
                }
            }
        }

        if (searchBean.getProviderNo().equals("")) {
            List<Provider> providers = providerDao.getActiveProviders();
            for (Provider p : providers) {
                results.addAll(searchDayProvider(p.getProviderNo(), day, today, searchBean));
                if (results.size() >= searchBean.getNumResults()) {
                    break;
                }
            }
        } else {
            results.addAll(searchDayProvider(searchBean.getProviderNo(), day, today, searchBean));
        }

        return results;
    }

    /**
     * Search by providers and day.
     * <p>
     * 1) load up schedule
     * 2) see what slots are available
     * 3) for each slot, check to see if it's already booked
     * 4) if not, add it to result set.
     *
     * @param providerNo
     * @param day
     * @param today
     * @param searchBean
     * @return
     */
    private List<NextAppointmentSearchResult> searchDayProvider(String providerNo, Date day, boolean today, NextAppointmentSearchBean searchBean) {
        List<NextAppointmentSearchResult> results = new ArrayList<NextAppointmentSearchResult>();
        //load up the schedule
        ScheduleDate sd = scheduleDateDao.findByProviderNoAndDate(providerNo, day);
        if (sd == null) {
            logger.warn("no schedule found for providers " + providerNo + " on day " + day);
            return results;
        }
        // A day marked as not worked keeps its template, but the schedule offers nothing on it.
        if (!ScheduleShiftLoader.available(sd)) {
            return results;
        }
        //we have a schedule..lets check what template to use
        String templateName = sd.getHour();
        ScheduleTemplate template = null;
        if (templateName.startsWith("P:")) {
            template = scheduleTemplateDao.find(new ScheduleTemplatePrimaryKey("Public", templateName));
        } else {
            template = scheduleTemplateDao.find(new ScheduleTemplatePrimaryKey(providerNo, templateName));
        }
        if (template == null) {
            logger.warn("no template found for providers " + providerNo + " and name=" + templateName);
            return results;
        }

        String timecode = template.getTimecode();   //length=96
        int slotsPerHour = (timecode.length() / 24);  //4
        int slotSize = (60 / (timecode.length() / 24)); //15

        //check to see which slots are available between the start/end times - build a map.
        int startHour = Integer.parseInt(searchBean.getStartTimeOfDay());
        int startMin = 0;
        int endHour = Integer.parseInt(searchBean.getEndTimeOfDay());

        if (today) {
            Calendar c = Calendar.getInstance();
            int curHour = c.get(Calendar.HOUR_OF_DAY);
            int curMin = c.get(Calendar.MINUTE);
            if (curHour >= startHour) {
                startHour = curHour;
                startMin = curMin;
            }
        }

        // Load all appointments for this provider on this day ONCE (instead of per-slot)
        List<Appointment> dayAppointments = oscarAppointmentDao.getByProviderAndDay(day, providerNo);

        // Cache the provider lookup (same provider for all slots on this day)
        Provider provider = null;

        // Cache schedule template code lookups by slot character
        Map<Character, ScheduleTemplateCode> templateCodeCache = new HashMap<>();

        for (int x = 0; x < timecode.length(); x++) {
            char slot = timecode.charAt(x);
            int hour = (int) Math.floor(x / slotsPerHour);
            int min = (x % slotsPerHour) * slotSize;
            if ((hour >= startHour) && (hour <= (endHour - 1))) {
                if (hour == startHour && min < startMin) {
                    continue;
                }
                if (slot != '_') {
                    //filter by code
                    if (searchBean.getCode().length() > 0) {
                        if (slot != searchBean.getCode().charAt(0)) {
                            logger.debug("skipping because code doesn't match, slot=" + slot + ",code=" + searchBean.getCode().charAt(0) + ".");
                            continue;
                        }
                    }

                    // Look up duration from the ScheduleTemplateCode for the actual slot code
                    // (e.g. 'A' = 30 min). This gives the correct appointment length even when
                    // not filtering by code. Falls back to slotSize when no template code is defined.
                    int duration = slotSize;
                    if (!templateCodeCache.containsKey(slot)) {
                        templateCodeCache.put(slot, scheduleTemplateCodeDao.getByCode(slot));
                    }
                    ScheduleTemplateCode stc = templateCodeCache.get(slot);
                    if (stc != null && !bookableOn(stc, ScheduleWallClock.localDate(day))) {
                        continue;
                    }
                    if (stc != null && stc.getDuration() != null && !stc.getDuration().isEmpty()) {
                        try {
                            duration = Integer.parseInt(stc.getDuration());
                        } catch (NumberFormatException e) {
                            logger.warn("NextAppointmentSearchHelper: invalid duration '{}' for code '{}'; using slotSize {}", stc.getDuration(), slot, slotSize);
                        }
                    }

                    Calendar cal2 = Calendar.getInstance();
                    cal2.setTime(day);
                    cal2.set(Calendar.HOUR_OF_DAY, hour);
                    cal2.set(Calendar.MINUTE, min);
                    cal2.set(Calendar.SECOND, 0);
                    cal2.set(Calendar.MILLISECOND, 0);
                    if (checkAvailability(cal2.getTime(), duration, dayAppointments)) {
                        NextAppointmentSearchResult result = new NextAppointmentSearchResult();
                        result.setProviderNo(providerNo);
                        if (provider == null) {
                            provider = providerDao.getProvider(providerNo);
                        }
                        result.setProvider(provider);
                        result.setDate(cal2.getTime());
                        result.setDuration(duration);
                        results.add(result);
                    }
                }
            }
        }
        return results;
    }

    /**
     * Whether a slot's code can be booked on a day, by the rule the schedule applies when a slot is
     * clicked: a same-day code on the day itself, a same-week code less than a week ahead. A code
     * that only asks for a confirmation stays bookable, as it is there.
     */
    private static boolean bookableOn(ScheduleTemplateCode code, LocalDate day) {
        LocalDate now = LocalDate.now();
        return switch (code.getConfirm() == null ? "" : code.getConfirm()) {
            case "Day" -> day.equals(now);
            case "Wk" -> day.isBefore(now.plusDays(7));
            default -> true;
        };
    }

    /**
     * Checks whether a time slot is available by comparing against existing appointments.
     *
     * @param date          the proposed appointment start date/time
     * @param duration      the appointment duration in minutes
     * @param appointments  pre-loaded list of existing appointments for this provider/day, with the
     *                      visits of the day before that run past midnight
     * @return true if the slot is available (no overlapping appointments)
     */
    private static boolean checkAvailability(Date date, int duration, List<Appointment> appointments) {
        Calendar cal = Calendar.getInstance();
        cal.setTime(date);
        LocalDateTime startTime = wallClock(cal);
        cal.add(Calendar.MINUTE, (duration - 1));
        LocalDateTime endTime = wallClock(cal);

        for (Appointment a : appointments) {
            ScheduleWallClock.Interval taken = ScheduleWallClock.occupied(startTime.toLocalDate(),
                    ScheduleWallClock.localDate(a.getAppointmentDate()),
                    ScheduleWallClock.localTime(a.getStartTime()), ScheduleWallClock.localTime(a.getEndTime())).orElse(null);
            if (taken == null) { // none of it is on this day
                continue;
            }
            if (endTime.isBefore(taken.start())) {
                continue;
            }
            if (!startTime.isBefore(taken.end())) {
                continue;
            }
            return false;
        }

        return true;
    }

    private static LocalDateTime wallClock(Calendar cal) {
        return LocalDateTime.ofInstant(cal.toInstant(), ZoneId.systemDefault());
    }
}

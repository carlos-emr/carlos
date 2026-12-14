/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.managers;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.AppointmentSearchDao;
import io.github.carlos_emr.carlos.commn.dao.AppointmentStatusDao;
import io.github.carlos_emr.carlos.commn.dao.LookupListDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.AppointmentSearch;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.appointment.search.FilterRegistry;
import io.github.carlos_emr.carlos.appointment.search.SearchConfig;
import io.github.carlos_emr.carlos.appointment.search.TimeSlot;
import io.github.carlos_emr.carlos.appointment.search.AppointmentType;
import io.github.carlos_emr.carlos.appointment.search.FilterDefinition;
import io.github.carlos_emr.carlos.appointment.search.Provider;
import io.github.carlos_emr.carlos.appointment.search.filters.AvailableTimeSlotFilter;
import io.github.carlos_emr.carlos.appointment.search.filters.ExistingAppointmentFilter;
import io.github.carlos_emr.carlos.appointment.search.filters.MultiUnitFilter;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class AppointmentSearchManagerImpl implements AppointmentSearchManager {

    private static Logger logger = MiscUtils.getLogger();

    @Autowired
    private OscarAppointmentDao appointmentDao;
    @Autowired
    private AppointmentStatusDao appointmentStatusDao;
    @Autowired
    private LookupListDao lookupListDao;
    @Autowired
    private SecurityInfoManager securityInfoManager;
    @Autowired
    private AppointmentArchiveDao appointmentArchiveDao;
    @Autowired
    private ScheduleManager scheduleManager;
    @Autowired
    private DemographicManager demographicManager;
    @Autowired
    private AppointmentSearchDao appointmentSearchDao;



    //Right now these two methods return the same but in the future this could be customized based on the demographic
    public List<AppointmentType> getAppointmentTypes(SearchConfig config, Integer demographicNo) {
        if (config == null) {
            return null;
        }
        return config.getAppointmentTypes();
    }

    public List<AppointmentType> getAppointmentTypes(SearchConfig config, String providerNo) {
        if (config == null) {
            return null;
        }
        return config.getAppointmentTypes();
    }


    @Override
    public SearchConfig getProviderSearchConfig(String providerNo) {
        if (providerNo == null || providerNo.isBlank()) {
            return null;
        }
        // SearchConfig and its filters are mutable. Do not share them between
        // requests or keep using stale schedules and keys after configuration edits.
        try {
            return loadConfig(providerNo, appointmentSearchDao.findForProvider(providerNo));
        } catch (Exception e) {
            logger.warn("Appointment search configuration unavailable ({})", e.getClass().getSimpleName());
            return null;
        }
    }

    private static SearchConfig loadConfig(String providerNo, AppointmentSearch stored) throws Exception {
        if (stored == null) return null;
        return SearchConfig.forBooking(providerNo, stored.getFileContents(),
                CarlosProperties.getInstance().getProperty(EncryptionUtils.SECRET_KEY_ENV_VAR));
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(
            isolation = org.springframework.transaction.annotation.Isolation.SERIALIZABLE,
            propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public <T> T withBookingConfig(String providerNo, java.util.function.Function<SearchConfig, T> confirm) {
        if (providerNo == null || providerNo.isBlank()) throw new AppointmentSearchException("Missing provider");
        SearchConfig config;
        try {
            config = loadConfig(providerNo, appointmentSearchDao.lockForBooking(providerNo));
        } catch (Exception failure) {
            throw new AppointmentSearchException("Booking configuration unavailable", failure);
        }
        if (config == null) throw new AppointmentSearchException("Missing booking configuration");
        return confirm.apply(config);
    }

    @Override
    public List<TimeSlot> findAppointment(LoggedInInfo loggedInInfo, SearchConfig config, Integer demographicNo, Long appointmentTypeId, Calendar startDate) {
        List<TimeSlot> appointments = new ArrayList<TimeSlot>();
        Demographic demographic = demographicManager.getDemographic(loggedInInfo, demographicNo);
        String mrp = demographic.getProviderNo();

        Map<Provider, Character[]> providerMap = config.getProvidersForAppointmentType(demographicNo, appointmentTypeId, mrp);

        //need to get Providers for demographic and appt Type.

        //////
        for (int i = 0; i < config.getDaysToSearchAheadLimit(); i++) {
            Calendar calDayToSearch = (Calendar) startDate.clone();
            calDayToSearch.add(Calendar.DAY_OF_YEAR, i);

            /// keep? or change ?  Element searchRecord = recordDateSearched(doc, calDayToSearch,clinic.getTimezone());

            for (Provider provider : providerMap.keySet()) {
                DayWorkSchedule dayWorkSchedule = scheduleManager.getDayWorkSchedule(provider.getProviderNo(), calDayToSearch);

                /// keep? or change ? Element searchedProviderRecord = recordProviderSearched(doc,searchRecord,providers.getProviderNo(),dayWorkScheduleTransfer, providerMap.get(providers));


                if (dayWorkSchedule == null || dayWorkSchedule.isHoliday()
                        || dayWorkSchedule.getTimeSlots().isEmpty()) continue;
                // The filters have no caller context. Audit the provider day here, before checking occupancy.
                LogAction.addLogSynchronous(loggedInInfo, "AppointmentSearchManager.findAppointment",
                        "providerNo=" + LogSafe.sanitize(provider.getProviderNo()) + ", date=" + calDayToSearch.getTime());

                List<TimeSlot> eligible = AppointmentSearchManager.getAllowedTimesByType(
                        dayWorkSchedule, providerMap.get(provider), provider.getProviderNo());
                List<TimeSlot> providerAppointments = eligible;
                BitSet occupied = null;
                List<FilterDefinition> filterClassNames = provider.getFilter();
                if (filterClassNames == null || filterClassNames.isEmpty()) {
                    filterClassNames = config.getFilter();
                }
                if (filterClassNames != null) {
                    for (FilterDefinition className : filterClassNames) {
                        String filterClassName = className.getFilterClassName();
                        if (!FilterRegistry.isKnown(filterClassName)) {
                            String sanitizedName = LogSafe.sanitize(filterClassName);
                            logger.error("Unknown AvailableTimeSlotFilter key in search configuration: {}",
                                    sanitizedName);
                            throw new AppointmentSearchManager.AppointmentSearchException(
                                    "Unknown AvailableTimeSlotFilter key: " + sanitizedName);
                        }
                        AvailableTimeSlotFilter filterClassInstance = FilterRegistry.create(filterClassName);
                        if (filterClassInstance instanceof ExistingAppointmentFilter existing) {
                            if (occupied == null) occupied = occupiedMinutes(provider.getProviderNo(), calDayToSearch);
                            providerAppointments = existing.filterStarts(providerAppointments, occupied);
                        } else if (filterClassInstance instanceof MultiUnitFilter multi) {
                            if (occupied == null) occupied = occupiedMinutes(provider.getProviderNo(), calDayToSearch);
                            BitSet available = freeMinutes(eligible, dayWorkSchedule.requireTimeSlotDurationMin(), occupied);
                            providerAppointments = multi.select(config, mrp, provider.getProviderNo(), appointmentTypeId,
                                    dayWorkSchedule, providerAppointments, (slot, duration) -> fits(slot, duration, available));
                        } else {
                            providerAppointments = filterClassInstance.filterAvailableTimeSlots(config, mrp,
                                    provider.getProviderNo(), appointmentTypeId, dayWorkSchedule, providerAppointments,
                                    calDayToSearch, className.getParams());
                        }
                        if (providerAppointments.size() == 0) {
                            break;
                        }
                    }
                }
                if (providerAppointments.isEmpty()) continue;
                // Filters select possible starts. A visit may use several eligible codes,
                // and an existing visit can occupy minutes between two grid starts.
                if (occupied == null) occupied = occupiedMinutes(provider.getProviderNo(), calDayToSearch);
                BitSet free = freeMinutes(eligible, dayWorkSchedule.requireTimeSlotDurationMin(), occupied);
                for (TimeSlot slot : providerAppointments) {
                    Integer duration = config.getAppointmentDuration(mrp, provider.getProviderNo(), appointmentTypeId, slot.getCode());
                    if (fits(slot, duration, free)) {
                        appointments.add(slot);
                    }
                }
            }
            if (appointments.size() > config.getNumberOfAppointmentOptionsToReturn()) {
                break;
            }
        }
        //////


        Collections.sort(appointments, TimeSlot.getTimeSlotComparator());
        return appointments;
    }

    private static boolean fits(TimeSlot slot, Integer duration, BitSet free) {
        var start = slot.clockStart();
        int minutes = slot.occupiedClockMinutes(duration);
        int first = start.toLocalTime().toSecondOfDay() / 60;
        return free.nextClearBit(first) >= first + minutes
                && !ScheduleManagerImpl.crossesClockGap(start, start.plusMinutes(minutes));
    }

    private BitSet occupiedMinutes(String providerNo, Calendar day) {
        try {
            return scheduleManager.getOccupiedMinutes(providerNo, day.getTime());
        } catch (RuntimeException e) {
            throw new AppointmentSearchException("Unable to check occupied appointment minutes", e);
        }
    }

    private static BitSet freeMinutes(List<TimeSlot> eligible, int slotMinutes, BitSet occupied) {
        BitSet free = new BitSet(24 * 60);
        for (TimeSlot slot : eligible) {
            Calendar start = slot.getAvailableApptTime();
            int minute = start.get(Calendar.HOUR_OF_DAY) * 60 + start.get(Calendar.MINUTE);
            free.set(minute, Math.min(24 * 60, minute + slotMinutes));
        }
        free.andNot(occupied);
        return free;
    }
}

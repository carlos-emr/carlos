/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleWallClock;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Batch-preloads schedule dates, appointments, patient demographics, alerts/notes, active ticklers,
 * prevention warnings, and optional MRP colours for the legacy provider day/week schedule JSP
 * ({@code appointmentprovideradminday.jsp}).
 *
 * <p>Only columns that are actually visible (honouring {@code viewall=0} availability rules) and
 * only appointments that fall within the rendered day/time window and multisite scope are
 * preloaded. Hidden columns and non-overlapping overnight rows are never checked for patient
 * directives or queried for patient data.</p>
 *
 * @since 2026-12-25
 */
@Service
public class LegacyScheduleDayPreloader {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final int BATCH_SIZE = DemographicDao.MAX_SEARCH_RESULT_SIZE;

    private static final Comparator<ScheduleDate> SCHEDULE_DATE_PRECEDENCE = Comparator
            .comparing(ScheduleDate::getPriority)
            .thenComparing(ScheduleDate::getId, Comparator.nullsFirst(Comparator.naturalOrder()));

    private final ScheduleDateDao scheduleDateDao;
    private final OscarAppointmentDao appointmentDao;
    private final DemographicDao demographicDao;
    private final DemographicCustDao demographicCustDao;
    private final TicklerDao ticklerDao;
    private final UserPropertyDAO userPropertyDao;
    private final SecurityInfoManager securityInfoManager;
    private final PreventionManager preventionManager;

    /**
     * Constructs the preloader with its required DAOs and managers.
     *
     * @param scheduleDateDao     ScheduleDateDao schedule day availability DAO
     * @param appointmentDao      OscarAppointmentDao appointment DAO
     * @param demographicDao      DemographicDao patient demographic DAO
     * @param demographicCustDao  DemographicCustDao patient alert/notes DAO
     * @param ticklerDao          TicklerDao active tickler DAO
     * @param userPropertyDao     UserPropertyDAO provider colour property DAO
     * @param securityInfoManager SecurityInfoManager privilege evaluation service
     * @param preventionManager   PreventionManager prevention warning service
     */
    @Autowired
    public LegacyScheduleDayPreloader(ScheduleDateDao scheduleDateDao,
                                      OscarAppointmentDao appointmentDao,
                                      DemographicDao demographicDao,
                                      DemographicCustDao demographicCustDao,
                                      TicklerDao ticklerDao,
                                      UserPropertyDAO userPropertyDao,
                                      SecurityInfoManager securityInfoManager,
                                      PreventionManager preventionManager) {
        this.scheduleDateDao = scheduleDateDao;
        this.appointmentDao = appointmentDao;
        this.demographicDao = demographicDao;
        this.demographicCustDao = demographicCustDao;
        this.ticklerDao = ticklerDao;
        this.userPropertyDao = userPropertyDao;
        this.securityInfoManager = securityInfoManager;
        this.preventionManager = preventionManager;
    }

    /**
     * Preloads all data needed to render the visible columns of the legacy schedule view.
     *
     * @param loggedInInfo              LoggedInInfo authenticated user context
     * @param candidateColumns          List&lt;ColumnRequest&gt; candidate (provider, date) columns in display order
     * @param meProviderIndex           int index of the logged-in provider in {@code curProvider_no}, or {@code -1}
     * @param hideUnavailableOthers     boolean {@code true} when {@code viewall} is absent or {@code "0"}
     * @param programId                 Integer optional program ID filter
     * @param startHour                 int first displayed schedule hour (inclusive)
     * @param endHour                   int last displayed schedule hour (inclusive)
     * @param multisites                boolean whether multisite mode is enabled
     * @param selectedSite              String active selected site name, or {@code null}
     * @param currentSiteMap            Map&lt;String, String&gt; sites offered to the current user
     * @param preventionWarningDisabled boolean whether prevention stop-sign warnings are disabled
     * @param loadDoctorColors          boolean whether MRP provider colours are shown in this view
     * @return PreloadedSchedule immutable snapshot of batched schedule data
     */
    public PreloadedSchedule preload(LoggedInInfo loggedInInfo,
                                     List<ColumnRequest> candidateColumns,
                                     int meProviderIndex,
                                     boolean hideUnavailableOthers,
                                     Integer programId,
                                     int startHour,
                                     int endHour,
                                     boolean multisites,
                                     String selectedSite,
                                     Map<String, String> currentSiteMap,
                                     boolean preventionWarningDisabled,
                                     boolean loadDoctorColors) {
        if (candidateColumns == null || candidateColumns.isEmpty()) {
            return PreloadedSchedule.empty();
        }

        Map<ColumnKey, ScheduleDate> scheduleDates = loadScheduleDates(candidateColumns);

        Set<ColumnKey> visibleColumns = new LinkedHashSet<>();
        Set<String> visibleProviders = new LinkedHashSet<>();
        LocalDate minVisibleDate = null;
        LocalDate maxVisibleDate = null;
        for (ColumnRequest col : candidateColumns) {
            if (col.providerNo() == null || col.date() == null) {
                continue;
            }
            ColumnKey key = col.key();
            ScheduleDate sd = scheduleDates.get(key);
            boolean hidden = hideUnavailableOthers
                    && (sd == null || "0".equals(String.valueOf(sd.getAvailable())))
                    && col.providerIndex() != meProviderIndex;
            if (!hidden) {
                visibleColumns.add(key);
                visibleProviders.add(col.providerNo());
                if (minVisibleDate == null || col.date().isBefore(minVisibleDate)) {
                    minVisibleDate = col.date();
                }
                if (maxVisibleDate == null || col.date().isAfter(maxVisibleDate)) {
                    maxVisibleDate = col.date();
                }
            }
        }

        if (visibleColumns.isEmpty() || minVisibleDate == null) {
            return new PreloadedSchedule(scheduleDates, Map.of(), Set.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of());
        }

        List<Appointment> rangeAppointments = appointmentDao.findByProvidersAndDateRange(
                visibleProviders,
                ScheduleWallClock.date(minVisibleDate),
                ScheduleWallClock.date(maxVisibleDate),
                programId,
                null);
        Map<ColumnKey, List<Appointment>> appointmentsByColumn = bucketAppointments(rangeAppointments, visibleColumns);

        int minMinute = startHour * 60;
        int maxMinute = (endHour + 1) * 60 - 1;
        Set<Integer> displayedDemographicNos = new LinkedHashSet<>();
        boolean hasUnassignedDisplayed = false;
        LocalDate maxDisplayedDate = null;

        for (ColumnKey colKey : visibleColumns) {
            List<Appointment> colAppts = appointmentsByColumn.getOrDefault(colKey, List.of());
            for (Appointment appt : colAppts) {
                if (!isAppointmentDisplayed(appt, colKey.date(), minMinute, maxMinute, multisites, selectedSite, currentSiteMap)) {
                    continue;
                }
                if (maxDisplayedDate == null || colKey.date().isAfter(maxDisplayedDate)) {
                    maxDisplayedDate = colKey.date();
                }
                int demoNo = appt.getDemographicNo();
                if (demoNo > 0) {
                    displayedDemographicNos.add(demoNo);
                } else if (demoNo == 0) {
                    hasUnassignedDisplayed = true;
                }
            }
        }

        // Keep the occupied time of restricted visits, but never read those patients' details.
        // Discovery uses a single read-only policy evaluation and must not lock the viewer's session.
        Set<Integer> readablePatients = displayedDemographicNos.isEmpty() ? Set.of()
                : securityInfoManager.getReadableDemographicIds(loggedInInfo, displayedDemographicNos);
        Map<Integer, Demographic> demographics = loadDemographics(readablePatients);
        Map<Integer, DemographicCust> demographicCusts = loadDemographicCusts(loggedInInfo, readablePatients, hasUnassignedDisplayed);
        Map<Integer, List<Tickler>> ticklersByDemo = loadTicklers(
                loggedInInfo, readablePatients, hasUnassignedDisplayed, maxDisplayedDate);
        Map<Integer, Optional<String>> preventionWarnings = preventionWarningDisabled
                ? Map.of()
                : loadPreventionWarnings(demographics);
        Map<String, String> doctorColors = loadDoctorColors
                ? loadDoctorColors(demographics.values())
                : Map.of();

        return new PreloadedSchedule(
                scheduleDates,
                appointmentsByColumn,
                Set.copyOf(readablePatients),
                demographics,
                demographicCusts,
                ticklersByDemo,
                preventionWarnings,
                doctorColors);
    }

    private Map<ColumnKey, ScheduleDate> loadScheduleDates(List<ColumnRequest> columns) {
        Set<String> providerSet = new LinkedHashSet<>();
        LocalDate minDate = null;
        LocalDate maxDate = null;
        for (ColumnRequest col : columns) {
            if (col.providerNo() != null) {
                providerSet.add(col.providerNo());
            }
            if (col.date() != null) {
                if (minDate == null || col.date().isBefore(minDate)) {
                    minDate = col.date();
                }
                if (maxDate == null || col.date().isAfter(maxDate)) {
                    maxDate = col.date();
                }
            }
        }
        if (providerSet.isEmpty() || minDate == null) {
            return Map.of();
        }
        List<String> providers = new ArrayList<>(providerSet);
        Date start = ScheduleWallClock.date(minDate);
        Date end = ScheduleWallClock.date(maxDate);
        Map<ColumnKey, ScheduleDate> byColumn = new HashMap<>();
        for (int offset = 0; offset < providers.size(); offset += BATCH_SIZE) {
            List<String> chunk = providers.subList(offset, Math.min(providers.size(), offset + BATCH_SIZE));
            List<ScheduleDate> rows = scheduleDateDao.search_scheduledate_teamp(start, end, 'A', chunk);
            if (rows == null) {
                continue;
            }
            for (ScheduleDate row : rows) {
                LocalDate date = ScheduleWallClock.localDate(row.getDate());
                if (date == null || row.getProviderNo() == null) {
                    continue;
                }
                byColumn.merge(new ColumnKey(row.getProviderNo(), date), row,
                        (kept, candidate) -> SCHEDULE_DATE_PRECEDENCE.compare(candidate, kept) > 0 ? candidate : kept);
            }
        }
        return byColumn;
    }

    private static Map<ColumnKey, List<Appointment>> bucketAppointments(List<Appointment> rangeAppointments,
                                                                        Set<ColumnKey> visibleColumns) {
        Map<ColumnKey, List<Appointment>> byColumn = new HashMap<>();
        if (rangeAppointments == null || rangeAppointments.isEmpty()) {
            return byColumn;
        }
        for (Appointment appt : rangeAppointments) {
            if (appt == null || appt.getProviderNo() == null) {
                continue;
            }
            LocalDate visitDate = ScheduleWallClock.localDate(appt.getAppointmentDate());
            if (visitDate == null) {
                continue;
            }
            LocalTime startTime = ScheduleWallClock.localTime(appt.getStartTime());
            LocalTime endTime = ScheduleWallClock.localTime(appt.getEndTime());

            ColumnKey sameDay = new ColumnKey(appt.getProviderNo(), visitDate);
            if (visibleColumns.contains(sameDay)
                    && ScheduleWallClock.occupied(visitDate, visitDate, startTime, endTime).isPresent()) {
                byColumn.computeIfAbsent(sameDay, k -> new ArrayList<>()).add(appt);
            }

            LocalDate followingDay = visitDate.plusDays(1);
            ColumnKey nextDay = new ColumnKey(appt.getProviderNo(), followingDay);
            if (visibleColumns.contains(nextDay)
                    && ScheduleWallClock.occupied(followingDay, visitDate, startTime, endTime).isPresent()) {
                byColumn.computeIfAbsent(nextDay, k -> new ArrayList<>()).add(appt);
            }
        }
        return byColumn;
    }

    private static boolean isAppointmentDisplayed(Appointment appt,
                                                  LocalDate shownDate,
                                                  int minMinute,
                                                  int maxMinute,
                                                  boolean multisites,
                                                  String selectedSite,
                                                  Map<String, String> currentSiteMap) {
        LocalDate visitDate = ScheduleWallClock.localDate(appt.getAppointmentDate());
        ScheduleWallClock.Interval taken = ScheduleWallClock.occupied(
                shownDate,
                visitDate,
                ScheduleWallClock.localTime(appt.getStartTime()),
                ScheduleWallClock.localTime(appt.getEndTime())).orElse(null);
        if (taken == null || taken.lastMinute() < minMinute || taken.firstMinute() > maxMinute) {
            return false;
        }
        if (!multisites) {
            return true;
        }
        String sitename = appt.getLocation() != null ? appt.getLocation().trim() : "";
        return (selectedSite == null && currentSiteMap != null && currentSiteMap.get(sitename) != null)
                || sitename.equals(selectedSite);
    }

    private Map<Integer, Demographic> loadDemographics(Set<Integer> readablePatients) {
        if (readablePatients.isEmpty()) {
            return Map.of();
        }

        List<Integer> ids = new ArrayList<>(readablePatients);
        Map<Integer, Demographic> demographics = new HashMap<>(ids.size());
        for (int offset = 0; offset < ids.size(); offset += BATCH_SIZE) {
            List<Demographic> chunk = demographicDao.getDemographics(
                    ids.subList(offset, Math.min(ids.size(), offset + BATCH_SIZE)));
            if (chunk != null) {
                for (Demographic demo : chunk) {
                    if (demo != null && demo.getDemographicNo() != null) {
                        demographics.put(demo.getDemographicNo(), demo);
                    }
                }
            }
        }
        return demographics;
    }

    private Map<Integer, DemographicCust> loadDemographicCusts(LoggedInInfo loggedInInfo,
                                                               Set<Integer> readablePatients,
                                                               boolean hasUnassignedDisplayed) {
        // As in DemographicManager.getDemographicCust, patient-specific access alone is insufficient.
        if ((readablePatients.isEmpty() && !hasUnassignedDisplayed)
                || !securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, "_demographic", SecurityInfoManager.READ, null)) {
            return Map.of();
        }
        Map<Integer, DemographicCust> custs = new HashMap<>();
        if (!readablePatients.isEmpty()) {
            Map<Integer, DemographicCust> batch = demographicCustDao.findByDemographicNos(readablePatients);
            if (batch != null) {
                custs.putAll(batch);
            }
        }
        if (hasUnassignedDisplayed) {
            DemographicCust unassigned = demographicCustDao.find(0);
            if (unassigned != null) {
                custs.put(0, unassigned);
            }
        }
        return custs;
    }

    private Map<Integer, List<Tickler>> loadTicklers(LoggedInInfo loggedInInfo,
                                                     Set<Integer> readablePatients,
                                                     boolean hasUnassignedDisplayed,
                                                     LocalDate maxDisplayedDate) {
        if (maxDisplayedDate == null || (readablePatients.isEmpty() && !hasUnassignedDisplayed)) {
            return Map.of();
        }
        List<String> ticklerObjects = new ArrayList<>(readablePatients.size() + 1);
        ticklerObjects.add("_tickler");
        for (Integer demoNo : readablePatients) {
            ticklerObjects.add("_tickler$" + demoNo);
        }
        SecurityInfoManager.PrivilegeSnapshot ticklerAccess = securityInfoManager.readOnlySnapshot(loggedInInfo, ticklerObjects);

        // The legacy tickler search also requires the general right, including for unassigned slots.
        if (!ticklerAccess.hasPrivilege("_tickler", SecurityInfoManager.READ, null)) {
            return Map.of();
        }
        List<Integer> allowedDemos = new ArrayList<>(readablePatients.size());
        for (Integer demoNo : readablePatients) {
            if (ticklerAccess.hasPrivilege("_tickler", SecurityInfoManager.READ, String.valueOf(demoNo))) {
                allowedDemos.add(demoNo);
            }
        }

        Date maxServiceDate = ScheduleWallClock.date(maxDisplayedDate);
        Map<Integer, List<Tickler>> byDemo = new HashMap<>();
        if (!allowedDemos.isEmpty()) {
            Map<Integer, List<Tickler>> batch = ticklerDao.findActiveByDemographicNosAndDate(allowedDemos, maxServiceDate);
            if (batch != null) {
                byDemo.putAll(batch);
            }
        }
        if (hasUnassignedDisplayed) {
            List<Tickler> unassigned = ticklerDao.search_tickler(0, maxServiceDate);
            if (unassigned != null && !unassigned.isEmpty()) {
                byDemo.put(0, unassigned);
            }
        }
        return byDemo;
    }

    private Map<Integer, Optional<String>> loadPreventionWarnings(Map<Integer, Demographic> demographics) {
        if (demographics.isEmpty()) {
            return Map.of();
        }
        Map<Integer, Optional<String>> warnings = HashMap.newHashMap(demographics.size());
        for (Map.Entry<Integer, Demographic> entry : demographics.entrySet()) {
            Demographic demo = entry.getValue();
            if (demo == null) {
                continue;
            }
            try {
                String warning = preventionManager.getWarnings(demo);
                warnings.put(entry.getKey(), Optional.ofNullable(warning));
            } catch (RuntimeException e) {
                LOGGER.error("Error computing prevention warnings during schedule preload {}", LogSafe.exceptionTrace(e));
                warnings.put(entry.getKey(), Optional.empty());
            }
        }
        return warnings;
    }

    private Map<String, String> loadDoctorColors(Collection<Demographic> demographics) {
        Set<String> mrpSet = new LinkedHashSet<>();
        for (Demographic demo : demographics) {
            if (demo != null && demo.getProviderNo() != null && !demo.getProviderNo().isBlank()) {
                mrpSet.add(demo.getProviderNo());
            }
        }
        if (mrpSet.isEmpty()) {
            return Map.of();
        }
        List<String> mrps = new ArrayList<>(mrpSet);
        Map<String, UserProperty> oldest = new TreeMap<>();
        for (int offset = 0; offset < mrps.size(); offset += BATCH_SIZE) {
            List<String> chunk = mrps.subList(offset, Math.min(mrps.size(), offset + BATCH_SIZE));
            List<UserProperty> rows = userPropertyDao.getAllProperties(UserPropertyDAO.COLOR_PROPERTY, chunk);
            if (rows == null) {
                continue;
            }
            for (UserProperty row : rows) {
                if (row != null && row.getProviderNo() != null && mrpSet.contains(row.getProviderNo())) {
                    oldest.merge(row.getProviderNo(), row, LegacyScheduleDayPreloader::olderProperty);
                }
            }
        }
        Map<String, String> colors = new HashMap<>(oldest.size());
        oldest.forEach((mrp, prop) -> {
            if (prop.getValue() != null) {
                colors.put(mrp, prop.getValue());
            }
        });
        return colors;
    }

    private static UserProperty olderProperty(UserProperty one, UserProperty other) {
        if (one.getId() == null) {
            return other;
        }
        return other.getId() != null && other.getId() < one.getId() ? other : one;
    }

    /**
     * Identifies one rendered schedule column by provider and calendar date.
     *
     * @param providerNo String provider number
     * @param date       LocalDate calendar date shown in the column
     */
    public record ColumnKey(String providerNo, LocalDate date) {
    }

    /**
     * Candidate column submitted by the legacy schedule loop.
     *
     * @param providerIndex int index in {@code curProvider_no}
     * @param providerNo    String provider number
     * @param date          LocalDate calendar date for the column
     */
    public record ColumnRequest(int providerIndex, String providerNo, LocalDate date) {
        /**
         * Returns the {@link ColumnKey} for this request.
         *
         * @return ColumnKey provider and date key
         */
        public ColumnKey key() {
            return new ColumnKey(providerNo, date);
        }
    }

    /**
     * Immutable container of preloaded schedule data for one page render.
     *
     * @param scheduleDates        Map&lt;ColumnKey, ScheduleDate&gt; active schedule dates by column
     * @param appointmentsByColumn Map&lt;ColumnKey, List&lt;Appointment&gt;&gt; bucketed appointments by column
     * @param readablePatients     Set&lt;Integer&gt; displayed patients whose appointments may show identifying details
     * @param demographics         Map&lt;Integer, Demographic&gt; authorized displayed demographics
     * @param demographicCusts     Map&lt;Integer, DemographicCust&gt; alerts and notes by demographic number
     * @param ticklersByDemo       Map&lt;Integer, List&lt;Tickler&gt;&gt; active ticklers up to max displayed date
     * @param preventionWarnings   evaluated patients only. An empty string means none due, an empty Optional means unavailable
     * @param doctorColors         Map&lt;String, String&gt; MRP colour value by provider number
     */
    public record PreloadedSchedule(Map<ColumnKey, ScheduleDate> scheduleDates,
                                    Map<ColumnKey, List<Appointment>> appointmentsByColumn,
                                    Set<Integer> readablePatients,
                                    Map<Integer, Demographic> demographics,
                                    Map<Integer, DemographicCust> demographicCusts,
                                    Map<Integer, List<Tickler>> ticklersByDemo,
                                    Map<Integer, Optional<String>> preventionWarnings,
                                    Map<String, String> doctorColors) {

        /**
         * Returns an empty preloaded schedule snapshot.
         *
         * @return PreloadedSchedule empty snapshot
         */
        public static PreloadedSchedule empty() {
            return new PreloadedSchedule(Map.of(), Map.of(), Set.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of());
        }

        /**
         * Returns the active schedule date row for a provider and calendar date, or {@code null}.
         *
         * @param providerNo String provider number
         * @param date       LocalDate calendar date
         * @return ScheduleDate active row or {@code null}
         */
        public ScheduleDate scheduleDate(String providerNo, LocalDate date) {
            return scheduleDates.get(new ColumnKey(providerNo, date));
        }

        /**
         * Returns the ordered appointments occupying a provider and calendar date column.
         *
         * @param providerNo String provider number
         * @param date       LocalDate calendar date
         * @return List&lt;Appointment&gt; appointments for the column, never {@code null}
         */
        public List<Appointment> appointments(String providerNo, LocalDate date) {
            return appointmentsByColumn.getOrDefault(new ColumnKey(providerNo, date), List.of());
        }

        /**
         * Returns the preloaded authorized {@link Demographic} for a demographic number, or {@code null}.
         *
         * @param demographicNo int demographic number
         * @return Demographic patient record or {@code null}
         */
        public Demographic demographic(int demographicNo) {
            return demographicNo > 0 ? demographics.get(demographicNo) : null;
        }

        /**
         * Returns the preloaded {@link DemographicCust} for a demographic number, or {@code null}.
         *
         * @param demographicNo int demographic number
         * @return DemographicCust alerts/notes record or {@code null}
         */
        public DemographicCust demographicCust(int demographicNo) {
            return demographicCusts.get(demographicNo);
        }

        /**
         * Returns active ticklers for {@code demographicNo} whose {@code serviceDate} is on or before
         * {@code columnEndDate}, preserving descending service-date order.
         *
         * @param demographicNo int demographic number (including {@code 0} for unassigned slots)
         * @param columnEndDate Date inclusive service-date cutoff for the column
         * @return List&lt;Tickler&gt; matching ticklers, never {@code null}
         */
        public List<Tickler> ticklersFor(int demographicNo, Date columnEndDate) {
            List<Tickler> all = ticklersByDemo.get(demographicNo);
            if (all == null || all.isEmpty() || columnEndDate == null) {
                return List.of();
            }
            List<Tickler> filtered = new ArrayList<>(all.size());
            for (Tickler tickler : all) {
                if (tickler != null && tickler.getServiceDate() != null && !tickler.getServiceDate().after(columnEndDate)) {
                    filtered.add(tickler);
                }
            }
            return filtered;
        }

        /**
         * Returns the raw prevention warning text for a demographic number, or {@code ""}.
         *
         * @param demographicNo int demographic number
         * @return String raw warning text, never {@code null}
         */
        public String preventionWarning(int demographicNo) {
            return preventionWarnings.getOrDefault(demographicNo, Optional.empty()).orElse("");
        }

        /**
         * @param demographicNo patient number
         * @return true only when the enabled warning evaluation failed for this patient
         */
        public boolean preventionWarningUnavailable(int demographicNo) {
            return Optional.empty().equals(preventionWarnings.get(demographicNo));
        }

        /**
         * Returns the MRP colour property value for a provider number, or {@code null}.
         *
         * @param providerNo String MRP provider number
         * @return String colour value or {@code null}
         */
        public String doctorColor(String providerNo) {
            return providerNo == null ? null : doctorColors.get(providerNo);
        }
    }
}

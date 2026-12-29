/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;

import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.appointment.service.ScheduleTemplateLoader;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplate;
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
 * <p>Load visits for visible dates (including overnight carry-ins) so the column headings can
 * count visits outside the grid. Only visits in the rendered time window and multisite scope
 * are checked for patient directives and queried for patient data.</p>
 *
 * @since 2026-12-25
 */
@Service
public class LegacyScheduleDayPreloader {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final int BATCH_SIZE = DemographicDao.MAX_SEARCH_RESULT_SIZE;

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
     * @param useTemplatePeriod         boolean whether the template determines the slot length
     * @param everyMin                  int preferred slot length when template mode is off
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
                                     boolean useTemplatePeriod,
                                     int everyMin,
                                     boolean multisites,
                                     String selectedSite,
                                     Map<String, String> currentSiteMap,
                                     boolean preventionWarningDisabled,
                                     boolean loadDoctorColors) {
        if (candidateColumns == null || candidateColumns.isEmpty()) {
            return PreloadedSchedule.empty();
        }

        Set<ColumnKey> available = hideUnavailableOthers ? loadAvailableDays(candidateColumns) : Set.of();

        Map<ColumnKey, String> visible = new LinkedHashMap<>();
        for (ColumnRequest col : candidateColumns) {
            if (col.providerNo() == null || col.date() == null) {
                continue;
            }
            ColumnKey key = col.key();
            if (!hideUnavailableOthers || col.providerIndex() == meProviderIndex || available.contains(key)) {
                visible.putIfAbsent(key, col.providerNo());
            }
        }

        if (visible.isEmpty()) {
            return PreloadedSchedule.empty();
        }

        List<String> providers = visible.values().stream().distinct().toList();
        List<LocalDate> dates = visible.keySet().stream().map(ColumnKey::date).distinct().sorted().toList();
        Map<ColumnKey, ColumnTemplate> templates = loadTemplates(visible, providers,
                ScheduleWallClock.date(dates.getFirst()), ScheduleWallClock.date(dates.getLast()), useTemplatePeriod, everyMin);
        Map<ColumnKey, List<Appointment>> appointmentsByColumn = loadAppointments(providers, dates, visible.keySet(), programId);

        int minMinute = startHour * 60;
        Set<Integer> displayedDemographicNos = new LinkedHashSet<>();
        boolean hasUnassignedDisplayed = false;
        LocalDate maxDisplayedDate = null;

        for (Map.Entry<ColumnKey, ColumnTemplate> column : templates.entrySet()) {
            ColumnKey colKey = column.getKey();
            int endMinute = column.getValue().endDrawnMinute(startHour, endHour);
            if (endMinute <= minMinute) {
                continue;
            }
            List<Appointment> colAppts = appointmentsByColumn.getOrDefault(colKey, List.of());
            for (Appointment appt : colAppts) {
                if (!isAppointmentDisplayed(appt, colKey.date(), minMinute, endMinute, multisites, selectedSite, currentSiteMap)) {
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
        Map<Integer, DemographicCust> demographicCusts;
        boolean patientAlertsUnavailable = false;
        try {
            demographicCusts = loadDemographicCusts(loggedInInfo, readablePatients, hasUnassignedDisplayed);
        } catch (PatientDirectiveException directive) {
            throw directive;
        } catch (RuntimeException failure) {
            LOGGER.error("Unable to load patient alerts for the schedule: {}", LogSafe.exceptionTrace(failure));
            demographicCusts = Map.of();
            patientAlertsUnavailable = true;
        }
        Map<Integer, List<Tickler>> ticklersByDemo;
        boolean ticklersUnavailable = false;
        try {
            ticklersByDemo = loadTicklers(loggedInInfo, readablePatients, hasUnassignedDisplayed, maxDisplayedDate);
        } catch (PatientDirectiveException directive) {
            throw directive;
        } catch (RuntimeException failure) {
            // The snapshot reads the entire policy on its first check. Never use a partial
            // result or report an unreadable batch as a schedule with no reminders.
            LOGGER.error("Unable to load ticklers for the schedule: {}", LogSafe.exceptionTrace(failure));
            ticklersByDemo = Map.of();
            ticklersUnavailable = true;
        }
        Map<Integer, Optional<String>> preventionWarnings = preventionWarningDisabled
                ? Map.of()
                : loadPreventionWarnings(readablePatients, demographics);
        Map<String, String> doctorColors = loadDoctorColors
                ? loadDoctorColors(demographics.values())
                : Map.of();

        return new PreloadedSchedule(
                Map.copyOf(templates),
                appointmentsByColumn,
                Set.copyOf(readablePatients),
                demographics,
                demographicCusts,
                patientAlertsUnavailable,
                ticklersByDemo,
                ticklersUnavailable,
                preventionWarnings,
                doctorColors);
    }

    private Set<ColumnKey> loadAvailableDays(List<ColumnRequest> columns) {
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
            return Set.of();
        }
        List<String> providers = new ArrayList<>(providerSet);
        Date start = ScheduleWallClock.date(minDate);
        Date end = ScheduleWallClock.date(maxDate);
        Set<ColumnKey> available = new LinkedHashSet<>();
        forProviderRows(providers, ids -> scheduleDateDao.findAvailableDays(start, end, ids),
                ScheduleDateDao.AvailableDay::providerNo,
                (provider, row) -> available.add(new ColumnKey(provider, ScheduleWallClock.localDate(row.date()))));
        return available;
    }

    private Map<ColumnKey, ColumnTemplate> loadTemplates(Map<ColumnKey, String> visible, List<String> providers,
                                                         Date start, Date end, boolean useTemplatePeriod, int everyMin) {
        Map<ColumnKey, String> timecodes = new HashMap<>();
        Set<ColumnKey> ambiguous = new LinkedHashSet<>();
        forProviderRows(providers, ids -> scheduleDateDao.findTemplateTimecodes(start, end, ids),
                ScheduleDateDao.TemplateTimecode::providerNo, (provider, row) -> {
            ColumnKey key = new ColumnKey(provider, ScheduleWallClock.localDate(row.date()));
            if (!visible.containsKey(key)) {
                return;
            }
            if (timecodes.containsKey(key) && !Objects.equals(timecodes.get(key), row.timecode())) {
                ambiguous.add(key);
            }
            timecodes.put(key, row.timecode());
        });

        // The old query has no ORDER BY. A bulk query may return conflicting matches
        // in a different order, so only those columns need the original last-row rule.
        ScheduleTemplateLoader legacy = new ScheduleTemplateLoader(scheduleDateDao);
        for (ColumnKey key : ambiguous) {
            List<Object[]> rows = legacy.forColumn(visible.get(key), key.date().toString());
            timecodes.put(key, rows.isEmpty() ? null : ((ScheduleTemplate) rows.getLast()[0]).getTimecode());
        }
        Map<ColumnKey, ColumnTemplate> templates = new LinkedHashMap<>();
        for (ColumnKey key : visible.keySet()) {
            templates.put(key, ColumnTemplate.forSchedule(timecodes.get(key), useTemplatePeriod, everyMin));
        }
        return templates;
    }

    private Map<ColumnKey, List<Appointment>> loadAppointments(List<String> providers, List<LocalDate> dates,
                                                              Set<ColumnKey> visibleColumns, Integer programId) {
        Map<ColumnKey, List<Appointment>> byColumn = new HashMap<>();
        // A group day or an unbroken week takes one range. Each range already includes the
        // preceding day's overnight visits, so a closed day between ranges needs no full read.
        for (int first = 0; first < dates.size();) {
            int last = first;
            while (last + 1 < dates.size() && dates.get(last).plusDays(1).equals(dates.get(last + 1))) {
                last++;
            }
            Date start = ScheduleWallClock.date(dates.get(first));
            Date end = ScheduleWallClock.date(dates.get(last));
            forProviderRows(providers, ids -> appointmentDao.findByProvidersAndDateRange(ids, start, end, programId, null),
                    Appointment::getProviderNo, (provider, appt) -> bucketAppointment(byColumn, visibleColumns, provider, appt));
            first = last + 1;
        }
        return byColumn;
    }

    private static void bucketAppointment(Map<ColumnKey, List<Appointment>> byColumn, Set<ColumnKey> visibleColumns,
                                          String provider, Appointment appt) {
        LocalDate visitDate = ScheduleWallClock.localDate(appt.getAppointmentDate());
        if (visitDate == null) {
            return;
        }
        LocalTime startTime = ScheduleWallClock.localTime(appt.getStartTime());
        LocalTime endTime = ScheduleWallClock.localTime(appt.getEndTime());

        ColumnKey sameDay = new ColumnKey(provider, visitDate);
        if (visibleColumns.contains(sameDay)) {
            byColumn.computeIfAbsent(sameDay, k -> new ArrayList<>()).add(appt);
        }
        LocalDate followingDay = visitDate.plusDays(1);
        ColumnKey nextDay = new ColumnKey(provider, followingDay);
        if (visibleColumns.contains(nextDay)
                && ScheduleWallClock.occupied(followingDay, visitDate, startTime, endTime).isPresent()) {
            byColumn.computeIfAbsent(nextDay, k -> new ArrayList<>()).add(appt);
        }
    }

    private static boolean isAppointmentDisplayed(Appointment appt,
                                                  LocalDate shownDate,
                                                  int minMinute,
                                                  int endMinute,
                                                  boolean multisites,
                                                  String selectedSite,
                                                  Map<String, String> currentSiteMap) {
        LocalDate visitDate = ScheduleWallClock.localDate(appt.getAppointmentDate());
        ScheduleWallClock.Interval taken = ScheduleWallClock.occupied(
                shownDate,
                visitDate,
                ScheduleWallClock.localTime(appt.getStartTime()),
                ScheduleWallClock.localTime(appt.getEndTime())).orElse(null);
        if (taken == null || taken.lastMinute() < minMinute || taken.firstMinute() >= endMinute) {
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
                    if (demo != null && demo.getDemographicNo() != null && readablePatients.contains(demo.getDemographicNo())) {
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
                || !securityInfoManager.hasPrivilegeReadOnlyOrThrow(loggedInInfo, "_demographic", SecurityInfoManager.READ, null)) {
            return Map.of();
        }
        Map<Integer, DemographicCust> custs = new HashMap<>();
        if (!readablePatients.isEmpty()) {
            custs.putAll(demographicCustDao.findByDemographicNos(readablePatients));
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
        if (!ticklerAccess.hasPrivilegeOrThrow("_tickler", SecurityInfoManager.READ, null)) {
            return Map.of();
        }
        List<Integer> allowedDemos = new ArrayList<>(readablePatients.size());
        for (Integer demoNo : readablePatients) {
            if (ticklerAccess.hasPrivilegeOrThrow("_tickler", SecurityInfoManager.READ, String.valueOf(demoNo))) {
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

    private Map<Integer, Optional<String>> loadPreventionWarnings(
            Set<Integer> readablePatients, Map<Integer, Demographic> demographics) {
        if (readablePatients.isEmpty()) {
            return Map.of();
        }
        Map<Integer, Optional<String>> loaded;
        try {
            loaded = demographics.isEmpty() ? Map.of() : preventionManager.getWarningsForPatients(demographics.values());
        } catch (RuntimeException failure) {
            LOGGER.error("Unable to load prevention warnings for the schedule: {}", LogSafe.exceptionTrace(failure));
            loaded = Map.of();
        }
        Map<Integer, Optional<String>> warnings = HashMap.newHashMap(readablePatients.size());
        for (Integer id : readablePatients) {
            // Missing results must never appear to the clinician as a successful no-warning check.
            Optional<String> warning = loaded == null || !demographics.containsKey(id) ? null : loaded.get(id);
            warnings.put(id, warning == null ? Optional.empty() : warning);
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
        Map<String, UserProperty> oldest = new HashMap<>();
        forProviderRows(new ArrayList<>(mrpSet), ids -> userPropertyDao.getAllProperties(UserPropertyDAO.COLOR_PROPERTY, ids),
                UserProperty::getProviderNo,
                (provider, row) -> oldest.merge(providerKey(provider), row, LegacyScheduleDayPreloader::olderProperty));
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

    /** Resolve group headers in picker order, keeping missing names in their original slots. */
    public static String[] providerNames(ProviderDao providers, String[] numbers) {
        List<String> ids = Arrays.stream(numbers).filter(Objects::nonNull).filter(id -> !id.isEmpty()).distinct().toList();
        Map<String, String> names = new HashMap<>();
        forProviderRows(ids, batch -> providers.getProviders(batch.toArray(String[]::new)), Provider::getProviderNo,
                (id, provider) -> names.put(providerKey(id), provider.getFullName()));
        return Arrays.stream(numbers).map(id -> id == null ? null : names.get(providerKey(id))).toArray(String[]::new);
    }

    // A database collation can equate spellings that differ even after case and padding
    // normalization. For one requested provider the database already identified the owner.
    // Otherwise retry only an unmatchable batch, before emitting any of its rows.
    private static <T> void forProviderRows(List<String> providers, Function<List<String>, List<T>> query,
                                            Function<T, String> providerOf, BiConsumer<String, T> consume) {
        // Different spellings in the request can also name one provider (e.g. two
        // patients' MRPs). Resolve non-ASCII IDs independently so one exact result
        // cannot mask a second database-equivalent spelling in the same batch.
        if (providers.size() > 1) {
            var ascii = com.google.common.base.CharMatcher.ascii();
            List<String> ordinary = new ArrayList<>(providers.size());
            for (String id : providers) {
                if (ascii.matchesAllOf(id)) {
                    ordinary.add(id);
                } else {
                    forProviderRows(List.of(id), query, providerOf, consume);
                }
            }
            providers = ordinary;
        }
        for (int offset = 0; offset < providers.size(); offset += BATCH_SIZE) {
            List<String> batch = providers.subList(offset, Math.min(providers.size(), offset + BATCH_SIZE));
            List<T> rows = query.apply(batch);
            if (rows == null || rows.isEmpty()) {
                continue;
            }
            if (batch.size() > 1) {
                Set<String> keys = new LinkedHashSet<>();
                batch.forEach(id -> keys.add(providerKey(id)));
                if (rows.stream().filter(Objects::nonNull).map(providerOf).filter(Objects::nonNull)
                        .anyMatch(id -> !keys.contains(providerKey(id)))) {
                    for (String id : batch) {
                        forProviderRows(List.of(id), query, providerOf, consume);
                    }
                    continue;
                }
            }
            for (T row : rows) {
                if (row != null && providerOf.apply(row) != null) {
                    consume.accept(batch.size() == 1 ? batch.getFirst() : providerOf.apply(row), row);
                }
            }
        }
    }

    // Match case and trailing space variants of legacy provider numbers without
    // changing the original provider number passed to the DAO or shown on screen.
    private static String providerKey(String providerNo) {
        int end = providerNo.length();
        while (end > 0 && providerNo.charAt(end - 1) == ' ') {
            end--;
        }
        return providerNo.substring(0, end).toLowerCase(Locale.ROOT);
    }

    /**
     * Identifies one rendered schedule column by provider and calendar date.
     *
     * @param providerNo String provider number
     * @param date       LocalDate calendar date shown in the column
     */
    public record ColumnKey(String providerNo, LocalDate date) {
        public ColumnKey {
            providerNo = providerKey(providerNo);
        }
    }

    /**
     * Candidate column submitted by the legacy schedule loop.
     *
     * @param providerIndex int index in {@code curProvider_no}
     * @param providerNo    String provider number
     * @param date          LocalDate calendar date for the column
     */
    public record ColumnRequest(int providerIndex, String providerNo, LocalDate date) {
        public ColumnKey key() {
            return new ColumnKey(providerNo, date);
        }
    }

    /**
     * Slot settings shared by patient selection and the JSP for a visible column.
     *
     * @param depth minutes per drawn slot
     * @param timecode template for this provider and day, or null when absent
     */
    public record ColumnTemplate(int depth, String timecode) {
        public ColumnTemplate {
            if (depth <= 0) {
                throw new IllegalArgumentException("Schedule slot length must be positive");
            }
        }

        static ColumnTemplate forSchedule(String timecode, boolean useTemplatePeriod, int everyMin) {
            int period = timecode == null || timecode.isEmpty() ? 15 : Math.max(1, 1440 / timecode.length());
            return new ColumnTemplate(useTemplatePeriod ? period : everyMin, timecode);
        }

        /**
         * @param minute start of the drawn slot, in minutes from midnight
         * @return the template code at this minute, or an empty string without a template
         */
        public String codeAt(int minute) {
            if (timecode == null || timecode.isEmpty()) {
                return "";
            }
            // As in ScheduleTemplateComposer, use the last slice starting on or before
            // this minute. This also works for fractional and sub-minute templates.
            int index = ((minute + 1) * timecode.length() - 1) / 1440;
            return timecode.substring(index, index + 1);
        }

        /**
         * The grid steps from the first hour through the last allowed slot start. For
         * example, 45-minute slots from 08 through hour 17 end at 17:45, exclusive.
         *
         * @param startHour first displayed hour
         * @param endHour last displayed hour
         * @return the first minute after the final drawn slot
         */
        public int endDrawnMinute(int startHour, int endHour) {
            int firstMinute = startHour * 60;
            int lastStart = endHour * 60 + (60 / depth - 1) * depth;
            int slots = Math.floorDiv(lastStart - firstMinute, depth) + 1;
            return firstMinute + slots * depth;
        }
    }

    /**
     * Immutable container of preloaded schedule data for one page render.
     *
     * @param visibleColumns       templates for columns to draw, including the viewer's own when unavailable
     * @param appointmentsByColumn Map&lt;ColumnKey, List&lt;Appointment&gt;&gt; bucketed appointments by column
     * @param readablePatients     Set&lt;Integer&gt; displayed patients whose appointments may show identifying details
     * @param demographics         Map&lt;Integer, Demographic&gt; authorized displayed demographics
     * @param demographicCusts     Map&lt;Integer, DemographicCust&gt; alerts and notes by demographic number
     * @param patientAlertsUnavailable true if alert permissions or notes could not be read
     * @param ticklersByDemo       Map&lt;Integer, List&lt;Tickler&gt;&gt; active ticklers up to max displayed date
     * @param ticklersUnavailable  true if tickler permissions or notes could not be read
     * @param preventionWarnings   evaluated patients only. An empty string means none due, an empty Optional means unavailable
     * @param doctorColors         Map&lt;String, String&gt; MRP colour value by provider number
     */
    public record PreloadedSchedule(Map<ColumnKey, ColumnTemplate> visibleColumns,
                                    Map<ColumnKey, List<Appointment>> appointmentsByColumn,
                                    Set<Integer> readablePatients,
                                    Map<Integer, Demographic> demographics,
                                    Map<Integer, DemographicCust> demographicCusts,
                                    boolean patientAlertsUnavailable,
                                    Map<Integer, List<Tickler>> ticklersByDemo,
                                    boolean ticklersUnavailable,
                                    Map<Integer, Optional<String>> preventionWarnings,
                                    Map<String, String> doctorColors) {

        /**
         * Returns an empty preloaded schedule snapshot.
         *
         * @return PreloadedSchedule empty snapshot
         */
        public static PreloadedSchedule empty() {
            return new PreloadedSchedule(Map.of(), Map.of(), Set.of(), Map.of(), Map.of(),
                    false, Map.of(), false, Map.of(), Map.of());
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
            return providerNo == null ? null : doctorColors.get(providerKey(providerNo));
        }
    }
}

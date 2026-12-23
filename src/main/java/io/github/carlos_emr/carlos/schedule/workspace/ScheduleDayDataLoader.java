/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.IntFunction;

import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.PregnancyFormsDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Loads what the appointment cells of a Schedule Workspace range show about their patients, in
 * batches (#7452). The legacy day page reads each patient, their alert and notes, and their
 * ticklers once per appointment; this reads them once per range: demographics and alerts 500
 * patients a query, ticklers one query per date.
 *
 * <p>Only patients the caller may read are loaded; the caller passes them in, with the read-only
 * privilege snapshot it decided that from, so a tickler or prevention right is answered from the
 * same batch read and looking at a schedule never changes the session's account-lock state. A
 * failure reading an auxiliary source (ticklers, prevention warnings, alerts and notes, the MRP
 * colour, pregnancy forms) does not fail the schedule: the source is left out and its token is added to
 * {@link ScheduleDayData#warnings()}, so the page can say what is missing instead of showing an
 * absence that looks like "no ticklers". Patient demographics are the schedule itself and a
 * failure there propagates.</p>
 *
 * @since 2026-12-21
 */
@Service
public class ScheduleDayDataLoader {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final int BATCH = DemographicDao.MAX_SEARCH_RESULT_SIZE;

    private final DemographicDao demographicDao;
    private final DemographicCustDao demographicCustDao;
    private final TicklerDao ticklerDao;
    private final UserPropertyDAO userPropertyDao;
    private final PreventionManager preventionManager;
    private final IntFunction<String> pregnancyForms;
    private final boolean pregnancyEnabled;

    /**
     * @param demographicDao     patients of the range, read together
     * @param demographicCustDao their notes and alerts
     * @param ticklerDao         their active ticklers
     * @param userPropertyDao    the colours of the patients' own doctors
     * @param preventionManager  their prevention warnings
     */
    @Autowired
    public ScheduleDayDataLoader(DemographicDao demographicDao, DemographicCustDao demographicCustDao,
                                 TicklerDao ticklerDao, UserPropertyDAO userPropertyDao,
                                 PreventionManager preventionManager) {
        this(demographicDao, demographicCustDao, ticklerDao, userPropertyDao, preventionManager,
                ScheduleDayDataLoader::latestPregnancyForm,
                "true".equals(CarlosProperties.getInstance().getProperty("appt_pregnancy")));
    }

    ScheduleDayDataLoader(DemographicDao demographicDao, DemographicCustDao demographicCustDao, TicklerDao ticklerDao,
                          UserPropertyDAO userPropertyDao, PreventionManager preventionManager,
                          IntFunction<String> pregnancyForms, boolean pregnancyEnabled) {
        this.demographicDao = demographicDao;
        this.demographicCustDao = demographicCustDao;
        this.ticklerDao = ticklerDao;
        this.userPropertyDao = userPropertyDao;
        this.preventionManager = preventionManager;
        this.pregnancyForms = pregnancyForms;
        this.pregnancyEnabled = pregnancyEnabled;
    }

    /**
     * @param access         the caller's read-only privilege snapshot for this range, naming
     *                       {@code _tickler} and {@code _prevention}, and each patient's
     *                       {@code _tickler$id} and {@code _prevention$id}
     * @param patients       readable patient numbers (no {@code 0})
     * @param datesByPatient the dates each patient has an appointment on, for their ticklers
     * @param doctorColour   whether to read the patients' MRP colours: the clinic shows them and the
     *                       caller may see them
     * @return the loaded data, never {@code null}
     */
    public ScheduleDayData load(SecurityInfoManager.PrivilegeSnapshot access, Collection<Integer> patients,
                                Map<Integer, Set<LocalDate>> datesByPatient, boolean doctorColour) {
        List<Integer> ids = new ArrayList<>(new LinkedHashSet<>(patients));
        Map<Integer, Demographic> demographics = new HashMap<>();
        for (int offset = 0; offset < ids.size(); offset += BATCH) {
            for (Demographic demographic : demographicDao.getDemographics(
                    ids.subList(offset, Math.min(ids.size(), offset + BATCH)))) {
                demographics.put(demographic.getDemographicNo(), demographic);
            }
        }
        Set<String> warnings = new TreeSet<>();
        Map<Integer, DemographicCust> custom = loadCustom(ids, warnings);
        Map<TicklerKey, List<String>> ticklers = loadTicklers(access, datesByPatient, warnings);
        Map<Integer, String> preventions = loadPreventions(access, demographics, warnings);
        Map<String, String> colours = doctorColour ? loadColours(demographics.values(), warnings) : Map.of();
        Map<Integer, String> pregnancy = loadPregnancy(ids, warnings);
        return new ScheduleDayData(demographics, custom, ticklers, preventions, colours, pregnancy,
                List.copyOf(warnings));
    }

    private Map<Integer, DemographicCust> loadCustom(List<Integer> ids, Set<String> warnings) {
        try {
            Map<Integer, DemographicCust> custom = demographicCustDao.findByDemographicNos(ids);
            return custom == null ? Map.of() : custom;
        } catch (RuntimeException failure) {
            warn("patientAlerts", failure, warnings);
            return Map.of();
        }
    }

    private Map<TicklerKey, List<String>> loadTicklers(SecurityInfoManager.PrivilegeSnapshot access,
                                                       Map<Integer, Set<LocalDate>> datesByPatient,
                                                       Set<String> warnings) {
        if (datesByPatient.isEmpty()) {
            return Map.of();
        }
        Map<TicklerKey, List<String>> ticklers = new HashMap<>();
        try {
            // Read-only: a patient whose ticklers the caller may not read is left out without the
            // account lock a stateful check sets, which a passive poll must never trigger.
            if (!access.hasPrivilege("_tickler", SecurityInfoManager.READ, null)) {
                return Map.of();
            }
            Map<LocalDate, List<Integer>> patientsByDate = new HashMap<>();
            for (Map.Entry<Integer, Set<LocalDate>> patientDates : datesByPatient.entrySet()) {
                // The legacy cell checks _tickler against each patient before reading their ticklers.
                if (access.hasPrivilege("_tickler", SecurityInfoManager.READ, String.valueOf(patientDates.getKey()))) {
                    for (LocalDate date : patientDates.getValue()) {
                        patientsByDate.computeIfAbsent(date, d -> new ArrayList<>()).add(patientDates.getKey());
                    }
                }
            }
            for (Map.Entry<LocalDate, List<Integer>> entry : patientsByDate.entrySet()) {
                Map<Integer, List<Tickler>> found = ticklerDao.findActiveByDemographicNosAndDate(entry.getValue(),
                        ScheduleWallClock.date(entry.getKey()));
                if (found == null) {
                    continue;
                }
                found.forEach((patient, rows) -> {
                    List<String> messages = new ArrayList<>();
                    for (Tickler tickler : rows) {
                        if (tickler.getMessage() != null) {
                            messages.add(tickler.getMessage());
                        }
                    }
                    ticklers.put(new TicklerKey(patient, entry.getKey()), List.copyOf(messages));
                });
            }
        } catch (RuntimeException failure) {
            warn("ticklers", failure, warnings);
            return Map.of();
        }
        return ticklers;
    }

    /**
     * The overdue prevention warnings of the patients whose preventions the caller may read. The
     * legacy cell shows them to anyone who sees the schedule; they are clinical, so here they need
     * {@code _prevention r}, for the patient too, as the prevention pages do. The rights come from the
     * snapshot and the patient from the batch already read, so no patient is looked up again and no
     * stateful check runs.
     */
    private Map<Integer, String> loadPreventions(SecurityInfoManager.PrivilegeSnapshot access,
                                                 Map<Integer, Demographic> demographics, Set<String> warnings) {
        List<Demographic> permitted = new ArrayList<>();
        try {
            if (demographics.isEmpty() || !access.hasPrivilege("_prevention", SecurityInfoManager.READ, null)) {
                return Map.of();
            }
            demographics.forEach((patient, demographic) -> {
                if (access.hasPrivilege("_prevention", SecurityInfoManager.READ, String.valueOf(patient))) {
                    permitted.add(demographic);
                }
            });
            // A clinic that turned preventions off is silent; one whose setting cannot be read says so.
            if (permitted.isEmpty() || preventionManager.isDisabled()) {
                return Map.of();
            }
        } catch (RuntimeException failure) {
            warn("preventions", failure, warnings);
            return Map.of();
        }
        Map<Integer, String> preventions = new HashMap<>();
        for (Demographic demographic : permitted) {
            try {
                String warning = preventionManager.getWarnings(demographic);
                if (warning != null && !warning.isBlank()) {
                    preventions.put(demographic.getDemographicNo(), warning);
                }
            } catch (RuntimeException failure) {
                warn("preventions", failure, warnings);
            }
        }
        return preventions;
    }

    /**
     * Each MRP's colour, read in batches of providers. Where legacy data holds several colour rows
     * for one provider, the oldest wins, as {@link UserPropertyDAO#getProp(String, String)} reads it.
     */
    private Map<String, String> loadColours(Collection<Demographic> demographics, Set<String> warnings) {
        List<String> mrps = new ArrayList<>();
        for (Demographic demographic : demographics) {
            String mrp = demographic.getProviderNo();
            if (mrp != null && !mrp.isBlank() && !mrps.contains(mrp)) {
                mrps.add(mrp);
            }
        }
        Map<String, UserProperty> oldest = new TreeMap<>();
        try {
            for (int offset = 0; offset < mrps.size(); offset += BATCH) {
                List<UserProperty> rows = userPropertyDao.getAllProperties(UserPropertyDAO.COLOR_PROPERTY,
                        mrps.subList(offset, Math.min(mrps.size(), offset + BATCH)));
                for (UserProperty row : rows == null ? List.<UserProperty>of() : rows) {
                    if (row != null && mrps.contains(row.getProviderNo())) {
                        oldest.merge(row.getProviderNo(), row, ScheduleDayDataLoader::older);
                    }
                }
            }
        } catch (RuntimeException failure) {
            warn("doctorColours", failure, warnings);
            return Map.of();
        }
        Map<String, String> colours = new HashMap<>();
        oldest.forEach((mrp, row) -> {
            if (row.getValue() != null) {
                colours.put(mrp, row.getValue());
            }
        });
        return colours;
    }

    private static UserProperty older(UserProperty one, UserProperty other) {
        if (one.getId() == null) {
            return other;
        }
        return other.getId() != null && other.getId() < one.getId() ? other : one;
    }

    private Map<Integer, String> loadPregnancy(List<Integer> ids, Set<String> warnings) {
        if (!pregnancyEnabled) {
            return Map.of();
        }
        Map<Integer, String> forms = new HashMap<>();
        for (Integer patient : ids) {
            try {
                String form = pregnancyForms.apply(patient);
                if (form != null) {
                    forms.put(patient, form);
                }
            } catch (RuntimeException failure) {
                warn("pregnancy", failure, warnings);
            }
        }
        return forms;
    }

    /**
     * The antenatal record the legacy cell links to: the enhanced Ontario record when the patient has
     * one, else the 2005 record, else none.
     */
    static String latestPregnancyForm(int patient) {
        Integer enhanced = PregnancyFormsDao.getLatestFormIdByDemographicNo(patient);
        if (enhanced != null && enhanced > 0) {
            return "ON AR Enhanced";
        }
        Integer ar2005 = PregnancyFormsDao.getLatestAR2005FormIdByDemographicNo(patient);
        return ar2005 != null && ar2005 > 0 ? "AR2005" : null;
    }

    private static void warn(String token, RuntimeException failure, Set<String> warnings) {
        // Class name only: a message could carry a patient identifier.
        LOGGER.warn("Schedule workspace could not load {} ({})", token, failure.getClass().getSimpleName());
        warnings.add(token);
    }

    /**
     * A patient's appointment date, for their ticklers.
     *
     * @param patient the patient number
     * @param date    the appointment date
     */
    public record TicklerKey(int patient, LocalDate date) {
    }

    /**
     * The loaded patient data of a range.
     *
     * @param demographics      readable patients by number
     * @param custom            their alerts and notes by number
     * @param ticklers          active tickler messages due by each appointment date, newest first
     * @param preventions       raw prevention warning text by patient
     * @param doctorColours     MRP colours by provider number
     * @param pregnancyForms    the antenatal record form name by patient
     * @param warnings          tokens of the sources that could not be read
     */
    public record ScheduleDayData(Map<Integer, Demographic> demographics, Map<Integer, DemographicCust> custom,
                                  Map<TicklerKey, List<String>> ticklers, Map<Integer, String> preventions,
                                  Map<String, String> doctorColours, Map<Integer, String> pregnancyForms,
                                  List<String> warnings) {
    }
}

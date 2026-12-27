/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrConsentReportCommand;
import io.github.carlos_emr.carlos.integration.dhdr.dao.DhdrConsentOverrideDao;
import io.github.carlos_emr.carlos.integration.dhdr.dao.DhdrTransactionLogDao;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAuditPage;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentReport;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentReportEntry;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrConsentOverride;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrTransactionLog;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Reads one page of the temporary consent unblock report (OntarioMD DHDR13.02, plan section
 * 11.5): each decision with its blocked search, the user's name and the patient's name and
 * health card number.
 *
 * <p>The decision table holds no names. A last-name filter is turned into the matching patients'
 * numbers first, and when more than {@value #MAX_NAME_MATCHES} patients match, the report asks
 * for a narrower name instead of building a longer list (plan section 9). The blocked searches,
 * users and patients of one page are each read in a single query.</p>
 *
 * @since 2026-12-08
 */
@Service
@Lazy
public class DhdrConsentReportLoader {

    /** Rows on one page of the report. */
    public static final int PAGE_SIZE = 50;

    /** The most patients a last-name filter may match. */
    public static final int MAX_NAME_MATCHES = 500;

    private final DhdrConsentOverrideDao overrideDao;
    private final DhdrTransactionLogDao logDao;
    private final DemographicDao demographicDao;
    private final ProviderDao providerDao;
    private final Clock clock;
    private final ZoneId clinicZone;

    /**
     * @param overrideDao    DhdrConsentOverrideDao the decisions
     * @param logDao         DhdrTransactionLogDao the blocked searches
     * @param demographicDao DemographicDao the patients' names and health card numbers
     * @param providerDao    ProviderDao the users' names
     */
    @Autowired
    public DhdrConsentReportLoader(DhdrConsentOverrideDao overrideDao, DhdrTransactionLogDao logDao,
            DemographicDao demographicDao, ProviderDao providerDao) {
        this(overrideDao, logDao, demographicDao, providerDao, Clock.systemUTC(), ZoneId.systemDefault());
    }

    /**
     * @param overrideDao    DhdrConsentOverrideDao the decisions
     * @param logDao         DhdrTransactionLogDao the blocked searches
     * @param demographicDao DemographicDao the patients' names and health card numbers
     * @param providerDao    ProviderDao the users' names
     * @param clock          Clock the current time, which decides whether an open session has lapsed
     * @param clinicZone     ZoneId the zone whose days the date filters name
     */
    DhdrConsentReportLoader(DhdrConsentOverrideDao overrideDao, DhdrTransactionLogDao logDao,
            DemographicDao demographicDao, ProviderDao providerDao, Clock clock, ZoneId clinicZone) {
        this.overrideDao = Objects.requireNonNull(overrideDao, "overrideDao");
        this.logDao = Objects.requireNonNull(logDao, "logDao");
        this.demographicDao = Objects.requireNonNull(demographicDao, "demographicDao");
        this.providerDao = Objects.requireNonNull(providerDao, "providerDao");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.clinicZone = Objects.requireNonNull(clinicZone, "clinicZone");
    }

    /**
     * @param command DhdrConsentReportCommand the filters and the page wanted
     * @return DhdrConsentReport the page; past the last page, the last page
     */
    @Transactional(readOnly = true)
    public DhdrConsentReport load(DhdrConsentReportCommand command) {
        Objects.requireNonNull(command, "command");
        Collection<Integer> patients = null;
        if (command.demographicNo() != null) {
            // A number names one patient, so a last name given with it is checked against that
            // patient alone. The open-ended name search could stop at MAX_NAME_MATCHES before it
            // reached this patient and ask for a narrower name the number already gives.
            boolean named = command.lastName() == null
                    || demographicDao.isLastNameStartingWith(command.demographicNo(), command.lastName());
            patients = named ? List.of(command.demographicNo()) : List.of();
        } else if (command.lastName() != null) {
            // Patients' names come from the chart; every patient matches whatever the user's domain,
            // and so does a chart merged into another since: its decisions stay under its number.
            List<Demographic> matches = demographicDao.searchDemographicByNameAndStatus(command.lastName(), null,
                    MAX_NAME_MATCHES + 1, 0, null, null, true, false, false);
            if (matches.size() > MAX_NAME_MATCHES) {
                return new DhdrConsentReport(DhdrAuditPage.empty(PAGE_SIZE), true);
            }
            Set<Integer> numbers = new LinkedHashSet<>();
            for (Demographic match : matches) {
                numbers.add(match.getDemographicNo());
            }
            patients = numbers;
        }
        Instant from = command.from() == null ? null : command.from().atStartOfDay(clinicZone).toInstant();
        Instant to = command.to() == null ? null : command.to().plusDays(1).atStartOfDay(clinicZone).toInstant();

        long total = overrideDao.countReport(from, to, patients);
        int page = DhdrAuditPage.clamp(total, command.page(), PAGE_SIZE);
        List<DhdrConsentOverride> decisions = total == 0 ? List.of()
                : overrideDao.findReport(from, to, patients, page * PAGE_SIZE, PAGE_SIZE);
        return new DhdrConsentReport(new DhdrAuditPage<>(entries(decisions), total, page, PAGE_SIZE), false);
    }

    private List<DhdrConsentReportEntry> entries(List<DhdrConsentOverride> decisions) {
        if (decisions.isEmpty()) {
            return List.of();
        }
        Set<Long> searchIds = new LinkedHashSet<>();
        Set<String> providerNos = new LinkedHashSet<>();
        Set<Integer> demographicNos = new LinkedHashSet<>();
        for (DhdrConsentOverride decision : decisions) {
            if (decision.getSearchTransactionId() != null) {
                searchIds.add(decision.getSearchTransactionId());
            }
            if (decision.getProviderNo() != null) {
                providerNos.add(decision.getProviderNo());
            }
            if (decision.getDemographicNo() != null) {
                demographicNos.add(decision.getDemographicNo());
            }
        }
        Map<Long, DhdrTransactionLog> searches = new HashMap<>();
        for (DhdrTransactionLog search : logDao.findByIds(searchIds)) {
            searches.put(search.getId(), search);
        }
        Map<String, String> users = new HashMap<>();
        if (!providerNos.isEmpty()) {
            for (Provider provider : providerDao.getProviders(providerNos.toArray(new String[0]))) {
                users.put(provider.getProviderNo(), joined(provider.getFirstName(), provider.getLastName()));
            }
        }
        Map<Integer, Demographic> patients = new HashMap<>();
        if (!demographicNos.isEmpty()) {
            for (Demographic patient : demographicDao.getDemographics(new ArrayList<>(demographicNos))) {
                patients.put(patient.getDemographicNo(), patient);
            }
        }

        Instant now = clock.instant();
        List<DhdrConsentReportEntry> entries = new ArrayList<>(decisions.size());
        for (DhdrConsentOverride decision : decisions) {
            Demographic patient = patients.get(decision.getDemographicNo());
            boolean lapsed = decision.getFinalOutcome() == null && decision.getPatientOpenedAt() != null
                    && decision.getPatientOpenedAt().plus(DhdrConsentOverrideService.LAPSE_AFTER).isBefore(now);
            entries.add(new DhdrConsentReportEntry(decision,
                    searches.get(decision.getSearchTransactionId()),
                    users.get(decision.getProviderNo()),
                    patient == null ? null : patient.getFirstName(),
                    patient == null ? null : patient.getLastName(),
                    patient == null ? null : healthCard(patient),
                    lapsed));
        }
        return entries;
    }

    private static String healthCard(Demographic patient) {
        String hin = patient.getHin() == null ? "" : patient.getHin().trim();
        String version = patient.getVer() == null ? "" : patient.getVer().trim();
        if (hin.isEmpty()) {
            return null;
        }
        return version.isEmpty() ? hin : hin + " " + version;
    }

    private static String joined(String first, String last) {
        String name = ((first == null ? "" : first.trim()) + " " + (last == null ? "" : last.trim())).trim();
        return name.isEmpty() ? null : name;
    }
}

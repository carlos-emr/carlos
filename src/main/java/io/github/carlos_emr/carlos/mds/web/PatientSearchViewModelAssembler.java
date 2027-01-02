/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.mds.web;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import jakarta.persistence.PersistenceException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;

import io.github.carlos_emr.Misc;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.mds.web.PatientSearchViewModel.PatientRow;
import io.github.carlos_emr.carlos.mds.web.PatientSearchViewModel.Prefill;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;

/**
 * Assembles search results and HL7 add-patient prefill data for {@code oscarMDS/PatientSearch.jsp}.
 *
 * @since 2026-12-31
 */
@Service
public class PatientSearchViewModelAssembler {

    private static final Logger LOGGER = LoggerFactory.getLogger(PatientSearchViewModelAssembler.class);
    private static final int MAX_LIMIT = 500;
    private static final String ACTIVE_STATUS = "1";
    private static final String DOB_QUERY_PATTERN = "^\\d{4}-(0[1-9]|1[0-2])-(0[1-9]|[12]\\d|3[01])$";
    private static final String HL7_DOB_PATTERN = "\\d{4}\\D\\d{2}\\D\\d{2}";
    private static final Set<String> VALID_ORDER_COLUMNS = Set.of(
            "last_name", "first_name", "demographic_no", "chart_no",
            "hin", "phone", "sex", "year_of_birth", "month_of_birth", "date_of_birth",
            "roster_status", "patient_status", "provider_no");

    private final DemographicDao demographicDao;
    private final ProviderDao providerDao;
    private final Function<String, MessageHandler> handlerLookup;

    /**
     * Creates the assembler using Spring-injected DAOs.
     *
     * @param demographicDao DemographicDao patient search lookup
     * @param providerDao ProviderDao provider name lookup
     */
    @org.springframework.beans.factory.annotation.Autowired
    public PatientSearchViewModelAssembler(DemographicDao demographicDao, ProviderDao providerDao) {
        this(demographicDao, providerDao, Factory::getHandler);
    }

    PatientSearchViewModelAssembler(DemographicDao demographicDao, ProviderDao providerDao,
                                      Function<String, MessageHandler> handlerLookup) {
        this.demographicDao = demographicDao;
        this.providerDao = providerDao;
        this.handlerLookup = handlerLookup;
    }

    /**
     * Assembles the patient search view model for the given query parameters.
     *
     * @param from String optional return address for legacy callers
     * @param labNo String laboratory report identifier
     * @param labType String laboratory source type
     * @param keyword String patient search text
     * @param searchMode String search mode
     * @param orderby String requested sort column
     * @param limit1Param String pagination offset
     * @param limit2Param String page size (capped at 500)
     * @param locale Locale request locale used for inactive provider labels
     * @return PatientSearchViewModel immutable page model
     */
    public PatientSearchViewModel assemble(String from, String labNo, String labType, String keyword,
                                           String searchMode, String orderby, String limit1Param,
                                           String limit2Param, Locale locale) {
        String safeFrom = StringUtils.noNull(from);
        String safeLabNo = StringUtils.noNull(labNo);
        String safeLabType = StringUtils.noNull(labType);
        String safeKeyword = StringUtils.noNull(keyword).trim();
        String safeSearchMode = StringUtils.noNull(searchMode);
        String safeOrderby = StringUtils.noNull(orderby);

        boolean searchUnavailable = false;
        String searchErrorMessage = "";
        if ("search_dob".equals(safeSearchMode) && !safeKeyword.isEmpty() && !safeKeyword.matches(DOB_QUERY_PATTERN)) {
            searchUnavailable = true;
            searchErrorMessage = "oscarMDS.patientSearch.errorInvalidDate";
            safeSearchMode = "";
        }

        int parsedLimit1 = parseOffset(limit1Param);
        int parsedLimit2 = parseLimit(limit2Param);

        boolean hasSearch = !safeSearchMode.isEmpty() && !safeKeyword.isEmpty();
        Prefill prefill = (hasSearch && !safeLabNo.isEmpty())
                ? extractHl7Prefill(safeLabNo, safeLabType)
                : Prefill.EMPTY;

        List<PatientRow> rows = new ArrayList<>();
        if (!safeSearchMode.isEmpty()) {
            String orderClause = sanitizeOrderBy(safeOrderby);
            LocalDate today = LocalDate.now();
            String inactiveMark = " (" + LocaleUtils.getMessage(locale, "admin.provider.formStatusInactive") + ")";
            Map<String, Optional<Provider>> providerCache = new HashMap<>();
            try {
                for (DemographicDao.LabPatientChoice patient
                        : demographicDao.findLabPatientChoices(safeSearchMode, safeKeyword, orderClause, parsedLimit1, parsedLimit2)) {
                    rows.add(toRow(patient, today, providerCache, inactiveMark));
                }
            } catch (PersistenceException | DataAccessException | TransactionException e) {
                LOGGER.error("Database error during patient search (causeType={})", e.getClass().getName());
                searchUnavailable = true;
                searchErrorMessage = "oscarMDS.patientSearch.errorDatabase";
            } catch (NumberFormatException e) {
                LOGGER.error("Invalid numeric parameter during patient search{}", LogSafe.exceptionTrace(e));
                searchUnavailable = true;
                searchErrorMessage = "oscarMDS.patientSearch.errorInvalidParams";
            }
        }

        int count = rows.size();
        boolean truncated = count == parsedLimit2 && parsedLimit2 == MAX_LIMIT;
        return new PatientSearchViewModel(
                safeFrom,
                safeLabNo,
                safeLabType,
                safeKeyword,
                safeSearchMode,
                safeOrderby.isEmpty() ? "last_name" : safeOrderby,
                parsedLimit1 + count,
                hasSearch,
                truncated,
                searchUnavailable,
                searchErrorMessage,
                rows,
                prefill);
    }

    private Prefill extractHl7Prefill(String p_labNo, String p_labType) {
        if (!p_labNo.isEmpty() && "HL7".equals(p_labType)) {
            try {
                MessageHandler labHandler = handlerLookup.apply(p_labNo);
                String dob = StringUtils.noNull(labHandler.getDOB());
                String year = "";
                String month = "";
                String day = "";
                // A report can carry a birth date that is no date; its text does not belong in these fields.
                if (dob.matches(HL7_DOB_PATTERN)) {
                    year = dob.substring(0, 4);
                    month = dob.substring(5, 7);
                    day = dob.substring(8, 10);
                }
                return new Prefill(
                        StringUtils.noNull(labHandler.getLastName()),
                        StringUtils.noNull(labHandler.getFirstName()),
                        year,
                        month,
                        day,
                        StringUtils.noNull(labHandler.getSex()),
                        StringUtils.noNull(labHandler.getPatientAddress()),
                        StringUtils.noNull(labHandler.getPatientCity()),
                        StringUtils.noNull(labHandler.getPatientProvince()),
                        StringUtils.noNull(labHandler.getPatientPostal()),
                        StringUtils.noNull(labHandler.getHomePhone()),
                        StringUtils.noNull(labHandler.getHealthNum()),
                        StringUtils.noNull(labHandler.getHealthNumVersion()),
                        // PID-11 address province is not a health-card type; DemographicAdd applies the default.
                        "");
            } catch (Exception _ignored) {
                return Prefill.EMPTY;
            }
        }
        return Prefill.EMPTY;
    }

    private PatientRow toRow(DemographicDao.LabPatientChoice patient, LocalDate today,
                             Map<String, Optional<Provider>> providerCache, String inactiveMark) {
        int age = calculateAge(patient.year(), patient.month(), patient.day(), today);
        String dob = patient.year() + "-" + patient.month() + "-" + patient.day();
        String providerLabel = resolveProviderLabel(patient.providerNo(), providerCache, inactiveMark);
        return new PatientRow(
                patient.id(),
                Misc.toUpperLowerCase(patient.lastName()),
                Misc.toUpperLowerCase(patient.firstName()),
                String.valueOf(age),
                patient.rosterStatus(),
                patient.patientStatus(),
                patient.sex(),
                dob,
                providerLabel);
    }

    private String resolveProviderLabel(String providerNo, Map<String, Optional<Provider>> cache, String inactiveMark) {
        if (org.apache.commons.lang3.StringUtils.isBlank(providerNo)) {
            return "";
        }
        Optional<Provider> found = cache.computeIfAbsent(providerNo,
                number -> Optional.ofNullable(providerDao.getProvider(number)));
        if (found.isEmpty()) {
            return providerNo;
        }
        Provider provider = found.get();
        String name = provider.getFormattedName();
        return ACTIVE_STATUS.equals(provider.getStatus()) ? name : name + inactiveMark;
    }

    private static int calculateAge(String year, String month, String day, LocalDate today) {
        if (month == null || month.isEmpty()) {
            return 0;
        }
        try {
            int birthYear = Integer.parseInt(year);
            int birthMonth = Integer.parseInt(month);
            int birthDay = Integer.parseInt(day);
            int age = today.getYear() - birthYear;
            if (today.getMonthValue() < birthMonth
                    || (today.getMonthValue() == birthMonth && today.getDayOfMonth() < birthDay)) {
                age--;
            }
            return age;
        } catch (NumberFormatException _ignored) {
            return 0;
        }
    }

    private static int parseOffset(String raw) {
        if (raw == null) {
            return 0;
        }
        try {
            return Math.max(0, Integer.parseInt(raw));
        } catch (NumberFormatException _ignored) {
            return 0;
        }
    }

    private static int parseLimit(String raw) {
        if (raw == null) {
            return MAX_LIMIT;
        }
        try {
            int parsed = Integer.parseInt(raw);
            return parsed > 0 ? Math.min(parsed, MAX_LIMIT) : MAX_LIMIT;
        } catch (NumberFormatException _ignored) {
            return MAX_LIMIT;
        }
    }

    private static String sanitizeOrderBy(String rawOrderby) {
        if (rawOrderby.isEmpty()) {
            return "last_name";
        }
        String[] parts = rawOrderby.trim().split("\\s+");
        if (parts.length < 1 || parts.length > 2) {
            return "last_name";
        }
        String col = parts[0];
        String dir = "";
        if (parts.length == 2) {
            if ("asc".equalsIgnoreCase(parts[1])) {
                dir = " ASC";
            } else if ("desc".equalsIgnoreCase(parts[1])) {
                dir = " DESC";
            } else {
                col = "";
            }
        }
        return VALID_ORDER_COLUMNS.contains(col) ? col + dir : "last_name";
    }
}

/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.web;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramFacilityScopeResolver;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO.EncounterCounts;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.ProviderScopeResolver;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.EncounterUtil;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.util.DateUtils;

public class ProviderServiceReportUIBean {

    private static Logger logger = MiscUtils.getLogger();

    private ProgramDao programDao = (ProgramDao) SpringUtils.getBean(ProgramDao.class);
    private ProgramProviderDAO programProviderDAO = SpringUtils.getBean(ProgramProviderDAO.class);
    private SecRoleDao secRoleDao = SpringUtils.getBean(SecRoleDao.class);
    private CaseManagementNoteDAO caseManagementNoteDAO = SpringUtils.getBean(CaseManagementNoteDAO.class);
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
    private DemographicDao demographicDao = SpringUtils.getBean(DemographicDao.class);
    private ProviderDataDao providerDataDao;

    private final LoggedInInfo loggedInInfo;
    private Date startDate = null;
    private Date endDate = null;
    private SimpleDateFormat dateFormatter = new SimpleDateFormat("yyyy-MM", Locale.ROOT);

    /**
     * Constructs a facility- and program-domain-scoped provider service report bean.
     *
     * @param loggedInInfo LoggedInInfo authenticated session context with a current facility
     * @param startDate    Date inclusive start month
     * @param endDate      Date inclusive end month
     * @throws SecurityException if {@code loggedInInfo} or its current facility is absent
     */
    public ProviderServiceReportUIBean(LoggedInInfo loggedInInfo, Date startDate, Date endDate) {
        ProgramFacilityScopeResolver.requireCurrentFacilityId(loggedInInfo);
        this.loggedInInfo = loggedInInfo;
        this.startDate = startDate;
        this.endDate = endDate;
    }

    /**
     * Package-private constructor for unit testing without Spring context lookups.
     */
    ProviderServiceReportUIBean(LoggedInInfo loggedInInfo,
                                Date startDate,
                                Date endDate,
                                ProgramDao programDao,
                                ProgramProviderDAO programProviderDAO,
                                SecRoleDao secRoleDao,
                                CaseManagementNoteDAO caseManagementNoteDAO,
                                SecurityInfoManager securityInfoManager,
                                DemographicDao demographicDao,
                                ProviderDataDao providerDataDao) {
        ProgramFacilityScopeResolver.requireCurrentFacilityId(loggedInInfo);
        this.loggedInInfo = loggedInInfo;
        this.startDate = startDate;
        this.endDate = endDate;
        this.programDao = programDao;
        this.programProviderDAO = programProviderDAO;
        this.secRoleDao = secRoleDao;
        this.caseManagementNoteDAO = caseManagementNoteDAO;
        this.securityInfoManager = securityInfoManager;
        this.demographicDao = demographicDao;
        this.providerDataDao = providerDataDao;
    }

    /**
     * Legacy constructor without session context. Fails closed because reports must always
     * enforce current facility and program-domain scope.
     *
     * @param startDate Date start date
     * @param endDate   Date end date
     * @throws SecurityException always thrown to prevent unscoped cross-facility reporting
     * @deprecated Use {@link #ProviderServiceReportUIBean(LoggedInInfo, Date, Date)}
     */
    @Deprecated
    public ProviderServiceReportUIBean(Date startDate, Date endDate) {
        throw new SecurityException("ProviderServiceReportUIBean requires LoggedInInfo for facility and program scoping");
    }

    /** Quotes a report label as text so spreadsheet programs cannot evaluate saved names as formulas. */
    public static String csvLabel(String value) {
        if (value == null) return "";
        String first = value.stripLeading();
        if (!first.isEmpty() && "=+-@".indexOf(first.charAt(0)) >= 0) value = "'" + value;
        return org.apache.commons.text.StringEscapeUtils.escapeCsv(value);
    }

    public static class DataRow {
        public String programName = null;
        public String programType = null;
        public String date = null;
        public EncounterCounts encounterCounts = null;
    }

    public List<DataRow> getDataRows() {
        Integer currentFacilityId = ProgramFacilityScopeResolver.requireCurrentFacilityId(loggedInInfo);
        Set<Integer> authorizedProgramIds = ProgramFacilityScopeResolver.resolveAuthorizedProgramIds(
                loggedInInfo, programProviderDAO, programDao);
        Optional<Set<String>> allowedProviders = ProviderScopeResolver.resolveAllowedProviderNos(
                securityInfoManager,
                () -> providerDataDao != null ? providerDataDao : SpringUtils.getBean(ProviderDataDao.class),
                loggedInInfo,
                false,
                IsPropertiesOn::isMultisitesEnable);

        Calendar startCal = Calendar.getInstance();
        startCal.setTimeInMillis(startDate.getTime());
        DateUtils.setToBeginningOfMonth(startCal);

        Calendar endCal = Calendar.getInstance();
        endCal.setTimeInMillis(endDate.getTime());
        endCal.add(Calendar.MONTH, 1);
        DateUtils.setToBeginningOfMonth(endCal);

        List<Program> activePrograms = programDao.getAllActivePrograms();
        SecRole doctorRole = null;
        for (SecRole role : secRoleDao.findAll())
            if ("doctor".equals(role.getName()))
                doctorRole = role;
        if (doctorRole == null) {
            logger.error("Error, no caisi role named 'doctor' found in database.");
            return (null);
        }

        List<Program> scopedPrograms = new ArrayList<>();
        List<Integer> scopedProgramIds = new ArrayList<>();
        for (Program program : activePrograms) {
            // The report covers active bed and service programs within the caller's current facility and program domain.
            if (!Program.SERVICE_TYPE.equals(program.getType()) && !"Bed".equals(program.getType())) {
                continue;
            }
            if (!ProgramFacilityScopeResolver.isProgramAuthorized(program, currentFacilityId, authorizedProgramIds)) {
                continue;
            }
            scopedPrograms.add(program);
            scopedProgramIds.add(program.getId());
        }

        Map<Integer, Boolean> readableCache = new HashMap<>();
        ArrayList<DataRow> results = new ArrayList<DataRow>();

        for (Program program : scopedPrograms) {
            results.addAll(getProgramNumbers(startCal, endCal, doctorRole, program, allowedProviders, readableCache));
        }

        results.addAll(getEntireAgencyNumbers(startCal, endCal, doctorRole, scopedProgramIds, allowedProviders, readableCache));

        return (results);
    }

    private Collection<? extends DataRow> getEntireAgencyNumbers(Calendar startCal, Calendar endCal,
                                                                 SecRole doctorRole,
                                                                 List<Integer> scopedProgramIds,
                                                                 Optional<Set<String>> allowedProviders,
                                                                 Map<Integer, Boolean> readableCache) {
        ArrayList<DataRow> results = new ArrayList<DataRow>();

        Calendar tempStart = (Calendar) startCal.clone();
        while (tempStart.compareTo(endCal) < 0) {
            Calendar tempEnd = (Calendar) tempStart.clone();
            tempEnd.add(Calendar.MONTH, 1);

            DataRow dataRow = new DataRow();
            dataRow.programName = "all programs";
            dataRow.programType = "all program types";
            dataRow.date = dateFormatter.format(tempStart.getTime());
            dataRow.encounterCounts = countAuthorizedEncounters(scopedProgramIds,
                    doctorRole.getId().intValue(), tempStart.getTime(), tempEnd.getTime(),
                    allowedProviders, readableCache);

            results.add(dataRow);

            tempStart.add(Calendar.MONTH, 1);
        }

        DataRow dataRow = new DataRow();
        dataRow.programName = "all programs";
        dataRow.programType = "all program types";
        dataRow.date = dateFormatter.format(startCal.getTime()) + " to " + dateFormatter.format(endDate);
        dataRow.encounterCounts = countAuthorizedEncounters(scopedProgramIds,
                doctorRole.getId().intValue(), startCal.getTime(), endCal.getTime(),
                allowedProviders, readableCache);

        results.add(dataRow);

        return (results);
    }

    private ArrayList<DataRow> getProgramNumbers(Calendar startCal, Calendar endCal, SecRole doctorRole,
                                                 Program program,
                                                 Optional<Set<String>> allowedProviders,
                                                 Map<Integer, Boolean> readableCache) {
        ArrayList<DataRow> results = new ArrayList<DataRow>();
        List<Integer> singleProgram = List.of(program.getId());

        Calendar tempStart = (Calendar) startCal.clone();
        while (tempStart.compareTo(endCal) < 0) {
            Calendar tempEnd = (Calendar) tempStart.clone();
            tempEnd.add(Calendar.MONTH, 1);

            DataRow dataRow = new DataRow();
            dataRow.programName = program.getName();
            dataRow.programType = program.getType();
            dataRow.date = dateFormatter.format(tempStart.getTime());
            dataRow.encounterCounts = countAuthorizedEncounters(singleProgram,
                    doctorRole.getId().intValue(), tempStart.getTime(), tempEnd.getTime(),
                    allowedProviders, readableCache);

            results.add(dataRow);

            tempStart.add(Calendar.MONTH, 1);
        }

        DataRow dataRow = new DataRow();
        dataRow.programName = program.getName();
        dataRow.programType = program.getType();
        dataRow.date = dateFormatter.format(startCal.getTime()) + " to " + dateFormatter.format(endDate);
        dataRow.encounterCounts = countAuthorizedEncounters(singleProgram,
                doctorRole.getId().intValue(), startCal.getTime(), endCal.getTime(),
                allowedProviders, readableCache);

        results.add(dataRow);

        return (results);
    }

    private EncounterCounts countAuthorizedEncounters(Collection<Integer> programIds,
                                                      int roleId,
                                                      Date rangeStart,
                                                      Date rangeEnd,
                                                      Optional<Set<String>> allowedProviders,
                                                      Map<Integer, Boolean> readableCache) {
        EncounterCounts counts = new EncounterCounts();
        if (programIds == null || programIds.isEmpty()) {
            return counts;
        }
        List<Object[]> pairs = caseManagementNoteDAO.findEncounterDemographicPairsByProgramsAndRoleId(
                programIds, roleId, rangeStart, rangeEnd);
        if (pairs == null || pairs.isEmpty()) {
            return counts;
        }
        Map<EncounterUtil.EncounterType, Set<Integer>> uniqueByType = new HashMap<>();
        Set<Integer> allUniquePatients = new HashSet<>();
        for (Object[] row : pairs) {
            if (row == null || row.length < 2 || row[1] == null) {
                continue;
            }
            Integer demoNo;
            try {
                demoNo = row[1] instanceof Number n ? n.intValue() : Integer.valueOf(String.valueOf(row[1]).trim());
            } catch (NumberFormatException ignored) {
                continue;
            }
            if (!isPatientReadable(demoNo, allowedProviders, readableCache)) {
                continue;
            }
            EncounterUtil.EncounterType type = EncounterUtil.getEncounterTypeFromOldDbValue(
                    row[0] == null ? null : String.valueOf(row[0]));
            if (type != null) {
                counts.nonUniqueCounts.put(type, counts.nonUniqueCounts.getOrDefault(type, 0) + 1);
                uniqueByType.computeIfAbsent(type, k -> new HashSet<>()).add(demoNo);
            }
            allUniquePatients.add(demoNo);
        }
        for (Map.Entry<EncounterUtil.EncounterType, Set<Integer>> entry : uniqueByType.entrySet()) {
            counts.uniqueCounts.put(entry.getKey(), entry.getValue().size());
        }
        counts.totalUniqueCount = allUniquePatients.size();
        return counts;
    }

    private boolean isPatientReadable(Integer demographicNo,
                                      Optional<Set<String>> allowedProviders,
                                      Map<Integer, Boolean> readableCache) {
        return readableCache.computeIfAbsent(demographicNo, id -> {
            if (!securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", SecurityInfoManager.READ, id)
                    || !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, id)) {
                return false;
            }
            if (allowedProviders.isPresent()) {
                Demographic demo = demographicDao.getDemographicById(id);
                if (demo == null || !ProviderScopeResolver.isProviderInScope(allowedProviders, demo.getProviderNo())) {
                    return false;
                }
            }
            return true;
        });
    }
}

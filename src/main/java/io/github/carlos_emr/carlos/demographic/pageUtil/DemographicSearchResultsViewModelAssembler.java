/**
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026.
 * Derived from WEB-INF/jsp/demographic/demographicsearchresults.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.Misc;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.carlosrx.RxPageResolver;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.demographic.data.DemographicListSearch;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles {@link DemographicSearchResultsViewModel} for {@code demographicsearchresults.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class DemographicSearchResultsViewModelAssembler {

    private static final String ACTIVE_PROVIDER_STATUS = "1";

    private final DemographicDao demographicDao;
    private final OscarLogDao oscarLogDao;
    private final DemographicMergedDao demographicMergedDao;
    private final UserPropertyDAO userPropertyDao;
    private final ProviderDao providerDao;
    private final SecurityInfoManager securityInfoManager;

    /**
     * Creates an assembler for general patient search results.
     *
     * @param demographicDao DemographicDao for patient searches and recent-patient lookups
     * @param oscarLogDao OscarLogDao for recent accessed patient identifiers
     * @param demographicMergedDao DemographicMergedDao for batch active merge lookups
     * @param userPropertyDao UserPropertyDAO for the encounter-in-tab preference
     * @param providerDao ProviderDao for resolving MRP names and active status
     * @param securityInfoManager SecurityInfoManager for shortcut link privileges
     */
    public DemographicSearchResultsViewModelAssembler(
            DemographicDao demographicDao,
            OscarLogDao oscarLogDao,
            DemographicMergedDao demographicMergedDao,
            UserPropertyDAO userPropertyDao,
            ProviderDao providerDao,
            SecurityInfoManager securityInfoManager) {
        this.demographicDao = demographicDao;
        this.oscarLogDao = oscarLogDao;
        this.demographicMergedDao = demographicMergedDao;
        this.userPropertyDao = userPropertyDao;
        this.providerDao = providerDao;
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Builds the search results view model after the controller has resolved {@code deniedPatients}.
     *
     * @param request HttpServletRequest supplying search parameters and context path
     * @param user LoggedInInfo for the authenticated session user
     * @param deniedPatients Set of locked patient demographic numbers excluded from results
     * @param showRecentPatients boolean whether to show recently accessed patients instead of searching
     * @return DemographicSearchResultsViewModel ready to render
     */
    public DemographicSearchResultsViewModel assemble(
            HttpServletRequest request,
            LoggedInInfo user,
            Set<Integer> deniedPatients,
            boolean showRecentPatients) {
        CarlosProperties props = CarlosProperties.getInstance();
        Locale locale = request.getLocale();
        String ctx = request.getContextPath();
        String providerNo = user.getLoggedInProviderNo();
        String rxEntryPath = RxPageResolver.prescribe(user);
        boolean openEncounterInTab = isOpenEncounterInTab(providerNo);

        int offset = parseBoundedInt(request.getParameter("limit1"), 0);
        int limit = Math.clamp(parseBoundedInt(request.getParameter("limit2"), 18), 1, 500);
        offset = Math.clamp(offset, 0, Integer.MAX_VALUE - limit - 1);

        String keyword = request.getParameter("keyword");
        String searchMode = StringUtils.defaultIfBlank(request.getParameter("search_mode"), "search_name");
        String orderBy = StringUtils.defaultIfBlank(request.getParameter("orderby"), "last_name");
        String ptStatus = request.getParameter("ptstatus") == null ? "active" : request.getParameter("ptstatus");
        boolean fromMessenger = "true".equalsIgnoreCase(request.getParameter("fromMessenger"));
        String outOfDomainParam = StringUtils.defaultString(request.getParameter("outofdomain"));

        String noteReason = "yes".equals(props.getProperty("disableTelProgressNoteTitleInEncouterNotes"))
                ? ""
                : LocaleUtils.getMessage(locale, "encounter.noteReason.TelProgress");
        String inactiveWord = LocaleUtils.getMessage(locale, "admin.provider.formStatusInactive");
        String inactiveMark = " (" + inactiveWord + ")";

        LocalDate today = LocalDate.now();
        String curDate = today.getYear() + "-" + today.getMonthValue() + "-" + today.getDayOfMonth();

        List<Demographic> demoList;
        boolean hasNextPage = false;
        if (showRecentPatients) {
            int maxRecent = Integer.parseInt(props.getProperty("MOST_RECENT_PATIENT_LIST_SIZE", "3"));
            demoList = loadRecentPatients(providerNo, maxRecent, deniedPatients);
        } else {
            demoList = runSearch(props, searchMode, ptStatus, keyword, limit, offset, orderBy, providerNo,
                    deniedPatients);
            if (demoList != null && demoList.size() > limit) {
                hasNextPage = true;
                demoList = demoList.subList(0, limit);
            }
        }

        boolean canReadEChart = securityInfoManager.hasPrivilege(user, "_eChart", SecurityInfoManager.READ, null);
        boolean canReadRx = securityInfoManager.hasPrivilege(user, "_rx", SecurityInfoManager.READ, null);
        boolean canReadTickler = securityInfoManager.hasPrivilege(user, "_tickler", SecurityInfoManager.READ, null);
        boolean canReadConsult = securityInfoManager.hasPrivilege(user, "_con", SecurityInfoManager.READ, null);

        List<DemographicSearchResultsViewModel.Row> rows = new ArrayList<>();
        if (demoList != null) {
            if (showRecentPatients) {
                sortRecent(demoList, orderBy);
            }
            Map<Integer, Integer> mergedToByDemo = loadMergePointers(demoList, deniedPatients);
            Map<String, Optional<Provider>> providerCache = new HashMap<>();
            boolean toggleLine = false;
            for (Demographic demo : demoList) {
                if (demo.getDemographicNo() == null || deniedPatients.contains(demo.getDemographicNo())) {
                    continue;
                }
                String demoNo = demo.getDemographicNo().toString();
                Integer mergedParent = mergedToByDemo.get(demo.getDemographicNo());
                if (mergedParent != null && mergedParent > 0) {
                    String head = resolveHead(demo.getDemographicNo(), mergedToByDemo);
                    if (head != null && !head.equals(demoNo)) {
                        continue;
                    }
                }
                String doctorShortName = formatDoctorShortName(demo.getProviderNo(), providerCache, inactiveMark);
                String messengerPatientName = Misc.toUpperLowerCase(demo.getLastName() + ", " + demo.getFirstName());
                String middleNames = demo.getMiddleNames();
                String fullName = Misc.toUpperLowerCase(
                        demo.getLastName() + ", " + Misc.toUpperLowerCase(demo.getFirstName())
                                + (StringUtils.isNotEmpty(middleNames) ? " " + Misc.toUpperLowerCase(middleNames) : ""));
                String editUrl = LocalAddress.of("DemographicEdit")
                        .with("demographic_no", demoNo)
                        .toString();
                String encounterUrl = ctx + LocalAddress.of("/encounter/IncomingEncounter")
                        .with("providerNo", StringUtils.defaultString(providerNo))
                        .with("appointmentNo", "")
                        .with("demographicNo", demoNo)
                        .with("curProviderNo", "")
                        .with("reason", noteReason)
                        .with("encType", "")
                        .with("curDate", curDate)
                        .with("appointmentDate", "")
                        .with("startTime", "")
                        .with("status", "")
                        .toString();
                String rxUrl = ctx + LocalAddress.of(rxEntryPath)
                        .with("providerNo", StringUtils.defaultString(demo.getProviderNo()))
                        .with("demographicNo", demoNo)
                        .toString();
                String ticklerUrl = ctx + LocalAddress.of("/tickler/ViewTicklerMain")
                        .with("demoview", demoNo)
                        .toString();
                String consultUrl = ctx + LocalAddress.of(
                                "/encounter/oscarConsultationRequest/ViewDisplayDemographicConsultationRequests")
                        .with("de", demoNo)
                        .toString();
                rows.add(new DemographicSearchResultsViewModel.Row(
                        demoNo,
                        messengerPatientName,
                        fullName,
                        blankToSpace(demo.getChartNo()),
                        StringUtils.defaultString(demo.getSex()),
                        StringUtils.defaultString(demo.getFormattedDob()),
                        doctorShortName,
                        blankToSpace(demo.getRosterStatus()),
                        blankToSpace(demo.getPatientStatus()),
                        blankToSpace(demo.getPhone()),
                        editUrl,
                        encounterUrl,
                        rxUrl,
                        ticklerUrl,
                        consultUrl,
                        !toggleLine));
                toggleLine = !toggleLine;
            }
        }

        int prevOffset = offset - limit;
        int nextOffset = offset + limit;
        return new DemographicSearchResultsViewModel(
                StringUtils.defaultString(keyword),
                searchMode,
                ptStatus,
                orderBy,
                fromMessenger,
                outOfDomainParam,
                openEncounterInTab,
                limit,
                offset,
                prevOffset,
                nextOffset,
                prevOffset >= 0,
                hasNextPage,
                canReadEChart,
                canReadRx,
                canReadTickler,
                canReadConsult,
                demoList == null,
                rows);
    }

    private boolean isOpenEncounterInTab(String providerNo) {
        if (providerNo == null) {
            return false;
        }
        UserProperty tabProp = userPropertyDao.getProp(providerNo, UserProperty.ENCOUNTER_OPEN_IN_TAB);
        return tabProp != null && "yes".equalsIgnoreCase(tabProp.getValue());
    }

    private List<Demographic> loadRecentPatients(String providerNo, int maxRecent, Set<Integer> deniedPatients) {
        List<Integer> results = oscarLogDao.getRecentDemographicsAccessedByProvider(
                providerNo, 0, maxRecent, deniedPatients);
        List<Demographic> demoList = new ArrayList<>();
        if (results == null || results.isEmpty()) {
            return demoList;
        }
        Map<Integer, Demographic> byId = new HashMap<>(results.size() * 2);
        int batchSize = DemographicDao.MAX_SEARCH_RESULT_SIZE;
        for (int start = 0; start < results.size(); start += batchSize) {
            int end = Math.min(start + batchSize, results.size());
            for (Demographic demo : demographicDao.getDemographics(results.subList(start, end))) {
                if (demo != null && demo.getDemographicNo() != null) {
                    byId.put(demo.getDemographicNo(), demo);
                }
            }
        }
        for (Integer id : results) {
            Demographic recentPatient = byId.get(id);
            if (recentPatient != null) {
                demoList.add(recentPatient);
            }
        }
        return demoList;
    }

    private List<Demographic> runSearch(
            CarlosProperties props,
            String searchMode,
            String ptStatus,
            String keyword,
            int limit,
            int offset,
            String orderBy,
            String providerNo,
            Set<Integer> deniedPatients) {
        String pstatus = props.getProperty("inactive_statuses", "IN, DE, IC, ID, MO, FI");
        pstatus = pstatus.replace("'", "").replaceAll("\\s", "");
        List<String> inactiveStatuses = Arrays.asList(pstatus.split(","));
        List<String> statuses = "active".equals(ptStatus) || "inactive".equals(ptStatus) ? inactiveStatuses : null;
        return demographicDao.searchForPatientList(
                new DemographicListSearch(searchMode, keyword, orderBy, statuses, "active".equals(ptStatus),
                        offset, limit, deniedPatients),
                providerNo,
                true);
    }

    private Map<Integer, Integer> loadMergePointers(List<Demographic> demoList, Set<Integer> deniedPatients) {
        List<Integer> pageDemoNos = new ArrayList<>(demoList.size());
        for (Demographic demo : demoList) {
            if (demo.getDemographicNo() != null && !deniedPatients.contains(demo.getDemographicNo())) {
                pageDemoNos.add(demo.getDemographicNo());
            }
        }
        Map<Integer, Integer> mergedToByDemo = new HashMap<>();
        if (pageDemoNos.isEmpty()) {
            return mergedToByDemo;
        }
        for (DemographicMerged mergeRow : demographicMergedDao.findCurrentByDemographicNos(pageDemoNos)) {
            if (mergeRow != null && mergeRow.getDemographicNo() > 0 && mergeRow.getMergedTo() > 0) {
                mergedToByDemo.putIfAbsent(mergeRow.getDemographicNo(), mergeRow.getMergedTo());
            }
        }
        return mergedToByDemo;
    }

    private String resolveHead(Integer demoNo, Map<Integer, Integer> mergedToByDemo) {
        Integer current = demoNo;
        for (int depth = 0; depth < 32; depth++) {
            Integer parent = mergedToByDemo.get(current);
            if (parent == null || parent <= 0 || parent.equals(current)) {
                return current.toString();
            }
            current = parent;
        }
        return current.toString();
    }

    private String formatDoctorShortName(
            String providerNo,
            Map<String, Optional<Provider>> providerCache,
            String inactiveMark) {
        if (StringUtils.isBlank(providerNo)) {
            return Misc.getShortStr(null, "_", 12);
        }
        Optional<Provider> provider = providerCache.computeIfAbsent(
                providerNo, key -> Optional.ofNullable(providerDao.getProvider(key)));
        String name = provider.map(Provider::getFormattedName).orElse(providerNo);
        String suffix = provider.filter(p -> !ACTIVE_PROVIDER_STATUS.equals(p.getStatus()))
                .map(p -> inactiveMark)
                .orElse("");
        return Misc.getShortStr(name.isEmpty() ? null : name, "_", 12) + suffix;
    }

    private static void sortRecent(List<Demographic> demoList, String orderBy) {
        switch (orderBy) {
            case "last_name" -> Collections.sort(demoList, Demographic.LastNameComparator);
            case "last_name, first_name" -> Collections.sort(demoList, Demographic.LastAndFirstNameComparator);
            case "demographic_no" -> Collections.sort(demoList, Demographic.DemographicNoComparator);
            case "chart_no" -> Collections.sort(demoList, Demographic.ChartNoComparator);
            case "sex" -> Collections.sort(demoList, Demographic.SexComparator);
            case "dob" -> Collections.sort(demoList, Demographic.DateOfBirthComparator);
            case "provider_no" -> Collections.sort(demoList, Demographic.ProviderNoComparator);
            case "roster_status" -> Collections.sort(demoList, Demographic.RosterStatusComparator);
            case "patient_status" -> Collections.sort(demoList, Demographic.PatientStatusComparator);
            case "phone" -> Collections.sort(demoList, Demographic.PhoneComparator);
            default -> {
                // Leave audit recency order intact for unrecognized sort keys.
            }
        }
    }

    private static String blankToSpace(String value) {
        return StringUtils.isEmpty(value) ? " " : value;
    }

    private static int parseBoundedInt(String raw, int fallback) {
        if (raw == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }
}

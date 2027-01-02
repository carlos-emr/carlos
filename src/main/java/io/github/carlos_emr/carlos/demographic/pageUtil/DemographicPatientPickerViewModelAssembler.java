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
 * Derived from WEB-INF/jsp/demographic/demographicsearch2apptresults.jsp
 * and WEB-INF/jsp/demographic/demographicsearch2reportresults.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.apache.commons.lang3.StringUtils;
import org.owasp.csrfguard.CsrfGuard;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.Misc;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.demographic.data.DemographicListSearch;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles {@link DemographicPatientPickerViewModel} for both appointment and report patient pickers.
 *
 * @since 2027-01-01
 */
@Service
public class DemographicPatientPickerViewModelAssembler {

    private static final String ACTIVE_PROVIDER_STATUS = "1";
    private static final List<String> REPORT_INACTIVE_STATUSES = List.of("IN", "DE", "IC", "ID", "MO", "FI");

    /**
     * Explicit hidden fields rendered on the appointment picker search form. Excluding {@code orderby},
     * {@code limit1}, and {@code limit2} from pass-through avoids duplicate hidden inputs (DEF-056).
     */
    private static final Set<String> APPT_SEARCH_EXCLUDED = Set.of(
            "keyword", "search_mode", "chart_no", "ptstatus", "submit", "originalpage",
            "orderby", "limit1", "limit2");

    private static final Set<String> APPT_ADD_EXCLUDED = Set.of(
            "keyword", "submit", "demographic_no", "chart_no", "name", "bFirstDisp", "messageID", "doctor_no");

    private static final Set<String> REPORT_ADD_EXCLUDED = Set.of(
            "keyword", "dboperation", "displaymode", "submit",
            "demographic_no", "chart_no", "demographicNoParam", "firstNameParam", "lastNameParam");

    private static final Set<String> NEXT_EXCLUDED = Set.of("limit1", "limit2", "submit", "chart_no");

    private static final List<String> APPT_SEARCH_EXPLICIT_FIELDS = List.of(
            "fromAppt", "originalPage", "bFirstDisp", "provider_no", "start_time", "end_time",
            "year", "month", "day", "appointment_date", "notes", "reasonCode", "reason",
            "location", "resources", "type", "style", "billing", "status", "createdatetime",
            "creator", "remarks");

    private static final List<String> TICKLER_DRAFT_FIELDS = List.of(
            "ticklerMessage", "ticklerDraftDate", "ticklerDraftPriority", "parentAjaxId", "updateParent");

    private static final List<String> APPT_CREATE_NEW_FIELDS = List.of(
            "originalPage", "search_mode", "keyword", "notes", "appointment_date", "year", "month", "day",
            "start_time", "end_time", "duration", "provider_no", "reasonCode", "reason", "location",
            "resources", "type", "style", "billing", "status", "createdatetime", "creator", "remarks");

    private static final List<String> REPORT_CREATE_NEW_FIELDS = List.of("search_mode", "keyword");

    private final DemographicDao demographicDao;
    private final OscarLogDao oscarLogDao;
    private final DemographicMergedDao demographicMergedDao;
    private final ProviderDao providerDao;

    /**
     * Creates an assembler for patient picker windows.
     *
     * @param demographicDao DemographicDao for patient searches
     * @param oscarLogDao OscarLogDao for recent accessed patient lookups
     * @param demographicMergedDao DemographicMergedDao for active merge lookups
     * @param providerDao ProviderDao for resolving MRP labels
     */
    public DemographicPatientPickerViewModelAssembler(
            DemographicDao demographicDao,
            OscarLogDao oscarLogDao,
            DemographicMergedDao demographicMergedDao,
            ProviderDao providerDao) {
        this.demographicDao = demographicDao;
        this.oscarLogDao = oscarLogDao;
        this.demographicMergedDao = demographicMergedDao;
        this.providerDao = providerDao;
    }

    /**
     * Assembles the view model for {@code demographicsearch2apptresults.jsp}.
     *
     * @param request HttpServletRequest supplying search and appointment context parameters
     * @param user LoggedInInfo for the authenticated provider
     * @param deniedPatients Set of locked patient demographic numbers excluded from results
     * @param showRecentPatients boolean whether to list recently accessed patients
     * @return DemographicPatientPickerViewModel ready for rendering
     */
    public DemographicPatientPickerViewModel forAppointment(
            HttpServletRequest request,
            LoggedInInfo user,
            Set<Integer> deniedPatients,
            boolean showRecentPatients) {
        HttpSession session = request.getSession(false);
        boolean mobileOptimized = session != null && session.getAttribute("mobileOptimized") != null;
        String ctx = request.getContextPath();
        String originalPage = validateOriginalPage(request.getParameter("originalpage"), ctx);
        int offset = parseIntOrDefault(request.getParameter("limit1"), 0);
        int limit = Math.clamp(parseIntOrDefault(request.getParameter("limit2"), 10), 1, 500);
        offset = Math.clamp(offset, 0, Integer.MAX_VALUE - limit - 1);

        String keyword = request.getParameter("keyword");
        String searchMode = StringUtils.defaultString(request.getParameter("search_mode"));
        String ptStatus = request.getParameter("ptstatus") == null ? "active" : request.getParameter("ptstatus");
        boolean caisi = Boolean.parseBoolean(request.getParameter("caisi"));
        String providerNo = user.getLoggedInProviderNo();
        String inactiveMark = inactiveMark(request.getLocale());

        List<Demographic> demoList;
        boolean hasNextPage = false;
        if (showRecentPatients) {
            int maxRecent = Integer.parseInt(
                    CarlosProperties.getInstance().getProperty("MOST_RECENT_PATIENT_LIST_SIZE", "3"));
            demoList = loadRecentPatients(maxRecent, providerNo, deniedPatients);
        } else {
            String pstatus = CarlosProperties.getInstance()
                    .getProperty("inactive_statuses", "IN, DE, IC, ID, MO, FI")
                    .replace("'", "")
                    .replaceAll("\\s", "");
            List<String> inactiveStatuses = Arrays.asList(pstatus.split(","));
            List<String> statuses = "active".equals(ptStatus) || "inactive".equals(ptStatus)
                    ? inactiveStatuses : null;
            demoList = demographicDao.searchForPatientList(
                    new DemographicListSearch(searchMode, keyword, "last_name", statuses,
                            "active".equals(ptStatus), offset, limit, deniedPatients),
                    providerNo,
                    true);
            if (demoList != null && demoList.size() > limit) {
                hasNextPage = true;
                demoList = demoList.subList(0, limit);
            }
        }

        List<DemographicPatientPickerViewModel.Row> rows = new ArrayList<>();
        if (demoList != null) {
            if (showRecentPatients) {
                Collections.sort(demoList, Demographic.LastNameComparator);
            }
            Map<Integer, Integer> mergedToByDemo = loadMergePointers(demoList, deniedPatients);
            Map<String, Optional<Provider>> providerCache = new HashMap<>();
            int rowCounter = 0;
            for (Demographic demo : demoList) {
                if (demo.getDemographicNo() == null || deniedPatients.contains(demo.getDemographicNo())) {
                    continue;
                }
                String demoNo = demo.getDemographicNo().toString();
                if (mergedToByDemo.containsKey(demo.getDemographicNo())) {
                    String head = resolveHead(demo.getDemographicNo(), mergedToByDemo);
                    if (head != null && !head.equals(demoNo)) {
                        continue;
                    }
                }
                rowCounter++;
                String lastName = StringUtils.defaultString(demo.getLastName());
                String firstName = StringUtils.defaultString(demo.getFirstName());
                String middleNames = StringUtils.defaultString(demo.getMiddleNames());
                String chartNo = StringUtils.defaultString(demo.getChartNo());
                String dob = StringUtils.defaultString(demo.getYearOfBirth()) + "-"
                        + StringUtils.defaultString(demo.getMonthOfBirth()) + "-"
                        + StringUtils.defaultString(demo.getDateOfBirth());
                rows.add(new DemographicPatientPickerViewModel.Row(
                        demoNo,
                        Misc.toUpperLowerCase(lastName),
                        Misc.toUpperLowerCase(firstName),
                        (Misc.toUpperLowerCase(firstName) + " " + Misc.toUpperLowerCase(middleNames)).trim(),
                        encodeUriComponent(lastName),
                        encodeUriComponent(firstName),
                        encodeUriComponent(chartNo),
                        demo.getAge() == null ? "" : String.valueOf(demo.getAge()),
                        StringUtils.defaultString(demo.getRosterStatus()),
                        StringUtils.defaultString(demo.getSex()),
                        dob,
                        providerLabel(demo.getProviderNo(), providerCache, inactiveMark),
                        StringUtils.defaultString(demo.getProviderNo()),
                        rowCounter % 2 == 0));
            }
        }

        String csrfName = CsrfGuard.getInstance().getTokenName();
        Set<String> searchSkip = new LinkedHashSet<>(APPT_SEARCH_EXCLUDED);
        searchSkip.addAll(APPT_SEARCH_EXPLICIT_FIELDS);
        searchSkip.add(csrfName);
        List<DemographicPatientPickerViewModel.HiddenField> searchHidden = new ArrayList<>();
        for (String name : APPT_SEARCH_EXPLICIT_FIELDS) {
            searchHidden.add(new DemographicPatientPickerViewModel.HiddenField(
                    name, StringUtils.defaultString(request.getParameter(name))));
        }
        searchHidden.addAll(collectParams(request, searchSkip));

        Set<String> addSkip = new LinkedHashSet<>(APPT_ADD_EXCLUDED);
        addSkip.add(csrfName);
        List<DemographicPatientPickerViewModel.HiddenField> addHidden = collectParams(request, addSkip);

        Set<String> nextSkip = new LinkedHashSet<>(NEXT_EXCLUDED);
        nextSkip.add(csrfName);
        List<DemographicPatientPickerViewModel.HiddenField> nextHidden = collectParams(request, nextSkip);

        List<DemographicPatientPickerViewModel.HiddenField> ticklerDraft = namedParams(request, TICKLER_DRAFT_FIELDS);
        List<DemographicPatientPickerViewModel.HiddenField> createNew = namedParams(request, APPT_CREATE_NEW_FIELDS);

        int prevOffset = offset - limit;
        int nextOffset = offset + limit;
        String taskTo = request.getParameter("taskTo");
        return new DemographicPatientPickerViewModel(
                StringUtils.defaultString(keyword),
                searchMode,
                ptStatus,
                originalPage,
                caisi,
                StringUtils.defaultString(request.getParameter("formName")),
                StringUtils.defaultString(request.getParameter("elementName")),
                StringUtils.defaultString(request.getParameter("elementId")),
                StringUtils.defaultString(request.getParameter("messageId")),
                mobileOptimized,
                showRecentPatients,
                (ctx + "/tickler/ViewAddTickler").equals(originalPage),
                taskTo != null,
                StringUtils.defaultString(taskTo),
                StringUtils.defaultString(request.getParameter("ticklerOriginalPatient")),
                offset,
                limit,
                prevOffset,
                nextOffset,
                prevOffset >= 0,
                hasNextPage,
                rows.isEmpty() && prevOffset <= 0,
                demoList == null,
                searchHidden,
                addHidden,
                nextHidden,
                ticklerDraft,
                createNew,
                rows);
    }

    /**
     * Assembles the view model for {@code demographicsearch2reportresults.jsp}.
     *
     * @param request HttpServletRequest supplying search and return-page parameters
     * @param user LoggedInInfo for the authenticated provider
     * @param deniedPatients Set of locked patient demographic numbers excluded from results
     * @return DemographicPatientPickerViewModel ready for rendering
     */
    public DemographicPatientPickerViewModel forReport(
            HttpServletRequest request,
            LoggedInInfo user,
            Set<Integer> deniedPatients) {
        String ctx = request.getContextPath();
        String originalPage = validateOriginalPage(request.getParameter("originalpage"), ctx);
        int limit = Math.clamp(parseIntOrDefault(request.getParameter("limit2"), 10), 1, 500);
        int offset = Math.clamp(parseIntOrDefault(request.getParameter("limit1"), 0), 0, Integer.MAX_VALUE - limit - 1);
        String keyword = request.getParameter("keyword");
        String curProviderNo = user.getLoggedInProviderNo();
        boolean caisi = Boolean.parseBoolean(request.getParameter("caisi"));
        String inactiveMark = inactiveMark(request.getLocale());
        Set<Integer> effectiveDenied = deniedPatients == null ? Set.of() : deniedPatients;

        List<Demographic> demoList = demographicDao.searchForPatientList(
                new DemographicListSearch("search_name", StringUtils.defaultString(keyword), "last_name",
                        REPORT_INACTIVE_STATUSES, true, offset, limit, effectiveDenied),
                curProviderNo,
                true);
        boolean hasNextPage = false;
        if (demoList != null && demoList.size() > limit) {
            hasNextPage = true;
            demoList = demoList.subList(0, limit);
        }

        List<DemographicPatientPickerViewModel.Row> rows = new ArrayList<>();
        boolean toggleLine = false;
        if (demoList != null) {
            Map<String, Optional<Provider>> providerCache = new HashMap<>();
            for (Demographic demo : demoList) {
                if (demo.getDemographicNo() == null || effectiveDenied.contains(demo.getDemographicNo())) {
                    continue;
                }
                toggleLine = !toggleLine;
                String lastName = StringUtils.defaultString(demo.getLastName());
                String firstName = StringUtils.defaultString(demo.getFirstName());
                String chartNo = StringUtils.defaultString(demo.getChartNo());
                rows.add(new DemographicPatientPickerViewModel.Row(
                        demo.getDemographicNo() == null ? "" : demo.getDemographicNo().toString(),
                        Misc.toUpperLowerCase(lastName),
                        Misc.toUpperLowerCase(firstName),
                        Misc.toUpperLowerCase(firstName),
                        encodeUriComponent(lastName),
                        encodeUriComponent(firstName),
                        encodeUriComponent(chartNo),
                        demo.getAge() == null ? "" : String.valueOf(demo.getAge()),
                        StringUtils.defaultString(demo.getRosterStatus()),
                        StringUtils.defaultString(demo.getSex()),
                        StringUtils.defaultString(demo.getFormattedDob()),
                        providerLabel(demo.getProviderNo(), providerCache, inactiveMark),
                        StringUtils.defaultString(demo.getProviderNo()),
                        toggleLine));
            }
        }

        String csrfName = CsrfGuard.getInstance().getTokenName();
        Set<String> addSkip = new LinkedHashSet<>(REPORT_ADD_EXCLUDED);
        addSkip.add(csrfName);
        List<DemographicPatientPickerViewModel.HiddenField> addHidden = collectParams(request, addSkip);

        Set<String> nextSkip = new LinkedHashSet<>(NEXT_EXCLUDED);
        nextSkip.add(csrfName);
        List<DemographicPatientPickerViewModel.HiddenField> nextHidden = collectParams(request, nextSkip);

        List<DemographicPatientPickerViewModel.HiddenField> createNew = namedParams(request, REPORT_CREATE_NEW_FIELDS);

        int prevOffset = offset - limit;
        int nextOffset = offset + limit;
        return new DemographicPatientPickerViewModel(
                StringUtils.defaultString(keyword),
                StringUtils.defaultString(request.getParameter("search_mode")),
                StringUtils.defaultString(request.getParameter("ptstatus")),
                originalPage,
                caisi,
                StringUtils.defaultString(request.getParameter("formName")),
                StringUtils.defaultString(request.getParameter("elementName")),
                StringUtils.defaultString(request.getParameter("elementId")),
                StringUtils.defaultString(request.getParameter("messageId")),
                false,
                false,
                false,
                false,
                "",
                "",
                offset,
                limit,
                prevOffset,
                nextOffset,
                prevOffset >= 0,
                hasNextPage,
                rows.isEmpty() && prevOffset <= 0,
                demoList == null,
                List.of(),
                addHidden,
                nextHidden,
                List.of(),
                createNew,
                rows);
    }

    private List<Demographic> loadRecentPatients(int maxRecent, String providerNo, Set<Integer> deniedPatients) {
        List<Integer> results = oscarLogDao.getRecentDemographicsAccessedByProvider(
                providerNo, 0, maxRecent, deniedPatients);
        List<Demographic> demoList = new ArrayList<>();
        if (results != null) {
            for (Integer id : results) {
                Demographic recentPatient = demographicDao.getDemographicById(id);
                if (recentPatient != null) {
                    demoList.add(recentPatient);
                }
            }
        }
        return demoList;
    }

    private Map<Integer, Integer> loadMergePointers(List<Demographic> demoList, Set<Integer> deniedPatients) {
        List<Integer> ids = new ArrayList<>(demoList.size());
        for (Demographic demo : demoList) {
            if (demo.getDemographicNo() != null && !deniedPatients.contains(demo.getDemographicNo())) {
                ids.add(demo.getDemographicNo());
            }
        }
        Map<Integer, Integer> mergedToByDemo = new HashMap<>();
        if (ids.isEmpty()) {
            return mergedToByDemo;
        }
        for (DemographicMerged mergeRow : demographicMergedDao.findCurrentByDemographicNos(ids)) {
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

    private String providerLabel(
            String providerNo,
            Map<String, Optional<Provider>> providerCache,
            String inactiveMark) {
        if (StringUtils.isBlank(providerNo)) {
            return "";
        }
        Optional<Provider> provider = providerCache.computeIfAbsent(
                providerNo, key -> Optional.ofNullable(providerDao.getProvider(key)));
        String name = provider.map(Provider::getFormattedName).orElse(providerNo);
        String suffix = provider.filter(p -> !ACTIVE_PROVIDER_STATUS.equals(p.getStatus()))
                .map(p -> inactiveMark)
                .orElse("");
        return name + suffix;
    }

    private static String inactiveMark(Locale locale) {
        return " (" + LocaleUtils.getMessage(locale, "admin.provider.formStatusInactive") + ")";
    }

    private static String validateOriginalPage(String candidate, String contextPath) {
        String safeContextPath = StringUtils.defaultString(contextPath);
        String fallback = safeContextPath + "/appointment/addappointment";
        String prefix = safeContextPath.isEmpty() ? "/" : safeContextPath + "/";
        if (candidate == null || candidate.isEmpty() || !candidate.startsWith(prefix)
                || hasControlCharacter(candidate)) {
            return fallback;
        }
        String pathWithinApp = candidate.substring(safeContextPath.length());
        if (pathWithinApp.startsWith("//") || pathWithinApp.startsWith("/\\")) {
            return fallback;
        }
        return candidate;
    }

    private static boolean hasControlCharacter(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < 0x20 || c == 0x7f) {
                return true;
            }
        }
        return false;
    }

    private static List<DemographicPatientPickerViewModel.HiddenField> collectParams(
            HttpServletRequest request,
            Set<String> excluded) {
        List<DemographicPatientPickerViewModel.HiddenField> fields = new ArrayList<>();
        Enumeration<String> names = request.getParameterNames();
        while (names.hasMoreElements()) {
            String name = names.nextElement();
            if (excluded.contains(name)) {
                continue;
            }
            fields.add(new DemographicPatientPickerViewModel.HiddenField(
                    name, StringUtils.defaultString(request.getParameter(name))));
        }
        return fields;
    }

    private static List<DemographicPatientPickerViewModel.HiddenField> namedParams(
            HttpServletRequest request,
            List<String> names) {
        List<DemographicPatientPickerViewModel.HiddenField> fields = new ArrayList<>(names.size());
        for (String name : names) {
            fields.add(new DemographicPatientPickerViewModel.HiddenField(
                    name, StringUtils.defaultString(request.getParameter(name))));
        }
        return fields;
    }

    private static String encodeUriComponent(String value) {
        return URLEncoder.encode(StringUtils.defaultString(value), StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static int parseIntOrDefault(String raw, int fallback) {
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

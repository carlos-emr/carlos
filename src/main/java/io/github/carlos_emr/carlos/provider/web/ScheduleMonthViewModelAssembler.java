/*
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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/appointmentprovideradminmonth.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Collections;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.ResourceBundle;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.DateInMonthTable;
import io.github.carlos_emr.Dict;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.appt.ApptUtil;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.SiteChoice;
import io.github.carlos_emr.carlos.commn.dao.MyGroupAccessRestrictionDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleHolidayDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.commn.model.MyGroupAccessRestriction;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;
import io.github.carlos_emr.carlos.commn.model.ScheduleHoliday;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.web.ScheduleMonthViewModel.CalendarDay;
import io.github.carlos_emr.carlos.provider.web.ScheduleMonthViewModel.CalendarWeek;
import io.github.carlos_emr.carlos.provider.web.ScheduleMonthViewModel.GroupOption;
import io.github.carlos_emr.carlos.provider.web.ScheduleMonthViewModel.MiniDay;
import io.github.carlos_emr.carlos.provider.web.ScheduleMonthViewModel.MiniMonth;
import io.github.carlos_emr.carlos.provider.web.ScheduleMonthViewModel.MiniWeek;
import io.github.carlos_emr.carlos.provider.web.ScheduleMonthViewModel.ProviderOption;
import io.github.carlos_emr.carlos.provider.web.ScheduleMonthViewModel.ScheduleEntry;
import io.github.carlos_emr.carlos.provider.web.ScheduleMonthViewModel.Settings;
import io.github.carlos_emr.carlos.provider.web.ScheduleMonthViewModel.Shortcuts;
import io.github.carlos_emr.carlos.provider.web.ScheduleMonthViewModel.SiteOption;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;

/**
 * Assembles {@link ScheduleMonthViewModel} for {@code provider/appointmentprovideradminmonth.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class ScheduleMonthViewModelAssembler {

    private static final int NAME_MAX_LEN = 15;

    private final SecurityInfoManager rights;
    private final UserPropertyDAO userPropertyDao;
    private final ScheduleHolidayDao scheduleHolidayDao;
    private final MyGroupDao myGroupDao;
    private final ProviderDao providerDao;
    private final ScheduleDateDao scheduleDateDao;
    private final MyGroupAccessRestrictionDao myGroupAccessRestrictionDao;
    private final SiteDao siteDao;

    /**
     * Creates the assembler.
     *
     * @param rights                      SecurityInfoManager for site/team privilege checks
     * @param userPropertyDao             UserPropertyDAO for resource URL override
     * @param scheduleHolidayDao          ScheduleHolidayDao for holiday shading and labels
     * @param myGroupDao                  MyGroupDao for schedule group lists and membership
     * @param providerDao                 ProviderDao for active provider lists and names
     * @param scheduleDateDao             ScheduleDateDao for monthly availability entries
     * @param myGroupAccessRestrictionDao MyGroupAccessRestrictionDao for viewer restrictions
     * @param siteDao                     SiteDao for multisite clinic selection
     */
    public ScheduleMonthViewModelAssembler(
            SecurityInfoManager rights,
            UserPropertyDAO userPropertyDao,
            ScheduleHolidayDao scheduleHolidayDao,
            MyGroupDao myGroupDao,
            ProviderDao providerDao,
            ScheduleDateDao scheduleDateDao,
            MyGroupAccessRestrictionDao myGroupAccessRestrictionDao,
            SiteDao siteDao) {
        this.rights = rights;
        this.userPropertyDao = userPropertyDao;
        this.scheduleHolidayDao = scheduleHolidayDao;
        this.myGroupDao = myGroupDao;
        this.providerDao = providerDao;
        this.scheduleDateDao = scheduleDateDao;
        this.myGroupAccessRestrictionDao = myGroupAccessRestrictionDao;
        this.siteDao = siteDao;
    }

    /**
     * Builds the immutable month-sheet view model for the current request.
     *
     * @param request HttpServletRequest supplying date, provider, group, and site parameters
     * @param user    LoggedInInfo signed-in user
     * @param locale  Locale for month names, labels, and keyboard shortcut keys
     * @return ScheduleMonthViewModel immutable view model
     */
    public ScheduleMonthViewModel assemble(HttpServletRequest request, LoggedInInfo user, Locale locale) {
        HttpSession session = request.getSession(false);
        String contextPath = Objects.toString(request.getContextPath(), "");
        String curUserNo = resolveUserNo(user, session);
        String userFirstName = sessionAttribute(session, "userfirstname");
        String userLastName = sessionAttribute(session, "userlastname");
        ProviderPreference pref = resolvePreference(session);

        String myGroupNo = request.getParameter("mygroup_no") == null
                ? pref.getMyGroupNo() : request.getParameter("mygroup_no");
        if (myGroupNo == null) {
            myGroupNo = ".default";
        }
        int startHour = pref.getStartHour() != null ? pref.getStartHour() : 8;
        int endHour = pref.getEndHour() != null ? pref.getEndHour() : 18;
        int everyMin = ProviderPreference.slotMinutes(pref);
        int view = 0;

        List<String> formNamesList = new ArrayList<>(nonNullCollection(pref.getAppointmentScreenForms()));
        Collections.sort(formNamesList);
        List<String> eformIds = new ArrayList<>();
        for (ProviderPreference.EformLink eform : nonNullCollection(pref.getAppointmentScreenEForms())) {
            eformIds.add(String.valueOf(eform.getAppointmentScreenEForm()));
        }

        boolean isMyGroupNoNumber = isInteger(myGroupNo);
        String requestedProviderView = request.getParameter("providerview");
        String providerView;
        if (isMyGroupNoNumber) {
            providerView = requestedProviderView == null
                    ? (myGroupNo.equals(".default") ? curUserNo : myGroupNo) : requestedProviderView;
        } else {
            providerView = requestedProviderView == null
                    ? (myGroupNo.equals(".default") ? curUserNo : ("_grp_" + myGroupNo)) : requestedProviderView;
        }

        List<MyGroupAccessRestriction> viewerRestrictions =
                nonNullList(myGroupAccessRestrictionDao.findByProviderNo(curUserNo));
        ScheduleWeekLink.Target weekViewTarget = ScheduleWeekLink.weekTarget(
                providerView,
                pref.getMyGroupNo(),
                providerNo -> {
                    Provider weekViewProvider = providerDao.getProvider(providerNo);
                    return weekViewProvider == null ? null : weekViewProvider.getFullName();
                },
                restrictedNo -> viewerRestrictions.stream()
                        .anyMatch(restriction -> restrictedNo.equals(restriction.getMyGroupNo())));

        boolean isSiteAccessPrivacy = hasReadRight(user, "_site_access_privacy");
        boolean isTeamAccessPrivacy = hasReadRight(user, "_team_access_privacy");
        boolean isTeamOnly = hasReadRight(user, "_team_schedule_only");

        boolean bMultisites = IsPropertiesOn.isMultisitesEnable();
        List<Site> sites = new ArrayList<>();
        List<Site> curUserSites = new ArrayList<>();
        List<String> siteProviderNos = new ArrayList<>();
        List<String> siteGroups = new ArrayList<>();
        String selectedSite = null;
        Map<String, String> siteBgColor = new HashMap<>();
        Map<String, String> currentSiteMap = new HashMap<>();
        if (bMultisites) {
            sites = nonNullList(siteDao.getAllActiveSites());
            if (isSiteAccessPrivacy || isTeamAccessPrivacy) {
                curUserSites = nonNullList(siteDao.getActiveSitesByProviderNo(curUserNo));
            } else {
                curUserSites = sites;
            }
            // A requested or remembered clinic counts only while it is one this login is offered.
            String requestSite = request.getParameter("site");
            if (requestSite != null) {
                requestSite = SiteChoice.offeredOrNull(requestSite, curUserSites);
                if (session != null) {
                    session.setAttribute("site_selected", requestSite);
                }
            }
            String storedSite = session == null ? null : (String) session.getAttribute("site_selected");
            selectedSite = SiteChoice.offeredOrNull(requestSite == null ? storedSite : requestSite, curUserSites);
            if ((isSiteAccessPrivacy || isTeamAccessPrivacy) && selectedSite == null) {
                siteProviderNos = nonNullList(siteDao.getProviderNoBySiteManagerProviderNo(curUserNo));
                siteGroups = nonNullList(siteDao.getGroupBySiteManagerProviderNo(curUserNo));
            }
            for (Site site : curUserSites) {
                currentSiteMap.put(site.getName(), "Y");
            }
            currentSiteMap.put("NONE", "Y");
            if (selectedSite != null) {
                siteProviderNos = nonNullList(siteDao.getProviderNoBySiteLocation(selectedSite));
                siteGroups = nonNullList(siteDao.getGroupBySiteLocation(selectedSite));
            }
            for (Site site : sites) {
                siteBgColor.put(site.getName(), site.getBgColor());
            }
        }

        CarlosProperties properties = CarlosProperties.getInstance();
        String prov = Objects.toString(properties.getProperty("billregion", ""), "").trim().toUpperCase(Locale.ROOT);
        String resourceBaseUrl = Objects.toString(properties.getProperty("resource_base_url"), "");
        UserProperty resourceProp = userPropertyDao.getProp("resource_baseurl");
        if (resourceProp != null && resourceProp.getValue() != null) {
            resourceBaseUrl = resourceProp.getValue();
        }

        GregorianCalendar now = new GregorianCalendar();
        int curYear = now.get(Calendar.YEAR);
        int curMonth = now.get(Calendar.MONTH) + 1;
        int curDay = now.get(Calendar.DAY_OF_MONTH);
        int year = curYear;
        int month = curMonth;
        int day = curDay;
        if (!StringUtils.isNullOrEmpty(request.getParameter("year"))
                && !StringUtils.isNullOrEmpty(request.getParameter("month"))) {
            year = Integer.parseInt(request.getParameter("year").trim());
            month = Integer.parseInt(request.getParameter("month").trim());
            day = StringUtils.isNullOrEmpty(request.getParameter("day"))
                    ? 1 : Integer.parseInt(request.getParameter("day").trim());
        }

        Locale effectiveLocale = locale != null ? locale : Locale.getDefault();
        ResourceBundle prop = LocaleUtils.getBundle(effectiveLocale);
        String[] months = new String[]{
                prop.getString("provider.appointmentprovideradminmonth.msgJanuary"),
                prop.getString("provider.appointmentprovideradminmonth.msgFebruary"),
                prop.getString("provider.appointmentprovideradminmonth.msgMarch"),
                prop.getString("provider.appointmentprovideradminmonth.msgApril"),
                prop.getString("provider.appointmentprovideradminmonth.msgMay"),
                prop.getString("provider.appointmentprovideradminmonth.msgJune"),
                prop.getString("provider.appointmentprovideradminmonth.msgJuly"),
                prop.getString("provider.appointmentprovideradminmonth.msgAugust"),
                prop.getString("provider.appointmentprovideradminmonth.msgSeptember"),
                prop.getString("provider.appointmentprovideradminmonth.msgOctober"),
                prop.getString("provider.appointmentprovideradminmonth.msgNovember"),
                prop.getString("provider.appointmentprovideradminmonth.msgDecember")
        };

        now = new GregorianCalendar(year, month - 1, day);
        year = now.get(Calendar.YEAR);
        month = now.get(Calendar.MONTH) + 1;
        day = now.get(Calendar.DAY_OF_MONTH);
        String strYear = String.valueOf(year);
        String strMonth = month > 9 ? String.valueOf(month) : "0" + month;
        String strDay = day > 9 ? String.valueOf(day) : "0" + day;

        Map<String, String> holidays = loadHolidays(year, month);
        Properties groupMembers = new Properties();
        if (providerView.startsWith("_grp_")) {
            String curGrp = providerView.substring(5);
            for (MyGroup member : nonNullList(myGroupDao.getGroupByGroupNo(curGrp))) {
                groupMembers.setProperty(member.getId().getProviderNo(), curGrp);
            }
        }

        List<Provider> monthProviders = nonNullList(providerDao.getActiveProviders());
        Set<String> restrictedGroups = new HashSet<>();
        for (MyGroupAccessRestriction restriction : viewerRestrictions) {
            restrictedGroups.add(restriction.getMyGroupNo());
        }
        Set<String> restrictedProviders = ScheduleWeekLink.restrictedProviders(
                restrictedGroups, key -> nonNullList(myGroupDao.getGroupByGroupNo(key)));
        Set<String> teamMembers = new HashSet<>();
        if (isTeamOnly) {
            Provider viewer = providerDao.getProvider(curUserNo);
            if (viewer != null && viewer.getTeam() != null && !viewer.getTeam().isBlank()) {
                List<String> members = providerDao.getProvidersInTeam(viewer.getTeam());
                if (members != null) {
                    teamMembers.addAll(members);
                }
            }
            teamMembers.add(curUserNo);
        }
        boolean scopeSite = bMultisites && (isSiteAccessPrivacy || isTeamAccessPrivacy || selectedSite != null);
        Set<String> visibleProviders = ScheduleWeekLink.monthProviders(
                monthProviders.stream().map(Provider::getProviderNo).toList(),
                restrictedProviders, isTeamOnly, teamMembers, scopeSite, siteProviderNos);
        if (weekViewTarget != null && !visibleProviders.contains(weekViewTarget.providerNo())) {
            weekViewTarget = null;
        }

        Dict providerNameBean = new Dict();
        List<GroupOption> groupOptions = new ArrayList<>();
        List<ProviderOption> providerOptions = new ArrayList<>();
        if (!isTeamOnly) {
            for (MyGroup group : nonNullList(myGroupDao.searchmygroupno())) {
                String groupNo = group.getId().getMyGroupNo();
                if (!restrictedGroups.contains(groupNo)
                        && (!scopeSite || siteGroups.contains(groupNo))) {
                    groupOptions.add(new GroupOption(
                            "_grp_" + groupNo,
                            prop.getString("provider.appointmentprovideradminmonth.formGRP") + ": " + groupNo,
                            providerView.contains("_grp_") && myGroupNo.equals(groupNo)));
                }
            }
        }
        for (Provider provider : monthProviders) {
            if (!visibleProviders.contains(provider.getProviderNo())) {
                continue;
            }
            providerNameBean.setDef(provider.getProviderNo(), provider.getLastName() + "," + provider.getFirstName());
            providerOptions.add(new ProviderOption(
                    provider.getProviderNo(),
                    providerNameBean.getShortDef(provider.getProviderNo(), "", NAME_MAX_LEN),
                    providerView.equals(provider.getProviderNo())));
        }

        List<SiteOption> siteOptions = new ArrayList<>();
        for (Site site : curUserSites) {
            siteOptions.add(new SiteOption(
                    site.getName(),
                    SiteChoice.cssColor(site.getBgColor(), ""),
                    site.getName().equals(selectedSite)));
        }

        List<CalendarWeek> weeks = buildMainCalendar(
                contextPath, year, month, providerView, visibleProviders, restrictedGroups,
                scopeSite, siteGroups, groupMembers, holidays, providerNameBean,
                bMultisites, currentSiteMap, selectedSite, sites);

        GregorianCalendar lastCal = new GregorianCalendar(year, month - 2, day);
        MiniMonth lastMonth = buildMiniMonth(
                contextPath, lastCal.get(Calendar.YEAR), lastCal.get(Calendar.MONTH) + 1,
                lastCal.get(Calendar.DAY_OF_MONTH), months, weekViewTarget, true);
        GregorianCalendar nextCal = new GregorianCalendar(year, month + 1, day);
        MiniMonth nextMonth = buildMiniMonth(
                contextPath, nextCal.get(Calendar.YEAR), nextCal.get(Calendar.MONTH) + 1,
                nextCal.get(Calendar.DAY_OF_MONTH), months, weekViewTarget, false);

        // Keep raw month-1 / month+1 arithmetic for prev/next links (scripts/schedule-date-navigation.test.js).
        String prevMonthUrl = contextPath + LocalAddress.of("/provider/providercontrol")
                .with("year", year).with("month", month - 1).with("day", day)
                .with("displaymode", "month").with("dboperation", "searchappointmentmonth")
                .with("providerview", providerView);
        String nextMonthUrl = contextPath + LocalAddress.of("/provider/providercontrol")
                .with("year", year).with("month", month + 1).with("day", day)
                .with("displaymode", "month").with("dboperation", "searchappointmentmonth")
                .with("providerview", providerView);
        String viewAllUrl = contextPath + LocalAddress.of("/provider/providercontrol")
                .with("year", curYear).with("month", curMonth).with("day", curDay)
                .with("view", view).with("displaymode", "day")
                .with("dboperation", "searchappointmentday").with("viewall", 1);
        String todayUrl = contextPath + LocalAddress.of("/provider/providercontrol")
                .with("year", curYear).with("month", curMonth).with("day", curDay)
                .with("view", view).with("displaymode", "day")
                .with("dboperation", "searchappointmentday");
        String siteBaseUrl = contextPath + LocalAddress.of("/provider/providercontrol")
                .with("year", year).with("month", month).with("day", 1)
                .with("view", view).with("displaymode", "month")
                .with("dboperation", "searchappointmentmonth");

        Shortcuts shortcuts = buildShortcuts(
                contextPath, prop, prov, curUserNo, userFirstName, userLastName,
                strYear, strMonth, year, month, curYear, curMonth, curDay,
                startHour, endHour, everyMin, myGroupNo, resourceBaseUrl);

        Settings settings = new Settings(
                contextPath + "/provider/ViewProviderUpdatePreference",
                curUserNo,
                startHour,
                endHour,
                everyMin,
                eformIds,
                formNamesList,
                contextPath + "/provider/ViewTabAlertsRefresh",
                siteBaseUrl,
                myGroupNo,
                providerView,
                "1".equals(request.getParameter("viewall")) ? "0" : "1",
                shortcuts);

        return new ScheduleMonthViewModel(
                strYear,
                strMonth,
                strDay,
                months[(month + 11) % 12],
                months[(month + 10) % 12],
                months[month % 12],
                prevMonthUrl,
                nextMonthUrl,
                viewAllUrl,
                todayUrl,
                contextPath + "/provider/providercontrol",
                view,
                StringUtils.noNull(request.getParameter("curProvider")),
                StringUtils.noNull(request.getParameter("curProviderName")),
                bMultisites,
                SiteChoice.cssColor(selectedSite == null ? null : siteBgColor.get(selectedSite), "#FFFFFF"),
                siteOptions,
                "all".equals(providerView),
                groupOptions,
                providerOptions,
                weeks,
                lastMonth,
                nextMonth,
                settings);
    }

    private Map<String, String> loadHolidays(int year, int month) {
        Map<String, String> holidays = new HashMap<>();
        List<ScheduleHoliday> rows = nonNullList(scheduleHolidayDao.findAfterDate(
                ConversionUtils.fromDateString((year - 1) + "-" + month + "-01")));
        for (ScheduleHoliday holiday : rows) {
            holidays.put(ConversionUtils.toDateString(holiday.getId()), Objects.toString(holiday.getHolidayName(), ""));
        }
        return holidays;
    }

    private List<CalendarWeek> buildMainCalendar(
            String contextPath,
            int year,
            int month,
            String providerView,
            Set<String> visibleProviders,
            Set<String> restrictedGroups,
            boolean scopeSite,
            List<String> siteGroups,
            Properties groupMembers,
            Map<String, String> holidays,
            Dict providerNameBean,
            boolean bMultisites,
            Map<String, String> currentSiteMap,
            String selectedSite,
            List<Site> sites) {
        DateInMonthTable monthTable = new DateInMonthTable(year, month - 1, 1);
        int[][] dateGrid = monthTable.getMonthDateGrid();
        GregorianCalendar nextMonthCal = new GregorianCalendar(year, month - 1, 1);
        nextMonthCal.add(GregorianCalendar.MONTH, 1);

        List<String> requested = new ArrayList<>(visibleProviders);
        if (providerView.startsWith("_grp_")) {
            String requestedGroup = providerView.substring(5);
            if (restrictedGroups.contains(requestedGroup)
                    || (scopeSite && !siteGroups.contains(requestedGroup))) {
                requested.clear();
            } else {
                requested.retainAll(groupMembers.stringPropertyNames());
            }
        } else if (!"all".equals(providerView)) {
            requested.retainAll(Collections.singleton(providerView));
        }

        List<ScheduleDate> scheduleDates = requested.isEmpty() ? List.of()
                : nonNullList(scheduleDateDao.search_scheduledate_teamp(
                        ConversionUtils.fromDateString(year + "-" + month + "-01"),
                        ConversionUtils.fromDateString(nextMonthCal.get(Calendar.YEAR) + "-"
                                + (nextMonthCal.get(Calendar.MONTH) + 1) + "-01"),
                        'A', requested));

        Iterator<ScheduleDate> iterator = scheduleDates.iterator();
        boolean fetchNext = true;
        ScheduleDate current = null;
        List<CalendarWeek> weeks = new ArrayList<>(dateGrid.length);
        for (int[] row : dateGrid) {
            List<CalendarDay> days = new ArrayList<>(7);
            for (int col = 0; col < 7; col++) {
                int dayNum = row[col];
                if (dayNum == 0) {
                    days.add(new CalendarDay(true, 0, false, "", "", List.of()));
                    continue;
                }
                String dateKey = year + "-" + MyDateFormat.getDigitalXX(month) + "-" + MyDateFormat.getDigitalXX(dayNum);
                String holidayName = holidays.get(dateKey);
                boolean isHoliday = holidayName != null;
                List<ScheduleEntry> entries = new ArrayList<>();
                while (fetchNext ? iterator.hasNext() : true) {
                    current = fetchNext ? iterator.next() : current;
                    if (!ConversionUtils.toDateString(current.getDate()).equals(dateKey)) {
                        fetchNext = false;
                        break;
                    }
                    fetchNext = true;
                    if ("0".equals(String.valueOf(current.getAvailable()))) {
                        continue;
                    }
                    if (!visibleProviders.contains(current.getProviderNo())) {
                        continue;
                    }
                    boolean showSiteBadge = bMultisites
                            && currentSiteMap.get(current.getReason()) != null
                            && (selectedSite == null || "NONE".equals(current.getReason())
                                    || selectedSite.equals(current.getReason()))
                            && current.getReason() != null && !current.getReason().trim().isEmpty();
                    String badgeBg = showSiteBadge
                            ? SiteChoice.cssColor(ApptUtil.getColorFromLocation(sites, current.getReason()), "") : "";
                    String badgeText = showSiteBadge
                            ? ApptUtil.getShortNameFromLocation(sites, current.getReason()) : "";
                    entries.add(new ScheduleEntry(
                            providerNameBean.getShortDef(current.getProviderNo(), "", NAME_MAX_LEN),
                            Objects.toString(current.getHour(), ""),
                            showSiteBadge,
                            badgeBg,
                            badgeText));
                }
                String dayUrl = contextPath + LocalAddress.of("/provider/providercontrol")
                        .with("year", year).with("month", MyDateFormat.getDigitalXX(month))
                        .with("day", MyDateFormat.getDigitalXX(dayNum)).with("view", 0)
                        .with("displaymode", "day").with("dboperation", "searchappointmentday");
                days.add(new CalendarDay(false, dayNum, isHoliday, Objects.toString(holidayName, ""), dayUrl, entries));
            }
            weeks.add(new CalendarWeek(days));
        }
        return weeks;
    }

    private MiniMonth buildMiniMonth(
            String contextPath,
            int year,
            int month,
            int selectedDay,
            String[] months,
            ScheduleWeekLink.Target weekViewTarget,
            boolean isLastMonth) {
        int[][] dateGrid = new DateInMonthTable(year, month - 1, 1).getMonthDateGrid();
        List<MiniWeek> weeks = new ArrayList<>(dateGrid.length);
        for (int i = 0; i < dateGrid.length; i++) {
            String weekHref = ScheduleWeekLink.href(
                    contextPath, year, month, dateGrid[i][0] == 0 ? 1 : dateGrid[i][0], weekViewTarget);
            List<MiniDay> days = new ArrayList<>(7);
            for (int j = 0; j < 7; j++) {
                int dayNum = dateGrid[i][j];
                if (dayNum == 0) {
                    days.add(new MiniDay(true, 0, false, ""));
                } else {
                    String dayUrl = contextPath + LocalAddress.of("/provider/providercontrol")
                            .with("year", year).with("month", MyDateFormat.getDigitalXX(month))
                            .with("day", MyDateFormat.getDigitalXX(dayNum)).with("view", 0)
                            .with("displaymode", "day").with("dboperation", "searchappointmentday");
                    days.add(new MiniDay(false, dayNum, dayNum == selectedDay, dayUrl));
                }
            }
            weeks.add(new MiniWeek(i + 1, weekHref, days));
        }
        String heading = isLastMonth
                ? year + "-" + month + " " + months[(month + 11) % 12]
                : months[(month + 11) % 12] + " " + year + "-" + month;
        String navTitle = isLastMonth
                ? "Last Month: " + months[(month + 10) % 12]
                : "Next Month: " + months[month % 12];
        String navUrl = contextPath + LocalAddress.of("/provider/providercontrol")
                .with("year", year).with("month", month).with("day", selectedDay)
                .with("displaymode", "month").with("dboperation", "searchappointmentmonth");
        return new MiniMonth(heading, navUrl, navTitle, weeks);
    }

    private Shortcuts buildShortcuts(
            String contextPath,
            ResourceBundle prop,
            String prov,
            String curUserNo,
            String userFirstName,
            String userLastName,
            String strYear,
            String strMonth,
            int year,
            int month,
            int curYear,
            int curMonth,
            int curDay,
            int startHour,
            int endHour,
            int everyMin,
            String myGroupNo,
            String resourceBaseUrl) {
        String fullName = URLEncoder.encode(userFirstName + " " + userLastName, StandardCharsets.UTF_8);
        String calendarUrl = contextPath + "/share/CalendarPopup?urlfrom=" + contextPath
                + "/provider/providercontrol&year=" + strYear + "&month=" + strMonth
                + "&param=" + URLEncoder.encode("&view=0&displaymode=day&dboperation=searchappointmentday", StandardCharsets.UTF_8);
        String prefUrl = contextPath + LocalAddress.of("/provider/ViewProviderPreference")
                .with("provider_no", curUserNo).with("start_hour", startHour)
                .with("end_hour", endHour).with("every_min", everyMin).with("mygroup_no", myGroupNo);
        return new Shortcuts(
                keyCode(prop, "global.adminShortcut"), contextPath + "/admin/ViewAdmin",
                keyCode(prop, "global.billingShortcut"),
                contextPath + LocalAddress.of("/billing/CA/" + prov + "/ViewBillingReportCenter")
                        .with("displaymode", "billreport").with("providerview", curUserNo),
                keyCode(prop, "global.calendarShortcut"), calendarUrl,
                keyCode(prop, "global.edocShortcut"),
                contextPath + LocalAddress.of("/documentManager/ViewDocumentReport")
                        .with("function", "providers").with("functionid", curUserNo),
                keyCode(prop, "global.resourcesShortcut"), resourceBaseUrl,
                keyCode(prop, "global.helpShortcut"), resourceBaseUrl,
                keyCode(prop, "global.ticklerShortcut"), contextPath + "/tickler/ViewTicklerMain",
                prop.getString("global.tickler"),
                keyCode(prop, "global.labShortcut"), contextPath + "/web/inboxhub/Inboxhub?method=displayInboxForm",
                prop.getString("global.lab"),
                keyCode(prop, "global.msgShortcut"),
                contextPath + "/messenger/DisplayMessages?providerNo=" + URLEncoder.encode(curUserNo, StandardCharsets.UTF_8)
                        + "&userName=" + fullName,
                keyCode(prop, "global.monthShortcut"),
                contextPath + LocalAddress.of("/provider/providercontrol")
                        .with("year", year).with("month", month).with("day", 1).with("view", 0)
                        .with("displaymode", "month").with("dboperation", "searchappointmentmonth"),
                keyCode(prop, "global.conShortcut"),
                contextPath + "/encounter/IncomingConsultation?providerNo=" + URLEncoder.encode(curUserNo, StandardCharsets.UTF_8)
                        + "&userName=" + fullName,
                keyCode(prop, "global.reportShortcut"), contextPath + "/report/ViewReportindex",
                keyCode(prop, "global.prefShortcut"), prefUrl,
                keyCode(prop, "global.searchShortcut"), contextPath + "/demographic/ViewSearch",
                keyCode(prop, "global.dayShortcut"),
                contextPath + LocalAddress.of("/provider/providercontrol")
                        .with("year", curYear).with("month", curMonth).with("day", curDay).with("view", 0)
                        .with("displaymode", "day").with("dboperation", "searchappointmentday"),
                keyCode(prop, "global.viewShortcut"),
                keyCode(prop, "global.workflowShortcut"), contextPath + "/oscarWorkflow/WorkFlowList",
                prop.getString("global.workflow"),
                keyCode(prop, "global.btnLogoutShortcut"), contextPath + "/logoutPage");
    }

    private boolean hasReadRight(LoggedInInfo user, String objectName) {
        return user != null && rights.hasPrivilege(user, objectName, SecurityInfoManager.READ, null);
    }

    private static int keyCode(ResourceBundle prop, String key) {
        try {
            return Integer.parseInt(prop.getString(key).trim());
        } catch (RuntimeException ignored) {
            return -1;
        }
    }

    private static String resolveUserNo(LoggedInInfo user, HttpSession session) {
        if (user != null && user.getLoggedInProviderNo() != null) {
            return user.getLoggedInProviderNo();
        }
        return sessionAttribute(session, "user");
    }

    private static String sessionAttribute(HttpSession session, String name) {
        if (session == null) {
            return "";
        }
        Object value = session.getAttribute(name);
        return value == null ? "" : value.toString();
    }

    private static ProviderPreference resolvePreference(HttpSession session) {
        if (session != null) {
            Object pref = session.getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE);
            if (pref instanceof ProviderPreference providerPreference) {
                return providerPreference;
            }
        }
        return new ProviderPreference();
    }

    private static boolean isInteger(String value) {
        if (value == null) {
            return false;
        }
        try {
            Integer.parseInt(value);
            return true;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private static <T> Collection<T> nonNullCollection(Collection<T> value) {
        return value == null ? List.of() : value;
    }

    private static <T> List<T> nonNullList(List<T> value) {
        return value == null ? List.of() : value;
    }
}

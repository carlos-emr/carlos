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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/appointmentprovideradminday.jsp,
 * appointmentFormsLinks.jspf, and appointmentPregnancy.jspf.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.text.WordUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.appt.ApptStatusData;
import io.github.carlos_emr.carlos.carlosrx.RxPageResolver;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.SiteChoice;
import io.github.carlos_emr.carlos.commn.dao.MyGroupAccessRestrictionDao;
import io.github.carlos_emr.carlos.commn.dao.MyGroupDao;
import io.github.carlos_emr.carlos.commn.dao.PregnancyFormsDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.commn.model.LookupList;
import io.github.carlos_emr.carlos.commn.model.LookupListItem;
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.commn.model.MyGroupAccessRestriction;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.commn.model.SystemMessage;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.ClinicMessageManager;
import io.github.carlos_emr.carlos.managers.LookupListManager;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.service.SchedulePageScriptService;
import io.github.carlos_emr.carlos.provider.web.ScheduleDayViewModel.AppointmentCell;
import io.github.carlos_emr.carlos.provider.web.ScheduleDayViewModel.ClinicMessageItem;
import io.github.carlos_emr.carlos.provider.web.ScheduleDayViewModel.FormLink;
import io.github.carlos_emr.carlos.provider.web.ScheduleDayViewModel.GroupOption;
import io.github.carlos_emr.carlos.provider.web.ScheduleDayViewModel.ProviderOption;
import io.github.carlos_emr.carlos.provider.web.ScheduleDayViewModel.QuickLinkItem;
import io.github.carlos_emr.carlos.provider.web.ScheduleDayViewModel.QuickSearchMessages;
import io.github.carlos_emr.carlos.provider.web.ScheduleDayViewModel.ScheduleColumn;
import io.github.carlos_emr.carlos.provider.web.ScheduleDayViewModel.Settings;
import io.github.carlos_emr.carlos.provider.web.ScheduleDayViewModel.Shortcuts;
import io.github.carlos_emr.carlos.provider.web.ScheduleDayViewModel.SiteOption;
import io.github.carlos_emr.carlos.provider.web.ScheduleDayViewModel.TimeRow;
import io.github.carlos_emr.carlos.schedule.service.LegacyScheduleDayPreloader;
import io.github.carlos_emr.carlos.schedule.service.ScheduleViewAuditService;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleResourceResolver;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleViewRoute;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleWallClock;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.util.UtilMisc;
import io.github.carlos_emr.carlos.utility.AppointmentQuickLinks;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.NavPath;
import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * Assembles {@link ScheduleDayViewModel} for {@code provider/appointmentprovideradminday.jsp},
 * replacing all inline scriptlets, custom access tags, and auto-refresh meta tags (DEF-260, DEF-279).
 *
 * @since 2027-01-01
 */
@Service
public class ScheduleDayViewModelAssembler {

    private static final int TIMELINE_GRACE_OFFSET_MINUTES = 6;
    private static final String DEFAULT_TEMPLATE_COLOR = "#486ebd";
    private static final List<String> NO_COUNT_STATUS = List.of("C", "CS", "CV", "N", "NS", "NV");
    private static final Pattern PREVENTION_LINE = Pattern.compile("\\[[^=\\]]*=([^\\]]*)\\](?:\\r?\\n)?");

    private final SecurityInfoManager rights;
    private final UserPropertyDAO userPropertyDao;
    private final ProviderDao providerDao;
    private final ProviderPreferenceDao providerPreferenceDao;
    private final SiteDao siteDao;
    private final MyGroupDao myGroupDao;
    private final MyGroupAccessRestrictionDao myGroupAccessRestrictionDao;
    private final ScheduleTemplateCodeDao scheduleTemplateCodeDao;
    private final ScheduleDateDao scheduleDateDao;
    private final ProviderSiteDao providerSiteDao;
    private final LookupListManager lookupListManager;
    private final PreventionManager preventionManager;
    private final LegacyScheduleDayPreloader legacyScheduleDayPreloader;
    private final ScheduleResourceResolver scheduleResourceResolver;
    private final ClinicMessageManager clinicMessageManager;
    private final ScheduleViewAuditService scheduleViewAuditService;
    private final SchedulePageScriptService schedulePageScriptService;
    private final MainMenuViewModelAssembler mainMenuViewModelAssembler;
    private final TabAlertsRefreshViewModelAssembler tabAlerts;

    /**
     * Creates the assembler with all dependencies required by the legacy day/week schedule view.
     */
    public ScheduleDayViewModelAssembler(
            SecurityInfoManager rights,
            UserPropertyDAO userPropertyDao,
            ProviderDao providerDao,
            ProviderPreferenceDao providerPreferenceDao,
            SiteDao siteDao,
            MyGroupDao myGroupDao,
            MyGroupAccessRestrictionDao myGroupAccessRestrictionDao,
            ScheduleTemplateCodeDao scheduleTemplateCodeDao,
            ScheduleDateDao scheduleDateDao,
            ProviderSiteDao providerSiteDao,
            LookupListManager lookupListManager,
            PreventionManager preventionManager,
            LegacyScheduleDayPreloader legacyScheduleDayPreloader,
            ScheduleResourceResolver scheduleResourceResolver,
            ClinicMessageManager clinicMessageManager,
            ScheduleViewAuditService scheduleViewAuditService,
            SchedulePageScriptService schedulePageScriptService,
            MainMenuViewModelAssembler mainMenuViewModelAssembler,
            TabAlertsRefreshViewModelAssembler tabAlerts) {
        this.rights = rights;
        this.userPropertyDao = userPropertyDao;
        this.providerDao = providerDao;
        this.providerPreferenceDao = providerPreferenceDao;
        this.siteDao = siteDao;
        this.myGroupDao = myGroupDao;
        this.myGroupAccessRestrictionDao = myGroupAccessRestrictionDao;
        this.scheduleTemplateCodeDao = scheduleTemplateCodeDao;
        this.scheduleDateDao = scheduleDateDao;
        this.providerSiteDao = providerSiteDao;
        this.lookupListManager = lookupListManager;
        this.preventionManager = preventionManager;
        this.legacyScheduleDayPreloader = legacyScheduleDayPreloader;
        this.scheduleResourceResolver = scheduleResourceResolver;
        this.clinicMessageManager = clinicMessageManager;
        this.scheduleViewAuditService = scheduleViewAuditService;
        this.schedulePageScriptService = schedulePageScriptService;
        this.mainMenuViewModelAssembler = mainMenuViewModelAssembler;
        this.tabAlerts = tabAlerts;
    }

    /**
     * Builds the immutable day- or week-schedule view model for the current request and records the audit entry.
     *
     * @param request HttpServletRequest supplying view, date, and provider parameters
     * @param user    LoggedInInfo authenticated user
     * @param locale  Locale for formatting dates and labels
     * @return ScheduleDayViewModel immutable view model
     */
    public ScheduleDayViewModel assemble(HttpServletRequest request, LoggedInInfo user, Locale locale) {
        HttpSession session = request.getSession();
        String ctx = Objects.toString(request.getContextPath(), "");
        Locale effectiveLocale = locale != null ? locale : Locale.getDefault();
        ResourceBundle bundle = LocaleUtils.getBundle(effectiveLocale);
        CarlosProperties props = CarlosProperties.getInstance();
        String loggedInProviderNo = user.getLoggedInProviderNo();
        String rxEntryPath = RxPageResolver.prescribe(user);

        String userFirstName = sessionAttribute(session, "userfirstname");
        String userLastName = sessionAttribute(session, "userlastname");
        String titleUser = WordUtils.capitalize(userLastName + ", " + StringUtils.substring(userFirstName, 0, 1));
        String prov = Objects.toString(props.getProperty("billregion", ""), "").trim().toUpperCase(Locale.ROOT);
        String defaultBillingForm = Objects.toString(props.getProperty("default_view"), "");

        boolean isSiteAccessPrivacy = hasReadRight(user, "_site_access_privacy");
        boolean isTeamAccessPrivacy = hasReadRight(user, "_team_access_privacy");
        boolean isTeamScheduleOnly = hasReadRight(user, "_team_schedule_only");
        boolean billingRights = hasReadRight(user, "_billing");
        boolean doctorLinkRights = hasReadRight(user, "_appointment.doctorLink");
        boolean masterLinkRights = hasReadRight(user, "_masterLink");
        boolean canOpenProgramWrite = rights.hasPrivilege(user, "_program", SecurityInfoManager.WRITE, null);
        boolean showDayLink = hasReadRight(user, "_day");
        boolean showMonthLink = hasReadRight(user, "_month");

        Map<Integer, LookupListItem> reasonCodesMap = loadReasonCodes(user);
        boolean isPreventionWarningDisabled = preventionManager.isDisabled();

        boolean bMultisites = IsPropertiesOn.isMultisitesEnable();
        List<Site> sites = List.of();
        List<Site> curUserSites = List.of();
        List<String> siteProviderNos = List.of();
        List<String> siteGroups = List.of();
        String selectedSite = null;
        Map<String, String> siteBgColor = new HashMap<>();
        Map<String, String> currentSiteMap = new HashMap<>();
        if (bMultisites) {
            sites = nonNullList(siteDao.getAllActiveSites());
            if (isSiteAccessPrivacy || isTeamAccessPrivacy) {
                curUserSites = nonNullList(siteDao.getActiveSitesByProviderNo(loggedInProviderNo));
            } else {
                curUserSites = sites;
            }
            selectedSite = SiteChoice.offeredOrNull((String) session.getAttribute("site_selected"), curUserSites);
            if (selectedSite != null) {
                siteProviderNos = nonNullList(siteDao.getProviderNoBySiteLocation(selectedSite));
                siteGroups = nonNullList(siteDao.getGroupBySiteLocation(selectedSite));
            } else if (isSiteAccessPrivacy || isTeamAccessPrivacy) {
                siteProviderNos = nonNullList(siteDao.getProviderNoBySiteManagerProviderNo(loggedInProviderNo));
                siteGroups = nonNullList(siteDao.getGroupBySiteManagerProviderNo(loggedInProviderNo));
            }
            for (Site site : curUserSites) {
                currentSiteMap.put(site.getName(), "Y");
            }
            for (Site site : sites) {
                siteBgColor.put(site.getName(), site.getBgColor());
            }
        }

        ProviderPreference providerPreference = ProviderPreference.orDefaults(
                providerPreferenceDao.find(loggedInProviderNo), loggedInProviderNo);
        String myGroupNo = providerPreference.getMyGroupNo() == null ? ".default" : providerPreference.getMyGroupNo();
        int startHour = providerPreference.getStartHour();
        int endHour = providerPreference.getEndHour();
        int everyMin = ProviderPreference.slotMinutes(providerPreference);
        String defaultServiceType = (String) session.getAttribute("default_servicetype");
        if (defaultServiceType == null) {
            defaultServiceType = providerPreference.getDefaultServiceType();
        }
        if (defaultServiceType == null) {
            defaultServiceType = "";
        }

        Collection<ProviderPreference.QuickLink> quickLinkCollection = nonNullCollection(
                providerPreference.getAppointmentScreenQuickLinks());
        List<String> formNamesList = new ArrayList<>(nonNullCollection(providerPreference.getAppointmentScreenForms()));
        Collections.sort(formNamesList);
        Collection<ProviderPreference.EformLink> eFormIdCollection = nonNullCollection(
                providerPreference.getAppointmentScreenEForms());
        int truncateLimit = Math.max(1, providerPreference.getAppointmentScreenLinkNameDisplayLength());
        List<String> eformIds = eFormIdCollection.stream()
                .map(link -> String.valueOf(link.getAppointmentScreenEForm()))
                .toList();

        boolean prescriptionQrCodes = providerPreference.isPrintQrCodeOnPrescriptions();
        UserProperty oldEchartLink = userPropertyDao.getProp(loggedInProviderNo, UserProperty.HIDE_OLD_ECHART_LINK_IN_APPT);
        boolean showOldEchartLink = oldEchartLink == null || !"Y".equals(oldEchartLink.getValue());

        int lenLimitedL = "true".equalsIgnoreCase(props.getProperty("APPT_SHOW_FULL_NAME", "")) ? 25 : 11;
        int lenLimitedS = 3;
        int len = lenLimitedL;
        int view = "1".equals(request.getParameter("view")) ? 1 : 0;
        boolean bDispTemplatePeriod = "yes".equals(props.getProperty("receptionist_alt_view"));

        String resourceBaseUrl = Objects.toString(props.getProperty("resource_base_url"), "");
        UserProperty rbu = userPropertyDao.getProp("resource_baseurl");
        if (rbu != null && rbu.getValue() != null) {
            resourceBaseUrl = rbu.getValue();
        }

        boolean isWeekView = "true".equals(request.getParameter("weekView"));
        String provNum = request.getParameter("provider_no");
        if (provNum == null || provNum.isBlank()) {
            isWeekView = false;
        }
        boolean isLegacyRequested = ScheduleViewRoute.legacyRequested(request);
        boolean isMobileOptimized = session.getAttribute("mobileOptimized") != null;
        ScheduleResourceResolver.ScheduleResource authorizedTarget = null;
        if (isWeekView || view != 0) {
            authorizedTarget = scheduleResourceResolver.resolveLegacyZoom(
                    user, myGroupNo, selectedSite, bMultisites, isMobileOptimized,
                    request.getParameter("curProvider"), isWeekView ? provNum : null).orElse(null);
            if (isWeekView || authorizedTarget == null) {
                view = 0;
            }
            if (authorizedTarget == null) {
                isWeekView = false;
            }
        }
        ScheduleResourceResolver.ScheduleResource legacyZoom = isLegacyRequested ? authorizedTarget : null;

        Provider quickLinkProvider = null;
        if (!isWeekView && quickLinkCollection.stream()
                .anyMatch(link -> link.getUrl() != null && link.getUrl().contains("${providerOhip}"))) {
            quickLinkProvider = providerDao.getProvider(loggedInProviderNo);
        }

        GregorianCalendar cal = new GregorianCalendar();
        int curYear = cal.get(Calendar.YEAR);
        int curMonth = cal.get(Calendar.MONTH) + 1;
        int curDay = cal.get(Calendar.DAY_OF_MONTH);
        int year = parseIntParam(request.getParameter("year"), curYear);
        int month = parseIntParam(request.getParameter("month"), curMonth);
        int day = parseIntParam(request.getParameter("day"), curDay);

        cal = new GregorianCalendar(year, month - 1, day);
        boolean weekendsEnabled = true;
        int weekViewDays = 7;
        if (isWeekView) {
            UserProperty weekViewWeekendProp = userPropertyDao.getProp(
                    loggedInProviderNo, UserProperty.SCHEDULE_WEEK_VIEW_WEEKENDS);
            if (weekViewWeekendProp != null && StringUtils.trimToNull(weekViewWeekendProp.getValue()) != null) {
                weekendsEnabled = Boolean.parseBoolean(weekViewWeekendProp.getValue());
            }
            weekViewDays = weekendsEnabled ? 7 : 5;
            cal.add(Calendar.DATE, -(cal.get(Calendar.DAY_OF_WEEK) - (weekendsEnabled ? 1 : 2)));
        }
        int week = cal.get(Calendar.WEEK_OF_YEAR);
        year = cal.get(Calendar.YEAR);
        month = cal.get(Calendar.MONTH) + 1;
        day = cal.get(Calendar.DAY_OF_MONTH);

        String strDate = year + "-" + month + "-" + day;
        String monthDay = String.format("%02d", month) + "-" + String.format("%02d", day);
        String formatDate = formatDisplayDate(strDate, effectiveLocale, bundle);
        String strYear = String.valueOf(year);
        String strMonth = month > 9 ? String.valueOf(month) : "0" + month;
        String strDay = day > 9 ? String.valueOf(day) : "0" + day;

        Date curDate = new Date();
        SimpleDateFormat formatHour = new SimpleDateFormat("HH");
        SimpleDateFormat formatMin = new SimpleDateFormat("mm");
        SimpleDateFormat formatAdate = new SimpleDateFormat("yyyyMMdd");
        int curH = Integer.parseInt(formatHour.format(curDate));
        int totalM = Integer.parseInt(formatMin.format(curDate)) + curH * 60 - TIMELINE_GRACE_OFFSET_MINUTES;
        boolean isToday = formatAdate.format(curDate).equals(strYear + strMonth + strDay);
        boolean isTimeline = "true".equalsIgnoreCase(props.getProperty("display_timeline", "true"));

        Calendar apptDate = Calendar.getInstance();
        apptDate.set(year, month - 1, day);
        Calendar minDate = Calendar.getInstance();
        minDate.set(minDate.get(Calendar.YEAR), minDate.get(Calendar.MONTH), minDate.get(Calendar.DATE));
        String allowDay = apptDate.equals(minDate) ? "Yes" : "No";
        minDate.add(Calendar.DATE, 7);
        String allowWeek = apptDate.before(minDate) ? "Yes" : "No";

        Properties providerBean = resolveProviderBean(session);
        String viewAll = request.getParameter("viewall") == null ? "0" : request.getParameter("viewall");
        UserProperty nameLenProp = userPropertyDao.getProp(loggedInProviderNo, UserProperty.PATIENT_NAME_LENGTH);
        int nameLength = 0;
        if (nameLenProp != null && nameLenProp.getValue() != null) {
            try {
                nameLength = Integer.parseInt(nameLenProp.getValue());
            } catch (NumberFormatException ignored) {
                nameLength = 0;
            }
            if (nameLength > 0) {
                len = lenLimitedS = lenLimitedL = nameLength;
            }
        }

        int numProvider;
        int numAvailProvider = 0;
        String[] curProviderNo;
        String[] curProviderName;
        boolean isSingleProviderSaved = myGroupNo != null && providerBean.get(myGroupNo) != null;
        if (legacyZoom != null && !isWeekView) {
            numProvider = 1;
            curProviderNo = new String[]{legacyZoom.providerNo()};
            curProviderName = new String[]{legacyZoom.name()};
        } else if (isSingleProviderSaved) {
            numProvider = 1;
            curProviderNo = new String[]{myGroupNo};
            Provider savedProvider = providerDao.getProvider(myGroupNo);
            curProviderName = new String[]{savedProvider == null ? myGroupNo : savedProvider.getFullName()};
        } else if (view == 0) {
            if (selectedSite != null) {
                numProvider = siteDao.site_searchmygroupcount(myGroupNo, selectedSite).intValue();
                List<String> siteProviders = nonNullList(providerSiteDao.findByProviderNoBySiteName(selectedSite));
                for (ScheduleDate result : nonNullList(scheduleDateDao.search_numgrpscheduledate(
                        myGroupNo, ConversionUtils.fromDateString(strDate)))) {
                    if (siteProviders.contains(result.getProviderNo())) {
                        numAvailProvider++;
                    }
                }
            } else {
                numProvider = nonNullList(myGroupDao.getGroupByGroupNo(myGroupNo)).size();
                numAvailProvider = nonNullList(scheduleDateDao.search_numgrpscheduledate(
                        myGroupNo, ConversionUtils.fromDateString(strDate))).size();
            }
            if (numProvider == 0 || isTeamScheduleOnly || isMobileOptimized) {
                numProvider = 1;
                curProviderNo = new String[]{loggedInProviderNo};
                curProviderName = new String[]{userLastName + ", " + userFirstName};
            } else {
                if (!isWeekView && nameLength <= 0) {
                    boolean showAll = "1".equals(viewAll);
                    int visibleProviderCount = showAll ? numProvider : numAvailProvider;
                    if (visibleProviderCount >= 5) {
                        lenLimitedL = 2;
                        lenLimitedS = 3;
                    } else if (!showAll && numAvailProvider == 2) {
                        lenLimitedL = 20;
                        lenLimitedS = 10;
                        len = 20;
                    } else if (!showAll && numAvailProvider == 1) {
                        lenLimitedL = 30;
                        lenLimitedS = 30;
                        len = 30;
                    }
                }
                List<MyGroup> members = new ArrayList<>(nonNullList(myGroupDao.getGroupByGroupNo(myGroupNo)));
                if (selectedSite != null) {
                    List<String> siteProviders = nonNullList(providerSiteDao.findByProviderNoBySiteName(selectedSite));
                    members = members.stream()
                            .filter(member -> siteProviders.contains(member.getId().getProviderNo()))
                            .toList();
                } else {
                    members.sort(MyGroup.MyGroupNoViewOrderComparator);
                }
                curProviderNo = members.stream().map(member -> member.getId().getProviderNo()).toArray(String[]::new);
                numProvider = curProviderNo.length;
                if (numProvider == 0) {
                    curProviderNo = new String[]{loggedInProviderNo};
                    curProviderName = new String[]{userLastName + ", " + userFirstName};
                    numProvider = 1;
                } else {
                    curProviderName = LegacyScheduleDayPreloader.providerNames(providerDao, curProviderNo);
                }
            }
        } else {
            numProvider = 1;
            curProviderNo = new String[]{authorizedTarget.providerNo()};
            curProviderName = new String[]{authorizedTarget.name()};
        }

        if (isWeekView && authorizedTarget != null && (isLegacyRequested || !isSingleProviderSaved)
                && !Arrays.asList(curProviderNo).contains(authorizedTarget.providerNo())) {
            curProviderNo = Arrays.copyOf(curProviderNo, numProvider + 1);
            curProviderName = Arrays.copyOf(curProviderName, numProvider + 1);
            curProviderNo[numProvider] = authorizedTarget.providerNo();
            curProviderName[numProvider] = authorizedTarget.name();
            numProvider++;
        }

        int navView = view;
        String resolvedCurProvider = (authorizedTarget != null && !isWeekView) ? authorizedTarget.providerNo() : null;
        String resolvedCurProviderName = (authorizedTarget != null && !isWeekView) ? authorizedTarget.name() : null;
        String curProviderString = resolvedCurProvider != null
                ? "&curProvider=" + SafeEncode.forUriComponent(resolvedCurProvider).replace("~", "%7E") : "";
        String curProviderNameString = resolvedCurProviderName != null
                ? "&curProviderName=" + SafeEncode.forUriComponent(resolvedCurProviderName).replace("~", "%7E") : "";
        String viewString = view == 0 ? "&view=0" : "&view=1" + curProviderString + curProviderNameString;
        if (legacyZoom != null) {
            viewString += "&scheduleView=legacy";
        }
        if (isWeekView) {
            view = 1;
        } else if ("day".equals(request.getParameter("displaymode")) && !"1".equals(request.getParameter("viewall"))) {
            view = 1;
            if (curProviderNo[0] == null || curProviderName[0] == null) {
                curProviderNo = new String[]{loggedInProviderNo};
                curProviderName = new String[]{userLastName + ", " + userFirstName};
            }
        }

        Map<String, ScheduleTemplateCode> templateCodeMap = new HashMap<>();
        for (ScheduleTemplateCode stc : nonNullList(scheduleTemplateCodeDao.findAll())) {
            templateCodeMap.put(String.valueOf(stc.getCode()), stc);
        }

        String visibleProviderNos = Arrays.stream(curProviderNo)
                .filter(p -> p != null && !p.isEmpty())
                .collect(Collectors.joining(","));

        String calendarView = legacyZoom == null ? "&view=0" : viewString;
        String encodedCalendarViewAll = SafeEncode.forUriComponent(Objects.toString(viewAll, "")).replace("~", "%7E");
        String calendarUrl = ctx + "/share/CalendarPopup?urlfrom=" + ctx + "/provider/providercontrol"
                + "&year=" + strYear + "&month=" + strMonth
                + "&param=" + URLEncoder.encode(
                        calendarView + "&displaymode=day&dboperation=searchappointmentday&viewall=" + encodedCalendarViewAll,
                        StandardCharsets.UTF_8);
        if (isWeekView) {
            String calendarWeekProvider = authorizedTarget != null ? authorizedTarget.providerNo() : Objects.toString(provNum, "");
            calendarUrl += URLEncoder.encode(
                    "&weekView=true&provider_no=" + SafeEncode.forUriComponent(calendarWeekProvider).replace("~", "%7E"),
                    StandardCharsets.UTF_8);
        }

        String weekQuerySuffix = isWeekView
                ? "&weekView=true&provider_no=" + SafeEncode.forUriComponent(Objects.toString(provNum, "")) : "";
        String encodedViewAll = SafeEncode.forUriComponent(viewAll);
        // Preserve raw day arithmetic for scripts/schedule-date-navigation.test.js.
        String prevNavUrl = ctx + "/provider/providercontrol?year=" + year + "&month=" + month
                + "&day=" + (isWeekView ? day - 7 : day - 1) + viewString
                + "&displaymode=day&dboperation=searchappointmentday" + weekQuerySuffix + "&viewall=" + encodedViewAll;
        String nextNavUrl = ctx + "/provider/providercontrol?year=" + year + "&month=" + month
                + "&day=" + (isWeekView ? day + 7 : day + 1) + viewString
                + "&displaymode=day&dboperation=searchappointmentday" + weekQuerySuffix + "&viewall=" + encodedViewAll;

        MainMenuViewModel menu = mainMenuViewModelAssembler.assemble(request, user);
        int agedConsultCount = menu.canOpenConsultations()
                ? tabAlerts.assemble("oscar_aged_consults", user).count() : 0;

        List<SiteOption> siteOptions = new ArrayList<>();
        for (Site site : curUserSites) {
            siteOptions.add(new SiteOption(
                    site.getName(),
                    SiteChoice.cssColor(site.getBgColor(), ""),
                    site.getName().equals(selectedSite)));
        }

        List<MyGroupAccessRestriction> restrictions = nonNullList(
                myGroupAccessRestrictionDao.findByProviderNo(loggedInProviderNo));
        List<GroupOption> groupOptions = new ArrayList<>();
        List<ProviderOption> providerOptions = new ArrayList<>();
        List<Provider> activeProviders = nonNullList(providerDao.getActiveProviders());
        if (!isTeamScheduleOnly) {
            for (MyGroup group : nonNullList(myGroupDao.searchmygroupno())) {
                String groupNo = group.getId().getMyGroupNo();
                if (!isRestricted(restrictions, groupNo)
                        && (!bMultisites || siteGroups.isEmpty() || siteGroups.contains(groupNo))) {
                    groupOptions.add(new GroupOption("_grp_" + groupNo, groupNo, myGroupNo.equals(groupNo)));
                }
            }
        }
        for (Provider provider : activeProviders) {
            if (isRestricted(restrictions, provider.getProviderNo())) {
                continue;
            }
            if (isTeamScheduleOnly || !bMultisites || siteProviderNos.isEmpty()
                    || siteProviderNos.contains(provider.getProviderNo())) {
                providerOptions.add(new ProviderOption(
                        provider.getProviderNo(),
                        provider.getFormattedName(),
                        myGroupNo.equals(provider.getProviderNo())));
            }
        }

        String activeWeekProviderName = "";
        List<ProviderOption> weekProviderOptions = new ArrayList<>();
        if (isWeekView) {
            for (int i = 0; i < numProvider; i++) {
                boolean selected = curProviderNo[i].equals(provNum);
                if (selected) {
                    activeWeekProviderName = curProviderName[i];
                }
                weekProviderOptions.add(new ProviderOption(curProviderNo[i], curProviderName[i], selected));
            }
        }

        List<ClinicMessageItem> clinicMessages = loadClinicMessages(user, selectedSite, loggedInProviderNo, session);

        int me = -1;
        for (int i = 0; i < numProvider; i++) {
            if (loggedInProviderNo.equals(curProviderNo[i])) {
                me = i;
                break;
            }
        }
        int iterMax = isWeekView ? weekViewDays : numProvider;
        int weekProviderIdx = 0;
        if (isWeekView && numProvider > 1) {
            for (int i = 0; i < numProvider; i++) {
                if (provNum.equals(curProviderNo[i])) {
                    weekProviderIdx = i;
                }
            }
        }

        List<LegacyScheduleDayPreloader.ColumnRequest> preloadColumns = new ArrayList<>(iterMax);
        LocalDate firstColumnDate = LocalDate.of(year, month, day);
        for (int colIdx = 0; colIdx < iterMax; colIdx++) {
            int providerIndex = isWeekView ? weekProviderIdx : colIdx;
            if (curProviderNo[providerIndex] == null) {
                continue;
            }
            preloadColumns.add(new LegacyScheduleDayPreloader.ColumnRequest(
                    providerIndex, curProviderNo[providerIndex],
                    isWeekView ? firstColumnDate.plusDays(colIdx) : firstColumnDate));
        }
        boolean hideUnavailableOthers = request.getParameter("viewall") == null || "0".equals(request.getParameter("viewall"));
        boolean loadDoctorColors = view == 1 && !isWeekView && doctorLinkRights
                && "yes".equals(props.getProperty("ENABLE_APPT_DOC_COLOR"));
        LegacyScheduleDayPreloader.PreloadedSchedule preloadedSchedule = legacyScheduleDayPreloader.preload(
                user, preloadColumns, me, hideUnavailableOthers, 0, startHour, endHour,
                bDispTemplatePeriod, everyMin, bMultisites, selectedSite, currentSiteMap,
                isPreventionWarningDisabled, loadDoctorColors);

        boolean showAlerts = "true".equals(props.getProperty("displayAlertsOnScheduleScreen", ""));
        boolean showNotes = "true".equals(props.getProperty("displayNotesOnScheduleScreen", ""));
        boolean showTypeWithReason = "yes".equalsIgnoreCase(props.getProperty("SHOW_APPT_TYPE_WITH_REASON"));
        boolean showShortLetters = "true".equals(props.getProperty("APPT_SHOW_SHORT_LETTERS", "false"));
        boolean showEformInAppt = "yes".equals(props.getProperty("eform_in_appointment"));
        boolean showDocColor = "yes".equals(props.getProperty("ENABLE_APPT_DOC_COLOR"));
        boolean showDaySheetButton = props.isPropertyActive("view.appointmentdaysheetbutton");
        boolean toggleReasonEnabled = !"no".equalsIgnoreCase(props.getProperty("TOGGLE_REASON_BY_PROVIDER", "yes"));
        boolean showPregnancy = "true".equalsIgnoreCase(props.getProperty("appt_pregnancy", "false"));
        String httpsExplanation = LocaleUtils.getMessage(
                effectiveLocale, "provider.providerpreference.js.quickLinkHttpsRequired");
        String ticklerMsgPrefix = bundle.getString("provider.appointmentProviderAdminDay.ticklerMsg");
        String versionMsgPrefix = bundle.getString("provider.appointmentProviderAdminDay.versionMsg");
        String rosterMsgPrefix = bundle.getString("provider.appointmentProviderAdminDay.rosterMsg");

        List<ScheduleColumn> columns = new ArrayList<>();
        LocalDate firstShown = null;
        LocalDate lastShown = null;
        Set<String> shownProviders = new LinkedHashSet<>();
        Set<Integer> shownPatients = new HashSet<>();
        boolean altColor = true;
        int colCounter = 0;
        ApptStatusData statusHelper = new ApptStatusData();

        for (LegacyScheduleDayPreloader.ColumnRequest column : preloadColumns) {
            int pIdx = column.providerIndex();
            String colProviderNo = curProviderNo[pIdx];
            String colProviderName = curProviderName[pIdx];
            LocalDate shownDate = column.date();
            String colStrYear = strYear;
            String colStrMonth = strMonth;
            String colStrDay = strDay;
            String colFormatDate = formatDate;
            int colYear = year;
            int colMonth = month;
            int colDay = day;
            if (isWeekView) {
                colYear = shownDate.getYear();
                colMonth = shownDate.getMonthValue();
                colDay = shownDate.getDayOfMonth();
                colStrYear = String.valueOf(colYear);
                colStrMonth = colMonth > 9 ? String.valueOf(colMonth) : "0" + colMonth;
                colStrDay = colDay > 9 ? String.valueOf(colDay) : "0" + colDay;
                colFormatDate = formatDisplayDate(colYear + "-" + colMonth + "-" + colDay, effectiveLocale, bundle);
            }

            LegacyScheduleDayPreloader.ColumnTemplate columnTemplate = preloadedSchedule.visibleColumns().get(column.key());
            if (columnTemplate == null) {
                continue;
            }
            int depth = columnTemplate.depth();
            List<Appointment> appointments = nonNullList(preloadedSchedule.appointments(colProviderNo, shownDate));
            firstShown = firstShown == null ? shownDate : firstShown;
            lastShown = shownDate;
            shownProviders.add(colProviderNo);

            int appointmentCount = 0;
            int firstDrawnMinute = startHour * 60;
            int endDrawnMinute = columnTemplate.endDrawnMinute(startHour, endHour);
            int visitsBefore = 0;
            int visitsAfter = 0;
            for (Appointment appointment : appointments) {
                LocalDate visitDate = ScheduleWallClock.localDate(appointment.getAppointmentDate());
                String trimmedStatus = appointment.getStatus() == null ? "" : appointment.getStatus().trim();
                if (!NO_COUNT_STATUS.contains(trimmedStatus) && appointment.getDemographicNo() != 0
                        && shownDate.equals(visitDate)
                        && (!bMultisites || selectedSite == null || "none".equals(selectedSite)
                                || selectedSite.equals(appointment.getLocation()))) {
                    appointmentCount++;
                }
                String site = appointment.getLocation() == null ? "" : appointment.getLocation().trim();
                boolean siteShown = !bMultisites
                        || (selectedSite == null && currentSiteMap.get(site) != null)
                        || site.equals(selectedSite);
                if (!shownDate.equals(visitDate) || !siteShown
                        || (!trimmedStatus.isEmpty() && NO_COUNT_STATUS.contains(trimmedStatus))) {
                    continue;
                }
                ScheduleWallClock.Interval taken = ScheduleWallClock.occupied(
                        shownDate, visitDate,
                        ScheduleWallClock.localTime(appointment.getStartTime()),
                        ScheduleWallClock.localTime(appointment.getEndTime())).orElse(null);
                if (taken != null && taken.lastMinute() < firstDrawnMinute) {
                    visitsBefore++;
                } else if (taken != null && taken.firstMinute() >= endDrawnMinute) {
                    visitsAfter++;
                }
            }

            altColor = !altColor;
            Iterator<Appointment> iterator = appointments.iterator();
            boolean fetchNext = true;
            boolean isFirstRowRendered = true;
            Appointment currentAppt = null;
            List<TimeRow> rows = new ArrayList<>();
            Date columnTicklerDate = ScheduleWallClock.date(shownDate);

            for (int ih = firstDrawnMinute; ih < endDrawnMinute; ih += depth) {
                int hourCursor = ih / 60;
                int minuteCursor = ih % 60;
                boolean evenHour = minuteCursor == 0;
                String code = columnTemplate.codeAt(ih);
                ScheduleTemplateCode templateCode = templateCodeMap.get(code);
                String codeColor = templateCode == null || StringUtils.isEmpty(templateCode.getColor())
                        ? DEFAULT_TEMPLATE_COLOR : templateCode.getColor();
                String codeDesc = templateCode == null ? "" : Objects.toString(templateCode.getDescription(), "");
                String codeDuration = templateCode == null ? "" : Objects.toString(templateCode.getDuration(), "");
                String codeConfirm = templateCode == null ? "" : Objects.toString(templateCode.getConfirm(), "");
                String startLabel = (hourCursor < 10 ? "0" : "") + hourCursor + ":"
                        + (minuteCursor < 10 ? "0" : "") + minuteCursor;
                String endLabel = (hourCursor < 10 ? "0" : "") + hourCursor + ":"
                        + ((minuteCursor + depth - 1) < 10 ? "0" : "") + (minuteCursor + depth - 1);
                String slotAddUrl = ctx + "/appointment/addappointment?provider_no="
                        + SafeEncode.forUriComponent(colProviderNo)
                        + "&bFirstDisp=true&year=" + SafeEncode.forUriComponent(colStrYear)
                        + "&month=" + SafeEncode.forUriComponent(colStrMonth)
                        + "&day=" + SafeEncode.forUriComponent(colStrDay)
                        + "&start_time=" + SafeEncode.forUriComponent(startLabel)
                        + "&end_time=" + SafeEncode.forUriComponent(endLabel)
                        + "&duration=" + SafeEncode.forUriComponent(codeDuration);
                String slotRangeTitle = MyDateFormat.getTimeXX_XXampm(hourCursor + ":" + (minuteCursor < 10 ? "0" : "") + minuteCursor)
                        + " - " + MyDateFormat.getTimeXX_XXampm(hourCursor + ":"
                                + ((minuteCursor + depth - 1) < 10 ? "0" : "") + (minuteCursor + depth - 1));
                boolean showTimeline = ih >= totalM && ih < totalM + depth && !isWeekView && isToday && isTimeline;

                List<AppointmentCell> cells = new ArrayList<>();
                while (fetchNext ? iterator.hasNext() : true) {
                    currentAppt = fetchNext ? iterator.next() : currentAppt;
                    int cellLen = fetchNext && !isFirstRowRendered ? lenLimitedS : lenLimitedL;
                    String strStartTime = ConversionUtils.toTimeString(currentAppt.getStartTime());
                    String strEndTime = ConversionUtils.toTimeString(currentAppt.getEndTime());
                    int startH = Integer.parseInt(strStartTime.substring(0, 2));
                    int startM = Integer.parseInt(strStartTime.substring(3, 5));
                    int endH = Integer.parseInt(strEndTime.substring(0, 2));
                    int endM = Integer.parseInt(strEndTime.substring(3, 5));
                    LocalDate visitDate = ScheduleWallClock.localDate(currentAppt.getAppointmentDate());
                    ScheduleWallClock.Interval taken = ScheduleWallClock.occupied(
                            shownDate, visitDate,
                            ScheduleWallClock.localTime(currentAppt.getStartTime()),
                            ScheduleWallClock.localTime(currentAppt.getEndTime())).orElse(null);
                    if (taken == null) {
                        fetchNext = true;
                        continue;
                    }
                    int firstMinute = taken.firstMinute();
                    int lastMinute = taken.lastMinute();
                    if (ih < firstMinute && ih + depth - 1 < firstMinute) {
                        fetchNext = false;
                        break;
                    }
                    if (ih > lastMinute) {
                        fetchNext = true;
                        continue;
                    }
                    int rowSpan = (lastMinute - ih) / depth + 1;
                    int demographicNo = currentAppt.getDemographicNo();
                    String status = currentAppt.getStatus() == null ? "" : currentAppt.getStatus().trim();
                    String sitename = currentAppt.getLocation() == null ? "" : currentAppt.getLocation().trim();
                    boolean isSiteShown = !bMultisites
                            || (selectedSite == null && currentSiteMap.get(sitename) != null)
                            || sitename.equals(selectedSite);
                    if (!isSiteShown) {
                        fetchNext = true;
                        continue;
                    }
                    if (demographicNo > 0 && !preloadedSchedule.readablePatients().contains(demographicNo)) {
                        fetchNext = true;
                        if (NO_COUNT_STATUS.contains(status)) {
                            continue;
                        }
                        isFirstRowRendered = false;
                        cells.add(restrictedCell(rowSpan));
                        continue;
                    }

                    fetchNext = true;
                    Demographic demographic = demographicNo != 0 ? preloadedSchedule.demographic(demographicNo) : null;
                    String name = buildPatientDisplayName(demographic, currentAppt);
                    String ticklerNote = "";
                    boolean hasTickler = false;
                    for (Tickler tickler : nonNullList(preloadedSchedule.ticklersFor(demographicNo, columnTicklerDate))) {
                        hasTickler = true;
                        if (tickler.getMessage() != null) {
                            ticklerNote = ticklerNote + "\n" + tickler.getMessage();
                        }
                    }
                    DemographicCust dCust = preloadedSchedule.demographicCust(demographicNo);
                    String ver = demographic == null ? "" : Objects.toString(demographic.getVer(), "");
                    String roster = demographic == null ? "" : Objects.toString(demographic.getRosterStatus(), "");
                    String demBday = "";
                    if (demographic != null && demographic.getMonthOfBirth() != null && demographic.getDateOfBirth() != null) {
                        demBday = demographic.getMonthOfBirth() + "-" + demographic.getDateOfBirth();
                    }
                    String reason = currentAppt.getReason() == null ? "" : currentAppt.getReason().trim();
                    String notes = currentAppt.getNotes() == null ? "" : currentAppt.getNotes().trim();
                    String type = currentAppt.getType() == null ? "" : currentAppt.getType();
                    String urgency = currentAppt.getUrgency();
                    String reasonCodeName = "";
                    if (currentAppt.getReasonCode() != null) {
                        LookupListItem item = reasonCodesMap.get(currentAppt.getReasonCode());
                        if (item != null && item.getLabel() != null) {
                            reason = item.getLabel().trim() + " " + reason;
                        }
                    }
                    if (!reason.isEmpty()) {
                        reasonCodeName = reason;
                    }
                    if (showTypeWithReason) {
                        reasonCodeName = type + (type.isEmpty() ? "" : " : ") + reasonCodeName;
                    }
                    String demographicAlert = dCust != null && dCust.getAlert() != null ? dCust.getAlert() : "";
                    String demographicNotes = dCust != null && dCust.getNotes() != null
                            ? DemographicCust.patientNotesText(dCust.getNotes()) : "";
                    String timeRange = startH + ":" + (startM >= 10 ? "" : "0") + startM
                            + "-" + endH + ":" + (endM >= 10 ? "" : "0") + endM;
                    String tooltipShort = SafeEncode.forHtmlContent(timeRange) + " "
                            + SafeEncode.forHtmlContent(name) + " "
                            + SafeEncode.forHtmlContent(reasonCodeName);
                    if (demographic != null) {
                        try {
                            String age = demographic.getAgeAsOf(new Date(), effectiveLocale);
                            if (age != null) {
                                name = name + " - " + age;
                            }
                        } catch (NumberFormatException ignored) {
                            // Unparseable birth date: render visit without age.
                        }
                    }
                    StringBuilder tooltipFull = new StringBuilder();
                    appendTooltipLine(tooltipFull, "<i class='fa-solid fa-person' aria-hidden='true'></i>", name);
                    appendTooltipLine(tooltipFull, "<i class='fa-regular fa-clock' aria-hidden='true'></i>", timeRange);
                    appendTooltipLine(tooltipFull, "<i class='fa-regular fa-user me-2' aria-hidden='true'></i>", type);
                    appendTooltipLine(tooltipFull, "<i class='fa-regular fa-circle-question' aria-hidden='true'></i>", reasonCodeName);
                    appendTooltipLine(tooltipFull, "<i class='fa-regular fa-note-sticky' aria-hidden='true'></i>", notes);
                    appendTooltipLine(tooltipFull, "<i class='fa-solid fa-triangle-exclamation' aria-hidden='true'></i>", ticklerNote);
                    appendTooltipLine(tooltipFull, "<i class='fa-solid fa-circle-exclamation me-2' aria-hidden='true'></i>", demographicAlert);
                    appendTooltipLine(tooltipFull, "<i class='fa-regular fa-comment' aria-hidden='true'></i>", demographicNotes);

                    String preventionWarning = "";
                    boolean prevUnavailable = !isPreventionWarningDisabled && preloadedSchedule.preventionWarningUnavailable(demographicNo);
                    if (!isPreventionWarningDisabled && demographicNo != 0 && !prevUnavailable) {
                        preventionWarning = formatPreventionWarning(
                                Objects.toString(preloadedSchedule.preventionWarning(demographicNo), ""));
                    }
                    if (preventionWarning.length() > 1) {
                        tooltipFull.append("<i class='fa-regular fa-bell' aria-hidden='true'></i> ").append(preventionWarning);
                    }
                    String fullTooltipStr = tooltipFull.toString().replaceAll("(?:<br>)+$", "");

                    statusHelper.setApptStatus(status);
                    shownPatients.add(demographicNo);
                    String nextStatus = statusHelper.getNextStatus();
                    String statusTitle = statusHelper.getTitleString(effectiveLocale);
                    String statusUpdateUrl = nextStatus != null && !nextStatus.isEmpty()
                            ? ctx + "/provider/AddStatus?appointment_no=" + currentAppt.getId()
                                    + "&provider_no=" + SafeEncode.forUriComponent(colProviderNo)
                                    + "&status=&statusch=" + SafeEncode.forUriComponent(nextStatus)
                                    + "&currentstatus=" + SafeEncode.forUriComponent(status)
                                    + "&year=" + colYear + "&month=" + colMonth + "&day=" + colDay
                                    + "&" + viewString.substring(1)
                                    + "&viewall=" + SafeEncode.forUriComponent(viewAll)
                                    + (isWeekView ? "&viewWeek=1" : "")
                            : "";
                    String shortLetterColor = SiteChoice.cssColor(statusHelper.getShortLetterColour(), "#FFFFFF");
                    String statusImageAlt = statusTitle.isEmpty() ? Objects.toString(statusHelper.getTitle(), "") : statusTitle;
                    String editUrl = ctx + "/appointment/editappointment?appointment_no="
                            + SafeEncode.forUriComponent(String.valueOf(currentAppt.getId()))
                            + "&provider_no=" + SafeEncode.forUriComponent(colProviderNo)
                            + "&year=" + visitDate.getYear()
                            + "&month=" + visitDate.getMonthValue()
                            + "&day=" + visitDate.getDayOfMonth()
                            + "&start_time=" + SafeEncode.forUriComponent(startH + ":" + startM)
                            + "&demographic_no=" + demographicNo
                            + "&dboperation=search";
                    String displayName = demographicNo == 0
                            ? "." + ((view == 0 && numAvailProvider != 1 && name.length() > cellLen)
                                    ? name.substring(0, cellLen).toUpperCase(effectiveLocale)
                                    : name.toUpperCase(effectiveLocale))
                            : (name.length() > cellLen ? name.substring(0, cellLen) : name);
                    String startTimeFull = (startH < 10 ? "0" : "") + startH + ":" + (startM < 10 ? "0" : "") + startM + ":00";
                    String visitDateStr = visitDate.getYear() + "-" + visitDate.getMonthValue() + "-" + visitDate.getDayOfMonth();
                    boolean showExpandedLinks = demographicNo != 0 && (cellLen == lenLimitedL || view != 0 || numAvailProvider == 1);
                    String encUrl = "";
                    if (showExpandedLinks && !isWeekView && showOldEchartLink) {
                        encUrl = ctx + "/encounter/IncomingEncounter?providerNo=" + SafeEncode.forUriComponent(loggedInProviderNo)
                                + "&appointmentNo=" + currentAppt.getId()
                                + "&demographicNo=" + demographicNo
                                + "&curProviderNo=" + SafeEncode.forUriComponent(colProviderNo)
                                + "&reason=" + URLEncoder.encode(reason, StandardCharsets.UTF_8)
                                + "&reasonCode=" + (currentAppt.getReasonCode() == null ? "" : currentAppt.getReasonCode())
                                + "&encType=" + URLEncoder.encode("face to face encounter with client", StandardCharsets.UTF_8)
                                + "&userName=" + URLEncoder.encode(userFirstName + " " + userLastName, StandardCharsets.UTF_8)
                                + "&curDate=" + curYear + "-" + curMonth + "-" + curDay
                                + "&appointmentDate=" + visitDate
                                + "&startTime=" + startTimeFull
                                + "&status=" + SafeEncode.forUriComponent(status)
                                + "&apptProvider_no=" + SafeEncode.forUriComponent(colProviderNo)
                                + "&providerview=" + SafeEncode.forUriComponent(colProviderNo);
                    }
                    String billingNewUrl = "";
                    String billingUnbillUrl = "";
                    if (showExpandedLinks && !isWeekView && billingRights) {
                        if (status.indexOf('B') == -1) {
                            billingNewUrl = ctx + "/billing?billRegion=" + URLEncoder.encode(prov, StandardCharsets.UTF_8)
                                    + "&billForm=" + URLEncoder.encode(defaultBillingForm, StandardCharsets.UTF_8)
                                    + "&hotclick=&appointment_no=" + currentAppt.getId()
                                    + "&status=" + SafeEncode.forUriComponent(status)
                                    + "&demographic_no=" + demographicNo
                                    + "&providerview=" + SafeEncode.forUriComponent(colProviderNo)
                                    + "&user_no=" + SafeEncode.forUriComponent(loggedInProviderNo)
                                    + "&apptProvider_no=" + SafeEncode.forUriComponent(colProviderNo)
                                    + "&xml_provider=" + SafeEncode.forUriComponent(colProviderNo)
                                    + "&appointment_date=" + visitDateStr
                                    + "&start_time=" + startTimeFull + "&bNewForm=1";
                        } else {
                            billingUnbillUrl = ctx + "/billing/CA/" + prov + "/BillingDeleteWithoutNo?status="
                                    + SafeEncode.forUriComponent(status) + "&appointment_no=" + currentAppt.getId();
                        }
                    }
                    String doctorColor = "";
                    if (showExpandedLinks && !isWeekView && doctorLinkRights && showDocColor && view == 1 && demographic != null) {
                        doctorColor = SiteChoice.cssColor(preloadedSchedule.doctorColor(demographic.getProviderNo()), "");
                    }
                    List<FormLink> formLinks = new ArrayList<>();
                    List<FormLink> eformLinks = new ArrayList<>();
                    List<QuickLinkItem> quickLinks = new ArrayList<>();
                    List<FormLink> pregnancyLinks = new ArrayList<>();
                    if (showExpandedLinks) {
                        for (String formName : formNamesList) {
                            String url = ctx + "/form/forwardshortcutname?formname=" + SafeEncode.forUriComponent(formName)
                                    + "&formId=0&provNo=" + SafeEncode.forUriComponent(Objects.toString(currentAppt.getProviderNo(), ""))
                                    + "&parentAjaxId=forms&demographic_no=" + demographicNo
                                    + "&appointmentNo=" + currentAppt.getId();
                            formLinks.add(new FormLink(truncate(formName, truncateLimit), formName, url));
                        }
                        for (ProviderPreference.EformLink eform : eFormIdCollection) {
                            String eformName = Objects.toString(eform.geteFormName(), "");
                            String url = ctx + "/eform/efmformadd_data?fid=" + eform.getAppointmentScreenEForm()
                                    + "&demographic_no=" + demographicNo + "&appointment=" + currentAppt.getId();
                            eformLinks.add(new FormLink(truncate(eformName, truncateLimit), eformName, url));
                        }
                        quickLinks = buildQuickLinks(
                                ctx, quickLinkCollection, truncateLimit, loggedInProviderNo,
                                String.valueOf(demographicNo), String.valueOf(currentAppt.getId()),
                                quickLinkProvider, demographic, httpsExplanation);
                        if (showPregnancy) {
                            pregnancyLinks = buildPregnancyLinks(ctx, demographicNo);
                        }
                    }

                    cells.add(new AppointmentCell(
                            false,
                            NO_COUNT_STATUS.contains(status),
                            true,
                            colProviderNo,
                            SiteChoice.cssColor(statusHelper.getBgColor(), "#FFFFFF"),
                            rowSpan,
                            String.valueOf(currentAppt.getId()),
                            bMultisites,
                            sitename,
                            SiteChoice.cssColor(siteBgColor.get(sitename), ""),
                            statusUpdateUrl,
                            statusTitle,
                            nextStatus != null && showShortLetters,
                            Objects.toString(statusHelper.getShortLetters(), ""),
                            shortLetterColor,
                            nextStatus != null && !showShortLetters ? ctx + "/images/" + statusHelper.getImageName() : "",
                            statusImageAlt,
                            "critical".equals(urgency),
                            demographicNo != 0,
                            hasTickler ? ctx + "/tickler/ViewTicklerMain?demoview=" + demographicNo : "",
                            hasTickler ? ticklerMsgPrefix + ": " + ticklerNote : "",
                            showAlerts && !demographicAlert.isEmpty(),
                            demographicAlert,
                            showNotes && !demographicNotes.isEmpty(),
                            demographicNotes,
                            demographicNo != 0 && doctorLinkRights && "##".equals(ver),
                            versionMsgPrefix + " " + ver,
                            demographicNo != 0 && doctorLinkRights && "FS".equalsIgnoreCase(roster),
                            demographicNo != 0 && doctorLinkRights && ("NR".equalsIgnoreCase(roster) || "PL".equalsIgnoreCase(roster)),
                            rosterMsgPrefix + " " + roster,
                            demographicNo != 0 && prevUnavailable,
                            demographicNo != 0 && !isPreventionWarningDisabled && !prevUnavailable && !preventionWarning.isEmpty(),
                            preventionWarning,
                            editUrl,
                            fullTooltipStr,
                            tooltipShort,
                            displayName,
                            reasonCodeName,
                            showExpandedLinks,
                            showExpandedLinks && showEformInAppt,
                            ctx + "/eform/efmformslistadd?parentAjaxId=eforms&demographic_no=" + demographicNo + "&appointment=" + currentAppt.getId(),
                            showExpandedLinks && !isWeekView && showOldEchartLink,
                            encUrl,
                            !billingNewUrl.isEmpty(),
                            billingNewUrl,
                            false,
                            "",
                            !billingUnbillUrl.isEmpty(),
                            billingUnbillUrl,
                            showExpandedLinks && masterLinkRights,
                            ctx + "/demographic/DemographicEdit?demographic_no=" + demographicNo
                                    + "&apptProvider=" + SafeEncode.forUriComponent(colProviderNo)
                                    + "&appointment=" + currentAppt.getId(),
                            showExpandedLinks && !isWeekView && doctorLinkRights,
                            ctx + rxEntryPath + "?providerNo=" + SafeEncode.forUriComponent(loggedInProviderNo)
                                    + "&demographicNo=" + demographicNo,
                            showExpandedLinks && !isWeekView && canOpenProgramWrite && demographicNo > 0,
                            ctx + "/programs/ProgramReferral?demographicNo=" + demographicNo,
                            doctorColor,
                            showExpandedLinks,
                            monthDay,
                            demBday,
                            formLinks,
                            eformLinks,
                            quickLinks,
                            pregnancyLinks));
                    isFirstRowRendered = false;
                }
                rows.add(new TimeRow(
                        showTimeline,
                        evenHour,
                        startLabel,
                        slotRangeTitle,
                        slotAddUrl,
                        codeConfirm,
                        allowDay,
                        allowWeek,
                        code,
                        SiteChoice.cssColor(codeColor, DEFAULT_TEMPLATE_COLOR),
                        codeDesc,
                        !DEFAULT_TEMPLATE_COLOR.equals(codeColor) ? "black" : "white",
                        cells));
            }
            columns.add(new ScheduleColumn(
                    colCounter++,
                    String.valueOf(isWeekView ? 100 / 7 : 100 / numProvider),
                    altColor,
                    true,
                    colProviderNo,
                    colProviderName,
                    colProviderName + " (" + appointmentCount + ") ",
                    ctx + "/provider/providercontrol?year=" + colYear + "&month=" + colMonth + "&day=" + colDay
                            + "&view=0&displaymode=day&dboperation=searchappointmentday",
                    showDaySheetButton,
                    toggleReasonEnabled,
                    visitsBefore,
                    visitsAfter,
                    String.format("%02d:%02d", firstDrawnMinute / 60, firstDrawnMinute % 60),
                    String.format("%02d:%02d", endDrawnMinute / 60, endDrawnMinute % 60),
                    rows));
        }

        if (firstShown != null) {
            scheduleViewAuditService.recordOpened(
                    request, user,
                    new ScheduleViewAuditService.View(
                            "legacy", isWeekView ? "week" : "day", firstShown, lastShown, List.copyOf(shownProviders)),
                    shownPatients);
        }

        String inboxUrl = ctx + "/web/inboxhub/Inboxhub?method=displayInboxForm";
        String unclaimedLabUrl = inboxUrl + "&unclaimed=1";
        boolean scheduleNavFlag = "1".equals(request.getParameter("scheduleNav"));
        String inboxHref = scheduleNavFlag ? inboxUrl + "&scheduleNav=1" : "#";
        String unclaimedLabHref = scheduleNavFlag ? unclaimedLabUrl + "&scheduleNav=1" : "#";

        String encodedUserName = URLEncoder.encode(userFirstName + " " + userLastName, StandardCharsets.UTF_8);
        String prefUrl = ctx + "/provider/ViewProviderPreference?provider_no=" + SafeEncode.forUriComponent(loggedInProviderNo)
                + "&start_hour=" + startHour + "&end_hour=" + endHour + "&every_min=" + everyMin
                + "&mygroup_no=" + SafeEncode.forUriComponent(myGroupNo);
        Shortcuts shortcuts = new Shortcuts(
                keyCode(bundle, "global.adminShortcut"), ctx + "/administration",
                keyCode(bundle, "global.calendarShortcut"), calendarUrl,
                keyCode(bundle, "global.edocShortcut"), menu.documentReportUrl(),
                keyCode(bundle, "global.resourcesShortcut"), resourceBaseUrl,
                keyCode(bundle, "global.helpShortcut"), resourceBaseUrl,
                keyCode(bundle, "global.ticklerShortcut"), ctx + "/tickler/ViewTicklerMain",
                bundle.getString("global.tickler"),
                keyCode(bundle, "global.labShortcut"), inboxUrl, bundle.getString("global.lab"),
                keyCode(bundle, "global.msgShortcut"),
                ctx + "/messenger/DisplayMessages?providerNo=" + SafeEncode.forUriComponent(loggedInProviderNo)
                        + "&userName=" + encodedUserName,
                keyCode(bundle, "global.monthShortcut"),
                ctx + "/provider/providercontrol?year=" + year + "&month=" + month + "&day=1" + viewString
                        + "&displaymode=month&dboperation=searchappointmentmonth",
                keyCode(bundle, "global.conShortcut"),
                ctx + "/encounter/IncomingConsultation?providerNo=" + SafeEncode.forUriComponent(loggedInProviderNo)
                        + "&userName=" + encodedUserName,
                keyCode(bundle, "global.reportShortcut"), ctx + "/report/ViewReportindex",
                keyCode(bundle, "global.prefShortcut"), prefUrl,
                keyCode(bundle, "global.searchShortcut"), ctx + "/demographic/ViewSearch",
                keyCode(bundle, "global.dayShortcut"),
                ctx + "/provider/providercontrol?year=" + curYear + "&month=" + curMonth + "&day=" + curDay
                        + viewString + "&displaymode=day&dboperation=searchappointmentday",
                keyCode(bundle, "global.viewShortcut"),
                keyCode(bundle, "global.workflowShortcut"), ctx + "/oscarWorkflow/WorkFlowList",
                bundle.getString("global.workflow"),
                keyCode(bundle, "global.btnLogoutShortcut"), ctx + "/logoutPage");

        QuickSearchMessages qsMessages = new QuickSearchMessages(
                bundle.getString("provider.appointmentProviderAdminDay.quickSearch.noPatientsFound"),
                bundle.getString("provider.appointmentProviderAdminDay.quickSearch.addNewPatient"),
                bundle.getString("provider.appointmentProviderAdminDay.quickSearch.badgeMasterFile"),
                bundle.getString("provider.appointmentProviderAdminDay.quickSearch.badgeEChart"),
                bundle.getString("provider.appointmentProviderAdminDay.quickSearch.badgePrescriptions"),
                bundle.getString("provider.appointmentProviderAdminDay.quickSearch.badgeApptTitle"),
                bundle.getString("provider.appointmentProviderAdminDay.quickSearch.labelDob"),
                bundle.getString("provider.appointmentProviderAdminDay.quickSearch.labelHin"),
                bundle.getString("provider.appointmentProviderAdminDay.quickSearch.noMrpAlert"),
                bundle.getString("provider.appointmentProviderAdminDay.quickSearch.noSlotsAlert"),
                bundle.getString("provider.appointmentProviderAdminDay.quickSearch.slotErrorAlert"));

        int refreshSeconds = Math.max(0, parseIntParam(props.getProperty("refresh.appointmentprovideradminday.jsp", "-1"), -1));
        Settings settings = new Settings(
                ctx,
                ctx + "/provider/ViewProviderUpdatePreference",
                loggedInProviderNo,
                startHour,
                endHour,
                everyMin,
                defaultServiceType,
                prescriptionQrCodes,
                eformIds,
                formNamesList,
                myGroupNo,
                selectedSite == null ? "none" : selectedSite,
                year, month, day,
                strYear, strMonth, strDay,
                curYear, curMonth, curDay,
                viewString,
                Objects.toString(request.getParameter("year"), ""),
                Objects.toString(request.getParameter("month"), ""),
                Objects.toString(request.getParameter("day"), ""),
                "1".equals(request.getParameter("viewall")) ? "0" : "1",
                rxEntryPath,
                refreshSeconds,
                ctx + "/status/SessionHeartbeat?autoRefresh=true",
                inboxUrl,
                unclaimedLabUrl,
                qsMessages,
                shortcuts);

        return new ScheduleDayViewModel(
                titleUser,
                isMobileOptimized,
                props.getProperty("OSCAR_START_TIME", "1"),
                "yes".equals(props.getProperty("SHOW_APPT_REASON", "no")),
                ctx,
                loggedInProviderNo,
                strYear + "-" + strMonth + "-" + strDay,
                visibleProviderNos,
                request.getParameter("viewall") != null ? request.getParameter("viewall") : "1",
                navView,
                isWeekView,
                week,
                formatDate,
                Objects.toString(provNum, ""),
                activeWeekProviderName,
                userFirstName + " " + userLastName,
                menu.logoUrl(),
                NavPath.requestPathMatches(request,
                        "/provider/providercontrol", "/provider/appointmentprovideradmin",
                        "/provider/appointmentprovideradminday"),
                "1".equals(request.getParameter("viewall")),
                prevNavUrl,
                nextNavUrl,
                calendarUrl,
                ctx + "/provider/providercontrol?year=" + curYear + "&month=" + curMonth + "&day=" + curDay
                        + viewString + "&displaymode=day&dboperation=searchappointmentday",
                ctx + "/provider/providercontrol?year=" + year + "&month=" + month + "&day=1"
                        + viewString + "&displaymode=month&dboperation=searchappointmentmonth",
                ctx + "/provider/ViewReceptionistFindProvider",
                ctx + "/demographic/SearchDemographic",
                ctx + "/provider/providercontrol?year=" + curYear + "&month=" + curMonth + "&day=" + curDay
                        + "&view=0&displaymode=day&dboperation=searchappointmentday&viewall=1",
                menu.logoutUrl(),
                menu.preferencesUrl(),
                menu.scratchUrl(),
                resourceBaseUrl,
                menu.canSearch(),
                menu.canOpenInbox(),
                inboxHref,
                inboxUrl,
                menu.hasUnclaimedLab(),
                unclaimedLabHref,
                unclaimedLabUrl,
                menu.newLabCount(),
                menu.canOpenTickler(),
                menu.ticklerUrl(),
                menu.newTicklerCount(),
                menu.canOpenMessenger(),
                menu.messengerUrl(),
                menu.newMessageCount(),
                menu.newDemographicMessageCount(),
                menu.canOpenConsultations(),
                menu.consultationUrl(),
                agedConsultCount,
                menu.canOpenDocuments(),
                menu.documentReportUrl(),
                menu.canOpenReports(),
                menu.reportIndexUrl(),
                menu.canManageReferrals(),
                menu.referralsUrl(),
                menu.showWorkflow(),
                menu.workflowUrl(),
                menu.canOpenPrograms(),
                menu.programsUrl(),
                menu.programPendingCount(),
                menu.canOpenAdministration(),
                menu.administrationUrl(),
                menu.canOpenDashboards(),
                menu.canOpenSharedDashboard(),
                menu.sharedDashboardUrl(),
                menu.dashboards(),
                showDayLink,
                showMonthLink,
                bMultisites,
                SiteChoice.cssColor(selectedSite == null ? null : siteBgColor.get(selectedSite), "#FFFFFF"),
                siteOptions,
                groupOptions,
                providerOptions,
                weekProviderOptions,
                clinicMessages,
                preloadedSchedule.patientAlertsUnavailable(),
                preloadedSchedule.ticklersUnavailable(),
                columns,
                schedulePageScriptService.buildConfig(request, user, effectiveLocale),
                settings);
    }

    private List<QuickLinkItem> buildQuickLinks(
            String ctx,
            Collection<ProviderPreference.QuickLink> quickLinks,
            int truncateLimit,
            String providerId,
            String demographicId,
            String appointmentId,
            Provider provider,
            Demographic demographic,
            String httpsExplanation) {
        List<QuickLinkItem> items = new ArrayList<>();
        for (ProviderPreference.QuickLink quickLink : quickLinks) {
            String linkName = Objects.toString(quickLink.getName(), "");
            String trimmed = linkName.length() <= truncateLimit
                    ? linkName : linkName.substring(0, truncateLimit - 1) + ".";
            String url = quickLink.getUrl();
            boolean hinExposed = AppointmentQuickLinks.exposesHealthNumber(url);
            AppointmentQuickLinks.Validation validation = AppointmentQuickLinks.validate(url);
            if (validation == AppointmentQuickLinks.Validation.VALID) {
                url = url.replace("${contextPath}", ctx)
                        .replace("${demographicId}", SafeEncode.forUriComponent(demographicId))
                        .replace("${appointmentId}", SafeEncode.forUriComponent(appointmentId))
                        .replace("${providerId}", SafeEncode.forUriComponent(Objects.toString(providerId, "")))
                        .replace("${providerOhip}", provider != null && provider.getOhipNo() != null
                                ? URLEncoder.encode(provider.getOhipNo().trim(), StandardCharsets.UTF_8) : "")
                        .replace("${demographicHin}", demographic != null && demographic.getHin() != null
                                ? URLEncoder.encode(demographic.getHin().trim(), StandardCharsets.UTF_8) : "")
                        .replace("${demographicVer}", demographic != null && demographic.getVer() != null
                                ? URLEncoder.encode(demographic.getVer().trim(), StandardCharsets.UTF_8) : "");
                validation = AppointmentQuickLinks.validate(url, hinExposed);
            }
            if (validation == AppointmentQuickLinks.Validation.HTTPS_REQUIRED) {
                items.add(new QuickLinkItem(trimmed, httpsExplanation, "", true, false));
                continue;
            }
            if (validation != AppointmentQuickLinks.Validation.VALID) {
                continue;
            }
            String title = hinExposed ? "WARNING-The health number is exposed in " + linkName : linkName;
            items.add(new QuickLinkItem(trimmed, title, url, false, hinExposed));
        }
        return items;
    }

    private List<FormLink> buildPregnancyLinks(String ctx, int demographicNo) {
        if (demographicNo <= 0) {
            return List.of();
        }
        Integer enhancedFormId = PregnancyFormsDao.getLatestFormIdByDemographicNo(demographicNo);
        if (enhancedFormId != null && enhancedFormId > 0) {
            String base = ctx + "/form/forwardshortcutname?formname=ON%20AR%20Enhanced&demographic_no=" + demographicNo;
            return List.of(new FormLink("AR1", "AR1", base), new FormLink("AR2", "AR2", base + "&pg=2"));
        }
        Integer nonEnhancedFormId = PregnancyFormsDao.getLatestAR2005FormIdByDemographicNo(demographicNo);
        if (nonEnhancedFormId != null && nonEnhancedFormId > 0) {
            String base = ctx + "/form/forwardshortcutname?formname=AR2005&demographic_no=" + demographicNo;
            return List.of(new FormLink("AR1", "AR1", base), new FormLink("AR2", "AR2", base + "&pg=2"));
        }
        return List.of();
    }

    private List<ClinicMessageItem> loadClinicMessages(
            LoggedInInfo user, String selectedSite, String providerNo, HttpSession session) {
        List<SystemMessage> active = nonNullList(clinicMessageManager.getActiveMessagesForSchedule(user, selectedSite));
        long loginEpoch = session == null ? 0L : session.getCreationTime();
        List<ClinicMessageItem> items = new ArrayList<>(active.size());
        for (SystemMessage msg : active) {
            long expiryEpoch = msg.getExpiryDate() != null ? msg.getExpiryDate().getTime() : 0L;
            int msgHash = msg.getMessage() != null ? msg.getMessage().hashCode() : 0;
            String dismissKey = "clinicMsgDismissed:" + providerNo + ":" + loginEpoch + ":"
                    + msg.getId() + ":" + expiryEpoch + ":" + msgHash;
            items.add(new ClinicMessageItem(dismissKey, Objects.toString(msg.getMessage(), "")));
        }
        return items;
    }

    private Map<Integer, LookupListItem> loadReasonCodes(LoggedInInfo user) {
        Map<Integer, LookupListItem> map = new HashMap<>();
        LookupList reasonCodes = lookupListManager.findLookupListByName(user, "reasonCode");
        if (reasonCodes != null && reasonCodes.getItems() != null) {
            for (LookupListItem item : reasonCodes.getItems()) {
                map.put(item.getId(), item);
            }
        }
        return map;
    }

    private Properties resolveProviderBean(HttpSession session) {
        Object existing = session.getAttribute("providerBean");
        Properties bean = existing instanceof Properties properties ? properties : new Properties();
        if (bean.isEmpty()) {
            for (Provider provider : nonNullList(providerDao.getActiveProviders())) {
                bean.setProperty(provider.getProviderNo(), provider.getFormattedName());
            }
            session.setAttribute("providerBean", bean);
        }
        return bean;
    }

    private static AppointmentCell restrictedCell(int rowSpan) {
        return new AppointmentCell(
                true, false, false, "", "#FFFFFF", rowSpan, "",
                false, "", "", "", "", false, "", "", "", "", false,
                false, "", "", false, "", false, "", false, "", false, false, "",
                false, false, "", "", "", "", "", "",
                false, false, "", false, "", false, "", false, "", false, "", false, "", false, "", false, "", "",
                false, "", "", List.of(), List.of(), List.of(), List.of());
    }

    private static String buildPatientDisplayName(Demographic demographic, Appointment appointment) {
        if (demographic == null) {
            return Objects.toString(appointment.getName(), "");
        }
        StringBuilder nameBuilder = new StringBuilder();
        nameBuilder.append(UtilMisc.toUpperLowerCase(demographic.getLastName()))
                .append(", ")
                .append(UtilMisc.toUpperLowerCase(demographic.getFirstName()));
        if (StringUtils.isNotEmpty(demographic.getAlias())) {
            nameBuilder.append(" (").append(UtilMisc.toUpperLowerCase(demographic.getAlias())).append(")");
        }
        if (StringUtils.isNotEmpty(demographic.getPronoun())) {
            nameBuilder.append("; ").append(demographic.getPronoun());
        }
        return nameBuilder.toString();
    }

    private static void appendTooltipLine(StringBuilder tooltip, String labelHtml, String value) {
        if (value == null) {
            return;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty() || "null".equalsIgnoreCase(trimmed)) {
            return;
        }
        tooltip.append(labelHtml).append(' ').append(SafeEncode.forHtmlContent(trimmed)).append("<br>");
    }

    private static String formatPreventionWarning(String raw) {
        if (raw.isEmpty()) {
            return "";
        }
        Matcher matcher = PREVENTION_LINE.matcher(raw);
        StringBuilder out = new StringBuilder();
        int last = 0;
        while (matcher.find()) {
            out.append(SafeEncode.forHtmlContent(raw.substring(last, matcher.start())));
            out.append(SafeEncode.forHtmlContent(matcher.group(1))).append("<br>");
            last = matcher.end();
        }
        out.append(SafeEncode.forHtmlContent(raw.substring(last)));
        return out.toString();
    }

    private static String formatDisplayDate(String strDate, Locale locale, ResourceBundle bundle) {
        SimpleDateFormat inform = new SimpleDateFormat("yyyy-MM-dd", locale);
        try {
            return UtilDateUtilities.DateToString(inform.parse(strDate), bundle.getString("date.EEEyyyyMMdd"), locale);
        } catch (Exception e) {
            MiscUtils.getLogger().error(
                    "ScheduleDayViewModelAssembler: missing or invalid 'date.EEEyyyyMMdd' date pattern for locale {}; falling back{}",
                    locale, LogSafe.exceptionTrace(e));
            try {
                return UtilDateUtilities.DateToString(inform.parse(strDate), "EEE, yyyy-MM-dd");
            } catch (Exception fallbackEx) {
                MiscUtils.getLogger().error(
                        "ScheduleDayViewModelAssembler: fallback date parse also failed; rendering raw strDate{}", LogSafe.exceptionTrace(fallbackEx));
                return strDate;
            }
        }
    }

    private boolean hasReadRight(LoggedInInfo user, String objectName) {
        return user != null && rights.hasPrivilege(user, objectName, SecurityInfoManager.READ, null);
    }

    private static boolean isRestricted(List<MyGroupAccessRestriction> restrictions, String name) {
        for (MyGroupAccessRestriction restriction : restrictions) {
            if (name.equals(restriction.getMyGroupNo())) {
                return true;
            }
        }
        return false;
    }

    private static String truncate(String value, int limit) {
        return value.length() <= limit ? value : value.substring(0, limit);
    }

    private static int parseIntParam(String value, int fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static int keyCode(ResourceBundle bundle, String key) {
        try {
            return Integer.parseInt(bundle.getString(key).trim());
        } catch (RuntimeException ignored) {
            return -1;
        }
    }

    private static String sessionAttribute(HttpSession session, String name) {
        Object value = session.getAttribute(name);
        return value == null ? "" : value.toString();
    }

    private static <T> Collection<T> nonNullCollection(Collection<T> value) {
        return value == null ? List.of() : value;
    }

    private static <T> List<T> nonNullList(List<T> value) {
        return value == null ? List.of() : value;
    }
}

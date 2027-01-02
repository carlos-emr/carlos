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
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/schedule/scheduletemplateapplying.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.schedule.web;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.StringTokenizer;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.RscheduleBean;
import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.SiteChoice;
import io.github.carlos_emr.carlos.commn.dao.RScheduleDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.RSchedule;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplate;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Builds {@link ScheduleTemplateApplyingViewModel} for the weekly schedule template assignment page.
 *
 * <p>DEF-027: the unused overlapping-period warning branch on this page was removed;
 * {@code schedulecreatedate.jsp} displays the warning after saving.</p>
 *
 * @since 2026-12-31
 */
@Service
public class ScheduleTemplateApplyingViewModelAssembler {

    private static final String[] WEEKDAY_TAGS = {"SUN", "MON", "TUE", "WED", "THU", "FRI", "SAT"};
    private static final String[] WEEKDAY_KEYS = {"sun", "mon", "tue", "wed", "thu", "fri", "sat"};
    private static final String[] WEEKDAY_LABEL_KEYS = {
            "schedule.scheduletemplateapplying.msgSunday",
            "schedule.scheduletemplateapplying.msgMonday",
            "schedule.scheduletemplateapplying.msgTuesday",
            "schedule.scheduletemplateapplying.msgWednesday",
            "schedule.scheduletemplateapplying.msgThursday",
            "schedule.scheduletemplateapplying.msgFriday",
            "schedule.scheduletemplateapplying.msgSaturday"
    };

    private final RScheduleDao rScheduleDao;
    private final ScheduleTemplateDao scheduleTemplateDao;
    private final SiteDao siteDao;
    private final SecurityInfoManager securityInfoManager;

    /**
     * Creates the assembler with schedule, template, site, and privilege dependencies.
     *
     * @param rScheduleDao        RScheduleDao lookup for recurring schedule periods
     * @param scheduleTemplateDao ScheduleTemplateDao lookup for Public and provider templates
     * @param siteDao             SiteDao lookup for provider sites in multisite mode
     * @param securityInfoManager SecurityInfoManager privilege checks for {@code _site_access_privacy}
     */
    public ScheduleTemplateApplyingViewModelAssembler(RScheduleDao rScheduleDao,
                                                      ScheduleTemplateDao scheduleTemplateDao,
                                                      SiteDao siteDao,
                                                      SecurityInfoManager securityInfoManager) {
        this.rScheduleDao = rScheduleDao;
        this.scheduleTemplateDao = scheduleTemplateDao;
        this.siteDao = siteDao;
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Assembles the week-setting page model and the request-local {@link RscheduleBean} snapshot
     * that the controller registers with {@link ScheduleCalendarCache}.
     *
     * @param user         LoggedInInfo current user
     * @param providerNo   String target provider number (non-blank)
     * @param providerName String target provider display name
     * @param sdate        String optional selected rule start date ({@code yyyy-MM-dd})
     * @param alternate    String optional {@code alternate} parameter
     * @param bFirstDisp   String optional {@code bFirstDisp} parameter
     * @param contextPath  String web application context path
     * @param locale       Locale request locale
     * @return Selection pairing the rule snapshot with the prepared view model (before token registration)
     */
    public Selection assemble(LoggedInInfo user,
                              String providerNo,
                              String providerName,
                              String sdate,
                              String alternate,
                              String bFirstDisp,
                              String contextPath,
                              Locale locale) {
        boolean multisites = IsPropertiesOn.isMultisitesEnable();
        boolean isSiteAccessPrivacy = multisites && securityInfoManager.hasPrivilege(
                user, "_site_access_privacy", SecurityInfoManager.READ, null);
        String currentProviderNo = user.getLoggedInProviderNo();

        String configuredSites = CarlosProperties.getInstance().getProperty("scheduleSiteID", "");
        boolean moreAddr = multisites || !configuredSites.isEmpty();

        List<String> excludedSites = new ArrayList<>();
        String[] addr;
        String[] bgColors = null;
        if (multisites) {
            List<Site> sites = siteDao.getActiveSitesByProviderNo(providerNo);
            if (sites == null) {
                sites = List.of();
            }
            if (isSiteAccessPrivacy) {
                List<Site> managerSites = siteDao.getActiveSitesByProviderNo(currentProviderNo);
                if (managerSites == null) {
                    managerSites = List.of();
                }
                for (Site site : sites) {
                    if (!managerSites.contains(site)) {
                        excludedSites.add(site.getName());
                    }
                }
            }
            addr = new String[sites.size() + 1];
            bgColors = new String[sites.size() + 1];
            for (int i = 0; i < sites.size(); i++) {
                addr[i] = sites.get(i).getName();
                bgColors[i] = SiteChoice.cssColor(sites.get(i).getBgColor(), "");
            }
            addr[sites.size()] = "NONE";
            bgColors[sites.size()] = "white";
        } else {
            addr = configuredSites.split("\\|");
        }

        boolean bAlternate = "checked".equals(alternate);
        String today = UtilDateUtilities.DateToString(new Date(), "yyyy-MM-dd");
        String lastYear = (Integer.parseInt(today.substring(0, today.indexOf('-'))) - 2)
                + today.substring(today.indexOf('-'));

        RscheduleBean rule = new RscheduleBean();
        Date selectedDate = ConversionUtils.fromDateString(sdate != null ? sdate : today);
        RSchedule selectedRule = rScheduleDao.search_rschedule_current1(providerNo, selectedDate);
        if (selectedRule == null) {
            selectedRule = rScheduleDao.search_rschedule_current2(providerNo, selectedDate);
        }

        boolean bOrigAlt = false;
        if (selectedRule == null) {
            rule.provider_no = providerNo;
        } else {
            rule.setRscheduleBean(selectedRule.getProviderNo(),
                    ConversionUtils.toDateString(selectedRule.getsDate()),
                    ConversionUtils.toDateString(selectedRule.geteDate()),
                    selectedRule.getAvailable(),
                    selectedRule.getDayOfWeek(),
                    selectedRule.getAvailHourB(),
                    selectedRule.getAvailHour(),
                    selectedRule.getCreator());
            bOrigAlt = "A".equals(selectedRule.getAvailable()) && bFirstDisp == null;
        }

        boolean isAlternate = bAlternate || bOrigAlt;
        boolean showWeekB = (bOrigAlt && bFirstDisp == null) || (bAlternate && bFirstDisp != null);

        String syear = "";
        String smonth = "";
        String sday = "";
        String eyear = "";
        String emonth = "";
        String eday = "";
        if (selectedRule != null) {
            syear = String.valueOf(MyDateFormat.getYearFromStandardDate(rule.sdate));
            smonth = String.valueOf(MyDateFormat.getMonthFromStandardDate(rule.sdate));
            sday = String.valueOf(MyDateFormat.getDayFromStandardDate(rule.sdate));
            eyear = String.valueOf(MyDateFormat.getYearFromStandardDate(rule.edate));
            emonth = String.valueOf(MyDateFormat.getMonthFromStandardDate(rule.edate));
            eday = String.valueOf(MyDateFormat.getDayFromStandardDate(rule.edate));
        }

        String weekADays = "";
        String weekBDays = "";
        if (selectedRule != null && rule.day_of_week != null) {
            int sep = rule.day_of_week.indexOf('|');
            weekADays = sep == -1 ? rule.day_of_week : rule.day_of_week.substring(0, sep);
            weekBDays = sep == -1 ? "" : rule.day_of_week.substring(sep + 1);
        }

        List<ScheduleTemplateApplyingViewModel.DayRow> weekA = buildWeekRows(
                selectedRule != null ? weekADays : "",
                selectedRule != null ? rule.avail_hour : "",
                false, moreAddr, multisites, addr, bgColors, excludedSites);
        List<ScheduleTemplateApplyingViewModel.DayRow> weekB = showWeekB
                ? buildWeekRows(weekBDays, rule.avail_hourB, true, moreAddr, multisites, addr, bgColors, excludedSites)
                : List.of();

        List<ScheduleTemplateApplyingViewModel.PeriodOption> periods = buildPeriods(providerNo, lastYear, sdate, rule.sdate);
        List<ScheduleTemplateApplyingViewModel.TemplateOption> templates = buildTemplates(providerNo);

        ScheduleTemplateApplyingViewModel.Messages messages = new ScheduleTemplateApplyingViewModel.Messages(
                LocaleUtils.getMessage(locale, "schedule.scheduletemplateapplying.msgDeleteConfirmation"),
                LocaleUtils.getMessage(locale, "schedule.scheduletemplateapplying.msgIncorrectOutput"),
                LocaleUtils.getMessage(locale, "schedule.scheduletemplateapplying.msgInputDate"),
                LocaleUtils.getMessage(locale, "schedule.scheduletemplateapplying.msgInputCorrectDate"),
                LocaleUtils.getMessage(locale, "schedule.scheduletemplateapplying.msgDateOrder"),
                LocaleUtils.getMessage(locale, "schedule.scheduletemplateapplying.msgSelectDay"),
                LocaleUtils.getMessage(locale, "schedule.scheduletemplateapplying.previewUnavailable"));

        String safeProviderName = StringUtils.defaultString(providerName);
        ScheduleTemplateApplyingViewModel.Settings settings = new ScheduleTemplateApplyingViewModel.Settings(
                providerNo,
                safeProviderName,
                contextPath + "/schedule/TemplateApplying",
                contextPath + "/schedule/TemplatePeriodDelete",
                contextPath + "/schedule/DisplayTemplate",
                isAlternate,
                moreAddr,
                messages);

        ScheduleTemplateApplyingViewModel viewModel = new ScheduleTemplateApplyingViewModel(
                locale.toLanguageTag(),
                providerNo,
                safeProviderName,
                "",
                isAlternate,
                showWeekB,
                moreAddr,
                multisites,
                syear, smonth, sday, eyear, emonth, eday,
                periods,
                weekA,
                weekB,
                templates,
                isAlternate ? 22 : 11,
                isAlternate ? "A" : "1",
                settings);
        return new Selection(rule, viewModel);
    }

    private List<ScheduleTemplateApplyingViewModel.PeriodOption> buildPeriods(
            String providerNo, String lastYear, String requestedStart, String ruleStart) {
        List<RSchedule> rows = rScheduleDao.search_rschedule_future1(providerNo, ConversionUtils.fromDateString(lastYear));
        List<ScheduleTemplateApplyingViewModel.PeriodOption> options = new ArrayList<>();
        if (rows == null) {
            return options;
        }
        String activeStart = requestedStart != null ? requestedStart : ruleStart;
        for (RSchedule row : rows) {
            String start = ConversionUtils.toDateString(row.getsDate());
            String end = ConversionUtils.toDateString(row.geteDate());
            options.add(new ScheduleTemplateApplyingViewModel.PeriodOption(
                    start, start + " ~ " + end, start.equals(activeStart)));
        }
        return options;
    }

    private List<ScheduleTemplateApplyingViewModel.TemplateOption> buildTemplates(String providerNo) {
        List<ScheduleTemplateApplyingViewModel.TemplateOption> options = new ArrayList<>();
        appendTemplates(options, scheduleTemplateDao.findByProviderNo("Public"));
        appendTemplates(options, scheduleTemplateDao.findByProviderNo(providerNo));
        return options;
    }

    private static void appendTemplates(List<ScheduleTemplateApplyingViewModel.TemplateOption> options,
                                        List<ScheduleTemplate> templates) {
        if (templates == null) {
            return;
        }
        for (ScheduleTemplate template : templates) {
            String name = template.getId().getName();
            options.add(new ScheduleTemplateApplyingViewModel.TemplateOption(
                    name, name + " |" + template.getSummary()));
        }
    }

    private static List<ScheduleTemplateApplyingViewModel.DayRow> buildWeekRows(
            String dayTokens,
            String availHour,
            boolean weekB,
            boolean moreAddr,
            boolean multisites,
            String[] addr,
            String[] bgColors,
            List<String> excludedSites) {
        boolean[] checked = new boolean[7];
        String[] templateValues = {"", "", "", "", "", "", ""};
        String[] siteValues = {"", "", "", "", "", "", ""};

        if (dayTokens != null && !dayTokens.isBlank()) {
            StringTokenizer st = new StringTokenizer(dayTokens);
            while (st.hasMoreTokens()) {
                int j = Integer.parseInt(st.nextToken()) - 1;
                int index = j == 7 ? 0 : j;
                if (index < 0 || index >= 7) {
                    continue;
                }
                checked[index] = true;
                String dayXml = availHour == null ? null : SxmlMisc.getXmlContent(
                        availHour, "<" + WEEKDAY_TAGS[index] + ">", "</" + WEEKDAY_TAGS[index] + ">");
                if (dayXml != null) {
                    StringTokenizer stHour = new StringTokenizer(dayXml, "^");
                    if (stHour.hasMoreTokens()) {
                        templateValues[index] = stHour.nextToken();
                    }
                    if (moreAddr) {
                        int addrIndex = index == 0 ? 7 : index;
                        String siteXml = SxmlMisc.getXmlContent(
                                availHour, "<A" + addrIndex + ">", "</A" + addrIndex + ">");
                        if (siteXml != null) {
                            StringTokenizer stSite = new StringTokenizer(siteXml, "^");
                            if (stSite.hasMoreTokens()) {
                                siteValues[index] = stSite.nextToken();
                            }
                        }
                    }
                }
            }
        }

        List<ScheduleTemplateApplyingViewModel.DayRow> rows = new ArrayList<>(7);
        String numSuffix = weekB ? "2" : "1";
        String checkSuffix = weekB ? "2" : "";
        String evenClass = weekB ? "table-info" : "table-success";
        for (int i = 0; i < 7; i++) {
            String key = WEEKDAY_KEYS[i];
            boolean isExcludedSiteSelected = moreAddr && multisites && excludedSites.contains(siteValues[i]);
            List<ScheduleTemplateApplyingViewModel.SiteOption> siteOptions = new ArrayList<>();
            String selectedSiteColor = "";
            if (moreAddr) {
                int selectedIndex = 0;
                boolean matched = false;
                for (int s = 0; s < addr.length; s++) {
                    if (addr[s].equals(siteValues[i])) {
                        selectedIndex = s;
                        matched = true;
                        break;
                    }
                }
                if (!matched && addr.length > 0) {
                    selectedIndex = addr.length - 1;
                }
                for (int s = 0; s < addr.length; s++) {
                    if (isExcludedSiteSelected || !excludedSites.contains(addr[s])) {
                        String color = multisites && bgColors != null ? bgColors[s] : "";
                        siteOptions.add(new ScheduleTemplateApplyingViewModel.SiteOption(
                                addr[s], color, s == selectedIndex));
                    }
                }
                if (multisites && bgColors != null && selectedIndex < bgColors.length) {
                    selectedSiteColor = bgColors[selectedIndex];
                }
            }
            rows.add(new ScheduleTemplateApplyingViewModel.DayRow(
                    i % 2 == 0 ? evenClass : "",
                    "check" + key + checkSuffix,
                    String.valueOf(i + 1),
                    WEEKDAY_LABEL_KEYS[i],
                    checked[i] && !isExcludedSiteSelected,
                    isExcludedSiteSelected,
                    key + "from" + numSuffix,
                    templateValues[i],
                    key + "to" + numSuffix,
                    weekB,
                    key + "addr" + numSuffix,
                    selectedSiteColor,
                    siteOptions));
        }
        return rows;
    }

    /**
     * Pairs the request-local rule snapshot with the prepared view model.
     *
     * @param rule      RscheduleBean snapshot to publish via {@link ScheduleCalendarCache}
     * @param viewModel ScheduleTemplateApplyingViewModel prepared display model
     */
    public record Selection(RscheduleBean rule, ScheduleTemplateApplyingViewModel viewModel) {
    }
}

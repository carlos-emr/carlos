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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/schedule/scheduledatepopup.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.schedule.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.SiteChoice;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.model.ScheduleDate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplate;
import io.github.carlos_emr.carlos.commn.model.Site;

/**
 * Builds {@link ScheduleDatePopupViewModel} for the single-date schedule editor popup.
 *
 * @since 2026-12-31
 */
@Service
public class ScheduleDatePopupViewModelAssembler {

    private final ScheduleTemplateDao scheduleTemplateDao;
    private final ScheduleDateDao scheduleDateDao;
    private final SiteDao siteDao;

    /**
     * Creates the assembler with template, schedule date, and site repositories.
     *
     * @param scheduleTemplateDao ScheduleTemplateDao lookup for Public and provider templates
     * @param scheduleDateDao     ScheduleDateDao lookup for the active day record
     * @param siteDao             SiteDao lookup for provider sites in multisite mode
     */
    public ScheduleDatePopupViewModelAssembler(ScheduleTemplateDao scheduleTemplateDao,
                                               ScheduleDateDao scheduleDateDao,
                                               SiteDao siteDao) {
        this.scheduleTemplateDao = scheduleTemplateDao;
        this.scheduleDateDao = scheduleDateDao;
        this.siteDao = siteDao;
    }

    /**
     * Assembles the popup view model for the requested provider and calendar date.
     *
     * @param providerNo String target provider number
     * @param rawYear    String year parameter
     * @param rawMonth   String month parameter
     * @param rawDay     String day parameter
     * @return ScheduleDatePopupViewModel prepared display model
     */
    public ScheduleDatePopupViewModel assemble(String providerNo, String rawYear, String rawMonth, String rawDay) {
        String safeProviderNo = StringUtils.defaultString(providerNo);
        String year = StringUtils.defaultString(rawYear);
        String month = formatTwoDigits(rawMonth);
        String day = formatTwoDigits(rawDay);
        String dateValue = year + "-" + month + "-" + day;

        boolean available = true;
        String activeHour = "";
        String activeReason = "";
        boolean creatorSelf = true;
        String creator = "";

        ScheduleDate scheduleDate = null;
        if (!year.isEmpty() && !month.isEmpty() && !day.isEmpty()) {
            java.sql.Date sqlDate = MyDateFormat.getSysDate(dateValue);
            if (sqlDate != null) {
                scheduleDate = scheduleDateDao.findByProviderNoAndDate(safeProviderNo, sqlDate);
            }
        }
        if (scheduleDate != null) {
            available = scheduleDate.getAvailable() == '1';
            activeHour = scheduleDate.getHour();
            activeReason = scheduleDate.getReason();
            creatorSelf = false;
            creator = scheduleDate.getCreator();
        }

        List<ScheduleDatePopupViewModel.TemplateOption> templateOptions = new ArrayList<>();
        appendTemplates(templateOptions, scheduleTemplateDao.findByProviderNo("Public"), activeHour);
        appendTemplates(templateOptions, scheduleTemplateDao.findByProviderNo(safeProviderNo), activeHour);

        boolean multisites = IsPropertiesOn.isMultisitesEnable();
        String configuredSites = CarlosProperties.getInstance().getProperty("scheduleSiteID", "");
        boolean showLocation = multisites || !configuredSites.isEmpty();

        List<ScheduleDatePopupViewModel.SiteOption> locationOptions = new ArrayList<>();
        String selectedLocationColor = "";
        if (multisites) {
            List<Site> sites = siteDao.getActiveSitesByProviderNo(safeProviderNo);
            if (sites != null) {
                for (Site site : sites) {
                    String color = SiteChoice.cssColor(site.getBgColor(), "");
                    boolean selected = Objects.equals(activeReason, site.getName());
                    if (selected) {
                        selectedLocationColor = color;
                    }
                    locationOptions.add(new ScheduleDatePopupViewModel.SiteOption(site.getName(), color, selected));
                }
            }
            boolean noneSelected = Objects.equals(activeReason, "NONE");
            if (noneSelected) {
                selectedLocationColor = "white";
            }
            locationOptions.add(new ScheduleDatePopupViewModel.SiteOption("NONE", "white", noneSelected));
            if (selectedLocationColor.isEmpty() && !locationOptions.isEmpty()
                    && locationOptions.stream().noneMatch(ScheduleDatePopupViewModel.SiteOption::selected)) {
                selectedLocationColor = locationOptions.get(0).color();
            }
        } else if (showLocation) {
            for (String siteName : configuredSites.split("\\|")) {
                locationOptions.add(new ScheduleDatePopupViewModel.SiteOption(
                        siteName, "", Objects.equals(activeReason, siteName)));
            }
        }

        return new ScheduleDatePopupViewModel(
                safeProviderNo, year, month, day, dateValue, available, creatorSelf, creator,
                templateOptions, showLocation, multisites, locationOptions, selectedLocationColor);
    }

    private static void appendTemplates(List<ScheduleDatePopupViewModel.TemplateOption> target,
                                        List<ScheduleTemplate> templates, String activeHour) {
        if (templates == null) {
            return;
        }
        for (ScheduleTemplate template : templates) {
            String name = template.getId().getName();
            target.add(new ScheduleDatePopupViewModel.TemplateOption(
                    name, name + " |" + template.getSummary(), Objects.equals(activeHour, name)));
        }
    }

    private static String formatTwoDigits(String value) {
        if (StringUtils.isBlank(value)) {
            return "";
        }
        return MyDateFormat.getDigitalXX(Integer.parseInt(value.trim()));
    }
}

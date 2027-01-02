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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.tickler.pageUtil;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerTextSuggestDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.commn.model.TicklerTextSuggest;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerAddViewModel.Messages;
import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerAddViewModel.ProviderOption;
import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerAddViewModel.Settings;
import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerAddViewModel.SiteOption;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Builds {@link TicklerAddViewModel} for {@code tickler/ticklerAdd.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class TicklerAddViewModelAssembler {

    private static final String ACTIVE_PROVIDER = "1";
    private static final String ASSIGNEE_PREFERENCE = "tickler_task_assignee";
    private static final List<String> STABLE_PRIORITIES = List.of("High", "Normal", "Low");

    private final DemographicDao demographicDao;
    private final ProviderDao providerDao;
    private final UserPropertyDAO userPropertyDao;
    private final SiteDao siteDao;
    private final TicklerTextSuggestDao ticklerTextSuggestDao;

    public TicklerAddViewModelAssembler(DemographicDao demographicDao, ProviderDao providerDao,
            UserPropertyDAO userPropertyDao, SiteDao siteDao, TicklerTextSuggestDao ticklerTextSuggestDao) {
        this.demographicDao = demographicDao;
        this.providerDao = providerDao;
        this.userPropertyDao = userPropertyDao;
        this.siteDao = siteDao;
        this.ticklerTextSuggestDao = ticklerTextSuggestDao;
    }

    /**
     * Request values extracted by {@link TicklerWindowController} for the Add Tickler form.
     *
     * @param bFirstDisp           raw {@code bFirstDisp} parameter
     * @param name                 raw {@code name} parameter
     * @param chartNo              raw {@code chart_no} parameter
     * @param parentAjaxId         raw {@code parentAjaxId} parameter
     * @param updateParent         raw {@code updateParent} parameter
     * @param taskTo               raw {@code taskTo} parameter
     * @param priority             raw {@code priority} parameter
     * @param ticklerDraftPriority raw {@code ticklerDraftPriority} parameter
     * @param xmlAppointmentDate   raw {@code xml_appointment_date} parameter
     * @param ticklerDraftDate     raw {@code ticklerDraftDate} parameter
     * @param ticklerMessage       raw {@code ticklerMessage} parameter
     * @param searchMode           raw {@code search_mode} parameter
     * @param docType              raw {@code docType} parameter
     * @param docId                raw {@code docId} parameter
     */
    public record Params(
            String bFirstDisp,
            String name,
            String chartNo,
            String parentAjaxId,
            String updateParent,
            String taskTo,
            String priority,
            String ticklerDraftPriority,
            String xmlAppointmentDate,
            String ticklerDraftDate,
            String ticklerMessage,
            String searchMode,
            String docType,
            String docId) {
    }

    /**
     * Assembles the immutable Add Tickler view model using only the authorized patient number.
     *
     * @param user                      logged-in user
     * @param patientDroppedForDocument true when the forwarding document did not belong to the requested patient
     * @param authorizedDemographicNo   authorized patient id, or {@code null} when absent or dropped
     * @param params                    non-patient form parameters
     * @param locale                    current display locale
     * @param contextPath               application context path
     * @return immutable view model for {@code ticklerAdd.jsp}
     */
    public TicklerAddViewModel assemble(LoggedInInfo user, boolean patientDroppedForDocument,
            String authorizedDemographicNo, Params params, Locale locale, String contextPath) {
        String safeContextPath = StringUtils.defaultString(contextPath);
        String userNo = user == null ? "" : StringUtils.defaultString(user.getLoggedInProviderNo());
        String requestDemographicNo = patientDroppedForDocument ? null : authorizedDemographicNo;

        boolean firstDisp = params.bFirstDisp() == null || "true".equals(params.bFirstDisp());
        String demoName = params.name();
        String demoMrp = "";
        Demographic demographic = requestDemographicNo == null ? null : demographicDao.getDemographic(requestDemographicNo);
        if (demographic != null) {
            demoName = demographic.getFormattedName();
            demoMrp = StringUtils.defaultString(demographic.getProviderNo());
            firstDisp = false;
        }
        demoName = StringUtils.defaultString(demoName);

        String parentAjaxId = StringUtils.defaultString(params.parentAjaxId());
        String updateParent = params.updateParent() != null ? params.updateParent() : "true";
        String suggestedMessage = Objects.toString(params.ticklerMessage(), "");

        String taskTo = userNo;
        String defaultTaskAssignee = "";
        UserProperty prop = userPropertyDao.getProp(userNo, ASSIGNEE_PREFERENCE);
        if (params.taskTo() != null) {
            taskTo = params.taskTo();
        } else if (prop != null) {
            defaultTaskAssignee = StringUtils.defaultString(prop.getValue());
            taskTo = "mrp".equals(defaultTaskAssignee) ? demoMrp : defaultTaskAssignee;
        }

        List<Provider> loadedProviders = providerDao.getActiveProviders();
        List<Provider> activeProvidersList = loadedProviders == null ? List.of() : loadedProviders;
        String requestedTaskAssignee = taskTo;
        boolean unavailableTaskAssignee = activeProvidersList.stream()
                .noneMatch(provider -> Objects.equals(provider.getProviderNo(), requestedTaskAssignee));
        if (unavailableTaskAssignee) {
            taskTo = "";
        }

        String priority = normalizePriority(params, locale);
        String xmlAppointmentDate = resolveInitialDate(params);
        String searchMode = StringUtils.isEmpty(params.searchMode())
                ? CarlosProperties.getInstance().getProperty("default_search_mode", "search_name")
                : params.searchMode();
        String chartNo = firstDisp ? "" : StringUtils.defaultString(params.chartNo());
        String demoNoValue = (firstDisp || StringUtils.isEmpty(requestDemographicNo)) ? "" : requestDemographicNo;

        boolean multisitesEnabled = IsPropertiesOn.isMultisitesEnable();
        String taskToName = LocaleUtils.getMessage(locale, "tickler.ticklerAdd.msgMustAssignProvider");
        boolean taskToIsMrp = false;
        List<SiteOption> sites = List.of();
        if (multisitesEnabled) {
            if ("mrp".equals(defaultTaskAssignee) && demographic == null) {
                taskToName = LocaleUtils.getMessage(locale, "tickler.ticklerAdd.msgPreferenceMRP");
                taskToIsMrp = true;
            }
            if (!taskTo.isEmpty()) {
                taskToName = StringUtils.defaultString(providerDao.getProviderNameLastFirst(taskTo));
                taskToIsMrp = false;
            }
            sites = buildSites(siteDao.getActiveSitesByProviderNo(userNo));
        }

        String taskToNameBinValue = taskToIsMrp
                ? LocaleUtils.getMessage(locale, "tickler.ticklerAdd.msgPreferenceMRP")
                : taskToName;
        boolean hasSavedPreference = prop != null;
        boolean showPreferenceOption = prop != null || (params.taskTo() != null && !taskTo.isEmpty());

        String finalTaskTo = taskTo;
        List<ProviderOption> activeProviderOptions = activeProvidersList.stream()
                .map(p -> new ProviderOption(
                        StringUtils.defaultString(p.getProviderNo()),
                        StringUtils.defaultString(p.getLastName()),
                        StringUtils.defaultString(p.getFirstName()),
                        finalTaskTo.equals(p.getProviderNo())))
                .toList();

        List<TicklerTextSuggest> loadedSuggestions = ticklerTextSuggestDao.getActiveTicklerTextSuggests();
        List<String> suggestedTexts = loadedSuggestions == null ? List.of()
                : loadedSuggestions.stream().map(s -> StringUtils.defaultString(s.getSuggestedText())).toList();

        TicklerAttachmentsViewModel attachments = TicklerAttachmentsViewModel.of(
                user, null, List.of(), locale, safeContextPath);

        Messages messages = new Messages(
                LocaleUtils.getMessage(locale, "tickler.draft.searchUnavailable"),
                LocaleUtils.getMessage(locale, "tickler.ticklerAdd.quickPickFrom"),
                LocaleUtils.getMessage(locale, "tickler.ticklerAdd.quickPickReset"),
                LocaleUtils.getMessage(locale, "tickler.ticklerAdd.quickPickBtnTooltip"),
                LocaleUtils.getMessage(locale, "tickler.ticklerAdd.selectPreference"),
                LocaleUtils.getMessage(locale, "tickler.ticklerAdd.errorNetworkFailed"),
                LocaleUtils.getMessage(locale, "tickler.ticklerAdd.errorSessionExpired"),
                LocaleUtils.getMessage(locale, "tickler.recipient.required"),
                LocaleUtils.getMessage(locale, "tickler.ticklerAdd.errorSaveFailed"),
                LocaleUtils.getMessage(locale, "tickler.ticklerAdd.warnLinkFailed"),
                LocaleUtils.getMessage(locale, "tickler.ticklerAdd.warnEncounterWriteFailed"),
                LocaleUtils.getMessage(locale, "tickler.ticklerAdd.msgInvalidDemographic"),
                LocaleUtils.getMessage(locale, "tickler.ticklerAdd.msgMissingDate"),
                LocaleUtils.getMessage(locale, "tickler.ticklerAdd.msgMustAssignProvider"));

        String addUrl = safeContextPath + "/tickler/DbTicklerAdd";
        String broadcastDemoNo = requestDemographicNo != null ? requestDemographicNo : "0";

        return new TicklerAddViewModel(
                patientDroppedForDocument,
                StringUtils.defaultString(requestDemographicNo),
                demoNoValue,
                demoName,
                chartNo,
                parentAjaxId,
                updateParent,
                taskTo,
                StringUtils.defaultString(params.taskTo()),
                params.taskTo() == null,
                userNo,
                searchMode,
                safeContextPath + "/tickler/ViewAddTickler",
                xmlAppointmentDate,
                priority,
                suggestedMessage,
                StringUtils.defaultString(params.docType()),
                StringUtils.defaultString(params.docId()),
                unavailableTaskAssignee,
                multisitesEnabled,
                taskToName,
                taskToIsMrp,
                taskToNameBinValue,
                hasSavedPreference,
                showPreferenceOption,
                sites,
                activeProviderOptions,
                suggestedTexts,
                safeContextPath + "/tickler/ViewTicklerSuggestedText",
                attachments,
                new Settings(addUrl, addUrl + "?writeToEncounter=true", broadcastDemoNo, multisitesEnabled,
                        hasSavedPreference, showPreferenceOption, taskTo, taskToNameBinValue, sites, messages));
    }

    private static String normalizePriority(Params params, Locale locale) {
        String raw = "Normal";
        if (params.priority() != null) {
            raw = params.priority();
        }
        if (params.ticklerDraftPriority() != null) {
            raw = params.ticklerDraftPriority();
        }
        for (String stable : STABLE_PRIORITIES) {
            String localized = LocaleUtils.getMessage(locale,
                    "tickler.ticklerMain.priority." + stable.toLowerCase(Locale.ROOT));
            if (raw.equalsIgnoreCase(stable) || raw.equals(localized)) {
                return stable;
            }
        }
        return "Normal";
    }

    private static String resolveInitialDate(Params params) {
        String initialDate = params.ticklerDraftDate() != null ? params.ticklerDraftDate() : params.xmlAppointmentDate();
        if (initialDate != null) {
            return initialDate;
        }
        GregorianCalendar now = new GregorianCalendar();
        return MyDateFormat.getMysqlStandardDate(
                now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH));
    }

    private static List<SiteOption> buildSites(List<Site> loadedSites) {
        if (loadedSites == null || loadedSites.isEmpty()) {
            return List.of();
        }
        List<SiteOption> options = new ArrayList<>(loadedSites.size());
        for (Site site : loadedSites) {
            Set<Provider> siteProviders = site.getProviders();
            List<Provider> sorted = siteProviders == null ? new ArrayList<>() : new ArrayList<>(siteProviders);
            sorted.sort(new Provider().ComparatorName());
            List<ProviderOption> active = sorted.stream()
                    .filter(p -> ACTIVE_PROVIDER.equals(p.getStatus()))
                    .map(p -> new ProviderOption(
                            StringUtils.defaultString(p.getProviderNo()),
                            StringUtils.defaultString(p.getLastName()),
                            StringUtils.defaultString(p.getFirstName()),
                            false))
                    .toList();
            options.add(new SiteOption(StringUtils.defaultString(site.getName()),
                    StringUtils.defaultString(site.getCssBgColor()), active));
        }
        return options;
    }
}

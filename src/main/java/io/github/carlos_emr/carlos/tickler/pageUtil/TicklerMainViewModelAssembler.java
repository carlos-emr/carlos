/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.tickler.pageUtil;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.http.HttpSession;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.IsPropertiesOn;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.commn.dao.ViewDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Site;
import io.github.carlos_emr.carlos.commn.model.View;
import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerMainViewModel.Messages;
import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerMainViewModel.ProviderOption;
import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerMainViewModel.Settings;
import io.github.carlos_emr.carlos.tickler.pageUtil.TicklerMainViewModel.SiteOption;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * Builds {@link TicklerMainViewModel} for {@code tickler/ticklerMain.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class TicklerMainViewModelAssembler {

    private static final String ACTIVE_PROVIDER = "1";
    private static final Set<String> FLATPICKR_LOCALES = Set.of("es", "fr", "pl", "pt");

    private final ViewDao viewDao;
    private final ProviderDao providerDao;
    private final SiteDao siteDao;
    private final StaleTicklerSelectionViewModelAssembler staleAssembler;

    public TicklerMainViewModelAssembler(ViewDao viewDao, ProviderDao providerDao, SiteDao siteDao,
            StaleTicklerSelectionViewModelAssembler staleAssembler) {
        this.viewDao = viewDao;
        this.providerDao = providerDao;
        this.siteDao = siteDao;
        this.staleAssembler = staleAssembler;
    }

    /**
     * Request filter parameters extracted by {@link TicklerWindowController}.
     *
     * @param submit             raw {@code Submit} parameter
     * @param demoview           raw {@code demoview} parameter
     * @param scheduleNav        raw {@code scheduleNav} parameter
     * @param providerView       raw {@code providerview} parameter
     * @param assignedTo         raw {@code assignedTo} parameter
     * @param mrpView            raw {@code mrpview} parameter
     * @param ticklerView        raw {@code ticklerview} parameter
     * @param xmlVdate           raw {@code xml_vdate} parameter
     * @param xmlAppointmentDate raw {@code xml_appointment_date} parameter
     * @param parentAjaxId       raw {@code parentAjaxId} parameter
     * @param site               raw {@code site} parameter
     */
    public record Params(
            String submit,
            String demoview,
            String scheduleNav,
            String providerView,
            String assignedTo,
            String mrpView,
            String ticklerView,
            String xmlVdate,
            String xmlAppointmentDate,
            String parentAjaxId,
            String site) {
    }

    /**
     * Assembles the immutable Tickler Manager view model.
     *
     * @param user        logged-in user
     * @param userRole    role string from the existing session
     * @param params      request filter parameters
     * @param session     existing HTTP session, or {@code null}
     * @param locale      current display locale
     * @param contextPath application context path
     * @return immutable view model for {@code ticklerMain.jsp}
     */
    public TicklerMainViewModel assemble(LoggedInInfo user, String userRole, Params params,
            HttpSession session, Locale locale, String contextPath) {
        String safeContextPath = StringUtils.defaultString(contextPath);
        String userNo = user == null ? "" : StringUtils.defaultString(user.getLoggedInProviderNo());
        boolean doCreateReport = "Create Report".equals(params.submit());
        String demographicNo = StringUtils.isEmpty(params.demoview()) ? "0" : params.demoview();
        boolean hasDemoView = !"0".equals(demographicNo);
        boolean showScheduleNav = "1".equals(params.scheduleNav());

        Map<String, View> loadedView = viewDao.getView("tickler", userRole, userNo);
        Map<String, View> ticklerView = loadedView == null ? Map.of() : loadedView;

        String providerView = resolveFilter(hasDemoView, ticklerView.get("providerview"), doCreateReport, params.providerView());
        String assignedTo = resolveFilter(hasDemoView, ticklerView.get("assignedTo"), doCreateReport, params.assignedTo());
        String mrpView = resolveFilter(hasDemoView, ticklerView.get("mrpview"), doCreateReport, params.mrpView());

        String statusFilter = "A";
        View statusView = ticklerView.get("ticklerview");
        if (statusView != null && !doCreateReport) {
            statusFilter = StringUtils.defaultIfEmpty(statusView.getValue(), "A");
        } else if (params.ticklerView() != null) {
            statusFilter = params.ticklerView();
        }

        String xmlVdate = StringUtils.defaultString(params.xmlVdate());
        Calendar now = Calendar.getInstance();
        String xmlAppointmentDate = MyDateFormat.getMysqlStandardDate(
                now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH));
        if (params.xmlAppointmentDate() != null) {
            xmlAppointmentDate = params.xmlAppointmentDate();
        }
        if (hasDemoView) {
            xmlAppointmentDate = "8888-12-31";
        }

        List<Provider> loadedProviders = providerDao.getActiveProviders();
        List<ProviderOption> providers = loadedProviders == null ? List.of()
                : loadedProviders.stream().map(TicklerMainViewModelAssembler::toOption).toList();

        boolean multisitesEnabled = IsPropertiesOn.isMultisitesEnable();
        List<SiteOption> sites = List.of();
        Map<String, List<ProviderOption>> siteProviders = new LinkedHashMap<>();
        String selectedAssignedTo = "";
        if (multisitesEnabled && !hasDemoView) {
            List<Site> loadedSites = siteDao.getActiveSitesByProviderNo(userNo);
            sites = buildSiteOptions(loadedSites, siteProviders);
            if (params.assignedTo() != null) {
                selectedAssignedTo = params.assignedTo();
            }
        } else if (!multisitesEnabled && !hasDemoView
                && CarlosProperties.getInstance().isPropertyActive("tickler_default_assigned_provider")
                && "all".equals(assignedTo)) {
            assignedTo = userNo;
        }

        String lang = locale == null ? "en" : locale.getLanguage();
        String flatpickrLocale = FLATPICKR_LOCALES.contains(lang) ? lang : "en";
        String refreshChannelScope = hasDemoView ? demographicNo : "all";
        String parentAjaxId = StringUtils.defaultString(params.parentAjaxId());
        String addTicklerUrl = safeContextPath + "/tickler/ViewAddTickler?updateParent=true&parentAjaxId="
                + SafeEncode.forUriComponent(parentAjaxId)
                + "&bFirstDisp=false&messageID=null&demographic_no="
                + SafeEncode.forUriComponent(StringUtils.defaultString(params.demoview()));
        String dataTablesLanguageUrl = safeContextPath + "/library/DataTables/i18n/"
                + SafeEncode.forUriComponent(LocaleUtils.getMessage(locale, "global.i18n.datatablescode")) + ".json";

        Messages messages = new Messages(
                LocaleUtils.getMessage(locale, "tickler.ticklerMain.msgConfirmDelete"),
                LocaleUtils.getMessage(locale, "encounter.LeftNavBar.AllLabs"),
                LocaleUtils.getMessage(locale, "tickler.ticklerMain.errorLoadFailed"),
                LocaleUtils.getMessage(locale, "tickler.ticklerMain.errorSaveViewFailed"),
                LocaleUtils.getMessage(locale, "tickler.ticklerMain.tooltipEdit"),
                LocaleUtils.getMessage(locale, "tickler.ticklerMain.tooltipAddNote"),
                LocaleUtils.getMessage(locale, "tickler.ticklerMain.tooltipViewAttachment"),
                LocaleUtils.getMessage(locale, "tickler.attachments.restricted"),
                LocaleUtils.getMessage(locale, "tickler.ticklerMain.errorNoteLoadFailed"),
                LocaleUtils.getMessage(locale, "tickler.ticklerMain.errorNoteSaveFailed"));

        Settings settings = new Settings(
                safeContextPath,
                safeContextPath + "/tickler/ListTicklers",
                safeContextPath + "/tickler/ViewTicklerEdit?tickler_no=",
                safeContextPath + "/demographic/DemographicEdit?demographic_no=",
                safeContextPath + "/CaseManagementEntryTicklerNote",
                safeContextPath + "/CaseManagementEntryTicklerNoteSave",
                safeContextPath + "/saveWorkView",
                dataTablesLanguageUrl,
                flatpickrLocale,
                refreshChannelScope,
                multisitesEnabled,
                selectedAssignedTo,
                siteProviders,
                "CompleteTicklers",
                "DeleteTicklers",
                messages);

        StaleTicklerSelectionViewModel staleSelection = staleAssembler.assemble(session, user);

        return new TicklerMainViewModel(
                hasDemoView,
                showScheduleNav,
                flatpickrLocale,
                flatpickrLocale,
                hasDemoView ? demographicNo : "",
                parentAjaxId,
                xmlVdate,
                xmlAppointmentDate,
                mrpView,
                providerView,
                assignedTo,
                statusFilter,
                multisitesEnabled,
                StringUtils.defaultString(params.site()),
                providers,
                sites,
                addTicklerUrl,
                StringUtils.defaultString(CarlosProperties.getConfidentialityStatement()),
                staleSelection,
                settings);
    }

    private static String resolveFilter(boolean hasDemoView, View saved, boolean doCreateReport, String paramValue) {
        if (hasDemoView) {
            return "all";
        }
        if (saved != null && !doCreateReport) {
            return StringUtils.defaultIfEmpty(saved.getValue(), "all");
        }
        return paramValue != null ? paramValue : "all";
    }

    /**
     * Converts active site rosters into structured provider options without building HTML strings server-side.
     */
    static List<SiteOption> buildSiteOptions(List<Site> loadedSites,
            Map<String, List<ProviderOption>> siteProviders) {
        if (loadedSites == null || loadedSites.isEmpty()) {
            return List.of();
        }
        List<SiteOption> options = new ArrayList<>(loadedSites.size());
        for (Site site : loadedSites) {
            String siteId = site.getSiteId() == null ? "" : String.valueOf(site.getSiteId());
            options.add(new SiteOption(siteId, StringUtils.defaultString(site.getName())));
            List<ProviderOption> active = new ArrayList<>();
            if (site.getProviders() != null) {
                for (Provider provider : site.getProviders()) {
                    if (ACTIVE_PROVIDER.equals(provider.getStatus())) {
                        active.add(toOption(provider));
                    }
                }
            }
            siteProviders.put(siteId, List.copyOf(active));
        }
        return options;
    }

    private static ProviderOption toOption(Provider provider) {
        return new ProviderOption(
                StringUtils.defaultString(provider.getProviderNo()),
                StringUtils.defaultString(provider.getLastName()),
                StringUtils.defaultString(provider.getFirstName()));
    }
}

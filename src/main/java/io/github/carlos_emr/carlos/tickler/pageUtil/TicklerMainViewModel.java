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

import java.util.List;
import java.util.Map;

/**
 * Prepared data for {@code tickler/ticklerMain.jsp}.
 *
 * @param hasDemoView              true when scoped to a single patient
 * @param showScheduleNav          true when rendered inside the schedule shell
 * @param flatpickrLocale          allowlisted Flatpickr locale code ({@code en}, {@code es}, {@code fr}, {@code pl}, or {@code pt})
 * @param htmlLang                 HTML {@code lang} attribute value
 * @param demoviewField            value for the hidden {@code demoview} input
 * @param parentAjaxId             optional encounter panel id
 * @param xmlVdate                 begin date filter
 * @param xmlAppointmentDate       end date filter
 * @param mrpView                  selected MRP filter
 * @param providerView             selected creator filter
 * @param assignedTo               selected assignee filter
 * @param ticklerView              selected status filter ({@code A}, {@code C}, or {@code D})
 * @param multisitesEnabled        whether multisite clinic selection is active
 * @param selectedSiteId           currently selected site id
 * @param providers                active providers for filter dropdowns
 * @param sites                    multisite clinics for the site dropdown
 * @param addTicklerUrl            URL opening the Add Tickler popup
 * @param confidentialityStatement footer confidentiality statement for print view
 * @param staleSelection           shared stale-selection notice model
 * @param settings                 client configuration for {@code js/tickler/ticklerMain.js}
 * @since 2027-01-01
 */
public record TicklerMainViewModel(
        boolean hasDemoView,
        boolean showScheduleNav,
        String flatpickrLocale,
        String htmlLang,
        String demoviewField,
        String parentAjaxId,
        String xmlVdate,
        String xmlAppointmentDate,
        String mrpView,
        String providerView,
        String assignedTo,
        String ticklerView,
        boolean multisitesEnabled,
        String selectedSiteId,
        List<ProviderOption> providers,
        List<SiteOption> sites,
        String addTicklerUrl,
        String confidentialityStatement,
        StaleTicklerSelectionViewModel staleSelection,
        Settings settings) {

    public TicklerMainViewModel {
        providers = List.copyOf(providers);
        sites = List.copyOf(sites);
    }

    /**
     * One active provider option.
     *
     * @param providerNo provider number
     * @param lastName   last name
     * @param firstName  first name
     */
    public record ProviderOption(String providerNo, String lastName, String firstName) {
    }

    /**
     * One clinic site option.
     *
     * @param siteId site identifier as string
     * @param name   site display name
     */
    public record SiteOption(String siteId, String name) {
    }

    /**
     * Client settings serialized to {@code js/tickler/ticklerMain.js}.
     *
     * @param contextPath           application context path
     * @param listUrl               DataTables GET endpoint
     * @param editUrlPrefix         edit popup URL prefix ending with {@code tickler_no=}
     * @param demographicUrlPrefix  demographic edit popup URL prefix ending with {@code demographic_no=}
     * @param noteGetUrl            GET endpoint loading a tickler note
     * @param noteSaveUrl           POST endpoint saving a tickler note
     * @param saveViewUrl           POST endpoint saving filter preferences
     * @param dataTablesLanguageUrl DataTables i18n JSON URL
     * @param flatpickrLocale       allowlisted Flatpickr locale code
     * @param refreshChannelScope   patient id or {@code "all"} for BroadcastChannel
     * @param multisitesEnabled     whether multisite clinic switching is active
     * @param selectedAssignedTo    initial assignee to restore on multisite installs
     * @param siteProviders         active providers grouped by site id
     * @param completeAction        form action path for Complete Selected
     * @param deleteAction          form action path for Delete Selected
     * @param messages              localized messages used by {@code js/tickler/ticklerMain.js}
     */
    public record Settings(
            String contextPath,
            String listUrl,
            String editUrlPrefix,
            String demographicUrlPrefix,
            String noteGetUrl,
            String noteSaveUrl,
            String saveViewUrl,
            String dataTablesLanguageUrl,
            String flatpickrLocale,
            String refreshChannelScope,
            boolean multisitesEnabled,
            String selectedAssignedTo,
            Map<String, List<ProviderOption>> siteProviders,
            String completeAction,
            String deleteAction,
            Messages messages) {
        public Settings {
            siteProviders = Map.copyOf(siteProviders);
        }
    }

    /**
     * Localized messages used by {@code js/tickler/ticklerMain.js}.
     *
     * @param confirmDelete        delete confirmation prompt
     * @param allLabs              "All" label for DataTables page length menu
     * @param errorLoadFailed      error banner shown when loading ticklers fails
     * @param errorSaveViewFailed  tooltip shown when saving view preferences fails
     * @param tooltipEdit          edit button tooltip
     * @param tooltipAddNote       add-note button tooltip
     * @param tooltipViewAttachment attachment link tooltip
     * @param attachmentRestricted restricted attachment tooltip
     * @param errorNoteLoadFailed  alert shown when loading a note fails
     * @param errorNoteSaveFailed  alert shown when saving a note fails
     */
    public record Messages(
            String confirmDelete,
            String allLabs,
            String errorLoadFailed,
            String errorSaveViewFailed,
            String tooltipEdit,
            String tooltipAddNote,
            String tooltipViewAttachment,
            String attachmentRestricted,
            String errorNoteLoadFailed,
            String errorNoteSaveFailed) {
    }
}

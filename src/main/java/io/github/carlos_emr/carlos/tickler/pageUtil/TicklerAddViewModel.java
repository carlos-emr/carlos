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

import java.util.List;

/**
 * Prepared data for {@code tickler/ticklerAdd.jsp}.
 *
 * @param patientDroppedForDocument true when an unrelated forwarding document caused the patient to be cleared
 * @param requestDemographicNo      authorized patient number or empty string
 * @param demoNoValue               value for the hidden {@code demographic_no} input
 * @param demoName                  patient display name or search keyword
 * @param chartNo                   patient chart number
 * @param parentAjaxId              optional encounter panel id
 * @param updateParent              whether to notify the opener window
 * @param taskTo                    default/selected assignee provider number (empty when unavailable)
 * @param taskToParam               raw {@code taskTo} parameter carried by the patient search form
 * @param taskToDisabled            true when the patient search form leaves {@code taskTo} disabled
 * @param userNo                    logged-in provider number
 * @param searchMode                demographic search mode
 * @param originalPage              return URL for demographic search
 * @param xmlAppointmentDate        initial service date in {@code yyyy-MM-dd} format
 * @param priority                  normalized priority ({@code High}, {@code Normal}, or {@code Low})
 * @param suggestedMessage          optional message seeded by the opener
 * @param docType                   optional forwarding document type
 * @param docId                     optional forwarding document id
 * @param unavailableTaskAssignee   true when the requested assignee is not an active provider
 * @param multisitesEnabled         whether multisite clinic selection is active
 * @param taskToName                display label for the preferred/selected assignee
 * @param taskToIsMrp               true when the preference targets the patient MRP with no patient attached
 * @param taskToNameBinValue        localized label stored in {@code #taskToNameBin}
 * @param hasSavedPreference        true when the provider has a saved {@code tickler_task_assignee} preference
 * @param showPreferenceOption      true when the site selector appends the preference/restored option
 * @param sites                     multisite clinic options with active providers
 * @param activeProviders           active providers for single-site selection
 * @param suggestedTexts            active suggested text templates
 * @param suggestedTextUrl          URL opening the suggested-text editor popup
 * @param attachments               prepared shared attachment panel and dialog model
 * @param settings                  client configuration for {@code js/tickler/ticklerAdd.js}
 * @since 2027-01-01
 */
public record TicklerAddViewModel(
        boolean patientDroppedForDocument,
        String requestDemographicNo,
        String demoNoValue,
        String demoName,
        String chartNo,
        String parentAjaxId,
        String updateParent,
        String taskTo,
        String taskToParam,
        boolean taskToDisabled,
        String userNo,
        String searchMode,
        String originalPage,
        String xmlAppointmentDate,
        String priority,
        String suggestedMessage,
        String docType,
        String docId,
        boolean unavailableTaskAssignee,
        boolean multisitesEnabled,
        String taskToName,
        boolean taskToIsMrp,
        String taskToNameBinValue,
        boolean hasSavedPreference,
        boolean showPreferenceOption,
        List<SiteOption> sites,
        List<ProviderOption> activeProviders,
        List<String> suggestedTexts,
        String suggestedTextUrl,
        TicklerAttachmentsViewModel attachments,
        Settings settings) {

    public TicklerAddViewModel {
        sites = List.copyOf(sites);
        activeProviders = List.copyOf(activeProviders);
        suggestedTexts = List.copyOf(suggestedTexts);
    }

    /**
     * One active provider option.
     *
     * @param providerNo provider number
     * @param lastName   last name
     * @param firstName  first name
     * @param selected   whether initially selected
     */
    public record ProviderOption(String providerNo, String lastName, String firstName, boolean selected) {
    }

    /**
     * One clinic site option and its active providers.
     *
     * @param name      site display name (also option value)
     * @param bgColor   validated CSS background color or empty string
     * @param providers active providers assigned to the site
     */
    public record SiteOption(String name, String bgColor, List<ProviderOption> providers) {
        public SiteOption {
            providers = List.copyOf(providers);
        }
    }

    /**
     * Client settings serialized to {@code js/tickler/ticklerAdd.js}.
     *
     * @param addUrl               POST endpoint for standard save
     * @param writeAndAddUrl       POST endpoint for save + write to encounter
     * @param broadcastDemoNo      patient id or {@code "0"} for the refresh broadcast channel
     * @param multisitesEnabled    whether multisite clinic switching is enabled
     * @param hasSavedPreference   whether the saved-preference wrapper starts visible
     * @param showPreferenceOption whether to append the restored/preference site option
     * @param taskTo               selected provider number
     * @param taskToNameBinValue   display text for the preference option
     * @param sites                multisite clinics and active providers
     * @param messages             localized texts used by {@code js/tickler/ticklerAdd.js}
     */
    public record Settings(
            String addUrl,
            String writeAndAddUrl,
            String broadcastDemoNo,
            boolean multisitesEnabled,
            boolean hasSavedPreference,
            boolean showPreferenceOption,
            String taskTo,
            String taskToNameBinValue,
            List<SiteOption> sites,
            Messages messages) {
        public Settings {
            sites = List.copyOf(sites);
        }
    }

    /**
     * Localized messages used by {@code js/tickler/ticklerAdd.js}.
     *
     * @param draftSearchUnavailable  alert shown when draft fields are missing before patient search
     * @param quickPickFrom           quick-pick display prefix
     * @param quickPickReset          quick-pick reset display prefix
     * @param quickPickTooltip        quick-pick button tooltip
     * @param selectPreference        label for the preference option in the clinic selector
     * @param errorNetworkFailed      network error alert
     * @param errorSessionExpired     session expiry alert
     * @param recipientRequired       refused recipient validation message
     * @param errorSaveFailed         save failure / timeout alert
     * @param warnLinkFailed          warning when attachments failed to save
     * @param warnEncounterWriteFailed warning when encounter note failed to write
     * @param msgInvalidDemographic   missing patient validation message
     * @param msgMissingDate          missing/invalid date validation message
     * @param msgMustAssignProvider   missing assignee validation message
     */
    public record Messages(
            String draftSearchUnavailable,
            String quickPickFrom,
            String quickPickReset,
            String quickPickTooltip,
            String selectPreference,
            String errorNetworkFailed,
            String errorSessionExpired,
            String recipientRequired,
            String errorSaveFailed,
            String warnLinkFailed,
            String warnEncounterWriteFailed,
            String msgInvalidDemographic,
            String msgMissingDate,
            String msgMustAssignProvider) {
    }
}

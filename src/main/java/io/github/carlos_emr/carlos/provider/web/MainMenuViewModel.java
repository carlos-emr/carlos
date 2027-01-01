/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import java.util.List;

/**
 * Immutable view model for the shared top navigation menu rendered by {@code provider/mainMenuBody.jsp}.
 *
 * @param contextPath                application context path
 * @param logoUrl                    URL of the small CARLOS logo image
 * @param viewAll                    whether {@code viewall=1} is active on the current request
 * @param scheduleNavActive          whether {@code scheduleNav=1} is active on the current request
 * @param mobileOptimized            whether the session has mobile optimization enabled
 * @param scheduleTabActive          whether the Schedule tab should be highlighted
 * @param searchTabActive            whether the Search tab should be highlighted
 * @param inboxTabActive             whether the Inbox tab should be highlighted
 * @param ticklerTabActive           whether the Tickler tab should be highlighted
 * @param messengerTabActive         whether the Messenger tab should be highlighted
 * @param consultationTabActive      whether the Consultations tab should be highlighted
 * @param documentTabActive          whether the Documents tab should be highlighted
 * @param reportTabActive            whether the Reports tab should be highlighted
 * @param adminTabActive             whether the Administration tab should be highlighted
 * @param scheduleUrl                destination for the Schedule tab when not in view-all mode
 * @param scheduleWorkspaceUrl       return link to the Schedule Workspace when viewing legacy schedule, or {@code null}
 * @param searchUrl                  destination for patient search
 * @param inboxUrl                   destination for inbox popup/menu helper
 * @param inboxHref                  direct href for inbox link when in schedule shell mode, or {@code "#"}
 * @param unclaimedLabUrl            destination for unclaimed labs popup/menu helper
 * @param unclaimedLabHref           direct href for unclaimed labs link when in schedule shell mode, or {@code "#"}
 * @param ticklerUrl                 destination for ticklers
 * @param messengerUrl               destination for messenger
 * @param consultationUrl            destination for incoming consultations
 * @param documentReportUrl          destination for provider documents
 * @param reportIndexUrl             destination for report index
 * @param referralsUrl               destination for referral management
 * @param workflowUrl                destination for workflow list
 * @param programsUrl                destination for programs and waitlist
 * @param administrationUrl          destination for administration panel
 * @param sharedDashboardUrl         destination for shared outcomes dashboard
 * @param scratchUrl                 destination for scratch pad
 * @param preferencesUrl             destination for provider preferences
 * @param logoutUrl                  destination for logout
 * @param canSearch                  whether the Search entry is visible
 * @param canOpenInbox               whether the Inbox entry is visible
 * @param hasUnclaimedLab            whether the unclaimed lab indicator should be shown
 * @param newLabCount                count of unacknowledged labs for the current provider
 * @param canOpenTickler             whether the Tickler entry is visible
 * @param newTicklerCount            count of active ticklers for the current provider
 * @param canOpenMessenger           whether the Messenger entry is visible
 * @param newMessageCount            total unread messages for the current provider
 * @param newDemographicMessageCount unread demographic messages for the current provider
 * @param canOpenConsultations       whether the Consultations entry is visible
 * @param canOpenDocuments           whether the Documents entry is visible
 * @param canOpenReports             whether the Reports entry is visible
 * @param canManageReferrals         whether the Referrals entry is visible
 * @param showWorkflow               whether the Workflow entry is visible
 * @param canOpenPrograms            whether the Programs entry is visible
 * @param programPendingCount        pending waitlist referral count for the current provider
 * @param canOpenAdministration      whether the Administration entry is visible
 * @param canOpenDashboards          whether the Dashboards dropdown is visible
 * @param canOpenSharedDashboard     whether the shared outcomes dashboard link is visible
 * @param dashboards                 active dashboard entries to list in the dropdown
 * @param clinicHelpUrl              configured external clinic help URL
 * @param helpNodes                  sanitized rich-text clinic help DOM nodes (empty when using {@code clinicHelpUrl})
 * @param canOpenPreferences         whether the provider name links to Preferences
 * @param userDisplayName            display name of the signed-in provider
 * @since 2026-12-31
 */
public record MainMenuViewModel(
        String contextPath,
        String logoUrl,
        boolean viewAll,
        boolean scheduleNavActive,
        boolean mobileOptimized,
        boolean scheduleTabActive,
        boolean searchTabActive,
        boolean inboxTabActive,
        boolean ticklerTabActive,
        boolean messengerTabActive,
        boolean consultationTabActive,
        boolean documentTabActive,
        boolean reportTabActive,
        boolean adminTabActive,
        String scheduleUrl,
        String scheduleWorkspaceUrl,
        String searchUrl,
        String inboxUrl,
        String inboxHref,
        String unclaimedLabUrl,
        String unclaimedLabHref,
        String ticklerUrl,
        String messengerUrl,
        String consultationUrl,
        String documentReportUrl,
        String reportIndexUrl,
        String referralsUrl,
        String workflowUrl,
        String programsUrl,
        String administrationUrl,
        String sharedDashboardUrl,
        String scratchUrl,
        String preferencesUrl,
        String logoutUrl,
        boolean canSearch,
        boolean canOpenInbox,
        boolean hasUnclaimedLab,
        int newLabCount,
        boolean canOpenTickler,
        int newTicklerCount,
        boolean canOpenMessenger,
        int newMessageCount,
        int newDemographicMessageCount,
        boolean canOpenConsultations,
        boolean canOpenDocuments,
        boolean canOpenReports,
        boolean canManageReferrals,
        boolean showWorkflow,
        boolean canOpenPrograms,
        long programPendingCount,
        boolean canOpenAdministration,
        boolean canOpenDashboards,
        boolean canOpenSharedDashboard,
        List<DashboardLink> dashboards,
        String clinicHelpUrl,
        List<HelpNode> helpNodes,
        boolean canOpenPreferences,
        String userDisplayName) {

    public MainMenuViewModel {
        dashboards = List.copyOf(dashboards);
        helpNodes = List.copyOf(helpNodes);
    }

    /**
     * One active dashboard entry inside the main menu dropdown.
     *
     * @param url  dashboard display URL
     * @param name dashboard display label
     */
    public record DashboardLink(String url, String name) {
    }

    /**
     * One sanitized node of administrator-configured clinic help markup.
     *
     * @param kind     {@code "text"} for plain text or an allowlisted lowercase HTML tag name
     * @param text     plain text content when {@code kind} is {@code "text"}, otherwise {@code ""}
     * @param href     validated link target when {@code kind} is {@code "a"}, otherwise {@code ""}
     * @param children child nodes for container elements
     */
    public record HelpNode(String kind, String text, String href, List<HelpNode> children) {

        public HelpNode {
            children = List.copyOf(children);
        }

        /** Creates a plain-text help node. */
        public static HelpNode textNode(String value) {
            return new HelpNode("text", value == null ? "" : value, "", List.of());
        }

        /** Creates an allowlisted element help node. */
        public static HelpNode element(String tagName, String href, List<HelpNode> children) {
            return new HelpNode(tagName, "", href == null ? "" : href, children);
        }
    }
}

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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/mainMenu.jsp
 * and WEB-INF/jspf/administration-menu-gate.jspf.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.apache.commons.lang3.StringUtils;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Dashboard;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.programs.service.ProgramReferralManager;
import io.github.carlos_emr.carlos.provider.web.MainMenuViewModel.DashboardLink;
import io.github.carlos_emr.carlos.provider.web.MainMenuViewModel.HelpNode;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleViewRoute;
import io.github.carlos_emr.carlos.utility.HelpHtmlSanitizer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.NavPath;
import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * Assembles the view model and administration-menu gate flag for {@code provider/mainMenuBody.jsp}
 * and {@code /provider/AdministrationMenuGate}.
 *
 * <p>Each administration security object is checked individually so a restrictive privilege row on
 * one object can never mask a read grant on another (issues #4238 and #4623).</p>
 *
 * @since 2026-12-31
 */
@Service
public class MainMenuViewModelAssembler {

    /**
     * Security objects granting visibility to the Administration link, checked one at a time.
     * Order checks the broadest objects first so administrators finish in a single lookup.
     */
    static final List<String> ADMIN_MENU_OBJECTS = List.of(
            "_admin",
            "_admin.flowsheet",
            "_admin.userAdmin",
            "_admin.schedule",
            "_admin.billing",
            "_admin.resource",
            "_admin.reporting",
            "_admin.backup",
            "_admin.messenger",
            "_admin.eform",
            "_admin.encounter",
            "_admin.misc",
            "_admin.fax",
            "_admin.systemMessage",
            "_admin.issueEditor",
            "_admin.programs",
            "_admin.oneid.recovery");

    private static final String RELATIVE_LINK_BASE_URI = "https://carlos.invalid/";
    private static final int MAX_HELP_DEPTH = 16;
    private static final Set<String> ALLOWED_HELP_TAGS = Set.of(
            "a", "b", "blockquote", "br", "cite", "code", "dd", "del", "div", "dl", "dt",
            "em", "h1", "h2", "h3", "h4", "h5", "h6", "hr", "i", "li", "ol", "p", "pre",
            "q", "s", "small", "span", "strike", "strong", "sub", "sup", "u", "ul");
    private static final Set<String> VOID_HELP_TAGS = Set.of("br", "hr");

    private final SecurityInfoManager rights;
    private final UserPropertyDAO userPropertyDao;
    private final ProviderLabRoutingDao labRoutingDao;
    private final TabAlertsRefreshViewModelAssembler tabAlerts;
    private final ProgramReferralManager programReferralManager;
    private final DashboardManager dashboardManager;

    /**
     * Creates the assembler.
     *
     * @param rights                 SecurityInfoManager for role privilege checks
     * @param userPropertyDao        UserPropertyDAO for clinic help settings
     * @param labRoutingDao          ProviderLabRoutingDao for unclaimed lab status
     * @param tabAlerts              TabAlertsRefreshViewModelAssembler for lab, tickler, and message counts
     * @param programReferralManager ProgramReferralManager for pending waitlist badge count
     * @param dashboardManager       DashboardManager for active dashboard links
     */
    public MainMenuViewModelAssembler(
            SecurityInfoManager rights,
            UserPropertyDAO userPropertyDao,
            ProviderLabRoutingDao labRoutingDao,
            TabAlertsRefreshViewModelAssembler tabAlerts,
            ProgramReferralManager programReferralManager,
            DashboardManager dashboardManager) {
        this.rights = rights;
        this.userPropertyDao = userPropertyDao;
        this.labRoutingDao = labRoutingDao;
        this.tabAlerts = tabAlerts;
        this.programReferralManager = programReferralManager;
        this.dashboardManager = dashboardManager;
    }

    /**
     * Returns whether the signed-in user holds read access on any of the administration menu objects.
     * Each object is checked individually to avoid cross-object privilege masking (issues #4238, #4623).
     *
     * @param user LoggedInInfo signed-in user
     * @return boolean {@code true} if the Administration link should be offered
     */
    public boolean canOpenAdministration(LoggedInInfo user) {
        if (user == null) {
            return false;
        }
        for (String objectName : ADMIN_MENU_OBJECTS) {
            if (rights.hasPrivilege(user, objectName, SecurityInfoManager.READ, null)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Builds the menu model for the outer request being rendered.
     *
     * @param request HttpServletRequest the active request (outer URI/parameters are preserved across includes)
     * @param user    LoggedInInfo the signed-in user
     * @return MainMenuViewModel immutable menu state
     */
    public MainMenuViewModel assemble(HttpServletRequest request, LoggedInInfo user) {
        GregorianCalendar cal = new GregorianCalendar();
        int curYear = cal.get(Calendar.YEAR);
        int curMonth = cal.get(Calendar.MONTH) + 1;
        int curDay = cal.get(Calendar.DAY_OF_MONTH);

        HttpSession session = request.getSession(false);
        String ctx = Objects.toString(request.getContextPath(), "");
        CarlosProperties properties = CarlosProperties.getInstance();
        String clinicHelpUrl = resolveClinicHelpUrl(properties);
        List<HelpNode> helpNodes = resolveHelpNodes();

        boolean mobileOptimized = session != null && session.getAttribute("mobileOptimized") != null;
        boolean scheduleNavActive = "1".equals(request.getParameter("scheduleNav"));
        boolean viewAll = "1".equals(request.getParameter("viewall"));

        Provider provider = user != null ? user.getLoggedInProvider() : null;
        String curUserNo = provider != null
                ? Objects.toString(provider.getProviderNo(), "")
                : Objects.toString(session != null ? session.getAttribute("user") : null, "");
        String firstName = provider != null ? Objects.toString(provider.getFirstName(), "") : "";
        String lastName = provider != null ? Objects.toString(provider.getLastName(), "") : "";
        String userDisplayName = firstName + " " + lastName;
        String encodedUserName = URLEncoder.encode(StringUtils.trim(userDisplayName), StandardCharsets.UTF_8);

        boolean scheduleTabActive = NavPath.requestPathMatches(request, "/provider/providercontrol",
                "/provider/appointmentprovideradmin", "/provider/appointmentprovideradminday",
                "/schedule/workspace");
        boolean searchTabActive = NavPath.requestPathMatches(request, "/demographic/ViewSearch");
        boolean inboxTabActive = NavPath.requestPathMatches(request, "/web/inboxhub",
                "/documentManager/ViewInbox");
        boolean ticklerTabActive = NavPath.requestPathMatches(request, "/tickler/");
        boolean messengerTabActive = NavPath.requestPathMatches(request, "/messenger/");
        boolean consultationTabActive = NavPath.requestPathMatches(request, "/encounter/IncomingConsultation",
                "/encounter/oscarConsultationRequest");
        boolean documentTabActive = NavPath.requestPathMatches(request, "/documentManager/") && !inboxTabActive;
        boolean reportTabActive = NavPath.requestPathMatches(request, "/report/", "/oscarReport/");
        boolean adminTabActive = NavPath.requestPathMatches(request, "/administration", "/admin/");

        String scheduleWorkspaceUrl = scheduleTabActive && session != null
                && session.getAttribute(ScheduleViewRoute.LEGACY_CHOICE) != null
                ? ScheduleViewRoute.workspaceUrl(ctx, request, null)
                : null;

        String encodedUserNo = SafeEncode.forUriComponent(curUserNo);
        String scheduleUrl = ctx + "/provider/providercontrol?year=" + curYear + "&month=" + curMonth
                + "&day=" + curDay + "&view=0&displaymode=day&dboperation=searchappointmentday&viewall=1";
        String searchUrl = ctx + "/demographic/ViewSearch";
        String inboxUrl = ctx + "/web/inboxhub/Inboxhub?method=displayInboxForm";
        String unclaimedLabUrl = inboxUrl + "&unclaimed=1";
        String inboxHref = scheduleNavActive ? inboxUrl + "&scheduleNav=1" : "#";
        String unclaimedLabHref = scheduleNavActive ? unclaimedLabUrl + "&scheduleNav=1" : "#";
        String ticklerUrl = ctx + "/tickler/ViewTicklerMain";
        String messengerUrl = ctx + "/messenger/DisplayMessages?providerNo=" + encodedUserNo
                + "&userName=" + encodedUserName;
        String consultationUrl = ctx + "/encounter/IncomingConsultation?providerNo=" + encodedUserNo
                + "&userName=" + encodedUserName;
        String documentReportUrl = ctx + "/documentManager/ViewDocumentReport?function=providers&functionid="
                + encodedUserNo;
        String reportIndexUrl = ctx + "/report/ViewReportindex";
        String referralsUrl = ctx + "/admin/ManageBillingReferral";
        String workflowUrl = ctx + "/oscarWorkflow/WorkFlowList";
        String programsUrl = ctx + "/programs/ProgramWaitlist";
        String administrationUrl = ctx + "/administration";
        String dashboardUrlPrefix = ctx + "/web/dashboard/display/DashboardDisplay?dashboardId=";
        String sharedDashboardUrl = ctx + "/web/dashboard/display/sharedOutcomesDashboard";
        String scratchUrl = ctx + "/Scratch";
        String preferencesUrl = ctx + "/provider/ViewProviderPreference?provider_no=" + encodedUserNo;
        String logoutUrl = ctx + "/logoutPage";
        String logoUrl = ctx + "/images/oscar_logo_small.png";

        boolean canSearch = canRead(user, "_search");
        String notForCaisi = properties.getProperty("NOT_FOR_CAISI");
        boolean inboxPropertyOn = notForCaisi == null || "no".equals(notForCaisi);
        boolean canOpenInbox = inboxPropertyOn && canRead(user, "_appointment.doctorLink");
        int newLabCount = canOpenInbox && !curUserNo.isEmpty()
                ? tabAlerts.assemble("oscar_new_lab", user).count() : 0;
        boolean hasUnclaimedLab = canOpenInbox
                && labRoutingDao.existsByProviderNoAndStatus(ProviderLabRoutingDao.UNCLAIMED_PROVIDER, "N");

        boolean canOpenTickler = canRead(user, "_tickler");
        int newTicklerCount = canOpenTickler && !curUserNo.isEmpty()
                ? tabAlerts.assemble("oscar_new_tickler", user).count() : 0;

        boolean canOpenMessenger = canRead(user, "_msg");
        int newMessageCount = 0;
        int newDemographicMessageCount = 0;
        if (canOpenMessenger && !curUserNo.isEmpty()) {
            TabAlertsRefreshViewModel msgAlerts = tabAlerts.assemble("oscar_new_msg", user);
            newMessageCount = msgAlerts.count();
            newDemographicMessageCount = msgAlerts.demographicCount();
        }

        boolean canOpenConsultations = canRead(user, "_con");
        boolean canOpenDocuments = canRead(user, "_edoc");
        boolean canOpenReports = canRead(user, "_report");
        boolean canManageReferrals = "yes".equals(properties.getProperty("referral_menu"))
                && canRead(user, "_admin,_admin.misc");
        boolean showWorkflow = "yes".equals(properties.getProperty("WORKFLOW"));

        boolean canOpenPrograms = canRead(user, "_program");
        long programPendingCount = canOpenPrograms ? countPendingPrograms(user) : 0L;

        boolean canOpenAdministration = canOpenAdministration(user);
        boolean canOpenDashboards = canRead(user, "_dashboardDisplay");
        boolean canOpenSharedDashboard = canOpenDashboards && canRead(user, "_dashboardCommonLink");
        List<DashboardLink> dashboards = canOpenDashboards ? loadDashboards(user, dashboardUrlPrefix) : List.of();
        boolean canOpenPreferences = canRead(user, "_pref");

        return new MainMenuViewModel(
                ctx,
                logoUrl,
                viewAll,
                scheduleNavActive,
                mobileOptimized,
                scheduleTabActive,
                searchTabActive,
                inboxTabActive,
                ticklerTabActive,
                messengerTabActive,
                consultationTabActive,
                documentTabActive,
                reportTabActive,
                adminTabActive,
                scheduleUrl,
                scheduleWorkspaceUrl,
                searchUrl,
                inboxUrl,
                inboxHref,
                unclaimedLabUrl,
                unclaimedLabHref,
                ticklerUrl,
                messengerUrl,
                consultationUrl,
                documentReportUrl,
                reportIndexUrl,
                referralsUrl,
                workflowUrl,
                programsUrl,
                administrationUrl,
                sharedDashboardUrl,
                scratchUrl,
                preferencesUrl,
                logoutUrl,
                canSearch,
                canOpenInbox,
                hasUnclaimedLab,
                newLabCount,
                canOpenTickler,
                newTicklerCount,
                canOpenMessenger,
                newMessageCount,
                newDemographicMessageCount,
                canOpenConsultations,
                canOpenDocuments,
                canOpenReports,
                canManageReferrals,
                showWorkflow,
                canOpenPrograms,
                programPendingCount,
                canOpenAdministration,
                canOpenDashboards,
                canOpenSharedDashboard,
                dashboards,
                clinicHelpUrl,
                helpNodes,
                canOpenPreferences,
                userDisplayName);
    }

    private boolean canRead(LoggedInInfo user, String objectName) {
        return user != null && rights.hasPrivilege(user, objectName, SecurityInfoManager.READ, null);
    }

    private String resolveClinicHelpUrl(CarlosProperties properties) {
        String url = properties.getProperty("resource_base_url");
        UserProperty saved = userPropertyDao.getProp("resource_baseurl");
        if (saved != null && saved.getValue() != null && !saved.getValue().isBlank()) {
            url = saved.getValue();
        }
        return Objects.toString(url, "");
    }

    private List<HelpNode> resolveHelpNodes() {
        UserProperty saved = userPropertyDao.getProp("resource_helpHtml");
        if (saved == null) {
            return List.of();
        }
        String sanitized = HelpHtmlSanitizer.sanitize(saved.getValue());
        if (sanitized.isEmpty()) {
            return List.of();
        }
        Document doc = Jsoup.parseBodyFragment(sanitized, RELATIVE_LINK_BASE_URI);
        return toHelpNodes(doc.body().childNodes(), 0);
    }

    private long countPendingPrograms(LoggedInInfo user) {
        try {
            return programReferralManager == null ? 0L : programReferralManager.countPendingWaitlistForProvider(user);
        } catch (RuntimeException ignored) {
            return 0L;
        }
    }

    private List<DashboardLink> loadDashboards(LoggedInInfo user, String prefix) {
        List<Dashboard> active = dashboardManager.getActiveDashboards(user);
        if (active == null || active.isEmpty()) {
            return List.of();
        }
        List<DashboardLink> links = new ArrayList<>(active.size());
        for (Dashboard dashboard : active) {
            if (dashboard != null) {
                links.add(new DashboardLink(
                        prefix + SafeEncode.forUriComponent(String.valueOf(dashboard.getId())),
                        Objects.toString(dashboard.getName(), "")));
            }
        }
        return links;
    }

    static List<HelpNode> toHelpNodes(List<Node> nodes, int depth) {
        if (nodes == null || nodes.isEmpty() || depth > MAX_HELP_DEPTH) {
            return List.of();
        }
        List<HelpNode> result = new ArrayList<>(nodes.size());
        for (Node node : nodes) {
            if (node instanceof TextNode textNode) {
                result.add(HelpNode.textNode(textNode.getWholeText()));
            } else if (node instanceof Element element) {
                String tag = element.tagName().toLowerCase(Locale.ROOT);
                if (!ALLOWED_HELP_TAGS.contains(tag)) {
                    result.addAll(toHelpNodes(element.childNodes(), depth + 1));
                    continue;
                }
                if (VOID_HELP_TAGS.contains(tag)) {
                    result.add(HelpNode.element(tag, "", List.of()));
                    continue;
                }
                List<HelpNode> children = toHelpNodes(element.childNodes(), depth + 1);
                String href = "a".equals(tag) ? sanitizeHelpHref(element.attr("href")) : "";
                result.add(HelpNode.element(tag, href, children));
            }
        }
        return result;
    }

    static String sanitizeHelpHref(String rawHref) {
        if (rawHref == null) {
            return "";
        }
        String trimmed = rawHref.trim();
        if (trimmed.isEmpty() || trimmed.startsWith("//")) {
            return "";
        }
        int colon = trimmed.indexOf(':');
        if (colon >= 0) {
            int firstDelimiter = firstIndexOfAny(trimmed, '/', '?', '#');
            if (firstDelimiter < 0 || colon < firstDelimiter) {
                String scheme = trimmed.substring(0, colon).toLowerCase(Locale.ROOT);
                if (!"http".equals(scheme) && !"https".equals(scheme) && !"mailto".equals(scheme)) {
                    return "";
                }
            }
        }
        return trimmed;
    }

    private static int firstIndexOfAny(String value, char a, char b, char c) {
        int result = -1;
        for (char target : new char[]{a, b, c}) {
            int index = value.indexOf(target);
            if (index >= 0 && (result < 0 || index < result)) {
                result = index;
            }
        }
        return result;
    }
}

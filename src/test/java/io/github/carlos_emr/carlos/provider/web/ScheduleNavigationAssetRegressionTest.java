/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.provider.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guards schedule navigation JSP defaults that are otherwise only exercised
 * through provider schedule rendering.
 *
 * @since 2026-05-20
 */
@DisplayName("Schedule navigation asset regressions")
@Tag("unit")
@Tag("provider")
class ScheduleNavigationAssetRegressionTest {

    private static final Path SCHEDULE_PAGE_SCRIPT =
            Path.of("src", "main", "java", "io", "github", "carlos_emr", "carlos", "provider", "service",
                    "SchedulePageScriptService.java");
    private static final Path SCHEDULE_PAGE_JS =
            Path.of("src", "main", "webapp", "js", "provider", "schedulePage.js");
    private static final Path PROVIDER_PREFERENCE_ASSEMBLER =
            Path.of("src", "main", "java", "io", "github", "carlos_emr", "carlos", "provider", "web",
                    "ProviderPreferenceViewModelAssembler.java");
    private static final Path PROVIDER_PREFERENCE_JSP =
            Path.of("src", "main", "webapp", "WEB-INF", "jsp", "provider", "providerpreference.jsp");
    private static final Path PREFERENCES_SAVED_SCRIPT =
            Path.of("src", "main", "webapp", "js", "provider", "preferencesSaved.js");
    private static final Path DOCUMENT_REPORT_JSP =
            Path.of("src", "main", "webapp", "WEB-INF", "jsp", "documentManager", "documentReport.jsp");
    private static final Path ADD_DOCUMENT_JSP =
            Path.of("src", "main", "webapp", "WEB-INF", "jsp", "documentManager", "addDocument.jsp");
    private static final Path DISPLAY_MESSAGES_JSP =
            Path.of("src", "main", "webapp", "WEB-INF", "jsp", "messenger", "DisplayMessages.jsp");
    private static final Path VIEW_MESSAGE_JSP =
            Path.of("src", "main", "webapp", "WEB-INF", "jsp", "messenger", "ViewMessage.jsp");
    private static final Path CREATE_MESSAGE_JSP =
            Path.of("src", "main", "webapp", "WEB-INF", "jsp", "messenger", "CreateMessage.jsp");
    private static final Path SENT_MESSAGE_JSP =
            Path.of("src", "main", "webapp", "WEB-INF", "jsp", "messenger", "SentMessage.jsp");
    private static final Path MESSENGER_SCHEDULE_NAV_JSPF =
            Path.of("src", "main", "webapp", "WEB-INF", "jsp", "messenger", "messengerScheduleNav.jspf");
    private static final Path INBOXHUB_JSP =
            Path.of("src", "main", "webapp", "WEB-INF", "jsp", "web", "inboxhub", "Inboxhub.jsp");
    private static final Path INBOXHUB_BOOTSTRAP_JS =
            Path.of("src", "main", "webapp", "js", "inboxhub", "inboxhubBootstrap.js");
    private static final Path TICKLER_MAIN_JSP =
            Path.of("src", "main", "webapp", "WEB-INF", "jsp", "tickler", "ticklerMain.jsp");
    private static final Path MAIN_MENU_JSP =
            Path.of("src", "main", "webapp", "WEB-INF", "jsp", "provider", "mainMenu.jsp");
    private static final Path MAIN_MENU_BODY_JSP =
            Path.of("src", "main", "webapp", "WEB-INF", "jsp", "provider", "mainMenuBody.jsp");
    private static final Path MAIN_MENU_ITEMS_TAG =
            Path.of("src", "main", "webapp", "WEB-INF", "tags", "provider", "mainMenuItems.tag");
    private static final Path MAIN_MENU_ASSEMBLER =
            Path.of("src", "main", "java", "io", "github", "carlos_emr", "carlos", "provider", "web",
                    "MainMenuViewModelAssembler.java");
    /** The menu's behaviour, linked from mainMenu.jsp so the menu runs under script-src 'self' (#7452). */
    private static final Path MAIN_MENU_SCRIPT =
            Path.of("src", "main", "webapp", "share", "javascript", "mainMenu.js");
    private static final Path REPORT_INDEX_JSP =
            Path.of("src", "main", "webapp", "WEB-INF", "jsp", "report", "reportindex.jsp");
    private static final Path APPOINTMENT_PROVIDER_DAY_JSP =
            Path.of("src", "main", "webapp", "WEB-INF", "jsp", "provider", "appointmentprovideradminday.jsp");
    private static final Path TOPNAV_CSS =
            Path.of("src", "main", "webapp", "css", "topnav.css");
    private static final Path RECEPTIONIST_APPT_CSS =
            Path.of("src", "main", "webapp", "css", "receptionistapptstyle.css");
    /**
     * Verifies sortable mailbox-header URLs keep their existing query state and
     * append the schedule navigation flag after box/demographic parameters.
     */
    private static final String STATUS_SORT_LINK_PATTERN =
            "DisplayMessages?orderby=<%= \"status\".equals(orderby) ? \"!status\" : \"status\" %>"
                    + "<%=boxTypeQuerySuffix%><%=demographicQuerySuffix%><%=scheduleNavQuerySuffix%><%=inboxFilterSuffix%>";
    /**
     * Verifies message-detail links retain both the selected mailbox and the
     * focused schedule-shell flag when users drill into an individual message.
     */
    private static final String MESSAGE_LINK_PATTERN =
            "ViewMessage?messageID=<carlos:encode value='<%= dm.getMessageId() %>'"
                    + " context=\"uriComponent\"/>&boxType=<%=pageType%>&amp;orderby=<%=SafeEncode.forUriComponent(orderby)%>"
                    + "<%=scheduleNavQuerySuffix%><%=inboxFilterSuffix%>";

    @Test
    @DisplayName("should resolve schedule navigation without Carlosdoc provider special case")
    void shouldResolveScheduleNavigation_withoutCarlosdocProviderSpecialCase() throws IOException {
        String scheduleScript = Files.readString(SCHEDULE_PAGE_SCRIPT, StandardCharsets.UTF_8);
        String providerPreference = Files.readString(PROVIDER_PREFERENCE_ASSEMBLER, StandardCharsets.UTF_8);
        String normalizedScheduleScript = normalizeWhitespace(scheduleScript);
        String normalizedProviderPreference = normalizeWhitespace(providerPreference);

        assertThat(normalizedScheduleScript)
                .contains("String scheduleNavigationMode = UserProperty.SCHEDULE_NAVIGATION_MODE_POPUP;")
                .contains("UserProperty.SCHEDULE_NAVIGATION_MODE")
                .doesNotContain("CARLOSDOC_PROVIDER_NO");
        assertThat(normalizedProviderPreference)
                .contains("props.get(UserProperty.SCHEDULE_NAVIGATION_MODE), encOpenInTab);")
                .doesNotContain("CARLOSDOC_PROVIDER_NO");
    }

    /** What the script does is checked in a browser by scripts/preferences-saved.test.js. */
    @Test
    @DisplayName("should tell the saved schedule navigation mode under the name that schedules listen to")
    void shouldTellScheduleNavigationMode_underTheNameOfItsListeners() throws IOException {
        String name = "'carlos_schedule_navigation_mode'";

        assertThat(Files.readString(PREFERENCES_SAVED_SCRIPT, StandardCharsets.UTF_8)).contains(name);
        assertThat(Files.readString(SCHEDULE_PAGE_JS, StandardCharsets.UTF_8)).contains(name);
        assertThat(Files.readString(MAIN_MENU_SCRIPT, StandardCharsets.UTF_8)).contains(name);
    }

    @Test
    @DisplayName("should compose menu preference opener hook")
    void shouldComposePreferenceHook_whenMenuIncluded() throws IOException {
        String mainMenuScript = Files.readString(MAIN_MENU_SCRIPT, StandardCharsets.UTF_8);
        String normalizedMainMenu = normalizeWhitespace(mainMenuScript);

        assertThat(normalizedMainMenu)
                .contains("var existingApplyScheduleNavigationPreference ="
                        + " window.applyScheduleNavigationPreference;")
                .contains("window.applyScheduleNavigationPreference = function(mode) {"
                        + " applyScheduleMenuNavigationPreference(mode);"
                        + " if (typeof existingApplyScheduleNavigationPreference === 'function'"
                        + " && existingApplyScheduleNavigationPreference !=="
                        + " applyScheduleMenuNavigationPreference) {"
                        + " existingApplyScheduleNavigationPreference(mode); } };")
                .doesNotContain("if (typeof window.applyScheduleNavigationPreference !== 'function') {"
                        + " window.applyScheduleNavigationPreference = applyScheduleMenuNavigationPreference; }");
    }


    @Test
    @DisplayName("should keep schedule navigation styled and propagated on destination pages")
    void shouldPreserveScheduleNavigation_onDestinationPages() throws IOException {
        String documentReport = Files.readString(DOCUMENT_REPORT_JSP, StandardCharsets.UTF_8);
        String displayMessages = Files.readString(DISPLAY_MESSAGES_JSP, StandardCharsets.UTF_8);
        String viewMessage = Files.readString(VIEW_MESSAGE_JSP, StandardCharsets.UTF_8);
        String createMessage = Files.readString(CREATE_MESSAGE_JSP, StandardCharsets.UTF_8);
        String sentMessage = Files.readString(SENT_MESSAGE_JSP, StandardCharsets.UTF_8);
        String messengerScheduleNav = Files.readString(MESSENGER_SCHEDULE_NAV_JSPF, StandardCharsets.UTF_8);
        String normalizedMessengerScheduleNav = normalizeWhitespace(messengerScheduleNav);
        String normalizedSentMessage = normalizeWhitespace(sentMessage);
        String inboxhub = Files.readString(INBOXHUB_JSP, StandardCharsets.UTF_8);
        String ticklerMain = Files.readString(TICKLER_MAIN_JSP, StandardCharsets.UTF_8);
        String normalizedTicklerMain = normalizeWhitespace(ticklerMain);
        String mainMenu = Files.readString(MAIN_MENU_JSP, StandardCharsets.UTF_8);
        String mainMenuScript = Files.readString(MAIN_MENU_SCRIPT, StandardCharsets.UTF_8);
        String reportIndex = Files.readString(REPORT_INDEX_JSP, StandardCharsets.UTF_8);
        String appointmentProviderDay = Files.readString(APPOINTMENT_PROVIDER_DAY_JSP, StandardCharsets.UTF_8);
        String scheduleScript = Files.readString(SCHEDULE_PAGE_JS, StandardCharsets.UTF_8);
        String topnavCss = Files.readString(TOPNAV_CSS, StandardCharsets.UTF_8);
        String receptionistApptCss = Files.readString(RECEPTIONIST_APPT_CSS, StandardCharsets.UTF_8);

        assertThat(documentReport)
                .contains("<link rel=\"stylesheet\" href=\"<%=request.getContextPath()%>/css/topnav.css\">")
                .contains("<jsp:include page=\"/WEB-INF/jsp/provider/mainMenu.jsp\"/>");
        assertThat(topnavCss)
                .contains("table#firstTable .dashboardDropdown")
                .contains("table#firstTable .dropdown:hover .dashboardDropdown")
                .contains("ul#navlist > li:not(.dashboardDropdown)")
                .contains("ul#navlist > li:not(.dashboardDropdown) > a")
                .doesNotContain("ul#navlist li:not(.dashboardDropdown)")
                .doesNotContain("ul#navlist li a:not(.dashboardDropdown)")
                .contains("li.nav-active > a")
                .contains("li.nav-active:hover")
                .contains("li.nav-active > a:hover")
                .contains("li.nav-active > a:focus")
                .contains("li.nav-active > a.tabalert")
                .contains("li.nav-active > a span");
        assertThat(receptionistApptCss)
                .contains("li.nav-active > a")
                .contains("li.nav-active:hover")
                .contains("li.nav-active > a:hover")
                .contains("li.nav-active > a:focus")
                .contains("li.nav-active > a.tabalert")
                .contains("li.nav-active > a span");
        assertThat(displayMessages)
                .contains("<%@ include file=\"messengerScheduleNav.jspf\" %>")
                .contains("String boxTypeQuerySuffix = pageType > 0 ? \"&boxType=\" + pageType : \"\";")
                .contains("String demographicQuerySuffix = pageType == 3 && demographic_no != null")
                .contains("ViewCreateMessage<%=scheduleNavFirstQuerySuffix%>")
                .contains(STATUS_SORT_LINK_PATTERN)
                .contains(MESSAGE_LINK_PATTERN);
        assertThat(messengerScheduleNav)
                .contains("boolean showScheduleNav = \"1\".equals(request.getParameter(\"scheduleNav\"));")
                .contains("String scheduleNavQuerySuffix = showScheduleNav ? \"&scheduleNav=1\" : \"\";")
                .contains("String scheduleNavFirstQuerySuffix = showScheduleNav ? \"?scheduleNav=1\" : \"\";");
        assertThat(normalizedMessengerScheduleNav)
                .contains("boolean showMessengerExitButton = !showScheduleNav "
                        + "|| !UserProperty.SCHEDULE_NAVIGATION_MODE_FOCUSED.equals(messengerScheduleNavigationMode);")
                .doesNotContain("UserProperty.SCHEDULE_NAVIGATION_MODE_TAB.equals(messengerScheduleNavigationMode)");
        assertThat(viewMessage)
                .contains("<%@ include file=\"messengerScheduleNav.jspf\" %>")
                .contains("<jsp:include page=\"/WEB-INF/jsp/provider/mainMenu.jsp\"/>")
                .contains("DisplayMessages?boxType=0<%=scheduleNavQuerySuffix%><%=mailboxQuerySuffix%>")
                .contains("DisplayMessages?boxType=1<%=scheduleNavQuerySuffix%><%=mailboxQuerySuffix%>")
                // Compose names the message it is opened from first (issue #4673): the compose page
                // starts with its own copy of that message's saved items. Then the nav flag.
                .contains("ViewCreateMessage<%= viewedMessageId > 0 ? \"?forwardMessage=\" + viewedMessageId"
                        + " + scheduleNavQuerySuffix : scheduleNavFirstQuerySuffix %>");
        assertThat(createMessage)
                .contains("<%@ include file=\"messengerScheduleNav.jspf\" %>")
                .contains("<jsp:include page=\"/WEB-INF/jsp/provider/mainMenu.jsp\"/>")
                .contains("<input type=\"hidden\" name=\"scheduleNav\" value=\"1\">")
                // Clear names this compose window's key first (issue #4673), then the nav flag.
                .contains("ClearMessage?attachmentKey=<%= SafeEncode.forHtmlAttribute("
                        + "SafeEncode.forUriComponent(attachmentKey)) %><%=scheduleNavQuerySuffix%>")
                .contains("DisplayMessages<%=scheduleNavFirstQuerySuffix%>");
        assertThat(sentMessage)
                .contains("<%@ include file=\"messengerScheduleNav.jspf\" %>")
                .contains("ViewCreateMessage<%=scheduleNavFirstQuerySuffix%>")
                .contains("DisplayMessages<%=scheduleNavFirstQuerySuffix%>");
        assertThat(normalizedSentMessage)
                .contains("<% if (showScheduleNav) { %> <link rel=\"stylesheet\" href=\"<%=request.getContextPath()%>/css/topnav.css\"> <% } %>")
                .contains("<% if (showScheduleNav) { %> <jsp:include page=\"/WEB-INF/jsp/provider/mainMenu.jsp\"/> <% } %>");
        assertThat(inboxhub)
                .contains("<c:if test=\"${param.scheduleNav eq '1'}\">")
                .contains("<carlos:stylesheet href=\"/css/topnav.css\"/>")
                .contains("<jsp:include page=\"/WEB-INF/jsp/provider/mainMenu.jsp\"/>")
                .contains("<carlos:script src=\"/js/inboxhub/inboxhubBootstrap.js\"")
                .doesNotContain("const contextPath =");
        assertThat(Files.readString(INBOXHUB_BOOTSTRAP_JS, StandardCharsets.UTF_8))
                .contains("const inboxContextPath =")
                .doesNotContain("const contextPath =");
        assertThat(ticklerMain)
                .contains("boolean showScheduleNav = \"1\".equals(request.getParameter(\"scheduleNav\"));")
                .contains("action=\"<%= request.getContextPath() %>/tickler/ViewTicklerMain\"")
                .contains("<input type=\"hidden\" name=\"scheduleNav\" value=\"1\">");
        assertThat(normalizedTicklerMain)
                .contains("<% if (showScheduleNav) { %> <link rel=\"stylesheet\" href=\"<%=request.getContextPath()%>/css/topnav.css\"> <% } %>")
                .contains("<% if (showScheduleNav) { %> <jsp:include page=\"/WEB-INF/jsp/provider/mainMenu.jsp\"/> <% } %>");
        String mainMenuBody = Files.readString(MAIN_MENU_BODY_JSP, StandardCharsets.UTF_8);
        String mainMenuItems = Files.readString(MAIN_MENU_ITEMS_TAG, StandardCharsets.UTF_8);
        String mainMenuAssembler = Files.readString(MAIN_MENU_ASSEMBLER, StandardCharsets.UTF_8);
        assertThat(mainMenu)
                .contains("<jsp:include page=\"/provider/MainMenuFragment\"/>")
                .contains("/share/javascript/mainMenu.js?v=${carlos:forUriComponent(carlos:assetVersion())}\" integrity=\"sha384-")
                .doesNotContainPattern("(?i)\\son[a-z]+\\s*=")
                .doesNotContain("<script>");
        assertThat(mainMenuBody)
                .contains("<td id=\"firstMenu\">")
                .contains("<div class=\"icon-container\">")
                .contains("<td id=\"userSettings\">")
                .contains("<a id=\"logoutButton\"")
                .contains("mainMenu.scheduleTabActive")
                .doesNotContainPattern("(?i)\\son[a-z]+\\s*=")
                .doesNotContain("<script>");
        assertThat(mainMenuItems)
                .contains("menu.newLabCount > 0")
                .contains("menu.newTicklerCount > 0")
                .contains("menu.newMessageCount > 0")
                .contains("menu.inboxTabActive")
                .contains("menu.messengerTabActive")
                .contains("data-menu-url=\"${carlos:forHtmlAttribute(menu.inboxUrl)}\" data-menu-section")
                .contains("data-menu-url=\"${carlos:forHtmlAttribute(menu.unclaimedLabUrl)}\" data-menu-section")
                .doesNotContainPattern("(?i)\\son[a-z]+\\s*=")
                .doesNotContain("<script>")
                .doesNotContain("encounter.Index.clinicalResources");
        assertThat(mainMenuAssembler)
                .contains("NavPath.requestPathMatches")
                .doesNotContain("private boolean requestPathMatches")
                .doesNotContain("private boolean pathMatches")
                .contains("scheduleTabActive")
                .contains("messengerTabActive")
                .contains("NavPath.requestPathMatches(request, \"/provider/providercontrol\",")
                .contains("\"/provider/appointmentprovideradmin\", \"/provider/appointmentprovideradminday\",")
                .contains("\"/schedule/workspace\");")
                .contains("String inboxUrl = ctx + \"/web/inboxhub/Inboxhub?method=displayInboxForm\";")
                .contains("String inboxHref = scheduleNavActive ? inboxUrl + \"&scheduleNav=1\" : \"#\";")
                .contains("String unclaimedLabHref = scheduleNavActive ? unclaimedLabUrl + \"&scheduleNav=1\" : \"#\";")
                .doesNotContain("navRequestPath")
                .doesNotContain("resourceTabActive")
                .doesNotContain("encounter.Index.clinicalResources");
        assertThat(mainMenuScript)
                .contains("var contextPath = document.getElementById(\"contextPath\").value;")
                .contains("case 'inbox':")
                .contains("return window.popupInboxManager(url, size.height);")
                .contains("openScheduleMenuSection(url, function(u) { openMainMenuEntry(entry, u); }, event);")
                .contains("!window.popup.scheduleMenuFallback")
                .contains("fallbackMenuPopup.scheduleMenuFallback = true;")
                .contains("window.popup = fallbackMenuPopup;");
        assertThat(appointmentProviderDay)
                .contains("scheduleNavActiveClass = NavPath.requestPathMatches(request,")
                .contains("/provider/appointmentprovideradminday")
                .contains("<li class=\"<%= scheduleNavActiveClass %>\">")
                .contains("<td class=\"icon-container\">")
                .contains("<oscar:newLab providerNo=\"<%=loggedInInfo1.getLoggedInProviderNo()%>\">")
                .contains("</oscar:newLab>")
                .contains("<oscar:newTickler providerNo=\"<%=loggedInInfo1.getLoggedInProviderNo()%>\">")
                .contains("</oscar:newTickler>")
                .contains("<oscar:newMessage providerNo=\"<%=loggedInInfo1.getLoggedInProviderNo()%>\">")
                .contains("</oscar:newMessage>")
                .contains("id=\"helpLink\"")
                .contains("${carlos:forJavaScriptAttribute(scheduleResourceBaseUrl)}")
                .contains("HREF=\"<%= \"1\".equals(request.getParameter(\"scheduleNav\")) ? request.getContextPath() + \"/web/inboxhub/Inboxhub?method=displayInboxForm&scheduleNav=1\" : \"#\" %>\" id=\"inboxLink\"")
                .contains("HREF=\"<%= \"1\".equals(request.getParameter(\"scheduleNav\")) ? request.getContextPath() + \"/web/inboxhub/Inboxhub?method=displayInboxForm&unclaimed=1&scheduleNav=1\" : \"javascript:void(0)\" %>\"")
                .contains("const inboxUrl = contextPath + \"/web/inboxhub/Inboxhub?method=displayInboxForm\";")
                .contains("return openScheduleSection('\" + inboxUrl + \"', function(u){ popupInboxManager(u, 800); }, event);")
                .doesNotContain("openScheduleMenuSection")
                .doesNotContain("popupInboxManager('\" + contextPath + \"/web/inboxhub/Inboxhub?method=displayInboxForm', 800);return false;")
                .doesNotContain("encounter.Index.clinicalResources");
        assertThat(documentReport)
                .contains("<div class=\"container-fluid carlos-content-shell\" style=\"margin-bottom: 25px\">")
                .doesNotContain("<div class=\"container\" style=\"margin-bottom: 25px\">");
        assertThat(ticklerMain)
                .contains("<div class=\"container-fluid carlos-content-shell\">")
                .doesNotContain("<div class=\"container\">");
        assertThat(reportIndex)
                .contains("<div class=\"container-fluid carlos-content-shell\">")
                .doesNotContain("<div class=\"container\">");
        assertThat(topnavCss)
                .contains(".carlos-content-shell")
                .contains("padding-left: 0;")
                .contains("padding-right: 0;");
        assertThat(scheduleScript)
                .contains("var usesScheduleShell = scheduleNavigationMode === 'focused'"
                        + " || scheduleNavigationMode === 'tab';")
                .contains("var targetUrl = usesScheduleShell ? appendQueryParam(url, 'scheduleNav', '1')"
                        + " : url;")
                .contains("popupAction(targetUrl);");
    }

    @Test
    @DisplayName("should expose appointment hover details on schedule entries")
    void shouldExposeAppointmentHoverDetails_onScheduleEntries() throws IOException {
        String appointmentProviderDay = Files.readString(APPOINTMENT_PROVIDER_DAY_JSP, StandardCharsets.UTF_8);
        String scheduleScript = Files.readString(SCHEDULE_PAGE_JS, StandardCharsets.UTF_8);

        assertThat(appointmentProviderDay)
                .contains("appointmentTooltipSummaryBuilder.append(SafeEncode.forHtmlAttribute(timeRange))")
                .contains(".append(SafeEncode.forHtmlAttribute(reasonCodeName));")
                .contains("appendTooltipLine(appointmentTooltipFullBuilder, \"<i class='fa-regular fa-circle-question' aria-hidden='true'></i>\", reasonCodeName);")
                .contains("appendTooltipLine(appointmentTooltipFullBuilder, \"<i class='fa-regular fa-note-sticky' aria-hidden='true'></i>\", notes);")
                .contains("appendTooltipLine(appointmentTooltipFullBuilder, \"<i class='fa-solid fa-triangle-exclamation' aria-hidden='true'></i>\", tickler_note);")
                .contains("appendTooltipLine(appointmentTooltipFullBuilder, \"<i class='fa-solid fa-circle-exclamation me-2' aria-hidden='true'></i>\", demographicAlert);")
                .contains("appendTooltipLine(appointmentTooltipFullBuilder, \"<i class='fa-regular fa-comment' aria-hidden='true'></i>\", demographicNotes);")
                .contains("appointmentTooltipFullBuilder.append(\"<i class='fa-regular fa-bell' aria-hidden='true'></i> \")")
                .contains("class=\"appt<%= isCancelled ? \" Cancelled\" : \"\" %><%= showTooltip ?"
                        + " \" appt-reason-tooltip appt-tooltip-provider-\" + curProvider_no[nProvider] : \"\" %>\"")
                .contains("data-title-full=\\\"\" + SafeEncode.forHtmlAttribute(appointmentTooltipFull) + \"\\\"\"")
                .contains("data-title-short=\\\"\" + SafeEncode.forHtmlAttribute(appointmentTooltipSummary) + \"\\\"\"");
        assertThat(scheduleScript)
                .contains("updateTooltipsForProvider(providerNo, showReason);")
                .contains("const titleAttr = showReason ? el.dataset.titleFull : el.dataset.titleShort;");
    }

    /**
     * Collapses JSP whitespace sequences to single spaces so assertions focus
     * on defaulting behavior instead of indentation or line wrapping.
     */
    private static String normalizeWhitespace(String content) {
        return content.replaceAll("\\s+", " ").trim();
    }

    /**
     * The eDoc add-document and add-link forms leave the current request on every outcome — a
     * forward on a validation failure, a redirect on success — so the schedule-shell flag has to
     * be posted with them. Without the hidden inputs below, adding a document dropped the provider
     * back onto the document list with the navigation header tabs gone (the header is rendered
     * only while {@code scheduleNav=1} is on the request).
     */
    @Test
    @DisplayName("should carry the schedule navigation flag through the eDoc add forms")
    void shouldCarryScheduleNav_throughEdocAddForms() throws IOException {
        String addDocument = Files.readString(ADD_DOCUMENT_JSP, StandardCharsets.UTF_8);

        assertThat(addDocument)
                .contains("boolean showScheduleNav = ScheduleNav.isActive(request);")
                .contains("String scheduleNavQuerySuffix = showScheduleNav ? \"&\" + ScheduleNav.PARAM"
                        + " + \"=\" + ScheduleNav.ENABLED : \"\";");

        // One hidden input per form: the upload form and the Add Link form.
        assertThat(countOccurrences(addDocument, "<input type=\"hidden\" name=\"scheduleNav\" value=\"1\">"))
                .as("both eDoc add forms must post scheduleNav")
                .isEqualTo(2);

        // Both Cancel buttons navigate away, so they need the flag on the query string instead.
        assertThat(countOccurrences(addDocument,
                "/documentManager/ViewDocumentReport?function=<carlos:encode value='<%= module %>'"))
                .isEqualTo(2);
        assertThat(countOccurrences(addDocument, "<%=scheduleNavQuerySuffix%>'\">"))
                .as("both Cancel buttons must keep the schedule shell")
                .isEqualTo(2);
    }

    @Test
    @DisplayName("should expose provider colour link in Display preferences gated on _pref write")
    void shouldExposeProviderColourLink_gatedOnPrefWritePrivilege() throws IOException {
        String providerPreference = Files.readString(PROVIDER_PREFERENCE_JSP, StandardCharsets.UTF_8);
        String normalized = normalizeWhitespace(providerPreference);

        String assembler = normalizeWhitespace(Files.readString(PROVIDER_PREFERENCE_ASSEMBLER, StandardCharsets.UTF_8));
        assertThat(assembler)
                .contains("boolean canEditProviderColour = rights.hasPrivilege(user, \"_pref\", \"w\", null);");

        int displayIdx = providerPreference.indexOf("id=\"secDisplay\"");
        int nextSectionIdx = providerPreference.indexOf("id=\"secEchart\"", displayIdx);
        int colourGateIdx = providerPreference.indexOf("<c:if test=\"${page.access.canEditProviderColour}\">");
        int colourGateCloseIdx = providerPreference.indexOf("</c:if>", colourGateIdx);
        int colourLinkIdx = providerPreference.indexOf("href=\"${pageContext.request.contextPath}/setProviderColour\"");
        assertThat(displayIdx).isGreaterThan(0);
        assertThat(nextSectionIdx).isGreaterThan(displayIdx);
        assertThat(colourGateIdx).isGreaterThan(displayIdx);
        assertThat(colourLinkIdx).isGreaterThan(colourGateIdx);
        assertThat(colourGateCloseIdx).isGreaterThan(colourLinkIdx).isLessThan(nextSectionIdx);
        assertThat(providerPreference.substring(colourGateIdx, colourGateCloseIdx))
                .contains("target=\"_blank\" rel=\"noopener noreferrer\"")
                .contains("<i class=\"fas fa-palette\" aria-hidden=\"true\"></i> <fmt:message key=\"provider.setColour.title\"/>");

        String colourPicker = Files.readString(
                PROVIDER_PREFERENCE_JSP.resolveSibling("providerColourPicker.jsp"), StandardCharsets.UTF_8);
        assertThat(colourPicker).doesNotContain("validate()");
    }

    @Test
    @DisplayName("the legacy sheet strictly parses view and authorizes week or zoom before selecting a date and a saved provider")
    void shouldResolveLegacyProvider_beforeAdjustingWeekAndApplyingSavedView() throws IOException {
        String day = normalizeWhitespace(Files.readString(APPOINTMENT_PROVIDER_DAY_JSP, StandardCharsets.UTF_8));

        assertThat(day).containsSubsequence(
                "int view = \"1\".equals(request.getParameter(\"view\")) ? 1 : 0;",
                "boolean isLegacyRequested = ScheduleViewRoute.legacyRequested(request);",
                "if (isWeekView || view != 0)",
                "authorizedTarget = resolver.resolveLegacyZoom(loggedInInfo1, mygroupno, selectedSite, bMultisites,"
                        + " isMobileOptimized, request.getParameter(\"curProvider\"), isWeekView ? provNum : null)",
                "if (isWeekView || authorizedTarget == null) { view = 0;",
                "if (authorizedTarget == null) { isWeekView = false;",
                "ScheduleResourceResolver.ScheduleResource legacyZoom = isLegacyRequested ? authorizedTarget : null;",
                "cal.add(Calendar.DATE,",
                "boolean isSingleProviderSaved = mygroupno != null && providerBean.get(mygroupno) != null;",
                "if (legacyZoom != null && !isWeekView) { numProvider = 1;",
                "curProvider_no = new String[]{legacyZoom.providerNo()};",
                "curProviderName = new String[]{legacyZoom.name()};",
                "else if (isSingleProviderSaved)",
                "curProvider_no = new String[]{authorizedTarget.providerNo()};",
                "curProviderName = new String[]{authorizedTarget.name()};",
                "if (isWeekView && authorizedTarget != null && (isLegacyRequested || !isSingleProviderSaved)"
                        + " && !Arrays.asList(curProvider_no).contains(authorizedTarget.providerNo()))",
                "curProvider_no[numProvider] = authorizedTarget.providerNo();",
                "curProviderName[numProvider] = authorizedTarget.name();",
                "numProvider++;");
    }

    @Test
    @DisplayName("a single-provider week keeps its name length and details even with five or more providers in the picker")
    void shouldKeepSingleProviderFormatting_whenWeekPickerListsALargeGroup() throws IOException {
        String day = normalizeWhitespace(Files.readString(APPOINTMENT_PROVIDER_DAY_JSP, StandardCharsets.UTF_8));

        assertThat(day).containsSubsequence(
                "len = lenLimitedS = lenLimitedL = NameLength;",
                "if (!isWeekView && NameLength <= 0) {",
                "int visibleProviderCount = showAll ? numProvider : numAvailProvider;",
                "if (visibleProviderCount >= 5) { lenLimitedL = 2;",
                "int navView = view;",
                "String viewString =",
                "if (isWeekView) { view = 1;",
                "len = bFirstTimeRs&&!bFirstFirstR?lenLimitedS:lenLimitedL;");
    }

    @Test
    @DisplayName("a zoomed Quick Search opens the slot provider's schedule and booking popup together")
    void shouldZoomToSlotProvider_whenQuickSearchFindsAnotherProvidersSlot() throws IOException {
        String day = normalizeWhitespace(Files.readString(APPOINTMENT_PROVIDER_DAY_JSP, StandardCharsets.UTF_8));

        assertThat(day).containsSubsequence(
                "sessionStorage.setItem('carlosPendingAppt'",
                "providerNo: slot.providerNo,",
                "var navUrl =",
                "encodeURIComponent(scheduleView)",
                "encodeURIComponent(slot.providerNo)",
                "if (scheduleView === '1') {",
                "navUrl += '&curProvider=' + encodeURIComponent(slot.providerNo) + '&scheduleView=legacy';",
                "window.location.href = navUrl;",
                "buildApptUrl(ctx2, pending.demographicNo, pending.providerNo,");
    }

    @Test
    @DisplayName("legacy zoom and week navigation keep the explicit route, safe URI encoding, review(), and Alt+C")
    void shouldPreserveResolvedLegacyView_whenChangingDatesOrUpdatingStatus() throws IOException {
        String day = normalizeWhitespace(Files.readString(APPOINTMENT_PROVIDER_DAY_JSP, StandardCharsets.UTF_8));
        assertThat(day).containsSubsequence(
                "function legacyViewSuffix()",
                "function goWeekView(s)",
                "+ legacyViewSuffix();",
                "function goZoomView(s, n)",
                "+ legacyViewSuffix();",
                "function review(key)",
                "var targetUrl = new URL(self.location.href);",
                "targetUrl.searchParams.set(\"viewall\", key);",
                "int navView = view;",
                "SafeEncode.forUriComponent(resolvedCurProvider).replace(\"~\", \"%7E\")",
                "SafeEncode.forUriComponent(resolvedCurProviderName).replace(\"~\", \"%7E\")",
                "String viewString = view == 0 ? \"&view=0\" : \"&view=1\" + curProviderString + curProviderNameString;",
                "if (legacyZoom != null) {",
                "viewString += \"&scheduleView=legacy\";",
                "id=\"scheduleView\" value=\"<carlos:encode value='<%= String.valueOf(navView) %>' context=\"htmlAttribute\"/>\"",
                "(day-7):(day-1)%><%=viewString%>",
                "String calendarView = legacyZoom == null ? \"&view=0\" : viewString;",
                "URLEncoder.encode(calendarView + \"&displaymode=day&dboperation=searchappointmentday&viewall=\" + encodedCalendarViewAll",
                "(day+7):(day+1)%><%=viewString%>",
                "<%=viewString.substring(1)%>",
                "case <fmt:message key=\"global.calendarShortcut\"/> : popupOscarRx(425, 430, '<carlos:encode value='<%= calendarUrl %>' context=\"javaScript\"/>');");

        String script = Files.readString(SCHEDULE_PAGE_JS, StandardCharsets.UTF_8);
        assertThat(script).containsSubsequence(
                "decodeURIComponent(val.replace(/\\+/g, ' '))",
                "qsParm['scheduleView'] === 'legacy' && (qsParm['view'] === '1' || qsParm['weekView'] === 'true')",
                "destination += '&scheduleView=legacy';",
                "decodeURIComponent(kv.slice(1).join('=').replace(/\\+/g, ' '))");
    }

    private static int countOccurrences(String haystack, String needle) {
        int count = 0;
        int index = haystack.indexOf(needle);
        while (index >= 0) {
            count++;
            index = haystack.indexOf(needle, index + needle.length());
        }
        return count;
    }

    /** OTNhub opens for one patient only, so a menu that knows no patient cannot link to it. */
    @Test
    @DisplayName("should offer eConsult only where a patient is known")
    void shouldLinkToEconsult_onlyWithAPatient() throws IOException {
        Pattern withoutPatient = Pattern.compile("/econsult(?!/resume\\b|\\?demographicNo=|[\\w-])");
        List<Path> pages;
        try (Stream<Path> files = Files.walk(Path.of("src", "main", "webapp"))) {
            pages = files.filter(file -> file.toString().matches(".*\\.(jspf?|js|html?)")).toList();
        }
        List<Path> linkingWithoutPatient = new ArrayList<>();
        for (Path page : pages) {
            String text = Files.readString(page, StandardCharsets.UTF_8).replaceAll("(?s)<%--.*?--%>", "");
            if (withoutPatient.matcher(text).find()) {
                linkingWithoutPatient.add(page);
            }
        }
        // The page on the way to eConsult and its script add the patient number of the open launch in code
        // (EConsultLaunchPageJspIntegrationTest, scripts/econsult-resume.test.js).
        assertThat(linkingWithoutPatient).containsExactlyInAnyOrder(
                Path.of("src", "main", "webapp", "WEB-INF", "jsp", "launch", "econsultResume.jsp"),
                Path.of("src", "main", "webapp", "share", "javascript", "econsult-resume.js"));
    }
}

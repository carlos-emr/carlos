<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 3
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    This software was written for the
    Department of Family Medicine
    McMaster University
    Hamilton
    Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>

<%@ page import="java.nio.charset.StandardCharsets" %>
<%@ page import="java.util.GregorianCalendar" %>
<%@ page import="java.util.Calendar" %>
<%@page import="io.github.carlos_emr.carlos.managers.DashboardManager" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Dashboard" %>
<%@ page import="java.util.Properties" %>
<%@ page import="io.github.carlos_emr.CarlosProperties" %>
<%@ page import="org.apache.commons.lang3.StringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="java.util.List" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.managers.AppManager" %>
<%@ page import="java.net.URLEncoder" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.UserProperty" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Provider" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ page import="io.github.carlos_emr.carlos.utility.HelpHtmlSanitizer" %>
<%@ page import="io.github.carlos_emr.carlos.utility.NavPath" %>
<%@ page import="io.github.carlos_emr.carlos.schedule.workspace.ScheduleViewRoute" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>

<%
    GregorianCalendar cal = new GregorianCalendar();
    int curYear = cal.get(Calendar.YEAR);
    int curMonth = (cal.get(Calendar.MONTH) + 1);
    int curDay = cal.get(Calendar.DAY_OF_MONTH);

    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    UserPropertyDAO userPropertyDao = SpringUtils.getBean(UserPropertyDAO.class);
    AppManager appManager = SpringUtils.getBean(AppManager.class);
    String roleName$ = session.getAttribute("userrole") + "," + session.getAttribute("user");
    boolean isMobileOptimized = session.getAttribute("mobileOptimized") != null;
    Properties oscarVariables = CarlosProperties.getInstance();
    String prov = (oscarVariables.getProperty("billregion", "")).trim().toUpperCase();
    String resourcebaseurl = oscarVariables.getProperty("resource_base_url");
    UserProperty savedHelpUrl = userPropertyDao.getProp("resource_baseurl");
    if (savedHelpUrl != null && savedHelpUrl.getValue() != null && !savedHelpUrl.getValue().isBlank()) {
        resourcebaseurl = savedHelpUrl.getValue();
    }
    pageContext.setAttribute("clinicHelpUrl", resourcebaseurl);
    String curUser_no = (String) session.getAttribute("user");

    String resourcehelpHtml = "";
    UserProperty rbuHtml = userPropertyDao.getProp("resource_helpHtml");
    if (rbuHtml != null) {
        resourcehelpHtml = HelpHtmlSanitizer.sanitize(rbuHtml.getValue());
    }

    Provider loggedInProvider = loggedInInfo != null ? loggedInInfo.getLoggedInProvider() : null;
    String userfirstname = loggedInProvider != null ? loggedInProvider.getFirstName() : "";
    String userlastname = loggedInProvider != null ? loggedInProvider.getLastName() : "";
    String encodedUserName = URLEncoder.encode(StringUtils.trim(userfirstname + " " + userlastname), StandardCharsets.UTF_8);
    boolean scheduleNavActive = "1".equals(request.getParameter("scheduleNav"));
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
    boolean econsultTabActive = NavPath.requestPathMatches(request, "/econsult");

    // Build menu destinations once so same-tab navigation and popup fallbacks cannot drift apart.
    String messengerUrl = request.getContextPath() + "/messenger/DisplayMessages?providerNo=" + curUser_no + "&userName=" + encodedUserName;
    String consultationUrl = request.getContextPath() + "/encounter/IncomingConsultation?providerNo=" + curUser_no + "&userName=" + encodedUserName;
    String documentReportUrl = request.getContextPath() + "/documentManager/ViewDocumentReport?function=providers&functionid=" + SafeEncode.forUriComponent(curUser_no);
    String reportIndexUrl = request.getContextPath() + "/report/ViewReportindex";
    String ticklerUrl = request.getContextPath() + "/tickler/ViewTicklerMain";
    String administrationUrl = request.getContextPath() + "/administration";
    String searchUrl = request.getContextPath() + "/demographic/ViewSearch";
    String econsultUrl = request.getContextPath() + "/econsult";
    String inboxUrl = request.getContextPath() + "/web/inboxhub/Inboxhub?method=displayInboxForm";
    String unclaimedLabUrl = inboxUrl + "&unclaimed=1";
    String referralsUrl = request.getContextPath() + "/admin/ManageBillingReferral";
    String workflowUrl = request.getContextPath() + "/oscarWorkflow/WorkFlowList";
    String programsUrl = request.getContextPath() + "/programs/ProgramWaitlist";
    String dashboardUrl = request.getContextPath() + "/web/dashboard/display/DashboardDisplay?method=getDashboard&dashboardId=";
    String sharedDashboardUrl = request.getContextPath() + "/web/dashboard/display/sharedOutcomesDashboard";
    String scratchUrl = request.getContextPath() + "/Scratch";
    String preferencesUrl = request.getContextPath() + "/provider/ViewProviderPreference?provider_no=" + SafeEncode.forUriComponent(curUser_no);
    // Read by share/javascript/mainMenu.js from its script tag (issue #7452). The Schedule
    // Workspace marks itself as the schedule root (a request attribute it sets before the include).
    pageContext.setAttribute("mainMenuScheduleNav", scheduleNavActive);
    pageContext.setAttribute("mainMenuScheduleRoot", Boolean.TRUE.equals(request.getAttribute("mainMenuScheduleRoot")));
%>
<%--
    Content-Security-Policy (issue #7452): this menu carries no inline script, no inline event
    handler and no javascript: address, so it also runs under "script-src 'self';
    script-src-attr 'none'" (the Schedule Workspace). Each entry says what it does with data-menu-*
    attributes, and share/javascript/mainMenu.js (linked at the end, pinned by
    scripts/chart-script-integrity.js) binds them with addEventListener. Keep it that way:
    scripts/main-menu-csp.test.js fails the build on an inline handler, a javascript: address or
    an inline script here.
--%>

<input type="hidden" value="${pageContext.servletContext.contextPath}" id="contextPath" />
<table id="firstTable" class="noprint" role="presentation" data-carlos-main-menu>
    <tr>
        <td id="firstMenu">
            <div class="icon-container">
                <img alt="CARLOS EMR" src="<%=request.getContextPath()%>/images/oscar_logo_small.png" width="19">
            </div>
            <ul id="navlist">
                <% if (request.getParameter("viewall") != null && request.getParameter("viewall").equals("1")) { %>
                <li class="<%= scheduleTabActive ? "nav-active" : "" %>">
                    <a href="#" data-menu-action="review" data-review-key="0"
                       title="<fmt:message key="provider.appointmentProviderAdminDay.viewProvAval"/>">
                        <fmt:message key="provider.appointmentProviderAdminDay.schedView"/>
                    </a>
                </li>
                <% } else { %>
                <li class="<%= scheduleTabActive ? "nav-active" : "" %>">
                    <a href='<%= request.getContextPath() %>/provider/providercontrol?year=<%=curYear%>&month=<%=curMonth%>&day=<%=curDay%>&view=0&displaymode=day&dboperation=searchappointmentday&viewall=1'>
                        <fmt:message key="provider.appointmentProviderAdminDay.schedView"/>
                    </a>
                </li>

                <% } %>
                <%-- The legacy schedule was opened from the Schedule Workspace (issue #7452): the way back. --%>
                <% if (scheduleTabActive && session.getAttribute(ScheduleViewRoute.LEGACY_CHOICE) != null) { %>
                <li id="scheduleWorkspaceNav">
                    <a href="<%=SafeEncode.forHtmlAttribute(ScheduleViewRoute.workspaceUrl(request.getContextPath(), request, null))%>"><fmt:message key="schedule.workspace.openWorkspace"/></a>
                </li>
                <% } %>

                <%
                    if (isMobileOptimized) {
                %>
                <!-- Add a menu button for mobile version, which opens menu contents when clicked on -->
                <li id="menu"><a class="leftButton top" data-menu-action="toggle" data-menu-target="navlistcontents">
                    <fmt:message key="global.menu"/></a>
                    <ul id="navlistcontents" style="display:none;">
                        <% } %>

                        <security:oscarSec roleName="<%=roleName$%>" objectName="_search" rights="r">
                            <li id="search" class="<%= searchTabActive ? "nav-active" : "" %>">
                                
                                
                                    <a HREF="#" data-menu-url="<%=SafeEncode.forHtmlAttribute(searchUrl)%>" data-menu-popup="page2"
                                       TITLE='<fmt:message key="global.searchPatientRecords"/>'><fmt:message key="provider.appointmentProviderAdminDay.search"/></a>
                                
                            </li>
                        </security:oscarSec>

                        
                            <oscar:oscarPropertiesCheck property="NOT_FOR_CAISI" value="no" defaultVal="true">
                                <security:oscarSec roleName="<%=roleName$%>" objectName="_appointment.doctorLink"
                                                   rights="r">
                                    <li class="<%= inboxTabActive ? "nav-active" : "" %>">
                                        <a HREF="<%= scheduleNavActive ? request.getContextPath() + "/web/inboxhub/Inboxhub?method=displayInboxForm&scheduleNav=1" : "#" %>" id="inboxLink"
                                           data-menu-url="<%=SafeEncode.forHtmlAttribute(inboxUrl)%>" data-menu-section
                                           data-menu-popup="inbox" data-menu-size="800"
                                           TITLE='<fmt:message key="provider.appointmentProviderAdminDay.viewLabReports"/>'>
                                            <span id="oscar_new_lab">
                                                <oscar:newLab providerNo="<%=curUser_no%>"><fmt:message key="global.lab"/></oscar:newLab>
                                            </span>
                                        </a>
                                        <oscar:newUnclaimedLab>
                                            <a id="unclaimedLabLink" class="tabalert" HREF="<%= scheduleNavActive ? request.getContextPath() + "/web/inboxhub/Inboxhub?method=displayInboxForm&unclaimed=1&scheduleNav=1" : "#" %>"
                                               data-menu-url="<%=SafeEncode.forHtmlAttribute(unclaimedLabUrl)%>" data-menu-section
                                               data-menu-popup="inbox" data-menu-size="800"
                                               title='<fmt:message key="provider.appointmentProviderAdminDay.viewLabReports"/>'>U</a>
                                        </oscar:newUnclaimedLab>
                                    </li>
                                </security:oscarSec>
                            </oscar:oscarPropertiesCheck>
                        

                        <security:oscarSec roleName="<%=roleName$%>" objectName="_tickler" rights="r">
                            <li class="<%= ticklerTabActive ? "nav-active" : "" %>">
                                <a HREF="#"
                                   data-menu-url="<%=SafeEncode.forHtmlAttribute(ticklerUrl)%>" data-menu-section
                                   data-menu-popup="page2" data-menu-window="ticklerPage"
                                   TITLE='<fmt:message key="global.tickler"/>'>
                                    <span id="oscar_new_tickler">
                                        <oscar:newTickler providerNo="<%=curUser_no%>"><fmt:message key="global.btntickler"/></oscar:newTickler>
                                    </span></a>
                            </li>
                        </security:oscarSec>

                        
                            <security:oscarSec roleName="<%=roleName$%>" objectName="_msg" rights="r">
                                <li class="<%= messengerTabActive ? "nav-active" : "" %>">
                                    <a HREF="#"
                                       data-menu-url="<%=SafeEncode.forHtmlAttribute(messengerUrl)%>" data-menu-section
                                       data-menu-popup="rx" data-menu-size="600x1024"
                                       title="<fmt:message key="global.messenger"/>">
                                        <span id="oscar_new_msg">
                                            <oscar:newMessage providerNo="<%=curUser_no%>"><fmt:message key="global.msg"/></oscar:newMessage>
                                        </span></a>
                                </li>
                            </security:oscarSec>
                        
                        
                            <security:oscarSec roleName="<%=roleName$%>" objectName="_con" rights="r">
                                <li id="con" class="<%= consultationTabActive ? "nav-active" : "" %>">
                                    <a HREF="#"
                                       data-menu-url="<%=SafeEncode.forHtmlAttribute(consultationUrl)%>" data-menu-section
                                       data-menu-popup="rx" data-menu-size="625x1024"
                                       title="<fmt:message key="provider.appointmentProviderAdminDay.viewConReq"/>">
                                        <span id="oscar_aged_consults"><fmt:message key="global.con"/></span></a>
                                </li>
                            </security:oscarSec>
                        
                        <%
                            boolean hide_eConsult = CarlosProperties.getInstance().isPropertyActive("hide_eConsult_link");
                            if ("on".equalsIgnoreCase(prov) && !hide_eConsult) {
                        %>
                        <li id="econ" class="<%= econsultTabActive ? "nav-active" : "" %>">
                            <a href="#" data-menu-url="<%=SafeEncode.forHtmlAttribute(econsultUrl)%>"
                               data-menu-popup="rx" data-menu-size="625x1024"
                               title="eConsult">
                                <span><fmt:message key="provider.mainMenu.eConsult"/></span></a>
                        </li>
                        <% } %>

                        
                            <security:oscarSec roleName="<%=roleName$%>" objectName="_edoc" rights="r">
                                <li class="<%= documentTabActive ? "nav-active" : "" %>">
                                    <a HREF="#"
                                       data-menu-url="<%=SafeEncode.forHtmlAttribute(documentReportUrl)%>" data-menu-section
                                       data-menu-popup="popup" data-menu-size="700x1024" data-menu-window="edocView"
                                       TITLE='<fmt:message key="provider.appointmentProviderAdminDay.viewEdoc"/>'><fmt:message key="global.edoc"/></a>
                                </li>
                            </security:oscarSec>
                        

                        
                            <security:oscarSec roleName="<%=roleName$%>" objectName="_report" rights="r">
                                <li class="<%= reportTabActive ? "nav-active" : "" %>">
                                    <a HREF="#"
                                       data-menu-url="<%=SafeEncode.forHtmlAttribute(reportIndexUrl)%>" data-menu-section
                                       data-menu-popup="page2" data-menu-window="reportPage"
                                       TITLE='<fmt:message key="global.genReport"/>'><fmt:message key="global.report"/></a>
                                </li>
                            </security:oscarSec>
                        

                        <oscar:oscarPropertiesCheck property="referral_menu" value="yes">
                            <security:oscarSec roleName="<%=roleName$%>" objectName="_admin,_admin.misc" rights="r">
                                <li id="ref">
                                    <a href="#" data-menu-url="<%=SafeEncode.forHtmlAttribute(referralsUrl)%>"
                                       data-menu-popup="page" data-menu-size="550x800"><fmt:message key="global.manageReferrals"/></a>
                                </li>
                            </security:oscarSec>
                        </oscar:oscarPropertiesCheck>

                        <oscar:oscarPropertiesCheck property="WORKFLOW" value="yes">
                            <fmt:message key="global.workflow" var="workflowWindowName"/>
                            <li><a href="#" data-menu-url="<%=SafeEncode.forHtmlAttribute(workflowUrl)%>"
                                   data-menu-popup="popup" data-menu-size="700x1024"
                                   data-menu-window="${carlos:forHtmlAttribute(workflowWindowName)}"><fmt:message key="global.btnworkflow"/>
                            </a></li>
                        </oscar:oscarPropertiesCheck>

                        
                        <security:oscarSec roleName="${sessionScope.userrole},${sessionScope.user}" objectName="_program" rights="r">
                            <%
                                long programPendingCount = 0L;
                                try {
                                    io.github.carlos_emr.carlos.programs.service.ProgramReferralManager progRefMgr =
                                            SpringUtils.getBean(io.github.carlos_emr.carlos.programs.service.ProgramReferralManager.class);
                                    if (progRefMgr != null) {
                                        programPendingCount = progRefMgr.countPendingWaitlistForProvider(loggedInInfo);
                                    }
                                } catch (RuntimeException ignored) {
                                    programPendingCount = 0L;
                                }
                                pageContext.setAttribute("programPendingCount", programPendingCount);
                            %>
                            <li id="programsNav">
                                <a href="#" title="Programs &amp; Waitlist"
                                   data-menu-url="<%=SafeEncode.forHtmlAttribute(programsUrl)%>"
                                   data-menu-popup="popup" data-menu-size="750x1150" data-menu-window="programsWaitlist">Programs<c:if test="${programPendingCount > 0}"> <span style="background:#dc3545;color:#fff;border-radius:10px;padding:0 5px;font-size:11px;">${programPendingCount}</span></c:if></a>
                            </li>
                        </security:oscarSec>

                            <%-- One oscarSec tag per object: see administration-menu-gate.jspf (issues #4238, #4623). --%>
                            <%@ include file="/WEB-INF/jspf/administration-menu-gate.jspf" %>
                            <c:if test="${canOpenAdministration}">

                                <li id="admin2" class="<%= adminTabActive ? "nav-active" : "" %>">
                                    <a href="#" id="admin-panel" TITLE='<fmt:message key="admin.admin.page.title"/>'
                                       data-menu-url="<%=SafeEncode.forHtmlAttribute(administrationUrl)%>" data-menu-section
                                       data-menu-popup="window" data-menu-window="admin"><fmt:message key="provider.mainMenu.administration"/></a>
                                </li>

                            </c:if>
                        

                        <security:oscarSec roleName="<%=roleName$%>" objectName="_dashboardDisplay" rights="r">
                            <%
                                DashboardManager dashboardManager = SpringUtils.getBean(DashboardManager.class);
                                List<Dashboard> dashboards = dashboardManager.getActiveDashboards(loggedInInfo);
                                pageContext.setAttribute("dashboards", dashboards);
                            %>

                            <li id="dashboardList">
                                <div class="dropdown">
                                    <a href="#" class="dashboardBtn"><fmt:message key="provider.mainMenu.dashboard"/></a>
                                    <div class="dashboardDropdown">
                                        <ul>
                                            <c:forEach items="${ dashboards }" var="dashboard">
                                                <li>
                                                    <a href="#"
                                                       data-menu-url="<%=SafeEncode.forHtmlAttribute(dashboardUrl)%>${carlos:forHtmlAttribute(dashboard.id)}"
                                                       data-menu-popup="window" data-menu-window="dashboard">
                                                        ${carlos:forHtml(dashboard.name)}
                                                    </a>
                                                </li>
                                            </c:forEach>
                                            <security:oscarSec roleName="<%=roleName$%>"
                                                               objectName="_dashboardCommonLink" rights="r">
                                                <li>
                                                    <a href="#"
                                                       data-menu-url="<%=SafeEncode.forHtmlAttribute(sharedDashboardUrl)%>"
                                                       data-menu-popup="window" data-menu-window="shared_dashboard">
                                                        <fmt:message key="provider.mainMenu.commonDashboard"/>
                                                    </a>
                                                </li>
                                            </security:oscarSec>
                                        </ul>
                                    </div>

                                </div>
                            </li>

                        </security:oscarSec>
                        <li id="helpLink">
                            <%if (resourcehelpHtml == null || resourcehelpHtml.isEmpty()) { %>
                            <a href="#" data-menu-action="help-url"
                               data-help-url="${carlos:forHtmlAttribute(clinicHelpUrl)}"><fmt:message key="global.help"/></a>
                            <%} else {%>
                            <div id="help-link">
                                <a href="#" data-menu-action="help-show"><fmt:message key="global.help"/></a>

                                <div id="helpHtml">
                                    <div class="help-title"><fmt:message key="provider.mainMenu.helpTitle"/></div>

                                    <div class="help-body">
                                        <%-- Sanitized via HelpHtmlSanitizer.sanitize (Jsoup allowlist) above --%>
                                        <%=resourcehelpHtml%>
                                    </div>
                                    <a href="#" class="help-close" data-menu-action="help-hide">(X)</a>
                                </div>

                            </div>
                            <%}%>
                        </li>

                        <% if (isMobileOptimized) { %>
                    </ul>
                </li> <!-- end menu list for mobile-->
                <% } %>

            </ul>  <!--- old TABLE -->

        </td>

        <td id="userSettings">
            <ul id="userSettingsMenu">
                <li>
                    <a title="<fmt:message key='ScratchPad.title'/>" href="#"
                       data-menu-url="<%=SafeEncode.forHtmlAttribute(scratchUrl)%>"
                       data-menu-popup="popup" data-menu-size="700x1024" data-menu-window="scratch"><span
                            class="fa-solid fa-rectangle-list"></span></a>
                </li>
                <li>
                    <security:oscarSec roleName="<%=roleName$%>" objectName="_pref" rights="r">
                    <a href="#"
                       data-menu-url="<%=SafeEncode.forHtmlAttribute(preferencesUrl)%>"
                       data-menu-popup="page" data-menu-size="800x1000"
                       title='<fmt:message key="provider.appointmentProviderAdminDay.msgSettings"/>'>

                        </security:oscarSec>
                        <span class="fa-solid fa-user"></span>

                        <span>
                                <carlos:encode value='<%= userfirstname + " " + userlastname %>' context="html"/>
                            </span>
                        <security:oscarSec roleName="<%=roleName$%>" objectName="_pref" rights="r">
                    </a>
                    </security:oscarSec>
                </li>
            </ul>
            <div>
                <a id="logoutButton" title="<fmt:message key="global.btnLogout"/>" href="<%= request.getContextPath() %>/logoutPage">
                    <span class="fa-solid fa-power-off"></span>
                </a>
            </div>
        </td>

    </tr>
</table>

<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/javascript/mainMenu.js" integrity="sha384-V3kdPdxzYMSpa99QDTkOjVX7VGnkOT1dwEDxFDxo4rn5LzSCrbdEfWm9rXd3EOWO"
        nonce="${carlos:forHtmlAttribute(requestScope.cspNonce)}"
        data-schedule-nav="${mainMenuScheduleNav}"
        data-schedule-root="${mainMenuScheduleRoot}"></script>

<%--
    SPDX-License-Identifier: GPL-3.0-or-later

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/provider/mainMenu.jsp.
--%>
<%@ tag body-content="empty" pageEncoding="UTF-8" %>
<%@ attribute name="menu" required="true" type="io.github.carlos_emr.carlos.provider.web.MainMenuViewModel" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib tagdir="/WEB-INF/tags/provider" prefix="ptag" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.searchPatientRecords" var="searchTitle"/>
<fmt:message key="provider.appointmentProviderAdminDay.viewLabReports" var="labTitle"/>
<fmt:message key="global.tickler" var="ticklerTitle"/>
<fmt:message key="global.messenger" var="messengerTitle"/>
<fmt:message key="provider.appointmentProviderAdminDay.viewConReq" var="consultTitle"/>
<fmt:message key="provider.appointmentProviderAdminDay.viewEdoc" var="edocTitle"/>
<fmt:message key="global.genReport" var="reportTitle"/>
<fmt:message key="global.workflow" var="workflowWindowName"/>
<fmt:message key="admin.admin.page.title" var="adminTitle"/>

<c:if test="${menu.canSearch}">
    <li id="search" class="${menu.searchTabActive ? 'nav-active' : ''}">
        <a href="#" data-menu-url="${carlos:forHtmlAttribute(menu.searchUrl)}" data-menu-popup="page2"
           title="${carlos:forHtmlAttribute(searchTitle)}"><fmt:message key="provider.appointmentProviderAdminDay.search"/></a>
    </li>
</c:if>

<c:if test="${menu.canOpenInbox}">
    <li class="${menu.inboxTabActive ? 'nav-active' : ''}">
        <a href="${carlos:forHtmlAttribute(menu.inboxHref)}" id="inboxLink"
           data-menu-url="${carlos:forHtmlAttribute(menu.inboxUrl)}" data-menu-section
           data-menu-popup="inbox" data-menu-size="800"
           title="${carlos:forHtmlAttribute(labTitle)}">
            <span id="oscar_new_lab">
                <c:choose>
                    <c:when test="${menu.newLabCount > 0}"><span class="tabalert">  <fmt:message key="global.lab"/><sup><carlos:encode value="${menu.newLabCount}"/></sup></span></c:when>
                    <c:otherwise><span>  <fmt:message key="global.lab"/></span></c:otherwise>
                </c:choose>
            </span>
        </a>
        <c:if test="${menu.hasUnclaimedLab}">
            <a id="unclaimedLabLink" class="tabalert" href="${carlos:forHtmlAttribute(menu.unclaimedLabHref)}"
               data-menu-url="${carlos:forHtmlAttribute(menu.unclaimedLabUrl)}" data-menu-section
               data-menu-popup="inbox" data-menu-size="800"
               title="${carlos:forHtmlAttribute(labTitle)}">U</a>
        </c:if>
    </li>
</c:if>

<c:if test="${menu.canOpenTickler}">
    <li class="${menu.ticklerTabActive ? 'nav-active' : ''}">
        <a href="#"
           data-menu-url="${carlos:forHtmlAttribute(menu.ticklerUrl)}" data-menu-section
           data-menu-popup="page2" data-menu-window="ticklerPage"
           title="${carlos:forHtmlAttribute(ticklerTitle)}">
            <span id="oscar_new_tickler">
                <c:choose>
                    <c:when test="${menu.newTicklerCount > 0}"><span class="tabalert">  <fmt:message key="global.btntickler"/><sup><carlos:encode value="${menu.newTicklerCount}"/></sup></span></c:when>
                    <c:otherwise><span>  <fmt:message key="global.btntickler"/></span></c:otherwise>
                </c:choose>
            </span></a>
    </li>
</c:if>

<c:if test="${menu.canOpenMessenger}">
    <li class="${menu.messengerTabActive ? 'nav-active' : ''}">
        <a href="#"
           data-menu-url="${carlos:forHtmlAttribute(menu.messengerUrl)}" data-menu-section
           data-menu-popup="rx" data-menu-size="600x1024"
           title="${carlos:forHtmlAttribute(messengerTitle)}">
            <span id="oscar_new_msg">
                <c:choose>
                    <c:when test="${menu.newMessageCount > 0}"><span class="tabalert"><fmt:message key="global.msg"/><sup><span id="demographicMessageCount" title="New Demographic Messages"><carlos:encode value="${menu.newDemographicMessageCount}"/></span>/<span id="totalMessageCount" title="Total New Messages"><carlos:encode value="${menu.newMessageCount}"/></span></sup></span>  </c:when>
                    <c:otherwise><span><fmt:message key="global.msg"/></span>  </c:otherwise>
                </c:choose>
            </span></a>
    </li>
</c:if>

<c:if test="${menu.canOpenConsultations}">
    <li id="con" class="${menu.consultationTabActive ? 'nav-active' : ''}">
        <a href="#"
           data-menu-url="${carlos:forHtmlAttribute(menu.consultationUrl)}" data-menu-section
           data-menu-popup="rx" data-menu-size="625x1024"
           title="${carlos:forHtmlAttribute(consultTitle)}">
            <span id="oscar_aged_consults"><fmt:message key="global.con"/></span></a>
    </li>
</c:if>

<c:if test="${menu.canOpenDocuments}">
    <li class="${menu.documentTabActive ? 'nav-active' : ''}">
        <a href="#"
           data-menu-url="${carlos:forHtmlAttribute(menu.documentReportUrl)}" data-menu-section
           data-menu-popup="popup" data-menu-size="700x1024" data-menu-window="edocView"
           title="${carlos:forHtmlAttribute(edocTitle)}"><fmt:message key="global.edoc"/></a>
    </li>
</c:if>

<c:if test="${menu.canOpenReports}">
    <li class="${menu.reportTabActive ? 'nav-active' : ''}">
        <a href="#"
           data-menu-url="${carlos:forHtmlAttribute(menu.reportIndexUrl)}" data-menu-section
           data-menu-popup="page2" data-menu-window="reportPage"
           title="${carlos:forHtmlAttribute(reportTitle)}"><fmt:message key="global.report"/></a>
    </li>
</c:if>

<c:if test="${menu.canManageReferrals}">
    <li id="ref">
        <a href="#" data-menu-url="${carlos:forHtmlAttribute(menu.referralsUrl)}"
           data-menu-popup="page" data-menu-size="550x800"><fmt:message key="global.manageReferrals"/></a>
    </li>
</c:if>

<c:if test="${menu.showWorkflow}">
    <li><a href="#" data-menu-url="${carlos:forHtmlAttribute(menu.workflowUrl)}"
           data-menu-popup="popup" data-menu-size="700x1024"
           data-menu-window="${carlos:forHtmlAttribute(workflowWindowName)}"><fmt:message key="global.btnworkflow"/>
    </a></li>
</c:if>

<c:if test="${menu.canOpenPrograms}">
    <li id="programsNav">
        <a href="#" title="Programs &amp; Waitlist"
           data-menu-url="${carlos:forHtmlAttribute(menu.programsUrl)}"
           data-menu-popup="popup" data-menu-size="750x1150" data-menu-window="programsWaitlist">Programs<c:if test="${menu.programPendingCount > 0}"> <span style="background:#dc3545;color:#fff;border-radius:10px;padding:0 5px;font-size:11px;"><carlos:encode value="${menu.programPendingCount}"/></span></c:if></a>
    </li>
</c:if>

<c:if test="${menu.canOpenAdministration}">
    <li id="admin2" class="${menu.adminTabActive ? 'nav-active' : ''}">
        <a href="#" id="admin-panel" title="${carlos:forHtmlAttribute(adminTitle)}"
           data-menu-url="${carlos:forHtmlAttribute(menu.administrationUrl)}" data-menu-section
           data-menu-popup="window" data-menu-window="admin"><fmt:message key="provider.mainMenu.administration"/></a>
    </li>
</c:if>

<c:if test="${menu.canOpenDashboards}">
    <li id="dashboardList">
        <div class="dropdown">
            <a href="#" class="dashboardBtn"><fmt:message key="provider.mainMenu.dashboard"/></a>
            <div class="dashboardDropdown">
                <ul>
                    <c:forEach items="${menu.dashboards}" var="dashboard">
                        <li>
                            <a href="#"
                               data-menu-url="${carlos:forHtmlAttribute(dashboard.url)}"
                               data-menu-popup="window" data-menu-window="dashboard">
                                <carlos:encode value="${dashboard.name}"/>
                            </a>
                        </li>
                    </c:forEach>
                    <c:if test="${menu.canOpenSharedDashboard}">
                        <li>
                            <a href="#"
                               data-menu-url="${carlos:forHtmlAttribute(menu.sharedDashboardUrl)}"
                               data-menu-popup="window" data-menu-window="shared_dashboard">
                                <fmt:message key="provider.mainMenu.commonDashboard"/>
                            </a>
                        </li>
                    </c:if>
                </ul>
            </div>
        </div>
    </li>
</c:if>

<li id="helpLink">
    <c:choose>
        <c:when test="${empty menu.helpNodes}">
            <a href="#" data-menu-action="help-url"
               data-help-url="${carlos:forHtmlAttribute(menu.clinicHelpUrl)}"><fmt:message key="global.help"/></a>
        </c:when>
        <c:otherwise>
            <div id="help-link">
                <a href="#" data-menu-action="help-show"><fmt:message key="global.help"/></a>
                <div id="helpHtml">
                    <div class="help-title"><fmt:message key="provider.mainMenu.helpTitle"/></div>
                    <div class="help-body">
                        <c:forEach var="node" items="${menu.helpNodes}"><ptag:helpNode node="${node}"/></c:forEach>
                    </div>
                    <a href="#" class="help-close" data-menu-action="help-hide">(X)</a>
                </div>
            </div>
        </c:otherwise>
    </c:choose>
</li>

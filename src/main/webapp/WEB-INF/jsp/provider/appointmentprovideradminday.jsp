<%--
    SPDX-License-Identifier: GPL-3.0-or-later

    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <title><fmt:message key="provider.appointmentProviderAdminDay.title"/> &mdash; <carlos:encode value="${page.titleUser}"/></title>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css" type="text/css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css" type="text/css"/>
    <c:choose>
        <c:when test="${page.mobileOptimized}">
            <meta name="viewport" content="initial-scale=1.0, maximum-scale=1.0, minimum-scale=1.0, user-scalable=no, width=device-width"/>
            <carlos:stylesheet href="/mobile/receptionistapptstyle.css" type="text/css"/>
        </c:when>
        <c:otherwise>
            <carlos:stylesheet href="/css/receptionistapptstyle.css" type="text/css"/>
        </c:otherwise>
    </c:choose>
    <carlos:stylesheet href="/css/schedule-quick-links.css" type="text/css"/>
    <carlos:stylesheet href="/css/topnav.css" type="text/css"/>
    <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css" type="text/css" media="all"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
    <carlos:script src="/share/javascript/carlos-ajax.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/provider/schedulePage.js" defer="defer"/>
    <carlos:script src="/js/provider/appointmentDay.js" defer="defer"/>
    <style>
        .ds-btn {
            background-color: #f4ead7;
            border: 1px solid #0097cf;
        }
        .quick-nav {
            display: inline-block;
            vertical-align: middle;
        }
        .quick-btn {
            padding: 2px 6px;
            margin: 0 1px;
            font-size: 11px;
            background-color: #f0f0f0;
            border: 1px solid #ccc;
            border-radius: 3px;
            cursor: pointer;
        }
        .quick-btn:hover {
            background-color: #e0e0e0;
            border-color: #999;
        }
        .multiplier-input {
            width: 32px;
            padding: 2px 4px;
            font-size: 11px;
            text-align: center;
            border: 1px solid #ccc;
            border-radius: 3px;
            background-color: #f8f8f8;
            -moz-appearance: textfield;
        }
        .multiplier-input::-webkit-outer-spin-button,
        .multiplier-input::-webkit-inner-spin-button {
            -webkit-appearance: none;
            margin: 0;
        }
        .multiplier-input:focus {
            border-color: #0066cc;
            outline: none;
        }
        #toggleCancelledBtn {
            display: inline-block;
            vertical-align: middle;
            cursor: pointer;
            color: #333;
        }
        #toggleCancelledBtn:hover {
            color: #0066cc;
        }
        #toggleCancelledIcon.cancelled-hidden {
            opacity: 0.5;
        }
        .hideCancelled {
            display: none !important;
        }
        .timeline-indicator {
            height: 2px;
        }
        .timeline-indicator td {
            padding: 0 !important;
            border: none !important;
        }
        .timeline-marker {
            border: none;
            border-top: 2px dotted tomato;
            margin: 0;
            padding: 0;
            opacity: 1;
        }
        .clickable-date {
            color: inherit;
            text-decoration: none;
            cursor: pointer;
        }
        .clickable-date:hover {
            color: #0066cc;
            text-decoration: underline;
        }
        .clickable-date .dateAppointment {
            border-bottom: 1px dashed #999;
        }
        .clickable-date:hover .dateAppointment {
            border-bottom-color: #0066cc;
        }
        .tooltip .tooltip-inner {
            text-align: left !important;
        }
        .tooltip-inner {
            max-width: 350px !important;
        }
        .tooltip .tooltip-inner br {
            line-height: 1.2;
        }
        .clinic-msg-row {
            display: flex;
            align-items: center;
            justify-content: space-between;
            gap: 12px;
            padding: 6px 12px;
            margin-bottom: 4px;
            background: #fff3cd;
            border: 1px solid #ffecb5;
            border-radius: 4px;
            color: #664d03;
            font-size: 13px;
        }
        .clinic-msg-dismiss-btn {
            background: transparent;
            border: none;
            color: #664d03;
            font-weight: bold;
            cursor: pointer;
            font-size: 16px;
            line-height: 1;
        }
        .appt-restricted {
            background-color: #ffffff;
            white-space: nowrap;
        }
        .appt-cell {
            white-space: nowrap;
        }
    </style>
</head>
<body>
<div id="scheduleDayRoot"
     data-start="provider.appointmentDay"
     data-schedule-config="${carlos:forJsonAttribute(page.schedulePageConfig)}"
     data-settings="${carlos:forJsonAttribute(page.settings)}">
    <input type="hidden" value="${carlos:forHtmlAttribute(page.hideReason)}" id="hideReason"/>
    <input type="hidden" value="${carlos:forHtmlAttribute(page.contextPath)}" id="contextPath"/>
    <input type="hidden" id="scheduleLoggedInProviderNo" value="${carlos:forHtmlAttribute(page.loggedInProviderNo)}"/>
    <input type="hidden" id="scheduleCurrentDate" value="${carlos:forHtmlAttribute(page.currentDateIso)}"/>
    <input type="hidden" id="scheduleVisibleProviderNos" value="${carlos:forHtmlAttribute(page.visibleProviderNos)}"/>
    <input type="hidden" id="scheduleViewAll" value="${carlos:forHtmlAttribute(page.viewAllParam)}"/>
    <input type="hidden" id="scheduleView" value="${carlos:forHtmlAttribute(page.navView)}"/>

    <fmt:message var="ticklerTitle" key="global.tickler"/>
    <fmt:message var="workflowTitle" key="global.workflow"/>
    <fmt:message var="labTitle" key="global.lab"/>

    <div id="fixedHeaderWrapper">
        <table id="firstTable" class="noprint" role="presentation">
            <tr>
                <td class="icon-container">
                    <img alt="CARLOS EMR" src="${carlos:forHtmlAttribute(page.logoUrl)}" width="19"/>
                </td>
                <td id="firstMenu">
                    <ul id="navlist">
                        <c:choose>
                            <c:when test="${page.viewAllIsOne}">
                                <li class="${page.scheduleNavActive ? 'nav-active' : ''}">
                                    <a href="#" data-on-click="schedule.review" data-viewall="0"
                                       title="<fmt:message key='provider.appointmentProviderAdminDay.viewProvAval'/>">
                                        <fmt:message key="provider.appointmentProviderAdminDay.schedView"/>
                                    </a>
                                </li>
                            </c:when>
                            <c:otherwise>
                                <li class="${page.scheduleNavActive ? 'nav-active' : ''}">
                                    <a href="${carlos:forHtmlAttribute(page.scheduleViewAllUrl)}">
                                        <fmt:message key="provider.appointmentProviderAdminDay.schedView"/>
                                    </a>
                                </li>
                            </c:otherwise>
                        </c:choose>

                        <c:if test="${page.mobileOptimized}">
                            <li id="menu">
                                <a href="#" class="leftButton top" data-on-click="schedule.toggleMobileMenu"><fmt:message key="global.menu"/></a>
                                <ul id="navlistcontents" style="display:none;">
                        </c:if>

                        <c:if test="${page.canSearch}">
                            <li id="search">
                                <a href="#" data-on-click="schedule.popupPage2" data-url="${carlos:forHtmlAttribute(page.contextPath)}/demographic/ViewSearch"
                                   title="<fmt:message key='global.searchPatientRecords'/>"><fmt:message key="provider.appointmentProviderAdminDay.search"/></a>
                            </li>
                        </c:if>

                        <c:if test="${page.canOpenInbox}">
                            <li>
                                <a href="${carlos:forHtmlAttribute(page.inboxHref)}" id="inboxLink"
                                   data-on-click="schedule.openSection" data-opener="popupInboxManager"
                                   data-height="800" data-url="${carlos:forHtmlAttribute(page.inboxUrl)}">
                                    <span id="oscar_new_lab" title="<fmt:message key='provider.appointmentProviderAdminDay.viewLabReports'/>">
                                        <fmt:message key="global.lab"/><c:if test="${page.newLabCount > 0}"><span class="tabalert"><sup><carlos:encode value="${page.newLabCount}"/></sup></span></c:if>
                                    </span>
                                </a>
                                <c:if test="${page.hasUnclaimedLab}">
                                    <a id="unclaimedLabLink" class="tabalert"
                                       href="${carlos:forHtmlAttribute(page.unclaimedLabHref)}"
                                       data-on-click="schedule.openSection" data-opener="popupInboxManager"
                                       data-height="800" data-url="${carlos:forHtmlAttribute(page.unclaimedLabUrl)}"
                                       title="<fmt:message key='inbox.inboxmanager.msgUnmatched'/>">U</a>
                                </c:if>
                            </li>
                        </c:if>

                        <c:if test="${page.canOpenTickler}">
                            <li>
                                <a href="#" data-on-click="schedule.openSection" data-opener="popupPage2"
                                   data-url="${carlos:forHtmlAttribute(page.ticklerUrl)}"
                                   data-window-name="${carlos:forHtmlAttribute(ticklerTitle)}"
                                   title="${carlos:forHtmlAttribute(ticklerTitle)}">
                                    <span id="oscar_new_tickler">
                                        <fmt:message key="global.btntickler"/><c:if test="${page.newTicklerCount > 0}"><span class="tabalert"><sup><carlos:encode value="${page.newTicklerCount}"/></sup></span></c:if>
                                    </span>
                                </a>
                            </li>
                        </c:if>

                        <c:if test="${page.canOpenMessenger}">
                            <li>
                                <a href="#" data-on-click="schedule.openSection" data-opener="popupOscarRx"
                                   data-height="600" data-width="1024"
                                   data-url="${carlos:forHtmlAttribute(page.messengerUrl)}"
                                   title="<fmt:message key='global.messenger'/>">
                                    <span id="oscar_new_msg">
                                        <fmt:message key="global.msg"/><c:if test="${page.newMessageCount > 0}"><span class="tabalert"><sup><carlos:encode value="${page.newMessageCount}"/></sup></span></c:if>
                                    </span>
                                </a>
                            </li>
                        </c:if>

                        <c:if test="${page.canOpenConsultations}">
                            <li id="con">
                                <a href="#" data-on-click="schedule.openSection" data-opener="popupOscarRx"
                                   data-height="625" data-width="1024"
                                   data-url="${carlos:forHtmlAttribute(page.consultationUrl)}"
                                   title="<fmt:message key='provider.appointmentProviderAdminDay.viewConReq'/>">
                                    <span id="oscar_aged_consults"><fmt:message key="global.con"/><c:if test="${page.agedConsultCount > 0}"><span class="tabalert"><sup><carlos:encode value="${page.agedConsultCount}"/></sup></span></c:if></span>
                                </a>
                            </li>
                        </c:if>

                        <c:if test="${page.canOpenDocuments}">
                            <li>
                                <a href="#" data-on-click="schedule.openSection" data-opener="popup"
                                   data-height="800" data-width="1200" data-window-name="edocView"
                                   data-url="${carlos:forHtmlAttribute(page.documentReportUrl)}"
                                   title="<fmt:message key='provider.appointmentProviderAdminDay.viewEdoc'/>"><fmt:message key="global.edoc"/></a>
                            </li>
                        </c:if>

                        <c:if test="${page.canOpenReports}">
                            <li>
                                <a href="#" data-on-click="schedule.openSection" data-opener="popupPage2"
                                   data-window-name="reportPage"
                                   data-url="${carlos:forHtmlAttribute(page.reportIndexUrl)}"
                                   title="<fmt:message key='global.genReport'/>"><fmt:message key="global.report"/></a>
                            </li>
                        </c:if>

                        <c:if test="${page.canManageReferrals}">
                            <li id="ref">
                                <a href="#" data-on-click="schedule.popupPage" data-height="550" data-width="800"
                                   data-url="${carlos:forHtmlAttribute(page.referralsUrl)}"><fmt:message key="global.manageReferrals"/></a>
                            </li>
                        </c:if>

                        <c:if test="${page.showWorkflow}">
                            <li>
                                <a href="#" data-on-click="schedule.popup" data-height="800" data-width="1200"
                                   data-window-name="${carlos:forHtmlAttribute(workflowTitle)}"
                                   data-url="${carlos:forHtmlAttribute(page.workflowUrl)}"><fmt:message key="global.btnworkflow"/></a>
                            </li>
                        </c:if>

                        <c:if test="${page.canOpenPrograms}">
                            <li id="programsNav">
                                <a href="#" title="Programs &amp; Waitlist"
                                   data-on-click="schedule.popup" data-height="750" data-width="1150"
                                   data-window-name="programsWaitlist"
                                   data-url="${carlos:forHtmlAttribute(page.programsUrl)}">Programs<c:if test="${page.programPendingCount > 0}"> <span style="background:#dc3545;color:#fff;border-radius:10px;padding:0 5px;font-size:11px;"><carlos:encode value="${page.programPendingCount}"/></span></c:if></a>
                            </li>
                        </c:if>

                        <c:if test="${page.canOpenAdministration}">
                            <li id="admin2">
                                <a href="#" id="admin-panel"
                                   title="<fmt:message key='admin.admin.page.title'/>"
                                   data-on-click="schedule.openSection" data-opener="newWindow"
                                   data-window-name="admin"
                                   data-url="${carlos:forHtmlAttribute(page.administrationUrl)}"><fmt:message key="provider.mainMenu.administration"/></a>
                            </li>
                        </c:if>

                        <c:if test="${page.canOpenDashboards}">
                            <li id="dashboardList">
                                <div class="dropdown">
                                    <a href="#" class="dashboardBtn" data-on-click="schedule.noop"><fmt:message key="provider.mainMenu.dashboard"/></a>
                                    <div class="dashboardDropdown">
                                        <ul>
                                            <c:forEach items="${page.dashboards}" var="dashboard">
                                                <li>
                                                    <a href="#" data-on-click="schedule.newWindow" data-window-name="dashboard"
                                                       data-url="${carlos:forHtmlAttribute(dashboard.url)}"><carlos:encode value="${dashboard.name}"/></a>
                                                </li>
                                            </c:forEach>
                                            <c:if test="${page.canOpenSharedDashboard}">
                                                <li>
                                                    <a href="#" data-on-click="schedule.newWindow" data-window-name="shared_dashboard"
                                                       data-url="${carlos:forHtmlAttribute(page.sharedDashboardUrl)}"><fmt:message key="provider.mainMenu.commonDashboard"/></a>
                                                </li>
                                            </c:if>
                                        </ul>
                                    </div>
                                </div>
                            </li>
                        </c:if>

                        <li id="helpLink">
                            <a href="#" data-on-click="schedule.popupPage" data-height="600" data-width="750"
                               data-url="${carlos:forHtmlAttribute(page.resourceBaseUrl)}"><fmt:message key="global.help"/></a>
                        </li>

                        <c:if test="${page.mobileOptimized}">
                                </ul>
                            </li>
                        </c:if>
                    </ul>
                </td>

                <td id="userSettings">
                    <ul id="userSettingsMenu" style="display:flex;gap:5px;">
                        <li>
                            <a title="<fmt:message key='ScratchPad.title'/>" href="#"
                               data-on-click="schedule.popup" data-height="800" data-width="1200"
                               data-window-name="scratch" data-url="${carlos:forHtmlAttribute(page.scratchUrl)}">
                                <span>
                                    <svg xmlns="http://www.w3.org/2000/svg" width="16" height="16" fill="currentColor" class="bi bi-card-list" viewBox="0 0 16 16" aria-hidden="true">
                                        <path d="M14.5 3a.5.5 0 0 1 .5.5v9a.5.5 0 0 1-.5.5h-13a.5.5 0 0 1-.5-.5v-9a.5.5 0 0 1 .5-.5zm-13-1A1.5 1.5 0 0 0 0 3.5v9A1.5 1.5 0 0 0 1.5 14h13a1.5 1.5 0 0 0 1.5-1.5v-9A1.5 1.5 0 0 0 14.5 2z"></path>
                                        <path d="M5 8a.5.5 0 0 1 .5-.5h7a.5.5 0 0 1 0 1h-7A.5.5 0 0 1 5 8m0-2.5a.5.5 0 0 1 .5-.5h7a.5.5 0 0 1 0 1h-7a.5.5 0 0 1-.5-.5m0 5a.5.5 0 0 1 .5-.5h7a.5.5 0 0 1 0 1h-7a.5.5 0 0 1-.5-.5m-1-5a.5.5 0 1 1-1 0 .5.5 0 0 1 1 0M4 8a.5.5 0 1 1-1 0 .5.5 0 0 1 1 0m0 2.5a.5.5 0 1 1-1 0 .5.5 0 0 1 1 0"></path>
                                    </svg>
                                </span>
                            </a>
                        </li>
                        <li>
                            <a href="#" style="display:flex;align-items:flex-end;"
                               data-on-click="schedule.popupPage" data-height="800" data-width="1000"
                               data-url="${carlos:forHtmlAttribute(page.preferencesUrl)}"
                               title="<fmt:message key='provider.appointmentProviderAdminDay.msgSettings'/>">
                                <span>
                                    <svg xmlns="http://www.w3.org/2000/svg" width="16" height="16" fill="currentColor" class="bi bi-person-fill" viewBox="0 0 16 16" aria-hidden="true">
                                        <path d="M3 14s-1 0-1-1 1-4 6-4 6 3 6 4-1 1-1 1zm5-6a3 3 0 1 0 0-6 3 3 0 0 0 0 6"></path>
                                    </svg>
                                </span>
                                <div><carlos:encode value="${page.userDisplayName}"/></div>
                            </a>
                        </li>
                    </ul>
                    <div>
                        <a id="logoutButton" title="<fmt:message key='global.btnLogout'/>" href="${carlos:forHtmlAttribute(page.logoutUrl)}">
                            <span class="fa-solid fa-power-off"></span>
                        </a>
                    </div>
                </td>
            </tr>
        </table>

        <table id="scheduleNavigation" role="presentation">
            <tr id="ivoryBar">
                <td id="dateAndCalendar">
                    <span id="quickSearchWrapper" class="quick-search-wrapper noprint">
                        <span class="quick-search-input-wrapper">
                            <input type="text" id="quickSearch" name="quickSearch"
                                   placeholder="<fmt:message key='provider.appointmentProviderAdminDay.quickSearch.placeholder'/>"
                                   autocomplete="off"
                                   aria-label="<fmt:message key='provider.appointmentProviderAdminDay.quickSearch.ariaLabel'/>"
                                   aria-autocomplete="list" aria-expanded="false" aria-controls="quickSearchDropdown"
                                   role="combobox">
                            <button type="button" id="quickSearchClear" class="quick-search-clear"
                                    aria-label="<fmt:message key='provider.appointmentProviderAdminDay.quickSearch.clearTitle'/>"
                                    title="<fmt:message key='provider.appointmentProviderAdminDay.quickSearch.clearTitle'/>"
                                    style="display:none;">
                                <i class="fa-solid fa-xmark"></i>
                            </button>
                        </span>
                        <div id="quickSearchDropdown" class="quick-search-dropdown" role="listbox" aria-live="polite" aria-hidden="true" style="display:none;"></div>
                        <form id="quickSearchCsrfForm" method="post"
                              action="${carlos:forHtmlAttribute(page.quickSearchAction)}"
                              style="display:none;"></form>
                    </span>

                    <a class="redArrow" href="${carlos:forHtmlAttribute(page.prevNavUrl)}">
                        <span class="fa-solid fa-backward-step" title="<fmt:message key='provider.appointmentProviderAdminDay.viewPrevDay'/>"></span>
                    </a>
                    <strong><a href="#" class="clickable-date"
                               data-on-click="schedule.popupPage" data-height="425" data-width="430"
                               data-url="${carlos:forHtmlAttribute(page.calendarUrl)}"
                               title="<fmt:message key='provider.appointmentProviderAdminDay.clickToOpenCalendar'/>">
                        <span class="dateAppointment"><c:choose><c:when test="${page.weekView}"><fmt:message key="provider.appointmentProviderAdminDay.week"/> <carlos:encode value="${page.weekNumber}"/></c:when><c:otherwise><carlos:encode value="${page.formattedDate}"/></c:otherwise></c:choose></span>
                    </a></strong>
                    <a class="redArrow" href="${carlos:forHtmlAttribute(page.nextNavUrl)}">
                        <span class="fa-solid fa-forward-step" title="<fmt:message key='provider.appointmentProviderAdminDay.viewNextDay'/>"></span>
                    </a>

                    <fmt:message key="provider.appointmentProviderAdminDay.weekLetter" var="weekLetter"/>
                    <fmt:message key="appointment.addappointment.msgM" var="msgM"/>
                    <fmt:message key="provider.appointmentProviderAdminDay.monthBack" var="monthBackTitle"/>
                    <fmt:message key="provider.appointmentProviderAdminDay.weekBack" var="weekBackTitle"/>
                    <fmt:message key="provider.appointmentProviderAdminDay.multiplier" var="multiplierTitle"/>
                    <fmt:message key="provider.appointmentProviderAdminDay.weekForward" var="weekForwardTitle"/>
                    <fmt:message key="provider.appointmentProviderAdminDay.monthForward" var="monthForwardTitle"/>
                    <fmt:message key="provider.appointmentProviderAdminDay.weeks" var="weeksLabel"/>
                    <fmt:message key="provider.appointmentProviderAdminDay.months" var="monthsLabel"/>
                    <fmt:message key="provider.appointmentProviderAdminDay.findProvider" var="findProviderTitle"/>
                    <fmt:message key="provider.appointmentProviderAdminDay.enterLastname" var="enterLastnameLabel"/>
                    <fmt:message var="hideCancelledTitle" key="provider.appointmentProviderAdminDay.hideCancelled"/>
                    <fmt:message var="showCancelledTitle" key="provider.appointmentProviderAdminDay.showCancelled"/>

                    <span class="quick-nav noprint" style="margin-left:10px;">
                        <input type="button" value="${carlos:forHtmlAttribute(msgM)}-" class="quick-btn" data-on-click="schedule.quickJump" data-direction="monthBackward" data-use-multiplier="true" title="${carlos:forHtmlAttribute(monthBackTitle)}"/>
                        <input type="button" value="${carlos:forHtmlAttribute(weekLetter)}-" class="quick-btn" data-on-click="schedule.quickJump" data-direction="weekBackward" data-use-multiplier="true" title="${carlos:forHtmlAttribute(weekBackTitle)}"/>
                        <input type="number" id="dateMultiplier" value="1" min="1" max="99" class="multiplier-input" title="${carlos:forHtmlAttribute(multiplierTitle)}" aria-label="${carlos:forHtmlAttribute(multiplierTitle)}"/>
                        <input type="button" value="${carlos:forHtmlAttribute(weekLetter)}+" class="quick-btn" data-on-click="schedule.quickJump" data-direction="weekForward" data-use-multiplier="true" title="${carlos:forHtmlAttribute(weekForwardTitle)}"/>
                        <input type="button" value="${carlos:forHtmlAttribute(msgM)}+" class="quick-btn" data-on-click="schedule.quickJump" data-direction="monthForward" data-use-multiplier="true" title="${carlos:forHtmlAttribute(monthForwardTitle)}"/>
                        |
                        <input type="button" value="2${carlos:forHtmlAttribute(weekLetter)}" class="quick-btn" data-on-click="schedule.quickJump" data-direction="weekForward" data-factor="2" title="2 ${carlos:forHtmlAttribute(weeksLabel)}"/>
                        <input type="button" value="4${carlos:forHtmlAttribute(weekLetter)}" class="quick-btn" data-on-click="schedule.quickJump" data-direction="weekForward" data-factor="4" title="4 ${carlos:forHtmlAttribute(weeksLabel)}"/>
                        <input type="button" value="3${carlos:forHtmlAttribute(msgM)}" class="quick-btn" data-on-click="schedule.quickJump" data-direction="monthForward" data-factor="3" title="3 ${carlos:forHtmlAttribute(monthsLabel)}"/>
                        <input type="button" value="6${carlos:forHtmlAttribute(msgM)}" class="quick-btn" data-on-click="schedule.quickJump" data-direction="monthForward" data-factor="6" title="6 ${carlos:forHtmlAttribute(monthsLabel)}"/>
                    </span>

                    <a id="toggleCancelledBtn" href="#" data-on-click="schedule.toggleCancelled" class="noprint" style="margin-left:10px;"
                       title="${carlos:forHtmlAttribute(hideCancelledTitle)}"
                       data-title-hide="${carlos:forHtmlAttribute(hideCancelledTitle)}"
                       data-title-show="${carlos:forHtmlAttribute(showCancelledTitle)}">
                        <span id="toggleCancelledIcon">
                            <svg xmlns="http://www.w3.org/2000/svg" width="16" height="16" fill="currentColor" class="bi bi-eye" viewBox="0 0 16 16" aria-hidden="true">
                                <path d="M16 8s-3-5.5-8-5.5S0 8 0 8s3 5.5 8 5.5S16 8 16 8M1.173 8a13 13 0 0 1 1.66-2.043C4.12 4.668 5.88 3.5 8 3.5s3.879 1.168 5.168 2.457A13 13 0 0 1 14.828 8q-.086.13-.195.288c-.335.48-.83 1.12-1.465 1.755C11.879 11.332 10.119 12.5 8 12.5s-3.879-1.168-5.168-2.457A13 13 0 0 1 1.172 8z"/>
                                <path d="M8 5.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5M4.5 8a3.5 3.5 0 1 1 7 0 3.5 3.5 0 0 1-7 0"/>
                            </svg>
                        </span>
                    </a>

                    <c:choose>
                        <c:when test="${page.viewAllIsOne}">
                            <u><a href="#" data-on-click="schedule.review" data-viewall="0"
                                  title="<fmt:message key='provider.appointmentProviderAdminDay.viewAllProv'/>"><fmt:message key="provider.appointmentProviderAdminDay.schedView"/></a></u>
                        </c:when>
                        <c:otherwise>
                            <u><a href="#" data-on-click="schedule.review" data-viewall="1"
                                  title="<fmt:message key='provider.appointmentProviderAdminDay.viewAllProv'/>"><fmt:message key="provider.appointmentProviderAdminDay.viewAll"/></a></u>
                        </c:otherwise>
                    </c:choose>

                    <c:if test="${page.showDayLink}">
                        <a class="rightButton top" href="${carlos:forHtmlAttribute(page.todayUrl)}"
                           title="<fmt:message key='provider.appointmentProviderAdminDay.viewDaySched'/>"><fmt:message key="global.today"/></a>
                    </c:if>
                    <c:if test="${page.showMonthLink}">
                        <a href="${carlos:forHtmlAttribute(page.monthUrl)}"
                           title="<fmt:message key='provider.appointmentProviderAdminDay.viewMonthSched'/>"><fmt:message key="global.month"/></a>
                    </c:if>
                </td>

                <td class="title noprint">
                    <c:if test="${page.weekView}"><carlos:encode value="${page.activeWeekProviderName}"/></c:if>
                </td>

                <td id="group">
                    <div>
                        <form method="post" name="findprovider" target="apptReception"
                              action="${carlos:forHtmlAttribute(page.findProviderAction)}"
                              data-on-submit="schedule.findProvider">
                            <input type="text" name="providername" value="" maxlength="60" class="noprint"
                                   title="${carlos:forHtmlAttribute(findProviderTitle)}"
                                   placeholder="${carlos:forHtmlAttribute(enterLastnameLabel)}"
                                   aria-label="${carlos:forHtmlAttribute(findProviderTitle)}">
                            <input type="submit" name="Go" value="<fmt:message key='provider.appointmentprovideradminmonth.btnGo'/>" class="noprint">
                        </form>
                    </div>
                    <div>
                        <form name="appointmentForm">
                            <c:choose>
                                <c:when test="${page.weekView}">
                                    <fmt:message key="provider.appointmentProviderAdminDay.provider"/>:
                                    <select name="provider_select" data-on-change="schedule.goWeekView"
                                            aria-label="<fmt:message key='provider.appointmentProviderAdminDay.provider'/>">
                                        <c:forEach items="${page.weekProviderOptions}" var="opt">
                                            <option value="${carlos:forHtmlAttribute(opt.providerNo)}"<c:if test="${opt.selected}"> selected="selected"</c:if>><carlos:encode value="${opt.label}"/></option>
                                        </c:forEach>
                                    </select>
                                </c:when>
                                <c:otherwise>
                                    <c:if test="${page.multisites}">
                                        <select id="site" name="site" data-on-change="schedule.changeSite"
                                                aria-label="<fmt:message key='provider.appointmentprovideradminmonth.formAllClinics'/>"
                                                style="background-color: ${carlos:forCssString(page.selectedSiteBgColor)}">
                                            <option value="none" style="background-color:white"><fmt:message key="provider.appointmentprovideradminmonth.formAllClinics"/></option>
                                            <c:forEach items="${page.siteOptions}" var="siteOpt">
                                                <option value="${carlos:forHtmlAttribute(siteOpt.name)}"
                                                        style="background-color:${carlos:forCssString(siteOpt.bgColor)}"
                                                        <c:if test="${siteOpt.selected}"> selected="selected"</c:if>><carlos:encode value="${siteOpt.name}"/></option>
                                            </c:forEach>
                                        </select>
                                    </c:if>
                                    <span><fmt:message key="global.group"/>:</span>
                                    <select id="mygroup_no" name="mygroup_no" data-on-change="schedule.changeGroup"
                                            aria-label="<fmt:message key='global.group'/>">
                                        <option value=".<fmt:message key='global.default'/>">.<fmt:message key="global.default"/></option>
                                        <c:forEach items="${page.groupOptions}" var="grp">
                                            <option value="${carlos:forHtmlAttribute(grp.value)}"<c:if test="${grp.selected}"> selected="selected"</c:if>><carlos:encode value="${grp.label}"/></option>
                                        </c:forEach>
                                        <c:forEach items="${page.providerOptions}" var="opt">
                                            <option value="${carlos:forHtmlAttribute(opt.providerNo)}"<c:if test="${opt.selected}"> selected="selected"</c:if>><carlos:encode value="${opt.label}"/></option>
                                        </c:forEach>
                                    </select>
                                </c:otherwise>
                            </c:choose>
                        </form>
                    </div>
                </td>
            </tr>
        </table>
    </div>

    <c:if test="${not empty page.clinicMessages}">
        <div id="clinic_messages_banner" class="noprint" style="margin:4px 8px;">
            <c:forEach items="${page.clinicMessages}" var="clinicMsg">
                <div class="clinic-message-item clinic-msg-row" data-dismiss-key="${carlos:forHtmlAttribute(clinicMsg.dismissKey)}">
                    <span style="white-space:pre-wrap;word-break:break-word;"><strong>Clinic Message:</strong> <carlos:encode value="${clinicMsg.message}"/></span>
                    <button type="button" class="clinic-msg-dismiss-btn" data-on-click="schedule.dismissClinicMessage" aria-label="Dismiss clinic message">&times;</button>
                </div>
            </c:forEach>
        </div>
    </c:if>

    <table id="scheduleTable" style="background-color:#c0c0c0" role="presentation">
        <tr>
            <td colspan="3">
                <c:if test="${page.patientAlertsUnavailable}">
                    <div class="patient-alerts-unavailable" role="alert"><fmt:message key="schedule.workspace.warning.patientAlerts"/></div>
                </c:if>
                <c:if test="${page.ticklersUnavailable}">
                    <div class="tickler-warning-unavailable" role="alert"><fmt:message key="schedule.workspace.warning.ticklers"/></div>
                </c:if>
                <table style="background-color:#486ebd" role="presentation">
                    <tr>
                        <c:forEach items="${page.columns}" var="col">
                            <td style="vertical-align:top;width:${carlos:forHtmlAttribute(col.widthPercent)}%">
                                <table style="background-color:#486ebd" role="presentation">
                                    <tr>
                                        <td class="infirmaryView" style="white-space:nowrap;text-align:center;background-color:${col.altColor ? '#bfefff' : 'silver'}">
                                            <c:choose>
                                                <c:when test="${page.weekView}">
                                                    <strong><a href="${carlos:forHtmlAttribute(col.dayLinkUrl)}"><carlos:encode value="${col.headerText}"/></a></strong>
                                                </c:when>
                                                <c:otherwise>
                                                    <input type="button" value="<fmt:message key='provider.appointmentProviderAdminDay.weekLetter'/>" name="weekview"
                                                           data-on-click="schedule.goWeekView" data-provider-no="${carlos:forHtmlAttribute(col.providerNo)}"
                                                           title="<fmt:message key='provider.appointmentProviderAdminDay.weekView'/>" style="color:black" class="noprint">
                                                    <c:if test="${col.showDaySheetButton}">
                                                        <input type="button" value="DS" name="daysheetview"
                                                               data-on-click="schedule.goDaySheet" data-provider-no="${carlos:forHtmlAttribute(col.providerNo)}"
                                                               title="<fmt:message key='report.reportindex.formDaySheet'/>" style="color:black">
                                                    </c:if>
                                                    <input type="button" value="<fmt:message key='provider.appointmentProviderAdminDay.searchLetter'/>" name="searchview"
                                                           data-on-click="schedule.goSearchView" data-provider-no="${carlos:forHtmlAttribute(col.providerNo)}"
                                                           title="<fmt:message key='provider.appointmentProviderAdminDay.searchView'/>" style="color:black" class="noprint">
                                                    <label for="flipview${carlos:forHtmlAttribute(col.index)}" class="visually-hidden"><fmt:message key="schedule.scheduleflipview.title"/> &#8212; <carlos:encode value="${col.providerName}" context="html"/></label>
                                                    <input type="radio" name="flipview" id="flipview${carlos:forHtmlAttribute(col.index)}" class="noprint"
                                                           data-on-click="schedule.goFlipView" data-provider-no="${carlos:forHtmlAttribute(col.providerNo)}"
                                                           title="<fmt:message key='schedule.scheduleflipview.title'/>"
                                                           aria-label="<fmt:message key='schedule.scheduleflipview.title'/>">
                                                    <a href="#" data-on-click="schedule.goZoomView" data-on-dblclick="schedule.goFlipView"
                                                       data-provider-no="${carlos:forHtmlAttribute(col.providerNo)}"
                                                       data-provider-name="${carlos:forHtmlAttribute(col.providerName)}"
                                                       title="<fmt:message key='provider.appointmentProviderAdminDay.zoomView'/>"><carlos:encode value="${col.headerText}"/></a>
                                                    <c:if test="${col.toggleReasonEnabled}">
                                                        <a href="#" class="expand-reason-btn"
                                                           data-provider="${carlos:forHtmlAttribute(col.providerNo)}"
                                                           data-on-click="schedule.toggleReason"
                                                           title="<fmt:message key='provider.appointmentProviderAdminDay.expandreason'/>">*</a>
                                                    </c:if>
                                                </c:otherwise>
                                            </c:choose>
                                            <c:if test="${not col.userAvailable}">
                                                [<fmt:message key="provider.appointmentProviderAdminDay.msgNotOnSched"/>]
                                            </c:if>
                                            <c:if test="${col.visitsBefore > 0}">
                                                <fmt:message var="visitsBeforeMsg" key="${col.visitsBefore == 1 ? 'schedule.workspace.visitBefore' : 'schedule.workspace.visitsBefore'}">
                                                    <fmt:param value="${col.visitsBefore}"/><fmt:param value="${col.firstHourDrawn}"/>
                                                </fmt:message>
                                                <div class="outside-hours"><carlos:encode value="${visitsBeforeMsg}"/></div>
                                            </c:if>
                                            <c:if test="${col.visitsAfter > 0}">
                                                <fmt:message var="visitsAfterMsg" key="${col.visitsAfter == 1 ? 'schedule.workspace.visitAfter' : 'schedule.workspace.visitsAfter'}">
                                                    <fmt:param value="${col.visitsAfter}"/><fmt:param value="${col.endOfHoursDrawn}"/>
                                                </fmt:message>
                                                <div class="outside-hours"><carlos:encode value="${visitsAfterMsg}"/></div>
                                            </c:if>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td style="vertical-align:top">
                                            <table class="provider-schedule" style="background-color:${col.userAvailable ? '#486ebd' : 'silver'}" role="presentation">
                                                <c:forEach items="${col.rows}" var="row">
                                                    <c:if test="${row.showTimelineBefore}">
                                                        <tr class="timeline-indicator noprint">
                                                            <td colspan="8"><hr class="timeline-marker"/></td>
                                                        </tr>
                                                    </c:if>
                                                    <tr>
                                                        <td class="${row.evenHour ? 'scheduleTime00' : 'scheduleTimeNot00'}">
                                                            <a href="#" class="adhour"
                                                               data-on-click="schedule.confirmPopupPage"
                                                               data-url="${carlos:forHtmlAttribute(row.slotAddUrl)}"
                                                               data-confirm="${carlos:forHtmlAttribute(row.slotConfirm)}"
                                                               data-allow-day="${carlos:forHtmlAttribute(row.slotAllowDay)}"
                                                               data-allow-week="${carlos:forHtmlAttribute(row.slotAllowWeek)}"
                                                               title="${carlos:forHtmlAttribute(row.slotRangeTitle)}"><carlos:encode value="${row.slotLabel}"/>&nbsp;</a>
                                                        </td>
                                                        <td class="hourmin" style="width:1%;background-color:${carlos:forCssString(row.timeCodeColor)}"
                                                            title="${carlos:forHtmlAttribute(row.timeCodeDescription)}">
                                                            <span style="color:${carlos:forCssString(row.timeCodeTextColor)}"><carlos:encode value="${row.timeCode}"/></span>
                                                        </td>
                                                        <c:forEach items="${row.appointments}" var="appt">
                                                            <c:choose>
                                                                <c:when test="${appt.restricted}">
                                                                    <td class="appt appt-restricted" rowspan="${carlos:forHtmlAttribute(appt.rowSpan)}"><fmt:message key="schedule.workspace.restricted"/></td>
                                                                </c:when>
                                                                <c:otherwise>
                                                                    <td class="appt appt-cell${appt.cancelled ? ' Cancelled' : ''}${appt.showTooltip ? ' appt-reason-tooltip appt-tooltip-provider-' : ''}${appt.showTooltip ? carlos:forHtmlAttribute(appt.providerNo) : ''}"
                                                                        style="background-color:${carlos:forCssString(appt.bgColor)}"
                                                                        rowspan="${carlos:forHtmlAttribute(appt.rowSpan)}">
                                                                        <c:if test="${appt.showSiteBadge}">
                                                                            <span title="${carlos:forHtmlAttribute(appt.siteName)}" style="background-color:${carlos:forCssString(appt.siteBgColor)}">&nbsp;</span>|
                                                                        </c:if>
                                                                        <c:if test="${not empty appt.statusUpdateUrl}">
                                                                            <a class="apptStatus" href="#"
                                                                               data-on-click="schedule.updateApptStatus"
                                                                               data-url="${carlos:forHtmlAttribute(appt.statusUpdateUrl)}"
                                                                               title="${carlos:forHtmlAttribute(appt.statusTitle)}">
                                                                                <c:choose>
                                                                                    <c:when test="${appt.showShortLetters}">
                                                                                        <span class="short_letters" style="color:${carlos:forCssString(appt.shortLetterColor)};border:0;height:10px">[<carlos:encode value="${appt.shortLetters}"/>]</span>
                                                                                    </c:when>
                                                                                    <c:when test="${not empty appt.statusImageUrl}">
                                                                                        <img src="${carlos:forHtmlAttribute(appt.statusImageUrl)}" height="10" style="border:0" alt="${carlos:forHtmlAttribute(appt.statusImageAlt)}">
                                                                                    </c:when>
                                                                                    <c:otherwise>&nbsp;</c:otherwise>
                                                                                </c:choose>
                                                                            </a>
                                                                        </c:if>
                                                                        <c:if test="${appt.critical}">
                                                                            <img src="${pageContext.request.contextPath}/images/warning-icon.png" width="14" height="14" style="border:0" alt="Critical Appointment"/>
                                                                        </c:if>
                                                                        <c:if test="${not empty appt.ticklerUrl}">
                                                                            <a href="#" data-on-click="schedule.popupPage" data-height="800" data-width="1200"
                                                                               data-url="${carlos:forHtmlAttribute(appt.ticklerUrl)}"
                                                                               title="${carlos:forHtmlAttribute(appt.ticklerNote)}"><span style="color:red">!</span></a>
                                                                        </c:if>
                                                                        <c:if test="${appt.showAlert}">
                                                                            <a href="#" data-on-click="schedule.noop" title="${carlos:forHtmlAttribute(appt.alertText)}">A</a>
                                                                        </c:if>
                                                                        <c:if test="${appt.showNotes}">
                                                                            <a href="#" data-on-click="schedule.noop" title="${carlos:forHtmlAttribute(appt.notesText)}">N</a>
                                                                        </c:if>
                                                                        <c:if test="${appt.showVersionWarning}">
                                                                            <a href="#" data-on-click="schedule.noop" title="${carlos:forHtmlAttribute(appt.versionWarningTitle)}"><span style="color:red;">*</span></a>
                                                                        </c:if>
                                                                        <c:if test="${appt.showRosterDollar}">
                                                                            <a href="#" data-on-click="schedule.noop" title="${carlos:forHtmlAttribute(appt.rosterTitle)}"><span style="color:red;">$</span></a>
                                                                        </c:if>
                                                                        <c:if test="${appt.showRosterHash}">
                                                                            <a href="#" data-on-click="schedule.noop" title="${carlos:forHtmlAttribute(appt.rosterTitle)}"><span style="color:red;">#</span></a>
                                                                        </c:if>
                                                                        <c:if test="${appt.preventionWarningUnavailable}">
                                                                            <strong class="prevention-warning-unavailable"><fmt:message key="schedule.workspace.warning.preventions"/></strong>
                                                                        </c:if>
                                                                        <c:if test="${appt.showPreventionWarning}">
                                                                            <img src="${pageContext.request.contextPath}/images/stop_sign.png" width="14" height="14" style="margin-bottom:3px;margin-left:3px;" title="${carlos:forHtmlAttribute(appt.preventionWarningText)}" alt=""/>&nbsp;
                                                                        </c:if>
                                                                        <a class="${appt.hasPatient ? 'apptLink' : ''}${appt.showTooltip ? ' appt-reason-tooltip appt-tooltip-provider-' : ''}${appt.showTooltip ? carlos:forHtmlAttribute(appt.providerNo) : ''}"
                                                                           href="#"
                                                                           data-on-click="schedule.popupPage" data-height="600" data-width="860"
                                                                           data-url="${carlos:forHtmlAttribute(appt.editUrl)}"
                                                                           <c:if test="${appt.showTooltip}">data-bs-toggle="tooltip" data-title-full="${carlos:forHtmlAttribute(appt.tooltipFull)}" data-title-short="${carlos:forHtmlAttribute(appt.tooltipShort)}" title="${carlos:forHtmlAttribute(appt.tooltipFull)}"</c:if>><c:choose><c:when test="${appt.hasPatient}"><carlos:encode value="${appt.displayName}"/></c:when><c:otherwise><span><carlos:encode value="${appt.displayName}"/></span></c:otherwise></c:choose></a>
                                                                        <c:choose>
                                                                            <c:when test="${not appt.hasPatient}">
                                                                                <span class="reason reason_${carlos:forHtmlAttribute(appt.providerNo)} hideReason"><carlos:encode value="${appt.reasonCodeName}"/></span>
                                                                            </c:when>
                                                                            <c:when test="${appt.showExpandedLinks}">
                                                                                <c:if test="${appt.showEformButton}">
                                                                                    &#124; <strong><a href="#" data-on-click="schedule.popupPage" data-height="500" data-width="1024" data-url="${carlos:forHtmlAttribute(appt.eformButtonUrl)}" title="<fmt:message key='eform.myform.title'/>">F</a></strong>
                                                                                </c:if>
                                                                                <c:if test="${appt.showEncounterButton}">
                                                                                    &#124; <a href="#" class="encounterBtn" data-on-click="schedule.popupWithApptNo" data-height="800" data-width="1200" data-window-name="encounter" data-appt-no="${carlos:forHtmlAttribute(appt.appointmentId)}" data-url="${carlos:forHtmlAttribute(appt.encounterUrl)}" title="<fmt:message key='global.encounter'/>"><fmt:message key="provider.appointmentProviderAdminDay.btnE"/></a>
                                                                                </c:if>
                                                                                <c:if test="${appt.showBillingNew}">
                                                                                    &#124; <a href="#" data-on-click="schedule.popupPage" data-height="800" data-width="1200" data-url="${carlos:forHtmlAttribute(appt.billingNewUrl)}" title="<fmt:message key='global.billingtag'/>"><fmt:message key="provider.appointmentProviderAdminDay.btnB"/></a>
                                                                                </c:if>
                                                                                <c:if test="${appt.showBillingUpdate}">
                                                                                    &#124; <a href="#" data-on-click="schedule.onUpdatebill" data-url="${carlos:forHtmlAttribute(appt.billingUpdateUrl)}" title="<fmt:message key='global.billingtag'/>">=<fmt:message key="provider.appointmentProviderAdminDay.btnB"/></a>
                                                                                </c:if>
                                                                                <c:if test="${appt.showBillingUnbill}">
                                                                                    &#124; <a href="#" data-on-click="schedule.onUnbilled" data-url="${carlos:forHtmlAttribute(appt.billingUnbillUrl)}" title="<fmt:message key='global.billingtag'/>">-<fmt:message key="provider.appointmentProviderAdminDay.btnB"/></a>
                                                                                </c:if>
                                                                                <c:if test="${appt.showMasterButton}">
                                                                                    &#124; <a class="masterBtn" href="#" data-on-click="schedule.popupWithApptNo" data-height="800" data-width="1200" data-window-name="master" data-appt-no="${carlos:forHtmlAttribute(appt.appointmentId)}" data-url="${carlos:forHtmlAttribute(appt.masterUrl)}" title="<fmt:message key='provider.appointmentProviderAdminDay.msgMasterFile'/>"><fmt:message key="provider.appointmentProviderAdminDay.btnM"/></a>
                                                                                </c:if>
                                                                                <c:if test="${appt.showRxButton}">
                                                                                    &#124; <a href="#" data-on-click="schedule.popupWithApptNo" data-height="800" data-width="1200" data-window-name="rx" data-appt-no="${carlos:forHtmlAttribute(appt.appointmentId)}" data-url="${carlos:forHtmlAttribute(appt.rxUrl)}" title="<fmt:message key='global.prescriptions'/>"><fmt:message key="global.rx"/></a>
                                                                                </c:if>
                                                                                <c:if test="${appt.showProgramReferral}">
                                                                                    &#124; <a href="#" data-on-click="schedule.popupPage" data-height="680" data-width="760" data-url="${carlos:forHtmlAttribute(appt.programReferralUrl)}" title="Refer to Clinical Program">P</a>
                                                                                </c:if>
                                                                                <c:if test="${not empty appt.doctorColor}">
                                                                                    <span style="background-color:${carlos:forCssString(appt.doctorColor)};width:5px">&nbsp;</span>
                                                                                </c:if>
                                                                                <c:if test="${not page.weekView}">
                                                                                    <span class="reason reason_${carlos:forHtmlAttribute(appt.providerNo)} hideReason">&#124; <strong><em><carlos:encode value="${appt.reasonCodeName}"/></em></strong></span>
                                                                                </c:if>
                                                                                <c:if test="${appt.showBirthdayCake}">
                                                                                    <span class="birthday-cake" data-month="${carlos:forHtmlAttribute(appt.monthDay)}" data-bday="${carlos:forHtmlAttribute(appt.birthDay)}" style="display:none;">&#124;<img src="${pageContext.request.contextPath}/images/cake.gif" width="14" height="14" style="margin-bottom:3px;margin-left:3px;" alt="Happy Birthday"/></span>
                                                                                </c:if>
                                                                                <c:forEach items="${appt.formLinks}" var="fLink">
                                                                                    |<a href="#" data-on-click="schedule.popupPage2" data-url="${carlos:forHtmlAttribute(fLink.url)}" title="${carlos:forHtmlAttribute(fLink.title)}"><carlos:encode value="${fLink.label}"/></a>
                                                                                </c:forEach>
                                                                                <c:forEach items="${appt.eformLinks}" var="efLink">
                                                                                    |<a href="#" data-on-click="schedule.popupPage2" data-url="${carlos:forHtmlAttribute(efLink.url)}" title="${carlos:forHtmlAttribute(efLink.title)}"><carlos:encode value="${efLink.label}"/></a>
                                                                                </c:forEach>
                                                                                <%@ include file="appointmentFormsLinks.jspf" %>
                                                                                <%@ include file="appointmentPregnancy.jspf" %>
                                                                            </c:when>
                                                                        </c:choose>
                                                                    </td>
                                                                </c:otherwise>
                                                            </c:choose>
                                                        </c:forEach>
                                                        <td class="noGrid" style="width:1px"></td>
                                                    </tr>
                                                </c:forEach>
                                            </table>
                                        </td>
                                    </tr>
                                </table>
                            </td>
                        </c:forEach>
                    </tr>
                </table>
            </td>
        </tr>
    </table>
</div>
</body>
</html>

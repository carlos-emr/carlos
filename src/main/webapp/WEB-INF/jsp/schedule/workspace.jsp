<%--
    SPDX-License-Identifier: AGPL-3.0-or-later AND GPL-3.0-or-later
    Copyright (C) 2026 CARLOS Contributors

    The markup of the patient search and of the date controls comes from the legacy day sheet
    (appointmentprovideradminday.jsp), where Peter Hutten-Czapski added the patient search in 2026.
    That part keeps the day sheet's licence, GPL-3.0-or-later, and its notice:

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
--%>
<%--
  Schedule Workspace page shell (#7452): the opt-in FullCalendar schedule.

  Purpose: the frame around the calendar: the shared top menu, the date and view toolbar, the
           group and site selectors, clinic messages and the notice area. The appointments are
           never in this page: js/schedule-workspace/workspace-calendar.js loads them from
           /schedule/workspace/events and draws them with DOM nodes and textContent only.
  Request attribute: schedulePage, a ScheduleWorkspaceViewModel (ViewScheduleWorkspaceController).
  Words: schedulePage.labels, by message key. The server reads them as plain text, because several
         translations of the legacy keys carry <u> access-key markup or character references that
         this page would otherwise show literally once encoded.
  Policy: ViewScheduleWorkspaceController sends "script-src 'self' 'nonce-..'; script-src-attr 'none';
          style-src-elem 'self'; connect-src 'self'". So this page has no scriptlet, no inline script,
          no inline event handler, no style element and no javascript: address, and every script
          and stylesheet it links is pinned by scripts/schedule-workspace-integrity.js (run it with
          --write after changing a linked file). The shared CSRF bootstrap and the logout broadcast
          link script files too; they copy the nonce from the cspNonce request attribute onto them.
  @since 2026-12-21
--%>
<%@ page contentType="text/html;charset=UTF-8" language="java" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<c:set var="swPageTitle" value="${schedulePage.labels['provider.appointmentProviderAdminDay.title']}"/>
<c:set var="swTitle" value="${schedulePage.labels['schedule.workspace.title']}"/>
<c:set var="swOpenLegacy" value="${schedulePage.labels['schedule.workspace.openLegacy']}"/>
<c:set var="swOpenLegacyTitle" value="${schedulePage.labels['schedule.workspace.openLegacyTitle']}"/>
<c:set var="swPrev" value="${schedulePage.labels['provider.appointmentProviderAdminDay.viewPrevDay']}"/>
<c:set var="swNext" value="${schedulePage.labels['provider.appointmentProviderAdminDay.viewNextDay']}"/>
<c:set var="swOpenCalendar" value="${schedulePage.labels['provider.appointmentProviderAdminDay.clickToOpenCalendar']}"/>
<c:set var="swWeekLetter" value="${schedulePage.labels['provider.appointmentProviderAdminDay.weekLetter']}"/>
<c:set var="swMonthLetter" value="${schedulePage.labels['appointment.addappointment.msgM']}"/>
<c:set var="swMonthBack" value="${schedulePage.labels['provider.appointmentProviderAdminDay.monthBack']}"/>
<c:set var="swWeekBack" value="${schedulePage.labels['provider.appointmentProviderAdminDay.weekBack']}"/>
<c:set var="swMultiplier" value="${schedulePage.labels['provider.appointmentProviderAdminDay.multiplier']}"/>
<c:set var="swWeekForward" value="${schedulePage.labels['provider.appointmentProviderAdminDay.weekForward']}"/>
<c:set var="swMonthForward" value="${schedulePage.labels['provider.appointmentProviderAdminDay.monthForward']}"/>
<c:set var="swWeeks" value="${schedulePage.labels['provider.appointmentProviderAdminDay.weeks']}"/>
<c:set var="swMonths" value="${schedulePage.labels['provider.appointmentProviderAdminDay.months']}"/>
<c:set var="swHideCancelled" value="${schedulePage.labels['provider.appointmentProviderAdminDay.hideCancelled']}"/>
<c:set var="swShowCancelled" value="${schedulePage.labels['provider.appointmentProviderAdminDay.showCancelled']}"/>
<c:set var="swViewAllTitle" value="${schedulePage.labels['provider.appointmentProviderAdminDay.viewAllProv']}"/>
<c:set var="swViewAll" value="${schedulePage.labels['provider.appointmentProviderAdminDay.viewAll']}"/>
<c:set var="swSchedView" value="${schedulePage.labels['provider.appointmentProviderAdminDay.schedView']}"/>
<c:set var="swTodayTitle" value="${schedulePage.labels['provider.appointmentProviderAdminDay.viewDaySched']}"/>
<c:set var="swMonthTitle" value="${schedulePage.labels['provider.appointmentProviderAdminDay.viewMonthSched']}"/>
<c:set var="swToday" value="${schedulePage.labels['tickler.ticklerEdit.btnToday']}"/>
<c:set var="swDay" value="${schedulePage.labels['global.day']}"/>
<c:set var="swMonth" value="${schedulePage.labels['provider.appointmentprovideradminmonth.btnMonth']}"/>
<c:set var="swTimeline" value="${schedulePage.labels['schedule.workspace.timeline']}"/>
<c:set var="swAllProviders" value="${schedulePage.labels['schedule.workspace.allProviders']}"/>
<c:set var="swFindProvider" value="${schedulePage.labels['provider.appointmentProviderAdminDay.findProvider']}"/>
<c:set var="swEnterLastname" value="${schedulePage.labels['provider.appointmentProviderAdminDay.enterLastname']}"/>
<c:set var="swGo" value="${schedulePage.labels['provider.appointmentprovideradminmonth.btnGo']}"/>
<c:set var="swAllClinics" value="${schedulePage.labels['provider.appointmentprovideradminmonth.formAllClinics']}"/>
<c:set var="swGroup" value="${schedulePage.labels['global.group']}"/>
<c:set var="swDefault" value="${schedulePage.labels['global.default']}"/>
<c:set var="swRefresh" value="${schedulePage.labels['schedule.workspace.refresh']}"/>
<c:set var="swLoading" value="${schedulePage.labels['schedule.workspace.loading']}"/>
<c:set var="swClinicMessage" value="${schedulePage.labels['schedule.workspace.clinicMessage']}"/>
<c:set var="swDismiss" value="${schedulePage.labels['schedule.workspace.dismiss']}"/>
<c:set var="swClinicMessagesFailed" value="${schedulePage.labels['schedule.workspace.clinicMessagesFailed']}"/>
<c:set var="swSessionOnlyGroup" value="${schedulePage.labels['schedule.workspace.sessionOnlyGroup']}"/>
<c:set var="swCalendarLabel" value="${schedulePage.labels['schedule.workspace.calendarLabel']}"/>
<c:set var="swProvider" value="${schedulePage.labels['provider.appointmentProviderAdminDay.provider']}"/>
<c:set var="swQsPlaceholder" value="${schedulePage.labels['provider.appointmentProviderAdminDay.quickSearch.placeholder']}"/>
<c:set var="swQsAria" value="${schedulePage.labels['provider.appointmentProviderAdminDay.quickSearch.ariaLabel']}"/>
<c:set var="swQsClear" value="${schedulePage.labels['provider.appointmentProviderAdminDay.quickSearch.clearTitle']}"/>
<c:set var="swChangePassword" value="${schedulePage.labels['provider.providerchangepassword.title']}"/>
<c:set var="swContext" value="${pageContext.request.contextPath}"/>
<!DOCTYPE html>
<html lang="<carlos:encode value="${empty schedulePage.fullCalendarLocale ? 'en' : schedulePage.fullCalendarLocale}" context="htmlAttribute"/>">
<head>
    <meta charset="UTF-8">
    <title><carlos:encode value="${swPageTitle}"/> &middot; <carlos:encode value="${swTitle}"/></title>
    <link rel="icon" href="${carlos:forHtmlAttribute(swContext)}/images/favicon.ico">
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/bootstrap/5.3.8/css/bootstrap.min.css" integrity="sha384-0tPnvY5p9RPg+V/wPFH2NtxO6m4Vdr82wKsVtJa3T9qzpy9E6dTL0BIIlq8sOmfn">
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/css/fontawesome-all.min.css?v=${carlos:forUriComponent(schedulePage.assetVersion)}" integrity="sha384-nRgPTkuX86pH8yjPJUAFuASXQSSl2/bBUiNV47vSYpKFxHJhbcrGnmlYpYJMeD7a">
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/css/receptionistapptstyle.css?v=${carlos:forUriComponent(schedulePage.assetVersion)}" integrity="sha384-OcpQSYZeg8U0yRlWS4A9ml4KiZ0CF3HRTClI8cvms9dRTkFBl6Fm1uRTWr2qfdFj">
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/css/topnav.css?v=${carlos:forUriComponent(schedulePage.assetVersion)}" integrity="sha384-2Dv2f46o9WXp+NuZWaWjx+z6oJyMn+yWkFKfULFcM+2DWuwK5OppfaI0Ow8iupRp">
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/css/helpdetails.css?v=${carlos:forUriComponent(schedulePage.assetVersion)}" integrity="sha384-1PW100KfgBZuC4rn+FV490eR16XNIbjlbKCC6wCWM0dk2OuEGWqlUjhmnChdh8un">
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/fullcalendar/7.2.0/skeleton.css" integrity="sha384-sAiytro9xLMfQf8aMNkYmXooOy48ExL6KyR6h0FdHU8RkDL3oPo5Mgrs3VV8hg5M">
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/fullcalendar/7.2.0/themes/classic/theme.css" integrity="sha384-7xdhOleh5U1l83HnXFluuwSBJXxV1u0WYlPtv3882h9qe0PfYsxkZrkzfDqPRL6N">
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/fullcalendar/7.2.0/themes/classic/palette.css" integrity="sha384-ZVMVedBHzTDHyYOB536g9vj90JK6iE3grgxYuRXO8bt7J+nvVgzqbkXn2tP4s+El">
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/css/schedule-quick-links.css?v=${carlos:forUriComponent(schedulePage.assetVersion)}" integrity="sha384-LS07xu8u7vipMxKVClS6oNSvy0NQFi/W40JczsgKzRYnrUubHCS/SpkGgiwmtxU8">
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/css/schedule-workspace.css?v=${carlos:forUriComponent(schedulePage.assetVersion)}" integrity="sha384-4GEEefCAfMzIjSXhlA2lSqeKaz1rEla1q2LocRHBlppqgsG6mBHHXsnjDrnIYMZn">
</head>
<%-- The page's settings for the scripts: JSON from the view model, HTML-attribute encoded and read
     back through the DOM (never evaluated). It holds the caller's own settings and rights, no patient. --%>
<body class="sw-page" data-sw-config="<carlos:encode value="${schedulePage.configJson}" context="htmlAttribute"/>">
<div id="sw-frame" class="sw-frame">
<div id="sw-header" class="sw-header">
<%-- The menu's sections open from here as they do from the legacy day page (mainMenu.js). --%>
<c:set var="mainMenuScheduleRoot" value="${true}" scope="request"/>
<jsp:include page="/WEB-INF/jsp/provider/mainMenu.jsp"/>

<c:if test="${not empty schedulePage.expiredDays}">
    <fmt:message key="provider.changePassword.msgAccountExpiringWithDays" var="swPasswordExpiring">
        <fmt:param value="${carlos:forHtmlAttribute(schedulePage.expiredDays)}"/>
    </fmt:message>
    <div id="password-expiry-warning" class="alert alert-warning d-flex align-items-center justify-content-between gap-2 m-2 noprint" role="alert">
        <span><carlos:encode value="${swPasswordExpiring}"/></span>
        <a class="btn btn-sm btn-warning" href="${carlos:forHtmlAttribute(swContext)}/provider/ViewProviderChangePassword"><carlos:encode value="${swChangePassword}"/></a>
    </div>
</c:if>

<%-- The legacy schedule's ivory bar: dates and views on the left, group and site on the right. --%>
<div id="ivoryBar" class="sw-toolbar noprint" role="toolbar" aria-label="<carlos:encode value="${swTitle}" context="htmlAttribute"/>">
    <div id="dateAndCalendar" class="sw-toolbar-left">
        <span id="quickSearchWrapper" class="quick-search-wrapper">
            <span class="quick-search-input-wrapper">
                <input type="text" id="quickSearch" name="quickSearch" autocomplete="off" role="combobox"
                       placeholder="<carlos:encode value="${swQsPlaceholder}" context="htmlAttribute"/>"
                       aria-label="<carlos:encode value="${swQsAria}" context="htmlAttribute"/>"
                       aria-autocomplete="list" aria-expanded="false" aria-controls="quickSearchDropdown">
                <button type="button" id="quickSearchClear" class="quick-search-clear" hidden
                        aria-label="<carlos:encode value="${swQsClear}" context="htmlAttribute"/>"
                        title="<carlos:encode value="${swQsClear}" context="htmlAttribute"/>">
                    <span class="fa-solid fa-xmark" aria-hidden="true"></span>
                </button>
            </span>
            <div id="quickSearchDropdown" class="quick-search-dropdown" role="listbox" aria-live="polite" hidden></div>
        </span>
        <button type="button" id="sw-prev" class="sw-arrow" title="<carlos:encode value="${swPrev}" context="htmlAttribute"/>"
                aria-label="<carlos:encode value="${swPrev}" context="htmlAttribute"/>"><span class="fa-solid fa-backward-step" aria-hidden="true"></span></button>
        <button type="button" id="sw-date" class="sw-date clickable-date" title="<carlos:encode value="${swOpenCalendar}" context="htmlAttribute"/>">
            <span id="sw-date-label" class="dateAppointment"></span>
        </button>
        <button type="button" id="sw-next" class="sw-arrow" title="<carlos:encode value="${swNext}" context="htmlAttribute"/>"
                aria-label="<carlos:encode value="${swNext}" context="htmlAttribute"/>"><span class="fa-solid fa-forward-step" aria-hidden="true"></span></button>

        <span class="quick-nav">
            <button type="button" class="quick-btn" data-sw-jump="month" data-sw-sign="-1" title="<carlos:encode value="${swMonthBack}" context="htmlAttribute"/>"><carlos:encode value="${swMonthLetter}"/>-</button>
            <button type="button" class="quick-btn" data-sw-jump="week" data-sw-sign="-1" title="<carlos:encode value="${swWeekBack}" context="htmlAttribute"/>"><carlos:encode value="${swWeekLetter}"/>-</button>
            <input type="number" id="dateMultiplier" value="1" min="1" max="99" class="multiplier-input" title="<carlos:encode value="${swMultiplier}" context="htmlAttribute"/>" aria-label="<carlos:encode value="${swMultiplier}" context="htmlAttribute"/>">
            <button type="button" class="quick-btn" data-sw-jump="week" data-sw-sign="1" title="<carlos:encode value="${swWeekForward}" context="htmlAttribute"/>"><carlos:encode value="${swWeekLetter}"/>+</button>
            <button type="button" class="quick-btn" data-sw-jump="month" data-sw-sign="1" title="<carlos:encode value="${swMonthForward}" context="htmlAttribute"/>"><carlos:encode value="${swMonthLetter}"/>+</button>
            <span aria-hidden="true">|</span>
            <button type="button" class="quick-btn" data-sw-jump="week" data-sw-count="2" title="2 <carlos:encode value="${swWeeks}" context="htmlAttribute"/>">2<carlos:encode value="${swWeekLetter}"/></button>
            <button type="button" class="quick-btn" data-sw-jump="week" data-sw-count="4" title="4 <carlos:encode value="${swWeeks}" context="htmlAttribute"/>">4<carlos:encode value="${swWeekLetter}"/></button>
            <button type="button" class="quick-btn" data-sw-jump="month" data-sw-count="3" title="3 <carlos:encode value="${swMonths}" context="htmlAttribute"/>">3<carlos:encode value="${swMonthLetter}"/></button>
            <button type="button" class="quick-btn" data-sw-jump="month" data-sw-count="6" title="6 <carlos:encode value="${swMonths}" context="htmlAttribute"/>">6<carlos:encode value="${swMonthLetter}"/></button>
        </span>

        <button type="button" id="toggleCancelledBtn" class="sw-icon-button"
                title="<carlos:encode value="${swHideCancelled}" context="htmlAttribute"/>"
                data-title-hide="<carlos:encode value="${swHideCancelled}" context="htmlAttribute"/>"
                data-title-show="<carlos:encode value="${swShowCancelled}" context="htmlAttribute"/>">
            <span id="toggleCancelledIcon" class="fa-regular fa-eye" aria-hidden="true"></span>
        </button>

        <button type="button" id="sw-viewall" class="sw-link-button"
                title="<carlos:encode value="${swViewAllTitle}" context="htmlAttribute"/>"
                data-label-on="<carlos:encode value="${swSchedView}" context="htmlAttribute"/>"
                data-label-off="<carlos:encode value="${swViewAll}" context="htmlAttribute"/>"><c:choose><c:when test="${schedulePage.viewAll}"><carlos:encode value="${swSchedView}"/></c:when><c:otherwise><carlos:encode value="${swViewAll}"/></c:otherwise></c:choose></button>

        <span class="sw-views" role="group">
            <c:if test="${schedulePage.canDay}">
                <button type="button" id="sw-today" class="sw-link-button rightButton" title="<carlos:encode value="${swTodayTitle}" context="htmlAttribute"/>"><carlos:encode value="${swToday}" context="html"/></button>
                <button type="button" class="sw-view-button" data-sw-view="day" aria-pressed="${schedulePage.mode == 'day' ? 'true' : 'false'}"><carlos:encode value="${swDay}"/></button>
            </c:if>
            <c:if test="${schedulePage.canMonth}">
                <button type="button" class="sw-view-button" data-sw-view="month" aria-pressed="${schedulePage.mode == 'month' ? 'true' : 'false'}" title="<carlos:encode value="${swMonthTitle}" context="htmlAttribute"/>"><carlos:encode value="${swMonth}"/></button>
            </c:if>
            <c:if test="${schedulePage.canDay}">
                <button type="button" class="sw-view-button" data-sw-view="timeline" aria-pressed="${schedulePage.mode == 'timeline' ? 'true' : 'false'}"><carlos:encode value="${swTimeline}"/></button>
            </c:if>
            <button type="button" id="sw-all-providers" class="sw-view-button" data-sw-month-all="true" hidden aria-pressed="false"><carlos:encode value="${swAllProviders}"/></button>
        </span>
    </div>

    <div class="sw-toolbar-title title">
        <span id="sw-week-provider"><carlos:encode value="${schedulePage.weekProviderName}"/></span>
        <%-- The legacy week's provider list, filled from each week the page reads. --%>
        <select id="sw-week-select" hidden aria-label="<carlos:encode value="${swProvider}" context="htmlAttribute"/>"></select>
    </div>

    <div id="group" class="sw-toolbar-right">
        <form id="sw-find-provider" class="sw-find-provider" method="post" action="${carlos:forHtmlAttribute(swContext)}/provider/ViewReceptionistFindProvider">
            <input type="text" name="providername" maxlength="60" title="<carlos:encode value="${swFindProvider}" context="htmlAttribute"/>"
                   placeholder="<carlos:encode value="${swEnterLastname}" context="htmlAttribute"/>" aria-label="<carlos:encode value="${swFindProvider}" context="htmlAttribute"/>">
            <button type="submit"><carlos:encode value="${swGo}"/></button>
        </form>
        <c:if test="${schedulePage.multisites}">
            <select id="site" name="site" aria-label="<carlos:encode value="${swAllClinics}" context="htmlAttribute"/>"
                    data-sw-colour="<carlos:encode value="${schedulePage.selectedSiteColour}" context="htmlAttribute"/>">
                <option value="none"${empty schedulePage.selectedSite ? ' selected' : ''}><carlos:encode value="${swAllClinics}"/></option>
                <c:forEach var="swSite" items="${schedulePage.sites}">
                    <option value="<carlos:encode value="${swSite.name()}" context="htmlAttribute"/>"
                            data-sw-colour="<carlos:encode value="${swSite.colour()}" context="htmlAttribute"/>"${swSite.name() == schedulePage.selectedSite ? ' selected' : ''}><carlos:encode value="${swSite.name()}"/></option>
                </c:forEach>
            </select>
        </c:if>
        <label for="mygroup_no"><carlos:encode value="${swGroup}"/>:</label>
        <select id="mygroup_no" name="mygroup_no">
            <option value=".default"${schedulePage.selectedGroup == '.default' ? ' selected' : ''}>.<carlos:encode value="${swDefault}"/></option>
            <c:forEach var="swGroupOption" items="${schedulePage.groupOptions}">
                <option value="<carlos:encode value="${swGroupOption.value()}" context="htmlAttribute"/>"${swGroupOption.value() == schedulePage.selectedGroup ? ' selected' : ''}><carlos:encode value="${swGroupOption.label()}"/></option>
            </c:forEach>
        </select>
        <button type="button" id="sw-refresh" class="sw-icon-button" title="<carlos:encode value="${swRefresh}" context="htmlAttribute"/>"
                aria-label="<carlos:encode value="${swRefresh}" context="htmlAttribute"/>"><span class="fa-solid fa-rotate" aria-hidden="true"></span></button>
        <a id="sw-legacy" class="sw-legacy-link" href="<carlos:encode value="${schedulePage.legacyUrl}" context="htmlAttribute"/>"
           title="<carlos:encode value="${swOpenLegacyTitle}" context="htmlAttribute"/>"><carlos:encode value="${swOpenLegacy}"/></a>
    </div>
</div>

<%-- Always present: every schedule read brings the clinic messages again (workspace-toolbar.js). --%>
<div id="clinic_messages_banner" class="sw-clinic-messages noprint"${empty schedulePage.clinicMessages and not schedulePage.clinicMessagesFailed ? ' hidden' : ''}>
    <c:forEach var="swMessage" items="${schedulePage.clinicMessages}">
        <div class="clinic-message-item" data-dismiss-key="<carlos:encode value="${swMessage.dismissKey()}" context="htmlAttribute"/>">
            <span class="clinic-message-text"><strong><carlos:encode value="${swClinicMessage}"/></strong> <carlos:encode value="${swMessage.text()}"/></span>
            <button type="button" class="clinic-msg-dismiss-btn" aria-label="<carlos:encode value="${swDismiss}" context="htmlAttribute"/>">&times;</button>
        </div>
    </c:forEach>
    <c:if test="${schedulePage.clinicMessagesFailed}">
        <div class="clinic-message-item sw-clinic-messages-failed" role="alert"><carlos:encode value="${swClinicMessagesFailed}"/></div>
    </c:if>
</div>

<div class="noprint" role="status" aria-live="polite">
    <div id="sw-session-only" class="sw-notice sw-notice-info"${schedulePage.groupSessionOnly ? '' : ' hidden'}><carlos:encode value="${swSessionOnlyGroup}"/></div>
</div>
</div>

<main id="sw-main" class="sw-main" aria-label="<carlos:encode value="${swCalendarLabel}" context="htmlAttribute"/>" aria-busy="true">
    <div id="sw-loading" class="sw-loading" role="status"><carlos:encode value="${swLoading}"/></div>
    <%-- On paper only: the day, week or month printed. The toolbar that shows it stays off the paper. --%>
    <div id="sw-print-title" class="sw-print-title"></div>
    <%-- On paper only: that the schedule was still loading, or did not load. --%>
    <div id="sw-print-note" class="sw-print-title"></div>
    <%-- On paper only: the day or the week as a table, whose rows no page break cuts. --%>
    <div id="sw-print-day" class="sw-print-day" hidden></div>
    <div id="sw-calendar" class="sw-calendar"></div>
    <%-- The month view's last-month and next-month strip, as the legacy month page draws it. --%>
    <div id="sw-mini-months" class="sw-mini-months" hidden></div>
</main>

<%-- Notices the scripts raise: a failed load, a refused change, an ended session. Always present,
     so a failure is never silent. They lie over the last rows of the schedule: above it, one that
     comes or goes would move every row under the pointer. --%>
<div id="sw-notices" class="sw-notices noprint" role="status" aria-live="polite"></div>
</div>

<div id="sw-tooltip" class="sw-tooltip" role="tooltip" hidden></div>

<%-- Status changes, moves and group/site changes are AJAX POSTs: this fills input[name="CSRF-TOKEN"]. --%>
<%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>

<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/fullcalendar/7.2.0/fullcalendar.global.js" integrity="sha384-aZSSuc2S6zh3YwzCGu2fJ8ub6pvzRt9rSp8JAgtXrsl8XahHZh5jNBvu0xTUyi1A"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/fullcalendar/7.2.0/fullcalendar-scheduler.global.js" integrity="sha384-dB14cQkarxpwp/PIkfFIisLcoi2gp6r95kKi7lj/jL5/sOImHiNGMqbNpmwFCqc9"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/fullcalendar/7.2.0/themes/classic/global.js" integrity="sha384-eWuEQeXgC2bG/jRFhr7Y8+YijSdVsxL8z5mZbVbmm2ArvQHKUA9l7kheOnGizA7h"></script>
<c:choose>
    <c:when test="${schedulePage.fullCalendarLocale == 'fr'}">
        <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/fullcalendar/7.2.0/locales/fr/global.js" integrity="sha384-7VmLdZrJYU3jnL5PFv1XGU0bGjchZNF2xIxs1UcI+xNQe6AmgEYPcLtEYHZN2SgD"></script>
    </c:when>
    <c:when test="${schedulePage.fullCalendarLocale == 'es'}">
        <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/fullcalendar/7.2.0/locales/es/global.js" integrity="sha384-BROlmfyQL5AzdcbKjq0H9RszW3kJB4j04sg8RjPkULI4kk+/CZW4Cn6tr5GT9mwQ"></script>
    </c:when>
    <c:when test="${schedulePage.fullCalendarLocale == 'pl'}">
        <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/fullcalendar/7.2.0/locales/pl/global.js" integrity="sha384-s2RMRKXuxROiNjuSg9ChpoqTElhnkLV9W6lMF8ihx2wH4O9zugDoO8LdXaiVgpBX"></script>
    </c:when>
    <c:when test="${schedulePage.fullCalendarLocale == 'pt-br'}">
        <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/fullcalendar/7.2.0/locales/pt-br/global.js" integrity="sha384-d3unv9fPX6Ho4n2o5Cuxux77IR30wvo4o5r8t86WxKKObMykmSGTCRyL0isV5rVD"></script>
    </c:when>
</c:choose>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/schedule-workspace/workspace-api.js?v=${carlos:forUriComponent(schedulePage.assetVersion)}" integrity="sha384-XynEJdk56NaAK4Cs2DSCBXAMIBXogGS4oNANoXJwTHmD0XCYIpGufO5o0hqcH/2v"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/schedule-workspace/workspace-renderers.js?v=${carlos:forUriComponent(schedulePage.assetVersion)}" integrity="sha384-QD6jzWp86jLnYuhptO2CLM8lvkwxUEQZbfQNGkSW6KI5rLcWuZusmXp2F3jcZjzI"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/schedule-workspace/workspace-sync.js?v=${carlos:forUriComponent(schedulePage.assetVersion)}" integrity="sha384-i9YxZBMVNPh+AxgKk32/3TPJeetHZyCVSnKq/izVEXgb8LTAlBw7oJq42GFovJPV"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/schedule-workspace/workspace-toolbar.js?v=${carlos:forUriComponent(schedulePage.assetVersion)}" integrity="sha384-/+sCyoqVne2YIgBPe106jtmDAqVbA97hrOeI31/DfV0nE8B6fDtmQ1jdEYCSUzoE"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/schedule-workspace/workspace-quicksearch.js?v=${carlos:forUriComponent(schedulePage.assetVersion)}" integrity="sha384-BaiaZ2rP4I61iLEVm1tkbx31Dl9ZxVrxkc037yZ6ZzZ8S0xaFGBuoUcTR2RR5Fy0"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/schedule-workspace/workspace-shortcuts.js?v=${carlos:forUriComponent(schedulePage.assetVersion)}" integrity="sha384-k7E7SHCYdI403tI/jdLfJ+XOynMHUwsF1j6I3X/8qT1O17G8968w8RzGoxVwtqgO"></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/schedule-workspace/workspace-calendar.js?v=${carlos:forUriComponent(schedulePage.assetVersion)}" integrity="sha384-J0F0Sk9pPBVKj3PxtdCYehEQ2PLlrLAn+zripS/QT8wY9uQm6NikETrBLkku+bgL"></script>
</body>
</html>

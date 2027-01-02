<%--
    SPDX-License-Identifier: GPL-3.0-or-later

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
<%-- Multi-week provider availability grid (Flip View). Rendered by ScheduleFlipViewController. --%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="provider.appointmentProviderAdminDay.confirmBooking" var="confirmBookingMessage"/>
<fmt:message key="provider.appointmentProviderAdminDay.sameDay" var="sameDayMessage"/>
<fmt:message key="provider.appointmentProviderAdminDay.sameWeek" var="sameWeekMessage"/>
<fmt:message key="schedule.scheduleflipview.msgOnCallUrgentConfirm" var="onCallConfirmMessage"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/schedule/scheduleflipview.js" defer="defer"/>
        <title><fmt:message key="schedule.scheduleflipview.title"/></title>
        <carlos:stylesheet href="/css/carlosPage.css"/>
        <carlos:stylesheet href="/web.css"/>
        <style>
            /* The page's former presentational attributes, as CSS, so it looks as it did. */
            body.flipview { background-color: #999FFF; color: #000000; margin: 0; }
            .flipview-nav a, .flipview-nav button.flipview-back { text-decoration: none; color: #000000; }
            table.flipview-grid { width: 100%; border-spacing: 0; font-size: medium; }
            table.flipview-grid > tbody > tr > td,
            table.flipview-grid > tbody > tr > th { padding: 0; }
            tr.flipview-head { text-align: center; background-color: #CCCCFF; }
            tr.flipview-head > th { font-weight: normal; }
            th.flipview-provider { width: 15%; white-space: nowrap; }
            tr.flipview-day { text-align: center; }
            td.flipview-date { text-align: right; white-space: nowrap; }
            /* Was display:inline. With the doctype, an inline table sits on a text line and makes
               every row taller; a centred block table keeps the rows as they were. */
            table.flipview-slotbox { display: table; margin: 0 auto; font-size: x-small; }
            /* A slot is a button, not a link, and still looks like the link it was. */
            button.flipview-slot { background: none; border: 0; padding: 0; margin: 0; font: inherit; color: #0066CC; cursor: pointer; }
            button.flipview-slot:hover { color: red; text-decoration: underline; }
            .flipview-hidden { position: absolute; width: 1px; height: 1px; margin: -1px; padding: 0; overflow: hidden; clip: rect(0, 0, 0, 0); white-space: nowrap; border: 0; }
        </style>
    </head>
    <body class="flipview"
          data-start="schedule.flipView"
          data-flip-url="${carlos:forHtmlAttribute(page.changeProviderBaseUrl)}"
          data-add-appt-url="${carlos:forHtmlAttribute(page.addAppointmentBaseUrl)}"
          data-original-page="${carlos:forHtmlAttribute(page.originalPage)}"
          data-start-date="${carlos:forHtmlAttribute(page.startDateParam)}"
          data-demographic-no="${carlos:forHtmlAttribute(page.demographicNo)}"
          data-provider-no="${carlos:forHtmlAttribute(page.providerNo)}"
          data-msg-confirm-booking="${carlos:forHtmlAttribute(confirmBookingMessage)}"
          data-msg-same-day="${carlos:forHtmlAttribute(sameDayMessage)}"
          data-msg-same-week="${carlos:forHtmlAttribute(sameWeekMessage)}"
          data-msg-on-call-confirm="${carlos:forHtmlAttribute(onCallConfirmMessage)}">

    <div class="flipview-nav"><button
            type="button" class="plain-button flipview-back"
            data-on-click="go-back"><fmt:message key="schedule.scheduleflipview.btnGoBack"/></button> <a
            href="${carlos:forHtmlAttribute(page.dayPageUrl)}"><fmt:message key="schedule.scheduleflipview.btnDayPage"/></a></div>
    <table border="1" class="flipview-grid">
        <tr class="flipview-head">
            <c:if test="${page.multisites}"><th scope="col"><fmt:message key="schedule.scheduleflipview.tableSite"/></th></c:if>
            <th scope="col" class="flipview-provider"><a
                    href="${carlos:forHtmlAttribute(page.prevMonthUrl)}"
                    title="<fmt:message key="schedule.scheduleflipview.msgLastMonth"/>"
                    border='0'><img src="${pageContext.request.contextPath}/images/previous.gif" alt="<fmt:message key="schedule.scheduleflipview.msgLastMonth"/>"></a> <label
                    for="flipViewProvider" class="flipview-hidden"><fmt:message key="provider.appointmentProviderAdminDay.provider"/></label><select
                    id="flipViewProvider" name="provider_no" data-on-change="schedule.flipSelectProvider">
                <c:forEach var="provider" items="${page.providers}">
                <option value="${carlos:forHtmlAttribute(provider.providerNo)}"<c:if test="${provider.selected}"> selected</c:if>><carlos:encode value="${provider.label}"/>
                </option>
                </c:forEach>
            </select><a
                    href="${carlos:forHtmlAttribute(page.nextMonthUrl)}"
                    title="<fmt:message key="schedule.scheduleflipview.msgNextmonth"/>"
                    border='0'><img src="${pageContext.request.contextPath}/images/next.gif" alt="<fmt:message key="schedule.scheduleflipview.msgNextmonth"/>"></a></th>
            <c:forEach var="headerLabel" items="${page.hourHeaders}">
            <th scope="col"><carlos:encode value="${headerLabel}"/></th>
            </c:forEach>
        </tr>
        <c:forEach var="row" items="${page.days}">
        <tr class="flipview-day" style="background-color: ${carlos:forHtmlAttribute(row.rowColor)}">
            <c:if test="${page.multisites}">
            <td align="right"><span style="background-color:${carlos:forHtmlAttribute(row.siteColor)}"><carlos:encode value="${row.siteShortName}"/></span></td>
            </c:if>
            <td class="flipview-date"><a
                    href="${carlos:forHtmlAttribute(row.dayUrl)}"><carlos:encode value="${row.dateLabel}"/>&nbsp;</a>
            </td>
            <c:forEach var="slot" items="${row.slots}">
            <td<c:if test="${not empty slot.bgColor}"> bgcolor="${carlos:forHtmlAttribute(slot.bgColor)}"</c:if>
                    title="${carlos:forHtmlAttribute(slot.title)}">
                <table role="presentation" class="flipview-slotbox">
                    <tr>
                        <td rowspan="2" style="vertical-align:middle;"><button type="button" class="flipview-slot"
                                data-on-click="schedule.flipBookSlot"
                                data-year="${carlos:forHtmlAttribute(slot.year)}"
                                data-month="${carlos:forHtmlAttribute(slot.month)}"
                                data-day="${carlos:forHtmlAttribute(slot.day)}"
                                data-start-time="${carlos:forHtmlAttribute(slot.startTime)}"
                                data-end-time="${carlos:forHtmlAttribute(slot.endTime)}"
                                data-duration="${carlos:forHtmlAttribute(slot.duration)}"
                                data-confirm="${carlos:forHtmlAttribute(slot.confirm)}"
                                data-allow-day="${carlos:forHtmlAttribute(slot.allowDay)}"
                                data-allow-week="${carlos:forHtmlAttribute(slot.allowWeek)}"><c:choose><c:when test="${slot.emptyCode}">&nbsp;</c:when><c:otherwise><carlos:encode value="${slot.codeLabel}"/></c:otherwise></c:choose></button></td>
                        <td title="<fmt:message key="schedule.scheduleflipview.msgbookings"/>"
                            style="vertical-align:top; font-size: x-small;"><carlos:encode value="${slot.bookingsText}"/>
                        </td>
                    </tr>
                    <tr>
                        <td style="vertical-align:bottom; font-size: x-small;"
                            title="<fmt:message key="schedule.scheduleflipview.msgbookinglimit"/>"><carlos:encode value="${slot.bookingLimit}"/>
                        </td>
                    </tr>
                </table>
            </td>
            </c:forEach>
        </tr>
        </c:forEach>
    </table>
    <a href="${carlos:forHtmlAttribute(page.prevMonthUrl)}"><fmt:message key="schedule.scheduleflipview.btnLastMonth"/> </a>
    |
    <a href="${carlos:forHtmlAttribute(page.nextMonthUrl)}"><fmt:message key="schedule.scheduleflipview.btnNextMonth"/></a>
    </body>
</html>

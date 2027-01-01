<%--


    Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

    This software was written for
    Centre for Research on Inner City Health, St. Michael's Hospital,
    Toronto, Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%--
    Month calendar popup for picking a date into an opener window field.
    Model: page (CalendarPopupViewModel).
    Script: /js/calendar/carlosCalendarPopup.js.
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
        <meta charset="UTF-8">
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="billing.billingCalendarPopup.title"/></title>
        <carlos:stylesheet href="/css/carlosPage.css"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/calendar/carlosCalendarPopup.js" defer="defer"/>
        <style>
            body.carlos-calendar-popup {
                background-color: ivory;
            }
            .carlos-calendar-bar {
                background-color: #ffd7c4;
                text-align: center;
            }
            .carlos-calendar-grid {
                width: 100%;
                background-color: silver;
                border-collapse: separate;
                border-spacing: 0;
            }
            .carlos-calendar-grid th {
                width: 12.5%;
                background-color: #f0f0f0;
                font-family: Verdana, Arial, Helvetica, sans-serif;
                font-size: 0.85em;
                text-align: center;
                padding: 2px;
            }
            .carlos-calendar-grid th.carlos-calendar-sun {
                color: red;
            }
            .carlos-calendar-grid th.carlos-calendar-sat {
                color: green;
            }
            .carlos-calendar-grid td {
                padding: 2px;
                text-align: center;
            }
            .carlos-calendar-day {
                background-color: #fbecf3;
            }
            .carlos-calendar-arrow {
                width: 10px;
                height: 9px;
                border: 0;
                vertical-align: middle;
            }
        </style>
    </head>
    <body class="carlos-calendar-popup">
    <div data-start="calendar.popup"
         data-type="${carlos:forHtmlAttribute(page.type)}"
         data-opener-form="${carlos:forHtmlAttribute(page.openerForm)}"
         data-opener-element="${carlos:forHtmlAttribute(page.openerElement)}"
         data-year="${carlos:forHtmlAttribute(page.year)}"
         data-month="${carlos:forHtmlAttribute(page.month)}">
        <table class="cell-spacing-0 cell-padding-0" style="border:0; width:100%" role="presentation">
            <tr>
                <td class="carlos-calendar-bar"><a
                        href="${pageContext.request.contextPath}/calendar/oscarCalendarPopup?year=${carlos:forUriComponent(page.year)}&amp;month=${carlos:forUriComponent(page.month)}&amp;delta=-1&amp;type=${carlos:forUriComponent(page.type)}&amp;openerForm=${carlos:forUriComponent(page.openerForm)}&amp;openerElement=${carlos:forUriComponent(page.openerElement)}">
                    &nbsp;&nbsp;<img src="${pageContext.request.contextPath}/images/previous.gif" class="carlos-calendar-arrow"
                                     alt="View Last Month"> <fmt:message key="billing.billingCalendarPopup.btnLast"/>&nbsp;&nbsp; </a> <b><span
                        class="title"><carlos:encode value="${page.year}"/>-<carlos:encode value="${page.month}"/></span></b> <a
                        href="${pageContext.request.contextPath}/calendar/oscarCalendarPopup?year=${carlos:forUriComponent(page.year)}&amp;month=${carlos:forUriComponent(page.month)}&amp;delta=1&amp;type=${carlos:forUriComponent(page.type)}&amp;openerForm=${carlos:forUriComponent(page.openerForm)}&amp;openerElement=${carlos:forUriComponent(page.openerElement)}">
                    &nbsp;&nbsp;<fmt:message key="billing.billingCalendarPopup.btnNext"/>
                    <img src="${pageContext.request.contextPath}/images/next.gif" class="carlos-calendar-arrow"
                         alt="View Next Month">&nbsp;&nbsp;</a></td>
            </tr>
        </table>
        <p></p>
        <table class="carlos-calendar-grid" border="1">
            <thead>
            <tr>
                <th scope="col" class="carlos-calendar-sun"><fmt:message key="billing.billingCalendarPopup.msgSun"/></th>
                <th scope="col"><fmt:message key="billing.billingCalendarPopup.msgMon"/></th>
                <th scope="col"><fmt:message key="billing.billingCalendarPopup.msgTue"/></th>
                <th scope="col"><fmt:message key="billing.billingCalendarPopup.msgWed"/></th>
                <th scope="col"><fmt:message key="billing.billingCalendarPopup.msgThu"/></th>
                <th scope="col"><fmt:message key="billing.billingCalendarPopup.msgFri"/></th>
                <th scope="col" class="carlos-calendar-sat"><fmt:message key="billing.billingCalendarPopup.msgSat"/></th>
            </tr>
            </thead>
            <tbody>
            <c:forEach var="week" items="${page.weeks}">
                <tr>
                    <c:forEach var="day" items="${week}">
                        <c:choose>
                            <c:when test="${day == 0}"><td></td></c:when>
                            <c:otherwise>
                                <td class="carlos-calendar-day"><a href="#"
                                        data-on-click="calendar.popup.pick"
                                        data-day="${carlos:forHtmlAttribute(day)}"><carlos:encode value="${day}"/></a></td>
                            </c:otherwise>
                        </c:choose>
                    </c:forEach>
                </tr>
            </c:forEach>
            </tbody>
        </table>
        <table class="cell-spacing-0 cell-padding-0" style="border:0; width:100%" role="presentation">
            <tr>
                <td>&nbsp;</td>
            </tr>
            <tr>
                <td class="carlos-calendar-bar">
                    <div class="align-center"><button type="button" name="Cancel"
                                                      data-on-click="close-window"> <fmt:message key="billing.billingCalendarPopup.btnExit"/> </button></div>
                </td>
            </tr>
        </table>
    </div>
    </body>
</html>

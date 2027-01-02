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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta charset="UTF-8"/>
    <c:if test="${page.mobileOptimized}">
        <meta name="viewport"
              content="initial-scale=1.0, maximum-scale=1.0, minimum-scale=1.0, user-scalable=no, width=device-width"/>
    </c:if>
    <title><fmt:message key="share.CalendarPopUp.title"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/web.css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/share/CalendarPopup.js" defer="defer"/>
    <style>
        td, th {
            font-size: 14px;
        }
        .circle {
            background: lightblue;
            width: 25px;
            height: 25px;
            border-radius: 50%;
            display: inline-block;
            line-height: 25px;
            text-align: center;
            text-decoration: none;
        }
        .calendar-full-width {
            width: 100%;
        }
        .calendar-left {
            text-align: left;
        }
        .calendar-right {
            text-align: right;
        }
        .calendar-center {
            text-align: center;
        }
        .calendar-col-day {
            width: 14%;
        }
        .calendar-sun {
            color: red;
        }
        .calendar-sat {
            color: green;
        }
        .calendar-month-current {
            color: red;
        }
        .calendar-month-label {
            font-size: smaller;
        }
    </style>
</head>
<body>
<div data-start="share.calendarPopup"
     data-url-from="${carlos:forHtmlAttribute(page.urlFrom)}"
     data-param="${carlos:forHtmlAttribute(page.param)}"
     data-form-index="${carlos:forHtmlAttribute(page.formIndex)}"
     data-field-name="${carlos:forHtmlAttribute(page.fieldName)}">
    <fmt:message key="share.CalendarPopUp.msgLastYear" var="lastYearLabel"/>
    <fmt:message key="share.CalendarPopUp.msgViewLastMonth" var="lastMonthLabel"/>
    <fmt:message key="share.CalendarPopUp.msgNextMonth" var="nextMonthLabel"/>
    <fmt:message key="share.CalendarPopUp.msgNextYear" var="nextYearLabel"/>
    <fmt:message key="global.btnCancel" var="cancelLabel"/>

    <table class="calendar-full-width" role="presentation">
        <tr>
            <td class="calendar-left">
                <h2>&nbsp;<carlos:encode value="${page.monthLabel}"/>&nbsp;<carlos:encode value="${page.year}"/>&nbsp;</h2>
            </td>
            <td class="calendar-right">
                <h2>
                    <a href="${pageContext.request.contextPath}/share/CalendarPopup?urlfrom=${carlos:forUriComponent(page.urlFrom)}&amp;year=${carlos:forUriComponent(page.year)}&amp;month=${carlos:forUriComponent(page.month)}&amp;param=${carlos:forUriComponent(page.param)}&amp;delta=-12"
                       aria-label="${carlos:forHtmlAttribute(lastYearLabel)}">
                        <i class="fa-solid fa-angles-left" title="${carlos:forHtmlAttribute(lastYearLabel)}" aria-hidden="true"></i>
                    </a>
                    <a href="${pageContext.request.contextPath}/share/CalendarPopup?urlfrom=${carlos:forUriComponent(page.urlFrom)}&amp;year=${carlos:forUriComponent(page.year)}&amp;month=${carlos:forUriComponent(page.month)}&amp;param=${carlos:forUriComponent(page.param)}&amp;delta=-1"
                       aria-label="${carlos:forHtmlAttribute(lastMonthLabel)}">
                        <i class="fa-solid fa-angle-left" title="${carlos:forHtmlAttribute(lastMonthLabel)}" aria-hidden="true"></i>
                    </a>
                    <a href="${pageContext.request.contextPath}/share/CalendarPopup?urlfrom=${carlos:forUriComponent(page.urlFrom)}&amp;year=${carlos:forUriComponent(page.year)}&amp;month=${carlos:forUriComponent(page.month)}&amp;param=${carlos:forUriComponent(page.param)}&amp;delta=1"
                       aria-label="${carlos:forHtmlAttribute(nextMonthLabel)}">
                        <i class="fa-solid fa-angle-right" title="${carlos:forHtmlAttribute(nextMonthLabel)}" aria-hidden="true"></i>
                    </a>
                    <a href="${pageContext.request.contextPath}/share/CalendarPopup?urlfrom=${carlos:forUriComponent(page.urlFrom)}&amp;year=${carlos:forUriComponent(page.year)}&amp;month=${carlos:forUriComponent(page.month)}&amp;param=${carlos:forUriComponent(page.param)}&amp;delta=12"
                       aria-label="${carlos:forHtmlAttribute(nextYearLabel)}">
                        <i class="fa-solid fa-angles-right" title="${carlos:forHtmlAttribute(nextYearLabel)}" aria-hidden="true"></i>
                    </a>&nbsp;
                </h2>
            </td>
        </tr>
    </table>

    <table class="calendar-full-width" role="presentation">
        <tr class="calendar-center">
            <td>
                <c:forEach items="${page.months}" var="m">
                    <a href="${pageContext.request.contextPath}/share/CalendarPopup?urlfrom=${carlos:forUriComponent(page.urlFrom)}&amp;year=${carlos:forUriComponent(page.year)}&amp;month=${carlos:forUriComponent(m.month)}&amp;param=${carlos:forUriComponent(page.param)}"
                       class="${m.current ? 'calendar-month-current' : ''}"><span class="calendar-month-label"><carlos:encode value="${m.label}"/></span></a>
                </c:forEach>
            </td>
        </tr>
    </table>

    <table class="calendar-full-width table">
        <tr class="calendar-center">
            <th scope="col" class="calendar-col-day"><span class="calendar-sun"><fmt:message key="share.CalendarPopUp.msgSun"/></span></th>
            <th scope="col" class="calendar-col-day"><fmt:message key="share.CalendarPopUp.msgMon"/></th>
            <th scope="col" class="calendar-col-day"><fmt:message key="share.CalendarPopUp.msgTue"/></th>
            <th scope="col" class="calendar-col-day"><fmt:message key="share.CalendarPopUp.msgWed"/></th>
            <th scope="col" class="calendar-col-day"><fmt:message key="share.CalendarPopUp.msgThu"/></th>
            <th scope="col" class="calendar-col-day"><fmt:message key="share.CalendarPopUp.msgFri"/></th>
            <th scope="col" class="calendar-col-day"><span class="calendar-sat"><fmt:message key="share.CalendarPopUp.msgSat"/></span></th>
        </tr>
        <c:forEach items="${page.weeks}" var="week">
            <tr>
                <c:forEach items="${week}" var="cell">
                    <c:choose>
                        <c:when test="${cell.day == 0}"><td></td></c:when>
                        <c:otherwise>
                            <td class="calendar-center"><a class="${cell.today ? 'circle' : ''}"
                                   href="#"
                                   data-on-click="share.calendarPopup.pick"
                                   data-year="${carlos:forHtmlAttribute(page.year)}"
                                   data-month="${carlos:forHtmlAttribute(page.month)}"
                                   data-day="${carlos:forHtmlAttribute(cell.day)}"><carlos:encode value="${cell.day}"/></a></td>
                        </c:otherwise>
                    </c:choose>
                </c:forEach>
            </tr>
        </c:forEach>
    </table>

    <table class="calendar-full-width" role="presentation">
        <tr>
            <td class="calendar-right"><input type="button" class="btn btn-link"
                                     name="Cancel" value="${carlos:forHtmlAttribute(cancelLabel)}" data-on-click="close-window"/></td>
        </tr>
    </table>
</div>
</body>
</html>

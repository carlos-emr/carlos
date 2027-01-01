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
    <meta charset="UTF-8"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="provider.appointmentprovideradminmonth.title"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css" type="text/css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css" type="text/css"/>
    <carlos:stylesheet href="/css/receptionistapptstyle.css" type="text/css"/>
    <carlos:stylesheet href="/css/helpdetails.css" type="text/css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
    <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/provider/appointmentMonth.js" defer="defer"/>
    <style>
        body {
            background-color: #eeeeff;
        }
        table {
            width: 100%;
        }
        #navlist li {
            padding: 0.5px 2.5px;
            display: inline;
        }
        #navlist li:hover,
        #navlist li a:hover {
            color: #fff;
            background-color: #486ebd;
        }
        .month-jump-menu {
            position: absolute;
            width: 140px;
            height: 100px;
            z-index: 2;
            left: 240px;
            top: 30px;
            visibility: hidden;
        }
        .month-jump-table {
            width: 85%;
            background-color: #f0f0f0;
            border-collapse: separate;
            border-spacing: 2px;
        }
        .month-jump-table td {
            background-color: #f0f0f0;
            text-align: left;
        }
        .month-nav-row {
            background-color: whitesmoke;
        }
        .month-nav-col {
            width: 33%;
        }
        .month-nav-center {
            width: 33%;
            text-align: center;
            font-weight: bold;
        }
        .month-nav-right {
            text-align: right;
        }
        .month-jump-form {
            display: inline;
            margin: 0;
            padding: 0 10px 0 0;
        }
        #monthScheduleTable {
            background-color: #c0c0c0;
        }
        .month-grid-cell {
            text-align: center;
            vertical-align: top;
            background-color: whitesmoke;
        }
        .month-grid {
            border-collapse: collapse;
            background-color: silver;
        }
        .month-grid th,
        .month-grid td {
            border: 1px solid #808080;
            padding: 2px;
        }
        .month-grid-header {
            background-color: #f0f0f0;
            text-align: center;
            font-size: small;
            font-weight: normal;
        }
        .month-sun {
            color: red;
        }
        .month-sat {
            color: green;
        }
        .month-day-cell {
            white-space: nowrap;
            vertical-align: top;
            background-color: ivory;
        }
        .month-holiday-cell {
            white-space: nowrap;
            vertical-align: top;
            background-color: pink;
        }
        .month-holiday-name {
            font-size: x-small;
            color: blue;
        }
        .mini-wrapper {
            width: 98%;
            border-collapse: separate;
            border-spacing: 1px;
            background-color: #99cccc;
        }
        .mini-wrapper > tbody > tr > td {
            padding: 6px;
            background-color: #cccccc;
            border: 1px solid #808080;
        }
        .mini-grid {
            width: 98%;
            border-collapse: separate;
            border-spacing: 1px;
            background-color: #eee9bf;
        }
        .mini-grid th,
        .mini-grid td {
            width: 12.5%;
            padding: 6px;
            border: 1px solid #808080;
            text-align: center;
            font-family: Verdana, Arial, Helvetica, sans-serif;
            font-size: small;
        }
        .mini-grid th,
        .mini-week-cell {
            background-color: #f0f0f0;
        }
        .mini-week-head {
            color: blue;
        }
        .mini-selected-day {
            color: red;
        }
    </style>
</head>
<body>
<div data-start="provider.appointmentMonth" data-settings="${carlos:forJsonAttribute(page.settings)}">
    <div id="fixedHeaderWrapper">
        <jsp:include page="mainMenu.jsp"/>

        <div id="jumpmenu" class="month-jump-menu">
            <table class="month-jump-table" role="presentation">
                <tr><td><p><fmt:message key="provider.appointmentprovideradminmonth.msgDateFormat"/></p></td></tr>
                <tr><td><p><fmt:message key="provider.appointmentprovideradminmonth.msgDateDays"/></p></td></tr>
                <tr><td><p><fmt:message key="provider.appointmentprovideradminmonth.msgDateWeeks"/></p></td></tr>
                <tr><td><p><fmt:message key="provider.appointmentprovideradminmonth.msgDateMonths"/></p></td></tr>
            </table>
        </div>

        <table id="monthScheduleNavigation" role="presentation">
            <tr class="month-nav-row">
                <td class="month-nav-col">
                    <a href="${carlos:forHtmlAttribute(page.prevMonthUrl)}">
                        <span class="fa-solid fa-backward-step" title="${carlos:forHtmlAttribute(page.prevMonthTitle)}"></span>&nbsp;&nbsp;
                    </a>
                    <strong><span class="title"><carlos:encode value="${page.strYear}"/>-<carlos:encode value="${page.strMonth}"/></span></strong>
                    <a href="${carlos:forHtmlAttribute(page.nextMonthUrl)}">
                        <span class="fa-solid fa-forward-step" title="${carlos:forHtmlAttribute(page.nextMonthTitle)}"></span>
                    </a>
                    |
                    <u><a href="${carlos:forHtmlAttribute(page.viewAllUrl)}"
                          title="<fmt:message key='provider.appointmentProviderAdminDay.viewAllProv'/>"><fmt:message key="provider.appointmentProviderAdminDay.viewAll"/></a></u>
                    | <a href="${carlos:forHtmlAttribute(page.todayUrl)}"
                         title="<fmt:message key='provider.appointmentProviderAdminDay.viewDaySched'/>"><fmt:message key="global.today"/></a>
                    | <span style="color:#333"><fmt:message key="provider.appointmentprovideradminmonth.btnMonth"/></span>
                </td>
                <td class="month-nav-center"><carlos:encode value="${page.monthTitle}"/></td>
                <td class="month-nav-right">
                    <form method="post" name="jumptodate" class="month-jump-form"
                          action="${carlos:forHtmlAttribute(page.jumpAction)}"
                          data-on-submit="month.jumpToDate">
                        <input type="text" name="year" value="${carlos:forHtmlAttribute(page.strYear)}" size="4" maxlength="4" aria-label="Year">-
                        <input type="text" name="month" value="${carlos:forHtmlAttribute(page.strMonth)}" size="2" maxlength="2" aria-label="Month">-
                        <input type="text" name="day" value="${carlos:forHtmlAttribute(page.strDay)}" size="2" maxlength="2" aria-label="Day">
                        <input type="hidden" name="view" value="${carlos:forHtmlAttribute(page.view)}">
                        <input type="hidden" name="curProvider" value="${carlos:forHtmlAttribute(page.curProvider)}">
                        <input type="hidden" name="curProviderName" value="${carlos:forHtmlAttribute(page.curProviderName)}">
                        <input type="hidden" name="displaymode" value="day">
                        <input type="hidden" name="dboperation" value="searchappointmentday">
                        <input type="hidden" name="Go" value="">
                        <input type="submit" value="<fmt:message key='provider.appointmentprovideradminmonth.btnGo'/>">
                    </form>

                    <c:if test="${page.multisites}">
                    <select id="site" name="site" data-on-change="month.selectSite"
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

                    <select name="provider_no" data-on-change="month.selectProvider"
                            aria-label="<fmt:message key='provider.appointmentprovideradminmonth.formAllProviders'/>">
                        <option value="all"<c:if test="${page.allProvidersSelected}"> selected="selected"</c:if>><fmt:message key="provider.appointmentprovideradminmonth.formAllProviders"/></option>
                        <c:forEach items="${page.groupOptions}" var="grp">
                        <option value="${carlos:forHtmlAttribute(grp.value)}"<c:if test="${grp.selected}"> selected="selected"</c:if>><carlos:encode value="${grp.label}"/></option>
                        </c:forEach>
                        <c:forEach items="${page.providerOptions}" var="provOpt">
                        <option value="${carlos:forHtmlAttribute(provOpt.providerNo)}"<c:if test="${provOpt.selected}"> selected="selected"</c:if>><carlos:encode value="${provOpt.label}"/></option>
                        </c:forEach>
                    </select>
                </td>
            </tr>
        </table>
    </div>

    <table id="monthScheduleTable" role="presentation">
        <tr>
            <td>
                <table role="presentation">
                    <tr>
                        <td class="month-grid-cell" colspan="3">
                            <table class="month-grid">
                                <thead>
                                <tr class="month-grid-header">
                                    <th scope="col" class="month-sun" style="width:14.2%"><fmt:message key="provider.appointmentprovideradminmonth.msgSun"/></th>
                                    <th scope="col" style="width:14.3%"><fmt:message key="provider.appointmentprovideradminmonth.msgMon"/></th>
                                    <th scope="col" style="width:14.3%"><fmt:message key="provider.appointmentprovideradminmonth.msgTue"/></th>
                                    <th scope="col" style="width:14.3%"><fmt:message key="provider.appointmentprovideradminmonth.msgWed"/></th>
                                    <th scope="col" style="width:14.3%"><fmt:message key="provider.appointmentprovideradminmonth.msgThu"/></th>
                                    <th scope="col" style="width:14.3%"><fmt:message key="provider.appointmentprovideradminmonth.msgFri"/></th>
                                    <th scope="col" class="month-sat" style="width:14.2%"><fmt:message key="provider.appointmentprovideradminmonth.msgSat"/></th>
                                </tr>
                                </thead>
                                <tbody>
                                <c:forEach items="${page.weeks}" var="week">
                                <tr>
                                    <c:forEach items="${week.days}" var="day">
                                    <c:choose>
                                        <c:when test="${day.blank}">
                                            <td></td>
                                        </c:when>
                                        <c:otherwise>
                                            <td class="${day.holiday ? 'month-holiday-cell' : 'month-day-cell'}">
                                                <a href="${carlos:forHtmlAttribute(day.dayUrl)}">
                                                    <span class="date">&nbsp;<carlos:encode value="${day.dayOfMonth}"/></span>
                                                    <c:if test="${day.holiday}"><span class="month-holiday-name"><carlos:encode value="${day.holidayName}"/></span></c:if>
                                                    <c:forEach items="${day.entries}" var="entry">
                                                    <br><span class="datepname">&nbsp;<carlos:encode value="${entry.providerShortName}"/></span><span class="datephour"><carlos:encode value="${entry.hour}"/></span>
                                                    <c:if test="${entry.showSiteBadge}"><span style="background-color:${carlos:forCssString(entry.siteBgColor)}"><carlos:encode value="${entry.siteShortName}"/></span></c:if>
                                                    </c:forEach>
                                                </a>
                                            </td>
                                        </c:otherwise>
                                    </c:choose>
                                    </c:forEach>
                                </tr>
                                </c:forEach>
                                </tbody>
                            </table>

                            <table class="mini-wrapper" role="presentation">
                                <tr>
                                    <td>
                                        <strong>
                                            <a href="${carlos:forHtmlAttribute(page.lastMonth.navUrl)}" title="${carlos:forHtmlAttribute(page.lastMonth.navTitle)}">
                                                &nbsp;&nbsp;<span class="fa-solid fa-backward-step" title="${carlos:forHtmlAttribute(page.lastMonth.navTitle)}"></span>
                                                <fmt:message key="provider.appointmentprovideradminmonth.btnLastMonth"/>
                                            </a>
                                            &nbsp;&nbsp;&nbsp;<carlos:encode value="${page.lastMonth.heading}"/>
                                        </strong>
                                        <table class="mini-grid">
                                            <thead>
                                            <tr>
                                                <th scope="col" class="mini-week-head"><fmt:message key="provider.appointmentprovideradminmonth.msgWeek"/></th>
                                                <th scope="col" class="month-sun"><fmt:message key="provider.appointmentprovideradminmonth.msgSun"/></th>
                                                <th scope="col"><fmt:message key="provider.appointmentprovideradminmonth.msgMon"/></th>
                                                <th scope="col"><fmt:message key="provider.appointmentprovideradminmonth.msgTue"/></th>
                                                <th scope="col"><fmt:message key="provider.appointmentprovideradminmonth.msgWed"/></th>
                                                <th scope="col"><fmt:message key="provider.appointmentprovideradminmonth.msgThu"/></th>
                                                <th scope="col"><fmt:message key="provider.appointmentprovideradminmonth.msgFri"/></th>
                                                <th scope="col" class="month-sat"><fmt:message key="provider.appointmentprovideradminmonth.msgSat"/></th>
                                            </tr>
                                            </thead>
                                            <tbody>
                                            <c:forEach items="${page.lastMonth.weeks}" var="mWeek">
                                            <tr>
                                                <td class="mini-week-cell">
                                                    <c:choose>
                                                        <c:when test="${not empty mWeek.weekHref}"><a href="${carlos:forHtmlAttribute(mWeek.weekHref)}"><carlos:encode value="${mWeek.weekIndex}"/></a></c:when>
                                                        <c:otherwise><carlos:encode value="${mWeek.weekIndex}"/></c:otherwise>
                                                    </c:choose>
                                                </td>
                                                <c:forEach items="${mWeek.days}" var="mDay">
                                                <c:choose>
                                                    <c:when test="${mDay.blank}"><td></td></c:when>
                                                    <c:when test="${mDay.selectedDay}"><td><a href="${carlos:forHtmlAttribute(mDay.dayUrl)}"><span class="specialtxt mini-selected-day"><carlos:encode value="${mDay.dayOfMonth}"/></span></a></td></c:when>
                                                    <c:otherwise><td><a href="${carlos:forHtmlAttribute(mDay.dayUrl)}"><carlos:encode value="${mDay.dayOfMonth}"/></a></td></c:otherwise>
                                                </c:choose>
                                                </c:forEach>
                                            </tr>
                                            </c:forEach>
                                            </tbody>
                                        </table>
                                    </td>
                                    <td style="text-align:right">
                                        <strong><carlos:encode value="${page.nextMonth.heading}"/></strong>
                                        <a href="${carlos:forHtmlAttribute(page.nextMonth.navUrl)}" title="${carlos:forHtmlAttribute(page.nextMonth.navTitle)}">
                                            &nbsp;&nbsp;&nbsp;<fmt:message key="provider.appointmentprovideradminmonth.btnNextMonth"/>
                                            <span class="fa-solid fa-forward-step" title="${carlos:forHtmlAttribute(page.nextMonth.navTitle)}"></span>
                                        </a>
                                        <table class="mini-grid">
                                            <thead>
                                            <tr>
                                                <th scope="col" class="mini-week-head"><fmt:message key="provider.appointmentprovideradminmonth.msgWeek"/></th>
                                                <th scope="col" class="month-sun"><fmt:message key="provider.appointmentprovideradminmonth.msgSun"/></th>
                                                <th scope="col"><fmt:message key="provider.appointmentprovideradminmonth.msgMon"/></th>
                                                <th scope="col"><fmt:message key="provider.appointmentprovideradminmonth.msgTue"/></th>
                                                <th scope="col"><fmt:message key="provider.appointmentprovideradminmonth.msgWed"/></th>
                                                <th scope="col"><fmt:message key="provider.appointmentprovideradminmonth.msgThu"/></th>
                                                <th scope="col"><fmt:message key="provider.appointmentprovideradminmonth.msgFri"/></th>
                                                <th scope="col" class="month-sat"><fmt:message key="provider.appointmentprovideradminmonth.msgSat"/></th>
                                            </tr>
                                            </thead>
                                            <tbody>
                                            <c:forEach items="${page.nextMonth.weeks}" var="mWeek">
                                            <tr>
                                                <td class="mini-week-cell">
                                                    <c:choose>
                                                        <c:when test="${not empty mWeek.weekHref}"><a href="${carlos:forHtmlAttribute(mWeek.weekHref)}"><carlos:encode value="${mWeek.weekIndex}"/></a></c:when>
                                                        <c:otherwise><carlos:encode value="${mWeek.weekIndex}"/></c:otherwise>
                                                    </c:choose>
                                                </td>
                                                <c:forEach items="${mWeek.days}" var="mDay">
                                                <c:choose>
                                                    <c:when test="${mDay.blank}"><td></td></c:when>
                                                    <c:when test="${mDay.selectedDay}"><td><a href="${carlos:forHtmlAttribute(mDay.dayUrl)}"><span class="specialtxt mini-selected-day"><carlos:encode value="${mDay.dayOfMonth}"/></span></a></td></c:when>
                                                    <c:otherwise><td><a href="${carlos:forHtmlAttribute(mDay.dayUrl)}"><carlos:encode value="${mDay.dayOfMonth}"/></a></td></c:otherwise>
                                                </c:choose>
                                                </c:forEach>
                                            </tr>
                                            </c:forEach>
                                            </tbody>
                                        </table>
                                    </td>
                                </tr>
                            </table>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
    </table>
</div>
</body>
</html>

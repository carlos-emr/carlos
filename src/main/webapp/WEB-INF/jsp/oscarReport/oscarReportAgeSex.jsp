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

    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%--
    oscarReportAgeSex.jsp
    Purpose: Age-Sex distribution report over the latest copied patient cohort.
    Data (from AgeSexReportController):
    - page (AgeSexReportViewModel): filters, active providers, 20 age-band rows, totals,
      and missing date-joined count when a date range is applied.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.btnPrint" var="printLabel"/>
<fmt:message key="oscarReport.oscarReportAgeSex.btnCreate" var="createLabel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8"/>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="oscarReport.oscarReportAgeSex.title"/></title>
        <carlos:stylesheet href="/oscarReport/oscarReport.css"/>
        <carlos:stylesheet href="/share/css/extractedFromPages.css" media="all"/>
        <carlos:stylesheet href="/css/report/ageSexReport.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/report/ageSexReport.js" defer="defer"/>
    </head>

    <body class="age-sex-body">
    <table class="age-sex-banner">
        <tr>
            <td width="10%">
                <input type="button" name="print" value="${carlos:forHtmlAttribute(printLabel)}"
                       data-on-click="print-page">
            </td>
            <td class="age-sex-banner-title">
                <fmt:message key="oscarReport.oscarReportAgeSex.msgOscarReport"/>
            </td>
        </tr>
    </table>

    <form name="serviceform" method="get" action="${pageContext.request.contextPath}/oscarReport/ViewOscarReportAgeSex">
        <table class="age-sex-filter-table">
            <tr>
                <td colspan="3" class="age-sex-center">
                    <strong><fmt:message key="oscarReport.oscarReportAgeSex.msgAgeSexRep"/></strong>
                </td>
            </tr>
            <tr>
                <td width="40%" class="age-sex-right">
                    <input type="radio" name="reportAction" value="RO"
                           <c:if test="${page.reportAction eq 'RO'}">checked</c:if>>
                    <fmt:message key="oscarReport.oscarReportAgeSex.formRostered"/>
                    <input type="radio" name="reportAction" value="NR"
                           <c:if test="${page.reportAction eq 'NR'}">checked</c:if>>
                    <fmt:message key="oscarReport.oscarReportAgeSex.formNotRostered"/>
                    <input type="radio" name="reportAction" value="TO"
                           <c:if test="${page.reportAction eq 'TO'}">checked</c:if>>
                    <fmt:message key="oscarReport.oscarReportAgeSex.formTotal"/>
                </td>
                <td width="40%" class="age-sex-center">
                    <strong><fmt:message key="oscarReport.oscarReportAgeSex.formSelectProvider"/></strong>
                    <select name="providerview">
                        <option value="" <c:if test="${page.allProvidersSelected}">selected</c:if>>-------<fmt:message key="oscarReport.oscarReportAgeSex.formSelectProvider"/> ----------</option>
                        <c:forEach var="provider" items="${page.providers}">
                            <option value="${carlos:forHtmlAttribute(provider.providerNo)}"
                                    <c:if test="${provider.selected}">selected</c:if>>${carlos:forHtmlContent(provider.lastName)},${carlos:forHtmlContent(provider.firstName)}</option>
                        </c:forEach>
                    </select>
                </td>
                <td width="20%">
                    <input type="submit" name="Submit" value="${carlos:forHtmlAttribute(createLabel)}">
                </td>
            </tr>
            <tr>
                <td width="50%">
                    <strong><fmt:message key="oscarReport.oscarReportAgeSex.msgServiceDate"/></strong>
                    &nbsp;&nbsp;
                    <a href="${pageContext.request.contextPath}/billing/CA/ON/ViewBillingCalendarPopup?type=admission&amp;year=${carlos:forUriComponent(page.curYear)}&amp;month=${carlos:forUriComponent(page.curMonth)}"
                       data-on-click="report.ageSex.openCalendar"
                       data-calendar-url="${pageContext.request.contextPath}/billing/CA/ON/ViewBillingCalendarPopup?type=admission&amp;year=${carlos:forUriComponent(page.curYear)}&amp;month=${carlos:forUriComponent(page.curMonth)}"><fmt:message key="oscarReport.oscarReportAgeSex.btnBegin"/>:</a>
                    <input type="text" name="xml_vdate" value="${carlos:forHtmlAttribute(page.xmlVdate)}">
                </td>
                <td colspan="2">
                    <a href="${pageContext.request.contextPath}/billing/CA/ON/ViewBillingCalendarPopup?type=end&amp;year=${carlos:forUriComponent(page.curYear)}&amp;month=${carlos:forUriComponent(page.curMonth)}"
                       data-on-click="report.ageSex.openCalendar"
                       data-calendar-url="${pageContext.request.contextPath}/billing/CA/ON/ViewBillingCalendarPopup?type=end&amp;year=${carlos:forUriComponent(page.curYear)}&amp;month=${carlos:forUriComponent(page.curMonth)}"><fmt:message key="oscarReport.oscarReportAgeSex.btnEnd"/>:</a>
                    <input type="text" name="xml_appointment_date" value="${carlos:forHtmlAttribute(page.xmlAppointmentDate)}">
                </td>
            </tr>
        </table>
    </form>

    <c:choose>
        <c:when test="${empty page.reportAction}">
            <p>&nbsp;</p>
        </c:when>
        <c:when test="${page.unreadableDate}">
            <p role="alert"><fmt:message key="oscarReport.oscarReportAgeSex.msgDateNotRead"/></p>
        </c:when>
        <c:otherwise>
            <pre><fmt:message key="oscarReport.oscarReportAgeSex.msgDate"/>: ${carlos:forHtmlContent(page.reportDate)} <fmt:message key="oscarReport.oscarReportAgeSex.msgUnit"/>: ${carlos:forHtmlContent(page.clinic)} <fmt:message key="oscarReport.oscarReportAgeSex.msgPhysician"/>: ${carlos:forHtmlContent(page.providerview)}</pre>
            <table class="age-sex-table">
                <tr class="age-sex-header-row">
                    <td class="age-sex-center"><fmt:message key="oscarReport.oscarReportAgeSex_noroster.msgAge"/></td>
                    <td colspan="12" class="age-sex-center">---------------------------<fmt:message key="oscarReport.oscarReportAgeSex_noroster.msgFemale"/>---------------------------------</td>
                    <td class="age-sex-center"></td>
                    <td colspan="12" class="age-sex-center">----------------------------<fmt:message key="oscarReport.oscarReportAgeSex_noroster.msgMale"/>----------------------------------</td>
                    <td colspan="2" class="age-sex-center">---<fmt:message key="oscarReport.oscarReportAgeSex_noroster.msgTotal"/> ---</td>
                </tr>
                <tr class="age-sex-header-row">
                    <td width="10%" class="age-sex-center"><fmt:message key="oscarReport.oscarReportAgeSex_noroster.msgGroup"/></td>
                    <td width="8%" class="age-sex-right">####</td>
                    <td width="8%" class="age-sex-right">%%%%</td>
                    <td width="2%" class="age-sex-center">+</td>
                    <td width="2%" class="age-sex-center">9</td>
                    <td width="2%" class="age-sex-center">8</td>
                    <td width="2%" class="age-sex-center">7</td>
                    <td width="2%" class="age-sex-center">6</td>
                    <td width="2%" class="age-sex-center">5</td>
                    <td width="2%" class="age-sex-center">4</td>
                    <td width="2%" class="age-sex-center">3</td>
                    <td width="2%" class="age-sex-center">2</td>
                    <td width="2%" class="age-sex-center">1</td>
                    <td width="2%" class="age-sex-center">0</td>
                    <td width="2%" class="age-sex-center">1</td>
                    <td width="2%" class="age-sex-center">2</td>
                    <td width="2%" class="age-sex-center">3</td>
                    <td width="2%" class="age-sex-center">4</td>
                    <td width="2%" class="age-sex-center">5</td>
                    <td width="2%" class="age-sex-center">6</td>
                    <td width="2%" class="age-sex-center">7</td>
                    <td width="2%" class="age-sex-center">8</td>
                    <td width="2%" class="age-sex-center">9</td>
                    <td width="2%" class="age-sex-center">+</td>
                    <td width="8%" class="age-sex-right">%%%%</td>
                    <td width="8%" class="age-sex-right">####</td>
                    <td width="8%" class="age-sex-right">####</td>
                    <td width="8%" class="age-sex-right">%%%%</td>
                </tr>
                <c:forEach var="row" items="${page.rows}">
                    <tr>
                        <td class="age-sex-center">${carlos:forHtmlContent(row.label)}</td>
                        <td class="age-sex-right">${carlos:forHtmlContent(row.femaleCount)}</td>
                        <td class="age-sex-right">${carlos:forHtmlContent(row.femalePercent)}</td>
                        <c:forEach var="filled" items="${row.femaleBar}">
                            <c:choose>
                                <c:when test="${filled}">
                                    <td class="age-sex-bar-female">F</td>
                                </c:when>
                                <c:otherwise>
                                    <td class="age-sex-center"></td>
                                </c:otherwise>
                            </c:choose>
                        </c:forEach>
                        <td class="age-sex-bar-divider">|</td>
                        <c:forEach var="filled" items="${row.maleBar}">
                            <c:choose>
                                <c:when test="${filled}">
                                    <td class="age-sex-bar-male">M</td>
                                </c:when>
                                <c:otherwise>
                                    <td class="age-sex-center"></td>
                                </c:otherwise>
                            </c:choose>
                        </c:forEach>
                        <td class="age-sex-right">${carlos:forHtmlContent(row.malePercent)}</td>
                        <td class="age-sex-right">${carlos:forHtmlContent(row.maleCount)}</td>
                        <td class="age-sex-right">${carlos:forHtmlContent(row.lineTotal)}</td>
                        <td class="age-sex-right">${carlos:forHtmlContent(row.linePercent)}</td>
                    </tr>
                </c:forEach>
                <tr class="age-sex-header-row">
                    <td width="10%" class="age-sex-center"><fmt:message key="oscarReport.oscarReportAgeSex_noroster.msgTotal"/></td>
                    <td width="8%" class="age-sex-right">${carlos:forHtmlContent(page.totalFemale)}</td>
                    <td width="8%" class="age-sex-right">${carlos:forHtmlContent(page.totalFemalePercent)}</td>
                    <td width="2%"></td>
                    <td width="2%"></td>
                    <td width="2%"></td>
                    <td width="2%"></td>
                    <td width="2%"></td>
                    <td width="2%"></td>
                    <td width="2%"></td>
                    <td width="2%"></td>
                    <td width="2%"></td>
                    <td width="2%"></td>
                    <td width="2%"></td>
                    <td width="2%"></td>
                    <td width="2%"></td>
                    <td width="2%"></td>
                    <td width="2%"></td>
                    <td width="2%"></td>
                    <td width="2%"></td>
                    <td width="2%"></td>
                    <td width="2%"></td>
                    <td width="2%"></td>
                    <td width="2%"></td>
                    <td width="8%" class="age-sex-right">${carlos:forHtmlContent(page.totalMalePercent)}</td>
                    <td width="8%" class="age-sex-right">${carlos:forHtmlContent(page.totalMale)}</td>
                    <td width="8%" class="age-sex-right">${carlos:forHtmlContent(page.grandTotal)}</td>
                    <td width="8%" class="age-sex-right">${carlos:forHtmlContent(page.grandTotalPercent)}</td>
                </tr>
            </table>
            <c:if test="${page.showWithoutDateJoined}">
                <fmt:message key="oscarReport.oscarReportAgeSex.msgWithoutDateJoined" var="withoutDateJoinedMsg">
                    <fmt:param value="${page.withoutDateJoined}"/>
                </fmt:message>
                <p id="withoutDateJoined">${carlos:forHtmlContent(withoutDateJoinedMsg)}</p>
            </c:if>
        </c:otherwise>
    </c:choose>

    </body>
</html>

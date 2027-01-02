<%--

    Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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

    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%--
  Page role: asks which filters of a configured report apply, and runs the report as a page or as a file.
  Attributes: report; filters, its active filters in their order; calendarLang, allowlisted calendar script filename.
  Legacy raw inline filter JavaScript execution has been removed so the page enforces strict scriptPolicy (CSP).
  @since 2027-01-01
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <title><fmt:message key="report.reportList.title"/></title>
        <carlos:stylesheet href="/web.css"/>
        <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <c:choose>
            <c:when test="${calendarLang eq 'calendar-fr.js'}">
                <carlos:script src="/share/calendar/lang/calendar-fr.js" defer="defer"/>
            </c:when>
            <c:when test="${calendarLang eq 'calendar-es.js'}">
                <carlos:script src="/share/calendar/lang/calendar-es.js" defer="defer"/>
            </c:when>
            <c:when test="${calendarLang eq 'calendar-pl.js'}">
                <carlos:script src="/share/calendar/lang/calendar-pl.js" defer="defer"/>
            </c:when>
            <c:when test="${calendarLang eq 'calendar-pt.js'}">
                <carlos:script src="/share/calendar/lang/calendar-pt.js" defer="defer"/>
            </c:when>
            <c:otherwise>
                <carlos:script src="/share/calendar/lang/calendar-en.js" defer="defer"/>
            </c:otherwise>
        </c:choose>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/report/reportPopup.js" defer="defer"/>
    </head>
    <body bgcolor="ivory" topmargin="0" leftmargin="0" rightmargin="0" data-start="report.popup">
    <br>
    <center>
        <table border="1" cellpadding="0" cellspacing="0" width="80%">
            <tr bgcolor="#CCFFFF">
                <th>${carlos:forHtmlContent(report.reportName)}</th>
            </tr>
        </table>
    </center>
    <table border="0" cellpadding="0" cellspacing="0" width="100%">
        <tr bgcolor="#CCCCFF">
            <td><fmt:message key="report.reportList.limitTo"/></td>
            <td width="10%" align="right" nowrap><a href="${pageContext.request.contextPath}/report/ViewReportFormRecord"><fmt:message key="report.reportList.backToReportList"/></a>
                | <a href="${pageContext.request.contextPath}/report/ViewReportFormConfig?id=${carlos:forUriComponent(report.id)}"><fmt:message key="report.reportList.configuration"/></a></td>
        </tr>
    </table>
    <form method="post" name="baseurl" action="${pageContext.request.contextPath}/report/ViewReportResult">
        <input type="hidden" name="id" value="${carlos:forHtmlAttribute(report.id)}">
        <table width="100%" border="0" cellspacing="2" cellpadding="2">
            <c:forEach var="filter" items="${filters}" varStatus="row">
                <tr bgcolor="${row.index % 2 == 0 ? '#EEEEFF' : ''}">
                    <td align="right" width="20%"><input type="checkbox" name="filter_${carlos:forHtmlAttribute(filter.orderNo)}"${filter.orderNo == 1 ? ' checked' : ''}></td>
                    <td>${carlos:forHtmlContent(filter.description)}</td>
                </tr>
            </c:forEach>
            <tr bgcolor="silver">
                <td colspan="2" align="center"><button type="submit"><fmt:message key="report.reportList.reportHtml"/></button>
                    | <button type="submit" formaction="${pageContext.request.contextPath}/report/ReportResultExportCsv"><fmt:message key="report.reportList.reportCsv"/></button></td>
            </tr>
        </table>
    </form>
    </body>
</html>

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
  Attributes: report; filters, its active filters in their order.
  The script of a filter is part of the report's configuration. It is written as it is stored, and finds the fields of the
  form by the name of the form, "baseurl", or by their own ids.
--%>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_report,_admin.reporting" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_report&type=_admin.reporting");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<html>
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script src="${pageContext.request.contextPath}/js/global.js"></script>
        <title><fmt:message key="report.reportList.title"/></title>
        <link rel="stylesheet" href="${pageContext.request.contextPath}/web.css" type="text/css">
        <link rel="stylesheet" type="text/css" media="all" href="${pageContext.request.contextPath}/share/calendar/calendar.css" title="win2k-cold-1"/>
        <script src="${pageContext.request.contextPath}/share/calendar/calendar.js"></script>
        <script src="${pageContext.request.contextPath}/share/calendar/lang/<fmt:message key="global.javascript.calendar"/>"></script>
        <script src="${pageContext.request.contextPath}/share/calendar/calendar-setup.js"></script>
    </head>
    <body bgcolor="ivory" onload="window.focus()" topmargin="0" leftmargin="0" rightmargin="0">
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
                | <a href="${pageContext.request.contextPath}/report/ViewReportFormConfig?id=${report.id}"><fmt:message key="report.reportList.configuration"/></a></td>
        </tr>
    </table>
    <form method="post" name="baseurl" action="${pageContext.request.contextPath}/report/ViewReportResult">
        <input type="hidden" name="id" value="${report.id}">
        <table width="100%" border="0" cellspacing="2" cellpadding="2">
            <c:forEach var="filter" items="${filters}" varStatus="row">
                <tr bgcolor="${row.index % 2 == 0 ? '#EEEEFF' : ''}">
                    <td align="right" width="20%"><input type="checkbox" name="filter_${filter.orderNo}"${filter.orderNo == 1 ? ' checked' : ''}></td>
                    <td>${carlos:forHtmlContent(filter.description)}</td>
                </tr>
            </c:forEach>
            <tr bgcolor="silver">
                <td colspan="2" align="center"><button type="submit"><fmt:message key="report.reportList.reportHtml"/></button>
                    | <button type="submit" formaction="${pageContext.request.contextPath}/report/ReportResultExportCsv"><fmt:message key="report.reportList.reportCsv"/></button></td>
            </tr>
        </table>
    </form>
    <script>
        <c:forEach var="filter" items="${filters}">${filter.javascript}
        </c:forEach>
    </script>
    </body>
</html>

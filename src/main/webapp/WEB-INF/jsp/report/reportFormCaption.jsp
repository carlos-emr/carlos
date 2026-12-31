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
  Page role: gives the fields of a table their captions for the configured reports.
  Attributes: report, the one to go back to; tableName; fields, each with name and caption.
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
        <title><fmt:message key="report.reportFormCaption.title"/></title>
        <link rel="stylesheet" href="${pageContext.request.contextPath}/web.css" type="text/css">
    </head>
    <body bgcolor="ivory" onload="window.focus()" topmargin="0" leftmargin="0" rightmargin="0">
    <table border="0" cellpadding="0" cellspacing="0" width="100%">
        <tr bgcolor="#CCCCFF">
            <td>${carlos:forHtmlContent(report.reportName)} <fmt:message key="report.reportFormCaption.heading"/></td>
            <td width="10%" align="right" nowrap><a
                    href="${pageContext.request.contextPath}/report/${tableName == 'demographic' ? 'ViewReportFormDemoConfig' : 'ViewReportFormConfig'}?id=${report.id}&amp;tableName=${carlos:forUriComponent(tableName)}"><fmt:message key="report.reportFormCaption.backToConfiguration"/></a></td>
        </tr>
    </table>
    <table width="70%" border="0" cellspacing="1" cellpadding="2">
        <c:forEach var="field" items="${fields}" varStatus="row">
            <tr bgcolor="${not empty field.caption ? 'gold' : row.index % 2 == 0 ? '#EEEEFF' : ''}">
                <td width="50%"><input type="text" name="caption" form="caption${row.index}" size="36"
                                       value="${carlos:forHtmlAttribute(field.caption)}"/></td>
                <td width="30%" nowrap>${carlos:forHtmlContent(field.name)}</td>
                <td align="center">
                    <form id="caption${row.index}" method="post" action="${pageContext.request.contextPath}/report/ReportFormCaptionSave">
                        <input type="hidden" name="id" value="${report.id}">
                        <input type="hidden" name="tableName" value="${carlos:forHtmlAttribute(tableName)}">
                        <input type="hidden" name="name" value="${carlos:forHtmlAttribute(field.name)}">
                        <input type="submit" value="<fmt:message key="${empty field.caption ? 'global.btnAdd' : 'report.reportFormCaption.button.update'}"/>"/>
                    </form>
                </td>
            </tr>
        </c:forEach>
    </table>
    </body>
</html>

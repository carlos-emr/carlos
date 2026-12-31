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
  Page role: the list of the configured reports, or of the deleted ones.
  Attributes: reports; deletedReports, whether they are the deleted ones.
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
        <title><c:if test="${deletedReports}"><fmt:message key="report.reportList.deleted"/> </c:if><fmt:message key="report.reportList.title"/></title>
        <link rel="stylesheet" href="${pageContext.request.contextPath}/web.css" type="text/css">
        <fmt:message key="report.reportList.confirm${deletedReports ? 'Restore' : 'Delete'}" var="question"/>
        <fmt:message key="report.reportList.validName" var="validName"/>
        <script>
            function confirmChange() {
                return confirm("${carlos:forJavaScript(question)}");
            }

            function checkName(form) {
                if (form.elements.namedItem("name").value.length < 2) {
                    alert("${carlos:forJavaScript(validName)}");
                    return false;
                }
                return true;
            }

            function goPage(id) {
                self.location.href = "${pageContext.request.contextPath}/report/ViewReportFilter?id=" + id;
            }
        </script>
    </head>
    <body bgcolor="ivory" onload="window.focus()" topmargin="0" leftmargin="0" rightmargin="0">
    <br>
    <center>
        <table border="1" cellpadding="0" cellspacing="0" width="80%">
            <tr bgcolor="#CCFFFF">
                <th><fmt:message key="report.reportList.title"/></th>
            </tr>
        </table>
    </center>
    <table border="0" cellpadding="0" cellspacing="0" width="100%">
        <tr bgcolor="#CCCCFF">
            <td align="right"><c:choose>
                <c:when test="${deletedReports}"><a href="${pageContext.request.contextPath}/report/ViewReportFormRecord"><fmt:message key="report.reportList.linkReportList"/></a></c:when>
                <c:otherwise><a href="${pageContext.request.contextPath}/report/ViewReportFormRecord?undelete=true"><fmt:message key="report.reportList.linkDeletedReportList"/></a></c:otherwise>
            </c:choose></td>
        </tr>
    </table>
    <table width="100%" border="0" cellspacing="2" cellpadding="2">
        <c:forEach var="item" items="${reports}" varStatus="row">
            <c:set var="colour" value="${row.index % 2 == 0 ? '#EEEEFF' : ''}"/>
            <tr bgcolor="${colour}">
                <td align="right"><b>${row.count}</b></td>
                <td onmouseover="this.style.cursor='pointer';this.style.backgroundColor='pink';"
                    onmouseout="this.style.backgroundColor='${colour}';"
                    onclick="goPage('${carlos:forJavaScriptAttribute(item.id)}')">${carlos:forHtmlContent(item.reportName)}</td>
                <td width="5%" align="right">
                    <form method="post" action="${pageContext.request.contextPath}/report/${deletedReports ? 'ReportFormRecordRestore' : 'ReportFormRecordDelete'}"
                          onsubmit="return confirmChange();">
                        <input type="hidden" name="id" value="${item.id}">
                        <input type="submit" value="<fmt:message key="report.reportList.${deletedReports ? 'btnRestore' : 'btnDelete'}"/>">
                    </form>
                </td>
            </tr>
        </c:forEach>
    </table>

    <hr>
    <p><fmt:message key="report.reportList.addNewReport"/></p>
    <form method="post" action="${pageContext.request.contextPath}/report/ReportFormRecordAdd" onsubmit="return checkName(this);">
        <input type="text" name="name" value="" size="60"/>
        <input type="submit" value="<fmt:message key="report.reportList.btnAdd"/>"/>
    </form>

    </body>
</html>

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
  Page role: puts the fields of a configured report into another order.
  Attributes: report; tableName, the table of the form to go back to; savedAs, the name under which the fields are stored;
  configuredFields in their order.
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
        <title><fmt:message key="report.reportFormOrder.title"/></title>
        <link rel="stylesheet" href="${pageContext.request.contextPath}/web.css" type="text/css">
        <fmt:message key="report.reportFormOrder.alertOneSelection" var="alertOneSelection"/>
        <fmt:message key="report.reportFormOrder.alertMoreThanOneSelection" var="alertMoreThanOneSelection"/>
        <script>
            function selectedFields() {
                return document.querySelectorAll('input[name="nameSelected"]:checked').length;
            }

            function checkSelection() {
                if (selectedFields() !== 1) {
                    alert('${carlos:forJavaScript(alertOneSelection)}');
                    return false;
                }
                return true;
            }

            function onSelection(box, index) {
                if (box.checked && selectedFields() > 1) {
                    alert('${carlos:forJavaScript(alertMoreThanOneSelection)}');
                    box.checked = false;
                }
                box.closest('tr').className = box.checked ? 'trSelected' : index % 2 === 0 ? 'trOdd' : 'trEven';
            }
        </script>
    </head>
    <body bgcolor="ivory" onload="window.focus()" topmargin="0" leftmargin="0" rightmargin="0">
    <table border="0" cellpadding="0" cellspacing="0" width="100%">
        <tr bgcolor="#CCCCFF">
            <td>${carlos:forHtmlContent(report.reportName)} <fmt:message key="report.reportFormOrder.heading"/></td>
            <td width="10%" align="right" nowrap><a href="${pageContext.request.contextPath}/report/ViewReportFormConfig?id=${report.id}&amp;tableName=${carlos:forUriComponent(tableName)}"><fmt:message key="report.reportFormOrder.backToConfiguration"/></a></td>
        </tr>
    </table>
    <form method="post" action="${pageContext.request.contextPath}/report/ReportFormOrderMove" onsubmit="return checkSelection()">
        <input type="hidden" name="id" value="${report.id}"/>
        <input type="hidden" name="save" value="${carlos:forHtmlAttribute(savedAs)}">
        <input type="hidden" name="tableName" value="${carlos:forHtmlAttribute(tableName)}"/>
        <table width="70%" border="0" cellspacing="1" cellpadding="2">
            <c:forEach var="field" items="${configuredFields}" varStatus="row">
                <tr class="${row.index % 2 == 0 ? 'trOdd' : 'trEven'}">
                    <td width="20%" align="right"><input type="checkbox" name="nameSelected" value="${field.id}"
                                                         onclick="onSelection(this, ${row.index});"/></td>
                    <td width="30%" nowrap><span title="${carlos:forHtmlAttribute(field.name)}">${carlos:forHtmlContent(field.caption)}</span></td>
                    <td align="center"><button type="submit" name="target" value="${field.id}"><fmt:message key="report.reportFormOrder.button.moveHere"/></button></td>
                </tr>
            </c:forEach>
        </table>
    </form>
    </body>
</html>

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
  Page role: chooses the fields of an encounter form that a configured report shows.
  Attributes: report; tableName, the table of the form, or empty with forms, the forms to choose from; availableFields, the
  fields of the table, and configuredFields, those of the report.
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
        <title><fmt:message key="report.reportFormConfig.title"/></title>
        <link rel="stylesheet" href="${pageContext.request.contextPath}/web.css" type="text/css">
    </head>
    <body bgcolor="ivory" onload="window.focus()" topmargin="0" leftmargin="0" rightmargin="0">
    <table border="0" cellpadding="0" cellspacing="0" width="100%">
        <tr bgcolor="#CCCCFF">
            <td>${carlos:forHtmlContent(report.reportName)} <fmt:message key="report.reportFormConfig.heading"/></td>
            <td width="10%" align="right" nowrap><a href="${pageContext.request.contextPath}/report/ViewReportFilter?id=${report.id}"><fmt:message key="report.reportFormConfig.backToReport"/></a></td>
        </tr>
    </table>
    <form method="post" action="${pageContext.request.contextPath}/report/ReportFormConfigSelectTable">
        <input type="hidden" name="id" value="${report.id}">
        <input type="hidden" name="tableName" value="${carlos:forHtmlAttribute(tableName)}">
        <table width="100%" border="1" cellspacing="0" cellpadding="2">
            <c:if test="${not empty forms}">
                <tr>
                    <td colspan="3" align="center"><font color="red"><fmt:message key="report.reportFormConfig.msgSelectFormFirst"/></font>
                        <select name="selTable">
                            <c:forEach var="form" items="${forms}">
                                <option value="${carlos:forHtmlAttribute(form.formTable)}">${carlos:forHtmlContent(form.formName)}</option>
                            </c:forEach>
                        </select> <button type="submit"><fmt:message key="report.reportFormConfig.button.go"/></button></td>
                </tr>
            </c:if>
            <tr bgcolor="#EEEEFF">
                <td align="center" width="45%"><fmt:message key="report.reportFormConfig.label.form"/> | <a
                        href="${pageContext.request.contextPath}/report/ViewReportFormDemoConfig?id=${report.id}"><fmt:message key="report.reportFormConfig.label.patientProfile"/></a> <br/>
                    <select size="28" name="selField">
                        <c:forEach var="field" items="${availableFields}">
                            <option value="${carlos:forHtmlAttribute(field.name)}">${carlos:forHtmlContent(field.caption)} |${carlos:forHtmlContent(field.name)}</option>
                        </c:forEach>
                    </select> <br>
                    <a href="${pageContext.request.contextPath}/report/ViewReportFormCaption?id=${report.id}&amp;tableName=${carlos:forUriComponent(tableName)}"><fmt:message key="report.reportFormConfig.linkAddCaption"/></a></td>
                <td align="center" width="20%" nowrap valign="top">
                    <fmt:message key="report.reportFormConfig.label.fields"/> | <fmt:message key="report.reportFormConfig.label.selected"/> <br>
                    <br>
                    ==<button type="submit" formaction="${pageContext.request.contextPath}/report/ReportFormConfigAddField"><fmt:message key="global.btnAdd"/></button>=&gt;&gt; <br>
                    <br>
                    &lt;&lt;=<button type="submit" formaction="${pageContext.request.contextPath}/report/ReportFormConfigDeleteField"><fmt:message key="global.btnDelete"/></button>==
                </td>
                <td width="45%" align="center">
                    <select size="28" name="selConfig">
                        <c:forEach var="field" items="${configuredFields}">
                            <option value="${field.id}">${carlos:forHtmlContent(field.caption)} |${carlos:forHtmlContent(field.name)}</option>
                        </c:forEach>
                    </select> <br>
                    <a href="${pageContext.request.contextPath}/report/ViewReportFormOrder?id=${report.id}&amp;tableName=${carlos:forUriComponent(tableName)}"><fmt:message key="report.reportFormConfig.linkChangeOrder"/></a></td>
            </tr>
        </table>
    </form>
    </body>
</html>

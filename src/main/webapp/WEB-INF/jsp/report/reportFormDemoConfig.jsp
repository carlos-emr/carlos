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
  Page role: chooses the fields of the patient that a configured report shows.
  Attributes: report; tableName, the table of the patients; availableFields, its fields, and configuredFields, those of the
  report.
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
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/report/reportPopup.js" defer="defer"/>
        <title><fmt:message key="report.reportFormDemoConfig.title"/></title>
        <carlos:stylesheet href="/web.css"/>
    </head>
    <body bgcolor="ivory" topmargin="0" leftmargin="0" rightmargin="0" data-start="report.popup">
    <table border="0" cellpadding="0" cellspacing="0" width="100%">
        <tr bgcolor="#CCCCFF">
            <td>${carlos:forHtmlContent(report.reportName)} <fmt:message key="report.reportFormDemoConfig.heading"/></td>
            <td width="10%" align="right" nowrap><a href="${pageContext.request.contextPath}/report/ViewReportFilter?id=${carlos:forUriComponent(report.id)}"><fmt:message key="report.reportFormDemoConfig.backToReport"/></a></td>
        </tr>
    </table>
    <form method="post" action="${pageContext.request.contextPath}/report/ReportFormDemoConfigAddField">
        <input type="hidden" name="id" value="${carlos:forHtmlAttribute(report.id)}">
        <table width="100%" border="1" cellspacing="0" cellpadding="2">
            <tr bgcolor="#EEEEFF">
                <td align="center" width="45%"><a
                        href="${pageContext.request.contextPath}/report/ViewReportFormConfig?id=${carlos:forUriComponent(report.id)}"><fmt:message key="report.reportFormDemoConfig.label.form"/></a> | <fmt:message key="report.reportFormDemoConfig.label.patientProfile"/> <br/>
                    <select size="28" name="selField">
                        <c:forEach var="field" items="${availableFields}">
                            <option value="${carlos:forHtmlAttribute(field.name)}">${carlos:forHtmlContent(field.caption)} |${carlos:forHtmlContent(field.name)}</option>
                        </c:forEach>
                    </select> <br>
                    <a href="${pageContext.request.contextPath}/report/ViewReportFormCaption?id=${carlos:forUriComponent(report.id)}&amp;tableName=${carlos:forUriComponent(tableName)}"><fmt:message key="report.reportFormDemoConfig.linkAddCaption"/></a></td>
                <td align="center" width="20%" nowrap valign="top">
                    <fmt:message key="report.reportFormDemoConfig.label.fields"/> | <fmt:message key="report.reportFormDemoConfig.label.selected"/> <br>
                    <br>
                    ==<button type="submit" formaction="${pageContext.request.contextPath}/report/ReportFormDemoConfigAddField"><fmt:message key="global.btnAdd"/></button>=&gt;&gt; <br>
                    <br>
                    &lt;&lt;=<button type="submit" formaction="${pageContext.request.contextPath}/report/ReportFormDemoConfigDeleteField"><fmt:message key="global.btnDelete"/></button>==
                </td>
                <td width="45%" align="center">
                    <select size="28" name="selConfig">
                        <c:forEach var="field" items="${configuredFields}">
                            <option value="${carlos:forHtmlAttribute(field.id)}">${carlos:forHtmlContent(field.caption)} |${carlos:forHtmlContent(field.name)}</option>
                        </c:forEach>
                    </select> <br>
                    <fmt:message key="report.reportFormDemoConfig.linkChangeOrder"/></td>
            </tr>
        </table>
    </form>
    </body>
</html>

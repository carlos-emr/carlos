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
        <carlos:script src="/js/report/reportFormOrder.js" defer="defer"/>
        <title><fmt:message key="report.reportFormOrder.title"/></title>
        <carlos:stylesheet href="/web.css"/>
    </head>
    <body bgcolor="ivory" topmargin="0" leftmargin="0" rightmargin="0" data-start="report.popup">
    <fmt:message key="report.reportFormOrder.alertOneSelection" var="alertOneSelection"/>
    <fmt:message key="report.reportFormOrder.alertMoreThanOneSelection" var="alertMoreThanOneSelection"/>
    <table border="0" cellpadding="0" cellspacing="0" width="100%">
        <tr bgcolor="#CCCCFF">
            <td>${carlos:forHtmlContent(report.reportName)} <fmt:message key="report.reportFormOrder.heading"/></td>
            <td width="10%" align="right" nowrap><a href="${pageContext.request.contextPath}/report/ViewReportFormConfig?id=${carlos:forUriComponent(report.id)}&amp;tableName=${carlos:forUriComponent(tableName)}"><fmt:message key="report.reportFormOrder.backToConfiguration"/></a></td>
        </tr>
    </table>
    <form method="post" action="${pageContext.request.contextPath}/report/ReportFormOrderMove"
          data-on-submit="report.formOrder.checkSelection"
          data-alert-one="${carlos:forHtmlAttribute(alertOneSelection)}"
          data-alert-more="${carlos:forHtmlAttribute(alertMoreThanOneSelection)}">
        <input type="hidden" name="id" value="${carlos:forHtmlAttribute(report.id)}"/>
        <input type="hidden" name="save" value="${carlos:forHtmlAttribute(savedAs)}">
        <input type="hidden" name="tableName" value="${carlos:forHtmlAttribute(tableName)}"/>
        <table width="70%" border="0" cellspacing="1" cellpadding="2">
            <c:forEach var="field" items="${configuredFields}" varStatus="row">
                <tr class="${row.index % 2 == 0 ? 'trOdd' : 'trEven'}">
                    <td width="20%" align="right"><input type="checkbox" name="nameSelected"
                                                         value="${carlos:forHtmlAttribute(field.id)}"
                                                         data-on-click="report.formOrder.select"
                                                         data-row-index="${row.index}"/></td>
                    <td width="30%" nowrap><span title="${carlos:forHtmlAttribute(field.name)}">${carlos:forHtmlContent(field.caption)}</span></td>
                    <td align="center"><button type="submit" name="target" value="${carlos:forHtmlAttribute(field.id)}"><fmt:message key="report.reportFormOrder.button.moveHere"/></button></td>
                </tr>
            </c:forEach>
        </table>
    </form>
    </body>
</html>

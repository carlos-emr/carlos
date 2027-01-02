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
        <carlos:script src="/js/report/reportFormRecord.js" defer="defer"/>
        <title><c:if test="${deletedReports}"><fmt:message key="report.reportList.deleted"/> </c:if><fmt:message key="report.reportList.title"/></title>
        <carlos:stylesheet href="/web.css"/>
        <carlos:stylesheet href="/css/report/reportFormRecord.css"/>
    </head>
    <body bgcolor="ivory" topmargin="0" leftmargin="0" rightmargin="0" data-start="report.popup">
    <fmt:message key="report.reportList.confirm${deletedReports ? 'Restore' : 'Delete'}" var="confirmQuestion"/>
    <fmt:message key="report.reportList.validName" var="validNameMessage"/>
    <fmt:message key="report.reportList.${deletedReports ? 'btnRestore' : 'btnDelete'}" var="rowActionLabel"/>
    <fmt:message key="report.reportList.btnAdd" var="addReportLabel"/>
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
            <tr bgcolor="${row.index % 2 == 0 ? '#EEEEFF' : ''}">
                <td align="right"><b>${row.count}</b></td>
                <td class="report-record-link"
                    data-on-click="report.formRecord.open"
                    data-href="${pageContext.request.contextPath}/report/ViewReportFilter?id=${carlos:forUriComponent(item.id)}">${carlos:forHtmlContent(item.reportName)}</td>
                <td width="5%" align="right">
                    <form method="post"
                          action="${pageContext.request.contextPath}/report/${deletedReports ? 'ReportFormRecordRestore' : 'ReportFormRecordDelete'}"
                          data-on-submit="report.formRecord.confirmChange"
                          data-confirm-message="${carlos:forHtmlAttribute(confirmQuestion)}">
                        <input type="hidden" name="id" value="${carlos:forHtmlAttribute(item.id)}">
                        <input type="submit" value="${carlos:forHtmlAttribute(rowActionLabel)}">
                    </form>
                </td>
            </tr>
        </c:forEach>
    </table>

    <hr>
    <p><fmt:message key="report.reportList.addNewReport"/></p>
    <form method="post" action="${pageContext.request.contextPath}/report/ReportFormRecordAdd"
          data-on-submit="report.formRecord.checkName"
          data-valid-name-message="${carlos:forHtmlAttribute(validNameMessage)}">
        <input type="text" name="name" value="" size="60"/>
        <input type="submit" value="${carlos:forHtmlAttribute(addReportLabel)}"/>
    </form>

    </body>
</html>

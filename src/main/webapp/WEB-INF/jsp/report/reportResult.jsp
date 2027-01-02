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
  Page role: shows the rows of a configured report.
  Attributes: report; result, with the captions of the columns and the values of each row.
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
        <title><fmt:message key="report.reportList.title"/></title>
        <carlos:stylesheet href="/web.css"/>
        <%@ include file="/WEB-INF/jsp/common/carlosTableAssets.jspf" %>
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
            <td align="right" nowrap><a href="${pageContext.request.contextPath}/report/ViewReportFilter?id=${carlos:forUriComponent(report.id)}"><fmt:message key="report.reportList.backToFilter"/></a></td>
        </tr>
    </table>
    <hr>
    <table border="0" cellpadding="1" cellspacing="1" width="100%" data-carlos-table class="carlos-sort-arrows tabular_list">
        <thead>
        <tr bgcolor="#66CCCC">
            <c:forEach var="caption" items="${result.captions}">
                <th scope="col"><span data-table-sort>${carlos:forHtmlContent(caption)}</span></th>
            </c:forEach>
        </tr>
        </thead>
        <tbody>
        <c:forEach var="values" items="${result.rows}" varStatus="row">
            <tr bgcolor="${row.index % 2 == 0 ? '#EEEEFF' : '#DDDDFF'}">
                <c:forEach var="value" items="${values}">
                    <c:set var="key" value="${carlos:reportSortKey(value)}"/>
                    <td data-sort-type="${carlos:forHtmlAttribute(key.type)}" data-sort-value="${carlos:forHtmlAttribute(key.value)}">${carlos:forHtmlContent(value)}&nbsp;</td>
                </c:forEach>
            </tr>
        </c:forEach>
        </tbody>
    </table>
    </body>
</html>

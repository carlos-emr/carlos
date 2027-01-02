<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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

    This software was written for the
    Department of Family Medicine
    McMaster University
    Hamilton
    Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%--
    Displays paginated historical eChart versions prepared by ChartHistoryController.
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
    <title><fmt:message key="encounter.echartHistory.title"/></title>
    <carlos:stylesheet href="/web.css"/>
</head>
<body bgproperties="fixed" topmargin="0" leftmargin="0" rightmargin="0" data-start="report.popup">
<fmt:message key="encounter.echartHistory.buttonPrint" var="btnPrintLabel"/>
<fmt:message key="encounter.echartHistory.buttonExit" var="btnExitLabel"/>
<p><strong><fmt:message key="encounter.historicalChart.title"/></strong><br/>
    <fmt:message key="encounter.historicalChart.notice"/>
</p>
<table border="0" cellspacing="0" cellpadding="0" width="100%">
    <tr bgcolor="#CCCCFF">
        <th align="center" nowrap><font face="Helvetica"><fmt:message key="encounter.echartHistory.title"/></font></th>
        <th width="10%" nowrap>
            <input type="button" name="Button" value="${carlos:forHtmlAttribute(btnPrintLabel)}" data-on-click="print-page">
            <input type="button" name="Button" value="${carlos:forHtmlAttribute(btnExitLabel)}" data-on-click="close-window">
        </th>
    </tr>
</table>

<table width="480" border="0" cellspacing="1" cellpadding="0">
    <tr>
        <td></td>
        <td align="right"></td>
    </tr>
</table>
<table width="100%" border="0" bgcolor="#ffffff" cellspacing="1" cellpadding="2">
    <tr bgcolor="#CCCCFF" align="center">
        <th><b><fmt:message key="encounter.echartHistory.apptDate"/></b></th>
        <th width="50%"><b><fmt:message key="encounter.echartHistory.reason"/></b></th>
        <th><fmt:message key="encounter.echartHistory.provider"/></th>
    </tr>
    <c:forEach var="row" items="${page.rows}">
        <tr bgcolor="${carlos:forHtmlAttribute(row.rowColor)}">
            <td align="center">
                <a href="${pageContext.request.contextPath}/encounter/ViewEcharthistoryprint?echartid=${carlos:forUriComponent(row.id)}&amp;demographic_no=${carlos:forUriComponent(page.demographicNo)}"><carlos:encode value="${row.timestampText}"/></a>
            </td>
            <td><carlos:encode value="${row.subject}"/></td>
            <td><carlos:encode value="${row.providerName}"/></td>
        </tr>
    </c:forEach>
</table>
<br>
<center>
    <c:if test="${page.hasPrev}">
        <a href="${pageContext.request.contextPath}/report/ViewReportecharthistory?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;limit1=${carlos:forUriComponent(page.prevOffset)}&amp;limit2=${carlos:forUriComponent(page.pageSize)}&amp;splitectsize=${carlos:forUriComponent(page.splitSize)}"><fmt:message key="encounter.echartHistory.lastPage"/></a> |
    </c:if>
    <c:if test="${page.hasNext}">
        <a href="${pageContext.request.contextPath}/report/ViewReportecharthistory?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;limit1=${carlos:forUriComponent(page.nextOffset)}&amp;limit2=${carlos:forUriComponent(page.pageSize)}&amp;splitectsize=${carlos:forUriComponent(page.splitSize)}"><fmt:message key="encounter.echartHistory.nextPage"/></a>
    </c:if>
</center>
</body>
</html>

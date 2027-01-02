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
    Read-only EDB list report rendered from EdbListReportViewModel prepared by ReportPageController.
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
    <title><fmt:message key="report.reportedblist.title"/></title>
    <carlos:stylesheet href="/css/receptionistapptstyle.css"/>
</head>
<body topmargin="0" leftmargin="0" rightmargin="0">
<fmt:message key="global.btnPrint" var="btnPrintLabel"/>
<fmt:message key="global.btnCancel" var="btnCancelLabel"/>

<table border="0" cellspacing="0" cellpadding="0" width="100%">
    <tr bgcolor="#486ebd">
        <th align="center"><font face="Helvetica" color="#FFFFFF"><fmt:message key="report.reportedblist.header.list"/></font></th>
        <th align="right" width="10%" nowrap>
            <input type="button" name="Button" value="${carlos:forHtmlAttribute(btnPrintLabel)}" data-on-click="print-page">
            <input type="button" name="Button" value="${carlos:forHtmlAttribute(btnCancelLabel)}" data-on-click="close-window">
        </th>
    </tr>
</table>

<center>
    <table width="100%" border="1" bgcolor="#ffffff" cellspacing="0" cellpadding="1">
        <tr bgcolor="silver">
            <th>&nbsp;</th>
            <th align="center"><b>#</b></th>
            <th align="center" width="10%" nowrap><b><fmt:message key="report.reportedblist.header.edb"/></b></th>
            <th align="center" width="30%"><b><fmt:message key="report.reportedblist.header.patientName"/></b></th>
            <th align="center" width="5%"><b><fmt:message key="report.reportedblist.header.age"/></b></th>
            <th align="center" width="5%"><b><fmt:message key="report.reportedblist.header.gravida"/></b></th>
            <th align="center" width="10%"><b><fmt:message key="report.reportedblist.header.term"/></b></th>
            <th align="center" width="30%"><b><fmt:message key="report.reportedblist.header.phone"/></b></th>
            <th align="center"><b><fmt:message key="report.reportedblist.header.provider"/></b></th>
        </tr>
        <c:forEach var="row" items="${page.rows}">
            <tr bgcolor="${carlos:forHtmlAttribute(row.rowColor)}">
                <td align="center"><carlos:encode value="${row.rowNumber}"/></td>
                <td align="center" nowrap><carlos:encode value="${row.edb}"/></td>
                <td><carlos:encode value="${row.demoName}"/></td>
                <td><carlos:encode value="${row.age}"/></td>
                <td><carlos:encode value="${row.gravida}"/></td>
                <td><carlos:encode value="${row.term}"/></td>
                <td nowrap><carlos:encode value="${row.phone}"/></td>
                <td><carlos:encode value="${row.providerName}"/></td>
            </tr>
        </c:forEach>
    </table>
</center>
<center><br>
    <c:if test="${page.hasLastPage}">
        <a href="${pageContext.request.contextPath}/report/ViewReportedblist?startDate=${carlos:forUriComponent(page.startDate)}&amp;endDate=${carlos:forUriComponent(page.endDate)}&amp;limit1=${carlos:forUriComponent(page.lastPageOffset)}&amp;limit2=${carlos:forUriComponent(page.pageSize)}"><fmt:message key="report.reportedblist.lastPage"/></a> |
    </c:if>
    <c:if test="${page.hasNextPage}">
        <a href="${pageContext.request.contextPath}/report/ViewReportedblist?startDate=${carlos:forUriComponent(page.startDate)}&amp;endDate=${carlos:forUriComponent(page.endDate)}&amp;limit1=${carlos:forUriComponent(page.nextPageOffset)}&amp;limit2=${carlos:forUriComponent(page.pageSize)}"><fmt:message key="report.reportedblist.nextPage"/></a>
    </c:if>
</center>
</body>
</html>

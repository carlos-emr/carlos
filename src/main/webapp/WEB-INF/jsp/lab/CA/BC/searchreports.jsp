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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${ctx}/images/favicon.ico"/>
    <title>CARLOS PathNET - Search Lab Reports</title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/share/css/oscar.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/lab/pathNetSearchReports.js" defer="defer"/>
</head>
<body>
<form action="${ctx}/lab/CA/BC/ViewSearchReports" method="post">
    <table class="DarkBG" style="width:100%;" role="presentation">
        <tr>
            <td style="height:40px; width:25px;"></td>
            <td class="align-left" style="width:50%; color:#4D4D4D;">
                <strong><span style="font-size:large;">CARLOS</span><span style="font-size:medium;">PathNET - Search Lab Reports</span></strong>
            </td>
            <td class="Text align-right">
                <a href="${ctx}/lab/CA/BC/ViewIndex">Patient Linking</a>&nbsp;
            </td>
        </tr>
    </table>
    <table style="width:100%;" role="presentation">
        <tr style="background-color:#E6E6E6;">
            <td class="Text"><label for="provider_no">Provider No</label></td>
            <td class="Text"><label for="start">Start Date</label></td>
            <td class="Text"><label for="end">End Date</label></td>
            <td>&nbsp;</td>
        </tr>
        <tr>
            <td class="Text">
                <select name="provider_no" id="provider_no" size="1">
                    <c:forEach items="${page.providers}" var="opt">
                        <option value="${carlos:forHtmlAttribute(opt.value)}"${opt.selected ? ' selected' : ''}><carlos:encode value="${opt.label}"/></option>
                    </c:forEach>
                </select>
            </td>
            <td class="Text"><input id="start" name="start" value="${carlos:forHtmlAttribute(page.start)}"/></td>
            <td class="Text"><input id="end" name="end" value="${carlos:forHtmlAttribute(page.end)}"/></td>
            <td class="Text"><input type="submit" name="cmd_search" value="Search"/></td>
        </tr>
    </table>
</form>

<table style="width:100%;">
    <thead>
    <tr>
        <th scope="col" class="Header no-wrap"><a href="${carlos:forHtmlAttribute(page.sortLabIdUrl)}">Lab Id</a></th>
        <th scope="col" class="Header no-wrap"><a href="${carlos:forHtmlAttribute(page.sortPatientNameUrl)}">Patient Name</a></th>
        <th scope="col" class="Header no-wrap"><a href="${carlos:forHtmlAttribute(page.sortOrderingProviderUrl)}">Ordering Provider</a></th>
        <th scope="col" class="Header no-wrap"><a href="${carlos:forHtmlAttribute(page.sortCopiesToUrl)}">Result Copies To</a></th>
        <th scope="col" class="Header no-wrap"><a href="${carlos:forHtmlAttribute(page.sortStatusUrl)}">Status</a></th>
        <th scope="col" class="Header no-wrap"><a href="${carlos:forHtmlAttribute(page.sortSignedOnUrl)}">Signed</a></th>
        <th scope="col" class="Header no-wrap"><a href="${carlos:forHtmlAttribute(page.sortSigningProviderUrl)}">Signing Provider</a></th>
        <th scope="col" class="Header no-wrap"><a href="${carlos:forHtmlAttribute(page.sortDateReceivedUrl)}">Date Received</a></th>
    </tr>
    </thead>
    <tbody>
    <c:forEach items="${page.rows}" var="row">
        <tr class="${row.odd ? 'LightBG' : 'WhiteBG'}">
            <td class="Text">
                <a href="${carlos:forHtmlAttribute(page.reportBaseUrl)}?pid=${carlos:forUriComponent(row.pid)}"
                   data-on-click="lab.pathNetSearch.openReport"
                   data-report-url="${carlos:forHtmlAttribute(page.reportBaseUrl)}?pid=${carlos:forUriComponent(row.pid)}"><carlos:encode value="${row.pid}"/></a>
            </td>
            <td class="Text no-wrap"><carlos:encode value="${row.patientName}"/></td>
            <td class="Text no-wrap">
                <c:forEach items="${row.orderingProviders}" var="line" varStatus="status">
                    <c:if test="${status.index gt 0}">,<br/></c:if><carlos:encode value="${line}"/>
                </c:forEach>
            </td>
            <td class="Text">
                <c:forEach items="${row.copiesTo}" var="line" varStatus="status">
                    <c:if test="${status.index gt 0}">,<br/></c:if><carlos:encode value="${line}"/>
                </c:forEach>
            </td>
            <td class="Text no-wrap"><carlos:encode value="${row.statusLabel}"/></td>
            <td class="Text no-wrap"><carlos:encode value="${row.signedDate}"/></td>
            <td class="Text no-wrap">
                <c:choose>
                    <c:when test="${empty row.signingProvider}">&nbsp;</c:when>
                    <c:otherwise><carlos:encode value="${row.signingProvider}"/></c:otherwise>
                </c:choose>
            </td>
            <td class="Text no-wrap"><carlos:encode value="${row.dateReceived}"/></td>
        </tr>
    </c:forEach>
    </tbody>
</table>
</body>
</html>

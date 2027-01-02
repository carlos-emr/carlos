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
    Displays active RH workflow records and workflow help links.
    Features: workflow listing and About/License windows within the application context.
    Model attribute: page (WorkFlowListViewModel).
    Authentication is enforced by WorkFlowListController; each row links its patient.
    @since 2026-09-19
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>WorkFlow</title>
    <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/"/>
    <carlos:stylesheet href="/share/css/OscarStandardLayout.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <%@ include file="/WEB-INF/jsp/common/carlosTableAssets.jspf" %>
</head>
<body class="BodyStyle" vlink="#0000FF">
<table class="MainTable" id="scrollNumber1" name="encounterTable">
    <tr class="MainTableTopRow">
        <td class="MainTableTopRowLeftColumn" width="100">workFlow</td>
        <td class="MainTableTopRowRightColumn">
            <table class="TopStatusBar">
                <tr>
                    <td><carlos:encode value="${page.headerName}"/></td>
                    <td>&nbsp;</td>
                    <td style="text-align: right"><a
                            href="${pageContext.request.contextPath}/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a> | <a
                            href="${pageContext.request.contextPath}/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a></td>
                </tr>
            </table>
        </td>
    </tr>
    <tr>
        <td class="MainTableLeftColumn" valign="top">&nbsp;</td>
        <td valign="top" class="MainTableRightColumn">
            <c:choose>
                <c:when test="${page.hasActiveRows}">
                    <c:if test="${page.restrictedPatientsOmitted}">
                        <div class="alert alert-warning" role="status" id="restrictedPatientsOmitted">
                            <fmt:message key="report.msgRestrictedPatientsOmitted"/>
                        </div>
                    </c:if>
                    <table data-carlos-table class="carlos-sort-arrows tabular_list results" id="results_table">
                        <thead>
                        <tr>
                            <th scope="col"><span data-table-sort>Type</span></th>
                            <th scope="col"><span data-table-sort>Create Date</span></th>
                            <th scope="col"><span data-table-sort>Demographic</span></th>
                            <th scope="col"><span data-table-sort>EDD</span></th>
                            <th scope="col"><span data-table-sort>State</span></th>
                            <th scope="col"><span data-table-sort>Weeks</span></th>
                            <th scope="col"><span data-table-sort>Next Appt</span></th>
                        </tr>
                        </thead>
                        <tbody>
                        <c:forEach items="${page.rows}" var="row">
                            <tr style="background-color: ${carlos:forHtmlAttribute(row.colour)}">
                                <td><a href="${carlos:forHtmlAttribute(row.workflowUrl)}" target="_blank" rel="noopener"><carlos:encode value="${row.workflowType}"/></a></td>
                                <td data-sort-type="date" data-sort-value="${carlos:forHtmlAttribute(row.createDateSortValue)}"><carlos:encode value="${row.createDateText}"/></td>
                                <td><c:choose><c:when test="${not empty row.masterFileUrl}"><a href="${carlos:forHtmlAttribute(row.masterFileUrl)}" data-on-click="open-window" data-window="master" data-window-size="1000x700" rel="noopener" title="Master File"><carlos:encode value="${row.lastName}"/>, <carlos:encode value="${row.firstName}"/></a></c:when><c:otherwise><carlos:encode value="${row.lastName}"/>, <carlos:encode value="${row.firstName}"/></c:otherwise></c:choose></td>
                                <td data-sort-type="date" data-sort-value="${carlos:forHtmlAttribute(row.completionDateSortValue)}"><carlos:encode value="${row.completionDateText}"/></td>
                                <td><carlos:encode value="${row.stateName}"/></td>
                                <td data-sort-type="number" data-sort-value="${carlos:forHtmlAttribute(row.gestationAge)}"><carlos:encode value="${row.gestationAge}"/></td>
                                <td data-sort-type="date" data-sort-value="${carlos:forHtmlAttribute(row.nextAppointmentSortValue)}"><carlos:encode value="${row.nextAppointment}"/></td>
                            </tr>
                        </c:forEach>
                        </tbody>
                    </table>
                </c:when>
                <c:otherwise>
                    <div>None in List</div>
                </c:otherwise>
            </c:choose>
        </td>
    </tr>
    <tr>
        <td class="MainTableBottomRowLeftColumn">&nbsp;</td>
        <td class="MainTableBottomRowRightColumn" valign="top">&nbsp;</td>
    </tr>
</table>
</body>
</html>

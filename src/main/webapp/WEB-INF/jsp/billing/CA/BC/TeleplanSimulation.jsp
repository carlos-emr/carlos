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
    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.admin.simulateSubFile2"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/BC/teleplanSimulation.js" defer="defer"/>

    <style>
        @media print {
            .noprint {
                display: none;
            }
        }

        .bodytext {
            font-family: Tahoma, Arial, Helvetica, sans-serif;
            font-size: 12px;
            font-style: normal;
            line-height: normal;
            font-weight: normal;
            font-variant: normal;
            text-transform: none;
            color: #003366;
            text-decoration: none;
        }
    </style>
</head>

<body>
<h3><fmt:message key="admin.admin.simulateSubFile2"/></h3>
<div class="container-fluid card card-body bg-body-tertiary noprint">

    <c:if test="${not empty page.error}"><carlos:encode value="${page.error}"/></c:if>

    <form action="${pageContext.request.contextPath}/billing/CA/BC/SimulateTeleplanFile"
          data-on-submit="billing.teleplan.simulate.checkSubmit"
          class="d-flex flex-wrap align-items-center gap-2">
        <label for="provider">Select provider</label>
        <select id="provider" name="providers">
            <option value="all">All Providers</option>
            <c:forEach items="${page.providers}" var="practitioner">
                <option value="${carlos:forHtmlAttribute(practitioner.ohipNo)}"<c:if test="${page.selectedProvider eq practitioner.ohipNo}"> selected</c:if>>
                    <carlos:encode value="${practitioner.lastName}"/>,<carlos:encode value="${practitioner.firstName}"/>
                </option>
            </c:forEach>
        </select>
        <label for="billingFrom"><fmt:message key="billing.bc.teleplan.billingFrom"/></label>
        <input id="billingFrom" type="date" name="xml_vdate" value="${carlos:forHtmlAttribute(page.fromDate)}">
        <label for="billingThrough"><fmt:message key="billing.bc.teleplan.billingThrough"/></label>
        <input id="billingThrough" type="date" name="xml_appointment_date" value="${carlos:forHtmlAttribute(page.throughDate)}">
        <input class="btn btn-primary" type="submit" name="Submit" value="Create Report">
    </form>

</div>

<c:if test="${page.hasReport}">
    <button class="btn noprint" type="button" value="Print" data-on-click="print-page"><i class="fa-solid fa-print"></i> Print
    </button>
    <c:choose>
        <c:when test="${not empty page.rows}">
            <table width="100%" border="0" cellspacing="0" cellpadding="0">
                <c:forEach items="${page.rows}" var="row">
                    <tr<c:if test="${not empty row.bgColor}"> bgcolor="${carlos:forHtmlAttribute(row.bgColor)}"</c:if>>
                        <c:forEach items="${row.cells}" var="cell">
                            <td<c:if test="${not empty cell.width}"> width="${carlos:forHtmlAttribute(cell.width)}"</c:if><c:if test="${not empty cell.align}"> align="${carlos:forHtmlAttribute(cell.align)}"</c:if><c:if test="${not empty cell.colspan}"> colspan="${carlos:forHtmlAttribute(cell.colspan)}"</c:if><c:if test="${not empty cell.cssClass}"> class="${carlos:forHtmlAttribute(cell.cssClass)}"</c:if><c:if test="${cell.dx3Padding}"> style="padding-right:0.75em"</c:if>>
                                <c:choose>
                                    <c:when test="${cell.hasLink()}">
                                        <a href="${pageContext.request.contextPath}/billing/CA/BC/${carlos:forHtmlAttribute(cell.linkPage)}?${carlos:forHtmlAttribute(cell.linkParam)}=${carlos:forUriComponent(cell.linkId)}"
                                           target="_blank"
                                           rel="noopener"
                                           data-on-click="open-window"
                                           data-window-size="900x600"><carlos:encode value="${cell.text}"/></a>
                                    </c:when>
                                    <c:when test="${cell.nbsp}">&nbsp;</c:when>
                                    <c:otherwise><carlos:encode value="${cell.text}"/></c:otherwise>
                                </c:choose>
                            </td>
                        </c:forEach>
                    </tr>
                </c:forEach>
            </table>
        </c:when>
        <c:when test="${not empty page.fallbackText}">
            <div><carlos:encode value="${page.fallbackText}"/></div>
        </c:when>
    </c:choose>
</c:if>

</body>
</html>

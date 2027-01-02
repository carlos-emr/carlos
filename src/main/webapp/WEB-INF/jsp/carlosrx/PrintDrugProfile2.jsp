<%--
    SPDX-License-Identifier: GPL-3.0-or-later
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
    Prints a medication summary for the authorised Rx patient. The show filter selects the profile
    and ids limits it to the selected medications. Includes patient and prescriber details.

    @since 2026-12-26
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1"/>
    <title><fmt:message key="carlosrx.print.profile"/></title>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:stylesheet href="/carlosrx/print/workspace.css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/carlosrx/js/rx-patient-context.js"
                   data-demographic-no="${page.demographicNo}"
                   data-chart-context="${page.chartContext}"/>
</head>
<body>
<div class="rx-person">
    <span>&#8478; <carlos:encode value="${page.surname}"/>, <carlos:encode value="${page.firstName}"/></span>
    <c:if test="${page.dobPresent}">
        <span><fmt:message key="RxPreview.msgDOB"/> <carlos:encode value="${page.dobText}"/></span>
    </c:if>
</div>
<header class="rx-title">
    <fmt:message key="carlosrx.print.profile"/>
    <button type="button" data-on-click="close-window"><fmt:message key="global.btnClose"/></button>
</header>
<main class="rx-workspace">
    <section class="rx-stage">
        <div class="rx-sheet">
            <table>
                <thead>
                <tr><th colspan="4">
                    <span><carlos:encode value="${page.printedDate}"/></span>
                    <carlos:encode value="${page.firstName}"/> <carlos:encode value="${page.surname}"/>
                    <c:if test="${page.dobPresent}">
                        &nbsp; <fmt:message key="RxPreview.msgDOB"/> <carlos:encode value="${page.dobText}"/>
                    </c:if>
                </th></tr>
                <tr><th colspan="4">
                    <fmt:message key="encounter.NavBar.Medications"/> &middot;
                    <c:choose>
                        <c:when test="${page.showAll}"><fmt:message key="SearchDrug.msgShowAll"/></c:when>
                        <c:otherwise><fmt:message key="SearchDrug.msgShowCurrent"/></c:otherwise>
                    </c:choose>
                    <c:if test="${page.selectionActive}">
                        &middot; <fmt:message key="carlosrx.print.selected"/>
                    </c:if>
                </th></tr>
                </thead>
                <tbody>
                <tr><td colspan="4" class="rx-summary">
                    <carlos:encode value="${page.address}"/> <carlos:encode value="${page.city}"/>
                    <carlos:encode value="${page.province}"/> <carlos:encode value="${page.postal}"/>
                    <br/><fmt:message key="SearchDrug.sexText"/> <carlos:encode value="${page.sex}"/>
                    &nbsp; <fmt:message key="report.reportactivepatientlist.msgHIN"/> <carlos:encode value="${page.hin}"/>
                    &nbsp; <fmt:message key="rourkeExport.user"/> <carlos:encode value="${page.userFirstName}"/> <carlos:encode value="${page.userLastName}"/>
                </td></tr>
                <c:if test="${not empty page.allergySummary}">
                    <tr><td colspan="4" class="rx-summary">
                        <b><fmt:message key="encounter.oscarConsultationRequest.consultationFormPrint.msgAllergies"/></b>
                        <carlos:encode value="${page.allergySummary}"/>
                    </td></tr>
                </c:if>
                <tr>
                    <th scope="col"><fmt:message key="SearchDrug.msgRxDate"/></th>
                    <th scope="col"><fmt:message key="SearchDrug.msgPrescription"/></th>
                    <th scope="col"><fmt:message key="chartspace.chartSpace.medLongTerm"/></th>
                    <th scope="col"><fmt:message key="dms.documentList.msgStatus"/></th>
                </tr>
                <c:forEach var="drug" items="${page.rows}">
                    <tr>
                        <td class="rx-date">
                            <c:choose>
                                <c:when test="${drug.startDateUnknown}"><fmt:message key="WriteScript.msgUnknown"/></c:when>
                                <c:otherwise><carlos:encode value="${drug.rxDateText}"/></c:otherwise>
                            </c:choose>
                        </td>
                        <td>
                            <c:choose>
                                <c:when test="${drug.linkable}">
                                    <a href="${pageContext.request.contextPath}/carlosrx/ViewStaticScript2?demographicNo=${carlos:forUriComponent(page.demographicNo)}&amp;regionalIdentifier=${carlos:forUriComponent(drug.regionalIdentifier)}&amp;cn=${carlos:forUriComponent(drug.customName)}&amp;bn=${carlos:forUriComponent(drug.brandName)}"><carlos:encode value="${drug.outline}"/></a>
                                </c:when>
                                <c:otherwise>
                                    <a><carlos:encode value="${drug.outline}"/></a>
                                </c:otherwise>
                            </c:choose>
                        </td>
                        <td class="rx-term"><c:if test="${drug.longTerm}"><fmt:message key="chartspace.chartSpace.medLongTerm"/></c:if></td>
                        <td>
                            <c:choose>
                                <c:when test="${drug.statusKind eq 'ARCHIVED'}"><fmt:message key="carlosrx.print.archived"/></c:when>
                                <c:when test="${drug.statusKind eq 'SUSPENDED'}"><fmt:message key="WriteScript.msgRxStatus.Suspended"/></c:when>
                                <c:when test="${drug.statusKind eq 'NEW'}"><fmt:message key="WriteScript.msgRxStatus.New"/></c:when>
                                <c:when test="${drug.statusKind eq 'CURRENT'}"><fmt:message key="SearchDrug.msgShowCurrent"/></c:when>
                                <c:when test="${drug.statusKind eq 'CURRENT_END_DATE'}"><fmt:message key="SearchDrug.msgShowCurrent"/> &middot; <fmt:message key="WriteScript.endDate"/></c:when>
                                <c:when test="${drug.statusKind eq 'HISTORICAL'}"><fmt:message key="SearchDrug.msgInactive"/></c:when>
                                <c:when test="${drug.statusKind eq 'INACTIVE'}"><fmt:message key="SearchDrug.msgInactive"/></c:when>
                                <c:when test="${drug.statusKind eq 'INACTIVE_END_DATE'}"><fmt:message key="SearchDrug.msgInactive"/> &middot; <fmt:message key="WriteScript.endDate"/></c:when>
                                <c:when test="${drug.statusKind eq 'UNKNOWN'}"><fmt:message key="WriteScript.msgUnknown"/></c:when>
                                <c:when test="${drug.statusKind eq 'DASH'}">&mdash;</c:when>
                                <c:when test="${drug.statusKind eq 'NO_DATE'}"><fmt:message key="carlosrx.print.noDate"/></c:when>
                                <c:otherwise><fmt:message key="carlosrx.print.until"/></c:otherwise>
                            </c:choose>
                            <c:if test="${not empty drug.statusDateText}">
                                <carlos:encode value="${drug.statusDateText}"/>
                            </c:if>
                        </td>
                    </tr>
                </c:forEach>
                <c:if test="${page.omittedSelection}">
                    <tr><td colspan="4" class="rx-summary" role="alert"><fmt:message key="carlosrx.print.omittedSelection"/></td></tr>
                </c:if>
                <c:if test="${page.rowsEmpty}">
                    <tr><td colspan="4"><fmt:message key="carlosrx.print.noDrugs"/></td></tr>
                </c:if>
                </tbody>
            </table>
        </div>
    </section>
    <aside>
        <div class="rx-switch">
            <c:url var="currentProfileUrl" value="/carlosrx/ViewPrintDrugProfile2">
                <c:param name="show" value="current"/>
                <c:param name="demographicNo" value="${page.demographicNo}"/>
                <c:if test="${page.rawIds != null}"><c:param name="ids" value="${page.rawIds}"/></c:if>
            </c:url>
            <c:url var="allProfileUrl" value="/carlosrx/ViewPrintDrugProfile2">
                <c:param name="show" value="all"/>
                <c:param name="demographicNo" value="${page.demographicNo}"/>
                <c:if test="${page.rawIds != null}"><c:param name="ids" value="${page.rawIds}"/></c:if>
            </c:url>
            <c:choose>
                <c:when test="${page.showAll}">
                    <a href="${carlos:forHtmlAttribute(currentProfileUrl)}"><fmt:message key="SearchDrug.msgShowCurrent"/></a>
                    <a href="${carlos:forHtmlAttribute(allProfileUrl)}" aria-current="page"><fmt:message key="SearchDrug.msgShowAll"/></a>
                </c:when>
                <c:otherwise>
                    <a href="${carlos:forHtmlAttribute(currentProfileUrl)}" aria-current="page"><fmt:message key="SearchDrug.msgShowCurrent"/></a>
                    <a href="${carlos:forHtmlAttribute(allProfileUrl)}"><fmt:message key="SearchDrug.msgShowAll"/></a>
                </c:otherwise>
            </c:choose>
        </div>
        <c:if test="${not page.selectionActive and not page.showAll}">
            <p><fmt:message key="carlosrx.print.doses"/></p>
        </c:if>
        <button type="button" class="primary" data-on-click="print-page"><fmt:message key="ViewScript.msgPrint"/></button>
        <button type="button" data-on-click="close-window"><fmt:message key="global.btnClose"/></button>
    </aside>
</main>
</body>
</html>

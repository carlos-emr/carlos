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
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${ctx}/images/favicon.ico"/>
    <title><fmt:message key="oscarMDS.segmentDisplay.title"/></title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/share/css/OscarStandardLayout.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/lab/labValuesGraph.js" defer="defer"/>
</head>
<body>
<table class="cell-spacing-0 cell-padding-0" style="width:100%;" role="presentation">
    <tr>
        <td class="valign-top">
            <table class="cell-spacing-0 cell-padding-3 cell-borders" style="width:100%; background-color:#9999CC;" role="presentation">
                <tr>
                    <td class="Cell align-center" style="width:66%;">
                        <div class="Field2"><fmt:message key="oscarMDS.segmentDisplay.formDetailResults"/></div>
                    </td>
                </tr>
                <tr>
                    <td class="bg-white valign-top">
                        <table class="cell-spacing-0 cell-padding-3" style="width:50%;" role="presentation">
                            <tr>
                                <td colspan="2" class="no-wrap">
                                    <div class="FieldData">
                                        <strong><fmt:message key="oscarMDS.segmentDisplay.formPatientName"/>: </strong>
                                        <carlos:encode value="${page.lastName}"/>, <carlos:encode value="${page.firstName}"/>
                                    </div>
                                </td>
                                <td colspan="2" class="no-wrap">
                                    <div class="FieldData no-wrap">
                                        <strong><fmt:message key="oscarMDS.segmentDisplay.formSex"/>: </strong>
                                        <carlos:encode value="${page.sex}"/>
                                    </div>
                                </td>
                            </tr>
                            <tr>
                                <td colspan="2" class="no-wrap">
                                    <div class="FieldData">
                                        <strong><fmt:message key="oscarMDS.segmentDisplay.formDateBirth"/>: </strong>
                                        <carlos:encode value="${page.dateOfBirth}"/>
                                    </div>
                                </td>
                                <td colspan="2" class="no-wrap">
                                    <div class="FieldData no-wrap">
                                        <strong><fmt:message key="oscarMDS.segmentDisplay.formAge"/>: </strong>
                                        <carlos:encode value="${page.age}"/>
                                    </div>
                                </td>
                            </tr>
                        </table>
                    </td>
                </tr>
            </table>

            <table class="cell-spacing-0 cell-padding-0" style="width:100%; background-color:#003399; page-break-inside:avoid;" role="presentation">
                <tr><td style="height:7px;">&nbsp;</td></tr>
                <tr><td style="height:7px;">&nbsp;</td></tr>
            </table>

            <div data-start="lab.graphRecovery" data-carlos-graph-recovery="true">
                <fmt:message key="clinical.graph.alt" var="graphAlt"/>
                <img id="measurementGraph" alt="${carlos:forHtmlAttribute(graphAlt)}"
                     src="${carlos:forHtmlAttribute(page.graphUrl)}"/>
                <p id="graphUnavailable" hidden role="alert">
                    <fmt:message key="clinical.graph.unavailable"/>
                    <button type="button" data-on-click="lab.retryGraph"><fmt:message key="clinical.graph.retry"/></button>
                </p>
            </div>

            <table class="MainTableBottomRowRightColumn cell-spacing-0 cell-padding-3"
                   style="width:100%; background-color:#003399;" role="presentation">
                <tr>
                    <td class="align-left">
                        <fmt:message key="global.btnClose" var="btnCloseLabel"/>
                        <fmt:message key="global.btnPrint" var="btnPrintLabel"/>
                        <input type="button" value=" ${carlos:forHtmlAttribute(btnCloseLabel)} " data-on-click="close-window"/>
                        <input type="button" value=" ${carlos:forHtmlAttribute(btnPrintLabel)} " data-on-click="print-page"/>
                    </td>
                </tr>
            </table>

            <c:if test="${page.medicationsAllowed}">
                <form action="${ctx}/lab/CA/ON/ViewLabValuesGraph" method="get">
                    <input type="hidden" name="labType" value="${carlos:forHtmlAttribute(page.labType)}"/>
                    <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
                    <input type="hidden" name="testName" value="${carlos:forHtmlAttribute(page.testName)}"/>
                    <input type="hidden" name="identifier" value="${carlos:forHtmlAttribute(page.identifier)}"/>
                    <ul>
                        <c:forEach items="${page.medications}" var="drug">
                            <li>
                                <label>
                                    <input type="checkbox" name="drug"
                                           value="${carlos:forHtmlAttribute(drug.regionalIdentifier)}"${drug.checked ? ' checked' : ''}/>
                                    <carlos:encode value="${drug.outline}"/>
                                </label>
                            </li>
                        </c:forEach>
                    </ul>
                    <input type="submit" value="Add Meds to Graph"/>
                </form>
            </c:if>
        </td>
    </tr>
</table>
</body>
</html>

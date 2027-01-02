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
    ImmunizationSetDisplay.jsp - Clinic Immunization Set Template Preview

    Model: page (CarlosImmunizationSetDisplayViewModel), assembled by
    ImmunizationSetViewModelAssembler via ImmunizationSetController.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
    <title><fmt:message key="encounter.immunization.config.immunizationSetDisplay.title"/></title>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:stylesheet href="/css/encounter/immunization.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/encounter/carlosImmunizationSet.js" defer="defer"/>
</head>
<body>
<div data-start="encounter.immunization.set.display"
     data-edit-base-url="${carlos:forHtmlAttribute(page.editBaseUrl())}"
     data-refused-label="Refused">
<form name="schedule">
    <h1><fmt:message key="encounter.immunization.config.immunizationSetDisplay.msgSet"/>: ${carlos:forHtmlContent(page.setName())}</h1>
    <table cellpadding="2" cellspacing="0" border="2px" rules="all" id="tblSet0" class="imm-set-table-display">
        <c:if test="${page.showHeaders()}">
            <tr>
                <td class="head">&nbsp;</td>
                <c:forEach var="colName" items="${page.columns()}">
                    <td class="head">${carlos:forHtmlContentWithBreakMarkers(colName)}&nbsp;</td>
                </c:forEach>
                <td class="head">Comments</td>
            </tr>
        </c:if>
        <c:forEach var="row" items="${page.rows()}">
            <tr>
                <c:choose>
                    <c:when test="${row.editableName()}">
                        <td class="head" id="${carlos:forHtmlAttribute(row.nameFieldId())}">
                            <span class="imm-full-width">&nbsp;</span>
                        </td>
                    </c:when>
                    <c:otherwise>
                        <td class="head">${carlos:forHtmlContent(row.name())}</td>
                    </c:otherwise>
                </c:choose>
                <c:forEach var="cell" items="${row.cells()}">
                    <c:choose>
                        <c:when test="${cell.present()}">
                            <td id="${carlos:forHtmlAttribute(cell.fieldId())}">
                                <span class="imm-full-width">
                                    <input type="hidden" id="${carlos:forHtmlAttribute(cell.fieldId())}_givenDate"
                                           name="${carlos:forHtmlAttribute(cell.fieldId())}_givenDate"
                                           value="${carlos:forHtmlAttribute(cell.givenDate())}"/>
                                    <input type="hidden" id="${carlos:forHtmlAttribute(cell.fieldId())}_refusedDate"
                                           name="${carlos:forHtmlAttribute(cell.fieldId())}_refusedDate"
                                           value="${carlos:forHtmlAttribute(cell.refusedDate())}"/>
                                    <input type="hidden" id="${carlos:forHtmlAttribute(cell.fieldId())}_lot"
                                           name="${carlos:forHtmlAttribute(cell.fieldId())}_lot"
                                           value="${carlos:forHtmlAttribute(cell.lot())}"/>
                                    <input type="hidden" id="${carlos:forHtmlAttribute(cell.fieldId())}_provider"
                                           name="${carlos:forHtmlAttribute(cell.fieldId())}_provider"
                                           value="${carlos:forHtmlAttribute(cell.provider())}"/>
                                    <input type="hidden" id="${carlos:forHtmlAttribute(cell.fieldId())}_comments"
                                           name="${carlos:forHtmlAttribute(cell.fieldId())}_comments"
                                           value="${carlos:forHtmlAttribute(cell.comments())}"/>
                                    <span id="${carlos:forHtmlAttribute(cell.fieldId())}_label">
                                        <c:choose>
                                            <c:when test="${not empty cell.givenDate()}">${carlos:forHtmlContent(cell.givenDate())}</c:when>
                                            <c:when test="${not empty cell.refusedDate()}">Refused</c:when>
                                        </c:choose>
                                    </span>
                                    <span class="imm-set-display-edit-wrap">
                                        <button type="button" class="imm-edit-trigger"
                                                data-on-click="encounter.immunization.set.editDose"
                                                data-node-name="${carlos:forHtmlAttribute(cell.fieldId())}">
                                            <img class="imm-edit-icon"
                                                 src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/encounter/immunization/img/edit.gif"
                                                 alt="Edit"/>
                                        </button>
                                    </span>
                                </span>
                            </td>
                        </c:when>
                        <c:otherwise>
                            <td class="grey">&nbsp;</td>
                        </c:otherwise>
                    </c:choose>
                </c:forEach>
                <td id="${carlos:forHtmlAttribute(row.commentsFieldId())}">
                    <span class="imm-full-width">&nbsp;</span>
                </td>
            </tr>
        </c:forEach>
    </table>
</form>
</div>
</body>
</html>

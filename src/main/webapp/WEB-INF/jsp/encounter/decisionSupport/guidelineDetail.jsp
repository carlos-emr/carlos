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
    Document   : guidelineDetail
    Purpose    : Displays decision support guideline metadata and per-condition evaluation results.
    Features   : Backed by CarlosGuidelineDetailViewModel from DSGuidelineController with
                 declarative event handling and context-encoded values.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<fmt:message key="encounter.guidelinedetail.btnlistguideline" var="btnListGuidelines"/>

<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>GuidelineList</title>
    <carlos:stylesheet href="/encounter/decisionSupport/decisionSupport.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/encounter/carlosGuidelineDetail.js" defer="defer"/>
</head>
<body>
<div style="font-size: 16px; font-weight: bold;"><fmt:message key="encounter.guidelinedetail.guidelineassessment"/> ${carlos:forHtml(page.patientName)}</div>
<br>
<c:if test="${not empty page.consequenceTexts}">
    <c:forEach items="${page.consequenceTexts}" var="consequenceText">
        <span class="good" style="font-size: 12px; font-weight: bold;">
            GUIDELINE PASSED: ${carlos:forHtml(consequenceText)}<br/>
        </span>
    </c:forEach>
</c:if>
<table style="font-size: 10px; border-top: 1px solid black; border-collapse: collapse; margin-top: 15px;">
    <tr>
        <th><fmt:message key="encounter.guidelinelist.title"/></th>
        <td>${carlos:forHtml(page.title)}</td>
    </tr>
    <tr>
        <th><fmt:message key="encounter.guidelinelist.author"/></th>
        <td>${carlos:forHtml(page.author)}</td>
    </tr>
    <tr>
        <th><fmt:message key="oscarrx.showallergies.startdate"/></th>
        <td>${carlos:forHtml(page.startDateText)}</td>
    </tr>
</table>
Conditions:
<table class="dsTable">
    <tr>
        <th>Type</th>
        <th><fmt:message key="oscarrx.showallergies.operator"/></th>
        <th><fmt:message key="oscarrx.showallergies.expected"/></th>
        <th><fmt:message key="oscarrx.showallergies.actual"/></th>
        <th><fmt:message key="oscarrx.showallergies.evaluate"/></th>
    </tr>
    <c:forEach var="conditionRow" items="${page.conditionRows}">
        <tr class="${carlos:forHtmlAttribute(conditionRow.rowCssClass)}">
            <td>${carlos:forHtml(conditionRow.conditionType)}</td>
            <td>${carlos:forHtml(conditionRow.operatorText)}</td>
            <td>${carlos:forHtml(conditionRow.expectedValues)}</td>
            <td>
                <c:choose>
                    <%-- notes, billing, flowsheet and ATC-class conditions have no patient
                         value to list (#6328); say so rather than claim the data failed. --%>
                    <c:when test="${not conditionRow.valuesShown}"><span class="na"><fmt:message key="encounter.guidelinedetail.notShown"/></span></c:when>
                    <c:when test="${conditionRow.actualValues == null}"><span class="bad"><fmt:message key="encounter.guidelinedetail.error"/></span></c:when>
                    <c:when test="${empty conditionRow.actualValues}"><fmt:message key="encounter.guidelinedetail.none"/></c:when>
                    <c:otherwise>${carlos:forHtml(conditionRow.actualValues)}</c:otherwise>
                </c:choose>
            </td>
            <td style="text-align: center;">
                <c:choose>
                    <c:when test="${conditionRow.passed}">
                        <span class="good"><fmt:message key="encounter.guidelinelist.passed"/></span>
                    </c:when>
                    <c:otherwise>
                        <span class="bad"><fmt:message key="encounter.guidelinelist.fail"/></span>
                    </c:otherwise>
                </c:choose>
            </td>
        </tr>
    </c:forEach>
</table>
<button type="button"
        data-on-click="encounter.guideline-list"
        data-url="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.guidelineListUrl)}">${carlos:forHtml(btnListGuidelines)}</button>
</body>
</html>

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
    Document   : guidelineList
    Purpose    : Displays decision support guidelines for a provider and optional patient evaluation summary.
    Features   : Backed by CarlosGuidelineListViewModel from DSGuidelineController with pre-formatted dates
                 and context-encoded values.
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
    <meta charset="UTF-8">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>GuidelineList</title>
    <carlos:stylesheet href="/encounter/decisionSupport/decisionSupport.css"/>
</head>
<body>
<div style="font-size: 16px; font-weight: bold;"><fmt:message key="encounter.guidelinelist.youcurrently"/></div>
<c:if test="${not empty page.demographicNo}">
    <div style="font-size: 10px;"><fmt:message key="encounter.guidelinelist.demographicno"/> ${carlos:forHtml(page.demographicNo)}</div>
</c:if>
<br>
<table class="dsTable">
    <tr>
        <th>Version</th>
        <th><fmt:message key="encounter.guidelinelist.title"/></th>
        <th><fmt:message key="encounter.guidelinelist.author"/></th>
        <th><fmt:message key="encounter.guidelinelist.dateimported"/></th>
        <th><fmt:message key="oscarrx.showallergies.status"/></th>
        <c:if test="${page.showEvaluation}">
            <th><fmt:message key="encounter.guidelinelist.evaluated"/></th>
        </c:if>
    </tr>
    <c:forEach var="row" items="${page.rows}">
        <tr class="${carlos:forHtmlAttribute(row.rowCssClass)}">
            <td>${carlos:forHtml(row.versionText)}</td>
            <td>${carlos:forHtml(row.title)}</td>
            <td>${carlos:forHtml(row.author)}</td>
            <td>${carlos:forHtml(row.startDateText)}</td>
            <td>
                <c:choose>
                    <c:when test="${row.active}">
                        <span class="good"><fmt:message key="encounter.guidelinelist.active"/></span>
                    </c:when>
                    <c:when test="${row.failedStatus}">
                        <span class="bad">
                            <fmt:message key="encounter.guidelinelist.failedon"/>
                            ${carlos:forHtml(row.decommissionedDateText)}
                            <fmt:message key="encounter.guidelinelist.invalid"/>
                        </span>
                    </c:when>
                </c:choose>
            </td>

            <c:if test="${page.showEvaluation}">
                <td>
                    <c:choose>
                        <c:when test="${row.passed}">
                            <span class="good"><fmt:message key="encounter.guidelinelist.passed"/></span>
                        </c:when>
                        <c:otherwise>
                            <span class="bad"><fmt:message key="encounter.guidelinelist.failed"/></span>
                        </c:otherwise>
                    </c:choose>
                    - <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(row.detailUrl)}">
                    <fmt:message key="encounter.guidelinelist.moreinfo"/>
                </a>
                </td>
            </c:if>
        </tr>
    </c:forEach>
</table>
</body>
</html>

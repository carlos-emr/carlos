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

    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="form.growth0_36.title"/></title>
    <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/form/carlosGrowthForm.js" defer="defer"/>
</head>
<body>
<c:choose>
    <c:when test="${fn:length(page.graphicFiles) > 1}">
        <form id="growth" name="growth" action="${pageContext.request.contextPath}/form/createpdf?__cfgGraphicFile=${carlos:forUriComponent(page.graphicFiles[0])}&amp;__cfgGraphicFile=${carlos:forUriComponent(page.graphicFiles[1])}" method="post" data-start="growth.print">
            <c:forEach items="${page.printFields}" var="field">
                <input type="hidden" name="${carlos:forHtmlAttribute(field.name)}" value="${carlos:forHtmlAttribute(field.value)}"/>
            </c:forEach>
            One second ......
        </form>
    </c:when>
    <c:when test="${fn:length(page.graphicFiles) == 1}">
        <form id="growth" name="growth" action="${pageContext.request.contextPath}/form/createpdf?__cfgGraphicFile=${carlos:forUriComponent(page.graphicFiles[0])}" method="post" data-start="growth.print">
            <c:forEach items="${page.printFields}" var="field">
                <input type="hidden" name="${carlos:forHtmlAttribute(field.name)}" value="${carlos:forHtmlAttribute(field.value)}"/>
            </c:forEach>
            One second ......
        </form>
    </c:when>
    <c:otherwise>
        <form id="growth" name="growth" action="${pageContext.request.contextPath}/form/createpdf" method="post" data-start="growth.print">
            <c:forEach items="${page.printFields}" var="field">
                <input type="hidden" name="${carlos:forHtmlAttribute(field.name)}" value="${carlos:forHtmlAttribute(field.value)}"/>
            </c:forEach>
            One second ......
        </form>
    </c:otherwise>
</c:choose>
</body>
</html>

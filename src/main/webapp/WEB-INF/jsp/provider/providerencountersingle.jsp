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
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/provider/providerEncounterSingle.js" defer="defer"/>
    <title><fmt:message key="provider.providerencountersingle.title"/></title>
    <style>
        body { margin: 0; }
    </style>
</head>
<body>
<div data-start="provider.encounterSingle">
    <table role="presentation" class="cell-spacing-0 cell-padding-0" style="border: 0; width: 100%;">
        <tr style="background-color: #CCCCFF;">
            <td class="heading-cell"><fmt:message key="provider.providerencountersingle.heading"/></td>
        </tr>
    </table>
    <span style="font-size: smaller;">
        <carlos:encode value="${page.encounterDate}" context="html"/> <carlos:encode value="${page.encounterTime}" context="html"/>
        &nbsp;<span style="color: green;">
            <c:choose>
                <c:when test="${empty page.subject}"><fmt:message key="provider.providerencountersingle.unknown"/></c:when>
                <c:otherwise><carlos:encode value="${page.subject}" context="html"/></c:otherwise>
            </c:choose>
        </span>
    </span>
    <br>
    <table role="presentation" class="cell-spacing-0 cell-padding-0" style="width: 100%; border: 0; background-color: #EEEEFF;">
        <tr>
            <td><fmt:message key="provider.providerencountersingle.attachment"/>:
                <c:forEach items="${page.attachments}" var="attachment">
                    <button type="button" class="link-button"
                            data-on-click="provider.openAttachment"
                            data-url="${carlos:forHtmlAttribute(attachment.url)}"><carlos:encode value="${attachment.label}" context="html"/></button>
                </c:forEach>
            </td>
            <td class="align-right no-wrap" style="width: 20%;">
                <carlos:encode value="${page.xmlUsername}" context="html"/>
            </td>
        </tr>
    </table>
    <c:choose>
        <c:when test="${page.showingTemplates}">
            <c:forEach items="${page.templateValues}" var="templateValue">
                <carlos:encode value="${templateValue}" context="html"/>
            </c:forEach>
        </c:when>
        <c:otherwise>
            <table role="presentation" style="border: 0;">
                <tr>
                    <td style="color: blue;"><fmt:message key="provider.providerencountersingle.content"/>:</td>
                </tr>
                <tr>
                    <td><carlos:encode value="${page.xmlContent}" context="html"/></td>
                </tr>
            </table>
        </c:otherwise>
    </c:choose>
    <div class="align-center">
        <input type="button" value="<fmt:message key='provider.providerencountersingle.printPreview'/>"
               data-on-click="provider.printPreview"
               data-url="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.printPreviewUrl)}">
        <input type="button" value="<fmt:message key='provider.providerencountersingle.closeWindow'/>"
               data-on-click="close-window">
    </div>
</div>
</body>
</html>

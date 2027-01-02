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
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>

<html lang="${pageContext.request.locale.language}">
    <head>
        <meta charset="UTF-8">
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="encounter.Measurements.msgCustomization"/></title>
        <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
        <carlos:stylesheet href="/messenger/styles.css"/>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/encounter/measurements/carlosMeasurementCustomization.js" defer="defer"/>
    </head>

    <body topmargin="0" leftmargin="0" vlink="#0000FF">
    <c:if test="${not empty actionErrors}">
        <div class="action-errors">
            <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
        </div>
    </c:if>
    <table>
        <tr>
            <td class="Title" colspan="2"><fmt:message key="encounter.Measurements.msgGroup"/></td>
        </tr>
        <tr>
            <c:forEach var="link" items="${page.groupLinks}">
                <td>
                    <table class="messButtonsA" cellspacing="0" cellpadding="3">
                        <tr>
                            <td class="messengerButtonsA" width="200"><a href="${carlos:forHtmlAttribute(link.href)}"
                                                                         data-on-click="measurement.customization.open"
                                                                         data-popup-height="${carlos:forHtmlAttribute(link.height)}"
                                                                         data-popup-width="${carlos:forHtmlAttribute(link.width)}"
                                                                         class="messengerButtons"><fmt:message key="${link.labelKey}"/></a></td>
                        </tr>
                    </table>
                </td>
            </c:forEach>
        </tr>
        <tr>
            <td class="Title" colspan="2"><fmt:message key="encounter.Measurements.msgType"/></td>
        </tr>
        <tr>
            <c:forEach var="link" items="${page.typeLinks}">
                <td>
                    <table class="messButtonsA" cellspacing="0" cellpadding="3">
                        <tr>
                            <td class="messengerButtonsA" width="200"><a href="${carlos:forHtmlAttribute(link.href)}"
                                                                         data-on-click="measurement.customization.open"
                                                                         data-popup-height="${carlos:forHtmlAttribute(link.height)}"
                                                                         data-popup-width="${carlos:forHtmlAttribute(link.width)}"
                                                                         class="messengerButtons"><fmt:message key="${link.labelKey}"/></a></td>
                        </tr>
                    </table>
                </td>
            </c:forEach>
        </tr>
        <tr>
            <td class="Title" colspan="2">Mappings --
                <a href="${carlos:forHtmlAttribute(page.viewMappingLink.href)}"
                   data-on-click="measurement.customization.open"
                   data-popup-height="${carlos:forHtmlAttribute(page.viewMappingLink.height)}"
                   data-popup-width="${carlos:forHtmlAttribute(page.viewMappingLink.width)}"
                   class="messengerButtons"><carlos:encode value="${page.viewMappingLink.label}"/></a></td>
        </tr>
        <tr>
            <c:forEach var="link" items="${page.mappingLinks}">
                <td>
                    <table class="messButtonsA" cellspacing="0" cellpadding="3">
                        <tr>
                            <td class="messengerButtonsA" width="200"><a href="${carlos:forHtmlAttribute(link.href)}"
                                                                         data-on-click="measurement.customization.open"
                                                                         data-popup-height="${carlos:forHtmlAttribute(link.height)}"
                                                                         data-popup-width="${carlos:forHtmlAttribute(link.width)}"
                                                                         class="messengerButtons"><carlos:encode value="${link.label}"/></a></td>
                        </tr>
                    </table>
                </td>
            </c:forEach>
        </tr>
        <tr>
            <td class="Title" colspan="2"><fmt:message key="encounter.Measurements.msgMeasuringInstruction"/></td>
        </tr>
        <tr>
            <c:forEach var="link" items="${page.instructionLinks}">
                <td>
                    <table class="messButtonsA" cellspacing="0" cellpadding="3">
                        <tr>
                            <td class="messengerButtonsA" width="200"><a href="${carlos:forHtmlAttribute(link.href)}"
                                                                         data-on-click="measurement.customization.open"
                                                                         data-popup-height="${carlos:forHtmlAttribute(link.height)}"
                                                                         data-popup-width="${carlos:forHtmlAttribute(link.width)}"
                                                                         class="messengerButtons"><fmt:message key="${link.labelKey}"/></a></td>
                        </tr>
                    </table>
                </td>
            </c:forEach>
        </tr>
        <tr>
            <td class="Title" colspan="2"><fmt:message key="encounter.Measurements.msgStyleSheets"/></td>
        </tr>
        <tr>
            <c:forEach var="link" items="${page.styleSheetLinks}">
                <td>
                    <table class="messButtonsA" cellspacing="0" cellpadding="3">
                        <tr>
                            <td class="messengerButtonsA" width="200"><a href="${carlos:forHtmlAttribute(link.href)}"
                                                                         data-on-click="measurement.customization.open"
                                                                         data-popup-height="${carlos:forHtmlAttribute(link.height)}"
                                                                         data-popup-width="${carlos:forHtmlAttribute(link.width)}"
                                                                         class="messengerButtons"><fmt:message key="${link.labelKey}"/></a></td>
                        </tr>
                    </table>
                </td>
            </c:forEach>
        </tr>
        <tr>
            <td></td>
        </tr>
    </table>
    </body>
</html>

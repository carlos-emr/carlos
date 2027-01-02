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

<c:set var="ctx" value="${pageContext.request.contextPath}"/>

<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <meta charset="UTF-8">
        <carlos:stylesheet href="/encounter/encounterStyles.css"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/encounter/calculators.js" defer="defer"/>
        <title><fmt:message key="encounter.Index.calculators"/></title>
    </head>

    <body>
    <%-- Only the calculators the clinic has switched on (Administration > eChart > eChart Display
         Settings); EchartCalculator holds each entry's label, address and popup size. CARLOS's own
         calculators receive the record's sex and age; outside sites never receive patient data. --%>
    <c:choose>
        <c:when test="${empty enabledCalculators}">
            <p class="menuLayer" style="padding: 8px;"><fmt:message key="encounter.calculators.noneEnabled"/></p>
        </c:when>
        <c:otherwise>
            <table border="0" cellpadding="0" cellspacing="1" width="100%"
                   class="layerTable" bgcolor="#FFFFFF">
                <c:forEach var="calculator" items="${enabledCalculators}">
                    <tr>
                        <td align="center" class="menuLayer"><a
                                href="${carlos:forHtmlAttribute(calculator.url(ctx, patientSex, patientAge))}"
                                data-on-click="encounter.calculator.open"
                                data-popup-height="${carlos:forHtmlAttribute(calculator.popupHeight)}"
                                data-popup-width="${carlos:forHtmlAttribute(calculator.popupWidth)}"
                                data-window-name="${carlos:forHtmlAttribute(calculator.windowName)}">
                            <fmt:message key="${calculator.labelKey}"/></a></td>
                    </tr>
                </c:forEach>
            </table>
        </c:otherwise>
    </c:choose>
    </body>
</html>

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

<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Measurement Mapping Configuration</title>
    <carlos:stylesheet href="/oscarMDS/encounterStyles.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/encounter/measurements/carlosMeasurementMaps.js" defer="defer"/>
</head>

<body>
<form method="post" name="CONFIG"
      action="${pageContext.request.contextPath}/encounter/oscarMeasurements/AddMeasurementMap"
      data-search-url="${pageContext.request.contextPath}/encounter/oscarMeasurements/AddMeasurementMap"
      data-start="measurement.map.outcome"
      data-outcome-kind="add"
      data-outcome="${carlos:forHtmlAttribute(page.outcome)}">
    <table width="100%" height="100%" border="0">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRow" colspan="9" align="left">
                <table width="100%">
                    <tr>
                        <td align="left"><input type="button"
                                                value=" <fmt:message key="global.btnClose"/> "
                                                data-on-click="close-window"></td>
                        <td align="right"><a
                                href="${pageContext.request.contextPath}/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a> | <a
                                href="${pageContext.request.contextPath}/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a></td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td valign="top">
                <center>
                    <table width="80%">
                        <tr>
                            <td colspan="2" valign="bottom" class="Header">Map Unmapped Identifier Codes</td>
                        </tr>
                        <tr>
                            <td class="Cell" width="20%">Select unmapped code:</td>
                            <td class="Cell" width="80%"><select name="identifier">
                                <option value="0">None Selected</option>
                                <c:forEach var="option" items="${page.unmappedOptions}">
                                    <option value="${carlos:forHtmlAttribute(option.value)}"<c:if test="${option.selected}"> selected</c:if>><carlos:encode value="${option.label}"/></option>
                                </c:forEach>
                            </select></td>
                        </tr>
                        <tr>
                            <td class="Cell" width="20%">Search codes by name:</td>
                            <td class="Cell" width="80%">
                                <input type="text" size="30" name="searchstring"
                                       value="${carlos:forHtmlAttribute(page.searchString)}"/>
                                <input type="submit" value="Search" data-on-click="measurement.map.searchAdd"/></td>
                        </tr>
                        <tr>
                            <td class="Cell" width="20%">Select code to map to:</td>
                            <td class="Cell" width="80%"><select name="loinc_code">
                                <option value="0">None Selected</option>
                                <c:forEach var="option" items="${page.loincOptions}">
                                    <option value="${carlos:forHtmlAttribute(option.value)}"><carlos:encode value="${option.label}"/></option>
                                </c:forEach>
                            </select></td>
                        </tr>
                        <tr>
                            <td colspan="2" class="Cell" align="center"><input
                                    type="submit" value=" Update Measurement Mapping "> <input
                                    type="button" value=" Add New Loinc Code "
                                    data-on-click="measurement.map.openNewLoinc"
                                    data-popup-url="${pageContext.request.contextPath}/encounter/oscarMeasurements/ViewNewMeasurementMap">
                            </td>
                        </tr>
                        <tr>
                            <td colspan="2" class="Cell" align="center">NOTE: It
                                is suggested that you refer to approrpiate referece material to determine
                                correct loinc codes.
                                <span class="HelpAboutLogout">
                                </span>
                            </td>
                        </tr>
                    </table>
                </center>
            </td>
        </tr>
    </table>
</form>
</body>
</html>
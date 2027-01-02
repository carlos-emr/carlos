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
      action="${pageContext.request.contextPath}/encounter/oscarMeasurements/RemoveMeasurementMap"
      data-search-url="${pageContext.request.contextPath}/encounter/oscarMeasurements/RemoveMeasurementMap"
      data-start="measurement.map.outcome"
      data-outcome-kind="remove"
      data-outcome="${carlos:forHtmlAttribute(page.outcome)}">
    <input type="hidden" name="id" value="">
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
            <td valign="middle">
                <center>
                    <table width="100%">
                        <tr>
                            <td colspan="6" valign="bottom" class="Header">Measurement
                                Mapping Table
                            </td>
                        </tr>
                        <tr>
                            <td class="Cell" colspan="6">Search
                                table for name: <input type="text" size="30" name="searchstring"
                                                       value="${carlos:forHtmlAttribute(page.searchString)}"/>
                                <input type="submit" value="Search" data-on-click="measurement.map.searchRemove"/>
                            </td>
                        </tr>
                        <tr>
                            <td><br/>
                            </td>
                        </tr>
                        <tr>
                            <th width="5%"></th>
                            <th width="5%"></th>
                            <th class="HeaderCell" width="15%">Identifier</th>
                            <th class="HeaderCell" width="15%">Loinc Code</th>
                            <th class="HeaderCell" width="45%">Name</th>
                            <th class="HeaderCell" width="15%">Lab Type</th>
                        </tr>
                        <c:forEach var="row" items="${page.rows}">
                            <tr>
                                <td class="ButtonCell"><input type="submit" value="DELETE"
                                                              data-on-click="measurement.map.confirmDelete"
                                                              data-mapping-id="${carlos:forHtmlAttribute(row.id)}"></td>
                                <td class="ButtonCell"><input type="button" value="REMAP"
                                                              data-on-click="measurement.map.remap"
                                                              data-remap-url="${pageContext.request.contextPath}${carlos:forHtmlAttribute(row.remapUrl)}">
                                </td>
                                <td class="TableCell"><carlos:encode value="${row.identCode}"/>
                                </td>
                                <td class="TableCell"><carlos:encode value="${row.loincCode}"/>
                                </td>
                                <td class="TableCell"><carlos:encode value="${row.name}"/>
                                </td>
                                <td class="TableCell"><carlos:encode value="${row.labType}"/>
                                </td>
                            </tr>
                        </c:forEach>
                    </table>
                </center>
            </td>
        </tr>
    </table>
</form>
</body>
</html>

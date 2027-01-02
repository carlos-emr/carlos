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
</head>

<body>
<form method="post" name="LOINC"
      action="${pageContext.request.contextPath}/encounter/oscarMeasurements/NewMeasurementMap"><input
        type="hidden" name="identifier" value="">
    <table width="100%" height="100%" border="0">
        <tr class="MainTableTopRow">
            <td class="MainTableTopRow" colspan="9" align="left">
                <table width="100%">
                    <tr>
                        <td align="left"><input type="button"
                                                value=" <fmt:message key="global.btnClose"/> "
                                                data-on-click="close-window"></td>
                        <td align="right">
                            <a href="${pageContext.request.contextPath}/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a> |
                            <a href="${pageContext.request.contextPath}/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a>
                        </td>
                    </tr>
                </table>
            </td>
        </tr>
        <tr>
            <td valign="top">
                <table>
                    <tr>
                        <th valign="bottom" class="Header">MEAS</th>
                        <th valign="bottom" class="Header">Loinc Code</th>
                        <th valign="bottom" class="Header">Desc</th>
                        <th valign="bottom" class="Header">--</th>
                        <c:forEach var="labType" items="${page.labTypes}">
                            <th valign="bottom" class="Header"><carlos:encode value="${labType}"/></th>
                        </c:forEach>
                    </tr>
                    <tbody>
                    <c:forEach var="row" items="${page.rows}">
                        <tr style="background-color:${row.oddRow ? '#DDDDDD' : '#FFFFFF'}">
                            <td class="Cell">
                                <c:choose>
                                    <c:when test="${not empty row.flowsheetDisplay}">
                                        <carlos:encode value="${row.flowsheetDisplay}"/>
                                    </c:when>
                                    <c:otherwise>
                                        <a href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(row.addMapUrl)}">map</a>
                                    </c:otherwise>
                                </c:choose>
                            </td>
                            <td class="Cell"><carlos:encode value="${row.loincCode}"/></td>
                            <td class="Cell"><carlos:encode value="${row.description}"/></td>
                            <td class="Cell">&nbsp;</td>
                            <c:forEach var="display" items="${row.labDisplays}">
                                <td class="Cell"><carlos:encode value="${display}"/></td>
                            </c:forEach>
                        </tr>
                    </c:forEach>
                    </tbody>
                    <tfoot>
                    <tr>
                        <td colspan="${carlos:forHtmlAttribute(page.tableColumnCount)}" style="background-color:black;color:white" align="center">
                            Unmapped Codes
                        </td>
                    </tr>
                    <tr>
                        <td colspan="4">&nbsp;</td>
                        <c:forEach var="column" items="${page.unmappedColumns}">
                            <td valign="top" style="border: 1px solid black;">
                                <h4 class="Header" style="text-align:center"><carlos:encode value="${column.labType}"/></h4>
                                <ul>
                                    <c:forEach var="entry" items="${column.entries}">
                                        <li><carlos:encode value="${entry.identifier}"/> — <carlos:encode value="${entry.name}"/></li>
                                    </c:forEach>
                                </ul>
                            </td>
                        </c:forEach>
                    </tr>
                    </tfoot>
                </table>
            </td>
        </tr>
    </table>
</form>
</body>
</html>

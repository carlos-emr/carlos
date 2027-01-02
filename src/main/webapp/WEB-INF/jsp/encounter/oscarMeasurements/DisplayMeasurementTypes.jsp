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
        <title><fmt:message key="encounter.Measurements.msgDisplayMeasurementTypes"/></title>
        <carlos:stylesheet href="/css/encounterStyles.css"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
    </head>

    <body class="BodyStyle">
    <c:if test="${not empty actionErrors}">
        <div class="action-errors">
            <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
        </div>
    </c:if>
    <form action="${pageContext.request.contextPath}/encounter/oscarMeasurements/DeleteMeasurementTypes" method="post">
        <table class="MainTable" id="scrollNumber1" role="presentation">
            <tr class="MainTableTopRow">
                <td class="MainTableTopRowLeftColumn"><fmt:message key="encounter.Measurements.msgMeasurements"/></td>
                <td class="MainTableTopRowRightColumn">
                    <table class="TopStatusBar" role="presentation">
                        <tr>
                            <td><fmt:message key="encounter.Measurements.msgDisplayMeasurementTypes"/></td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td class="MainTableLeftColumn"></td>
                <td class="MainTableRightColumn">
                    <table role="presentation" style="border-spacing:4px; width:800px;">
                        <tr>
                            <td>
                                <table>
                                    <tr>
                                        <th scope="col" align="left" class="Header" style="width:5px;"><fmt:message key="encounter.oscarMeasurements.Measurements.headingType"/>
                                        </th>
                                        <th scope="col" align="left" class="Header" style="width:20px;"><fmt:message key="encounter.oscarMeasurements.Measurements.headingDisplayName"/>
                                        </th>
                                        <th scope="col" align="left" class="Header" style="width:10px;"><fmt:message key="encounter.oscarMeasurements.Measurements.headingTypeDesc"/>
                                        </th>
                                        <th scope="col" align="left" class="Header" style="width:300px;"><fmt:message key="encounter.oscarMeasurements.Measurements.headingMeasuringInstrc"/>
                                        </th>
                                        <th scope="col" align="left" class="Header" style="width:300px;"><fmt:message key="encounter.oscarMeasurements.Measurements.headingValidation"/>
                                        </th>
                                        <th scope="col" align="left" class="Header" style="width:10px;"><fmt:message key="encounter.oscarMeasurements.MeasurementAction.headingDelete"/>
                                        </th>
                                    </tr>
                                    <c:forEach var="measurementType" items="${page.types}">
                                        <tr class="data">
                                            <td style="width:5px;">
                                                <c:url var="exportMeasurementUrl" value="/encounter/oscarMeasurements/ViewExportMeasurement">
                                                    <c:param name="mType" value="${measurementType.type}"/>
                                                </c:url>
                                                <a href="${carlos:forHtmlAttribute(exportMeasurementUrl)}" target="_blank" rel="noopener">
                                                    <carlos:encode value="${measurementType.type}"/>
                                                </a>
                                            </td>
                                            <td style="width:20px;"><carlos:encode value="${measurementType.typeDisplayName}"/></td>
                                            <td style="width:10px;"><carlos:encode value="${measurementType.typeDesc}"/></td>
                                            <td style="width:300px;"><carlos:encode value="${measurementType.measuringInstrc}"/></td>
                                            <td style="width:300px;"><carlos:encode value="${measurementType.validation}"/></td>
                                            <td style="width:10px;">
                                                <input type="checkbox" name="deleteCheckbox" value="${carlos:forHtmlAttribute(measurementType.id)}"
                                                       aria-label="${carlos:forHtmlAttribute(measurementType.typeDisplayName)}"/>
                                            </td>
                                        </tr>
                                    </c:forEach>
                                    <tr>
                                        <td><input type="button" name="Button"
                                                   value="<fmt:message key='global.btnClose'/>"
                                                   data-on-click="close-window"></td>
                                        <td><input type="submit" name="Button"
                                                   value="<fmt:message key='encounter.oscarMeasurements.displayHistory.headingDelete'/>"/></td>
                                    </tr>
                                </table>
                            </td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td class="MainTableBottomRowLeftColumn"></td>
                <td class="MainTableBottomRowRightColumn"></td>
            </tr>
        </table>
    </form>
    </body>
</html>

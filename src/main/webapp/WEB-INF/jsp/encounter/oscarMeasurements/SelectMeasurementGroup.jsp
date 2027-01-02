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
        <title><fmt:message key="encounter.Measurements.msgSelectMeasurementGroup"/></title>
        <carlos:stylesheet href="/css/encounterStyles.css"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/encounter/measurements/carlosMeasurementGroups.js" defer="defer"/>
    </head>

    <body class="BodyStyle">
    <c:if test="${not empty actionErrors}">
        <div class="action-errors">
            <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
        </div>
    </c:if>
    <form action="${pageContext.request.contextPath}/encounter/oscarMeasurements/SelectMeasurementGroupTypes" method="post">
        <table class="MainTable" id="scrollNumber1" role="presentation">
            <tr class="MainTableTopRow">
                <td class="MainTableTopRowLeftColumn"><fmt:message key="encounter.Measurements.msgMeasurements"/></td>
                <td class="MainTableTopRowRightColumn" style="width:400px;">
                    <table class="TopStatusBar" role="presentation">
                        <tr>
                            <td><fmt:message key="encounter.Measurements.msgSelectMeasurementGroup"/></td>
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
                                <table role="presentation">
                                    <tr>
                                        <td align="left"><label for="selectedGroupName"><fmt:message key="encounter.oscarMeasurements.SelectMeasurementGroup.selectGroup"/></label>
                                            <select name="selectedGroupName" id="selectedGroupName">
                                                <c:forEach var="group" items="${page.groups}">
                                                    <option value="${carlos:forHtmlAttribute(group)}">
                                                        <carlos:encode value="${group}"/>
                                                    </option>
                                                </c:forEach>
                                            </select></td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <table role="presentation">
                                                <tr>
                                                    <td><input type="button" name="Button"
                                                               value="<fmt:message key='global.btnClose'/>"
                                                               data-on-click="close-window"></td>
                                                    <td><input type="submit"
                                                               value="<fmt:message key='encounter.oscarMeasurements.MeasurementsAction.modifyMeasurementTypeBtn'/>"/></td>
                                                    <td><input type="submit" formaction="${pageContext.request.contextPath}/encounter/oscarMeasurements/SelectMeasurementGroupStyle"
                                                               value="<fmt:message key='encounter.oscarMeasurements.MeasurementsAction.modifyMeasurementStyleBtn'/>"/></td>
                                                    <td><input type="submit" formaction="${pageContext.request.contextPath}/encounter/oscarMeasurements/SelectMeasurementGroupDecisionSupport"
                                                               value="Modify Decision Support for Group"/></td>
                                                    <td><input type="submit" formaction="${pageContext.request.contextPath}/encounter/oscarMeasurements/DeleteMeasurementGroup"
                                                               value="<fmt:message key='encounter.oscarMeasurements.MeasurementsAction.deleteBtn'/>"
                                                               data-on-click="measurements.group.confirmDelete"
                                                               data-confirm-prefix="Are you sure you want to delete "
                                                               data-confirm-suffix=" group?"/></td>
                                                </tr>
                                            </table>
                                        </td>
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

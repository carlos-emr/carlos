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
        <title><fmt:message key="encounter.Measurements.msgEditMeasurementGroup"/></title>
        <carlos:stylesheet href="/css/encounterStyles.css"/>
        <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
        <carlos:stylesheet href="/css/encounter/measurementGroupSelect.css"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/encounter/measurements/carlosMeasurementGroups.js" defer="defer"/>
    </head>

    <body class="BodyStyle">
    <c:if test="${not empty actionErrors}">
        <div class="action-errors">
            <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
        </div>
    </c:if>
    <form action="${pageContext.request.contextPath}/encounter/oscarMeasurements/EditMeasurementGroupAddTypes" method="post"
          data-start="measurements.resizePopup" data-width="1000" data-height="500">
        <table class="MainTable" id="scrollNumber1" role="presentation">
            <tr class="MainTableTopRow">
                <td class="MainTableTopRowLeftColumn"><fmt:message key="encounter.Measurements.msgMeasurements"/></td>
                <td class="MainTableTopRowRightColumn">
                    <table class="TopStatusBar" role="presentation">
                        <tr>
                            <td><fmt:message key="encounter.Measurements.msgEditMeasurementGroup"/></td>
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
                                        <th align="left"><fmt:message key="encounter.oscarMeasurements.MeasurementGroup.allTypes"/>
                                        </th>
                                        <th align="left"><carlos:encode value="${page.groupName}" context="html"/></th>
                                    </tr>
                                    <tr>
                                        <td><fmt:message key="encounter.oscarMeasurements.MeasurementGroup.add2Group"/>
                                            <carlos:encode value="${page.groupName}" context="html"/></td>
                                        <td><fmt:message key="encounter.oscarMeasurements.MeasurementGroup.deleteTypes"/>
                                            <carlos:encode value="${page.groupName}" context="html"/></td>
                                    </tr>
                                    <tr>
                                        <td><select multiple="multiple" name="selectedAddTypes" size="10"
                                                    aria-label="<fmt:message key='encounter.oscarMeasurements.MeasurementGroup.allTypes'/>">
                                            <c:forEach var="allTypeDisplayName" items="${page.allTypeDisplayNames}">
                                                <option value="${carlos:forHtmlAttribute(allTypeDisplayName)}">
                                                    <carlos:encode value="${allTypeDisplayName}"/>
                                                </option>
                                            </c:forEach>
                                        </select></td>
                                        <td><select multiple="multiple" name="selectedDeleteTypes" size="10"
                                                    aria-label="${carlos:forHtmlAttribute(page.groupName)}">
                                            <c:forEach var="existingTypeDisplayName" items="${page.existingTypeDisplayNames}">
                                                <option value="${carlos:forHtmlAttribute(existingTypeDisplayName)}">
                                                    <carlos:encode value="${existingTypeDisplayName}"/>
                                                </option>
                                            </c:forEach>
                                        </select></td>
                                    </tr>
                                    <tr>
                                        <td><input type="submit"
                                                   value="<fmt:message key='encounter.oscarMeasurements.MeasurementsAction.addBtn'/>"/></td>
                                        <td><input type="submit" formaction="${pageContext.request.contextPath}/encounter/oscarMeasurements/EditMeasurementGroupRemoveTypes"
                                                   value="<fmt:message key='encounter.oscarMeasurements.MeasurementsAction.deleteBtn'/>"/></td>
                                    </tr>
                                    <tr>
                                        <td><input type="button" name="Button"
                                                   value="<fmt:message key='global.btnClose'/>"
                                                   data-on-click="close-window"></td>
                                        <td></td>
                                    </tr>
                                </table>
                                <input type="hidden" name="groupName" value="${carlos:forHtmlAttribute(page.groupName)}"/>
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

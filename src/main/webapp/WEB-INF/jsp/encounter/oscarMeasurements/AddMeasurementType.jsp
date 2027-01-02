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
        <title><fmt:message key="encounter.Measurements.msgAddMeasurementType"/></title>
        <carlos:stylesheet href="/css/encounterStyles.css"/>
        <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/encounter/measurements/carlosMeasurementTypes.js" defer="defer"/>
    </head>

    <body class="BodyStyle">
    <c:if test="${not empty actionErrors}">
        <div class="action-errors">
            <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
        </div>
    </c:if>
    <form action="${pageContext.request.contextPath}/encounter/oscarMeasurements/AddMeasurementType"
          method="post"
          data-on-submit="measurements.type.validate"
          data-msg-type="Please enter a type"
          data-msg-desc="Please enter a type description"
          data-msg-display="Please enter a display name">
        <table class="MainTable" id="scrollNumber1" role="presentation">
            <tr class="MainTableTopRow">
                <td class="MainTableTopRowLeftColumn"><fmt:message key="encounter.Measurements.msgMeasurements"/></td>
                <td class="MainTableTopRowRightColumn">
                    <table class="TopStatusBar" role="presentation">
                        <tr>
                            <td><fmt:message key="encounter.Measurements.msgAddMeasurementType"/></td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td class="MainTableLeftColumn"></td>
                <td class="MainTableRightColumn">
                    <table role="presentation" style="border-spacing:4px; width:400px;">
                        <tr>
                            <td>
                                <table role="presentation">
                                    <tr>
                                        <td colspan="2">
                                            <carlos:messages value="${actionMessages}" cssClass="actionMessage"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <th align="left" class="td.tite" style="width:5px;"><label for="type"><fmt:message key="encounter.oscarMeasurements.Measurements.headingType"/></label></th>
                                        <td><input type="text" name="type" id="type"/></td>
                                    </tr>
                                    <tr>
                                        <th align="left" class="td.tite"><label for="typeDesc"><fmt:message key="encounter.oscarMeasurements.Measurements.headingTypeDesc"/></label></th>
                                        <td><input type="text" name="typeDesc" id="typeDesc"/></td>
                                    </tr>
                                    <tr>
                                        <th align="left" class="td.tite" style="width:50px;"><label for="typeDisplayName"><fmt:message key="encounter.oscarMeasurements.Measurements.headingDisplayName"/></label></th>
                                        <td><input type="text" name="typeDisplayName" id="typeDisplayName"/></td>
                                    </tr>
                                    <tr>
                                        <th align="left" class="td.tite"><label for="measuringInstrc"><fmt:message key="encounter.oscarMeasurements.Measurements.headingMeasuringInstrc"/></label></th>
                                        <td><input type="text" name="measuringInstrc" id="measuringInstrc"/></td>
                                    </tr>
                                    <tr>
                                        <th align="left" class="td.tite"><label for="validation"><fmt:message key="encounter.oscarMeasurements.Measurements.headingValidation"/></label></th>
                                        <td><select name="validation" id="validation">
                                            <c:forEach var="validation" items="${page.rules}">
                                                <option value="${carlos:forHtmlAttribute(validation.id)}">
                                                    <carlos:encode value="${validation.name}"/>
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
                                                    <td><input type="submit" name="submit"
                                                               value="<fmt:message key='encounter.oscarMeasurements.MeasurementsAction.addBtn'/>"/>
                                                    </td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
                                </table>
                                <input type="hidden" name="msgBetween"
                                       value="<fmt:message key='encounter.oscarMeasurements.AddMeasurementType.duplicateType'/>"/>
                                <input type="hidden" name="msgBetween"
                                       value="<fmt:message key='encounter.oscarMeasurements.AddMeasurementType.successful'/>"/>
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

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
    </head>

    <body class="BodyStyle">
    <c:if test="${not empty actionErrors}">
        <div class="action-errors">
            <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
        </div>
    </c:if>
    <form action="${pageContext.request.contextPath}/encounter/oscarMeasurements/EditMeasurementStyle" method="post">
        <table class="MainTable" id="scrollNumber1" role="presentation">
            <tr class="MainTableTopRow">
                <td class="MainTableTopRowLeftColumn"><fmt:message key="encounter.Measurements.msgMeasurements"/></td>
                <td class="MainTableTopRowRightColumn" style="width:400px;">
                    <table class="TopStatusBar" role="presentation">
                        <tr>
                            <td><fmt:message key="encounter.oscarMeasurements.MeasurementsAction.modifyMeasurementStyleBtn"/></td>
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
                                        <td align="left"><fmt:message key="encounter.oscarMeasurements.SelectMeasurementGroup.msgCurrentStyleSheet"/>
                                            <carlos:encode value="${page.groupName}"/>: <c:if test="${not empty page.css}">
                                                <carlos:encode value="${page.css}"/>
                                            </c:if></td>
                                    </tr>
                                    <tr>
                                        <td><fmt:message key="encounter.oscarMeasurements.SelectMeasurementGroup.msgChangeTo"/>:
                                            <select name="styleSheet" style="width:250px;"
                                                    aria-label="<fmt:message key='encounter.oscarMeasurements.SelectMeasurementGroup.msgChangeTo'/>">
                                                <c:forEach var="allStyleSheet" items="${page.allStyleSheets}">
                                                    <option value="${carlos:forHtmlAttribute(allStyleSheet.cssId)}">
                                                        <carlos:encode value="${allStyleSheet.styleSheetName}"/>
                                                    </option>
                                                </c:forEach>
                                            </select></td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <table role="presentation">
                                                <tr>
                                                    <td><input type="submit"
                                                               value="<fmt:message key='encounter.oscarMeasurements.MeasurementsAction.okBtn'/>"/></td>
                                                    <td><input type="button" name="Button"
                                                               value="<fmt:message key='global.btnCancel'/>"
                                                               data-on-click="close-window"></td>
                                                </tr>
                                            </table>
                                            <input type="hidden" name="groupName"
                                                   value="${carlos:forHtmlAttribute(page.groupName)}"/>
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

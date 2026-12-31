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

<%
    if (session.getAttribute("user") == null) response.sendRedirect(request.getContextPath() + "/logoutPage");
%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>


<link rel="stylesheet" type="text/css" href="<%= request.getContextPath() %>/css/encounterStyles.css">
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title><fmt:message key="encounter.Measurements.msgSelectMeasurementGroup"/></title>

        <script type="text/javascript">
            function confirmDelete() {
                var selected = document.getElementById("selectedGroupName").value;
                return selected !== "" && confirm("Are you sure you want to delete " + selected + " group?");
            }

        </script>

    </head>

    <body class="BodyStyle" vlink="#0000FF">
    <!--  -->
    <c:if test="${not empty actionErrors}">
        <div class="action-errors">
            <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
        </div>
    </c:if>
    <form action="${pageContext.request.contextPath}/encounter/oscarMeasurements/SelectMeasurementGroupTypes" method="post">
        <table class="MainTable" id="scrollNumber1" name="encounterTable">
            <tr class="MainTableTopRow">
                <td class="MainTableTopRowLeftColumn"><fmt:message key="encounter.Measurements.msgMeasurements"/></td>
                <td class="MainTableTopRowRightColumn" width="400">
                    <table class="TopStatusBar">
                        <tr>
                            <td><fmt:message key="encounter.Measurements.msgSelectMeasurementGroup"/></td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td class="MainTableLeftColumn"></td>
                <td class="MainTableRightColumn">
                    <table border=0 cellspacing=4 width=800>
                        <tr>
                            <td>
                                <table>
                                    <tr>
                                        <td>
                                    <tr>
                                        <td align="left"><fmt:message key="encounter.oscarMeasurements.SelectMeasurementGroup.selectGroup"/>
                                            <select name="selectedGroupName" id="selectedGroupName">
                                                <c:forEach var="group" items="${groups}">
                                                    <option value="<carlos:encode value='${group}' context="htmlAttribute"/>">
                                                            <carlos:encode value='${group}'/>
                                                    </option>
                                                </c:forEach>
                                            </select></td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <table>
                                                <tr>
                                                    <td><input type="button" name="Button"
                                                               value="<fmt:message key="global.btnClose"/>"
                                                               onClick="window.close()"></td>
                                                    <td><input type="submit"
                                                               value="<fmt:message key="encounter.oscarMeasurements.MeasurementsAction.modifyMeasurementTypeBtn"/>"/></td>
                                                    <td><input type="submit" formaction="${pageContext.request.contextPath}/encounter/oscarMeasurements/SelectMeasurementGroupStyle"
                                                               value="<fmt:message key="encounter.oscarMeasurements.MeasurementsAction.modifyMeasurementStyleBtn"/>"/></td>
                                                    <td><input type="submit" formaction="${pageContext.request.contextPath}/encounter/oscarMeasurements/SelectMeasurementGroupDecisionSupport"
                                                               value="Modify Decision Support for Group"/></td>
                                                    <td><input type="submit" formaction="${pageContext.request.contextPath}/encounter/oscarMeasurements/DeleteMeasurementGroup"
                                                               value="<fmt:message key="encounter.oscarMeasurements.MeasurementsAction.deleteBtn"/>"
                                                               onclick="return confirmDelete();"/></td>
                                                </tr>
                                            </table>
                                        </td>
                                    </tr>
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

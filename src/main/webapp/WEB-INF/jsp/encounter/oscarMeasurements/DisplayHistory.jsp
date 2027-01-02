<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  Page role: Renders `DisplayHistory.jsp` for the CARLOS EMR workflow.
  Expected request model data includes: measurementsData.
  Keep request setup in the paired action and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%@ page import="io.github.carlos_emr.carlos.utility.ScreenInput" %>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%
    if (session.getAttribute("user") == null) {
        response.sendRedirect(request.getContextPath() + "/logoutPage");
        return;
    }
    String userroleName = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>

<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<%
    Integer patientNumber = (Integer) request.getAttribute("demographicNo");
    if (patientNumber == null) {
        ScreenInput.badRequest(response, out, "Open measurement history from a patient chart.");
        return;
    }
    String demo = patientNumber.toString();
%>
<!DOCTYPE html>
<html>

    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="encounter.Index.oldMeasurements"/>
        </title>
        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">

        <script src="<%= request.getContextPath() %>/js/global.js"></script>

        <link href="<%=request.getContextPath() %>/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet" type="text/css">
        <link href="<%=request.getContextPath() %>/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css" rel="stylesheet" type="text/css">
        <script src="<%=request.getContextPath() %>/library/jquery/jquery-3.7.1.min.js"></script>
        <script src="<%=request.getContextPath() %>/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js"></script>
        <script src="<%=request.getContextPath() %>/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js"></script>

        <script>
            // NOTE
            // if 404 ie no translation available at URL eg https://localhost:8443/oscar/library/DataTables/i18n/en-GB.json
            // the data table display will resort to a default of american english
            jQuery(document).ready(function () {
                jQuery('#tblDiscs').DataTable({
                    "order": [],
                    "bPaginate": false,
                    "searching": false,
                    "language": {
                        "url": "<%=request.getContextPath() %>/library/DataTables/i18n/<fmt:message key="global.i18n.datatablescode"/>.json"
                    }
                });
            });
        </script>

        <style type="text/css" media="print">
            .DoNotPrint {
                display: none;
            }
        </style>
    </head>
    <body
            onload="window.focus();">
    <% 
    java.util.List<String> actionErrors = (java.util.List<String>) request.getAttribute("actionErrors");
    if (actionErrors != null && !actionErrors.isEmpty()) {
%>
    <div class="action-errors">
        <ul>
            <% for (String error : actionErrors) { %>
                <li><%= error %></li>
            <% } %>
        </ul>
    </div>
<% } %>
    <form action="${pageContext.request.contextPath}/encounter/oscarMeasurements/DeleteData2" method="post">
        <input type="hidden" name="demographicNo" value="<%=demo%>">

        <table style="border-width: 2px; width: 100%; border-spacing: 0px; ">
            <c:if test="${not empty messages}">
                <tr>
                    <td>
                        <c:forEach var="msg" items="${messages}">
                            <div class="alert">
                                ${msg}
                            </div>
                        </c:forEach>
                    </td>
                </tr>
            </c:if>
            <tr>
                <td>

                    <table style="border-width: 1px; width: 100%; border-spacing: 0px; border-color:black; border-style: solid; ">
                        <tr>
                            <td style="width: 100%; text-align: center;" class="Cell">
                                <div class="Field2"><fmt:message key="oscarMDS.segmentDisplay.formDetailResults"/></div>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <table style="width: 100%; border-spacing: 0px;">
                                    <tr>
                                        <td>

                                            <table style="width: 66%; border-spacing: 0px;">
                                                <tr>
                                                    <td>
                                                        <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formPatientName"/>: </strong>
                                                            <oscar:nameage demographicNo="<%=demo%>"/></div>

                                                    </td>
                                                    <td>
                                                    </td>
                                                </tr>
                                                <tr>
                                                    <td>
                                                    </td>
                                                    <td>
                                                    </td>
                                                </tr>
                                            </table>

                                        </td>
                                        <td style="width: 33%;"></td>
                                    </tr>
                                </table>

                            </td>
                        </tr>
                    </table>

                </td>
            </tr>
            <tr>
                <td>

                    <c:if test="${historyPage gt 0 or measurementsData.moreReadings}">
                        <p class="mb-1">
                            <fmt:message key="dms.incomingDocs.page"/> <c:out value="${historyPage + 1}"/>
                            <c:if test="${measurementsData.moreReadings}"> · <fmt:message key="global.nextPage"/> ↓</c:if>
                        </p>
                    </c:if>
                    <table id="tblDiscs" class="table table-sm table-striped">
                        <thead>
                            <tr>
                                <th class="Header">
                                    <fmt:message key="encounter.oscarMeasurements.displayHistory.headingType"/>
                                </th>
                                <th class="Header">
                                    <fmt:message key="encounter.oscarMeasurements.displayHistory.headingProvider"/>
                                </th>
                                <th class="Header">
                                    <fmt:message key="encounter.oscarMeasurements.displayHistory.headingMeasuringInstruction"/>
                                </th>
                                <th class="Header">
                                    <fmt:message key="encounter.oscarMeasurements.displayHistory.headingData"/>
                                </th>
                                <th class="Header">
                                    <fmt:message key="encounter.oscarMeasurements.displayHistory.headingComments"/>
                                </th>
                                <th class="Header">
                                    <fmt:message key="encounter.oscarMeasurements.displayHistory.headingObservationDate"/>
                                </th>
                                <th class="Header">
                                    <fmt:message key="encounter.oscarMeasurements.displayHistory.headingDateEntered"/>
                                </th>
                                <!-- Delete column shown only if user has rights -->
                                <security:oscarSec roleName="<%=userroleName%>" objectName="_flowsheet" rights="w">
                                    <th class="Header DoNotPrint">
                                        <fmt:message key="encounter.oscarMeasurements.displayHistory.headingDelete"/>
                                    </th>
                                </security:oscarSec>
                            </tr>
                        </thead>

                        <tbody>
                            <c:forEach var="data" items="${measurementsData.measurementsDataVector}" varStatus="ctr">

                                <tr class="data">
                                    <!-- Type -->
                                    <td>
                                        <a title="${carlos:forHtmlAttribute(data.typeDescription)}">${carlos:forHtml(data.type)}</a>
                                    </td>

                                    <!-- Provider -->
                                    <td>
                                        ${carlos:forHtml(data.providerFirstName)} ${carlos:forHtml(data.providerLastName)}
                                    </td>

                                    <!-- Measuring Instruction -->
                                    <td>
                                        <c:choose>
                                            <c:when test="${data.measuringInstrc == 'NULL'}">&nbsp;</c:when>
                                            <%-- The instruction is stored per reading from the entry form's inputMInstrc-* field,
                                                 so it is user-controlled text and must be encoded. --%>
                                            <c:otherwise>${carlos:forHtml(data.measuringInstrc)}</c:otherwise>
                                        </c:choose>
                                    </td>

                                    <!-- Data Field -->
                                    <td title="data">${carlos:forHtmlContent(data.dataField)}
                                        <c:if test="${data.sourceLabNo != null}">
                                            <a class="source-lab" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/lab/CA/ALL/ViewLabDisplay?segmentID=${carlos:forHtmlAttribute(carlos:forUriComponent(data.sourceLabNo))}"
                                               target="_blank" rel="noopener"><fmt:message key="encounter.oscarMeasurements.sourceLab"/></a>
                                        </c:if>
                                    </td>

                                    <!-- Comments -->
                                    <td title="comments">${carlos:forHtmlContent(data.comments)}</td>

                                    <!-- Observation Date -->
                                    <td title="observed date">
                                        <fmt:formatDate value="${data.dateObservedAsDate}" pattern="yyyy-MM-dd"/>
                                    </td>

                                    <!-- Date Entered -->
                                    <td title="entered date">
                                        <fmt:formatDate value="${data.dateEnteredAsDate}" pattern="yyyy-MM-dd"/>
                                    </td>

                                    <!-- Delete Checkbox (only render if user has write rights) -->
                                    <security:oscarSec roleName="<%=userroleName%>" objectName="_flowsheet" rights="w">
                                        <td class="DoNotPrint">
                                            <input type="checkbox" name="deleteCheckbox" value="${data.id}">
                                        </td>
                                    </security:oscarSec>

                                </tr>
                            </c:forEach>
                        </tbody>
                    </table>
            <tr>
                <td>
                    <table>
                        <tr>
                            <c:if test="${historyPage gt 0 or measurementsData.moreReadings}">
                                <td>
                                    <c:if test="${historyPage gt 0}">
                                        <c:url var="previousHistory" value="/encounter/oscarMeasurements/SetupDisplayHistory">
                                            <c:param name="demographicNo" value="${demographicNo}"/>
                                            <c:param name="type" value="${type}"/>
                                            <c:param name="historyPage" value="${historyPage - 1}"/>
                                        </c:url>
                                        <a rel="prev" href="${carlos:forHtmlAttribute(previousHistory)}"><fmt:message key="global.previousPage"/></a>
                                    </c:if>
                                    <strong><c:out value="${historyPage + 1}"/></strong>
                                    <c:if test="${measurementsData.moreReadings}">
                                        <c:url var="nextHistory" value="/encounter/oscarMeasurements/SetupDisplayHistory">
                                            <c:param name="demographicNo" value="${demographicNo}"/>
                                            <c:param name="type" value="${type}"/>
                                            <c:param name="historyPage" value="${historyPage + 1}"/>
                                        </c:url>
                                        <a rel="next" href="${carlos:forHtmlAttribute(nextHistory)}"><fmt:message key="global.nextPage"/></a>
                                    </c:if>
                                </td>
                            </c:if>
                            <!-- Old Measurements Index button -->
                            <td>
                                <input type="button" name="Button" class="btn DoNotPrint"
                                    value="<fmt:message key="encounter.oscarMeasurements.oldmesurementindex"/>"
                                    onclick="javascript: popupPage(300,800,'<%=request.getContextPath()%>/encounter/oscarMeasurements/SetupHistoryIndex?demographicNo=<%=demo%>')">
                            </td>

                            <!-- Print button -->
                            <td>
                                <input type="button" name="Button" class="btn DoNotPrint"
                                    value="<fmt:message key="encounter.formFemaleAnnual.btnPrintPage"/>"
                                    onclick="window.print()">
                            </td>

                            <!-- Close button -->
                            <td>
                                <input type="button" name="Button" class="btn DoNotPrint"
                                    value="<fmt:message key="global.btnClose"/>"
                                    onclick="window.close()">
                            </td>

                            <!-- Delete button (only show if user has rights AND there is at least one row) -->
                            <security:oscarSec roleName="<%=userroleName%>" objectName="_flowsheet" rights="w">
                                <c:if test="${not empty measurementsData.measurementsDataVector}">
                                    <td>
                                        <input type="button" name="Button" class="btn DoNotPrint"
                                            value="<fmt:message key="encounter.oscarMeasurements.displayHistory.headingDelete"/>"
                                            onclick="submit();">
                                    </td>
                                </c:if>
                            </security:oscarSec>

                            <%-- The loop-scoped 'data' variable no longer exists here. All rows
                                 describe this measurement type; use its first row's plot capability. --%>
                            <c:if test="${not empty measurementsData.measurementsDataVector and not empty measurementsData.measurementsDataVector[0].canPlot}">
                                <td>
                                    <input type="button" name="Button" class="btn DoNotPrint"
                                        value="<fmt:message key="encounter.oscarMeasurements.displayHistory.plot"/>"
                                        onclick="javascript: popupPage(600,1000,'<%=request.getContextPath()%>/encounter/GraphMeasurements?demographic_no=<%=demo%>&type=${carlos:forJavaScriptAttribute(carlos:forUriComponent(type))}')">
                                </td>
                            </c:if>
                        </tr>
                    </table>
                </td>
            </tr>
        </table>
        <c:if test="${not empty type}">
            <input type="hidden" name="type" value="${carlos:forHtmlAttribute(type)}">
        </c:if>
    </form>
    </body>
</html>

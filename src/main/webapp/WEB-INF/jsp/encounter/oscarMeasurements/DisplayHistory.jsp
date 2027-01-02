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
  Expected request model data includes: page (CarlosMeasurementHistoryViewModel.HistoryPage).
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
        <title><fmt:message key="encounter.Index.oldMeasurements"/></title>
        <base href="${pageContext.request.contextPath}/">
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
        <carlos:stylesheet href="/css/encounter/measurementHistoryPrint.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js" defer="defer"/>
        <carlos:script src="/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/dataTable.js" defer="defer"/>
        <carlos:script src="/js/encounter/measurements/carlosMeasurementHistory.js" defer="defer"/>
    </head>
    <body>
    <c:if test="${not empty actionErrors}">
        <div class="action-errors">
            <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
        </div>
    </c:if>
    <form action="${pageContext.request.contextPath}/encounter/oscarMeasurements/DeleteData" method="post"
          data-start="measurements.historyFocus">
        <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(page.demo)}">

        <table style="border-width: 2px; width: 100%; border-spacing: 0;" role="presentation">
            <c:if test="${not empty messages}">
                <tr>
                    <td>
                        <c:forEach var="msg" items="${messages}">
                            <div class="alert">
                                <carlos:encode value="${msg}"/>
                            </div>
                        </c:forEach>
                    </td>
                </tr>
            </c:if>
            <tr>
                <td>
                    <table style="border-width: 1px; width: 100%; border-spacing: 0; border-color: black; border-style: solid;" role="presentation">
                        <tr>
                            <td style="width: 100%; text-align: center;" class="Cell">
                                <div class="Field2"><fmt:message key="oscarMDS.segmentDisplay.formDetailResults"/></div>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <table style="width: 100%; border-spacing: 0;" role="presentation">
                                    <tr>
                                        <td>
                                            <table style="width: 66%; border-spacing: 0;" role="presentation">
                                                <tr>
                                                    <td>
                                                        <div class="FieldData"><strong><fmt:message key="oscarMDS.segmentDisplay.formPatientName"/>: </strong>
                                                            <carlos:encode value="${page.patientNameAge}"/></div>
                                                    </td>
                                                    <td></td>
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
                    <c:if test="${page.historyPage gt 0 or page.moreReadings}">
                        <p class="mb-1">
                            <fmt:message key="dms.incomingDocs.page"/> <carlos:encode value="${page.pageNumber}"/>
                            <c:if test="${page.moreReadings}"> · <fmt:message key="global.nextPage"/> ↓</c:if>
                        </p>
                    </c:if>
                    <table id="tblDiscs" class="table table-sm table-striped"
                           data-start="data-table"
                           data-order="[]"
                           data-paging="false"
                           data-searching="false"
                           data-language="${carlos:forJsonAttribute(page.dataTablesLanguage)}">
                        <thead>
                            <tr>
                                <th scope="col" class="Header">
                                    <fmt:message key="encounter.oscarMeasurements.displayHistory.headingType"/>
                                </th>
                                <th scope="col" class="Header">
                                    <fmt:message key="encounter.oscarMeasurements.displayHistory.headingProvider"/>
                                </th>
                                <th scope="col" class="Header">
                                    <fmt:message key="encounter.oscarMeasurements.displayHistory.headingMeasuringInstruction"/>
                                </th>
                                <th scope="col" class="Header">
                                    <fmt:message key="encounter.oscarMeasurements.displayHistory.headingData"/>
                                </th>
                                <th scope="col" class="Header">
                                    <fmt:message key="encounter.oscarMeasurements.displayHistory.headingComments"/>
                                </th>
                                <th scope="col" class="Header">
                                    <fmt:message key="encounter.oscarMeasurements.displayHistory.headingObservationDate"/>
                                </th>
                                <th scope="col" class="Header">
                                    <fmt:message key="encounter.oscarMeasurements.displayHistory.headingDateEntered"/>
                                </th>
                                <c:if test="${page.canDelete}">
                                    <th scope="col" class="Header DoNotPrint">
                                        <fmt:message key="encounter.oscarMeasurements.displayHistory.headingDelete"/>
                                    </th>
                                </c:if>
                            </tr>
                        </thead>

                        <tbody>
                            <c:forEach var="data" items="${page.rows}">
                                <tr class="data">
                                    <td>
                                        <a title="${carlos:forHtmlAttribute(data.typeDescription)}"><carlos:encode value="${data.type}"/></a>
                                    </td>
                                    <td>
                                        <carlos:encode value="${data.providerName}"/>
                                    </td>
                                    <td>
                                        <c:choose>
                                            <c:when test="${data.blankInstruction}">&nbsp;</c:when>
                                            <c:otherwise><carlos:encode value="${data.measuringInstrc}"/></c:otherwise>
                                        </c:choose>
                                    </td>
                                    <td title="data"><carlos:encode value="${data.dataField}"/>
                                        <c:if test="${not empty data.sourceLabUrl}">
                                            <a class="source-lab" href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(data.sourceLabUrl)}"
                                               target="_blank" rel="noopener"><fmt:message key="encounter.oscarMeasurements.sourceLab"/></a>
                                        </c:if>
                                    </td>
                                    <td title="comments"><carlos:encode value="${data.comments}"/></td>
                                    <td title="observed date"><carlos:encode value="${data.dateObserved}"/></td>
                                    <td title="entered date"><carlos:encode value="${data.dateEntered}"/></td>
                                    <c:if test="${page.canDelete}">
                                        <td class="DoNotPrint">
                                            <input type="checkbox" name="deleteCheckbox" value="${carlos:forHtmlAttribute(data.id)}"
                                                   aria-label="<fmt:message key='encounter.oscarMeasurements.displayHistory.headingDelete'/>"/>
                                        </td>
                                    </c:if>
                                </tr>
                            </c:forEach>
                        </tbody>
                    </table>
                </td>
            </tr>
            <tr>
                <td>
                    <table role="presentation">
                        <tr>
                            <c:if test="${page.historyPage gt 0 or page.moreReadings}">
                                <td>
                                    <c:if test="${not empty page.previousPageUrl}">
                                        <a rel="prev" href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.previousPageUrl)}"><fmt:message key="global.previousPage"/></a>
                                    </c:if>
                                    <strong><carlos:encode value="${page.pageNumber}"/></strong>
                                    <c:if test="${not empty page.nextPageUrl}">
                                        <a rel="next" href="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.nextPageUrl)}"><fmt:message key="global.nextPage"/></a>
                                    </c:if>
                                </td>
                            </c:if>
                            <td>
                                <input type="button" name="Button" class="btn DoNotPrint"
                                       value="<fmt:message key='encounter.oscarMeasurements.oldmesurementindex'/>"
                                       data-on-click="measurements.historyPopup"
                                       data-popup-height="300"
                                       data-popup-width="800"
                                       data-popup-url="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.historyIndexUrl)}">
                            </td>
                            <td>
                                <input type="button" name="Button" class="btn DoNotPrint"
                                       value="<fmt:message key='encounter.formFemaleAnnual.btnPrintPage'/>"
                                       data-on-click="print-page">
                            </td>
                            <td>
                                <input type="button" name="Button" class="btn DoNotPrint"
                                       value="<fmt:message key='global.btnClose'/>"
                                       data-on-click="close-window">
                            </td>
                            <c:if test="${page.canDelete and not empty page.rows}">
                                <td>
                                    <input type="submit" name="Button" class="btn DoNotPrint"
                                           value="<fmt:message key='encounter.oscarMeasurements.displayHistory.headingDelete'/>">
                                </td>
                            </c:if>
                            <c:if test="${page.canPlot}">
                                <td>
                                    <input type="button" name="Button" class="btn DoNotPrint"
                                           value="<fmt:message key='encounter.oscarMeasurements.displayHistory.plot'/>"
                                           data-on-click="measurements.historyPopup"
                                           data-popup-height="600"
                                           data-popup-width="1000"
                                           data-popup-url="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.graphUrl)}">
                                </td>
                            </c:if>
                        </tr>
                    </table>
                </td>
            </tr>
        </table>
        <input type="hidden" name="type" value="${carlos:forHtmlAttribute(page.type)}">
    </form>
    </body>
</html>

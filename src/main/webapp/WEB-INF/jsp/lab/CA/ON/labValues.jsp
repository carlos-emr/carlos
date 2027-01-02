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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${ctx}/images/favicon.ico"/>
    <title><fmt:message key="oscarMDS.segmentDisplay.title"/></title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
    <carlos:stylesheet href="/css/lab/labValues.css"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js" defer="defer"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/dataTable.js" defer="defer"/>
    <carlos:script src="/js/lab/labValues.js" defer="defer"/>
</head>
<body>
<c:choose>
    <c:when test="${not page.validDemographic}">
        <div data-start="lab.invalidDemographic" data-message="The demographic number is not valid"></div>
    </c:when>
    <c:otherwise>
        <div class="container">
            <table role="presentation">
                <tr>
                    <td>
                        <div class="Field2 align-center">
                            <fmt:message key="oscarMDS.segmentDisplay.formDetailResults"/>
                        </div>
                    </td>
                </tr>
                <tr>
                    <td>
                        <table role="presentation">
                            <tr>
                                <td>
                                    <div class="FieldData">
                                        <strong><fmt:message key="oscarMDS.segmentDisplay.formPatientName"/>: </strong>
                                        <carlos:encode value="${page.patientName}"/>
                                    </div>
                                </td>
                                <td>
                                    <div class="no-wrap">
                                        <strong><fmt:message key="oscarMDS.segmentDisplay.formSex"/>: </strong>
                                        <carlos:encode value="${page.sex}"/>
                                    </div>
                                </td>
                                <td style="width:33%;"></td>
                            </tr>
                            <tr>
                                <td>
                                    <div class="FieldData">
                                        <strong><fmt:message key="oscarMDS.segmentDisplay.formDateBirth"/>: </strong>
                                        <carlos:encode value="${page.dateOfBirth}"/>
                                    </div>
                                </td>
                                <td>
                                    <div class="FieldData">
                                        <strong><fmt:message key="oscarMDS.segmentDisplay.formAge"/>: </strong>
                                        <carlos:encode value="${page.age}"/>
                                    </div>
                                </td>
                                <td></td>
                            </tr>
                        </table>
                    </td>
                </tr>
                <tr>
                    <td>
                        <c:if test="${page.incompleteHistory}">
                            <p class="alert alert-warning" role="alert">
                                <fmt:message key="lab.measurementHistory.unmatched"/>
                            </p>
                        </c:if>
                        <c:if test="${page.emptyHistory}">
                            <p class="alert alert-info" data-carlos-lab-history-unavailable="true">
                                <fmt:message key="lab.measurementHistory.unavailable"/>
                            </p>
                        </c:if>
                        <table id="tblDiscs" class="table table-sm table-striped"
                               data-start="data-table"
                               data-order="[]"
                               data-paging="false"
                               data-searching="false">
                            <thead>
                            <tr class="Field2">
                                <th scope="col" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formTestName"/></th>
                                <th scope="col" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formResult"/></th>
                                <th scope="col" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formAbn"/></th>
                                <th scope="col" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formReferenceRange"/></th>
                                <th scope="col" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formUnits"/></th>
                                <th scope="col" class="Cell"><fmt:message key="oscarMDS.segmentDisplay.formDateTimeCompleted"/></th>
                            </tr>
                            </thead>
                            <tbody>
                            <c:forEach items="${page.rows}" var="row">
                                <tr class="${carlos:forHtmlAttribute(row.lineClass)}">
                                    <td><carlos:encode value="${row.testName}"/></td>
                                    <td><carlos:encode value="${row.result}" context="htmlWithBreakMarkers"/></td>
                                    <td><carlos:encode value="${row.abn}"/></td>
                                    <td><carlos:encode value="${row.range}"/></td>
                                    <td><carlos:encode value="${row.units}"/></td>
                                    <td><carlos:encode value="${row.collectionDate}"/></td>
                                </tr>
                            </c:forEach>
                            </tbody>
                        </table>
                    </td>
                </tr>
                <tr>
                    <td>
                        <table class="MainTableBottomRowRightColumn lab-values-footer" role="presentation">
                            <tr>
                                <td class="align-left">
                                    <fmt:message key="global.btnClose" var="btnCloseLabel"/>
                                    <fmt:message key="global.btnPrint" var="btnPrintLabel"/>
                                    <input type="button" class="btn btn-danger DoNotPrint"
                                           value=" ${carlos:forHtmlAttribute(btnCloseLabel)} "
                                           data-on-click="close-window"/>
                                    <input type="button" class="btn DoNotPrint"
                                           value=" ${carlos:forHtmlAttribute(btnPrintLabel)} "
                                           data-on-click="print-page"/>
                                    <input type="button" value="Plot" class="btn btn-primary DoNotPrint"
                                           data-on-click="lab.openPlot"
                                           data-plot-url="${carlos:forHtmlAttribute(page.plotUrl)}"/>
                                </td>
                            </tr>
                        </table>
                    </td>
                </tr>
            </table>
        </div>
    </c:otherwise>
</c:choose>
</body>
</html>

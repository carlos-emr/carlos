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
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${ctx}/images/favicon.ico"/>
    <meta charset="UTF-8"/>
    <title><fmt:message key="oscarMDS.index.title"/></title>
    <meta name="viewport" content="width=device-width, initial-scale=1.0"/>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/share/css/searchBox.css"/>
    <carlos:stylesheet href="/share/css/global.css"/>
    <carlos:stylesheet href="/share/css/transitions.css"/>
    <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js" defer="defer"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js" defer="defer"/>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/dataTable.js" defer="defer"/>
    <carlos:script src="/js/lab/demographicLab.js" defer="defer"/>
</head>
<body>
<c:if test="${page.showCdsSourceFields}">
    <fmt:setBundle basename="cdsImportMessages" var="sourceMessages"/>
    <div>
        <a class="cds-source-fields-link" href="${carlos:forHtmlAttribute(page.cdsSourceFieldsUrl)}"
           target="_blank" rel="noopener"><fmt:message key="sourceFieldsLink" bundle="${sourceMessages}"/></a>
    </div>
</c:if>
<div class="container-fluid mt-2" data-start="lab.demographicLab" data-settings="${carlos:forJsonAttribute(page.settings)}">
    <form name="reassignForm" method="post" action="${ctx}/oscarMDS/ReportReassign" id="lab_form">
        <input type="hidden" name="providerNo" value="${carlos:forHtmlAttribute(page.providerNo)}"/>
        <input type="hidden" name="searchProviderNo" value="${carlos:forHtmlAttribute(page.searchProviderNo)}"/>
        <input type="hidden" name="status" value="${carlos:forHtmlAttribute(page.ackStatus)}"/>
        <input type="hidden" name="selectedProviders" value=""/>
        <input type="hidden" name="selectedFavorites" value=""/>

        <div class="page-header-bar d-flex align-items-center justify-content-between py-2 mb-3 border-bottom" id="header">
            <div class="d-flex align-items-center gap-2">
                <i class="fa-solid fa-flask"></i>
                <span class="fw-semibold">
                    <c:choose>
                        <c:when test="${not page.hasDemographicNo}">
                            <c:choose>
                                <c:when test="${page.ackStatus eq 'N'}"><fmt:message key="oscarMDS.index.msgNewLabReportsFor"/></c:when>
                                <c:when test="${page.ackStatus eq 'A'}"><fmt:message key="oscarMDS.index.msgAcknowledgedLabReportsFor"/></c:when>
                                <c:otherwise><fmt:message key="oscarMDS.index.msgAllLabReportsFor"/></c:otherwise>
                            </c:choose>
                            <c:choose>
                                <c:when test="${empty page.searchProviderNo}"><fmt:message key="oscarMDS.index.msgAllPhysicians"/></c:when>
                                <c:when test="${page.searchProviderNo eq '0'}"><fmt:message key="oscarMDS.index.msgUnclaimed"/></c:when>
                                <c:otherwise><carlos:encode value="${page.searchProviderName}"/></c:otherwise>
                            </c:choose>
                        </c:when>
                        <c:otherwise><fmt:message key="oscarMDS.index.title"/></c:otherwise>
                    </c:choose>
                </span>
            </div>
            <div class="d-flex align-items-center gap-2">
                <c:if test="${not page.hasDemographicNo}">
                    <a class="btn btn-outline-secondary btn-sm" href="${carlos:forHtmlAttribute(page.searchUrl)}">
                        <fmt:message key="oscarMDS.index.btnSearch"/>
                    </a>
                </c:if>
                <c:if test="${page.hasLabsAndNoDemographicNo}">
                    <button type="button" class="btn btn-outline-primary btn-sm" data-on-click="lab.demographicLab.forward">
                        <fmt:message key="oscarMDS.index.btnForward"/>
                    </button>
                    <button type="button" class="btn btn-outline-primary btn-sm" data-on-click="lab.demographicLab.file">
                        <fmt:message key="oscarMDS.index.btnFile"/>
                    </button>
                    <fmt:message key="global.uploadWarningBody" var="uploadWarningTitle"/>
                    <span title="${carlos:forHtmlAttribute(uploadWarningTitle)}" style="cursor:pointer;">
                        <img src="${ctx}/images/icon_alertsml.gif" alt="warning"/>
                    </span>
                </c:if>
                <button type="button" class="btn btn-secondary btn-sm" data-on-click="close-window">
                    <fmt:message key="oscarMDS.index.btnClose"/>
                </button>
            </div>
        </div>

        <p class="mb-2"><output id="labListStatus" role="status"></output></p>

        <div class="bg-light border rounded p-3">
            <table id="labResultsTbl" class="table table-bordered table-hover table-sm"
                   data-start="data-table"
                   data-page-length="25"
                   data-order="[]"
                   data-language="${carlos:forJsonAttribute(page.dataTablesLanguage)}">
                <thead>
                <tr>
                    <c:if test="${page.hasLabsAndNoDemographicNo}">
                        <th scope="col" data-orderable="false">
                            <label for="checkA" class="visually-hidden"><fmt:message key="encounter.oscarConsultationRequest.AttachDocPopup.selectAll"/></label>
                            <input type="checkbox" id="checkA" name="checkA" data-on-change="lab.demographicLab.checkAll"/>
                        </th>
                    </c:if>
                    <th scope="col"><fmt:message key="oscarMDS.index.msgDateTest"/></th>
                    <th scope="col"><fmt:message key="oscarMDS.index.msgLabel"/></th>
                    <th scope="col"><fmt:message key="oscarMDS.index.msgRequestingClient"/></th>
                    <th scope="col"><fmt:message key="oscarMDS.index.msgResultStatus"/></th>
                    <th scope="col"><fmt:message key="oscarMDS.index.msgReportStatus"/></th>
                    <th scope="col"><fmt:message key="oscarMDS.index.msgDiscipline"/></th>
                </tr>
                </thead>
                <tbody>
                <c:forEach items="${page.rows}" var="row" varStatus="loop">
                    <tr class="${carlos:forHtmlAttribute(row.rowClass)}">
                        <c:if test="${not page.hasDemographicNo}">
                            <td>
                                <label for="flaggedLab${loop.index}" class="visually-hidden"><fmt:message key="dms.incomingDocs.select"/> &#8212; <fmt:message key="oscarMDS.index.msgDateTest"/>: <carlos:encode value="${row.formattedDate}"/></label>
                                <input type="checkbox" id="flaggedLab${loop.index}" name="flaggedLabs"
                                       value="${carlos:forHtmlAttribute(row.segmentId)}"
                                       data-lab-type="${carlos:forHtmlAttribute(row.labType)}"/>
                            </td>
                        </c:if>
                        <td data-order="${carlos:forHtmlAttribute(row.dateOrder)}"><carlos:encode value="${row.formattedDate}"/></td>
                        <td>
                            <a href="${carlos:forHtmlAttribute(row.labUrl)}" data-on-click="open-window"
                               data-window="labreport" data-window-size="960x660">
                                <c:choose>
                                    <c:when test="${row.attachmentUnavailable}"><fmt:message key="oscarMDS.index.msgReportUnavailable"/></c:when>
                                    <c:otherwise><carlos:encode value="${row.label}"/></c:otherwise>
                                </c:choose>
                            </a>
                        </td>
                        <td><carlos:encode value="${row.requestingClient}"/></td>
                        <td>
                            <c:if test="${row.abnormal}">
                                <span class="text-danger fw-semibold"><fmt:message key="oscarMDS.index.msgAbnormal"/></span>
                            </c:if>
                        </td>
                        <td>
                            <c:choose>
                                <c:when test="${row.attachmentUnavailable}"></c:when>
                                <c:when test="${row.isFinal}"><fmt:message key="oscarMDS.index.msgFinal"/></c:when>
                                <c:otherwise><fmt:message key="oscarMDS.index.msgPartial"/></c:otherwise>
                            </c:choose>
                        </td>
                        <td><carlos:encode value="${row.discipline}"/></td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
        </div>
    </form>
</div>
</body>
</html>

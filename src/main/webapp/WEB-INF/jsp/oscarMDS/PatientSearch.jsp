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
<%--
    Patient Matching search page for laboratory reports.
    Model attribute `page` (PatientSearchViewModel) is provided by LabPatientController#showSearch.
    @see oscarMDS/ViewPatientSearch
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.i18n.datatablescode" var="dtLangCode"/>
<fmt:message key="oscarMDS.patientSearch.msgDobFormat" var="dobFormatMsg"/>
<fmt:message key="oscarMDS.patientSearch.errorPatientMatch" var="patientMatchErrorMsg"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="oscarMDS.segmentDisplay.patientSearch.title"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js" defer="defer"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js" defer="defer"/>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/mds/patientSearch.js" defer="defer"/>
    <style>
        .patient-row {
            cursor: pointer;
        }
        .patient-row:hover {
            background-color: #e8f4f8 !important;
        }
        .search-mode-label {
            cursor: pointer;
            margin-right: 12px;
            font-weight: normal;
        }
        .search-mode-label input[type="radio"] {
            margin-right: 4px;
        }
        .table-sm td, .table-sm th {
            padding: 0.35rem 0.5rem;
            vertical-align: middle;
        }
    </style>
</head>
<body>
<div class="container-fluid py-2 px-3"
     data-start="mds.patientSearch"
     data-context-path="${pageContext.request.contextPath}"
     data-match-url="${pageContext.request.contextPath}/oscarMDS/PatientMatch"
     data-search-url="${pageContext.request.contextPath}/oscarMDS/ViewPatientSearch"
     data-from="${carlos:forHtmlAttribute(page.from)}"
     data-lab-no="${carlos:forHtmlAttribute(page.labNo)}"
     data-lab-type="${carlos:forHtmlAttribute(page.labType)}"
     data-assignment-revision="${carlos:forHtmlAttribute(assignmentRevision)}"
     data-data-table-language-url="${pageContext.request.contextPath}/library/DataTables/i18n/${carlos:forUriComponent(dtLangCode)}.json"
     data-dob-format="${carlos:forHtmlAttribute(dobFormatMsg)}"
     data-assignment-conflict="This lab assignment changed while this page was open. Reopen the lab and try again."
     data-patient-match-error="${carlos:forHtmlAttribute(patientMatchErrorMsg)}">
    <div class="d-flex align-items-center justify-content-between mb-2 pb-2 border-bottom">
        <h5 class="mb-0">
            <i class="fa-solid fa-magnifying-glass me-1"></i>
            <fmt:message key="oscarMDS.segmentDisplay.patientSearch.title"/>
        </h5>
        <button type="button" class="btn btn-sm btn-outline-secondary" data-on-click="close-window">
            <i class="fa-solid fa-xmark me-1"></i><fmt:message key="global.btnClose"/>
        </button>
    </div>

    <div class="alert alert-info py-2 px-3 mb-2 small" role="alert">
        <i class="fa-solid fa-circle-info me-1"></i>
        <fmt:message key="oscarMDS.segmentDisplay.patientSearch.msgSearchMessage"/>
    </div>

    <c:if test="${not empty labAssignment}">
        <div class="alert alert-secondary py-2 px-3 mb-2 small" role="status" id="assignmentReview">
            <strong><fmt:message key="lab.assignment.selected"/></strong>
            #<carlos:encode value="${labAssignment.selected.number}"/> &middot; <fmt:message key="lab.assignment.chart"/>
            <c:if test="${empty labAssignment.selected.charts}"><fmt:message key="inbox.inboxmanager.msgUnmatched"/></c:if>
            <c:forEach var="chart" items="${labAssignment.selected.charts}">#<carlos:encode value="${chart}"/> </c:forEach>
            &middot; <fmt:message key="lab.assignment.readings"/> <carlos:encode value="${labAssignment.selected.readings.size()}"/>
            <c:forEach var="reading" items="${labAssignment.selected.readings}">
                (#<carlos:encode value="${reading.id}"/>, <fmt:message key="lab.assignment.chart"/> #<carlos:encode value="${reading.chart}"/>)
            </c:forEach>
            <c:if test="${not empty labAssignment.related}">
                <p class="mt-2 mb-1"><fmt:message key="lab.assignment.reviewRelated"/></p>
                <ul class="mb-0">
                    <c:forEach var="report" items="${labAssignment.related}">
                        <li>
                            <c:url var="reportUrl" value="${page.labType eq 'CML' ? '/lab/CA/ON/ViewCMLDisplay' : '/lab/CA/ALL/ViewLabDisplay'}"><c:param name="segmentID" value="${report.number}"/></c:url>
                            <a href="${carlos:forHtmlAttribute(reportUrl)}" target="_blank" rel="noopener"><fmt:message key="lab.assignment.report"/> #<carlos:encode value="${report.number}"/></a>
                            <c:if test="${labAssignment.alsoMatch.contains(report.number)}">(<fmt:message key="lab.assignment.alsoMatch"/>)</c:if>
                            &middot; <fmt:message key="lab.assignment.chart"/>
                            <c:if test="${empty report.charts}"><fmt:message key="inbox.inboxmanager.msgUnmatched"/></c:if>
                            <c:forEach var="chart" items="${report.charts}">#<carlos:encode value="${chart}"/> </c:forEach>
                            &middot; <fmt:message key="lab.assignment.readings"/> <carlos:encode value="${report.readings.size()}"/>
                            <c:forEach var="reading" items="${report.readings}">
                                (#<carlos:encode value="${reading.id}"/>, <fmt:message key="lab.assignment.chart"/> #<carlos:encode value="${reading.chart}"/>)
                            </c:forEach>
                        </li>
                    </c:forEach>
                </ul>
            </c:if>
        </div>
    </c:if>
    <c:if test="${assignmentChanged}">
        <div class="alert alert-warning py-2 px-3 mb-2 small" role="alert"><fmt:message key="lab.assignment.changed"/></div>
    </c:if>

    <div class="card mb-3">
        <div class="card-body py-2 px-3">
            <form method="post" name="titlesearch" id="searchForm"
                  action="${pageContext.request.contextPath}/oscarMDS/ViewPatientSearch"
                  data-on-submit="mds.patientSearch.validate">
                <input type="hidden" name="from" value="${carlos:forHtmlAttribute(page.from)}"/>
                <input type="hidden" name="labNo" value="${carlos:forHtmlAttribute(page.labNo)}"/>
                <input type="hidden" name="labType" value="${carlos:forHtmlAttribute(page.labType)}"/>
                <input type="hidden" name="assignmentRevision" value="${carlos:forHtmlAttribute(assignmentRevision)}"/>
                <input type="hidden" name="orderby" value="last_name"/>
                <input type="hidden" name="limit1" value="0"/>
                <input type="hidden" name="limit2" value="500"/>

                <div class="mb-2">
                    <label class="search-mode-label">
                        <input type="radio" name="search_mode" value="search_name"
                               ${empty page.searchMode || page.searchMode eq 'search_name' ? 'checked' : ''}>
                        <fmt:message key="oscarMDS.segmentDisplay.patientSearch.formName"/>
                    </label>
                    <label class="search-mode-label">
                        <input type="radio" name="search_mode" value="search_phone"
                               ${page.searchMode eq 'search_phone' ? 'checked' : ''}>
                        <fmt:message key="oscarMDS.segmentDisplay.patientSearch.formPhone"/>
                    </label>
                    <label class="search-mode-label">
                        <input type="radio" name="search_mode" value="search_dob"
                               ${page.searchMode eq 'search_dob' ? 'checked' : ''}>
                        <fmt:message key="oscarMDS.segmentDisplay.patientSearch.formDOB"/>
                    </label>
                    <label class="search-mode-label">
                        <input type="radio" name="search_mode" value="search_address"
                               ${page.searchMode eq 'search_address' ? 'checked' : ''}>
                        <fmt:message key="oscarMDS.segmentDisplay.patientSearch.formAddress"/>
                    </label>
                    <label class="search-mode-label">
                        <input type="radio" name="search_mode" value="search_hin"
                               ${page.searchMode eq 'search_hin' ? 'checked' : ''}>
                        <fmt:message key="oscarMDS.segmentDisplay.patientSearch.formHIN"/>
                    </label>
                </div>

                <div class="input-group input-group-sm">
                    <input type="text" class="form-control" name="keyword" id="keyword"
                           value="${carlos:forHtmlAttribute(page.keyword)}"
                           placeholder="<fmt:message key='oscarMDS.segmentDisplay.patientSearch.formName'/>..."
                           aria-label="<fmt:message key='oscarMDS.segmentDisplay.patientSearch.formName'/>"/>
                    <button type="submit" class="btn btn-primary" name="displaymode">
                        <i class="fa-solid fa-magnifying-glass me-1"></i>
                        <fmt:message key="oscarMDS.segmentDisplay.patientSearch.btnSearch"/>
                    </button>
                </div>
            </form>
        </div>
    </div>

    <div id="patientMatchError" class="alert alert-danger py-2 px-3 mb-2 small" role="alert" hidden>
        <i class="fa-solid fa-triangle-exclamation me-1"></i>
        <span id="patientMatchErrorMessage"></span>
    </div>

    <c:if test="${page.searchUnavailable}">
        <div class="alert alert-danger py-2 px-3 mb-2 small" role="alert">
            <i class="fa-solid fa-triangle-exclamation me-1"></i>
            <c:choose>
                <c:when test="${not empty page.searchErrorMessage}">
                    <fmt:message key="${carlos:forHtmlAttribute(page.searchErrorMessage)}"/>
                </c:when>
                <c:otherwise>
                    <fmt:message key="oscarMDS.patientSearch.errorGeneric"/>
                </c:otherwise>
            </c:choose>
        </div>
    </c:if>

    <c:if test="${page.hasSearch}">
        <p class="small text-muted mb-2">
            <fmt:message key="oscarMDS.segmentDisplay.patientSearch.msgResults"/>:
            <strong><carlos:encode value="${page.keyword}"/></strong>
        </p>

        <c:if test="${page.truncated}">
            <div class="alert alert-warning py-2 px-3 mb-2 small" role="alert">
                <i class="fa-solid fa-triangle-exclamation me-1"></i>
                <fmt:message key="oscarMDS.patientSearch.msgTruncated"/>
                <button type="button" class="btn btn-sm btn-outline-warning ms-2" data-on-click="mds.patientSearch.loadMore">
                    <fmt:message key="oscarMDS.patientSearch.btnLoadMore"/>
                </button>
            </div>
        </c:if>

        <div class="table-responsive">
            <table id="patientsTable" class="table table-striped table-hover table-sm table-bordered">
                <thead class="table-light">
                <tr>
                    <th><fmt:message key="oscarMDS.segmentDisplay.patientSearch.msgPatientId"/></th>
                    <th><fmt:message key="oscarMDS.segmentDisplay.patientSearch.msgLastName"/></th>
                    <th><fmt:message key="oscarMDS.segmentDisplay.patientSearch.msgFirstName"/></th>
                    <th class="text-center"><fmt:message key="oscarMDS.segmentDisplay.patientSearch.msgAge"/></th>
                    <th class="text-center"><fmt:message key="oscarMDS.segmentDisplay.patientSearch.msgRosterStatus"/></th>
                    <th class="text-center"><fmt:message key="oscarMDS.segmentDisplay.patientSearch.msgPatientStatus"/></th>
                    <th class="text-center"><fmt:message key="oscarMDS.segmentDisplay.patientSearch.msgSex"/></th>
                    <th class="text-center"><fmt:message key="oscarMDS.segmentDisplay.patientSearch.msgDOB"/></th>
                    <th class="text-center"><fmt:message key="oscarMDS.segmentDisplay.patientSearch.msgDoctor"/></th>
                </tr>
                </thead>
                <tbody>
                <c:forEach var="row" items="${page.patientRows}">
                    <tr class="patient-row" data-on-click="mds.patientSearch.select"
                        data-demo-no="${carlos:forHtmlAttribute(row.demoNo)}">
                        <td class="text-center">
                            <button type="button" class="btn btn-link btn-sm p-0"
                                    data-on-click="mds.patientSearch.select"
                                    data-demo-no="${carlos:forHtmlAttribute(row.demoNo)}">
                                <carlos:encode value="${row.demoNo}"/>
                            </button>
                        </td>
                        <td><carlos:encode value="${row.lastName}"/></td>
                        <td><carlos:encode value="${row.firstName}"/></td>
                        <td class="text-center"><carlos:encode value="${row.age}"/></td>
                        <td class="text-center"><carlos:encode value="${row.rosterStatus}"/></td>
                        <td class="text-center"><carlos:encode value="${row.patientStatus}"/></td>
                        <td class="text-center"><carlos:encode value="${row.sex}"/></td>
                        <td class="text-center"><carlos:encode value="${row.dob}"/></td>
                        <td class="text-center"><carlos:encode value="${row.providerName}"/></td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
        </div>

        <form id="loadMoreForm" method="post" action="${pageContext.request.contextPath}/oscarMDS/ViewPatientSearch" style="display:none;">
            <input type="hidden" name="from" value="${carlos:forHtmlAttribute(page.from)}"/>
            <input type="hidden" name="labNo" value="${carlos:forHtmlAttribute(page.labNo)}"/>
            <input type="hidden" name="labType" value="${carlos:forHtmlAttribute(page.labType)}"/>
            <input type="hidden" name="assignmentRevision" value="${carlos:forHtmlAttribute(assignmentRevision)}"/>
            <input type="hidden" name="search_mode" value="${carlos:forHtmlAttribute(page.searchMode)}"/>
            <input type="hidden" name="keyword" value="${carlos:forHtmlAttribute(page.keyword)}"/>
            <input type="hidden" name="orderby" value="${carlos:forHtmlAttribute(page.orderby)}"/>
            <input type="hidden" name="limit1" value="${carlos:forHtmlAttribute(page.nextLimit1)}"/>
            <input type="hidden" name="limit2" value="500"/>
        </form>

        <form id="addPatientForm" method="post" action="${pageContext.request.contextPath}/demographic/DemographicAdd" style="display:none;">
            <input type="hidden" name="from" value="labMatch"/>
            <input type="hidden" name="prefill_last_name" value="${carlos:forHtmlAttribute(page.prefill.lastName)}"/>
            <input type="hidden" name="prefill_first_name" value="${carlos:forHtmlAttribute(page.prefill.firstName)}"/>
            <input type="hidden" name="prefill_year_of_birth" value="${carlos:forHtmlAttribute(page.prefill.yearOfBirth)}"/>
            <input type="hidden" name="prefill_month_of_birth" value="${carlos:forHtmlAttribute(page.prefill.monthOfBirth)}"/>
            <input type="hidden" name="prefill_date_of_birth" value="${carlos:forHtmlAttribute(page.prefill.dateOfBirth)}"/>
            <input type="hidden" name="prefill_sex" value="${carlos:forHtmlAttribute(page.prefill.sex)}"/>
            <input type="hidden" name="prefill_address" value="${carlos:forHtmlAttribute(page.prefill.address)}"/>
            <input type="hidden" name="prefill_city" value="${carlos:forHtmlAttribute(page.prefill.city)}"/>
            <input type="hidden" name="prefill_province" value="${carlos:forHtmlAttribute(page.prefill.province)}"/>
            <input type="hidden" name="prefill_postal" value="${carlos:forHtmlAttribute(page.prefill.postal)}"/>
            <input type="hidden" name="prefill_phone" value="${carlos:forHtmlAttribute(page.prefill.phone)}"/>
            <input type="hidden" name="prefill_hin" value="${carlos:forHtmlAttribute(page.prefill.hin)}"/>
            <input type="hidden" name="prefill_ver" value="${carlos:forHtmlAttribute(page.prefill.ver)}"/>
            <input type="hidden" name="prefill_hc_type" value="${carlos:forHtmlAttribute(page.prefill.hcType)}"/>
        </form>

        <div class="d-flex justify-content-end mt-2">
            <button type="button" class="btn btn-sm btn-success" data-on-click="mds.patientSearch.addNew">
                <i class="fa-solid fa-user-plus me-1"></i>
                <fmt:message key="oscarMDS.patientSearch.btnAddNewPatient"/>
            </button>
        </div>
    </c:if>

    <form name="addform" id="addform" method="post" action="${pageContext.request.contextPath}/demographic/DemographicAdd" style="display:none;"></form>
</div>
</body>
</html>

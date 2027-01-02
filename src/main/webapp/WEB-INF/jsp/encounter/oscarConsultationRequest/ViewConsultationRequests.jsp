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
    ViewConsultationRequests.jsp

    Purpose: Renders ${page} (CarlosConsultationListViewModel) prepared by
    ConsultationController and CarlosConsultationListViewModelAssembler.
    Client behavior lives in js/encounter/carlosConsultationList.js.

    Security:
    - Enforced by ConsultationController (_con read/write) and privacy-scope checks in
      CarlosConsultationListViewModelAssembler (_site_access_privacy, _team_access_privacy).
    - Consultant and Provider (MRP) filters come from validated attributes populated by
      ConsultationListFilterResolver (consultListConsultantId, consultListFilterProviderNo),
      never from raw request parameters (issue #3976).

    @since CARLOS EMR 1.0 (modernized 2026 from legacy OSCAR layout)
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgConsReq" var="msgConsReqPopup"/>
<fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgConsConfig" var="msgConsConfigPopup"/>
<fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.formConsultantPlaceholder" var="consultantPlaceholder"/>
<fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgConsultantNoMatches" var="consultantNoMatches"/>
<fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.btnClearConsultant" var="clearConsultantLabel"/>
<fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgSearch" var="msgSearchBtn"/>
<fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgAddTicklerConfirm" var="addTicklerConfirmVar"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <c:if test="${page.showScheduleNav}">
            <carlos:stylesheet href="/css/topnav.css"/>
        </c:if>
        <carlos:stylesheet href="/css/encounter/carlosConsultationList.css"/>
        <title><fmt:message key="ectViewConsultationRequests.title"/></title>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/encounter/carlosConsultationList.js" defer="defer"/>
    </head>

    <body>
        <c:if test="${page.restrictedRows}">
            <div class="alert alert-warning" role="status"><fmt:message key="consultation.list.restricted"/></div>
        </c:if>
        <c:if test="${page.showScheduleNav}">
            <jsp:include page="/WEB-INF/jsp/provider/mainMenu.jsp"/>
        </c:if>
        <div class="container-fluid p-0"
             data-start="encounter.consultationList"
             data-consult-popup-name="${carlos:forHtmlAttribute(msgConsReqPopup)}"
             data-config-popup-name="${carlos:forHtmlAttribute(msgConsConfigPopup)}">

            <!-- Page Header -->
            <div class="page-header-bar d-flex justify-content-between align-items-center">
                <h4 class="page-header-title">
                    <i class="fas fa-clipboard-list me-2"></i>
                    <fmt:message key="ectViewConsultationRequests.title"/>
                </h4>
                <div>
                    <c:if test="${page.ontarioBillingRegion}">
                        <a id="ereferralWorkqueueLink" href="${carlos:forHtmlAttribute(page.ereferralWorkqueueUrl)}"
                           class="btn btn-secondary btn-sm" target="_blank" rel="noopener">
                            <i class="fas fa-share me-1"></i>
                            <fmt:message key="ereferral.admin.nav.workqueue"/>
                        </a>
                    </c:if>
                    <a href="${carlos:forHtmlAttribute(page.configUrl)}"
                       data-on-click="encounter.consultationList.openConfig"
                       class="btn btn-secondary btn-sm">
                        <i class="fas fa-cog me-1"></i>
                        <fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgEditSpecialists"/>
                    </a>
                    <button type="button" class="btn btn-secondary btn-sm ms-1" data-on-click="close-window">
                        <fmt:message key="global.btnBack"/>
                    </button>
                </div>
            </div>

            <div class="px-3">

                <!-- Filter Bar -->
                <form id="consultationFilterForm"
                      action="${pageContext.request.contextPath}/encounter/ViewConsultation"
                      method="get"
                      data-on-submit="encounter.consultationList.submitFilters">
                    <div class="filter-bar">
                        <div class="row g-2 align-items-end">
                            <div class="col-auto">
                                <label class="form-label mb-0 small fw-bold">
                                    <fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.formSelectTeam"/>
                                </label>
                                <select name="sendTo" class="form-select form-select-sm">
                                    <option value=""><fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.formViewAll"/></option>
                                    <option value="-1" ${page.team eq '-1' ? 'selected' : ''}><fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.formTeamNotApplicable"/></option>
                                    <c:forEach items="${page.teams}" var="teamOption">
                                        <option value="${carlos:forHtmlAttribute(teamOption)}" ${teamOption eq page.team ? 'selected' : ''}><carlos:encode value="${teamOption}"/></option>
                                    </c:forEach>
                                </select>
                            </div>
                            <div class="col-auto">
                                <label class="form-label mb-0 small fw-bold" for="consultantSearch">
                                    <fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgConsultant"/>
                                </label>
                                <div class="consultant-search">
                                    <div class="input-group input-group-sm">
                                        <input type="text" id="consultantSearch" class="form-control form-control-sm"
                                               autocomplete="off" role="combobox" aria-autocomplete="list"
                                               aria-expanded="false" aria-controls="consultantSuggestions"
                                               maxlength="100"
                                               placeholder="${carlos:forHtmlAttribute(consultantPlaceholder)}"
                                               data-no-matches="${carlos:forHtmlAttribute(consultantNoMatches)}"
                                               data-search-url="${carlos:forHtmlAttribute(page.consultantSearchUrl)}"
                                               value="${carlos:forHtmlAttribute(page.consultantLabel)}"/>
                                        <button type="button" id="consultantClear" class="btn btn-outline-secondary"
                                                title="${carlos:forHtmlAttribute(clearConsultantLabel)}"
                                                aria-label="${carlos:forHtmlAttribute(clearConsultantLabel)}">
                                            <i class="fas fa-times" aria-hidden="true"></i>
                                        </button>
                                    </div>
                                    <ul id="consultantSuggestions" class="consultant-suggestions" role="listbox" hidden></ul>
                                </div>
                                <input type="hidden" name="consultantId" id="consultantId"
                                       value="${carlos:forHtmlAttribute(page.consultantId)}"/>
                            </div>
                            <div class="col-auto">
                                <label class="form-label mb-0 small fw-bold" for="filterProviderNo">
                                    <fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgProvider"/>
                                </label>
                                <select name="filterProviderNo" id="filterProviderNo" class="form-select form-select-sm">
                                    <option value=""><fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.formAllProviders"/></option>
                                    <c:forEach items="${page.mrpOptions}" var="mrpOption">
                                        <option value="${carlos:forHtmlAttribute(mrpOption.providerNo())}" ${mrpOption.providerNo() eq page.filterProviderNo ? 'selected' : ''}><carlos:encode value="${mrpOption.label()}"/></option>
                                    </c:forEach>
                                </select>
                            </div>
                            <div class="col-auto">
                                <label class="form-label mb-0 small fw-bold">
                                    <fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgStart"/>
                                </label>
                                <input type="date" name="startDate" id="startDate" class="form-control form-control-sm"
                                       value="${carlos:forHtmlAttribute(page.formattedStartDate)}"/>
                            </div>
                            <div class="col-auto">
                                <label class="form-label mb-0 small fw-bold">
                                    <fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgEnd"/>
                                </label>
                                <input type="date" name="endDate" id="endDate" class="form-control form-control-sm"
                                       value="${carlos:forHtmlAttribute(page.formattedEndDate)}"/>
                            </div>
                            <div class="col-auto">
                                <div class="form-check mt-2">
                                    <input type="checkbox" name="includeCompleted" id="includeCompleted" class="form-check-input"
                                           ${page.includeCompleted ? 'checked' : ''}/>
                                    <label class="form-check-label small" for="includeCompleted">
                                        <fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgIncludeCompleted"/>
                                    </label>
                                </div>
                            </div>
                            <div class="col-auto">
                                <label class="form-label mb-0 small fw-bold">
                                    <fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgSearchon"/>
                                </label>
                                <div>
                                    <div class="form-check form-check-inline">
                                        <input type="radio" name="searchDate" value="0" id="searchDateRef" class="form-check-input"
                                               ${page.searchDate eq '0' ? 'checked' : ''}/>
                                        <label class="form-check-label small" for="searchDateRef"><fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgRefDate"/></label>
                                    </div>
                                    <div class="form-check form-check-inline">
                                        <input type="radio" name="searchDate" value="1" id="searchDateAppt" class="form-check-input"
                                               ${page.searchDate eq '1' ? 'checked' : ''}/>
                                        <label class="form-check-label small" for="searchDateAppt"><fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgApptDate"/></label>
                                    </div>
                                </div>
                            </div>
                            <div class="col-auto">
                                <input type="submit" class="btn btn-primary btn-sm"
                                       value="${carlos:forHtmlAttribute(msgSearchBtn)}"/>
                            </div>
                        </div>
                        <input type="hidden" name="currentTeam" id="currentTeam" value="${carlos:forHtmlAttribute(page.team)}"/>
                        <input type="hidden" name="orderby" id="orderby" value="${carlos:forHtmlAttribute(page.orderby)}"/>
                        <input type="hidden" name="desc" id="desc" value="${carlos:forHtmlAttribute(page.desc)}"/>
                        <input type="hidden" name="offset" id="offset" value="${carlos:forHtmlAttribute(page.offset)}"/>
                        <input type="hidden" name="limit" id="limit" value="${carlos:forHtmlAttribute(page.limit)}"/>
                        <c:if test="${page.showScheduleNav}">
                            <%-- Sorting and pagination submit this form; this hidden flag keeps the schedule top bar visible after each submit. --%>
                            <input type="hidden" name="scheduleNav" value="1"/>
                        </c:if>
                    </div>
                </form>

                <!-- Team Info Badge -->
                <div class="mb-2">
                    <span class="badge bg-secondary">
                        <fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msfConsReqForTeam"/>:
                        <c:choose>
                            <c:when test="${page.team eq '-1'}">
                                <fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.formTeamNotApplicable"/>
                            </c:when>
                            <c:when test="${empty page.team}">
                                <fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.formViewAll"/>
                            </c:when>
                            <c:otherwise>
                                <carlos:encode value="${page.team}"/>
                            </c:otherwise>
                        </c:choose>
                    </span>
                    <c:if test="${not empty page.consultantId}">
                        <span class="badge bg-secondary" id="consultantFilterBadge">
                            <fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgConsultant"/>:
                            <carlos:encode value="${page.consultantLabel}"/>
                        </span>
                    </c:if>
                    <c:if test="${not empty page.filterProviderNo}">
                        <span class="badge bg-secondary" id="providerFilterBadge">
                            <fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgProvider"/>:
                            <carlos:encode value="${page.filterProviderLabel}"/>
                        </span>
                    </c:if>
                </div>

                <carlos:messages value="${actionErrors}" cssClass="alert alert-warning"/>
                <c:choose>
                    <c:when test="${not page.loaded}">
                        <div class="alert alert-danger" role="alert" id="consultationListLoadFailed">
                            <fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgListLoadFailed"/>
                        </div>
                    </c:when>
                    <c:when test="${page.restrictedRows}">
                        <div class="alert alert-warning" role="status" id="consultationListRestrictedRows">
                            <fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgRestrictedRowsOmitted"/>
                        </div>
                    </c:when>
                </c:choose>

                <!-- Consultation Results Table -->
                <div class="table-responsive">
                    <table class="table table-hover table-sm table-bordered consult-table">
                        <thead class="table-light">
                            <tr>
                                <th>
                                    <a href="#" data-on-click="encounter.consultationList.sort" data-order="1">
                                        <fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgStatus"/>
                                    </a>
                                </th>
                                <th>
                                    <fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgUrgency"/>
                                </th>
                                <th>
                                    <a href="#" data-on-click="encounter.consultationList.sort" data-order="2">
                                        <fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgTeam"/>
                                    </a>
                                </th>
                                <th>
                                    <a href="#" data-on-click="encounter.consultationList.sort" data-order="3">
                                        <fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgPatient"/>
                                    </a>
                                </th>
                                <th>
                                    <a href="#" data-on-click="encounter.consultationList.sort" data-order="4">
                                        <fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgProvider"/>
                                    </a>
                                </th>
                                <th>
                                    <a href="#" data-on-click="encounter.consultationList.sort" data-order="5">
                                        <fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgService"/>
                                    </a>
                                </th>
                                <th>
                                    <a href="#" data-on-click="encounter.consultationList.sort" data-order="6">
                                        <fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgConsultant"/>
                                    </a>
                                </th>
                                <th>
                                    <a href="#" data-on-click="encounter.consultationList.sort" data-order="7">
                                        <fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgRefDate"/>
                                    </a>
                                </th>
                                <th>
                                    <a href="#" data-on-click="encounter.consultationList.sort" data-order="8">
                                        <fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgAppointmentDate"/>
                                    </a>
                                </th>
                                <th>
                                    <a href="#" data-on-click="encounter.consultationList.sort" data-order="9">
                                        <fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgFollowUpDate"/>
                                    </a>
                                </th>
                                <c:if test="${page.multisites}">
                                    <th>
                                        <a href="#" data-on-click="encounter.consultationList.sort" data-order="10">
                                            <fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgSiteName"/>
                                        </a>
                                    </th>
                                </c:if>
                            </tr>
                        </thead>
                        <tbody>
                            <c:forEach items="${page.rows}" var="row">
                                <tr class="${row.overdue ? 'consult-row-overdue' : ''}"
                                    tabindex="0"
                                    role="button"
                                    data-on-click="encounter.consultationList.openRow"
                                    data-on-keydown="encounter.consultationList.rowKey"
                                    data-view-url="${carlos:forHtmlAttribute(row.viewUrl)}">
                                    <td class="consult-status-${carlos:forHtmlAttribute(row.statusCode)}">
                                        <c:choose>
                                            <c:when test="${row.statusCode eq '1'}"><fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgND"/></c:when>
                                            <c:when test="${row.statusCode eq '2'}"><fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgSR"/></c:when>
                                            <c:when test="${row.statusCode eq '3'}"><fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgPR"/></c:when>
                                            <c:when test="${row.statusCode eq '4'}"><fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgDONE"/></c:when>
                                            <c:when test="${row.statusCode eq '5'}"><fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgBC"/></c:when>
                                        </c:choose>
                                    </td>
                                    <td class="consult-status-${carlos:forHtmlAttribute(row.statusCode)}">
                                        <c:choose>
                                            <c:when test="${row.urgencyCode eq '1'}"><span class="urgency-urgent"><fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgUrgencyUrgent"/></span></c:when>
                                            <c:when test="${row.urgencyCode eq '2'}"><fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgUrgencyNonUrgent"/></c:when>
                                            <c:when test="${row.urgencyCode eq '3'}"><fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgUrgencyReturn"/></c:when>
                                        </c:choose>
                                    </td>
                                    <td class="consult-status-${carlos:forHtmlAttribute(row.statusCode)}">
                                        <c:choose>
                                            <c:when test="${row.sendTo eq '-1'}"><fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.formTeamNotApplicable"/></c:when>
                                            <c:otherwise><carlos:encode value="${row.sendTo}"/></c:otherwise>
                                        </c:choose>
                                    </td>
                                    <td class="consult-status-${carlos:forHtmlAttribute(row.statusCode)}"><carlos:encode value="${row.patientName}"/></td>
                                    <td class="consult-status-${carlos:forHtmlAttribute(row.statusCode)}"><carlos:encode value="${row.mrpName}"/></td>
                                    <td class="consult-status-${carlos:forHtmlAttribute(row.statusCode)}"><carlos:encode value="${row.serviceDesc}"/></td>
                                    <td class="consult-status-${carlos:forHtmlAttribute(row.statusCode)}">
                                        <carlos:encode value="${row.specialistName}"/>
                                        <c:if test="${row.oceanReferral}">
                                            <span class="badge bg-info text-dark ms-1"><fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgOceanBadge"/></span>
                                        </c:if>
                                    </td>
                                    <td class="consult-status-${carlos:forHtmlAttribute(row.statusCode)}"><carlos:encode value="${row.referralDate}"/></td>
                                    <td class="consult-status-${carlos:forHtmlAttribute(row.statusCode)}">
                                        <c:choose>
                                            <c:when test="${row.patientWillBook}"><span class="fst-italic"><fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgPatientWillBook"/></span></c:when>
                                            <c:otherwise><carlos:encode value="${row.apptDate}"/></c:otherwise>
                                        </c:choose>
                                    </td>
                                    <td class="consult-status-${carlos:forHtmlAttribute(row.statusCode)}"><carlos:encode value="${row.followUpDate}"/></td>
                                    <c:if test="${page.multisites}">
                                        <td style="background-color: ${carlos:forCssString(row.siteBgColor)};">
                                            <carlos:encode value="${row.siteShortName}"/>
                                        </td>
                                    </c:if>
                                </tr>
                            </c:forEach>
                        </tbody>
                    </table>
                </div>

                <!-- Pagination -->
                <div class="d-flex justify-content-between align-items-center mb-3">
                    <div>
                        <c:if test="${page.hasPrev}">
                            <button type="button" class="btn btn-secondary btn-sm"
                                    data-on-click="encounter.consultationList.page"
                                    data-page-direction="prev"
                                    data-limit="${carlos:forHtmlAttribute(page.limit)}"
                                    data-offset="${carlos:forHtmlAttribute(page.prevOffset)}">
                                <i class="fas fa-chevron-left me-1"></i><fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgPrev"/>
                            </button>
                        </c:if>
                        <c:if test="${page.hasMoreRows}">
                            <button type="button" class="btn btn-secondary btn-sm ms-1"
                                    data-on-click="encounter.consultationList.page"
                                    data-page-direction="next"
                                    data-limit="${carlos:forHtmlAttribute(page.limit)}"
                                    data-offset="${carlos:forHtmlAttribute(page.nextOffset)}">
                                <fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgNext"/><i class="fas fa-chevron-right ms-1"></i>
                            </button>
                        </c:if>
                    </div>
                    <div class="d-flex flex-wrap justify-content-end gap-1">
                        <c:if test="${not empty page.overdueTicklers}">
                            <c:forEach items="${page.overdueTicklers}" var="overdueTickler">
                                <a class="btn btn-link btn-sm" target="_blank" rel="noopener"
                                   href="${carlos:forHtmlAttribute(overdueTickler.url)}"
                                   data-on-click="encounter.consultationList.confirmTickler"
                                   data-confirm-message="${carlos:forHtmlAttribute(addTicklerConfirmVar)}">
                                    <i class="fas fa-bell me-1"></i><fmt:message key="encounter.oscarConsultationRequest.ViewConsultationRequests.msgAddTicklerBtn"/>
                                    <c:if test="${page.overdueTicklers.size() gt 1}">
                                        <span class="ms-1">(<carlos:encode value="${overdueTickler.patientName}"/>)</span>
                                    </c:if>
                                </a>
                            </c:forEach>
                        </c:if>
                    </div>
                </div>

            </div>
        </div>
    </body>
</html>

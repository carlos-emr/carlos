<%--
    Copyright (c) 2025. Magenta Health. All Rights Reserved.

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

    This software was written for
    Magenta Health
    Toronto, Ontario, Canada

    SPDX-License-Identifier: GPL-3.0-or-later
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>

<fmt:setBundle basename="oscarResources"/>
<c:if test="${inboxDocumentsIncomplete}">
<div data-inbox-incomplete="true" role="alert" class="alert alert-warning"><fmt:message key="inbox.documentsIncomplete"/></div>
</c:if>


<c:if test="${page eq 1}">
<carlos:script src="/js/inboxhub/inboxhubListMode.js" defer="defer"/>
<fmt:message key="inboxhub.list.noRows" var="noRows"/>
<fmt:message key="inboxhub.list.ascending" var="ascending"/>
<fmt:message key="inboxhub.list.descending" var="descending"/>
<div class="inbox-toolbar">
        <input id="topFBtn" type="button" class="btn btn-primary btn-sm ms-1" value="<fmt:message key="oscarMDS.index.btnForward"/>" data-on-click="inboxhub.forward" data-provider-no="${carlos:forHtmlAttribute(currentUser)}">
        <input id="topFileBtn" type="button" class="btn btn-primary btn-sm" value="<fmt:message key='oscarMDS.index.btnFile'/>" data-on-click="inboxhub.file" data-provider-no="${carlos:forHtmlAttribute(currentUser)}"/>
        <%-- Acknowledged-today toggle: switches between New items and what was acknowledged TODAY
             (by acknowledgement time; see fetchInboxhubData). The label carries the scope so it reads
             on touch screens and to screen readers; the title says that older acknowledgements are
             reached through the search panel's Acknowledged status. --%>
        <label class="inbox-toolbar-link" for="ackToggle" title="<fmt:message key='inboxhub.toolbar.acknowledgedTodayTitle'/>">
            <input type="checkbox" id="ackToggle" data-on-change="inboxhub.toggle-ack"><fmt:message key="inboxhub.toolbar.acknowledged"/>
        </label>
        <%-- Rapid Review toggle: after acknowledging a lab in the popup, auto-opens the next item --%>
        <label class="inbox-toolbar-link" for="rapidReviewToggle">
            <input type="checkbox" id="rapidReviewToggle" data-on-change="inboxhub.toggle-rapid"><fmt:message key="inboxhub.toolbar.rapidReview"/>
        </label>
        <%-- Type filter badges: click to filter inbox to only that type. "All" resets. Active filter is highlighted. --%>
        <button type="button" class="plain-button inbox-toolbar-link inbox-type-filter active-type-filter" id="filterAll" data-on-click="inboxhub.filter-type" data-filter-type="ALL" title="<fmt:message key="inboxhub.toolbar.showAllTypes"/>" style="margin-left:auto;">
            <fmt:message key="inboxhub.toolbar.all"/>
        </button>
        <button type="button" class="plain-button inbox-toolbar-link inbox-type-filter" id="filterDOC" data-on-click="inboxhub.filter-type" data-filter-type="DOC" title="<fmt:message key="inboxhub.toolbar.showOnlyDocuments"/>">
            <fmt:message key="inboxhub.list.documents"/> <span id="totalDocsCountStat" class="badge" style="background-color: var(--carlos-primary, #337ab7); color: white;">0</span>
        </button>
        <button type="button" class="plain-button inbox-toolbar-link inbox-type-filter" id="filterHL7" data-on-click="inboxhub.filter-type" data-filter-type="HL7" title="<fmt:message key="inboxhub.toolbar.showOnlyLabs"/>">
            <fmt:message key="inboxhub.list.labs"/> <span id="totalLabsCountStat" class="badge" style="background-color: var(--carlos-primary, #337ab7); color: white;">0</span>
        </button>
        <c:if test="${!bcBillingRegion}">
            <button type="button" class="plain-button inbox-toolbar-link inbox-type-filter" id="filterHRM" data-on-click="inboxhub.filter-type" data-filter-type="HRM" title="<fmt:message key="inboxhub.toolbar.showOnlyHrms"/>">
                <fmt:message key="inboxhub.list.hrms"/> <span id="totalHRMsCountStat" class="badge" style="background-color: var(--carlos-primary, #337ab7); color: white;">0</span>
            </button>
        </c:if>
        <span class="ms-2 me-2" role="status">
            <span id="inboxListProgressCount">0</span> <fmt:message key="inboxhub.list.loaded"/>
            <span id="inboxListPartial"><fmt:message key="inboxhub.list.partial"/></span>
            <span id="inboxReviewWaiting" hidden><fmt:message key="inboxhub.list.reviewWaiting"/></span>
        </span>
        <button type="button" id="loadMoreInboxList" data-on-click="inboxhub.load-more" class="btn btn-sm btn-primary" hidden>
            <fmt:message key="oscarMDS.patientSearch.btnLoadMore"/>
        </button>
        <div id="loadInboxListProgress" class="progress me-2" style="width: 6em" hidden>
            <div class="progress-bar progress-bar-striped progress-bar-animated w-100" role="progressbar"
                 aria-label="<fmt:message key='inboxhub.list.loadingSearchResults'/>"></div>
        </div>
        <button type="button" id="stopLoadingInboxList" data-on-click="inboxhub.stop-loading" class="btn btn-sm btn-danger" hidden>
            <fmt:message key="inboxhub.list.stop"/>
        </button>
</div>
        <div class="inbox-table-responsive">
        <table id="inbox_table" class="table table-striped inbox-table" data-start="inboxhub.list"
               data-no-rows="${carlos:forHtmlAttribute(noRows)}"
               data-ascending="${carlos:forHtmlAttribute(ascending)}"
               data-descending="${carlos:forHtmlAttribute(descending)}">
            <thead class="inbox-table-sticky-header">
            <tr>
                <th>
                    <input type="checkbox" data-on-click="inboxhub.check-all" name="checkA"
                           aria-label="<fmt:message key='inboxhub.list.selectLoaded'/>"/>
                </th>
                <th><fmt:message key="oscarMDS.index.msgPatientName"/></th>
                <th><fmt:message key="oscarMDS.index.msgSex"/></th>
                <th><fmt:message key="oscarMDS.index.msgResultStatus"/></th>
                <th><fmt:message key="oscarMDS.index.msgLabel"/></th>
                <th><fmt:message key="oscarMDS.index.msgDateTest"/></th>
                <th><fmt:message key="oscarMDS.index.msgRequestingClient"/></th>
                <th><fmt:message key="oscarMDS.index.msgDiscipline"/></th>
                <th><fmt:message key="oscarMDS.index.msgReportStatus"/></th>
                <th><fmt:message key="inboxhub.list.ackNumber"/></th>
            </tr>
            </thead>
            <tbody id="inboxhubListModeTableBody">
</c:if>
            <c:if test="${page ge 1}">
            <c:forEach var="labResult" items="${labDocs}" varStatus="loopStatus">
                <tr id="labdoc_${carlos:forHtmlAttribute(labResult.labType)}_${carlos:forHtmlAttribute(labResult.segmentID)}" data-segment-id="${carlos:forHtmlAttribute(labResult.segmentID)}" data-lab-type="${carlos:forHtmlAttribute(labResult.labType)}" class="${!labResult.isMatchedToPatient() ? 'table-warning' : (labResult.resultStatus == 'A' ? 'table-danger' : '')}">
                    <td>
                        <input type="checkbox" name="flaggedLabs" value="${carlos:forHtmlAttribute(labResult.segmentID)}:${carlos:forHtmlAttribute(labResult.labType)}" <c:if test="${(!labResult.matchedToPatient && labResult.labType != 'DOC') || labResult.multipleAckCountUnavailable}">disabled</c:if>>
                    </td>
                    <td>
                        <a href="${carlos:forHtmlAttribute(labLinks[loopStatus.index])}" data-on-click="inboxhub.open-report">
                            <carlos:encode value='${unreadMarkers[loopStatus.index]}${labResult.patientName}' context="html"/>
                        </a>
                    </td>
                    <td>${carlos:forHtml(labResult.sex)}</td>
                    <td><c:if test="${labResult.resultStatus == 'A'}"><fmt:message key="inboxhub.list.abnormal"/></c:if></td>
                    <td>${carlos:forHtml(labResult.label == 'null' ? '' : labResult.label)}</td>
                    <%-- The table sorts by data-order: a hospital report can show a year alone or no date. --%>
                    <td data-order="${carlos:forHtmlAttribute(labResult.dateTimeOrder)}">${carlos:forHtml(labResult.dateTime)}${labResult.document ? ' / ' : ''}${carlos:forHtml(labResult.document ? labResult.lastUpdateDate : '')}</td>
                    <td>${carlos:forHtml(labResult.requestingClient)}</td>
                    <td>${carlos:forHtml(labResult.document ? labResult.discipline : labResult.disciplineDisplayString)}</td>
                    <td>${carlos:forHtml(labResult.reportStatus)}</td>
                    <td>
                        <c:set var="multiLabCount" value="${labResult.multipleAckCount}" />
                        ${carlos:forHtml(labResult.ackCount)}&nbsp;
                        <c:if test="${multiLabCount >= 0}">
                            (${carlos:forHtml(labResult.multipleAckCount)})
                        </c:if>
                        <c:if test="${labResult.multipleAckCountUnavailable}">
                            <span class="text-warning" role="alert" data-carlos-cml-count-warning="unavailable"><fmt:message key="cml.versionChain.unavailable"/></span>
                        </c:if>
                    </td>
                </tr>
            </c:forEach>
            </c:if>
<c:if test="${page eq 1}">
            </tbody>
        </table>
        </div>

</c:if>
<%-- Positive completion marker even for a fully filtered window. --%>
<template data-inbox-page="${carlos:forHtmlAttribute(page)}" data-has-more="${hasMoreData ? 'true' : 'false'}"
          data-totals="${carlos:forHtmlAttribute(requestScope.inboxListTotals)}"></template>

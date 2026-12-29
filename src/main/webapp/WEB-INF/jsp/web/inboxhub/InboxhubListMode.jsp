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
<%@ page import="java.util.*" %>
<%@ page import="io.github.carlos_emr.CarlosProperties" %>









<% pageContext.setAttribute("currentUser", session.getAttribute("user")); %>


<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>

<% if (Boolean.TRUE.equals(request.getAttribute("inboxDocumentsIncomplete"))) { %>
<div data-inbox-incomplete="true" role="alert" class="alert alert-warning"><%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlContent(
    java.util.ResourceBundle.getBundle("oscarResources", request.getLocale()).getString("inbox.documentsIncomplete")) %></div>
<% } %>
<fmt:setBundle basename="oscarResources"/>


<c:if test="${page eq 1}">
<div class="inbox-toolbar">
        <input id="topFBtn" type="button" class="btn btn-primary btn-sm ms-1" value="<fmt:message key="oscarMDS.index.btnForward"/>" onclick="submitForward('${carlos:forJavaScript(currentUser)}')">
        <input id="topFileBtn" type="button" class="btn btn-primary btn-sm" value="<fmt:message key='oscarMDS.index.btnFile'/>" onclick="submitFile('${carlos:forJavaScript(currentUser)}')"/>
        <%-- Acknowledged-today toggle: switches between New items and what was acknowledged TODAY
             (by acknowledgement time; see fetchInboxhubData). The label carries the scope so it reads
             on touch screens and to screen readers; the title says that older acknowledgements are
             reached through the search panel's Acknowledged status. --%>
        <label class="inbox-toolbar-link" for="ackToggle" title="<fmt:message key='inboxhub.toolbar.acknowledgedTodayTitle'/>">
            <input type="checkbox" id="ackToggle" onchange="toggleAcknowledged(this.checked)"><fmt:message key="inboxhub.toolbar.acknowledged"/>
        </label>
        <%-- Rapid Review toggle: after acknowledging a lab in the popup, auto-opens the next item --%>
        <label class="inbox-toolbar-link" for="rapidReviewToggle">
            <input type="checkbox" id="rapidReviewToggle" onchange="toggleRapidReview(this.checked)"><fmt:message key="inboxhub.toolbar.rapidReview"/>
        </label>
        <%-- Type filter badges: click to filter inbox to only that type. "All" resets. Active filter is highlighted. --%>
        <span class="inbox-toolbar-link inbox-type-filter active-type-filter" id="filterAll" onclick="filterByType('ALL')" title="<fmt:message key="inboxhub.toolbar.showAllTypes"/>" style="margin-left:auto;">
            <fmt:message key="inboxhub.toolbar.all"/>
        </span>
        <span class="inbox-toolbar-link inbox-type-filter" id="filterDOC" onclick="filterByType('DOC')" title="<fmt:message key="inboxhub.toolbar.showOnlyDocuments"/>">
            <fmt:message key="inboxhub.list.documents"/> <span id="totalDocsCountStat" class="badge" style="background-color: var(--carlos-primary, #337ab7); color: white;">0</span>
        </span>
        <span class="inbox-toolbar-link inbox-type-filter" id="filterHL7" onclick="filterByType('HL7')" title="<fmt:message key="inboxhub.toolbar.showOnlyLabs"/>">
            <fmt:message key="inboxhub.list.labs"/> <span id="totalLabsCountStat" class="badge" style="background-color: var(--carlos-primary, #337ab7); color: white;">0</span>
        </span>
        <c:if test="${!CarlosProperties.getInstance().isBritishColumbiaBillingRegion()}">
            <span class="inbox-toolbar-link inbox-type-filter" id="filterHRM" onclick="filterByType('HRM')" title="<fmt:message key="inboxhub.toolbar.showOnlyHrms"/>">
                <fmt:message key="inboxhub.list.hrms"/> <span id="totalHRMsCountStat" class="badge" style="background-color: var(--carlos-primary, #337ab7); color: white;">0</span>
            </span>
        </c:if>
        <span class="ms-2 me-2" role="status">
            <span id="inboxListProgressCount">0</span> <fmt:message key="inboxhub.list.loaded"/>
            <span id="inboxListPartial"><fmt:message key="inboxhub.list.partial"/></span>
            <span id="inboxReviewWaiting" hidden><fmt:message key="inboxhub.list.reviewWaiting"/></span>
        </span>
        <button type="button" id="loadMoreInboxList" onclick="fetchInboxhubListData()" class="btn btn-sm btn-primary" hidden>
            <fmt:message key="oscarMDS.patientSearch.btnLoadMore"/>
        </button>
        <div id="loadInboxListProgress" class="progress me-2" style="width: 6em" hidden>
            <div class="progress-bar progress-bar-striped progress-bar-animated w-100" role="progressbar"
                 aria-label="<fmt:message key='inboxhub.list.loadingSearchResults'/>"></div>
        </div>
        <button type="button" id="stopLoadingInboxList" onclick="stopInboxhubListProgress()" class="btn btn-sm btn-danger" hidden>
            <fmt:message key="inboxhub.list.stop"/>
        </button>
</div>
        <div class="inbox-table-responsive">
        <table id="inbox_table" class="table table-striped inbox-table">
            <thead class="inbox-table-sticky-header">
            <tr>
                <th>
                    <input type="checkbox" onclick="checkAllLabs(0);" name="checkA"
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
                        <c:set var="disabled" value="${(!labResult.matchedToPatient && labResult.labType != 'DOC') || labResult.multipleAckCountUnavailable ? 'disabled' : ''}"/>
                        <input type="checkbox" name="flaggedLabs" value="${labResult.segmentID}:${labResult.labType}" ${disabled}>
                    </td>
                    <td>
                        <a href="javascript:void(0);"
                        onclick="reportWindow('${carlos:forJavaScript(labLinks[loopStatus.index])}', window.innerHeight, window.innerWidth); return false;">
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

<fmt:message key="inboxhub.list.noRows" var="noRows"/>
<fmt:message key="inboxhub.list.ascending" var="ascending"/>
<fmt:message key="inboxhub.list.descending" var="descending"/>
<script>
    ctx = "<carlos:encode value='${pageContext.request.contextPath}' context="javaScript"/>";

    //Opens a popup window to a given inbox item.
    function reportWindow(page, height, width) {
        if (height && width) {
            windowprops = "height=" + height + ", width=" + width + ", location=no, scrollbars=yes, menubars=no, toolbars=no, resizable=yes, top=0, left=0";
        } else {
            windowprops = "height=660, width=960, location=no, scrollbars=yes, menubars=no, toolbars=no, resizable=yes, top=0, left=0";
        }
        // LabDataController already URL-encodes each parameter, including duplicateLabIds.
        var popup = window.open(page, "labreport", windowprops);
        if (popup != null) {
            if (popup.opener == null) {
                popup.opener = self;
            }
            popup.focus();
        }
    }

    // DataTables requests keys in row-index order on every sort, including a redraw
    // after adding or acknowledging rows. Read the already decoded cell text once per
    // row. Only raw blanks sort last: punctuation and empty links still have a key.
    jQuery.fn.dataTable.ext.order['inboxhub-text'] = function (settings, column) {
        return this.api().column(column, {order: 'index'}).nodes().map(function (cell) {
            const text = cell.textContent;
            if (!text.trim() && !cell.innerHTML.trim()) return null;
            return text.replace(/[^a-zA-Z0-9]/g, '').toLowerCase();
        });
    };

    function compareInboxhubText(a, b, direction) {
        if (a === b) return 0;
        if (a === null) return 1;
        if (b === null) return -1;
        return a < b ? -direction : direction;
    }

    //this code assumes the following:
    //in this scenario (2023-09-21 / 2023-09-21), use the 10 characters following the /
    //in any other scenario, just use the original string
    function stringToDate(str) {
        return new Date(str.includes("/") ? str.split(" / ")[0] : str);
    }

    // Data table custom sorting to move empty or null slots on any selected sort to the bottom.
    jQuery.extend(jQuery.fn.dataTableExt.oSort, {
        "non-empty-string-asc": function (a, b) {
            return compareInboxhubText(a, b, 1);
        },
        "non-empty-string-desc": function (a, b) {
            return compareInboxhubText(a, b, -1);
        },
        "custom-date-asc": function (str1, str2) {
            // Handle empty strings for dates: empty strings go to the end
            if (!str1.trim()) return 1; // 'str1' is empty, move it to the end
            if (!str2.trim()) return -1; // 'str2' is empty, move it to the end

            //this code assumes the following:
            //in this scenario (2023-09-21 / 2023-09-21), use the 10 characters following the /
            //in any other scenario, just use the original string
            let dateA = stringToDate(str1);
            let dateB = stringToDate(str2);

            return dateA - dateB;
        },
        "custom-date-desc": function (str1, str2) {
            // Handle empty strings for dates: empty strings go to the end
            if (!str1.trim()) return 1; // 'str1' is empty, move it to the end
            if (!str2.trim()) return -1; // 'str2' is empty, move it to the end

            //this code assumes the following:
            //in this scenario (2023-09-21 / 2023-09-21), use the 10 characters following the /
            //in any other scenario, just use the original string
            let dateA = stringToDate(str1);
            let dateB = stringToDate(str2);

            return dateB - dateA; // Reverse order for descending
        }
    });

    // Loading another window must never select its reports implicitly. Reflect the
    // actual selection after additions and removals, including a boundary repair.
    function updateInboxhubSelection() {
        const all = document.querySelector('#inbox_table input[name="checkA"]');
        if (!all) { return; }
        const boxes = document.querySelectorAll('#inbox_table input[name="flaggedLabs"]:enabled');
        let selected = 0;
        for (const box of boxes) { if (box.checked) { selected++; } }
        all.disabled = boxes.length === 0;
        all.checked = selected > 0 && selected === boxes.length;
        all.indeterminate = selected > 0 && selected < boxes.length;
    }

    jQuery('#inbox_table').on('change', 'input[name="flaggedLabs"]', updateInboxhubSelection);

    // Initialise synchronously. A language.url callback could re-bind a table after
    // switching to preview, or arrive after Rapid Review has resolved the next row.
    jQuery('#inbox_table').DataTable({
        autoWidth: false,
        searching: false,
        scrollCollapse: true,
        paging: false,
        info: false,
        drawCallback: updateInboxhubSelection,
        columnDefs: [
            {type: 'non-empty-string', orderDataType: 'inboxhub-text', targets: [1, 2, 3, 4, 6, 7, 8, 9]},
            // Don't rely on first-row attribute detection. The initial window may
            // contain only reports hidden by permissions.
            {type: 'custom-date', targets: 5, data: {_: '5.display', sort: '5.@data-order', type: '5.@data-order'}},
            {className: 'text-nowrap', targets: [1, 5, 6, 7, 8]},
            {width: '100px', targets: [3, 4]},
            {width: '10px', targets: [2, 9]},
            {orderable: false, targets: 0}
        ],
        order: window.inboxhubListOrder || [[5, 'desc']],
        language: {
            emptyTable: '${carlos:forJavaScript(noRows)}',
            aria: {
                sortAscending: ' ${carlos:forJavaScript(ascending)}',
                sortDescending: ' ${carlos:forJavaScript(descending)}'
            }
        }
    });

    /**
     * Drops one acknowledged/signed-off item from the inbox table and from its counters.
     *
     * This is the legacy window.opener entry point: popups call it once per id they cleared.
     * Each call therefore means exactly one routing row, which is the unit the counters
     * count — so it counts one, whether or not a row was on screen to remove. Acknowledging
     * a lab calls it once per version in the chain, and the older versions have no row of
     * their own (the inbox collapses a chain to one row) but do each hold a routing row that
     * the badge is counting. Tying the count to a row being removed left those behind.
     *
     * The count is taken off the STORED total (see countAcknowledgedInboxhubItem in
     * InboxhubForm.jsp), not off the rendered badge: the badges are repainted from those
     * hidden inputs on every list draw, so a badge-only edit is undone by the next refresh
     * and the acknowledged item keeps being counted until a full page reload. That helper
     * also keeps the count to once per item, since a popup calls this directly AND
     * broadcasts, and the row may already be gone by the time the broadcast lands.
     *
     * It goes through dropAcknowledgedInboxhubItem, the same contract the BroadcastChannel
     * listener and the no-BroadcastChannel fallback use, so a popup that can reach the inbox
     * only this way still gets the preview boundary re-sync and the Rapid Review advance. The
     * cleared count is left unsaid: one call is one routing row, which is what the helper
     * assumes when the sender does not say. When the helper answers that a full re-sync is
     * still required -- list mode still paging its results in -- the re-fetch is made here,
     * as the listener would make it, but ONLY for the id whose row was on screen: an older
     * version in the chain has no row of its own, and re-fetching once per version would
     * throw the list away as many times as the chain is long.
     *
     * @param {string} reportId segment id of the item to drop
     * @param {string} labType its report type; segment ids are not unique across types, so
     *                 without one this can only fall back to whatever row carries the id
     */
    function removeReport(reportId, labType) {
        const resolvedType = labType || inboxhubItemElement(reportId, labType).data('labType');
        const settled = dropAcknowledgedInboxhubItem(reportId, resolvedType);
        if (!settled && isInboxhubItemHandled(reportId, resolvedType)) {
            fetchInboxhubData();
            if (rapidReviewState) {
                armPendingRapidReview(inboxhubResultSetGeneration);
            }
        }
    }
</script>
</c:if>
<%-- Positive completion marker even for a fully filtered window. --%>
<template data-inbox-page="${carlos:forHtmlAttribute(page)}" data-has-more="${hasMoreData ? 'true' : 'false'}"
          data-totals="${carlos:forHtmlAttribute(requestScope.inboxListTotals)}"></template>

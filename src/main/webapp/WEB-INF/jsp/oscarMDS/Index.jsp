<%--

    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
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

    SPDX-License-Identifier: GPL-2.0-or-later

--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="/oscarSecuritytag" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="hasLabAccess" value="true"/>
<security:oscarSec roleName="${sessionScope.userrole},${sessionScope.user}" objectName="_lab" rights="r" reverse="true">
    <c:set var="hasLabAccess" value="false"/>
    <c:redirect url="/securityError?type=_lab"/>
</security:oscarSec>
<c:if test="${hasLabAccess}">
<c:set var="vm" value="${requestScope.inboxIndexViewModel}"/>
<c:set var="ctxPath" value="${pageContext.request.contextPath}"/>
<c:set var="initialListView" value="${vm.isListViewParam == null ? (empty vm.demographicNo) : vm.isListViewParam}"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <c:if test="${not empty vm.baseHref}">
        <base href="${carlos:forHtmlAttribute(vm.baseHref)}"/>
    </c:if>
    <title><fmt:message key="oscarMDS.index.title"/></title>

    <link rel="stylesheet" type="text/css" href="${ctxPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <link rel="stylesheet" type="text/css" href="${ctxPath}/library/jquery/jquery-ui-1.14.2.min.css"/>
    <link rel="stylesheet" type="text/css" media="all" href="${ctxPath}/share/calendar/calendar.css" title="win2k-cold-1"/>
    <link rel="stylesheet" type="text/css" href="${ctxPath}/share/css/oscarMDSIndex.css"/>
    <link rel="stylesheet" type="text/css" href="${ctxPath}/share/css/OscarStandardLayout.css"/>
    <link rel="stylesheet" type="text/css" href="${ctxPath}/share/css/global.css"/>

    <style>
        #inbox_wrapper {
            width: 100%;
            min-height: 100vh;
            box-sizing: border-box;
        }
        .inbox-header-bar {
            display: flex;
            flex-wrap: wrap;
            align-items: center;
            justify-content: space-between;
            gap: 8px;
            padding: 6px 10px;
            background-color: #376c95;
            color: #ffffff;
        }
        .inbox-header-bar a {
            color: #ffffff;
            text-decoration: underline;
            margin-right: 10px;
            font-size: 0.85rem;
        }
        .inbox-toolbar {
            display: flex;
            flex-wrap: wrap;
            align-items: center;
            gap: 6px;
            padding: 6px 10px;
            background-color: #d7dbf5;
            border-bottom: 1px solid #9999cc;
        }
        #readerViewTable {
            width: 100%;
            table-layout: fixed;
        }
        #categoryList {
            width: 240px;
            vertical-align: top;
        }
        .inbox-content-cell {
            vertical-align: top;
            padding: 0 6px;
        }
        #docViews {
            overflow-y: auto;
            max-height: calc(100vh - 110px);
            min-height: 420px;
        }
    </style>

    <script>
        var ctx = "${carlos:forJavaScriptBlock(ctxPath)}";
        var contextpath = ctx;
        var providerNo = "${carlos:forJavaScriptBlock(vm.providerNo)}";
        var searchProviderNo = "${carlos:forJavaScriptBlock(vm.searchProviderNo)}";
        var selected_category = ${vm.selectedCategory};
        var selected_category_patient = "${carlos:forJavaScriptBlock(vm.selectedCategoryPatient)}";
        var selected_category_type = "${carlos:forJavaScriptBlock(vm.selectedCategoryType)}";
    </script>

    <script src="${ctxPath}/share/calendar/calendar.js"></script>
    <script src="${ctxPath}/share/calendar/lang/<fmt:message key='global.javascript.calendar'/>"></script>
    <script src="${ctxPath}/share/calendar/calendar-setup.js"></script>
    <script src="${ctxPath}/library/jquery/jquery-3.7.1.min.js"></script>
    <script src="${ctxPath}/library/jquery/jquery-compat.js"></script>
    <script src="${ctxPath}/library/jquery/jquery-ui-1.14.2.min.js"></script>
    <script src="${ctxPath}/share/javascript/csrfTokenFetch.js"></script>
    <script src="${ctxPath}/library/dompurify/purify.min.js"></script>
    <script src="${ctxPath}/js/jquery.tablesorter.min.js"></script>
    <script src="${ctxPath}/js/jquery.tablesorter.widgets.js"></script>
    <script src="${ctxPath}/js/demographicProviderAutocomplete.js"></script>
    <script src="${ctxPath}/js/carlosAutocomplete.js"></script>
    <script src="${ctxPath}/js/global.js"></script>
    <script src="${ctxPath}/share/javascript/Oscar.js"></script>
    <script src="${ctxPath}/documentManager/showDocument.js"></script>
    <script src="${ctxPath}/hospitalReportManager/hrmActions.js"></script>
    <script src="${ctxPath}/js/documentDescriptionTypeahead.js"></script>
    <script src="${ctxPath}/js/documentImageLoader.js"></script>
    <%@ include file="/WEB-INF/jsp/documentManager/documentMutationScripts.jspf" %>
    <script src="${ctxPath}/share/javascript/oscarMDSIndex.js"></script>
</head>
<body>
<div id="inbox_wrapper">
    <c:if test="${vm.inboxDocumentsIncomplete}">
        <div data-inbox-incomplete="true" role="alert" class="alert alert-warning mb-1">
            <fmt:message key="inbox.documentsIncomplete"/>
        </div>
    </c:if>

    <div class="inbox-header-bar">
        <div class="inbox-title fw-bold">
            <fmt:message key="oscarMDS.index.title"/>
        </div>
        <nav aria-label="Inbox navigation">
            <a href="${ctxPath}/oscarMDS/ForwardingRules?providerNo=${carlos:forUriComponent(vm.providerNo)}"
               onclick="popupStart(500, 600, this.href, 'forwardingRules'); return false;">Forwarding Rules</a>
            <a href="${ctxPath}/lab/CA/ALL/ViewInsideLabUpload"
               onclick="popupStart(600, 800, this.href, 'hl7LabUpload'); return false;">HL7 Lab Upload</a>
            <c:choose>
                <c:when test="${vm.legacyDocumentUploadEnabled}">
                    <a href="${ctxPath}/documentManager/ViewHtml5AddDocuments"
                       onclick="popupStart(700, 960, this.href, 'uploadDoc'); return false;">Upload Doc</a>
                </c:when>
                <c:otherwise>
                    <a href="${ctxPath}/documentManager/ViewDocumentUploader"
                       onclick="popupStart(700, 960, this.href, 'uploadDoc'); return false;">Upload Doc</a>
                </c:otherwise>
            </c:choose>
            <a href="${ctxPath}/documentManager/inboxManage?method=getDocumentsInQueues"
               onclick="popupStart(700, 1000, this.href, 'pendingDocs'); return false;">Pending Docs</a>
            <a href="${ctxPath}/documentManager/ViewIncomingDocs"
               onclick="popupStart(700, 1000, this.href, 'incomingDocs'); return false;">Incoming Docs</a>
            <c:if test="${not vm.britishColumbiaBillingRegion}">
                <a href="${ctxPath}/oscarMDS/ViewCreateLab"
                   onclick="popupStart(700, 960, this.href, 'createLab'); return false;">Create Lab</a>
            </c:if>
        </nav>
    </div>

    <form name="reassignForm" method="post" action="ReportReassign" id="lab_form">
        <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
        <input type="hidden" name="providerNo" value="${carlos:forHtmlAttribute(vm.providerNo)}"/>
        <input type="hidden" name="searchProviderNo" value="${carlos:forHtmlAttribute(vm.searchProviderNo)}"/>
        <c:if test="${vm.lnameParam != null}">
            <input type="hidden" name="lname" value="${carlos:forHtmlAttribute(vm.lnameParam)}"/>
        </c:if>
        <c:if test="${vm.fnameParam != null}">
            <input type="hidden" name="fname" value="${carlos:forHtmlAttribute(vm.fnameParam)}"/>
        </c:if>
        <c:if test="${vm.hnumParam != null}">
            <input type="hidden" name="hnum" value="${carlos:forHtmlAttribute(vm.hnumParam)}"/>
        </c:if>
        <input type="hidden" name="status" value="${carlos:forHtmlAttribute(vm.ackStatus)}"/>
        <input type="hidden" name="selectedProviders" value=""/>
        <input type="hidden" name="favorites" value=""/>
        <input type="hidden" name="isListView" value="${initialListView ? 'true' : 'false'}"/>

        <div class="inbox-toolbar">
            <button type="button" id="listSwitcher" class="btn btn-sm btn-outline-secondary"
                    style="display:none;" onclick="switchInboxViewMode(true);">
                <fmt:message key="oscarMDS.index.btnDefaultView"/>
            </button>
            <button type="button" id="readerSwitcher" class="btn btn-sm btn-outline-secondary"
                    onclick="switchInboxViewMode(false);">
                <fmt:message key="inbox.inboxmanager.msgPreviewModes"/>
            </button>
            <c:if test="${vm.demographicNo == null}">
                <button type="button" id="inboxSearchBtn" class="btn btn-sm btn-outline-primary"
                        onclick="window.location.href='${carlos:forJavaScriptAttribute(ctxPath)}/oscarMDS/ViewSearch?providerNo=' + encodeURIComponent('${carlos:forJavaScriptAttribute(vm.providerNo)}');">
                    <fmt:message key="oscarMDS.index.btnSearch"/>
                </button>
            </c:if>
            <button type="button" id="loadAllInboxBtn" class="btn btn-sm btn-outline-secondary"
                    onclick="loadAllInbox();">
                <fmt:message key="oscarMDS.index.btnLoadAll"/>
            </button>
            <button type="button" id="closeInboxBtn" class="btn btn-sm btn-outline-secondary"
                    onclick="wrapUp();">
                <fmt:message key="oscarMDS.index.btnClose"/>
            </button>
        </div>
    </form>

    <table id="readerViewTable">
        <tr>
            <td id="categoryList">
                <input type="hidden" id="categoryHash" value="${carlos:forHtmlAttribute(vm.categoryHash)}"/>
                <div class="documentSummaryList">
                    <details id="masterDocumentSummary" open="open">
                        <summary>
                            <a id="totalAll" href="#"
                               onclick="return selectInboxCategory(CATEGORY_ALL, '', '', 'all', this);">
                                <fmt:message key="inbox.inboxmanager.msgAll"/>
                                (<span id="totalNumDocs">${carlos:forHtml(vm.totalNumDocs)}</span>)
                            </a>
                        </summary>
                        <ul>
                            <li>
                                <a id="totalDocs" href="#"
                                   onclick="return selectInboxCategory(CATEGORY_DOCUMENTS, '', CATEGORY_TYPE_DOC, 'documents', this);">
                                    <fmt:message key="inboxhub.list.documents"/>
                                    (<span id="totalDocsNum">${carlos:forHtml(vm.totalDocs)}</span>)
                                </a>
                            </li>
                            <li>
                                <a id="totalHL7s" href="#"
                                   onclick="return selectInboxCategory(CATEGORY_HL7, '', CATEGORY_TYPE_HL7, 'labs', this);">
                                    <fmt:message key="inboxhub.list.labs"/>
                                    (<span id="totalHL7Num">${carlos:forHtml(vm.totalLabs)}</span>)
                                </a>
                            </li>
                            <li>
                                <a id="totalNormals" href="#"
                                   onclick="return selectInboxCategory(CATEGORY_NORMAL, '', '', 'normal', this);">
                                    <fmt:message key="inbox.inboxmanager.msgNormal"/>
                                    (<span id="normalNum">${carlos:forHtml(vm.normalCount)}</span>)
                                </a>
                            </li>
                            <li>
                                <a id="totalAbnormals" href="#"
                                   onclick="return selectInboxCategory(CATEGORY_ABNORMAL, '', '', 'abnormal', this);">
                                    <fmt:message key="oscarMDS.index.msgAbnormal"/>
                                    (<span id="abnormalNum">${carlos:forHtml(vm.abnormalCount)}</span>)
                                </a>
                            </li>
                        </ul>
                    </details>

                    <details class="unmatchedList" open="open">
                        <summary>
                            <a id="patient0all" href="#"
                               onclick="return selectPatientInboxCategory('0', '', 'all', this);">
                                <fmt:message key="inbox.inboxmanager.msgUnmatched"/>
                                (<span id="patientNumDocs0">${carlos:forHtml(vm.unmatchedTotal)}</span>)
                            </a>
                        </summary>
                        <ul id="labdoc0showSublist">
                            <li>
                                <a id="patient0docs" href="#"
                                   onclick="return selectPatientInboxCategory('0', CATEGORY_TYPE_DOC, 'documents', this);">
                                    <fmt:message key="inboxhub.list.documents"/>
                                    (<span id="pDocNum_0">${carlos:forHtml(vm.unmatchedDocs)}</span>)
                                </a>
                            </li>
                            <li>
                                <a id="patient0hl7s" href="#"
                                   onclick="return selectPatientInboxCategory('0', CATEGORY_TYPE_HL7, 'labs', this);">
                                    <fmt:message key="inboxhub.list.labs"/>
                                    (<span id="pLabNum_0">${carlos:forHtml(vm.unmatchedLabs)}</span>)
                                </a>
                            </li>
                            <c:if test="${vm.unmatchedHrms gt 0}">
                                <li>
                                    <a id="patient0hrms" href="#"
                                       onclick="return selectPatientInboxCategory('0', 'HRM', 'hrms', this);">
                                        <fmt:message key="inboxhub.list.hrms"/>
                                        (<span id="pHrmNum_0">${carlos:forHtml(vm.unmatchedHrms)}</span>)
                                    </a>
                                </li>
                            </c:if>
                        </ul>
                    </details>

                    <div id="patientsdoclabs">
                        <details id="patientsdoclabsDetails" open="open">
                            <summary id="patientsdoclabsSummary">
                                <fmt:message key="inbox.inboxmanager.msgPatinets"/>
                            </summary>
                            <div id="patientsdoclabsDetailList">
                                <c:forEach var="pat" items="${vm.patients}">
                                    <details>
                                        <summary>
                                            <a id="patient${carlos:forHtmlAttribute(pat.id)}all" href="#"
                                               onclick="return selectPatientInboxCategory('${carlos:forJavaScriptAttribute(pat.id)}', '', 'all', this);">
                                                ${carlos:forHtml(pat.displayName)}
                                                (<span id="patientNumDocs${carlos:forHtmlAttribute(pat.id)}">${carlos:forHtml(pat.totalCount)}</span>)
                                            </a>
                                        </summary>
                                        <ul id="labdoc${carlos:forHtmlAttribute(pat.id)}showSublist">
                                            <c:if test="${pat.docCount gt 0}">
                                                <li>
                                                    <a id="patient${carlos:forHtmlAttribute(pat.id)}docs" href="#"
                                                       onclick="return selectPatientInboxCategory('${carlos:forJavaScriptAttribute(pat.id)}', CATEGORY_TYPE_DOC, 'documents', this);">
                                                        <fmt:message key="inboxhub.list.documents"/>
                                                        (<span id="pDocNum_${carlos:forHtmlAttribute(pat.id)}">${carlos:forHtml(pat.docCount)}</span>)
                                                    </a>
                                                </li>
                                            </c:if>
                                            <c:if test="${pat.labCount gt 0}">
                                                <li>
                                                    <a id="patient${carlos:forHtmlAttribute(pat.id)}hl7s" href="#"
                                                       onclick="return selectPatientInboxCategory('${carlos:forJavaScriptAttribute(pat.id)}', CATEGORY_TYPE_HL7, 'labs', this);">
                                                        <fmt:message key="inboxhub.list.labs"/>
                                                        (<span id="pLabNum_${carlos:forHtmlAttribute(pat.id)}">${carlos:forHtml(pat.labCount)}</span>)
                                                    </a>
                                                </li>
                                            </c:if>
                                            <c:if test="${pat.hrmCount gt 0}">
                                                <li>
                                                    <a id="patient${carlos:forHtmlAttribute(pat.id)}hrms" href="#"
                                                       onclick="return selectPatientInboxCategory('${carlos:forJavaScriptAttribute(pat.id)}', 'HRM', 'hrms', this);">
                                                        <fmt:message key="inboxhub.list.hrms"/>
                                                        (<span id="pHrmNum_${carlos:forHtmlAttribute(pat.id)}">${carlos:forHtml(pat.hrmCount)}</span>)
                                                    </a>
                                                </li>
                                            </c:if>
                                        </ul>
                                    </details>
                                </c:forEach>
                            </div>
                        </details>
                    </div>
                </div>
            </td>
            <td class="inbox-content-cell">
                <div id="docViews"></div>
            </td>
        </tr>
    </table>

    <div id="dialog"></div>
</div>

<script>
(function () {
    "use strict";

    var LIST_PAGE_SIZE = 20;
    var READER_PAGE_SIZE = 5;
    var LOAD_ALL_PAGE_SIZE = 1000;

    var inboxState = {
        providerNo: "${carlos:forJavaScriptBlock(vm.providerNo)}",
        searchProviderNo: "${carlos:forJavaScriptBlock(vm.searchProviderNo)}",
        status: "${carlos:forJavaScriptBlock(vm.ackStatus)}",
        startDate: "${carlos:forJavaScriptBlock(vm.startDate)}",
        endDate: "${carlos:forJavaScriptBlock(vm.endDate)}",
        fname: "${carlos:forJavaScriptBlock(vm.patientFirstName)}",
        lname: "${carlos:forJavaScriptBlock(vm.patientLastName)}",
        hnum: "${carlos:forJavaScriptBlock(vm.patientHealthNumber)}",
        demographicNo: "${carlos:forJavaScriptBlock(vm.demographicNo != null ? vm.demographicNo : '')}",
        isListViewParam: ${vm.isListViewParam == null ? 'null' : (vm.isListViewParam ? 'true' : 'false')},
        isListView: true,
        view: "all",
        page: 1,
        pageSize: LIST_PAGE_SIZE,
        hasMore: true,
        loading: false,
        requestToken: 0,
        abortController: null,
        activeBoldId: "totalAll"
    };

    oldestLab = "";

    function resolveInitialView(category, categoryType) {
        if (category === CATEGORY_DOCUMENTS) {
            return "documents";
        }
        if (category === CATEGORY_HL7) {
            return "labs";
        }
        if (category === CATEGORY_NORMAL) {
            return "normal";
        }
        if (category === CATEGORY_ABNORMAL) {
            return "abnormal";
        }
        if (category === CATEGORY_PATIENT_SUB) {
            if (categoryType === CATEGORY_TYPE_DOC) {
                return "documents";
            }
            if (categoryType === CATEGORY_TYPE_HL7) {
                return "labs";
            }
            if (categoryType === "HRM") {
                return "hrms";
            }
        }
        return "all";
    }

    function resolveActiveSidebarId() {
        switch (Number(selected_category)) {
            case CATEGORY_DOCUMENTS:
                return "totalDocs";
            case CATEGORY_HL7:
                return "totalHL7s";
            case CATEGORY_NORMAL:
                return "totalNormals";
            case CATEGORY_ABNORMAL:
                return "totalAbnormals";
            case CATEGORY_PATIENT:
                return "patient" + selected_category_patient + "all";
            case CATEGORY_PATIENT_SUB:
                if (selected_category_type === CATEGORY_TYPE_DOC) {
                    return "patient" + selected_category_patient + "docs";
                }
                if (selected_category_type === CATEGORY_TYPE_HL7) {
                    return "patient" + selected_category_patient + "hl7s";
                }
                if (selected_category_type === "HRM") {
                    return "patient" + selected_category_patient + "hrms";
                }
                return "patient" + selected_category_patient + "all";
            default:
                return "totalAll";
        }
    }

    function registerTableSorterDateParser() {
        if (!window.jQuery || !jQuery.tablesorter || typeof jQuery.tablesorter.addParser !== "function") {
            return;
        }
        if (registerTableSorterDateParser.registered) {
            return;
        }
        jQuery.tablesorter.addParser({
            id: "carlosIsoDateTime",
            is: function () {
                return false;
            },
            format: function (text, table, cell) {
                if (cell) {
                    var sortValue = cell.getAttribute("data-sort-value");
                    if (sortValue && sortValue.trim() !== "") {
                        return sortValue.trim();
                    }
                }
                var primary = String(text || "").split("/")[0].trim();
                if (/^\d{4}-\d{2}-\d{2}\s+\d{2}:\d{2}(:\d{2})?/.test(primary)) {
                    var normalized = primary.replace(/\s+/, "T");
                    return normalized.length === 16 ? normalized + ":00" : normalized;
                }
                if (/^\d{4}-\d{2}-\d{2}$/.test(primary)) {
                    return primary + "T00:00:00";
                }
                return primary;
            },
            type: "text"
        });
        registerTableSorterDateParser.registered = true;
    }

    function initializeSummaryTableSorter() {
        if (!window.jQuery || !jQuery.fn || typeof jQuery.fn.tablesorter !== "function") {
            return;
        }
        registerTableSorterDateParser();
        var $summary = jQuery("#summaryView");
        if ($summary.length === 0) {
            return;
        }
        $summary.tablesorter({
            sortList: [[5, 1]],
            headers: {
                0: { sorter: false },
                5: { sorter: "carlosIsoDateTime" }
            }
        });
    }

    function loadedScriptUrlSet() {
        var urls = new Set();
        var scripts = document.scripts || [];
        for (var i = 0; i < scripts.length; i++) {
            var existingSrc = scripts[i].getAttribute("src");
            if (!existingSrc) {
                continue;
            }
            try {
                var parsed = new URL(existingSrc, window.location.href);
                urls.add(parsed.href);
                urls.add(parsed.pathname);
            } catch (ignored) {
                // Ignore unparseable src attributes.
            }
        }
        return urls;
    }

    async function executeFragmentScripts(container) {
        if (!container) {
            return;
        }
        var scripts = Array.from(container.querySelectorAll("script"));
        var loaded = loadedScriptUrlSet();
        for (var i = 0; i < scripts.length; i++) {
            var oldScript = scripts[i];
            var srcAttr = oldScript.getAttribute("src");
            if (srcAttr) {
                var resolved;
                try {
                    resolved = new URL(srcAttr, window.location.href);
                } catch (ignored) {
                    oldScript.remove();
                    continue;
                }
                if (resolved.origin !== window.location.origin) {
                    oldScript.remove();
                    continue;
                }
                if (loaded.has(resolved.href) || loaded.has(resolved.pathname)) {
                    oldScript.remove();
                    continue;
                }
                loaded.add(resolved.href);
                loaded.add(resolved.pathname);
                await new Promise(function (resolve) {
                    var fresh = document.createElement("script");
                    fresh.src = resolved.href;
                    fresh.async = false;
                    fresh.onload = resolve;
                    fresh.onerror = resolve;
                    oldScript.parentNode.replaceChild(fresh, oldScript);
                });
            } else {
                var inlineScript = document.createElement("script");
                inlineScript.textContent = oldScript.textContent || "";
                oldScript.parentNode.replaceChild(inlineScript, oldScript);
            }
        }
    }

    function buildContentPageUrl(pageNumber) {
        var params = new URLSearchParams();
        params.set("method", "prepareForContentPage");
        params.set("searchProviderNo", inboxState.searchProviderNo);
        params.set("providerNo", inboxState.providerNo);
        params.set("status", inboxState.status);
        params.set("page", String(pageNumber));
        params.set("pageSize", String(inboxState.pageSize));
        params.set("isListView", inboxState.isListView ? "true" : "false");
        params.set("startDate", inboxState.startDate);
        params.set("endDate", inboxState.endDate);
        params.set("fname", inboxState.fname);
        params.set("lname", inboxState.lname);
        params.set("hnum", inboxState.hnum);
        params.set("view", inboxState.view);
        if (oldestLab && String(oldestLab).trim() !== "") {
            params.set("newestDate", String(oldestLab).trim());
        }
        if (inboxState.demographicNo !== "") {
            params.set("demographicNo", inboxState.demographicNo);
        }
        return ctx + "/documentManager/inboxManage?" + params.toString();
    }

    function setSwitchersDisabled(disabled) {
        var listBtn = document.getElementById("listSwitcher");
        var readerBtn = document.getElementById("readerSwitcher");
        if (listBtn) {
            listBtn.disabled = disabled;
        }
        if (readerBtn) {
            readerBtn.disabled = disabled;
        }
    }

    function toggleViewSwitcherVisibility() {
        var listBtn = document.getElementById("listSwitcher");
        var readerBtn = document.getElementById("readerSwitcher");
        if (listBtn) {
            listBtn.style.display = inboxState.isListView ? "none" : "";
        }
        if (readerBtn) {
            readerBtn.style.display = inboxState.isListView ? "" : "none";
        }
        var hiddenMode = document.querySelector("#lab_form input[name='isListView']");
        if (hiddenMode) {
            hiddenMode.value = inboxState.isListView ? "true" : "false";
        }
    }

    function updateOldestLabFromFragment(rootNode) {
        if (!rootNode) {
            return;
        }
        var oldestInput = rootNode.querySelector("input[name='oldestLabValue']");
        if (oldestInput && oldestInput.value) {
            oldestLab = oldestInput.value;
        }
    }

    function setLoaderVisible(visible) {
        var loader = document.getElementById("loader");
        if (loader) {
            loader.style.display = visible ? "" : "none";
        }
    }

    function fetchContentPage(pageNumber, appendMode) {
        if (inboxState.abortController) {
            inboxState.abortController.abort();
        }
        var controller = new AbortController();
        inboxState.abortController = controller;
        inboxState.requestToken += 1;
        var token = inboxState.requestToken;
        inboxState.loading = true;
        setSwitchersDisabled(true);
        setLoaderVisible(true);

        var url = buildContentPageUrl(pageNumber);
        return fetch(url, {
            method: "GET",
            credentials: "same-origin",
            cache: "no-store",
            signal: controller.signal
        }).then(function (response) {
            if (!response.ok) {
                throw new Error("Inbox page request failed with HTTP " + response.status);
            }
            return response.text();
        }).then(async function (html) {
            if (token !== inboxState.requestToken) {
                return;
            }
            var docViews = document.getElementById("docViews");
            if (!docViews) {
                return;
            }

            if (inboxState.isListView && appendMode) {
                var parsed = new DOMParser().parseFromString(html, "text/html");
                updateOldestLabFromFragment(parsed);
                var tbody = document.getElementById("summaryBody");
                if (tbody) {
                    var incomingRows = parsed.querySelectorAll("#summaryBody tr");
                    for (var i = 0; i < incomingRows.length; i++) {
                        tbody.appendChild(document.importNode(incomingRows[i], true));
                    }
                    if (window.jQuery && jQuery("#summaryView").length) {
                        jQuery("#summaryView").trigger("updateRows");
                    }
                }
                if (parsed.querySelector("input[name='NoMoreItems']")) {
                    inboxState.hasMore = false;
                }
                if (parsed.querySelector("div[data-inbox-incomplete='true']")
                        && !docViews.querySelector("div[data-inbox-incomplete='true']")) {
                    var banner = parsed.querySelector("div[data-inbox-incomplete='true']");
                    docViews.insertBefore(document.importNode(banner, true), docViews.firstChild);
                }
            } else if (!inboxState.isListView && appendMode) {
                var wrapper = document.createElement("div");
                wrapper.innerHTML = html;
                updateOldestLabFromFragment(wrapper);
                if (wrapper.querySelector("input[name='NoMoreItems']")) {
                    inboxState.hasMore = false;
                }
                docViews.appendChild(wrapper);
                await executeFragmentScripts(wrapper);
            } else {
                docViews.innerHTML = html;
                updateOldestLabFromFragment(docViews);
                if (docViews.querySelector("input[name='NoMoreItems']")) {
                    inboxState.hasMore = false;
                }
                await executeFragmentScripts(docViews);
                if (inboxState.isListView) {
                    initializeSummaryTableSorter();
                }
            }
            inboxState.page = pageNumber;
        }).catch(function (err) {
            if (token !== inboxState.requestToken) {
                return;
            }
            if (err && err.name === "AbortError") {
                return;
            }
            console.error("Failed to fetch inbox page:", err);
        }).finally(function () {
            if (token !== inboxState.requestToken) {
                return;
            }
            inboxState.loading = false;
            setLoaderVisible(false);
            setSwitchersDisabled(false);
            maybeLoadNextPageOnScroll();
        });
    }

    function maybeLoadNextPageOnScroll() {
        if (inboxState.loading || !inboxState.hasMore) {
            return;
        }
        var docViews = document.getElementById("docViews");
        if (!docViews) {
            return;
        }
        var nearContainerBottom = docViews.scrollHeight > docViews.clientHeight
                && (docViews.scrollTop + docViews.clientHeight >= docViews.scrollHeight - 120);
        var nearWindowBottom = (window.innerHeight + window.scrollY) >= (document.documentElement.scrollHeight - 120);
        if (nearContainerBottom || nearWindowBottom) {
            fetchContentPage(inboxState.page + 1, true);
        }
    }

    function reloadFromFirstPage() {
        oldestLab = "";
        inboxState.page = 1;
        inboxState.hasMore = true;
        return fetchContentPage(1, false);
    }

    function clearStalePatientSearchFilters() {
        inboxState.fname = "";
        inboxState.lname = "";
        inboxState.hnum = "";
        ["fname", "lname", "hnum"].forEach(function (fieldName) {
            var input = document.querySelector("#lab_form input[name='" + fieldName + "']");
            if (input) {
                input.value = "";
            }
        });
    }

    window.selectInboxCategory = function (category, patientId, categoryType, viewName, anchorEl) {
        selected_category = category;
        selected_category_patient = patientId || "";
        selected_category_type = categoryType || "";
        inboxState.demographicNo = "";
        inboxState.view = viewName || "all";
        inboxState.pageSize = inboxState.isListView ? LIST_PAGE_SIZE : READER_PAGE_SIZE;
        inboxState.activeBoldId = anchorEl && anchorEl.id ? anchorEl.id : resolveActiveSidebarId();
        if (anchorEl && typeof un_bold === "function") {
            un_bold(anchorEl);
        }
        reloadFromFirstPage();
        return false;
    };

    window.selectPatientInboxCategory = function (patientId, categoryType, viewName, anchorEl) {
        clearStalePatientSearchFilters();
        selected_category = categoryType ? CATEGORY_PATIENT_SUB : CATEGORY_PATIENT;
        selected_category_patient = String(patientId);
        selected_category_type = categoryType || "";
        inboxState.demographicNo = String(patientId);
        inboxState.view = viewName || "all";
        inboxState.pageSize = inboxState.isListView ? LIST_PAGE_SIZE : READER_PAGE_SIZE;
        inboxState.activeBoldId = anchorEl && anchorEl.id ? anchorEl.id : resolveActiveSidebarId();
        if (anchorEl && typeof un_bold === "function") {
            un_bold(anchorEl);
        }
        reloadFromFirstPage();
        return false;
    };

    window.switchInboxViewMode = function (listView) {
        inboxState.isListView = Boolean(listView);
        inboxState.pageSize = inboxState.isListView ? LIST_PAGE_SIZE : READER_PAGE_SIZE;
        toggleViewSwitcherVisibility();
        reloadFromFirstPage();
    };

    window.loadAllInbox = function () {
        inboxState.pageSize = LOAD_ALL_PAGE_SIZE;
        reloadFromFirstPage();
    };

    window.updateCategoryList = function (force) {
        var rawQuery = window.location.search ? window.location.search.substring(1) : "method=prepareForIndexPage";
        var url = ctx + "/documentManager/inboxManage?" + rawQuery + "&ajax=true";
        return fetch(url, {
            method: "GET",
            credentials: "same-origin",
            cache: "no-store"
        }).then(function (response) {
            if (!response.ok) {
                throw new Error("Category refresh failed with HTTP " + response.status);
            }
            return response.text();
        }).then(function (html) {
            var parsed = new DOMParser().parseFromString(html, "text/html");
            var nextList = parsed.getElementById("categoryList");
            var currentList = document.getElementById("categoryList");
            if (!nextList || !currentList) {
                return;
            }
            var nextHashEl = parsed.getElementById("categoryHash");
            var currentHashEl = document.getElementById("categoryHash");
            var nextHash = nextHashEl ? nextHashEl.value : "";
            var currentHash = currentHashEl ? currentHashEl.value : "";
            if (!force && nextHash !== "" && nextHash === currentHash) {
                return;
            }
            currentList.innerHTML = nextList.innerHTML;
            if (typeof re_bold === "function") {
                re_bold(inboxState.activeBoldId || resolveActiveSidebarId());
            }
        }).catch(function (err) {
            console.error("Unable to refresh inbox category counts:", err);
        });
    };

    window.refreshCategoryList = function () {
        return window.updateCategoryList(true);
    };

    window.removeReport = function (id, labType) {
        if (typeof labDocumentRows === "function") {
            labDocumentRows(id, labType).remove();
        } else {
            var fallbackRow = document.getElementById("labdoc_" + id);
            if (fallbackRow) {
                fallbackRow.remove();
            }
        }
        window.refreshCategoryList();
        maybeLoadNextPageOnScroll();
    };

    jQuery(function () {
        if (jQuery("#dialog").length && typeof jQuery.fn.dialog === "function") {
            jQuery("#dialog").dialog({
                autoOpen: false,
                modal: true
            });
        }

        if (inboxState.isListViewParam === null) {
            inboxState.isListView = inboxState.demographicNo === "";
        } else {
            inboxState.isListView = Boolean(inboxState.isListViewParam);
        }
        inboxState.pageSize = inboxState.isListView ? LIST_PAGE_SIZE : READER_PAGE_SIZE;
        inboxState.view = resolveInitialView(Number(selected_category), selected_category_type);
        if (selected_category_patient) {
            inboxState.demographicNo = selected_category_patient;
        }
        inboxState.activeBoldId = resolveActiveSidebarId();
        if (typeof re_bold === "function") {
            re_bold(inboxState.activeBoldId);
        }
        toggleViewSwitcherVisibility();

        var docViews = document.getElementById("docViews");
        if (docViews) {
            docViews.addEventListener("scroll", maybeLoadNextPageOnScroll);
        }
        window.addEventListener("scroll", maybeLoadNextPageOnScroll);

        fetchContentPage(1, false);
    });
})();
</script>
</body>
</html>
</c:if>

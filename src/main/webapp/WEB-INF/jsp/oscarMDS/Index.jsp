<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; version 3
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

    SPDX-License-Identifier: GPL-3.0-or-later

    Purpose:
        Scriptlet-free MVC shell for the CARLOS clinical document and lab inbox.
        Consumes the immutable InboxIndexViewModel prepared by DmsInboxManageController.

    @since 2026-12-19
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="vm" value="${requestScope.inboxIndexViewModel}"/>
<c:set var="ctxPath" value="${pageContext.request.contextPath}"/>
<c:set var="reqLang" value="${pageContext.request.locale.language}"/>
<c:choose>
    <c:when test="${reqLang eq 'fr' || reqLang eq 'es' || reqLang eq 'pl' || reqLang eq 'pt'}">
        <c:set var="calLang" value="${reqLang}"/>
    </c:when>
    <c:otherwise>
        <c:set var="calLang" value="en"/>
    </c:otherwise>
</c:choose>
<c:set var="initialListView" value="${vm != null && vm.isListViewParam() != null ? vm.isListViewParam() : true}"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <title><fmt:message key="oscarMDS.index.title"/></title>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctxPath)}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctxPath)}/library/jquery/jquery-ui-1.14.2.min.css"/>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctxPath)}/share/calendar/calendar.css"/>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctxPath)}/share/css/oscarMDSIndex.css"/>
    <style>
        #carlos-inbox-shell {
            display: flex;
            flex-direction: column;
            min-height: 100vh;
        }
        #carlos-inbox-toolbar {
            display: flex;
            flex-wrap: wrap;
            align-items: center;
            gap: 0.5rem;
            padding: 0.4rem 0.75rem;
            background-color: #9999cc;
            color: #ffffff;
        }
        #readerViewTable {
            width: 100%;
            table-layout: fixed;
        }
        #categoryList {
            width: 240px;
            vertical-align: top;
        }
        #docViewsCell {
            vertical-align: top;
        }
        #docViews {
            overflow-y: auto;
            max-height: calc(100vh - 90px);
            padding: 0.25rem 0.5rem;
        }
    </style>
    <script src="${carlos:forHtmlAttribute(ctxPath)}/share/calendar/calendar.js"></script>
    <script src="${carlos:forHtmlAttribute(ctxPath)}/share/calendar/lang/calendar-${carlos:forHtmlAttribute(calLang)}.js"></script>
    <script src="${carlos:forHtmlAttribute(ctxPath)}/share/calendar/calendar-setup.js"></script>
    <script src="${carlos:forHtmlAttribute(ctxPath)}/library/jquery/jquery-3.7.1.min.js"></script>
    <script src="${carlos:forHtmlAttribute(ctxPath)}/library/jquery/jquery-compat.js"></script>
    <script src="${carlos:forHtmlAttribute(ctxPath)}/library/jquery/jquery-ui-1.14.2.min.js"></script>
    <script src="${carlos:forHtmlAttribute(ctxPath)}/library/dompurify/purify.min.js"></script>
    <script src="${carlos:forHtmlAttribute(ctxPath)}/share/javascript/csrfTokenFetch.js"></script>
    <script src="${carlos:forHtmlAttribute(ctxPath)}/js/jquery.tablesorter.min.js"></script>
    <script src="${carlos:forHtmlAttribute(ctxPath)}/js/jquery.tablesorter.widgets.js"></script>
    <script src="${carlos:forHtmlAttribute(ctxPath)}/js/demographicProviderAutocomplete.js"></script>
    <script src="${carlos:forHtmlAttribute(ctxPath)}/js/carlosAutocomplete.js"></script>
    <script src="${carlos:forHtmlAttribute(ctxPath)}/js/global.js"></script>
    <script src="${carlos:forHtmlAttribute(ctxPath)}/share/javascript/Oscar.js"></script>
    <script src="${carlos:forHtmlAttribute(ctxPath)}/documentManager/showDocument.js"></script>
    <script src="${carlos:forHtmlAttribute(ctxPath)}/hospitalReportManager/hrmActions.js"></script>
    <script src="${carlos:forHtmlAttribute(ctxPath)}/js/documentDescriptionTypeahead.js"></script>
    <script src="${carlos:forHtmlAttribute(ctxPath)}/js/documentImageLoader.js"></script>
    <%@ include file="/WEB-INF/jsp/documentManager/documentMutationScripts.jspf" %>
    <script>
        var ctx = "${carlos:forJavaScriptBlock(ctxPath)}";
        var contextpath = ctx;
    </script>
    <carlos:script src="/js/carlosPage.js"/>
    <script src="${carlos:forHtmlAttribute(ctxPath)}/share/javascript/oscarMDSIndex.js"></script>
</head>
<body>
<div id="carlos-inbox-shell">
    <c:if test="${(vm != null && vm.inboxDocumentsIncomplete()) || requestScope.inboxDocumentsIncomplete == true}">
        <div data-inbox-incomplete="true" role="alert" class="alert alert-warning mb-1">
            <fmt:message key="inbox.documentsIncomplete"/>
        </div>
    </c:if>

    <div id="carlos-inbox-toolbar">
        <span class="fw-bold me-auto"><fmt:message key="oscarMDS.index.title"/></span>
        <button type="button" class="btn btn-sm btn-light"
                onclick="popupStart(600, 900, '${carlos:forJavaScriptAttribute(ctxPath)}/oscarMDS/ViewSearch?providerNo=${carlos:forUriComponent(vm.providerNo())}', 'search'); return false;">
            <fmt:message key="oscarMDS.index.btnSearch"/>
        </button>
        <oscar:oscarPropertiesCheck property="billregion" value="ON">
            <c:if test="${olisSearchEnabled == true}">
                <button type="button" id="carlos-inbox-olis-search" class="btn btn-sm btn-light"
                        onclick="popupStart(800, 1100, '${carlos:forJavaScriptAttribute(ctxPath)}/olis/search', 'olisSearch'); return false;">
                    <fmt:message key="olis.inbox.btnSearch"/>
                </button>
            </c:if>
        </oscar:oscarPropertiesCheck>
        <button type="button" class="btn btn-sm btn-light"
                onclick="popupStart(800, 1200, '${carlos:forJavaScriptAttribute(ctxPath)}/documentManager/ViewIncomingDocs', 'incomingDocs');">
            <fmt:message key="inboxmanager.document.incomingDocs"/>
        </button>
        <button type="button" class="btn btn-sm btn-light"
                onclick="popupStart(800, 1000, '${carlos:forJavaScriptAttribute(ctxPath)}/documentManager/inboxManage?method=getDocumentsInQueues', 'pendingDocs');">
            <fmt:message key="inboxmanager.document.pendingDocs"/>
        </button>
        <c:choose>
            <c:when test="${vm != null && vm.legacyDocumentUploadEnabled()}">
                <button type="button" class="btn btn-sm btn-light"
                        onclick="popupStart(600, 900, '${carlos:forJavaScriptAttribute(ctxPath)}/documentManager/ViewHtml5AddDocuments', 'docUpload'); return false;">
                    <fmt:message key="inboxmanager.document.uploadDoc"/>
                </button>
            </c:when>
            <c:otherwise>
                <button type="button" class="btn btn-sm btn-light"
                        onclick="popupStart(600, 900, '${carlos:forJavaScriptAttribute(ctxPath)}/documentManager/ViewDocumentUploader', 'docUpload'); return false;">
                    <fmt:message key="inboxmanager.document.uploadDoc"/>
                </button>
            </c:otherwise>
        </c:choose>
        <button type="button" class="btn btn-sm btn-light"
                onclick="popupStart(800, 1000, '${carlos:forJavaScriptAttribute(ctxPath)}/lab/CA/ALL/ViewInsideLabUpload', 'labUpload');">
            <fmt:message key="admin.admin.hl7LabUpload"/>
        </button>
        <oscar:oscarPropertiesCheck property="billregion" value="BC">
            <c:set var="isBcInbox" value="true"/>
        </oscar:oscarPropertiesCheck>
        <c:if test="${!isBcInbox}">
            <button type="button" class="btn btn-sm btn-light"
                    onclick="popupStart(800, 1000, '${carlos:forJavaScriptAttribute(ctxPath)}/oscarMDS/ViewCreateLab', 'createLab');">
                <fmt:message key="global.createLab"/>
            </button>
        </c:if>
        <button type="button" class="btn btn-sm btn-light"
                onclick="popupStart(800, 1000, '${carlos:forJavaScriptAttribute(ctxPath)}/oscarMDS/ForwardingRules?providerNo=${carlos:forUriComponent(vm.providerNo())}', 'forwardingRules');">
            <fmt:message key="inboxhub.topbar.forwardingRules"/>
        </button>
        <button type="button" id="carlos-inbox-load-all" class="btn btn-sm btn-light">
            <fmt:message key="oscarMDS.index.btnLoadAll"/>
        </button>
        <button type="button" id="carlos-inbox-list-toggle" class="btn btn-sm btn-light"
                <c:if test="${initialListView}">hidden</c:if>>
            <fmt:message key="oscarMDS.index.btnDefaultView"/>
        </button>
        <button type="button" id="carlos-inbox-reader-toggle" class="btn btn-sm btn-light"
                <c:if test="${!initialListView}">hidden</c:if>>
            <fmt:message key="inbox.inboxmanager.msgPreviewModes"/>
        </button>
        <button type="button" class="btn btn-sm btn-outline-light" onclick="window.close(); return false;">
            <fmt:message key="oscarMDS.index.btnClose"/>
        </button>
    </div>

    <form name="reassignForm" method="post" action="ReportReassign" id="lab_form">
        <input type="hidden" name="CSRF-TOKEN" value=""/>
        <input type="hidden" name="providerNo" value="${carlos:forHtmlAttribute(vm.providerNo())}"/>
        <input type="hidden" name="searchProviderNo" value="${carlos:forHtmlAttribute(vm.searchProviderNo())}"/>
        <c:if test="${vm != null && vm.lnameParam() != null}">
            <input type="hidden" name="lname" value="${carlos:forHtmlAttribute(vm.lnameParam())}"/>
        </c:if>
        <c:if test="${vm != null && vm.fnameParam() != null}">
            <input type="hidden" name="fname" value="${carlos:forHtmlAttribute(vm.fnameParam())}"/>
        </c:if>
        <c:if test="${vm != null && vm.hnumParam() != null}">
            <input type="hidden" name="hnum" value="${carlos:forHtmlAttribute(vm.hnumParam())}"/>
        </c:if>
        <input type="hidden" name="status" value="${carlos:forHtmlAttribute(vm.ackStatus())}"/>
        <input type="hidden" name="selectedProviders" value=""/>
        <input type="hidden" name="favorites" value=""/>
        <input type="hidden" name="isListView" value="${initialListView ? 'true' : 'false'}"/>
        <input type="hidden" id="carlos-inbox-category-digest" value="${vm != null ? vm.categoryDigest() : 0}"/>

        <table id="readerViewTable">
            <tbody>
            <tr>
                <td id="categoryList">
                    <div class="documentSummaryList">
                        <details id="masterDocumentSummary" open>
                            <summary>
                                <a id="carlos-cat-all" href="javascript:void(0);"
                                   data-inbox-category="1" data-inbox-filter="all">
                                    <fmt:message key="inbox.inboxmanager.msgAll"/>
                                    (<span id="totalNumDocs">${vm != null ? vm.totalNumDocs() : 0}</span>)
                                </a>
                            </summary>
                            <ul>
                                <li>
                                    <a id="carlos-cat-docs" href="javascript:void(0);"
                                       data-inbox-category="2" data-inbox-filter="documents">
                                        <fmt:message key="inboxhub.list.documents"/>
                                        (<span id="totalDocsNum">${vm != null ? vm.totalDocs() : 0}</span>)
                                    </a>
                                </li>
                                <li>
                                    <a id="carlos-cat-hl7" href="javascript:void(0);"
                                       data-inbox-category="3" data-inbox-filter="labs">
                                        <fmt:message key="inboxhub.list.labs"/>
                                        (<span id="totalHL7Num">${vm != null ? vm.totalLabs() : 0}</span>)
                                    </a>
                                </li>
                                <li>
                                    <a id="carlos-cat-normal" href="javascript:void(0);"
                                       data-inbox-category="4" data-inbox-filter="normal">
                                        <fmt:message key="inbox.inboxmanager.msgNormal"/>
                                        (${vm != null ? vm.normalCount() : 0})
                                    </a>
                                </li>
                                <li>
                                    <a id="carlos-cat-abnormal" href="javascript:void(0);"
                                       data-inbox-category="5" data-inbox-filter="abnormal">
                                        <fmt:message key="oscarMDS.index.msgAbnormal"/>
                                        (${vm != null ? vm.abnormalCount() : 0})
                                    </a>
                                </li>
                            </ul>
                        </details>

                        <details class="unmatchedList" open>
                            <summary>
                                <a id="patient0all" href="javascript:void(0);"
                                   data-inbox-patient="0" data-inbox-category="1" data-inbox-filter="all">
                                    <fmt:message key="inbox.inboxmanager.msgUnmatched"/>
                                    (<span id="patientNumDocs0">${vm != null ? vm.unmatchedTotal() : 0}</span>)
                                </a>
                            </summary>
                            <ul id="labdoc0showSublist">
                                <li>
                                    <a id="patient0docs" href="javascript:void(0);"
                                       data-inbox-patient="0" data-inbox-category="2" data-inbox-filter="documents">
                                        <fmt:message key="inboxhub.list.documents"/>
                                        (<span id="pDocNum_0">${vm != null ? (vm.unmatchedDocs() + vm.unmatchedHrms()) : 0}</span>)
                                    </a>
                                </li>
                                <li>
                                    <a id="patient0hl7s" href="javascript:void(0);"
                                       data-inbox-patient="0" data-inbox-category="3" data-inbox-filter="labs">
                                        <fmt:message key="inboxhub.list.labs"/>
                                        (<span id="pLabNum_0">${vm != null ? vm.unmatchedLabs() : 0}</span>)
                                    </a>
                                </li>
                            </ul>
                        </details>

                        <div id="patientsdoclabs">
                            <details id="patientsdoclabsDetails" open>
                                <summary id="patientsdoclabsSummary">
                                    <fmt:message key="inbox.inboxmanager.msgPatinets"/>
                                    (${vm != null ? vm.patients().size() : 0})
                                </summary>
                                <details id="patientsdoclabsDetailList" open>
                                    <summary class="visually-hidden">
                                        <fmt:message key="inbox.inboxmanager.msgPatinets"/>
                                    </summary>
                                    <c:if test="${vm != null}">
                                        <c:forEach var="pat" items="${vm.patients()}">
                                            <details data-patient-id="${pat.patientId()}">
                                                <summary>
                                                    <a id="patient${pat.patientId()}all" href="javascript:void(0);"
                                                       data-inbox-patient="${pat.patientId()}"
                                                       data-inbox-category="1" data-inbox-filter="all"
                                                       title="${carlos:forHtmlAttribute(pat.displayName())}">
                                                        ${carlos:forHtml(pat.displayName())}
                                                        (<span id="patientNumDocs${pat.patientId()}">${pat.totalCount()}</span>)
                                                    </a>
                                                </summary>
                                                <ul id="labdoc${pat.patientId()}showSublist">
                                                    <c:if test="${pat.docCount() > 0}">
                                                        <li>
                                                            <a id="patient${pat.patientId()}docs" href="javascript:void(0);"
                                                               data-inbox-patient="${pat.patientId()}"
                                                               data-inbox-category="2" data-inbox-filter="documents">
                                                                <fmt:message key="inboxhub.list.documents"/>
                                                                (<span id="pDocNum_${pat.patientId()}">${pat.docCount()}</span>)
                                                            </a>
                                                        </li>
                                                    </c:if>
                                                    <c:if test="${pat.labCount() > 0}">
                                                        <li>
                                                            <a id="patient${pat.patientId()}hl7s" href="javascript:void(0);"
                                                               data-inbox-patient="${pat.patientId()}"
                                                               data-inbox-category="3" data-inbox-filter="labs">
                                                                <fmt:message key="inboxhub.list.labs"/>
                                                                (<span id="pLabNum_${pat.patientId()}">${pat.labCount()}</span>)
                                                            </a>
                                                        </li>
                                                    </c:if>
                                                </ul>
                                            </details>
                                        </c:forEach>
                                    </c:if>
                                </details>
                            </details>
                        </div>
                    </div>
                </td>
                <td id="docViewsCell">
                    <div id="carlos-inbox-load-error" class="alert alert-danger mb-1" role="alert" hidden>
                        <fmt:message key="oscarMDS.index.msgLoadIncomplete"/>
                        <button type="button" id="carlos-inbox-retry" class="btn btn-sm btn-outline-danger ms-2">
                            <fmt:message key="inboxhub.form.retryLoad"/>
                        </button>
                    </div>
                    <div id="docViews"></div>
                    <div id="loader" class="text-center py-2" role="status" hidden>
                        <span class="spinner-border spinner-border-sm text-secondary" aria-hidden="true"></span>
                        <fmt:message key="chartspace.chartSpace.msgLoading"/>
                    </div>
                </td>
            </tr>
            </tbody>
        </table>
    </form>
</div>
<div id="dialog"></div>

<script>
    var ctx = "${carlos:forJavaScriptBlock(ctxPath)}";
    var contextpath = ctx;
    oldestLab = "";

    (function () {
        var urlParams = new URLSearchParams(window.location.search);
        var urlSelectedCategory = parseInt(urlParams.get("selectedCategory") || "", 10);
        var initialCategory = !isNaN(urlSelectedCategory)
            ? urlSelectedCategory
            : ${vm != null ? vm.selectedCategory() : 1};
        var initialInPreview = urlParams.get("inPreview") === "1";
        var initialViewMode = initialInPreview
            ? "reader"
            : (${initialListView ? "true" : "false"} ? "list" : "reader");

        var categoryToKind = {
            1: "all",
            2: "documents",
            3: "labs",
            4: "normal",
            5: "abnormal"
        };
        var categoryToBoldId = {
            1: "carlos-cat-all",
            2: "carlos-cat-docs",
            3: "carlos-cat-hl7",
            4: "carlos-cat-normal",
            5: "carlos-cat-abnormal"
        };

        var state = {
            category: initialCategory,
            patientId: "${carlos:forJavaScriptBlock(vm != null ? vm.activePatientId() : '')}",
            categoryKind: categoryToKind[initialCategory] || "${carlos:forJavaScriptBlock(vm != null ? vm.activeCategoryKind() : 'all')}",
            viewMode: initialViewMode,
            page: 0,
            pageSize: 20,
            providerNo: "${carlos:forJavaScriptBlock(vm != null ? vm.providerNo() : '')}",
            searchProviderNo: "${carlos:forJavaScriptBlock(vm != null ? vm.searchProviderNo() : '')}",
            status: "${carlos:forJavaScriptBlock(vm != null ? vm.ackStatus() : '')}",
            abnormalStatus: "${carlos:forJavaScriptBlock(vm != null ? vm.abnormalStatus() : 'all')}",
            startDate: "${carlos:forJavaScriptBlock(vm != null ? vm.startDate() : '')}",
            endDate: "${carlos:forJavaScriptBlock(vm != null ? vm.endDate() : '')}",
            fname: "${carlos:forJavaScriptBlock(vm != null ? vm.patientFirstName() : '')}",
            lname: "${carlos:forJavaScriptBlock(vm != null ? vm.patientLastName() : '')}",
            hnum: "${carlos:forJavaScriptBlock(vm != null ? vm.patientHealthNumber() : '')}",
            activeBoldId: categoryToBoldId[initialCategory] || "carlos-cat-all",
            loading: false,
            loadAll: false,
            endReached: false,
            failed: false,
            listLoaded: false,
            activeAbortController: null,
            activeRequestToken: 0,
            activeCategoryRequestToken: 0,
            loadedScripts: new Set()
        };
        window.carlosInboxState = state;

        Array.prototype.forEach.call(document.querySelectorAll("script[src]"), function (scriptEl) {
            try {
                state.loadedScripts.add(new URL(scriptEl.getAttribute("src"), window.location.origin).href);
            } catch (ignored) {
                // Ignore malformed pre-existing script URLs.
            }
        });

        function syncViewToggleControls() {
            var listBtn = document.getElementById("carlos-inbox-list-toggle");
            var readerBtn = document.getElementById("carlos-inbox-reader-toggle");
            var isListInput = document.querySelector("#lab_form input[name='isListView']");
            var isList = state.viewMode === "list";
            if (listBtn) {
                listBtn.hidden = isList;
            }
            if (readerBtn) {
                readerBtn.hidden = !isList;
            }
            if (isListInput) {
                isListInput.value = isList ? "true" : "false";
            }
        }

        function buildContentQuery(pageOneBased) {
            var params = new URLSearchParams();
            params.set("method", "prepareForContentPage");
            params.set("searchProviderNo", state.searchProviderNo);
            params.set("providerNo", state.providerNo);
            params.set("status", state.status);
            params.set("page", String(pageOneBased));
            params.set("pageSize", String(state.pageSize));
            params.set("isListView", state.viewMode === "list" ? "true" : "false");
            params.set("startDate", state.startDate);
            params.set("endDate", state.endDate);
            params.set("view", state.categoryKind || "all");
            if (state.patientId !== "") {
                params.set("demographicNo", state.patientId);
            } else {
                params.set("fname", state.fname);
                params.set("lname", state.lname);
                params.set("hnum", state.hnum);
            }
            return params;
        }

        function buildIndexQuery() {
            var params = new URLSearchParams();
            params.set("method", "prepareForIndexPage");
            params.set("searchProviderNo", state.searchProviderNo);
            params.set("providerNo", state.providerNo);
            params.set("status", state.status);
            params.set("abnormalStatus", state.abnormalStatus);
            params.set("startDate", state.startDate);
            params.set("endDate", state.endDate);
            params.set("fname", state.fname);
            params.set("lname", state.lname);
            params.set("hnum", state.hnum);
            params.set("selectedCategory", String(state.category));
            return params;
        }

        function executeSameOriginScripts(scripts) {
            return scripts.reduce(function (chain, originalScript) {
                return chain.then(function () {
                    var srcAttr = originalScript.getAttribute("src");
                    if (srcAttr) {
                        var resolved;
                        try {
                            resolved = new URL(srcAttr, window.location.origin);
                        } catch (e) {
                            return;
                        }
                        if (resolved.origin !== window.location.origin) {
                            return;
                        }
                        if (state.loadedScripts.has(resolved.href)) {
                            return;
                        }
                        state.loadedScripts.add(resolved.href);
                        return new Promise(function (resolve) {
                            var el = document.createElement("script");
                            el.src = resolved.href;
                            el.onload = function () { resolve(); };
                            el.onerror = function () { resolve(); };
                            document.head.appendChild(el);
                        });
                    }
                    if (originalScript.textContent && originalScript.textContent.trim()) {
                        var inlineEl = document.createElement("script");
                        inlineEl.textContent = originalScript.textContent;
                        document.head.appendChild(inlineEl);
                        if (inlineEl.parentNode) {
                            inlineEl.parentNode.removeChild(inlineEl);
                        }
                    }
                });
            }, Promise.resolve());
        }

        // importNode only copies, so each node must also leave the source or the loop never ends.
        function moveChildren(source, target) {
            while (source.firstChild) {
                target.appendChild(document.importNode(source.firstChild, true));
                source.removeChild(source.firstChild);
            }
        }

        // Pages are read again after items left the inbox. An item on the screen stays as it is, with
        // whatever the user typed or ticked, so its new copy and the scripts in it are left out.
        function dropWhatIsShown(parsed, docViews) {
            var items = "[data-lab-type][data-segment-id]";
            var keyOf = function (item) {
                return item.getAttribute("data-lab-type") + ":" + item.getAttribute("data-segment-id");
            };
            var shown = new Set(Array.prototype.map.call(docViews.querySelectorAll(items), keyOf));
            Array.prototype.forEach.call(parsed.querySelectorAll(items), function (item) {
                if (shown.has(keyOf(item))) {
                    item.parentNode.removeChild(item);
                }
            });
            if (docViews.querySelector('[data-inbox-incomplete="true"]')) {
                Array.prototype.forEach.call(parsed.querySelectorAll('[data-inbox-incomplete="true"]'), function (notice) {
                    notice.parentNode.removeChild(notice);
                });
            }
        }

        function setLoaderVisible(visible) {
            document.getElementById("carlos-inbox-load-all").disabled = state.loadAll || state.endReached || state.failed;
            var loader = document.getElementById("loader");
            if (loader) {
                loader.hidden = !visible;
            }
        }

        function setLoadFailed(failed) {
            state.failed = failed;
            document.getElementById("carlos-inbox-load-error").hidden = !failed;
        }

        function fetchPage(reset) {
            if (reset) {
                if (state.activeAbortController) {
                    state.activeAbortController.abort();
                }
                state.page = 0;
                state.endReached = false;
                state.listLoaded = false;
                state.loadAll = false;
                oldestLab = "";
                // The rows belong to the previous selection; under the new one they would mislead.
                document.getElementById("docViews").textContent = "";
            } else if (state.loading || state.endReached || state.failed) {
                return Promise.resolve();
            }

            setLoadFailed(false);
            state.loading = true;
            setLoaderVisible(true);
            var controller = typeof AbortController === "function" ? new AbortController() : null;
            state.activeAbortController = controller;
            var requestToken = ++state.activeRequestToken;
            var targetPage = state.page + 1;
            var url = ctx + "/documentManager/inboxManage?" + buildContentQuery(targetPage).toString();

            return fetch(url, {
                credentials: "same-origin",
                cache: "no-store",
                signal: controller ? controller.signal : undefined
            }).then(function (resp) {
                if (!resp.ok) {
                    throw new Error("Inbox page request failed with status " + resp.status);
                }
                return resp.text();
            }).then(function (html) {
                if (requestToken !== state.activeRequestToken) {
                    return;
                }
                var parser = new DOMParser();
                var parsed = parser.parseFromString(html, "text/html");
                if (!parsed.querySelector("[data-carlos-inbox-page]")) {
                    // For example the sign-in page after the session ended.
                    throw new Error("The answer is not an inbox page");
                }
                var docViews = document.getElementById("docViews");
                dropWhatIsShown(parsed, docViews);
                var extractedScripts = Array.prototype.slice.call(parsed.querySelectorAll("script"));
                extractedScripts.forEach(function (s) {
                    if (s.parentNode) {
                        s.parentNode.removeChild(s);
                    }
                });

                var hasEndMarker = parsed.querySelector('[data-carlos-inbox-end="true"]') !== null;

                if (docViews) {
                    if (state.viewMode === "list") {
                        if (reset) {
                            moveChildren(parsed.body, docViews);
                            if (typeof jQuery === "function" && typeof jQuery.fn.tablesorter === "function") {
                                var $table = jQuery("#summaryView");
                                if ($table.length) {
                                    $table.tablesorter({
                                        widgets: ["zebra"],
                                        headers: { 0: { sorter: false } }
                                    });
                                }
                            }
                        } else {
                            var targetBody = document.getElementById("carlos-inbox-summary-body");
                            var incomingRows = parsed.querySelectorAll("#carlos-inbox-summary-body tr, tbody tr");
                            if (targetBody) {
                                Array.prototype.forEach.call(incomingRows, function (tr) {
                                    targetBody.appendChild(document.importNode(tr, true));
                                });
                                if (typeof jQuery === "function") {
                                    jQuery("#summaryView").trigger("update");
                                }
                            }
                            var incomingIncomplete = parsed.querySelector('[data-inbox-incomplete="true"]');
                            if (incomingIncomplete) {
                                docViews.insertBefore(document.importNode(incomingIncomplete, true), docViews.firstChild);
                            }
                            if (hasEndMarker) {
                                var endNode = parsed.querySelector('[data-carlos-inbox-end="true"]');
                                if (endNode) {
                                    docViews.appendChild(document.importNode(endNode, true));
                                }
                            }
                        }
                    } else {
                        moveChildren(parsed.body, docViews);
                    }
                }

                state.page = targetPage;
                state.listLoaded = true;
                if (hasEndMarker) {
                    state.endReached = true;
                }
                return executeSameOriginScripts(extractedScripts);
            }).catch(function (err) {
                if (requestToken !== state.activeRequestToken || (err && err.name === "AbortError")) {
                    return;
                }
                console.error("Unable to load inbox page:", err);
                setLoadFailed(true);
            }).finally(function () {
                if (requestToken === state.activeRequestToken) {
                    state.loading = false;
                    setLoaderVisible(false);
                    loadNextPageNearEnd();
                }
            });
        }

        // Without overflow the end of the list is always in view, so a short list loads on by itself.
        function loadNextPageNearEnd() {
            var docViews = document.getElementById("docViews");
            if (state.loadAll || (docViews && docViews.scrollTop + docViews.clientHeight >= docViews.scrollHeight - 120)) {
                fetchPage(false);
            }
        }

        // The server counts pages over what is still in the inbox. When items leave it, the later ones move
        // up and the next page number would skip as many, so the pages are read from the first one again.
        function startPagesAgain() {
            if (!state.listLoaded) {
                if (state.loading) {
                    fetchPage(true);
                }
                return;
            }
            if (state.activeAbortController) {
                state.activeAbortController.abort();
            }
            state.activeRequestToken++;
            state.loading = false;
            state.page = 0;
            state.endReached = false;
            state.loadAll = false;
            setLoaderVisible(false);
            var endText = document.querySelector('#docViews [data-carlos-inbox-end="true"]');
            if (endText) {
                endText.parentNode.removeChild(endText);
            }
            loadNextPageNearEnd();
        }

        function clearPreviousBold() {
            if (state.activeBoldId) {
                var prev = document.getElementById(state.activeBoldId);
                if (prev) {
                    prev.style.fontWeight = "";
                }
            }
        }

        function handleCategoryClick(event) {
            var anchor = event.target && event.target.closest ? event.target.closest("a[data-inbox-filter]") : null;
            if (!anchor) {
                return;
            }
            event.preventDefault();
            clearPreviousBold();
            state.activeBoldId = anchor.id || "";
            if (typeof re_bold === "function" && state.activeBoldId) {
                re_bold(state.activeBoldId);
            }
            var filterKind = anchor.getAttribute("data-inbox-filter") || "all";
            var categoryNum = parseInt(anchor.getAttribute("data-inbox-category") || "1", 10);
            state.categoryKind = filterKind;
            state.category = isNaN(categoryNum) ? 1 : categoryNum;
            if (anchor.hasAttribute("data-inbox-patient")) {
                state.patientId = anchor.getAttribute("data-inbox-patient") || "";
            } else {
                state.patientId = "";
            }
            fetchPage(true);
        }

        // Called whenever an item was filed, acknowledged or given to someone else.
        window.updateCategoryList = function (force) {
            // Sidebar requests can overlap, independently of the content pages they restart.
            var requestToken = ++state.activeCategoryRequestToken;
            startPagesAgain();
            var url = ctx + "/documentManager/inboxManage?" + buildIndexQuery().toString();
            return fetch(url, { credentials: "same-origin", cache: "no-store" })
                .then(function (resp) {
                    if (!resp.ok) {
                        throw new Error("Category refresh failed with status " + resp.status);
                    }
                    return resp.text();
                })
                .then(function (html) {
                    if (requestToken !== state.activeCategoryRequestToken) {
                        return false;
                    }
                    var parsed = new DOMParser().parseFromString(html, "text/html");
                    var newDigestEl = parsed.getElementById("carlos-inbox-category-digest");
                    var currentDigestEl = document.getElementById("carlos-inbox-category-digest");
                    var newDigest = newDigestEl ? newDigestEl.value : "";
                    var currentDigest = currentDigestEl ? currentDigestEl.value : "";
                    if (!force && newDigest === currentDigest) {
                        return false;
                    }
                    var newList = parsed.getElementById("categoryList");
                    var currentList = document.getElementById("categoryList");
                    if (newList && currentList) {
                        currentList.textContent = "";
                        moveChildren(newList, currentList);
                    }
                    if (currentDigestEl && newDigestEl) {
                        currentDigestEl.value = newDigest;
                    }
                    if (typeof re_bold === "function" && state.activeBoldId) {
                        re_bold(state.activeBoldId);
                    }
                    return true;
                })
                .catch(function (err) {
                    console.error("Failed to refresh inbox category sidebar:", err);
                    return false;
                });
        };

        window.refreshCategoryList = function () {
            return window.updateCategoryList(true);
        };

        window.removeReport = function (id, labType) {
            var safeId = String(id == null ? "" : id).trim();
            if (!/^[A-Za-z0-9_-]+$/.test(safeId)) {
                return;
            }
            // In reader mode labdoc_ can be nested inside a document card. Remove the typed
            // wrapper used by dropWhatIsShown, leaving reports with the same numeric id alone.
            var candidates = document.querySelectorAll('#docViews [data-lab-type][data-segment-id="' + safeId + '"]');
            var safeType = labType == null ? null : String(labType).trim();
            Array.prototype.forEach.call(candidates, function (el) {
                var rowType = el.getAttribute("data-lab-type");
                if (safeType && rowType && rowType !== safeType) {
                    return;
                }
                if (el.parentNode) {
                    el.parentNode.removeChild(el);
                }
            });
            window.refreshCategoryList();
        };

        document.addEventListener("DOMContentLoaded", function () {
            if (typeof fetchCsrfToken === "function") {
                fetchCsrfToken(ctx).catch(function () {
                    // Logged inside csrfTokenFetch.js when page is not unloading.
                });
            }
            syncViewToggleControls();

            var categoryCell = document.getElementById("categoryList");
            if (categoryCell) {
                categoryCell.addEventListener("click", handleCategoryClick);
            }
            var listBtn = document.getElementById("carlos-inbox-list-toggle");
            if (listBtn) {
                listBtn.addEventListener("click", function () {
                    state.viewMode = "list";
                    syncViewToggleControls();
                    fetchPage(true);
                });
            }
            var readerBtn = document.getElementById("carlos-inbox-reader-toggle");
            if (readerBtn) {
                readerBtn.addEventListener("click", function () {
                    state.viewMode = "reader";
                    syncViewToggleControls();
                    fetchPage(true);
                });
            }
            document.getElementById("carlos-inbox-load-all").addEventListener("click", function () {
                state.loadAll = true;
                this.disabled = true;
                fetchPage(false);
            });
            document.getElementById("carlos-inbox-retry").addEventListener("click", function () {
                setLoadFailed(false);
                fetchPage(!state.listLoaded);
            });
            var docViews = document.getElementById("docViews");
            if (docViews) {
                docViews.addEventListener("scroll", loadNextPageNearEnd);
                // Also when the window is made larger, or when previews that were dealt with have folded away.
                new ResizeObserver(loadNextPageNearEnd).observe(docViews);
            }

            if (typeof re_bold === "function" && state.activeBoldId) {
                re_bold(state.activeBoldId);
            }
            fetchPage(true);
        });
    })();
</script>
</body>
</html>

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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib prefix="csrf" uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="roleName$" value="${sessionScope.userrole},${sessionScope.user}"/>
<security:oscarSec roleName="${roleName$}" objectName="_lab" rights="r" reverse="true">
    <c:redirect url="/logoutPage"/>
</security:oscarSec>
<c:set var="vm" value="${requestScope.inboxIndexViewModel}"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8">
    <c:if test="${not empty vm.baseHref}">
        <base href="${carlos:forHtmlAttribute(vm.baseHref)}">
    </c:if>
    <title><fmt:message key="oscarMDS.index.title"/></title>
    <link rel="stylesheet" type="text/css" href="${carlos:forHtmlAttribute(ctx)}/share/css/oscarMDSIndex.css">
    <link rel="stylesheet" type="text/css" href="${carlos:forHtmlAttribute(ctx)}/library/jquery/jquery-ui.theme-1.14.2.min.css">
    <link rel="stylesheet" type="text/css" href="${carlos:forHtmlAttribute(ctx)}/share/calendar/calendar.css">
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/share/calendar/calendar.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/share/calendar/lang/calendar-en.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/share/calendar/calendar-setup.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/library/jquery/jquery-3.7.1.min.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/library/jquery/jquery-compat.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/library/jquery/jquery-ui-1.14.2.min.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/library/dompurify/purify.min.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/share/javascript/csrfTokenFetch.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/js/jquery.tablesorter.min.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/js/jquery.tablesorter.widgets.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/js/demographicProviderAutocomplete.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/js/carlosAutocomplete.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/js/global.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/share/javascript/Oscar.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/documentManager/showDocument.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/hospitalReportManager/hrmActions.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/js/documentDescriptionTypeahead.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/js/documentImageLoader.js"></script>
    <%@ include file="/WEB-INF/jsp/documentManager/documentMutationScripts.jspf" %>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/share/javascript/oscarMDSIndex.js"></script>
    <style type="text/css">
        #docViews {
            overflow-y: auto;
            max-height: calc(100vh - 110px);
            width: 100%;
        }
        #readerViewTable {
            width: 100%;
            border-collapse: collapse;
        }
        #categoryList {
            vertical-align: top;
            width: 220px;
        }
    </style>
</head>
<body>
<div id="inbox_wrapper">
    <c:if test="${vm.inboxDocumentsIncomplete}">
        <div data-inbox-incomplete="true" role="alert" class="alert alert-warning">
            <fmt:message key="inbox.documentsIncomplete"/>
        </div>
    </c:if>

    <form name="reassignForm" method="post" action="${carlos:forHtmlAttribute(ctx)}/oscarMDS/ReportReassign" id="lab_form">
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
        <input type="hidden" name="isListView" id="isListView" value="${carlos:forHtmlAttribute(vm.isListViewParam)}"/>

        <div id="inboxToolbar" class="MainTableTopRow">
            <div class="inbox-toolbar-actions">
                <button type="button" id="listSwitcher" style="display:none;" onclick="inboxController.switchToListMode();">
                    <fmt:message key="oscarMDS.index.btnDefaultView"/>
                </button>
                <button type="button" id="readerSwitcher" onclick="inboxController.switchToReaderMode();">
                    Reader View
                </button>
                <c:if test="${vm.demographicNo == null}">
                    <button type="button" id="searchBtn"
                            onclick="window.location.href='${carlos:forJavaScriptAttribute(ctx)}/oscarMDS/ViewSearch?providerNo=${carlos:forUriComponent(vm.providerNo)}';">
                        <fmt:message key="oscarMDS.index.btnSearch"/>
                    </button>
                </c:if>
                <button type="button" id="loadAllBtn" onclick="inboxController.loadAllItems();">
                    <fmt:message key="oscarMDS.index.btnLoadAll"/>
                </button>
                <button type="button" id="closeBtn" onclick="wrapUp();">
                    <fmt:message key="oscarMDS.index.btnClose"/>
                </button>
            </div>
            <div class="inbox-header-links">
                <a href="${carlos:forHtmlAttribute(ctx)}/oscarMDS/ForwardingRules?providerNo=${carlos:forUriComponent(vm.providerNo)}"
                   onclick="popupStart(500, 700, this.href, 'ForwardingRules'); return false;">Forwarding Rules</a>
                |
                <a href="${carlos:forHtmlAttribute(ctx)}/lab/CA/ALL/ViewInsideLabUpload"
                   onclick="popupStart(600, 800, this.href, 'InsideLabUpload'); return false;">HL7 Lab Upload</a>
                |
                <c:choose>
                    <c:when test="${vm.legacyDocumentUploadEnabled}">
                        <a href="${carlos:forHtmlAttribute(ctx)}/documentManager/ViewHtml5AddDocuments"
                           onclick="popupStart(600, 900, this.href, 'UploadDoc'); return false;">Upload Doc</a>
                    </c:when>
                    <c:otherwise>
                        <a href="${carlos:forHtmlAttribute(ctx)}/documentManager/ViewDocumentUploader"
                           onclick="popupStart(600, 900, this.href, 'UploadDoc'); return false;">Upload Doc</a>
                    </c:otherwise>
                </c:choose>
                |
                <a href="${carlos:forHtmlAttribute(ctx)}/documentManager/inboxManage?method=getDocumentsInQueues"
                   onclick="popupStart(700, 1000, this.href, 'PendingDocs'); return false;">Pending Docs</a>
                |
                <a href="${carlos:forHtmlAttribute(ctx)}/documentManager/ViewIncomingDocs"
                   onclick="popupStart(700, 1000, this.href, 'IncomingDocs'); return false;">Incoming Docs</a>
                <c:if test="${not vm.britishColumbiaBillingRegion}">
                    |
                    <a href="${carlos:forHtmlAttribute(ctx)}/oscarMDS/ViewCreateLab"
                       onclick="popupStart(700, 1000, this.href, 'CreateLab'); return false;">Create Lab</a>
                </c:if>
            </div>
        </div>

        <table id="readerViewTable">
            <tr>
                <td id="categoryList">
                    <input type="hidden" id="categoryHash" value="${carlos:forHtmlAttribute(vm.categoryHash)}"/>
                    <div class="documentSummaryList">
                        <ul id="masterDocumentSummary">
                            <li>
                                <a id="totalAll" href="javascript:void(0);"
                                   onclick="inboxController.selectCategory(CATEGORY_ALL, '', ''); un_bold(this); return false;">
                                    All (<span id="totalNumDocs">${carlos:forHtml(vm.totalNumDocs)}</span>)
                                </a>
                            </li>
                            <li>
                                <a id="totalDocs" href="javascript:void(0);"
                                   onclick="inboxController.selectCategory(CATEGORY_DOCUMENTS, '', ''); un_bold(this); return false;">
                                    Documents (<span id="totalDocsNum">${carlos:forHtml(vm.totalDocs)}</span>)
                                </a>
                            </li>
                            <li>
                                <a id="totalHL7s" href="javascript:void(0);"
                                   onclick="inboxController.selectCategory(CATEGORY_HL7, '', ''); un_bold(this); return false;">
                                    HL7 Labs (<span id="totalHL7Num">${carlos:forHtml(vm.totalLabs)}</span>)
                                </a>
                            </li>
                            <li>
                                <a id="totalNormals" href="javascript:void(0);"
                                   onclick="inboxController.selectCategory(CATEGORY_NORMAL, '', ''); un_bold(this); return false;">
                                    Normal<c:if test="${vm.normalCount != null}"> (<span>${carlos:forHtml(vm.normalCount)}</span>)</c:if>
                                </a>
                            </li>
                            <li>
                                <a id="totalAbnormals" href="javascript:void(0);"
                                   onclick="inboxController.selectCategory(CATEGORY_ABNORMAL, '', ''); un_bold(this); return false;">
                                    Abnormal<c:if test="${vm.abnormalCount != null}"> (<span>${carlos:forHtml(vm.abnormalCount)}</span>)</c:if>
                                </a>
                            </li>
                        </ul>
                    </div>

                    <div class="unmatchedList">
                        <dl>
                            <dt>
                                <a id="patient0all" href="javascript:void(0);"
                                   onclick="inboxController.selectPatientCategory('0', ''); un_bold(this); return false;">
                                    Unmatched (<span id="patientNumDocs0">${carlos:forHtml(vm.totalUnmatched)}</span>)
                                </a>
                            </dt>
                            <dd id="labdoc0showSublist">
                                <dl>
                                    <dt>
                                        <a id="patient0docs" href="javascript:void(0);"
                                           onclick="inboxController.selectPatientCategory('0', CATEGORY_TYPE_DOC); un_bold(this); return false;">
                                            Documents (<span id="pDocNum_0">${carlos:forHtml(vm.unmatchedDocs)}</span>)
                                        </a>
                                    </dt>
                                    <dt>
                                        <a id="patient0hl7s" href="javascript:void(0);"
                                           onclick="inboxController.selectPatientCategory('0', CATEGORY_TYPE_HL7); un_bold(this); return false;">
                                            HL7s (<span id="pLabNum_0">${carlos:forHtml(vm.unmatchedLabs)}</span>)
                                        </a>
                                    </dt>
                                </dl>
                            </dd>
                        </dl>
                    </div>

                    <div id="patientsdoclabs">
                        <details id="patientsdoclabsDetails" open="open">
                            <summary id="patientsdoclabsSummary">Patients</summary>
                            <div id="patientsdoclabsDetailList">
                                <c:forEach var="pat" items="${vm.patients}">
                                    <dl>
                                        <dt>
                                            <a id="patient${carlos:forHtmlAttribute(pat.id)}all" href="javascript:void(0);"
                                               onclick="inboxController.selectPatientCategory('${carlos:forJavaScriptAttribute(pat.id)}', ''); un_bold(this); return false;"
                                               title="${carlos:forHtmlAttribute(pat.displayName)}">
                                                ${carlos:forHtml(pat.displayName)} (<span id="patientNumDocs${carlos:forHtmlAttribute(pat.id)}">${carlos:forHtml(pat.totalCount)}</span>)
                                            </a>
                                        </dt>
                                        <dd id="labdoc${carlos:forHtmlAttribute(pat.id)}showSublist">
                                            <dl>
                                                <dt>
                                                    <a id="patient${carlos:forHtmlAttribute(pat.id)}docs" href="javascript:void(0);"
                                                       onclick="inboxController.selectPatientCategory('${carlos:forJavaScriptAttribute(pat.id)}', CATEGORY_TYPE_DOC); un_bold(this); return false;">
                                                        Documents (<span id="pDocNum_${carlos:forHtmlAttribute(pat.id)}">${carlos:forHtml(pat.docCount)}</span>)
                                                    </a>
                                                </dt>
                                                <dt>
                                                    <a id="patient${carlos:forHtmlAttribute(pat.id)}hl7s" href="javascript:void(0);"
                                                       onclick="inboxController.selectPatientCategory('${carlos:forJavaScriptAttribute(pat.id)}', CATEGORY_TYPE_HL7); un_bold(this); return false;">
                                                        HL7s (<span id="pLabNum_${carlos:forHtmlAttribute(pat.id)}">${carlos:forHtml(pat.labCount)}</span>)
                                                    </a>
                                                </dt>
                                            </dl>
                                        </dd>
                                    </dl>
                                </c:forEach>
                            </div>
                        </details>
                    </div>
                </td>
                <td style="vertical-align: top;">
                    <div id="docViews"></div>
                </td>
            </tr>
        </table>
    </form>
</div>
<div id="dialog" style="display:none;"></div>

<script type="text/javascript">
    var ctx = "${carlos:forJavaScriptBlock(ctx)}";
    var contextpath = ctx;
    if (typeof CATEGORY_HRM === "undefined") {
        var CATEGORY_HRM = 8;
    }
    var selected_category = ${carlos:forJavaScriptBlock(vm.selectedCategory)};
    var selected_category_patient = "${carlos:forJavaScriptBlock(vm.selectedCategoryPatient)}";
    var selected_category_type = "${carlos:forJavaScriptBlock(vm.selectedCategoryType)}";
    oldestLab = "";

    var inboxController = (function () {
        var state = {
            providerNo: "${carlos:forJavaScriptBlock(vm.providerNo)}",
            searchProviderNo: "${carlos:forJavaScriptBlock(vm.searchProviderNo)}",
            demographicNo: "${carlos:forJavaScriptBlock(vm.demographicNo)}",
            status: "${carlos:forJavaScriptBlock(vm.ackStatus)}",
            abnormalStatus: "${carlos:forJavaScriptBlock(vm.abnormalStatus)}",
            abnormalStatusCode: "${carlos:forJavaScriptBlock(vm.abnormalStatusCode)}",
            startDate: "${carlos:forJavaScriptBlock(vm.startDate)}",
            endDate: "${carlos:forJavaScriptBlock(vm.endDate)}",
            fname: "${carlos:forJavaScriptBlock(vm.patientFirstName)}",
            lname: "${carlos:forJavaScriptBlock(vm.patientLastName)}",
            hnum: "${carlos:forJavaScriptBlock(vm.patientHealthNumber)}",
            isListViewParam: <c:choose><c:when test="${vm.isListViewParam == null}">null</c:when><c:otherwise>${carlos:forJavaScriptBlock(vm.isListViewParam)}</c:otherwise></c:choose>,
            isListView: true,
            page: 1,
            pageSize: 20,
            noMoreItems: false,
            loading: false,
            activeAbort: null,
            activeToken: 0
        };

        function resolveViewName() {
            if (selected_category === CATEGORY_DOCUMENTS) {
                return "documents";
            }
            if (selected_category === CATEGORY_HL7) {
                return "labs";
            }
            if (selected_category === CATEGORY_NORMAL) {
                return "normal";
            }
            if (selected_category === CATEGORY_ABNORMAL) {
                return "abnormal";
            }
            if (selected_category === CATEGORY_HRM) {
                return "hrms";
            }
            if (selected_category === CATEGORY_PATIENT_SUB) {
                if (selected_category_type === CATEGORY_TYPE_DOC) {
                    return "documents";
                }
                if (selected_category_type === CATEGORY_TYPE_HL7) {
                    return "labs";
                }
            }
            return "all";
        }

        function readInputOrState(name, fallback) {
            var el = document.querySelector("#lab_form input[name='" + name + "']");
            return el ? el.value : fallback;
        }

        function buildContentQueryUrl(pageNumber) {
            var view = resolveViewName();
            var params = new URLSearchParams();
            params.set("method", "prepareForContentPage");
            params.set("searchProviderNo", state.searchProviderNo || "");
            params.set("providerNo", state.providerNo || "");
            params.set("status", state.status || "");
            params.set("page", String(pageNumber));
            params.set("pageSize", String(state.pageSize));
            params.set("isListView", String(state.isListView));
            params.set("startDate", state.startDate || "");
            params.set("endDate", state.endDate || "");
            params.set("fname", readInputOrState("fname", state.fname || ""));
            params.set("lname", readInputOrState("lname", state.lname || ""));
            params.set("hnum", readInputOrState("hnum", state.hnum || ""));
            params.set("view", view);

            if ((view === "documents" || view === "labs" || view === "hrms")
                    && state.abnormalStatusCode && state.abnormalStatusCode !== "L") {
                params.set("abnormalStatus", state.abnormalStatusCode);
            }
            if (typeof oldestLab === "string" && oldestLab.length > 0) {
                params.set("newestDate", oldestLab);
            }
            if ((selected_category === CATEGORY_PATIENT || selected_category === CATEGORY_PATIENT_SUB)
                    && selected_category_patient !== "") {
                params.set("demographicNo", selected_category_patient);
            } else if (state.demographicNo) {
                params.set("demographicNo", state.demographicNo);
            }
            return ctx + "/documentManager/inboxManage?" + params.toString();
        }

        function normalizeSameOriginScriptUrl(src) {
            try {
                var resolved = new URL(src, window.location.origin);
                if (resolved.origin !== window.location.origin) {
                    return null;
                }
                return resolved;
            } catch (e) {
                return null;
            }
        }

        function isScriptAlreadyLoaded(resolvedUrl) {
            var existing = document.querySelectorAll("script[src]");
            for (var i = 0; i < existing.length; i++) {
                var existingSrc = existing[i].getAttribute("src");
                if (!existingSrc) {
                    continue;
                }
                try {
                    var existingUrl = new URL(existingSrc, window.location.origin);
                    if (existingUrl.href === resolvedUrl.href
                            || existingUrl.pathname === resolvedUrl.pathname) {
                        return true;
                    }
                } catch (e) {
                    // ignore malformed existing src
                }
            }
            return false;
        }

        async function executeFragmentScriptsSequentially(parsedDoc) {
            var scripts = Array.from(parsedDoc.querySelectorAll("script"));
            for (var i = 0; i < scripts.length; i++) {
                var orig = scripts[i];
                var src = orig.getAttribute("src");
                if (src) {
                    var resolved = normalizeSameOriginScriptUrl(src);
                    if (!resolved || isScriptAlreadyLoaded(resolved)) {
                        continue;
                    }
                    await new Promise(function (resolve) {
                        var el = document.createElement("script");
                        el.type = orig.getAttribute("type") || "text/javascript";
                        el.async = false;
                        el.src = resolved.href;
                        el.onload = function () { resolve(); };
                        el.onerror = function () { resolve(); };
                        document.head.appendChild(el);
                    });
                } else if (orig.textContent && orig.textContent.trim().length > 0) {
                    var inlineEl = document.createElement("script");
                    inlineEl.type = orig.getAttribute("type") || "text/javascript";
                    inlineEl.textContent = orig.textContent;
                    document.head.appendChild(inlineEl);
                    if (inlineEl.parentNode) {
                        inlineEl.parentNode.removeChild(inlineEl);
                    }
                }
            }
        }

        function registerDateOfTestParser() {
            if (!window.jQuery || !jQuery.tablesorter) {
                return;
            }
            jQuery.tablesorter.addParser({
                id: "dateOfTest",
                is: function () { return false; },
                format: function (s) {
                    var str = String(s || "");
                    if (str.indexOf("/") !== -1) {
                        return str.substring(str.indexOf("/") + 2, str.indexOf("/") + 12);
                    }
                    if (str.indexOf(" ") !== -1) {
                        return str.substring(0, 10);
                    }
                    return str;
                },
                type: "text"
            });
        }

        function initializeSummaryTableSorter() {
            if (!window.jQuery || !jQuery.tablesorter) {
                return;
            }
            var table = jQuery("#summaryView");
            if (table.length) {
                registerDateOfTestParser();
                table.tablesorter({
                    headers: { 5: { sorter: "dateOfTest" } },
                    sortList: [[5, 1]]
                });
            }
        }

        function setSwitchersDisabled(disabled) {
            var listBtn = document.getElementById("listSwitcher");
            var readerBtn = document.getElementById("readerSwitcher");
            if (listBtn) { listBtn.disabled = disabled; }
            if (readerBtn) { readerBtn.disabled = disabled; }
        }

        function updateModeButtons() {
            var listBtn = document.getElementById("listSwitcher");
            var readerBtn = document.getElementById("readerSwitcher");
            var hiddenMode = document.getElementById("isListView");
            if (hiddenMode) {
                hiddenMode.value = String(state.isListView);
            }
            if (listBtn) {
                listBtn.style.display = state.isListView ? "none" : "";
            }
            if (readerBtn) {
                readerBtn.style.display = state.isListView ? "" : "none";
            }
        }

        function insertInitialFragment(container, html) {
            var parser = new DOMParser();
            var parsedDoc = parser.parseFromString(html, "text/html");
            var bodyClone = parsedDoc.body.cloneNode(true);
            var embeddedScripts = bodyClone.querySelectorAll("script");
            embeddedScripts.forEach(function (s) {
                if (s.parentNode) {
                    s.parentNode.removeChild(s);
                }
            });
            container.textContent = "";
            while (bodyClone.firstChild) {
                container.appendChild(document.importNode(bodyClone.firstChild, true));
            }
            return executeFragmentScriptsSequentially(parsedDoc);
        }

        function appendListViewRows(html) {
            var parser = new DOMParser();
            var parsedDoc = parser.parseFromString(html, "text/html");
            var targetBody = document.getElementById("summaryBody");
            if (targetBody) {
                var parsedRows = parsedDoc.querySelectorAll("tbody tr");
                if (!parsedRows.length) {
                    parsedRows = parsedDoc.querySelectorAll("tr");
                }
                parsedRows.forEach(function (tr) {
                    targetBody.appendChild(document.importNode(tr, true));
                });
                if (window.jQuery && jQuery("#summaryView").length) {
                    jQuery("#summaryView").trigger("updateRows");
                }
            }
            if (parsedDoc.querySelector("input[name='NoMoreItems']")) {
                state.noMoreItems = true;
            }
        }

        function appendReaderFragment(container, html) {
            var parser = new DOMParser();
            var parsedDoc = parser.parseFromString(html, "text/html");
            if (parsedDoc.querySelector("input[name='NoMoreItems']")) {
                state.noMoreItems = true;
            }
            var bodyClone = parsedDoc.body.cloneNode(true);
            bodyClone.querySelectorAll("script").forEach(function (s) {
                if (s.parentNode) {
                    s.parentNode.removeChild(s);
                }
            });
            while (bodyClone.firstChild) {
                container.appendChild(document.importNode(bodyClone.firstChild, true));
            }
            return executeFragmentScriptsSequentially(parsedDoc);
        }

        function fetchPage(reset) {
            if (reset) {
                if (state.activeAbort) {
                    state.activeAbort.abort();
                }
                state.page = 1;
                state.noMoreItems = false;
                oldestLab = "";
            } else if (state.loading || state.noMoreItems) {
                return;
            }

            var myToken = ++state.activeToken;
            var controller = typeof AbortController !== "undefined" ? new AbortController() : null;
            state.activeAbort = controller;
            state.loading = true;
            setSwitchersDisabled(true);
            var loaderEl = document.getElementById("loader");
            if (loaderEl) { loaderEl.style.display = ""; }

            var requestedPage = state.page;
            var url = buildContentQueryUrl(requestedPage);
            var fetchOpts = {
                method: "GET",
                credentials: "same-origin",
                headers: { "X-Requested-With": "XMLHttpRequest" }
            };
            if (controller) {
                fetchOpts.signal = controller.signal;
            }

            fetch(url, fetchOpts)
                .then(function (resp) {
                    if (!resp.ok) {
                        throw new Error("Inbox page request failed: " + resp.status);
                    }
                    return resp.text();
                })
                .then(function (html) {
                    if (myToken !== state.activeToken) {
                        return;
                    }
                    var docViews = document.getElementById("docViews");
                    if (!docViews) {
                        return;
                    }
                    if (requestedPage === 1) {
                        return insertInitialFragment(docViews, html).then(function () {
                            if (myToken !== state.activeToken) {
                                return;
                            }
                            if (docViews.querySelector("input[name='NoMoreItems']")) {
                                state.noMoreItems = true;
                            }
                            if (state.isListView) {
                                initializeSummaryTableSorter();
                            }
                            state.page = requestedPage + 1;
                        });
                    }
                    if (state.isListView) {
                        appendListViewRows(html);
                        state.page = requestedPage + 1;
                        return;
                    }
                    return appendReaderFragment(docViews, html).then(function () {
                        if (myToken !== state.activeToken) {
                            return;
                        }
                        state.page = requestedPage + 1;
                    });
                })
                .catch(function (err) {
                    if (myToken !== state.activeToken) {
                        return;
                    }
                    if (err && err.name === "AbortError") {
                        return;
                    }
                    console.error("Failed to fetch inbox content page", err);
                })
                .finally(function () {
                    if (myToken !== state.activeToken) {
                        return;
                    }
                    state.loading = false;
                    state.activeAbort = null;
                    var loader = document.getElementById("loader");
                    if (loader) { loader.style.display = "none"; }
                    setSwitchersDisabled(false);
                });
        }

        function clearPatientSearchFilters() {
            state.fname = "";
            state.lname = "";
            state.hnum = "";
            ["fname", "lname", "hnum"].forEach(function (name) {
                var el = document.querySelector("#lab_form input[name='" + name + "']");
                if (el) { el.value = ""; }
            });
        }

        function checkScrollTrigger() {
            if (state.loading || state.noMoreItems) {
                return;
            }
            var docViews = document.getElementById("docViews");
            if (docViews && docViews.scrollHeight > docViews.clientHeight) {
                if (docViews.scrollTop + docViews.clientHeight >= docViews.scrollHeight - 120) {
                    fetchPage(false);
                    return;
                }
            }
            var docEl = document.documentElement;
            if ((window.innerHeight + window.scrollY) >= (docEl.scrollHeight - 120)) {
                fetchPage(false);
            }
        }

        return {
            init: function () {
                if (window.jQuery && jQuery("#dialog").length && jQuery.fn.dialog) {
                    jQuery("#dialog").dialog({ autoOpen: false, modal: true, width: 520 });
                }
                if (state.isListViewParam !== null) {
                    state.isListView = Boolean(state.isListViewParam);
                } else {
                    state.isListView = !state.demographicNo;
                }
                state.pageSize = state.isListView ? 20 : 5;
                updateModeButtons();

                var docViews = document.getElementById("docViews");
                if (docViews) {
                    docViews.addEventListener("scroll", checkScrollTrigger);
                }
                window.addEventListener("scroll", checkScrollTrigger);
                fetchPage(true);
            },
            switchToListMode: function () {
                state.isListView = true;
                state.pageSize = 20;
                updateModeButtons();
                fetchPage(true);
            },
            switchToReaderMode: function () {
                state.isListView = false;
                state.pageSize = 5;
                updateModeButtons();
                fetchPage(true);
            },
            loadAllItems: function () {
                state.pageSize = 1000;
                fetchPage(true);
            },
            selectCategory: function (cat, patientId, catType) {
                selected_category = cat;
                selected_category_patient = patientId || "";
                selected_category_type = catType || "";
                fetchPage(true);
            },
            selectPatientCategory: function (patientId, subType) {
                clearPatientSearchFilters();
                selected_category = subType ? CATEGORY_PATIENT_SUB : CATEGORY_PATIENT;
                selected_category_patient = String(patientId);
                selected_category_type = subType || "";
                fetchPage(true);
            },
            maybeLoadMore: function () {
                checkScrollTrigger();
            },
            buildContentQueryUrl: buildContentQueryUrl
        };
    })();

    function highlightActiveCategory() {
        var activeId = "totalAll";
        if (selected_category === CATEGORY_DOCUMENTS) {
            activeId = "totalDocs";
        } else if (selected_category === CATEGORY_HL7) {
            activeId = "totalHL7s";
        } else if (selected_category === CATEGORY_NORMAL) {
            activeId = "totalNormals";
        } else if (selected_category === CATEGORY_ABNORMAL) {
            activeId = "totalAbnormals";
        } else if (selected_category === CATEGORY_PATIENT) {
            activeId = "patient" + selected_category_patient + "all";
        } else if (selected_category === CATEGORY_PATIENT_SUB) {
            activeId = selected_category_type === CATEGORY_TYPE_DOC
                ? "patient" + selected_category_patient + "docs"
                : "patient" + selected_category_patient + "hl7s";
        }
        if (typeof re_bold === "function") {
            re_bold(activeId);
        }
    }

    function updateCategoryList() {
        var query = window.location.search ? window.location.search.substring(1) : "";
        var url = ctx + "/documentManager/inboxManage" + (query ? "?" + query + "&ajax=true" : "?ajax=true");
        return fetch(url, {
            method: "GET",
            credentials: "same-origin",
            headers: { "X-Requested-With": "XMLHttpRequest" }
        })
            .then(function (resp) {
                if (!resp.ok) {
                    throw new Error("Category refresh failed");
                }
                return resp.text();
            })
            .then(function (html) {
                var parsed = new DOMParser().parseFromString(html, "text/html");
                var incomingHashEl = parsed.getElementById("categoryHash");
                var currentHashEl = document.getElementById("categoryHash");
                var incomingHash = incomingHashEl ? incomingHashEl.value : "";
                var currentHash = currentHashEl ? currentHashEl.value : "";
                if (incomingHash !== currentHash) {
                    var incomingList = parsed.getElementById("categoryList");
                    var currentList = document.getElementById("categoryList");
                    if (incomingList && currentList) {
                        currentList.replaceWith(document.importNode(incomingList, true));
                    }
                    highlightActiveCategory();
                }
            })
            .catch(function (err) {
                console.error("Failed to update category list", err);
            });
    }

    function refreshCategoryList() {
        var currentHashEl = document.getElementById("categoryHash");
        if (currentHashEl) {
            currentHashEl.value = "-1";
        }
        return updateCategoryList();
    }

    window.removeReport = function (id, labType) {
        if (typeof labDocumentRows === "function") {
            var matched = labDocumentRows(id, labType);
            if (matched && matched.length) {
                matched.remove();
            }
        } else {
            var el = document.getElementById("labdoc_" + id);
            if (el && el.parentNode) {
                el.parentNode.removeChild(el);
            }
        }
        refreshCategoryList();
        inboxController.maybeLoadMore();
    };

    jQuery(document).ready(function () {
        inboxController.init();
    });
</script>
</body>
</html>

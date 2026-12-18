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
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="secRoleName" value="${sessionScope.userrole},${sessionScope.user}"/>
<security:oscarSec roleName="${secRoleName}" objectName="_lab" rights="r" reverse="true">
    <c:redirect url="/securityError?type=_lab"/>
</security:oscarSec>
<fmt:message key="global.javascript.calendar" var="calendarLangFile"/>
<!DOCTYPE html>
<html>
<head>
    <meta charset="UTF-8"/>
    <base href="<carlos:encode value='${inboxIndexViewModel.baseHref}' context='htmlAttribute'/>"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="oscarMDS.index.title"/></title>

    <link rel="stylesheet" type="text/css" href="${pageContext.request.contextPath}/library/jquery/jquery-ui.theme-1.14.2.min.css"/>
    <link rel="stylesheet" type="text/css" href="${pageContext.request.contextPath}/library/jquery/jquery-ui.structure-1.14.2.min.css"/>
    <link rel="stylesheet" type="text/css" href="${pageContext.request.contextPath}/css/showDocument.css"/>
    <link rel="stylesheet" type="text/css" media="all" href="${pageContext.request.contextPath}/share/css/oscarMDSIndex.css"/>
    <link rel="stylesheet" type="text/css" href="${pageContext.request.contextPath}/oscarMDS/encounterStyles.css"/>
    <link rel="stylesheet" type="text/css" href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <link rel="stylesheet" type="text/css" media="all" href="${pageContext.request.contextPath}/share/calendar/calendar.css" title="win2k-cold-1"/>
    <link rel="stylesheet" type="text/css" href="${pageContext.request.contextPath}/share/css/OscarStandardLayout.css"/>
    <link rel="stylesheet" type="text/css" href="${pageContext.request.contextPath}/share/css/global.css"/>

    <script type="text/javascript">
        var ctx = "<carlos:encode value='${pageContext.request.contextPath}' context='javaScriptBlock'/>";
        var contextpath = ctx;
    </script>
    <script type="text/javascript" src="${pageContext.request.contextPath}/share/calendar/calendar.js"></script>
    <script type="text/javascript" src="${pageContext.request.contextPath}/share/calendar/lang/${carlos:forUriComponent(calendarLangFile)}"></script>
    <script type="text/javascript" src="${pageContext.request.contextPath}/share/calendar/calendar-setup.js"></script>
    <script type="text/javascript" src="${pageContext.request.contextPath}/library/jquery/jquery-3.7.1.min.js"></script>
    <script type="text/javascript" src="${pageContext.request.contextPath}/library/jquery/jquery-compat.js"></script>
    <script type="text/javascript" src="${pageContext.request.contextPath}/library/jquery/jquery-ui-1.14.2.min.js"></script>
    <script type="text/javascript" src="${pageContext.request.contextPath}/library/dompurify/purify.min.js"></script>
    <script type="text/javascript" src="${pageContext.request.contextPath}/share/javascript/carlos-ajax.js"></script>
    <script type="text/javascript" src="${pageContext.request.contextPath}/js/jquery.tablesorter.min.js"></script>
    <script type="text/javascript" src="${pageContext.request.contextPath}/js/jquery.tablesorter.widgets.js"></script>
    <script type="text/javascript" src="${pageContext.request.contextPath}/js/demographicProviderAutocomplete.js"></script>
    <script type="text/javascript" src="${pageContext.request.contextPath}/js/carlosAutocomplete.js"></script>
    <script type="text/javascript" src="${pageContext.request.contextPath}/js/global.js"></script>
    <script type="text/javascript" src="${pageContext.request.contextPath}/share/javascript/Oscar.js"></script>
    <script type="text/javascript" src="${pageContext.request.contextPath}/documentManager/showDocument.js"></script>
    <script type="text/javascript" src="${pageContext.request.contextPath}/hospitalReportManager/hrmActions.js"></script>
    <script type="text/javascript" src="${pageContext.request.contextPath}/js/documentDescriptionTypeahead.js"></script>
    <script type="text/javascript" src="${pageContext.request.contextPath}/js/documentImageLoader.js"></script>
    <%@ include file="/WEB-INF/jsp/documentManager/documentMutationScripts.jspf" %>
    <script type="text/javascript" src="${pageContext.request.contextPath}/share/javascript/oscarMDSIndex.js"></script>

    <script type="text/javascript">
        var CATEGORY_HRM = 8;
        var CATEGORY_TYPE_HRM = 'HRM';

        var page = 1;
        var pageSize = 20;
        var selected_category = ${inboxIndexViewModel.selectedCategory};
        var selected_category_patient = "<carlos:encode value='${inboxIndexViewModel.selectedCategoryPatient}' context='javaScriptBlock'/>";
        var selected_category_type = "<carlos:encode value='${inboxIndexViewModel.selectedCategoryType}' context='javaScriptBlock'/>";
        var searchProviderNo = "<carlos:encode value='${inboxIndexViewModel.searchProviderNo}' context='javaScriptBlock'/>";
        var firstName = "<carlos:encode value='${inboxIndexViewModel.patientFirstName}' context='javaScriptBlock'/>";
        var lastName = "<carlos:encode value='${inboxIndexViewModel.patientLastName}' context='javaScriptBlock'/>";
        var hin = "<carlos:encode value='${inboxIndexViewModel.patientHealthNumber}' context='javaScriptBlock'/>";
        var providerNo = "<carlos:encode value='${inboxIndexViewModel.providerNo}' context='javaScriptBlock'/>";
        var searchStatus = "<carlos:encode value='${inboxIndexViewModel.ackStatus}' context='javaScriptBlock'/>";
        var abnormalStatus = "<carlos:encode value='${inboxIndexViewModel.abnormalStatusCode}' context='javaScriptBlock'/>";
        var url = ctx + "/documentManager/inboxManage?";
        var startDate = "<carlos:encode value='${inboxIndexViewModel.startDate}' context='javaScriptBlock'/>";
        var endDate = "<carlos:encode value='${inboxIndexViewModel.endDate}' context='javaScriptBlock'/>";
        var abortController = null;
        var canLoad = true;
        var isListView = ${inboxIndexViewModel.isListViewParam == null ? 'null' : (inboxIndexViewModel.isListViewParam ? 'true' : 'false')};
        var loadingDocs = false;
        var currentBold = false;
        var oldestDate = null;

        function inboxParam(name, value) {
            return "&" + name + "=" + encodeURIComponent(value == null ? "" : value);
        }

        function getQuery() {
            var query = "method=prepareForContentPage"
                + inboxParam("page", page)
                + inboxParam("pageSize", pageSize)
                + inboxParam("providerNo", providerNo)
                + inboxParam("searchProviderNo", searchProviderNo)
                + inboxParam("status", searchStatus)
                + inboxParam("fname", firstName)
                + inboxParam("lname", lastName)
                + inboxParam("hnum", hin)
                + inboxParam("startDate", startDate)
                + inboxParam("endDate", endDate)
                + inboxParam("isListView", isListView ? "true" : "false");

            switch (selected_category) {
                case CATEGORY_ALL:
                    query += "&view=all";
                    break;
                case CATEGORY_DOCUMENTS:
                    query += "&view=documents";
                    if (abnormalStatus) {
                        query += inboxParam("abnormalStatus", abnormalStatus);
                    }
                    break;
                case CATEGORY_HL7:
                    query += "&view=labs";
                    if (abnormalStatus) {
                        query += inboxParam("abnormalStatus", abnormalStatus);
                    }
                    break;
                case CATEGORY_NORMAL:
                    query += "&view=normal";
                    break;
                case CATEGORY_ABNORMAL:
                    query += "&view=abnormal";
                    break;
                case CATEGORY_PATIENT:
                    query += "&view=all" + inboxParam("demographicNo", selected_category_patient);
                    break;
                case CATEGORY_PATIENT_SUB:
                    if (selected_category_type === CATEGORY_TYPE_DOC) {
                        query += "&view=documents";
                    } else if (selected_category_type === CATEGORY_TYPE_HL7) {
                        query += "&view=labs";
                    } else if (selected_category_type === CATEGORY_TYPE_HRM) {
                        query += "&view=hrm";
                    } else {
                        query += "&view=all";
                    }
                    query += inboxParam("demographicNo", selected_category_patient);
                    break;
                case CATEGORY_HRM:
                    query += "&view=hrm";
                    if (abnormalStatus) {
                        query += inboxParam("abnormalStatus", abnormalStatus);
                    }
                    break;
                default:
                    query += "&view=all";
                    break;
            }

            if (oldestLab) {
                query += inboxParam("newestDate", oldestLab);
            }
            return query;
        }

        function initInboxTableSorter() {
            if (typeof jQuery !== "undefined" && jQuery.tablesorter) {
                jQuery.tablesorter.addParser({
                    id: 'dateOfTest',
                    is: function () {
                        return false;
                    },
                    format: function (s) {
                        var str = String(s || "");
                        if (str.indexOf("/") !== -1) {
                            return str.substr(str.indexOf("/") + 2, 10);
                        }
                        if (str.indexOf(" ") !== -1) {
                            return str.substr(0, 10);
                        }
                        return str;
                    },
                    type: 'text'
                });
                var summaryTable = jQuery("#summaryView");
                if (summaryTable.length) {
                    summaryTable.tablesorter({
                        sortList: [[5, 1]],
                        headers: {
                            0: { sorter: false },
                            5: { sorter: 'dateOfTest' }
                        }
                    });
                }
            }
        }

        function executeSameOriginScripts(parsedDoc) {
            var scripts = Array.from(parsedDoc.querySelectorAll("script"));
            scripts.forEach(function (script) {
                var newScript = document.createElement("script");
                var src = script.getAttribute("src");
                if (src) {
                    if ((src.startsWith("/") && !src.startsWith("//")) || src.startsWith(location.origin + "/")) {
                        newScript.src = src;
                    } else {
                        return;
                    }
                } else if (script.textContent) {
                    newScript.textContent = script.textContent;
                } else {
                    return;
                }
                document.head.appendChild(newScript).parentNode.removeChild(newScript);
            });
        }

        window.changePage = function (p) {
            if (p === "Next") {
                page++;
            } else if (p === "Previous") {
                if (page > 1) {
                    page--;
                }
            } else {
                page = parseInt(p, 10) || 1;
            }
            if (abortController) {
                abortController.abort();
                abortController = null;
            }
            updateListView();
        };

        function updateListView() {
            if (loadingDocs && abortController) {
                abortController.abort();
            }
            if (page === 1) {
                var docViewsEl = document.getElementById("docViews");
                if (docViewsEl) {
                    docViewsEl.textContent = "";
                }
                canLoad = true;
                oldestLab = null;
                oldestDate = null;
            }
            if (!canLoad) {
                return;
            }

            loadingDocs = true;
            jQuery("#readerSwitcher").prop("disabled", true);
            jQuery("#listSwitcher").prop("disabled", true);
            jQuery("#loader").show();

            abortController = new AbortController();
            var signal = abortController.signal;
            var currentPage = page;

            fetch(url + getQuery(), {
                method: "GET",
                credentials: "same-origin",
                headers: { "X-Requested-With": "XMLHttpRequest" },
                signal: signal
            })
                .then(function (resp) {
                    if (!resp.ok) {
                        throw new Error("Inbox content request failed: HTTP " + resp.status);
                    }
                    return resp.text();
                })
                .then(function (responseText) {
                    var parsed = new DOMParser().parseFromString(responseText, "text/html");
                    var oldestInput = parsed.querySelector("input[name='oldestLab']");
                    if (oldestInput && oldestInput.value) {
                        oldestLab = oldestInput.value;
                        oldestDate = oldestInput.value;
                    }

                    var hasNoMore = parsed.querySelector("input[name='NoMoreItems']") !== null;
                    if (isListView && currentPage > 1) {
                        var summaryBody = document.getElementById("summaryBody");
                        if (summaryBody) {
                            summaryBody.insertAdjacentHTML("beforeend", responseText);
                        }
                    } else {
                        var container = document.getElementById("docViews");
                        if (container) {
                            container.insertAdjacentHTML("beforeend", responseText);
                        }
                        if (isListView) {
                            initInboxTableSorter();
                        } else {
                            executeSameOriginScripts(parsed);
                        }
                    }

                    if (hasNoMore) {
                        canLoad = false;
                        if (isListView) {
                            jQuery("#summaryView").trigger("updateRows");
                        }
                    } else {
                        setTimeout(fakeScroll, 500);
                    }
                })
                .catch(function (err) {
                    if (err && err.name !== "AbortError") {
                        console.error("Inbox page load failed:", err);
                    }
                })
                .finally(function () {
                    loadingDocs = false;
                    jQuery("#loader").hide();
                    jQuery("#readerSwitcher").prop("disabled", false);
                    jQuery("#listSwitcher").prop("disabled", false);
                });
        }

        function handleScroll(e) {
            if (!canLoad || loadingDocs) {
                return;
            }
            var target = e && e.target ? e.target : document.documentElement;
            if (target === document) {
                target = document.documentElement;
            }
            var scrollTop = target.scrollTop || window.pageYOffset || 0;
            var clientHeight = target.clientHeight || window.innerHeight || 0;
            var scrollHeight = target.scrollHeight || document.documentElement.scrollHeight || 0;
            if (scrollTop + clientHeight >= scrollHeight - 100) {
                window.changePage("Next");
            }
        }

        function fakeScroll() {
            if (!canLoad || loadingDocs) {
                return;
            }
            var docViews = document.getElementById("docViews");
            if (!docViews) {
                return;
            }
            if (docViews.scrollHeight <= (window.innerHeight || 800)) {
                window.changePage("Next");
            }
        }

        function showAllInbox() {
            page = 1;
            pageSize = 1000;
            canLoad = true;
            updateListView();
        }

        function changeView(category, patientId, categoryType) {
            selected_category = category;
            selected_category_patient = patientId == null ? "" : String(patientId);
            selected_category_type = categoryType == null ? "" : String(categoryType);
            page = 1;
            canLoad = true;
            updateListView();
        }

        function switchView() {
            isListView = !isListView;
            pageSize = isListView ? 20 : 5;
            jQuery("input[name='isListView']").val(isListView ? "true" : "false");
            if (isListView) {
                jQuery("#listSwitcher").hide();
                jQuery("#readerSwitcher").show();
            } else {
                jQuery("#readerSwitcher").hide();
                jQuery("#listSwitcher").show();
            }
            page = 1;
            canLoad = true;
            updateListView();
        }

        function updateCategoryList() {
            var searchQuery = window.location.search ? window.location.search.substr(1) : "method=prepareForIndexPage";
            jQuery.ajax({
                type: "GET",
                url: ctx + "/documentManager/inboxManage",
                data: searchQuery + "&ajax=true",
                success: function (data) {
                    var parsed = new DOMParser().parseFromString(data, "text/html");
                    var incomingHashEl = parsed.getElementById("categoryHash");
                    var incomingHash = incomingHashEl ? incomingHashEl.value : "";
                    var currentHashEl = document.getElementById("categoryHash");
                    if (!currentHashEl || incomingHash !== currentHashEl.value) {
                        var incomingList = parsed.getElementById("categoryList");
                        if (incomingList) {
                            jQuery("#categoryList").replaceWith(document.importNode(incomingList, true));
                        }
                        re_bold(currentBold);
                    }
                }
            });
        }

        function refreshCategoryList() {
            jQuery("#categoryHash").val("-1");
            updateCategoryList();
        }

        window.removeReport = function (reportId) {
            var el = document.getElementById("labdoc_" + reportId);
            if (el) {
                el.remove();
            }
            refreshCategoryList();
            fakeScroll();
        };

        function renderCalendar(id, inputFieldId) {
            if (typeof Calendar !== "undefined" && Calendar.setup) {
                Calendar.setup({
                    inputField: inputFieldId,
                    ifFormat: "%Y-%m-%d",
                    showsTime: false,
                    button: id,
                    singleClick: true,
                    step: 1
                });
            }
        }

        function split(id) {
            var loc = contextpath + "/oscarMDS/ViewSplit?document=" + encodeURIComponent(id);
            popupStart(1400, 1400, loc, "Splitter");
        }

        jQuery(document).ready(function () {
            if (isListView === null) {
                isListView = !selected_category_patient || selected_category_patient.length === 0;
            }
            pageSize = isListView ? 20 : 5;
            jQuery("input[name='isListView']").val(isListView ? "true" : "false");
            if (isListView) {
                jQuery("#listSwitcher").hide();
                jQuery("#readerSwitcher").show();
            } else {
                jQuery("#readerSwitcher").hide();
                jQuery("#listSwitcher").show();
            }
            currentBold = "totalAll";
            re_bold(currentBold);
            window.addEventListener("scroll", handleScroll, { passive: true });
            window.changePage(1);
            refreshCategoryList();
        });
    </script>
</head>
<body>
<c:if test="${inboxIndexViewModel.inboxDocumentsIncomplete}">
    <div data-inbox-incomplete="true" role="alert" class="alert alert-warning">
        <fmt:message key="inbox.documentsIncomplete"/>
    </div>
</c:if>

<div id="inbox_wrapper">
    <form name="reassignForm" method="post" action="${pageContext.request.contextPath}/oscarMDS/ReportReassign" id="lab_form">
        <input type="hidden" name="providerNo" value="<carlos:encode value='${inboxIndexViewModel.providerNo}' context='htmlAttribute'/>"/>
        <input type="hidden" name="searchProviderNo" value="<carlos:encode value='${inboxIndexViewModel.searchProviderNo}' context='htmlAttribute'/>"/>
        <c:if test="${inboxIndexViewModel.lnameParam != null}">
            <input type="hidden" name="lname" value="<carlos:encode value='${inboxIndexViewModel.lnameParam}' context='htmlAttribute'/>"/>
        </c:if>
        <c:if test="${inboxIndexViewModel.fnameParam != null}">
            <input type="hidden" name="fname" value="<carlos:encode value='${inboxIndexViewModel.fnameParam}' context='htmlAttribute'/>"/>
        </c:if>
        <c:if test="${inboxIndexViewModel.hnumParam != null}">
            <input type="hidden" name="hnum" value="<carlos:encode value='${inboxIndexViewModel.hnumParam}' context='htmlAttribute'/>"/>
        </c:if>
        <input type="hidden" name="status" value="<carlos:encode value='${inboxIndexViewModel.ackStatus}' context='htmlAttribute'/>"/>
        <input type="hidden" name="selectedProviders" value=""/>
        <input type="hidden" name="favorites" value=""/>
        <c:set var="isListViewHiddenVal" value="${inboxIndexViewModel.isListViewParam == null ? '' : inboxIndexViewModel.isListViewParam}"/>
        <input type="hidden" name="isListView" value="<carlos:encode value='${isListViewHiddenVal}' context='htmlAttribute'/>"/>

        <table width="100%" border="0" cellspacing="0" cellpadding="2">
            <tr>
                <td class="MainTableTopRowRightColumn">
                    <input type="button" id="listSwitcher" class="smallButton" style="display:none;"
                           value="<fmt:message key='inboxmanager.document.listView'/>" onclick="switchView();"/>
                    <input type="button" id="readerSwitcher" class="smallButton"
                           value="<fmt:message key='inboxmanager.document.readerView'/>" onclick="switchView();"/>
                    <c:if test="${inboxIndexViewModel.demographicNo == null}">
                        <input type="button" class="smallButton" value="<fmt:message key='oscarMDS.index.btnSearch'/>"
                               onclick="window.location='${pageContext.request.contextPath}/oscarMDS/ViewSearch?providerNo=${carlos:forUriComponent(inboxIndexViewModel.providerNo)}';"/>
                    </c:if>
                    <input type="button" class="smallButton" value="<fmt:message key='oscarMDS.index.btnLoadAll'/>"
                           onclick="showAllInbox();"/>
                    <input type="button" class="smallButton" value="<fmt:message key='oscarMDS.index.btnClose'/>"
                           onclick="wrapUp();"/>

                    &nbsp;|&nbsp;
                    <a href="${pageContext.request.contextPath}/oscarMDS/ForwardingRules?providerNo=${carlos:forUriComponent(inboxIndexViewModel.providerNo)}"
                       onclick="popupStart(600, 800, this.href, 'ForwardingRules'); return false;">Forwarding Rules</a>
                    &nbsp;|&nbsp;
                    <a href="${pageContext.request.contextPath}/lab/CA/ALL/ViewInsideLabUpload"
                       onclick="popupStart(600, 800, this.href, 'InsideLabUpload'); return false;">HL7 Lab Upload</a>
                    &nbsp;|&nbsp;
                    <c:choose>
                        <c:when test="${inboxIndexViewModel.legacyDocumentUploadEnabled}">
                            <a href="${pageContext.request.contextPath}/documentManager/ViewHtml5AddDocuments"
                               onclick="popupStart(600, 900, this.href, 'DocUpload'); return false;"><fmt:message key="inboxmanager.document.uploadDoc"/></a>
                        </c:when>
                        <c:otherwise>
                            <a href="${pageContext.request.contextPath}/documentManager/ViewDocumentUploader"
                               onclick="popupStart(600, 900, this.href, 'DocUpload'); return false;"><fmt:message key="inboxmanager.document.uploadDoc"/></a>
                        </c:otherwise>
                    </c:choose>
                    &nbsp;|&nbsp;
                    <a href="${pageContext.request.contextPath}/documentManager/inboxManage?method=getDocumentsInQueues"
                       onclick="popupStart(800, 1000, this.href, 'PendingDocs'); return false;"><fmt:message key="inboxmanager.document.pendingDocs"/></a>
                    &nbsp;|&nbsp;
                    <a href="${pageContext.request.contextPath}/documentManager/ViewIncomingDocs"
                       onclick="popupStart(800, 1000, this.href, 'IncomingDocs'); return false;"><fmt:message key="inboxmanager.document.incomingDocs"/></a>
                    <c:if test="${not inboxIndexViewModel.britishColumbiaBillingRegion}">
                        &nbsp;|&nbsp;
                        <a href="${pageContext.request.contextPath}/oscarMDS/ViewCreateLab"
                           onclick="popupStart(650, 900, this.href, 'CreateLab'); return false;">Create Lab</a>
                    </c:if>
                </td>
            </tr>
        </table>

        <table id="readerViewTable" width="100%" border="0" cellspacing="0" cellpadding="0">
            <tr>
                <td id="categoryList" valign="top" width="220">
                    <c:set var="categoryHashValue" value="${categoryData != null ? categoryData.categoryHash : '-1'}"/>
                    <input type="hidden" id="categoryHash" value="<carlos:encode value='${categoryHashValue}' context='htmlAttribute'/>"/>
                    <div class="documentSummaryList">
                        <details id="masterDocumentSummary" open="open">
                            <summary>
                                <a id="totalAll" href="javascript:void(0);"
                                   onclick="un_bold(this); changeView(CATEGORY_ALL, '', ''); return false;">
                                    All (<span id="totalNumDocs"><carlos:encode value="${categoryData != null ? categoryData.totalNumDocs : 0}" context="html"/></span>)
                                </a>
                            </summary>
                            <ul>
                                <li>
                                    <a id="totalDocs" href="javascript:void(0);"
                                       onclick="un_bold(this); changeView(CATEGORY_DOCUMENTS, '', CATEGORY_TYPE_DOC); return false;">
                                        <fmt:message key="inboxmanager.documents"/> (<span id="totalDocsNum"><carlos:encode value="${categoryData != null ? categoryData.totalDocs : 0}" context="html"/></span>)
                                    </a>
                                </li>
                                <li>
                                    <a id="totalHL7s" href="javascript:void(0);"
                                       onclick="un_bold(this); changeView(CATEGORY_HL7, '', CATEGORY_TYPE_HL7); return false;">
                                        HL7 (<span id="totalHL7Num"><carlos:encode value="${categoryData != null ? categoryData.totalLabs : 0}" context="html"/></span>)
                                    </a>
                                </li>
                                <li>
                                    <a id="totalNormals" href="javascript:void(0);"
                                       onclick="un_bold(this); changeView(CATEGORY_NORMAL, '', ''); return false;">
                                        <fmt:message key="dms.incomingDocs.normal"/> (<carlos:encode value="${categoryData != null ? categoryData.normalCount : 0}" context="html"/>)
                                    </a>
                                </li>
                                <li>
                                    <a id="totalAbnormals" href="javascript:void(0);"
                                       onclick="un_bold(this); changeView(CATEGORY_ABNORMAL, '', ''); return false;">
                                        <fmt:message key="oscarMDS.index.msgAbnormal"/> (<carlos:encode value="${categoryData != null ? categoryData.abnormalCount : 0}" context="html"/>)
                                    </a>
                                </li>
                            </ul>
                        </details>

                        <details class="unmatchedList" open="open">
                            <summary>
                                <a id="patient0all" href="javascript:void(0);"
                                   onclick="un_bold(this); changeView(CATEGORY_PATIENT, '0', ''); return false;">
                                    Unmatched (<span id="patientNumDocs0"><carlos:encode value="${categoryData != null ? (categoryData.unmatchedDocs + categoryData.unmatchedLabs + categoryData.unmatchedHRMCount) : 0}" context="html"/></span>)
                                </a>
                            </summary>
                            <ul id="labdoc0showSublist">
                                <li>
                                    <a id="patient0docs" href="javascript:void(0);"
                                       onclick="un_bold(this); changeView(CATEGORY_PATIENT_SUB, '0', CATEGORY_TYPE_DOC); return false;">
                                        <fmt:message key="inboxmanager.documents"/> (<span id="pDocNum_0"><carlos:encode value="${categoryData != null ? (categoryData.unmatchedDocs + categoryData.unmatchedHRMCount) : 0}" context="html"/></span>)
                                    </a>
                                </li>
                                <li>
                                    <a id="patient0hl7s" href="javascript:void(0);"
                                       onclick="un_bold(this); changeView(CATEGORY_PATIENT_SUB, '0', CATEGORY_TYPE_HL7); return false;">
                                        HL7 (<span id="pLabNum_0"><carlos:encode value="${categoryData != null ? categoryData.unmatchedLabs : 0}" context="html"/></span>)
                                    </a>
                                </li>
                            </ul>
                        </details>

                        <div id="patientsdoclabs">
                            <details id="patientsdoclabsDetails" open="open">
                                <summary id="patientsdoclabsSummary">Patients</summary>
                                <details id="patientsdoclabsDetailList" open="open">
                                    <summary style="display:none;">Patient List</summary>
                                    <c:if test="${categoryData != null}">
                                        <c:forEach var="patient" items="${categoryData.patientList}">
                                            <details>
                                                <summary>
                                                    <a id="patient${patient.id}all" href="javascript:void(0);"
                                                       onclick="un_bold(this); changeView(CATEGORY_PATIENT, '${patient.id}', ''); return false;">
                                                        <carlos:encode value="${patient.lastName}" context="html"/>, <carlos:encode value="${patient.firstName}" context="html"/>
                                                        (<span id="patientNumDocs${patient.id}"><carlos:encode value="${patient.docCount + patient.labCount}" context="html"/></span>)
                                                    </a>
                                                </summary>
                                                <ul id="labdoc${patient.id}showSublist">
                                                    <li>
                                                        <a id="patient${patient.id}docs" href="javascript:void(0);"
                                                           onclick="un_bold(this); changeView(CATEGORY_PATIENT_SUB, '${patient.id}', CATEGORY_TYPE_DOC); return false;">
                                                            <fmt:message key="inboxmanager.documents"/> (<span id="pDocNum_${patient.id}"><carlos:encode value="${patient.docCount}" context="html"/></span>)
                                                        </a>
                                                    </li>
                                                    <li>
                                                        <a id="patient${patient.id}hl7s" href="javascript:void(0);"
                                                           onclick="un_bold(this); changeView(CATEGORY_PATIENT_SUB, '${patient.id}', CATEGORY_TYPE_HL7); return false;">
                                                            HL7 (<span id="pLabNum_${patient.id}"><carlos:encode value="${patient.labCount}" context="html"/></span>)
                                                        </a>
                                                    </li>
                                                </ul>
                                            </details>
                                        </c:forEach>
                                    </c:if>
                                </details>
                            </details>
                        </div>
                    </div>
                </td>
                <td valign="top">
                    <div id="docViews"></div>
                </td>
            </tr>
        </table>
    </form>
</div>
<div id="dialog"></div>
</body>
</html>

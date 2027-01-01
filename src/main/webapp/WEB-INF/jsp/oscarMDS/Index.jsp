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

--%>
<%--
    Classic Inbox shell rendered by DocumentInboxController#showIndex.
    Requires `inboxIndexViewModel` (InboxIndexViewModel) in request scope.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="vm" value="${inboxIndexViewModel}"/>
<c:set var="ctxPath" value="${pageContext.request.contextPath}"/>
<c:set var="isBcInbox" value="${vm != null && vm.britishColumbiaBillingRegion()}"/>
<c:set var="initialListView" value="${vm == null || vm.isListViewParam() == null || vm.isListViewParam()}"/>
<c:set var="calLang" value="${pageContext.request.locale.language}"/>
<c:choose>
    <c:when test="${calLang eq 'fr' || calLang eq 'es' || calLang eq 'pl' || calLang eq 'pt'}">
        <c:set var="calScript" value="calendar-${calLang}.js"/>
    </c:when>
    <c:otherwise>
        <c:set var="calScript" value="calendar-en.js"/>
    </c:otherwise>
</c:choose>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <title><fmt:message key="oscarMDS.index.title"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
    <carlos:stylesheet href="/share/calendar/calendar.css"/>
    <carlos:stylesheet href="/share/css/oscarMDSIndex.css"/>
    <carlos:stylesheet href="/css/carlosPage.css"/>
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
    <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
    <carlos:script src="/share/calendar/lang/${calScript}" defer="defer"/>
    <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
    <carlos:script src="/library/dompurify/purify.min.js" defer="defer"/>
    <carlos:script src="/share/javascript/csrfTokenFetch.js" defer="defer"/>
    <carlos:script src="/js/jquery.tablesorter.min.js" defer="defer"/>
    <carlos:script src="/js/jquery.tablesorter.widgets.js" defer="defer"/>
    <carlos:script src="/js/demographicProviderAutocomplete.js" defer="defer"/>
    <carlos:script src="/js/carlosAutocomplete.js" defer="defer"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
    <carlos:script src="/documentManager/showDocument.js" defer="defer"/>
    <carlos:script src="/hospitalReportManager/hrmActions.js" defer="defer"/>
    <carlos:script src="/js/documentDescriptionTypeahead.js" defer="defer"/>
    <carlos:script src="/js/documentImageLoader.js" defer="defer"/>
    <%@ include file="/WEB-INF/jsp/documentManager/documentMutationScripts.jspf" %>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/documentManager/showDocumentViewer.js" defer="defer"/>
    <carlos:script src="/js/lab/labDisplayAjax.js" defer="defer"/>
    <carlos:script src="/js/mds/inboxContext.js" defer="defer"/>
    <carlos:script src="/share/javascript/oscarMDSIndex.js" defer="defer"/>
    <carlos:script src="/js/mds/inboxPage.js" defer="defer"/>
    <carlos:script src="/js/mds/inboxIndex.js" defer="defer"/>
</head>
<body>
<div id="carlos-inbox-shell"
     data-start="mds.index"
     data-carlos-context-path="${ctxPath}"
     data-selected-category="${carlos:forHtmlAttribute(vm != null ? vm.selectedCategory() : 1)}"
     data-initial-list-view="${initialListView ? 'true' : 'false'}"
     data-active-patient-id="${carlos:forHtmlAttribute(vm != null ? vm.activePatientId() : '')}"
     data-active-category-kind="${carlos:forHtmlAttribute(vm != null ? vm.activeCategoryKind() : 'all')}"
     data-provider-no="${carlos:forHtmlAttribute(vm != null ? vm.providerNo() : '')}"
     data-search-provider-no="${carlos:forHtmlAttribute(vm != null ? vm.searchProviderNo() : '')}"
     data-status="${carlos:forHtmlAttribute(vm != null ? vm.ackStatus() : '')}"
     data-abnormal-status="${carlos:forHtmlAttribute(vm != null ? vm.abnormalStatus() : 'all')}"
     data-start-date="${carlos:forHtmlAttribute(vm != null ? vm.startDate() : '')}"
     data-end-date="${carlos:forHtmlAttribute(vm != null ? vm.endDate() : '')}"
     data-fname="${carlos:forHtmlAttribute(vm != null ? vm.patientFirstName() : '')}"
     data-lname="${carlos:forHtmlAttribute(vm != null ? vm.patientLastName() : '')}"
     data-hnum="${carlos:forHtmlAttribute(vm != null ? vm.patientHealthNumber() : '')}">
    <c:if test="${(vm != null && vm.inboxDocumentsIncomplete()) || requestScope.inboxDocumentsIncomplete == true}">
        <div data-inbox-incomplete="true" role="alert" class="alert alert-warning mb-1">
            <fmt:message key="inbox.documentsIncomplete"/>
        </div>
    </c:if>

    <div id="carlos-inbox-toolbar">
        <strong><fmt:message key="oscarMDS.index.title"/></strong>
        <input type="button" class="btn btn-light btn-sm"
               value="<fmt:message key='oscarMDS.index.btnSearch'/>"
               data-on-click="mds.index.popup"
               data-height="460" data-width="640"
               data-url="${ctxPath}/oscarMDS/ViewSearch?providerNo=${carlos:forUriComponent(vm != null ? vm.providerNo() : '')}"
               data-window="labsearch"/>
        <c:if test="${ontarioBillingRegion == true && olisSearchEnabled == true}">
            <input type="button" class="btn btn-light btn-sm"
                   value="OLIS Search"
                   data-on-click="mds.index.popup"
                   data-height="700" data-width="960"
                   data-url="${ctxPath}/olis/ViewSearch"
                   data-window="olissearch"/>
        </c:if>
        <input type="button" class="btn btn-light btn-sm"
               value="<fmt:message key='inboxmanager.document.incomingDocs'/>"
               data-on-click="mds.index.popup"
               data-height="800" data-width="1200"
               data-url="${ctxPath}/documentManager/ViewIncomingDocs"
               data-window="incomingDocs"/>
        <input type="button" class="btn btn-light btn-sm"
               value="<fmt:message key='inboxmanager.document.pendingDocs'/>"
               data-on-click="mds.index.popup"
               data-height="800" data-width="1000"
               data-url="${ctxPath}/documentManager/InboxManageDocumentsInQueues"
               data-window="pendingDocs"/>
        <c:choose>
            <c:when test="${vm != null && vm.legacyDocumentUploadEnabled()}">
                <input type="button" class="btn btn-light btn-sm"
                       value="<fmt:message key='inboxmanager.document.uploadDoc'/>"
                       data-on-click="mds.index.popup"
                       data-height="600" data-width="500"
                       data-url="${ctxPath}/documentManager/ViewHtml5AddDocuments"
                       data-window="docUpload"/>
            </c:when>
            <c:otherwise>
                <input type="button" class="btn btn-light btn-sm"
                       value="<fmt:message key='inboxmanager.document.uploadDoc'/>"
                       data-on-click="mds.index.popup"
                       data-height="800" data-width="1000"
                       data-url="${ctxPath}/documentManager/ViewDocumentUploader"
                       data-window="docUpload"/>
            </c:otherwise>
        </c:choose>
        <input type="button" class="btn btn-light btn-sm"
               value="<fmt:message key='admin.admin.hl7LabUpload'/>"
               data-on-click="mds.index.popup"
               data-height="800" data-width="1000"
               data-url="${ctxPath}/lab/CA/ALL/ViewInsideLabUpload"
               data-window="hl7Upload"/>
        <c:if test="${not isBcInbox}">
            <input type="button" class="btn btn-light btn-sm"
                   value="<fmt:message key='global.createLab'/>"
                   data-on-click="mds.index.popup"
                   data-height="800" data-width="1000"
                   data-url="${ctxPath}/oscarMDS/ViewCreateLab"
                   data-window="createLab"/>
        </c:if>
        <input type="button" class="btn btn-light btn-sm"
               value="<fmt:message key='inboxhub.topbar.forwardingRules'/>"
               data-on-click="mds.index.popup"
               data-height="800" data-width="1000"
               data-url="${ctxPath}/oscarMDS/ForwardingRules?providerNo=${carlos:forUriComponent(vm != null ? vm.providerNo() : '')}"
               data-window="forwardingRules"/>
        <input type="button" id="carlos-inbox-list-toggle" class="btn btn-light btn-sm"
               value="<fmt:message key='inboxhub.form.listMode'/>"
               <c:if test="${initialListView}">hidden</c:if>/>
        <input type="button" id="carlos-inbox-reader-toggle" class="btn btn-light btn-sm"
               value="<fmt:message key='inboxhub.form.previewMode'/>"
               <c:if test="${!initialListView}">hidden</c:if>/>
        <input type="button" id="carlos-inbox-load-all" class="btn btn-light btn-sm"
               value="<fmt:message key='oscarMDS.index.btnLoadAll'/>"/>
        <input type="button" class="btn btn-outline-light btn-sm ms-auto"
               value="<fmt:message key='global.btnClose'/>"
               data-on-click="close-window"/>
    </div>

    <input type="hidden" id="carlos-inbox-category-digest"
           value="${carlos:forHtmlAttribute(vm != null ? vm.categoryDigest() : 0)}"/>

    <form id="lab_form" name="reassignForm" method="post" action="${ctxPath}/oscarMDS/ReportReassign">
        <input type="hidden" name="providerNo" value="${carlos:forHtmlAttribute(vm != null ? vm.providerNo() : '')}"/>
        <input type="hidden" name="searchProviderNo" value="${carlos:forHtmlAttribute(vm != null ? vm.searchProviderNo() : '')}"/>
        <c:if test="${vm != null && vm.lnameParam() != null}">
            <input type="hidden" name="lname" value="${carlos:forHtmlAttribute(vm.lnameParam())}"/>
        </c:if>
        <c:if test="${vm != null && vm.fnameParam() != null}">
            <input type="hidden" name="fname" value="${carlos:forHtmlAttribute(vm.fnameParam())}"/>
        </c:if>
        <c:if test="${vm != null && vm.hnumParam() != null}">
            <input type="hidden" name="hnum" value="${carlos:forHtmlAttribute(vm.hnumParam())}"/>
        </c:if>
        <input type="hidden" name="status" value="${carlos:forHtmlAttribute(vm != null ? vm.ackStatus() : '')}"/>
        <input type="hidden" name="selectedProviders" value=""/>
        <input type="hidden" name="favorites" value=""/>
        <input type="hidden" name="isListView" value="${initialListView ? 'true' : 'false'}"/>
        <table id="readerViewTable" role="presentation">
            <tr>
                <td id="categoryList">
                    <div class="documentSummaryList p-2 border-end">
                        <ul class="list-unstyled mb-2">
                            <li>
                                <button type="button" class="link-button" id="carlos-cat-all"
                                        data-on-click="mds.index.category"
                                        data-inbox-category="1" data-inbox-filter="all">
                                    <fmt:message key="inbox.inboxmanager.msgAll"/>
                                    (<span id="totalNumDocs"><carlos:encode value="${vm != null ? vm.totalNumDocs() : 0}"/></span>)
                                </button>
                            </li>
                            <li class="ms-2">
                                <button type="button" class="link-button" id="carlos-cat-docs"
                                        data-on-click="mds.index.category"
                                        data-inbox-category="2" data-inbox-filter="documents">
                                    <fmt:message key="inboxmanager.document.documents"/>
                                    (<span id="totalDocsNum"><carlos:encode value="${vm != null ? vm.totalDocs() : 0}"/></span>)
                                </button>
                            </li>
                            <li class="ms-2">
                                <button type="button" class="link-button" id="carlos-cat-hl7"
                                        data-on-click="mds.index.category"
                                        data-inbox-category="3" data-inbox-filter="labs">
                                    <fmt:message key="global.hl7"/>
                                    (<span id="totalHL7Num"><carlos:encode value="${vm != null ? vm.totalLabs() : 0}"/></span>)
                                </button>
                            </li>
                            <li class="ms-2">
                                <button type="button" class="link-button" id="carlos-cat-normal"
                                        data-on-click="mds.index.category"
                                        data-inbox-category="4" data-inbox-filter="normal">
                                    <fmt:message key="inbox.inboxmanager.msgNormal"/>
                                    (<carlos:encode value="${vm != null ? vm.normalCount() : 0}"/>)
                                </button>
                            </li>
                            <li class="ms-2">
                                <button type="button" class="link-button" id="carlos-cat-abnormal"
                                        data-on-click="mds.index.category"
                                        data-inbox-category="5" data-inbox-filter="abnormal">
                                    <fmt:message key="oscarMDS.index.msgAbnormal"/>
                                    (<carlos:encode value="${vm != null ? vm.abnormalCount() : 0}"/>)
                                </button>
                            </li>
                        </ul>

                        <hr class="my-2"/>
                        <div class="fw-bold small mb-1"><fmt:message key="inbox.inboxmanager.msgPatinets"/></div>
                        <ul class="list-unstyled small mb-0">
                            <li>
                                <button type="button" class="link-button" id="patient0all"
                                        data-on-click="mds.index.category"
                                        data-inbox-category="1" data-inbox-filter="all" data-inbox-patient="0">
                                    <fmt:message key="inbox.inboxmanager.msgUnmatched"/>
                                    (<span id="patientNumDocs0"><carlos:encode value="${vm != null ? vm.unmatchedTotal() : 0}"/></span>)
                                </button>
                                <ul class="list-unstyled ms-3">
                                    <li>
                                        <button type="button" class="link-button" id="patient0docs"
                                                data-on-click="mds.index.category"
                                                data-inbox-category="2" data-inbox-filter="documents" data-inbox-patient="0">
                                            <fmt:message key="inboxmanager.document.documents"/>
                                            (<span id="pDocNum_0"><carlos:encode value="${vm != null ? vm.unmatchedDocs() + vm.unmatchedHrms() : 0}"/></span>)
                                        </button>
                                    </li>
                                    <li>
                                        <button type="button" class="link-button" id="patient0hl7s"
                                                data-on-click="mds.index.category"
                                                data-inbox-category="3" data-inbox-filter="labs" data-inbox-patient="0">
                                            <fmt:message key="global.hl7"/>
                                            (<span id="pLabNum_0"><carlos:encode value="${vm != null ? vm.unmatchedLabs() : 0}"/></span>)
                                        </button>
                                    </li>
                                </ul>
                            </li>
                            <c:if test="${vm != null}">
                                <c:forEach var="pat" items="${vm.patients()}">
                                    <li>
                                        <button type="button" class="link-button"
                                                id="patient${carlos:forHtmlAttribute(pat.patientId())}all"
                                                data-on-click="mds.index.category"
                                                data-inbox-category="1" data-inbox-filter="all"
                                                data-inbox-patient="${carlos:forHtmlAttribute(pat.patientId())}">
                                            <carlos:encode value="${pat.displayName()}"/>
                                            (<carlos:encode value="${pat.totalCount()}"/>)
                                        </button>
                                        <ul class="list-unstyled ms-3">
                                            <li>
                                                <button type="button" class="link-button"
                                                        id="patient${carlos:forHtmlAttribute(pat.patientId())}docs"
                                                        data-on-click="mds.index.category"
                                                        data-inbox-category="2" data-inbox-filter="documents"
                                                        data-inbox-patient="${carlos:forHtmlAttribute(pat.patientId())}">
                                                    <fmt:message key="inboxmanager.document.documents"/>
                                                    (<carlos:encode value="${pat.docCount()}"/>)
                                                </button>
                                            </li>
                                            <li>
                                                <button type="button" class="link-button"
                                                        id="patient${carlos:forHtmlAttribute(pat.patientId())}hl7s"
                                                        data-on-click="mds.index.category"
                                                        data-inbox-category="3" data-inbox-filter="labs"
                                                        data-inbox-patient="${carlos:forHtmlAttribute(pat.patientId())}">
                                                    <fmt:message key="global.hl7"/>
                                                    (<carlos:encode value="${pat.labCount()}"/>)
                                                </button>
                                            </li>
                                        </ul>
                                    </li>
                                </c:forEach>
                            </c:if>
                        </ul>
                    </div>
                </td>
                <td id="docViewsCell">
                    <div id="loader" class="text-center py-2" role="status" hidden>
                        <span class="spinner-border spinner-border-sm text-secondary" aria-hidden="true"></span>
                        <fmt:message key="chartspace.chartSpace.msgLoading"/>
                    </div>
                    <div id="carlos-inbox-load-error" class="alert alert-danger m-2" role="alert" hidden>
                        <fmt:message key="oscarMDS.index.msgLoadIncomplete"/>
                        <button type="button" id="carlos-inbox-retry" class="btn btn-sm btn-outline-danger ms-2">
                            <fmt:message key="inboxhub.form.retryLoad"/>
                        </button>
                    </div>
                    <div id="docViews"></div>
                </td>
            </tr>
        </table>
    </form>

    <div id="dialog" title="<fmt:message key='oscarMDS.index.btnForward'/>" hidden></div>
</div>
</body>
</html>

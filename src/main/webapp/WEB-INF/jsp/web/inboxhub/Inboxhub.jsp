<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    Copyright (c) 2023. Magenta Health Inc. All Rights Reserved.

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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  Purpose: Render the provider Inbox Hub and its document/lab review controls.
  Features: Search, paging, previews, and live patient-match refresh.
  Parameters: scheduleNav optionally includes the schedule navigation.
  @since 2026.08
--%>


<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<%@ taglib uri="carlos" prefix="carlos" %>




<fmt:setBundle basename="oscarResources"/>
<fmt:message key="inboxhub.form.search" var="inboxSearchLabelVar"/>
<fmt:message key="inboxhub.form.listMode" var="listModeLabelVar"/>
<fmt:message key="inboxhub.form.previewMode" var="previewModeLabelVar"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
    <carlos:stylesheet href="/library/flatpickr/flatpickr.min.css" media="all"/>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css" media="screen"/>
    <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css" media="all"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/share/css/global.css"/>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <c:if test="${param.scheduleNav eq '1'}">
        <carlos:stylesheet href="/css/topnav.css"/>
    </c:if>
    <carlos:stylesheet href="/web/css/Inboxhub.css"/>

    <carlos:script src="/library/flatpickr/flatpickr.min.js"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js"/>
    <carlos:script src="/library/jquery/jquery-compat.js"/>
    <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js"/>
    <%-- The sanitized Forward dialog runs inline initialization but does not load its external scripts. --%>
    <carlos:script src="/js/demographicProviderAutocomplete.js"/>
    <carlos:script src="/js/carlosAutocomplete.js"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js" charset="utf8"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js"/>
    <carlos:script src="/library/dompurify/purify.min.js"/>
    <carlos:script src="/js/documentImageLoader.js"/>
    <carlos:script src="/js/inboxhubPatients.js"/>
    <%@ include file="/WEB-INF/jsp/documentManager/documentMutationScripts.jspf" %>
    <carlos:script src="/share/javascript/carlosCsrfForm.js"/>
    <carlos:script src="/js/carlosPage.js"/>
    <carlos:script src="/js/documentManager/showDocumentViewer.js" defer="defer"/>
    <carlos:script src="/js/lab/labDisplayAjax.js" defer="defer"/>
    <%-- LinkedFileTag HTML-attribute-encodes every dynamic attribute value itself; pass raw EL values. --%>
    <carlos:script src="/js/inboxhub/inboxhubBootstrap.js"
                   data-context-path="${pageContext.request.contextPath}"
                   data-provider-no="${currentUser}"
                   data-search-label="${inboxSearchLabelVar}"
                   data-list-mode-label="${listModeLabelVar}"
                   data-preview-mode-label="${previewModeLabelVar}"/>
    <carlos:script src="/share/javascript/oscarMDSIndex.js"/>
    <carlos:script src="/js/inboxhub/inboxhubListMode.js" defer="defer"/>
    <carlos:script src="/js/inboxhub/inboxhubViewMode.js" defer="defer"/>
    <title><fmt:message key="inboxhub.title"/></title>
</head>
<body>
<%-- The paging retry must remain visible while the search sidebar is collapsed. --%>
<div aria-live="polite" aria-atomic="true" class="position-fixed bottom-0 end-0 p-3" style="z-index: 11; display: none;">
    <div id="ajaxErrorToast" class="toast align-items-center text-white bg-danger border-0" role="alert" aria-live="assertive" aria-atomic="true" data-bs-autohide="false">
        <div class="d-flex">
            <div class="toast-body">
                <fmt:message key="inboxhub.form.ajaxError"/>
                <button id="retryInboxhubPage" type="button" class="btn btn-sm btn-outline-light ms-2"
                        data-on-click="inboxhub.retry-page"><fmt:message key="inboxhub.form.retryLoad"/></button>
            </div>
            <button type="button" class="btn-close btn-close-white me-2 m-auto" data-bs-dismiss="toast" aria-label="<fmt:message key='global.btnClose'/>"></button>
        </div>
    </div>
</div>
<jsp:include page="/WEB-INF/jsp/includes/spinner.jspf" flush="true"/>
<c:if test="${param.scheduleNav eq '1'}">
    <jsp:include page="/WEB-INF/jsp/provider/mainMenu.jsp"/>
</c:if>
<input type="hidden" id="ctx" value="<carlos:encode value='${pageContext.request.contextPath}' context="htmlAttribute"/>"/>
<div class="container-fluid overflow-hidden">
    <div class="row">
        <nav class="inbox-topbar">
            <jsp:include page="InboxhubTopbar.jsp"/>
            <button type="button" class="btn btn-secondary btn-sm" data-on-click="inboxhub.close" style="margin-left:auto;"><fmt:message key="global.btnClose"/></button>
        </nav>
    </div>
    <div class="row flex-nowrap">
        <%-- Collapsible search sidebar: collapsed by default, toggles via the narrow strip --%>
        <button type="button" id="inbox-sidebar-toggle" class="plain-button px-0" data-on-click="inboxhub.toggle-sidebar"
                title="<fmt:message key='inboxhub.form.search'/>"
                style="width:20px;cursor:pointer;background:#e9ecef;display:flex;align-items:center;justify-content:center;border-right:1px solid #ccc;flex-shrink:0;writing-mode:vertical-rl;font-size:11px;color:#666;user-select:none;">
            &#9654; <fmt:message key="inboxhub.form.search"/>
        </button>
        <div id="inbox-sidebar" class="col-auto px-0 m-1" style="display:none;">
            <div class="bg-light text-dark inbox-form" style="display: inline-block;">
                <jsp:include page="InboxhubForm.jsp"/>
            </div>
        </div>
        <div class="col px-0 m-1" style="overflow-y: auto;">
            <div class="bg-light text-dark">
                <div id="inboxhubMode"> 
                </div>
            </div>
        </div>
    </div>
</div>
</body>
</html>

<!--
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
Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA
-->
<%--
    InboxhubTopbar — secondary navigation strip rendered above the inbox hub
    list view. Each link opens a feature popup via reportWindow(...) defined
    in /share/javascript/oscarMDSIndex.js.

    Inputs:
      providerNo — provider number of the logged-in user; set below from
        sessionScope.user and passed to the Forwarding Rules popup so the
        rules editor scopes to that provider.

    Conditional rendering:
      The "Doc Upload" link toggles between two endpoints based on the
      Carlos property `legacy_document_upload_enabled`. When true, the legacy
      `ViewHtml5AddDocuments` popup is rendered; when false, the modern
      `ViewDocumentUploader` popup is rendered. Both branches render the same
      i18n label.

      Note the property is NOT "default true". Passing "true" as the second
      argument routes getBooleanProperty through isPropertyActive, which returns
      false for an unset key (and treats yes/on as true as well) -- the argument
      is not a fallback. A stock install therefore serves the modern uploader
      here. The point of reading it through a scriptlet rather than EL
      is that `<%@ page import %>` exposes CarlosProperties to scriptlets only,
      so the EL form silently evaluated false whatever the property said — this
      entry point and oscarMDS/Index.jsp could disagree on one install.

    Popup sizing:
      reportWindow's signature is (page, height, width). The popup args
      are intentionally height=800, width=1000 for the sub-pages that
      share a Bootstrap `.container` wrapper (Pending Docs, HL7 Lab
      Upload, Create Lab, Forwarding Rules, modern Doc Upload). Legacy
      Doc Upload keeps its compact 600x500 popup because it uses a fixed
      legacy layout rather than Bootstrap's container gutter. Incoming
      Docs keeps width=1200 because it uses a full-width `container-fluid`
      layout for queue triage. At
      width=1000 the container hits Bootstrap's lg breakpoint (>=992px)
      and resolves to a 960px max-width — producing the same ~20px page
      gutter on every popup. Diverging widths land on different
      breakpoints and visually drift apart.

    @since 2025-02-12
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:script src="/js/inboxhub/inboxhubTopbar.js" defer="defer"/>


<%-- Ordered by workflow: incoming → pending → uploads → create → config --%>
<%-- Incoming Docs uses container-fluid, so it intentionally keeps a wider popup. --%>

<!-- Preview button -->
<input type="checkbox" class="btn-check btn-sm" name="viewMode2" id="btnViewMode2" autocomplete="off" data-on-change="inboxhub.mode" ${query.viewMode ? 'checked' : ''}>
<label class="btn btn-secondary btn-sm" id="btnViewModeLabel" for="btnViewMode2"><c:choose><c:when test="${query.viewMode}"><fmt:message key="inboxhub.form.listMode"/></c:when><c:otherwise><fmt:message key="inboxhub.form.previewMode"/></c:otherwise></c:choose></label>

<a href="${pageContext.request.contextPath}/documentManager/ViewIncomingDocs" data-on-click="open-window" data-window="labreport" data-window-size="1200x800" class="nav-link"><fmt:message key="inboxmanager.document.incomingDocs"/></a>
<a href="${pageContext.request.contextPath}/documentManager/InboxManageDocumentsInQueues" data-on-click="open-window" data-window="labreport" data-window-size="1000x800" class="nav-link"><fmt:message key="inboxmanager.document.pendingDocs"/></a>
<c:choose>
    <c:when test="${legacyDocumentUpload}">
        <a href="${pageContext.request.contextPath}/documentManager/ViewHtml5AddDocuments" data-on-click="open-window" data-window="labreport" data-window-size="500x600" class="nav-link"><fmt:message key="inboxmanager.document.uploadDoc"/></a>
    </c:when>
    <c:otherwise>
        <a href="${pageContext.request.contextPath}/documentManager/ViewDocumentUploader" data-on-click="open-window" data-window="labreport" data-window-size="1000x800" class="nav-link"><fmt:message key="inboxmanager.document.uploadDoc"/></a>
    </c:otherwise>
</c:choose>
<a href="${pageContext.request.contextPath}/lab/CA/ALL/ViewInsideLabUpload" data-on-click="open-window" data-window="labreport" data-window-size="1000x800" class="nav-link"><fmt:message key="admin.admin.hl7LabUpload"/></a>
<a href="${pageContext.request.contextPath}/oscarMDS/ViewCreateLab" data-on-click="open-window" data-window="labreport" data-window-size="1000x800" class="nav-link"><fmt:message key="global.createLab" /></a>
<a href="${pageContext.request.contextPath}/oscarMDS/ForwardingRules?providerNo=${carlos:forUriComponent(currentUser)}" data-on-click="open-window" data-window="labreport" data-window-size="1000x800" class="nav-link"><fmt:message key="inboxhub.topbar.forwardingRules"/></a>
<c:if test="${hrmFetchOffered}">
    <a href="${pageContext.request.contextPath}/hospitalReportManager/ViewFetchReports" data-on-click="open-window" data-window="labreport" data-window-size="700x500" class="nav-link" id="hrmFetchReports"><fmt:message key="hrm.fetch.title"/></a>
</c:if>
<c:if test="${hrmOpenAlertCount gt 0}">
    <a href="${pageContext.request.contextPath}/admin/ViewHrmConfig" data-on-click="open-window" data-window="labreport" data-window-size="1000x800" class="nav-link text-danger hrm-open-alerts"><fmt:message key="hrm.admin.nav.openAlerts"><fmt:param value="${carlos:forHtmlAttribute(hrmOpenAlertCount)}"/></fmt:message></a>
</c:if>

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
    Purpose: Lists documents for a patient demographic or provider, with add/edit/delete/undelete
             and Combine PDF actions.
    Parameters: page (DocumentReportViewModel populated by DocumentBrowserController,
                AddEditDocumentController, AddEditHtmlController, or CombinePDFController).
    @since 2006
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib tagdir="/WEB-INF/tags" prefix="source" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="dms.documentReport.msgDelete" var="msgDeleteText"/>
<fmt:message key="dms.documentReport.msgNoDocSelected" var="msgNoDocSelectedText"/>
<fmt:message key="dms.documentReport.msgCsrfTokenMissing" var="msgCsrfTokenMissingText"/>
<fmt:message key="global.i18n.datatablescode" var="datatablesCode"/>
<fmt:message key="dms.documentReport.btnDelete" var="btnDeleteText"/>
<fmt:message key="dms.documentReport.btnUnDelete" var="btnUnDeleteText"/>
<fmt:message key="dms.documentReport.btnEdit" var="btnEditText"/>
<fmt:message key="dms.documentReport.msgAnnotation" var="msgAnnotationText"/>
<fmt:message key="dms.documentReport.msgTickler" var="msgTicklerText"/>
<fmt:message key="dms.documentReport.btnCombinePDF" var="btnCombinePdfText"/>
<fmt:message key="dms.documentReport.btnDoneClose" var="btnDoneCloseText"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="dms.documentReport.title"/></title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
    <c:if test="${page.showScheduleNav()}">
        <carlos:stylesheet href="/css/topnav.css"/>
    </c:if>
    <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js" defer="defer"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/documentManager/documentReport.js" defer="defer"/>
    <style>
        html {
            overscroll-behavior: none;
        }

        .titlebar {
            background-color: #bbbbbb;
            color: #000000;
            padding: 6px 10px;
            font-weight: bold;
        }

        .doc-actions {
            white-space: nowrap;
        }
    </style>
</head>
<body class="mainbody">
<c:if test="${page.showScheduleNav()}">
    <jsp:include page="/WEB-INF/jsp/provider/mainMenu.jsp"/>
</c:if>

<div class="container-fluid carlos-content-shell" style="margin-bottom: 25px"
     data-start="documentManager.documentReport"
     data-context-path="${pageContext.request.contextPath}"
     data-delete-url="${pageContext.request.contextPath}/documentManager/DocumentDelete"
     data-undelete-url="${pageContext.request.contextPath}/documentManager/DocumentUndelete"
     data-report-url="${pageContext.request.contextPath}/documentManager/ViewDocumentReport"
     data-datatables-language-url="${pageContext.request.contextPath}/library/DataTables/i18n/${carlos:forUriComponent(datatablesCode)}.json"
     data-view-status="${carlos:forHtmlAttribute(page.viewStatus())}"
     data-msg-delete="${carlos:forHtmlAttribute(msgDeleteText)}"
     data-msg-no-doc-selected="${carlos:forHtmlAttribute(msgNoDocSelectedText)}"
     data-msg-csrf-token-missing="${carlos:forHtmlAttribute(msgCsrfTokenMissingText)}"
     data-settings="${carlos:forJsonAttribute(page.settings())}">

    <div class="titlebar d-flex justify-content-between align-items-center mb-2">
        <span>
            <i class="fa-solid fa-file-lines" aria-hidden="true"></i>
            <fmt:message key="dms.documentReport.msgDocReport"/>
            <c:if test="${page.demographicModule() and not empty page.patientNameAge()}">
                &mdash; <carlos:encode value="${page.patientNameAge()}"/>
            </c:if>
        </span>
        <c:if test="${page.demographicModule()}">
            <source:cdsSourceFields demographicNo="${page.moduleId()}" category="Reports"/>
        </c:if>
    </div>

    <div id="docListAlertContainer"></div>

    <%-- DEF-085: Include addDocument.jsp only when the caller holds _edoc write rights. --%>
    <c:if test="${page.canWriteEdoc()}">
        <jsp:include page="addDocument.jsp"/>
    </c:if>

    <form name="DisplayDocs" method="post" action="${pageContext.request.contextPath}/documentManager/combinePDFs">
        <input type="hidden" name="function" value="${carlos:forHtmlAttribute(page.module())}"/>
        <input type="hidden" name="demoId" value="${carlos:forHtmlAttribute(page.moduleId())}"/>

        <c:forEach items="${page.categories()}" var="category" varStatus="catStatus">
            <div class="card mb-3">
                <div class="card-header d-flex flex-wrap justify-content-between align-items-center gap-2">
                    <span class="fw-bold"><carlos:encode value="${category.title()}"/></span>
                    <div class="d-flex flex-wrap align-items-center gap-2">
                        <c:if test="${catStatus.first}">
                            <label class="mb-0" for="viewstatus"><fmt:message key="dms.documentReport.msgViewStatus"/>:</label>
                            <select id="viewstatus" name="viewstatus" class="form-select form-select-sm w-auto"
                                    data-on-change="documentManager.documentReport.filterStatus">
                                <option value="all"<c:if test="${page.viewStatus() eq 'all'}"> selected="selected"</c:if>><fmt:message key="dms.documentReport.msgAll"/></option>
                                <option value="deleted"<c:if test="${page.viewStatus() eq 'deleted'}"> selected="selected"</c:if>><fmt:message key="dms.documentReport.msgDeleted"/></option>
                                <option value="active"<c:if test="${page.viewStatus() eq 'active'}"> selected="selected"</c:if>><fmt:message key="dms.documentReport.msgPublished"/></option>
                            </select>
                        </c:if>
                        <label class="mb-0" for="viewdoctype${catStatus.index}"><fmt:message key="dms.documentReport.msgView"/>:</label>
                        <select id="viewdoctype${catStatus.index}" name="view" class="form-select form-select-sm w-auto"
                                data-on-change="documentManager.documentReport.filterType">
                            <option value="all"<c:if test="${page.view() eq 'all'}"> selected="selected"</c:if>><fmt:message key="dms.documentReport.msgAll"/></option>
                            <c:forEach items="${page.docTypes()}" var="doctype">
                                <option value="${carlos:forHtmlAttribute(doctype)}"<c:if test="${page.view() eq doctype}"> selected="selected"</c:if>><carlos:encode value="${doctype}"/></option>
                            </c:forEach>
                        </select>
                        <c:if test="${page.documentBrowserLink()}">
                            <a class="btn btn-sm btn-outline-secondary" href="${carlos:forHtmlAttribute(category.browserHref())}">
                                <fmt:message key="dms.documentReport.msgBrowser"/>
                            </a>
                        </c:if>
                    </div>
                </div>
                <div class="card-body table-responsive">
                    <table id="tblDocs${catStatus.index}" class="table table-sm table-striped table-bordered">
                        <thead>
                        <tr>
                            <th>
                                <input type="checkbox" aria-label="Select all"
                                       data-on-change="documentManager.documentReport.selectAll"
                                       data-target-class="tightCheckbox${catStatus.index}"/>
                            </th>
                            <th><fmt:message key="dms.documentReport.msgDocDesc"/></th>
                            <th><fmt:message key="dms.documentReport.msgContent"/></th>
                            <th><fmt:message key="dms.documentReport.msgDocType"/></th>
                            <th><fmt:message key="dms.documentReport.msgCreator"/></th>
                            <th><fmt:message key="dms.documentReport.observationDate"/></th>
                            <th><fmt:message key="dms.documentReport.msgResponsible"/></th>
                            <th><fmt:message key="dms.documentReport.msgAction"/></th>
                        </tr>
                        </thead>
                        <tbody>
                        <c:forEach items="${category.docs()}" var="doc">
                            <tr>
                                <td>
                                    <c:if test="${doc.pdf()}">
                                        <input type="checkbox" class="tightCheckbox${catStatus.index}" name="docNo"
                                               value="${carlos:forHtmlAttribute(doc.docId())}"
                                               aria-label="${carlos:forHtmlAttribute(doc.description())}"/>
                                    </c:if>
                                </td>
                                <td>
                                    <button type="button" class="link-button"
                                            data-on-click="documentManager.documentReport.viewDoc"
                                            data-url="${carlos:forHtmlAttribute(doc.viewUrl())}">
                                        <carlos:encode value="${doc.description()}"/>
                                    </button>
                                </td>
                                <td><carlos:encode value="${doc.contentDate()}"/></td>
                                <td><carlos:encode value="${doc.type()}"/></td>
                                <td><carlos:encode value="${doc.creatorName()}"/></td>
                                <td><carlos:encode value="${doc.observationDate()}"/></td>
                                <td><carlos:encode value="${doc.responsibleName()}"/></td>
                                <td class="doc-actions">
                                    <c:if test="${doc.canToggleDelete()}">
                                        <c:choose>
                                            <c:when test="${doc.deleted()}">
                                                <button type="button" class="btn btn-sm btn-outline-success"
                                                        data-on-click="documentManager.documentReport.undeleteDoc"
                                                        data-doc-id="${carlos:forHtmlAttribute(doc.docId())}">
                                                    <carlos:encode value="${btnUnDeleteText}"/>
                                                </button>
                                            </c:when>
                                            <c:otherwise>
                                                <button type="button" class="btn btn-sm btn-outline-danger"
                                                        data-on-click="documentManager.documentReport.deleteDoc"
                                                        data-doc-id="${carlos:forHtmlAttribute(doc.docId())}"
                                                        data-doc-description="${carlos:forHtmlAttribute(doc.description())}">
                                                    <carlos:encode value="${btnDeleteText}"/>
                                                </button>
                                            </c:otherwise>
                                        </c:choose>
                                    </c:if>
                                    <c:if test="${not doc.deleted()}">
                                        <button type="button" class="btn btn-sm btn-outline-primary"
                                                data-on-click="documentManager.documentReport.openPopup"
                                                data-height="500" data-width="700"
                                                data-window-name="editDocument"
                                                data-url="${carlos:forHtmlAttribute(doc.editUrl())}">
                                            <carlos:encode value="${btnEditText}"/>
                                        </button>
                                    </c:if>
                                    <c:if test="${page.demographicModule() and not empty doc.ticklerUrl()}">
                                        <button type="button" class="btn btn-sm btn-outline-secondary"
                                                data-on-click="documentManager.documentReport.openPopup"
                                                data-height="450" data-width="600"
                                                data-window-name="tickler"
                                                data-url="${carlos:forHtmlAttribute(doc.ticklerUrl())}">
                                            <carlos:encode value="${msgTicklerText}"/>
                                        </button>
                                    </c:if>
                                </td>
                            </tr>
                        </c:forEach>
                        </tbody>
                    </table>
                </div>
            </div>
        </c:forEach>

        <div class="d-flex gap-2 mb-3">
            <input type="button" class="btn btn-secondary" value="${carlos:forHtmlAttribute(btnCombinePdfText)}"
                   data-on-click="documentManager.documentReport.combinePdf"
                   data-action="${pageContext.request.contextPath}/documentManager/combinePDFs?ContentDisposition=inline"/>
            <input type="button" class="btn btn-outline-secondary" value="${carlos:forHtmlAttribute(btnDoneCloseText)}"
                   data-on-click="documentManager.documentReport.closeWindow"/>
        </div>
    </form>
</div>
</body>
</html>

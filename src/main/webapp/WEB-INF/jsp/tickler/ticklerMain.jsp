<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  Purpose: Displays the filtered provider or patient tickler queue.
  Features: Renders ${page} (TicklerMainViewModel) prepared by TicklerWindowController
  and TicklerMainViewModelAssembler, delegating client behaviour to js/tickler/ticklerMain.js.
  @since 2026-10-24 (POST note-save recovery)
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="yyyy-mm-dd" var="datePlaceholder"/>
<fmt:message key="tickler.ticklerMain.btnCreateReport" var="btnSearchLabel"/>
<fmt:message key="tickler.ticklerMain.msgSaveView" var="btnSaveViewLabel"/>
<fmt:message key="tickler.ticklerMain.btnComplete" var="btnCompleteLabel"/>
<fmt:message key="tickler.ticklerMain.btnDelete" var="btnDeleteLabel"/>
<fmt:message key="tickler.ticklerMain.btnAddTickler" var="btnAddTicklerLabel"/>
<fmt:message key="global.btnBack" var="btnBackLabel"/>
<fmt:message key="tickler.ticklerMain.selectClinic" var="selectClinicLabel"/>
<fmt:message key="tickler.ticklerMain.noteDialogTitle" var="noteDialogTitle"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(page.htmlLang)}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="tickler.ticklerMain.managerHeading"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <c:if test="${page.showScheduleNav}">
        <carlos:stylesheet href="/css/topnav.css"/>
    </c:if>
    <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
    <carlos:stylesheet href="/css/print.css" media="print"/>
    <carlos:stylesheet href="/library/flatpickr/flatpickr.min.css"/>
    <carlos:stylesheet href="/css/tickler/ticklerMain.css"/>
    <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js" defer="defer"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js" defer="defer"/>
    <carlos:script src="/library/flatpickr/flatpickr.min.js" defer="defer"/>
    <c:if test="${page.flatpickrLocale ne 'en'}">
        <carlos:script src="/library/flatpickr/l10n/${page.flatpickrLocale}.js" defer="defer"/>
    </c:if>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/ticklerNoteDialog.js" defer="defer"/>
    <carlos:script src="/js/tickler/ticklerMain.js" defer="defer"/>
</head>
<body>
<c:if test="${page.showScheduleNav}">
    <jsp:include page="/WEB-INF/jsp/provider/mainMenu.jsp"/>
</c:if>
<div class="container-fluid carlos-content-shell">
    <div class="searchBox" data-start="tickler.main" data-settings="${carlos:forJsonAttribute(page.settings)}">
        <div class="page-header-bar">
            <h4 class="page-header-title">
                <svg xmlns="http://www.w3.org/2000/svg" width="18" height="18" fill="currentColor" class="page-header-icon bi bi-feather"
                     viewBox="0 0 16 16" aria-hidden="true">
                    <path d="M15.807.531c-.174-.177-.41-.289-.64-.363a3.765 3.765 0 0 0-.833-.15c-.62-.049-1.394 0-2.252.175C10.365.545 8.264 1.415 6.315 3.1c-1.95 1.686-3.168 3.724-3.758 5.423-.294.847-.44 1.634-.429 2.268.005.316.05.62.154.88.017.04.035.082.056.122A68.362 68.362 0 0 0 .08 15.198a.528.528 0 0 0 .157.72.504.504 0 0 0 .705-.16 67.606 67.606 0 0 1 2.158-3.26c.285.141.616.195.958.182.513-.02 1.098-.188 1.723-.49 1.25-.605 2.744-1.787 4.303-3.642l1.518-1.55a.528.528 0 0 0 0-.739l-.729-.744 1.311.209a.504.504 0 0 0 .443-.15c.222-.23.444-.46.663-.684.663-.68 1.292-1.325 1.763-1.892.314-.378.585-.752.754-1.107.163-.345.278-.773.112-1.188a.524.524 0 0 0-.112-.172ZM3.733 11.62C5.385 9.374 7.24 7.215 9.309 5.394l1.21 1.234-1.171 1.196a.526.526 0 0 0-.027.03c-1.5 1.789-2.891 2.867-3.977 3.393-.544.263-.99.378-1.324.39a1.282 1.282 0 0 1-.287-.018Zm6.769-7.22c1.31-1.028 2.7-1.914 4.172-2.6a6.85 6.85 0 0 1-.4.523c-.442.533-1.028 1.134-1.681 1.804l-.51.524-1.581-.25Zm3.346-3.357C9.594 3.147 6.045 6.8 3.149 10.678c.007-.464.121-1.086.37-1.806.533-1.535 1.65-3.415 3.455-4.976 1.807-1.561 3.746-2.36 5.31-2.68a7.97 7.97 0 0 1 1.564-.173Z"/>
                </svg>
                &nbsp;<fmt:message key="tickler.ticklerMain.managerHeading"/>
            </h4>
        </div>

        <form name="serviceform" method="get" action="${pageContext.request.contextPath}/tickler/ViewTicklerMain">
            <input type="hidden" name="Submit" value="">
            <input type="hidden" name="demoview" value="${carlos:forHtmlAttribute(page.demoviewField)}">
            <c:if test="${page.showScheduleNav}">
                <%-- Filter submits rebuild the page; keep scheduleNav so the included top bar does not vanish. --%>
                <input type="hidden" name="scheduleNav" value="1">
            </c:if>

            <c:if test="${not page.hasDemoView}">
                <div class="row mb-2">
                    <div class="col-12">
                        <span class="fw-semibold">
                            <fmt:message key="tickler.ticklerMain.formDateRange"/>
                            <button type="button" id="dateRange" class="link-button" data-on-click="tickler.allYear">
                                <fmt:message key="tickler.ticklerMain.btnViewAll"/>
                            </button>
                        </span>
                    </div>
                </div>
                <div class="row mb-2">
                    <label for="xml_vdate" class="col-sm-3 col-form-label"><fmt:message key="tickler.ticklerMain.formFrom"/></label>
                    <div class="col-sm-9">
                        <input type="text" class="form-control" name="xml_vdate" id="xml_vdate"
                               placeholder="${carlos:forHtmlAttribute(datePlaceholder)}"
                               value="${carlos:forHtmlAttribute(page.xmlVdate)}">
                    </div>
                </div>
                <div class="row mb-2">
                    <label for="xml_appointment_date" class="col-sm-3 col-form-label"><fmt:message key="tickler.ticklerMain.formTo"/></label>
                    <div class="col-sm-9">
                        <input type="text" class="form-control" name="xml_appointment_date" id="xml_appointment_date"
                               placeholder="${carlos:forHtmlAttribute(datePlaceholder)}"
                               value="${carlos:forHtmlAttribute(page.xmlAppointmentDate)}">
                    </div>
                </div>
                <div class="row mb-2">
                    <label for="mrpview" class="col-sm-3 col-form-label"><fmt:message key="tickler.ticklerMain.MRP"/></label>
                    <div class="col-sm-9">
                        <select id="mrpview" class="form-select" name="mrpview">
                            <option value="all" ${page.mrpView eq 'all' ? 'selected' : ''}><fmt:message key="tickler.ticklerMain.formAllProviders"/></option>
                            <c:forEach items="${page.providers}" var="provider">
                                <option value="${carlos:forHtmlAttribute(provider.providerNo)}" ${page.mrpView eq provider.providerNo ? 'selected' : ''}><carlos:encode value="${provider.lastName}"/>,<carlos:encode value="${provider.firstName}"/></option>
                            </c:forEach>
                        </select>
                    </div>
                </div>
                <div class="row mb-2">
                    <label for="providerview" class="col-sm-3 col-form-label"><fmt:message key="tickler.ticklerMain.msgCreator"/></label>
                    <div class="col-sm-9">
                        <select id="providerview" class="form-select" name="providerview">
                            <option value="all" ${page.providerView eq 'all' ? 'selected' : ''}><fmt:message key="tickler.ticklerMain.formAllProviders"/></option>
                            <c:forEach items="${page.providers}" var="provider">
                                <option value="${carlos:forHtmlAttribute(provider.providerNo)}" ${page.providerView eq provider.providerNo ? 'selected' : ''}><carlos:encode value="${provider.lastName}"/>,<carlos:encode value="${provider.firstName}"/></option>
                            </c:forEach>
                        </select>
                    </div>
                </div>
                <div class="row mb-2">
                    <label for="assignedTo" class="col-sm-3 col-form-label"><fmt:message key="tickler.ticklerMain.msgAssignedTo"/></label>
                    <div class="col-sm-9">
                        <c:choose>
                            <c:when test="${page.multisitesEnabled}">
                                <select id="site" class="form-select mb-1" name="site" data-on-change="tickler.changeSite"
                                        aria-label="${carlos:forHtmlAttribute(selectClinicLabel)}">
                                    <option value="none"><fmt:message key="tickler.ticklerMain.selectClinic"/></option>
                                    <c:forEach items="${page.sites}" var="site">
                                        <option value="${carlos:forHtmlAttribute(site.siteId)}" ${site.siteId eq page.selectedSiteId ? 'selected' : ''}><carlos:encode value="${site.name}"/></option>
                                    </c:forEach>
                                </select>
                                <select id="assignedTo" name="assignedTo" class="form-select"></select>
                            </c:when>
                            <c:otherwise>
                                <select id="assignedTo" class="form-select" name="assignedTo">
                                    <option value="all" ${page.assignedTo eq 'all' ? 'selected' : ''}><fmt:message key="tickler.ticklerMain.formAllProviders"/></option>
                                    <c:forEach items="${page.providers}" var="provider">
                                        <option value="${carlos:forHtmlAttribute(provider.providerNo)}" ${page.assignedTo eq provider.providerNo ? 'selected' : ''}><carlos:encode value="${provider.lastName}"/>, <carlos:encode value="${provider.firstName}"/></option>
                                    </c:forEach>
                                </select>
                            </c:otherwise>
                        </c:choose>
                    </div>
                </div>
                <div class="row mb-2">
                    <label for="ticklerview" class="col-sm-3 col-form-label"><fmt:message key="tickler.ticklerMain.formFilter"/></label>
                    <div class="col-sm-9">
                        <select id="ticklerview" class="form-select" name="ticklerview">
                            <option value="A" ${page.ticklerView eq 'A' ? 'selected' : ''}><fmt:message key="tickler.ticklerMain.formActive"/></option>
                            <option value="C" ${page.ticklerView eq 'C' ? 'selected' : ''}><fmt:message key="tickler.ticklerMain.formCompleted"/></option>
                            <option value="D" ${page.ticklerView eq 'D' ? 'selected' : ''}><fmt:message key="tickler.ticklerMain.formDeleted"/></option>
                        </select>
                        <input type="button" class="btn btn-sm btn-primary noprint" id="formSubmitBtn"
                               value="${carlos:forHtmlAttribute(btnSearchLabel)}" data-on-click="tickler.search">
                        <input type="button" class="btn btn-sm btn-primary noprint" id="saveViewButton"
                               value="${carlos:forHtmlAttribute(btnSaveViewLabel)}" data-on-click="tickler.saveView">
                    </div>
                </div>
            </c:if>
            <c:if test="${page.hasDemoView}">
                <div class="row mb-3">
                    <label for="ticklerview" class="col-sm-3 col-form-label"><fmt:message key="tickler.ticklerMain.formFilter"/></label>
                    <div class="col-sm-9">
                        <select id="ticklerview" class="form-select" name="ticklerview">
                            <option value="A" ${page.ticklerView eq 'A' ? 'selected' : ''}><fmt:message key="tickler.ticklerMain.formActive"/></option>
                            <option value="C" ${page.ticklerView eq 'C' ? 'selected' : ''}><fmt:message key="tickler.ticklerMain.formCompleted"/></option>
                            <option value="D" ${page.ticklerView eq 'D' ? 'selected' : ''}><fmt:message key="tickler.ticklerMain.formDeleted"/></option>
                        </select>
                    </div>
                </div>
            </c:if>
        </form>
    </div>

    <%-- Firefox sends a form without a submit button by itself, for example for Enter on a ticked box. Then
         nothing may happen: only the two buttons give the form an address that changes tasks. --%>
    <form name="ticklerform" method="post" action="ViewTicklerMain" data-on-submit="tickler.blockImplicitSubmit">
        <input type="hidden" name="parentAjaxId" value="${carlos:forHtmlAttribute(page.parentAjaxId)}"/>
        <c:if test="${page.showScheduleNav}">
            <%-- Complete/delete posts also reload this view, so preserve the schedule shell flag there too. --%>
            <input type="hidden" name="scheduleNav" value="1">
        </c:if>
        <%@ include file="/WEB-INF/jsp/tickler/ticklerStaleSelection.jspf" %>
        <table id="ticklerResults" class="table table-striped table-sm tickler-full-width">
            <thead>
            <tr>
                <th scope="col" class="col-checkbox">&nbsp;</th>
                <th scope="col">&nbsp;</th>
                <th scope="col"><fmt:message key="tickler.ticklerMain.msgDemographicName"/></th>
                <th scope="col"><fmt:message key="tickler.ticklerMain.msgCreator"/></th>
                <th scope="col"><fmt:message key="tickler.ticklerMain.msgDate"/></th>
                <th scope="col"><fmt:message key="tickler.ticklerMain.msgDateofMsg"/></th>
                <th scope="col"><fmt:message key="tickler.ticklerMain.Priority"/></th>
                <th scope="col"><fmt:message key="tickler.ticklerMain.taskAssignedTo"/></th>
                <th scope="col"><fmt:message key="tickler.ticklerMain.status"/></th>
                <th scope="col"><fmt:message key="tickler.ticklerMain.msgMessage"/></th>
                <th scope="col">&nbsp;</th>
            </tr>
            </thead>
            <tbody>
            </tbody>
        </table>

        <table id="tablefoot" role="presentation">
            <tr class="noprint">
                <td class="white">
                    <button type="button" id="checkAllLink" name="checkAllLink" class="link-button"
                            data-on-click="tickler.checkAll"><fmt:message key="tickler.ticklerMain.btnCheckAll"/></button>
                    -
                    <button type="button" class="link-button"
                            data-on-click="tickler.clearAll"><fmt:message key="tickler.ticklerMain.btnClearAll"/></button>
                    <%-- Actions stay hidden until the first matching draw, and while requests are pending.
                         Deleted tasks remain part of the clinical record (#4993). --%>
                    <input type="button" class="btn btn-secondary status-action-live" id="completeButton"
                           value="${carlos:forHtmlAttribute(btnCompleteLabel)}" hidden
                           data-on-click="tickler.completeSelected">
                    <input type="button" class="btn btn-danger status-action-live" id="deleteButton"
                           value="${carlos:forHtmlAttribute(btnDeleteLabel)}" hidden
                           data-on-click="tickler.deleteSelected">
                    <input type="button" class="btn btn-primary"
                           value="${carlos:forHtmlAttribute(btnAddTicklerLabel)}"
                           data-on-click="tickler.openPopup" data-url="${carlos:forHtmlAttribute(page.addTicklerUrl)}"
                           data-window-size="800x500">
                    <input type="button" name="button" class="btn btn-secondary"
                           value="${carlos:forHtmlAttribute(btnBackLabel)}"
                           data-on-click="tickler.back">
                </td>
            </tr>
        </table>
    </form>

    <div id="note-form" title="${carlos:forHtmlAttribute(noteDialogTitle)}" class="tickler-hidden">
        <form>
            <input type="hidden" name="tickler_note_demographicNo" id="tickler_note_demographicNo" value=""/>
            <input type="hidden" name="tickler_note_ticklerNo" id="tickler_note_ticklerNo" value=""/>
            <input type="hidden" name="tickler_note_noteId" id="tickler_note_noteId" value=""/>

            <table class="tickler-full-width" role="presentation">
                <tr>
                    <td>
                        <label for="tickler_note"><fmt:message key="tickler.ticklerMain.noteLabel"/></label>
                        <textarea class="form-control tickler-full-width" id="tickler_note" rows="5" name="tickler_note"
                                  data-on-input="tickler.autoResizeNote" data-on-focus="tickler.autoResizeNote"></textarea>
                    </td>
                </tr>
                <tr>
                    <td class="tickler-nowrap">
                        <span><fmt:message key="tickler.ticklerMain.noteDate"/></span>
                        <span id="tickler_note_obsDate"></span>

                        <span><fmt:message key="tickler.ticklerMain.noteRev"/></span>
                        <a id="tickler_note_revision_url" href="#" data-on-click="tickler.openNoteHistory">
                            <span id="tickler_note_revision"></span>
                        </a>

                        <span><fmt:message key="tickler.ticklerMain.noteEditor"/></span>
                        <span id="tickler_note_editor"></span>
                    </td>
                </tr>
            </table>
            <%@ include file="ticklerNoteConflict.jspf" %>
            <div class="float-end">
                <button type="button" class="btn btn-primary" data-on-click="tickler.saveNote"><fmt:message key="global.save"/></button>
                <button type="button" class="btn btn-danger" data-on-click="tickler.closeNote"><fmt:message key="global.btnCancel"/></button>
            </div>
        </form>
    </div>
</div>

<p class="yesprint">
    <carlos:encode value="${page.confidentialityStatement}"/>
</p>
</body>
</html>

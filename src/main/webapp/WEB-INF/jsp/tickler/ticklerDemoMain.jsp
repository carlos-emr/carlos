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
    Purpose: Displays a patient's ticklers within the chart workflow.
    Features: Renders ${page} (TicklerDemoMainViewModel) prepared by
    TicklerWindowController and TicklerDemoMainViewModelAssembler, delegating
    client behaviour to js/tickler/ticklerDemoMain.js.
    @since 2026-10-24 (POST note-save recovery)
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.btnPrint" var="btnPrintLabel"/>
<fmt:message key="tickler.ticklerDemoMain.btnCreateReport" var="btnCreateReportLabel"/>
<fmt:message key="tickler.ticklerDemoMain.btnAddTickler" var="btnAddTicklerLabel"/>
<fmt:message key="tickler.ticklerDemoMain.btnComplete" var="btnCompleteLabel"/>
<fmt:message key="tickler.ticklerDemoMain.btnDelete" var="btnDeleteLabel"/>
<fmt:message key="global.btnCancel" var="btnCancelLabel"/>
<fmt:message key="global.save" var="btnSaveLabel"/>
<fmt:message key="tickler.attachments.restricted" var="restrictedAttachmentLabel"/>
<fmt:message key="tickler.ticklerMain.tooltipAddNote" var="tooltipAddNoteLabel"/>
<fmt:message key="tickler.ticklerDemoMain.btnBegin" var="btnBeginLabel"/>
<fmt:message key="tickler.ticklerDemoMain.btnEnd" var="btnEndLabel"/>
<fmt:message key="tickler.ticklerMain.noteLabel" var="noteLabelText"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="tickler.ticklerDemoMain.title"/></title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:stylesheet href="/css/print.css"/>
    <carlos:stylesheet href="/css/tickler/ticklerDemoMain.css"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/ticklerNoteDialog.js" defer="defer"/>
    <carlos:script src="/js/tickler/ticklerDemoMain.js" defer="defer"/>
    <c:if test="${not empty page.customScriptPath}">
        <carlos:script src="${page.customScriptPath}" id="mainScript"
                       hide-con-report="${page.customScriptHideConReport}"
                       cardswipe="${page.customScriptCardswipe}"
                       ocean-host="${page.customScriptOceanHost}" defer="defer"/>
    </c:if>
</head>
<body>
<div data-start="tickler.demoMain" data-settings="${carlos:forJsonAttribute(page.settings)}">
    <table class="tickler-demo-table-full" role="presentation">
        <tr class="tickler-demo-banner">
            <td class="tickler-demo-banner-print noprint">
                <input type="button" name="print" value="${carlos:forHtmlAttribute(btnPrintLabel)}"
                       data-on-click="print-page" class="sbttn">
            </td>
            <td class="tickler-demo-banner-title">
                <p class="tickler-demo-banner-text"><fmt:message key="tickler.ticklerDemoMain.msgTitle"/></p>
            </td>
        </tr>
    </table>

    <form name="serviceform" method="get" action="${pageContext.request.contextPath}/tickler/ViewTicklerDemoMain">
        <table class="tickler-demo-filter-bar" role="presentation">
            <tr class="noprint">
                <td class="tickler-demo-filter-status">
                    <label for="ticklerDemoViewSelect"><strong><fmt:message key="tickler.ticklerDemoMain.formMoveTo"/></strong></label>
                    <select id="ticklerDemoViewSelect" name="ticklerview">
                        <option value="A" ${page.ticklerView eq 'A' ? 'selected' : ''}><fmt:message key="tickler.ticklerDemoMain.formActive"/></option>
                        <option value="C" ${page.ticklerView eq 'C' ? 'selected' : ''}><fmt:message key="tickler.ticklerDemoMain.formCompleted"/></option>
                        <option value="D" ${page.ticklerView eq 'D' ? 'selected' : ''}><fmt:message key="tickler.ticklerDemoMain.formDeleted"/></option>
                    </select>
                </td>
                <td class="tickler-demo-filter-begin">
                    <input type="text" name="xml_vdate" value="${carlos:forHtmlAttribute(page.xmlVdate)}"
                           aria-label="${carlos:forHtmlAttribute(btnBeginLabel)}">
                    <button type="button" class="tickler-date-picker" data-on-click="tickler.openDatePicker"
                            data-url="${carlos:forHtmlAttribute(page.beginCalendarUrl)}"><fmt:message key="tickler.ticklerDemoMain.btnBegin"/>:</button>
                </td>
                <td class="tickler-demo-filter-end">
                    <input type="text" name="xml_appointment_date" value="${carlos:forHtmlAttribute(page.xmlAppointmentDate)}"
                           aria-label="${carlos:forHtmlAttribute(btnEndLabel)}">
                    <button type="button" class="tickler-date-picker" data-on-click="tickler.openDatePicker"
                            data-url="${carlos:forHtmlAttribute(page.endCalendarUrl)}"><fmt:message key="tickler.ticklerDemoMain.btnEnd"/>:</button>
                </td>
                <td class="tickler-demo-filter-submit">
                    <input type="hidden" name="demoview" value="${carlos:forHtmlAttribute(page.demoview)}">
                    <input type="hidden" name="Submit" value="">
                    <input type="hidden" name="parentAjaxId" value="${carlos:forHtmlAttribute(page.parentAjaxId)}">
                    <input type="submit" value="${carlos:forHtmlAttribute(btnCreateReportLabel)}"
                           class="mbttn" data-on-click="tickler.createReport">
                </td>
            </tr>
        </table>
    </form>

    <%-- Only the two buttons give the form an address that changes tasks, and they send it by script. --%>
    <form name="ticklerform" method="post" action="ViewTicklerDemoMain" data-on-submit="tickler.blockImplicitSubmit">
        <%@ include file="/WEB-INF/jsp/tickler/ticklerStaleSelection.jspf" %>
        <input type="hidden" name="demoview" value="${carlos:forHtmlAttribute(page.demoview)}">
        <input type="hidden" name="parentAjaxId" value="${carlos:forHtmlAttribute(page.parentAjaxId)}">
        <input type="hidden" name="updateParent" value="true">
        <table class="tickler-demo-list-frame">
            <thead>
                <tr class="tickler-demo-header-row">
                    <th scope="col" class="tickler-demo-col-check noprint"></th>
                    <th scope="col" class="tickler-demo-col-edit noprint"></th>
                    <th scope="col" class="tickler-demo-col-name"><fmt:message key="tickler.ticklerMain.msgDemographicName"/></th>
                    <th scope="col" class="tickler-demo-col-doctor"><fmt:message key="tickler.ticklerMain.msgDoctorName"/></th>
                    <th scope="col" class="tickler-demo-col-service"><fmt:message key="tickler.ticklerMain.msgDate"/></th>
                    <th scope="col" class="tickler-demo-col-created"><fmt:message key="tickler.ticklerMain.msgCreationDate"/></th>
                    <th scope="col" class="tickler-demo-col-priority"><fmt:message key="tickler.ticklerMain.Priority"/></th>
                    <th scope="col" class="tickler-demo-col-assigned"><fmt:message key="tickler.ticklerMain.taskAssignedTo"/></th>
                    <th scope="col" class="tickler-demo-col-status"><fmt:message key="tickler.ticklerMain.msgStatus"/></th>
                    <th scope="col" class="tickler-demo-col-message"><fmt:message key="tickler.ticklerMain.msgMessage"/></th>
                    <th scope="col" class="noprint">&nbsp;</th>
                </tr>
            </thead>
            <tbody>
                <c:forEach items="${page.rows}" var="row">
                    <tr>
                        <td class="${carlos:forHtmlAttribute(row.cellClass)} noprint">
                            <input type="checkbox" name="checkbox" value="${carlos:forHtmlAttribute(row.id)}"
                                   data-rendered-status="${carlos:forHtmlAttribute(row.statusCode)}"
                                   aria-label="${carlos:forHtmlAttribute(row.demographicName)}">
                        </td>
                        <td class="${carlos:forHtmlAttribute(row.cellClass)}">
                            <c:if test="${not empty row.editUrl}">
                                <a href="${carlos:forHtmlAttribute(row.editUrl)}" data-on-click="open-window"
                                   data-window="attachment" data-window-size="800x600"><fmt:message key="tickler.ticklerMain.editTickler"/></a>
                            </c:if>
                        </td>
                        <td class="${carlos:forHtmlAttribute(row.cellClass)}">
                            <a href="${carlos:forHtmlAttribute(row.demographicUrl)}" data-on-click="open-window"
                               data-window="attachment" data-window-size="800x600"><carlos:encode value="${row.demographicName}"/></a>
                        </td>
                        <td class="${carlos:forHtmlAttribute(row.cellClass)}"><carlos:encode value="${row.doctorName}"/></td>
                        <td class="${carlos:forHtmlAttribute(row.cellClass)}"><carlos:encode value="${row.serviceDate}"/></td>
                        <td class="${carlos:forHtmlAttribute(row.cellClass)}"><carlos:encode value="${row.updateDate}"/></td>
                        <td class="${carlos:forHtmlAttribute(row.cellClass)}"><carlos:encode value="${row.priority}"/></td>
                        <td class="${carlos:forHtmlAttribute(row.cellClass)}"><carlos:encode value="${row.assignedToName}"/></td>
                        <td class="${carlos:forHtmlAttribute(row.cellClass)}"><carlos:encode value="${row.statusLabel}"/></td>
                        <td class="${carlos:forHtmlAttribute(row.cellClass)}">
                            <carlos:encode value="${row.message}"/>
                            <c:forEach items="${row.attachments}" var="attachment">
                                <c:choose>
                                    <c:when test="${not empty attachment.url}">
                                        <a href="${carlos:forHtmlAttribute(attachment.url)}" data-on-click="open-window"
                                           data-window="labreport" data-window-size="960x660"
                                           title="${carlos:forHtmlAttribute(attachment.displayName)}">ATT</a>
                                    </c:when>
                                    <c:when test="${attachment.viewable}">
                                        <span title="${carlos:forHtmlAttribute(attachment.displayName)}">ATT</span>
                                    </c:when>
                                    <c:otherwise>
                                        <span title="${carlos:forHtmlAttribute(restrictedAttachmentLabel)}">ATT</span>
                                    </c:otherwise>
                                </c:choose>
                            </c:forEach>
                        </td>
                        <td class="${carlos:forHtmlAttribute(row.cellClass)} noprint">
                            <button type="button" class="plain-button" data-on-click="tickler.openNote"
                                    data-demographic-no="${carlos:forHtmlAttribute(row.demographicNo)}"
                                    data-tickler-no="${carlos:forHtmlAttribute(row.id)}"
                                    aria-label="${carlos:forHtmlAttribute(tooltipAddNoteLabel)}">
                                <img class="tickler-demo-note-icon" src="${pageContext.request.contextPath}/images/notepad.gif" alt=""/>
                            </button>
                        </td>
                    </tr>
                    <c:forEach items="${row.comments}" var="comment">
                        <tr>
                            <td class="tickler-demo-col-check ${carlos:forHtmlAttribute(comment.cellClass)}"></td>
                            <td class="tickler-demo-comment-pad ${carlos:forHtmlAttribute(comment.cellClass)}"></td>
                            <td class="${carlos:forHtmlAttribute(comment.cellClass)}"><carlos:encode value="${comment.providerName}"/></td>
                            <td class="${carlos:forHtmlAttribute(comment.cellClass)}"></td>
                            <td class="${carlos:forHtmlAttribute(comment.cellClass)}"><carlos:encode value="${comment.dateOrTime}"/></td>
                            <td class="${carlos:forHtmlAttribute(comment.cellClass)}"></td>
                            <td class="${carlos:forHtmlAttribute(comment.cellClass)}"></td>
                            <td class="${carlos:forHtmlAttribute(comment.cellClass)}"></td>
                            <td class="${carlos:forHtmlAttribute(comment.cellClass)}" colspan="3"><carlos:encode value="${comment.message}"/></td>
                        </tr>
                    </c:forEach>
                </c:forEach>
                <c:if test="${empty page.rows}">
                    <tr>
                        <td colspan="11" class="white"><fmt:message key="tickler.ticklerDemoMain.msgNoMessages"/></td>
                    </tr>
                </c:if>
                <tr class="tickler-demo-actions-row noprint">
                    <td colspan="11" class="white">
                        <button type="button" id="checkAllLink" name="checkAllLink" class="link-button"
                                data-on-click="tickler.checkAll"><fmt:message key="tickler.ticklerDemoMain.btnCheckAll"/></button>
                        -
                        <button type="button" class="link-button"
                                data-on-click="tickler.clearAll"><fmt:message key="tickler.ticklerDemoMain.btnClearAll"/></button>
                        &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;
                        <c:if test="${not empty page.addTicklerUrl}">
                            <input type="button" name="button" value="${carlos:forHtmlAttribute(btnAddTicklerLabel)}"
                                   data-on-click="tickler.openPopup" data-url="${carlos:forHtmlAttribute(page.addTicklerUrl)}"
                                   data-window-size="600x400" class="sbttn">
                        </c:if>
                        <%-- Deleted tasks remain part of the clinical record; no erase action. --%>
                        <c:if test="${page.showActionButtons}">
                            <input type="button" value="${carlos:forHtmlAttribute(btnCompleteLabel)}"
                                   class="sbttn" data-on-click="tickler.completeSelected">
                            <input type="button" value="${carlos:forHtmlAttribute(btnDeleteLabel)}"
                                   class="sbttn" data-on-click="tickler.deleteSelected">
                        </c:if>
                        <input type="button" name="button" value="${carlos:forHtmlAttribute(btnCancelLabel)}"
                               data-on-click="close-window" class="sbttn">
                    </td>
                </tr>
            </tbody>
        </table>
    </form>

    <div id="note-form" title="Tickler Note" class="tickler-demo-hidden">
        <form>
            <textarea id="tickler_note" name="tickler_note" class="tickler-demo-note-text"
                      aria-label="${carlos:forHtmlAttribute(noteLabelText)}"></textarea>
            <input type="hidden" name="tickler_note_demographicNo" id="tickler_note_demographicNo" value=""/>
            <input type="hidden" name="tickler_note_ticklerNo" id="tickler_note_ticklerNo" value=""/>
            <input type="hidden" name="tickler_note_noteId" id="tickler_note_noteId" value=""/>
            <%@ include file="ticklerNoteConflict.jspf" %>
            <br/>
            <table role="presentation">
                <tr>
                    <td>
                        <button type="button" class="plain-button" data-on-click="tickler.saveNote"
                                aria-label="${carlos:forHtmlAttribute(btnSaveLabel)}">
                            <img src="${pageContext.request.contextPath}/encounter/graphics/note-save.png" alt=""/>
                        </button>
                        <button type="button" class="plain-button" data-on-click="tickler.closeNote"
                                aria-label="${carlos:forHtmlAttribute(btnCancelLabel)}">
                            <img src="${pageContext.request.contextPath}/encounter/graphics/system-log-out.png" alt=""/>
                        </button>
                    </td>
                    <td class="tickler-demo-note-meta">
                        Date: <span id="tickler_note_obsDate"></span> rev <a id="tickler_note_revision_url"
                            href="#" data-on-click="tickler.openNoteHistory"><span id="tickler_note_revision"></span></a><br/>
                        Editor: <span id="tickler_note_editor"></span>
                    </td>
                </tr>
            </table>
        </form>
    </div>

    <p class="noprint">
        <%@ include file="/WEB-INF/jsp/demographic/zfooterbackclose.jsp" %>
    </p>
</div>
</body>
</html>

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
    Purpose: Displays a stored document either as a standalone popup window (inWindow=true)
             or as an embedded fragment inside the Inbox / Pending Docs views.
    Parameters: page (ShowDocumentViewModel populated by DocumentBrowserController#show).
    @since 2008
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.javascript.calendar" var="calendarLang"/>
<fmt:message key="oscarMDS.segmentDisplay.btnAcknowledge" var="btnAcknowledgeText"/>
<fmt:message key="oscarMDS.segmentDisplay.btnComment" var="btnCommentText"/>
<fmt:message key="oscarMDS.index.btnForward" var="btnForwardText"/>
<fmt:message key="oscarMDS.index.btnFile" var="btnFileText"/>
<fmt:message key="global.btnClose" var="btnCloseText"/>
<fmt:message key="global.btnPrint" var="btnPrintText"/>
<fmt:message key="global.btnSave" var="btnSaveText"/>
<fmt:message key="inboxmanager.document.SaveAndNext" var="btnSaveAndNextText"/>
<fmt:message key="encounter.noteBrowser.msgRefile" var="btnRefileText"/>
<fmt:message key="dms.incomingDocs.createNewDemographic" var="btnCreateNewDemoText"/>
<fmt:message key="showDocument.placeholderSearchDemographic" var="placeholderSearchDemographic"/>
<fmt:message key="showDocument.placeholderSearchProvider" var="placeholderSearchProvider"/>
<fmt:message key="inboxmanager.document.rotate180" var="btnRotate180Text"/>
<fmt:message key="inboxmanager.document.rotate90" var="btnRotate90Text"/>
<fmt:message key="inboxmanager.document.removeFirstPage" var="btnRemoveFirstPageText"/>
<fmt:message key="showDocument.btnFax" var="btnFaxText"/>
<fmt:message key="showDocument.btnAnnotate" var="btnAnnotateText"/>
<fmt:message key="showDocument.btnMsg" var="btnMsgText"/>
<fmt:message key="showDocument.btnTickler" var="btnTicklerText"/>
<fmt:message key="oscarMDS.segmentDisplay.btnEChart" var="btnEChartText"/>
<fmt:message key="oscarMDS.segmentDisplay.btnMaster" var="btnMasterText"/>
<fmt:message key="oscarMDS.segmentDisplay.btnApptHist" var="btnApptHistoryText"/>

<c:if test="${page.inWindow()}">
    <carlos:scriptPolicy/>
    <!DOCTYPE html>
    <html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8"/>
        <title><fmt:message key="oscarMDS.segmentDisplay.title"/></title>
        <carlos:stylesheet href="/css/carlosPage.css"/>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
        <carlos:stylesheet href="/share/calendar/calendar.css"/>
        <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
        <carlos:stylesheet href="/css/showDocument.css"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
        <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
        <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
        <carlos:script src="/share/calendar/lang/${calendarLang}" defer="defer"/>
        <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
        <carlos:script src="/js/carlosAutocomplete.js" defer="defer"/>
        <carlos:script src="/js/demographicProviderAutocomplete.js" defer="defer"/>
        <carlos:script src="/js/documentDescriptionTypeahead.js" defer="defer"/>
    </head>
    <body>
    <%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>
</c:if>

<div id="labdoc_${carlos:forHtmlAttribute(page.docId())}" class="content"
     data-start="documentManager.showDocument"
     data-settings="${carlos:forJsonAttribute(page.settings())}">
    <table class="docTable">
        <tr>
            <td colspan="2">
                <form name="acknowledgeForm_${carlos:forHtmlAttribute(page.docId())}"
                      id="acknowledgeForm_${carlos:forHtmlAttribute(page.docId())}"
                      method="post" action=""
                      data-on-submit="documentManager.showDocument.acknowledge">
                    <input type="hidden" name="segmentID" value="${carlos:forHtmlAttribute(page.docId())}"/>
                    <input type="hidden" name="multiID" value="${carlos:forHtmlAttribute(page.docId())}"/>
                    <input type="hidden" name="providerNo" value="${carlos:forHtmlAttribute(page.providerNo())}"/>
                    <input type="hidden" name="status" value="A" id="status_${carlos:forHtmlAttribute(page.docId())}"/>
                    <input type="hidden" name="labType" value="DOC"/>
                    <input type="hidden" name="ajaxcall" value="yes"/>
                    <input type="hidden" name="comment" id="comment_${carlos:forHtmlAttribute(page.docId())}"
                           value="${carlos:forHtmlAttribute(page.docCommentTxt())}"/>

                    <div class="doc-action-bar d-flex flex-wrap gap-1 mb-2">
                        <c:if test="${not page.ackedOrFiled()}">
                            <input type="submit" class="btn btn-primary btn-sm"
                                   id="ackBtn_${carlos:forHtmlAttribute(page.docId())}"
                                   value="${carlos:forHtmlAttribute(btnAcknowledgeText)}"/>
                        </c:if>
                        <input type="button" class="btn btn-light btn-sm"
                               value="${carlos:forHtmlAttribute(btnCommentText)}"
                               data-on-click="documentManager.showDocument.comment"
                               data-doc-id="${carlos:forHtmlAttribute(page.docId())}"
                               data-provider-no="${carlos:forHtmlAttribute(page.providerNo())}"/>
                        <input type="button" class="btn btn-light btn-sm"
                               id="fwdBtn_${carlos:forHtmlAttribute(page.docId())}"
                               value="${carlos:forHtmlAttribute(btnForwardText)}"
                               data-on-click="documentManager.showDocument.forward"
                               data-doc-id="${carlos:forHtmlAttribute(page.docId())}"/>
                        <input type="button" class="btn btn-light btn-sm"
                               id="fileBtn_${carlos:forHtmlAttribute(page.docId())}"
                               value="${carlos:forHtmlAttribute(btnFileText)}"
                               data-on-click="documentManager.showDocument.file"
                               data-doc-id="${carlos:forHtmlAttribute(page.docId())}"/>
                        <c:if test="${page.inWindow()}">
                            <input type="button" class="btn btn-light btn-sm"
                                   id="closeBtn_${carlos:forHtmlAttribute(page.docId())}"
                                   value="${carlos:forHtmlAttribute(btnCloseText)}"
                                   data-on-click="close-window"/>
                        </c:if>
                        <input type="button" class="btn btn-light btn-sm"
                               id="printBtn_${carlos:forHtmlAttribute(page.docId())}"
                               value="${carlos:forHtmlAttribute(btnPrintText)}"
                               data-on-click="documentManager.showDocument.popup"
                               data-height="700" data-width="960"
                               data-window-name="file download"
                               data-url="${carlos:forHtmlAttribute(page.downloadUrl())}"/>
                        <c:if test="${page.faxEnabled()}">
                            <input type="button" class="btn btn-light btn-sm"
                                   id="faxBtn_${carlos:forHtmlAttribute(page.docId())}"
                                   value="${carlos:forHtmlAttribute(btnFaxText)}"
                                   data-on-click="documentManager.showDocument.popup"
                                   data-height="700" data-width="960"
                                   data-window-name="fax"
                                   data-url="${carlos:forHtmlAttribute(page.faxUrl())}"/>
                        </c:if>
                        <c:if test="${page.canAnnotate()}">
                            <input type="button" class="btn btn-light btn-sm"
                                   id="annotateBtn_${carlos:forHtmlAttribute(page.docId())}"
                                   value="${carlos:forHtmlAttribute(btnAnnotateText)}"
                                   data-on-click="documentManager.showDocument.popup"
                                   data-height="800" data-width="1100"
                                   data-window-name="annotate"
                                   data-url="${carlos:forHtmlAttribute(page.annotateUrl())}"/>
                        </c:if>
                        <input type="button" class="btn btn-light btn-sm"
                               id="msgBtn_${carlos:forHtmlAttribute(page.docId())}"
                               value="${carlos:forHtmlAttribute(btnMsgText)}"
                               <c:if test="${not page.linkedToDemographic()}">disabled="disabled"</c:if>
                               data-on-click="documentManager.showDocument.popupPatient"
                               data-height="700" data-width="960"
                               data-window-name="msg"
                               data-doc-id="${carlos:forHtmlAttribute(page.docId())}"
                               data-url="${pageContext.request.contextPath}/messenger/SendDemoMessage?demographic_no="/>
                        <input type="button" class="btn btn-light btn-sm"
                               id="mainTickler_${carlos:forHtmlAttribute(page.docId())}"
                               value="${carlos:forHtmlAttribute(btnTicklerText)}"
                               <c:if test="${not page.linkedToDemographic()}">disabled="disabled"</c:if>
                               data-on-click="documentManager.showDocument.popupPatientTickler"
                               data-height="710" data-width="1024"
                               data-window-name="Tickler"
                               data-doc-id="${carlos:forHtmlAttribute(page.docId())}"
                               data-url="${pageContext.request.contextPath}/tickler/ViewAddTickler?"/>
                        <input type="button" class="btn btn-light btn-sm"
                               id="mainEchart_${carlos:forHtmlAttribute(page.docId())}"
                               value="${carlos:forHtmlAttribute(btnEChartText)}"
                               <c:if test="${not page.linkedToDemographic()}">disabled="disabled"</c:if>
                               data-on-click="documentManager.showDocument.popupPatient"
                               data-height="710" data-width="1024"
                               data-window-name="encounter"
                               data-doc-id="${carlos:forHtmlAttribute(page.docId())}"
                               data-url="${carlos:forHtmlAttribute(page.eChartBaseUrl())}"/>
                        <input type="button" class="btn btn-light btn-sm"
                               id="mainMaster_${carlos:forHtmlAttribute(page.docId())}"
                               value="${carlos:forHtmlAttribute(btnMasterText)}"
                               <c:if test="${not page.linkedToDemographic()}">disabled="disabled"</c:if>
                               data-on-click="documentManager.showDocument.popupPatient"
                               data-height="710" data-width="1024"
                               data-window-name="Master"
                               data-doc-id="${carlos:forHtmlAttribute(page.docId())}"
                               data-url="${pageContext.request.contextPath}/demographic/DemographicEdit?demographic_no="/>
                        <input type="button" class="btn btn-light btn-sm"
                               id="mainApptHistory_${carlos:forHtmlAttribute(page.docId())}"
                               value="${carlos:forHtmlAttribute(btnApptHistoryText)}"
                               <c:if test="${not page.linkedToDemographic()}">disabled="disabled"</c:if>
                               data-on-click="documentManager.showDocument.popupPatient"
                               data-height="710" data-width="1024"
                               data-window-name="ApptHistory"
                               data-doc-id="${carlos:forHtmlAttribute(page.docId())}"
                               data-url="${pageContext.request.contextPath}/demographic/DemographicApptHistory?orderby=appointment_date&amp;dboperation=appt_history&amp;limit1=0&amp;limit2=25&amp;demographic_no="/>
                        <c:if test="${not empty page.macros()}">
                            <div class="btn-group">
                                <button type="button" class="btn btn-light btn-sm dropdown-toggle"
                                        data-bs-toggle="dropdown" aria-expanded="false">
                                    <fmt:message key="showDocument.btnMacros"/>
                                </button>
                                <ul class="dropdown-menu">
                                    <c:forEach items="${page.macros()}" var="macro">
                                        <li>
                                            <button type="button" class="dropdown-item"
                                                    data-on-click="documentManager.showDocument.macro"
                                                    data-macro-name="${carlos:forHtmlAttribute(macro.name())}"
                                                    data-doc-id="${carlos:forHtmlAttribute(page.docId())}"
                                                    data-close-on-success="${macro.closeOnSuccess() ? 'true' : 'false'}">
                                                <carlos:encode value="${macro.name()}"/>
                                            </button>
                                        </li>
                                    </c:forEach>
                                </ul>
                            </div>
                        </c:if>
                    </div>
                </form>
            </td>
        </tr>

        <c:if test="${page.showTicklerBanner()}">
            <tr>
                <td colspan="2">
                    <div class="alert alert-warning mb-2">
                        <strong><fmt:message key="showDocument.ticklerAlertLabel"/></strong>
                        <fmt:message key="showDocument.ticklerAlertPending"/>:
                        <c:forEach items="${page.ticklers()}" var="tickler">
                            <a href="${carlos:forHtmlAttribute(tickler.url())}" target="_blank" rel="noopener">
                                <carlos:encode value="${tickler.message()}"/>
                            </a>
                        </c:forEach>
                    </div>
                </td>
            </tr>
        </c:if>

        <tr>
            <td class="valign-top" style="width: 65%;">
                <input type="hidden" id="displayDocumentAs_${carlos:forHtmlAttribute(page.docId())}"
                       value="${carlos:forHtmlAttribute(page.displayDocumentAs())}"/>
                <input type="hidden" id="curPage_${carlos:forHtmlAttribute(page.docId())}" value="1"/>
                <input type="hidden" id="totalPage_${carlos:forHtmlAttribute(page.docId())}"
                       value="${carlos:forHtmlAttribute(page.numOfPage())}"/>
                <div class="d-flex flex-wrap justify-content-between align-items-center mb-1">
                    <div>
                        <c:if test="${page.multiPage()}">
                            <button type="button" id="firstP_${carlos:forHtmlAttribute(page.docId())}"
                                    class="btn btn-light btn-sm"
                                    data-on-click="documentManager.showDocument.firstPage"
                                    data-doc-id="${carlos:forHtmlAttribute(page.docId())}">First</button>
                            <button type="button" id="prevP_${carlos:forHtmlAttribute(page.docId())}"
                                    class="btn btn-light btn-sm"
                                    data-on-click="documentManager.showDocument.prevPage"
                                    data-doc-id="${carlos:forHtmlAttribute(page.docId())}">Prev</button>
                            <button type="button" id="nextP_${carlos:forHtmlAttribute(page.docId())}"
                                    class="btn btn-light btn-sm"
                                    data-on-click="documentManager.showDocument.nextPage"
                                    data-doc-id="${carlos:forHtmlAttribute(page.docId())}">Next</button>
                            <button type="button" id="lastP_${carlos:forHtmlAttribute(page.docId())}"
                                    class="btn btn-light btn-sm"
                                    data-on-click="documentManager.showDocument.lastPage"
                                    data-doc-id="${carlos:forHtmlAttribute(page.docId())}">Last</button>
                        </c:if>
                        <span>
                            <span id="shownPage_${carlos:forHtmlAttribute(page.docId())}">1</span>
                            / <span id="numPages_${carlos:forHtmlAttribute(page.docId())}">${carlos:forHtmlContent(page.numOfPageStr())}</span>
                        </span>
                    </div>
                    <c:if test="${page.updatableContent() and page.docIsPdf()}">
                        <div class="d-flex flex-wrap gap-1">
                            <input type="button" class="btn btn-light btn-sm" value="Split"
                                   data-on-click="documentManager.showDocument.split"
                                   data-doc-id="${carlos:forHtmlAttribute(page.docId())}"
                                   data-demo-name="${carlos:forHtmlAttribute(page.demoName())}"/>
                            <input type="button" class="btn btn-light btn-sm"
                                   id="rotate180btn_${carlos:forHtmlAttribute(page.docId())}"
                                   value="${carlos:forHtmlAttribute(btnRotate180Text)}"
                                   data-on-click="documentManager.showDocument.rotate180"
                                   data-doc-id="${carlos:forHtmlAttribute(page.docId())}"/>
                            <input type="button" class="btn btn-light btn-sm"
                                   id="rotate90btn_${carlos:forHtmlAttribute(page.docId())}"
                                   value="${carlos:forHtmlAttribute(btnRotate90Text)}"
                                   data-on-click="documentManager.showDocument.rotate90"
                                   data-doc-id="${carlos:forHtmlAttribute(page.docId())}"/>
                            <input type="button" class="btn btn-light btn-sm"
                                   id="removeFirstPagebtn_${carlos:forHtmlAttribute(page.docId())}"
                                   value="${carlos:forHtmlAttribute(btnRemoveFirstPageText)}"
                                   data-on-click="documentManager.showDocument.removeFirstPage"
                                   data-doc-id="${carlos:forHtmlAttribute(page.docId())}"/>
                        </div>
                    </c:if>
                </div>

                <div id="docDispPDF_${carlos:forHtmlAttribute(page.docId())}">
                    <c:if test="${page.imageMode()}">
                        <img id="docImg_${carlos:forHtmlAttribute(page.docId())}"
                             src="${carlos:forHtmlAttribute(page.imageUrl())}"
                             alt="${carlos:forHtmlAttribute(page.docDescription())}"/>
                    </c:if>
                </div>
            </td>

            <td class="valign-top" style="width: 35%;">
                <fieldset>
                    <legend>
                        <fmt:message key="inboxmanager.document.DemographicMsg"/>:
                        <span id="assignedPId_${carlos:forHtmlAttribute(page.docId())}">
                            <c:choose>
                                <c:when test="${page.linkedToDemographic()}">
                                    <carlos:encode value="${page.demoName()}"/>
                                </c:when>
                                <c:otherwise>Not assigned</c:otherwise>
                            </c:choose>
                        </span>
                    </legend>
                    <table style="width: 100%;">
                        <tr>
                            <td><fmt:message key="inboxmanager.document.DocumentUploaded"/></td>
                            <td><carlos:encode value="${page.dateTimeStamp()}"/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key="inboxmanager.document.ContentType"/></td>
                            <td><carlos:encode value="${page.contentType()}"/></td>
                        </tr>
                        <tr>
                            <td><fmt:message key="inboxmanager.document.NumberOfPages"/></td>
                            <td>${carlos:forHtmlContent(page.numOfPageStr())}</td>
                        </tr>
                        <tr>
                            <td><fmt:message key="dms.addDocument.msgFunction"/></td>
                            <td>
                                <select id="queueList_${carlos:forHtmlAttribute(page.docId())}"
                                        name="queueList"
                                        data-doc-id="${carlos:forHtmlAttribute(page.docId())}"
                                        data-on-change="documentManager.showDocument.queueList">
                                    <c:forEach items="${page.queues()}" var="queue">
                                        <option value="${carlos:forHtmlAttribute(queue.id())}"
                                                data-already-refiled="${queue.alreadyRefiled() ? 'true' : 'false'}"
                                                <c:if test="${queue.id() eq page.queueId()}"> selected="selected"</c:if>>
                                            <carlos:encode value="${queue.name()}"/>
                                        </option>
                                    </c:forEach>
                                </select>
                                <input type="button" class="btn btn-light btn-sm"
                                       id="refileDoc_${carlos:forHtmlAttribute(page.docId())}"
                                       value="${carlos:forHtmlAttribute(btnRefileText)}"
                                       <c:if test="${page.refileDisabled()}">disabled="disabled"</c:if>
                                       data-on-click="documentManager.showDocument.refile"
                                       data-doc-id="${carlos:forHtmlAttribute(page.docId())}"/>
                            </td>
                        </tr>
                    </table>

                    <form id="forms_${carlos:forHtmlAttribute(page.docId())}"
                          data-on-submit="documentManager.showDocument.save">
                        <input type="hidden" name="documentId" value="${carlos:forHtmlAttribute(page.docId())}"/>
                        <input type="hidden" id="sourceRevision_${carlos:forHtmlAttribute(page.docId())}"
                               name="sourceRevision" value="${carlos:forHtmlAttribute(page.sourceRevision())}"/>
                        <table style="width: 100%;">
                            <tr>
                                <td><fmt:message key="dms.documentReport.msgDocType"/>:</td>
                                <td>
                                    <select name="docType" id="docType_${carlos:forHtmlAttribute(page.docId())}">
                                        <option value=""><fmt:message key="dms.addDocument.formSelect"/></option>
                                        <c:forEach items="${page.docTypes()}" var="doctype">
                                            <option value="${carlos:forHtmlAttribute(doctype)}"<c:if test="${page.docType() eq doctype}"> selected="selected"</c:if>><carlos:encode value="${doctype}"/></option>
                                        </c:forEach>
                                    </select>
                                </td>
                            </tr>
                            <tr>
                                <td><fmt:message key="dms.documentReport.msgDocDesc"/>:</td>
                                <td>
                                    <input id="docDesc_${carlos:forHtmlAttribute(page.docId())}" type="text"
                                           name="documentDescription"
                                           value="${carlos:forHtmlAttribute(page.docDescription())}"
                                           data-on-focus="documentManager.showDocument.rememberDesc"
                                           data-on-blur="documentManager.showDocument.restoreDesc"/>
                                </td>
                            </tr>
                            <tr>
                                <td><fmt:message key="inboxmanager.document.ObservationDateMsg"/></td>
                                <td>
                                    <input id="observationDate${carlos:forHtmlAttribute(page.docId())}"
                                           name="observationDate" type="text"
                                           value="${carlos:forHtmlAttribute(page.observationDate())}"/>
                                    <button type="button" id="obsdate${carlos:forHtmlAttribute(page.docId())}"
                                            class="plain-button"
                                            data-on-mouseover="documentManager.showDocument.renderCalendar"
                                            data-input-id="observationDate${carlos:forHtmlAttribute(page.docId())}">
                                        <img title="Calendar" src="${pageContext.request.contextPath}/images/cal.gif" alt="Calendar"/>
                                    </button>
                                </td>
                            </tr>
                            <tr>
                                <td><fmt:message key="inboxmanager.document.DemographicMsg"/></td>
                                <td>
                                    <c:choose>
                                        <c:when test="${page.linkedToDemographic()}">
                                            <input id="saved${carlos:forHtmlAttribute(page.docId())}" type="hidden" name="saved" value="true"/>
                                            <c:choose>
                                                <c:when test="${page.canChangeFiledPatient()}">
                                                    <input type="hidden" name="filedPatient"
                                                           id="demofind${carlos:forHtmlAttribute(page.docId())}"
                                                           value="${carlos:forHtmlAttribute(page.demographicId())}"/>
                                                    <input type="hidden" name="demog"
                                                           value="${carlos:forHtmlAttribute(page.demographicId())}"/>
                                                </c:when>
                                                <c:otherwise>
                                                    <input type="hidden" name="demog"
                                                           id="demofind${carlos:forHtmlAttribute(page.docId())}"
                                                           value="${carlos:forHtmlAttribute(page.demographicId())}"/>
                                                </c:otherwise>
                                            </c:choose>
                                            <input type="hidden" name="demofindName"
                                                   id="demofindName${carlos:forHtmlAttribute(page.docId())}"
                                                   value="${carlos:forHtmlAttribute(page.demoName())}"/>
                                            <carlos:encode value="${page.demoName()}"/><carlos:encode value="${page.mrpProviderName()}"/>
                                            <c:if test="${page.canChangeFiledPatient()}">
                                                <details id="changeFiledPatient${carlos:forHtmlAttribute(page.docId())}">
                                                    <summary><fmt:message key="showDocument.changeFiledPatient"/></summary>
                                                    <input type="checkbox" id="activeOnly${carlos:forHtmlAttribute(page.docId())}"
                                                           name="activeOnly" checked="checked" value="true"/>
                                                    <fmt:message key="showDocument.lblActiveOnly"/><br/>
                                                    <input type="text" id="autocompletedemo${carlos:forHtmlAttribute(page.docId())}"
                                                           name="demographicKeyword"
                                                           placeholder="${carlos:forHtmlAttribute(placeholderSearchDemographic)}"/>
                                                    <div id="autocomplete_choices${carlos:forHtmlAttribute(page.docId())}" class="autocomplete"></div>
                                                </details>
                                            </c:if>
                                        </c:when>
                                        <c:otherwise>
                                            <input id="saved${carlos:forHtmlAttribute(page.docId())}" type="hidden" name="saved" value="false"/>
                                            <input type="hidden" name="filedPatient" value="0"/>
                                            <input type="hidden" name="demog"
                                                   id="demofind${carlos:forHtmlAttribute(page.docId())}"
                                                   value="${carlos:forHtmlAttribute(page.demographicId())}"/>
                                            <input type="hidden" name="demofindName"
                                                   id="demofindName${carlos:forHtmlAttribute(page.docId())}"
                                                   value="${carlos:forHtmlAttribute(page.demoName())}"/>
                                            <input type="checkbox" id="activeOnly${carlos:forHtmlAttribute(page.docId())}"
                                                   name="activeOnly" checked="checked" value="true"/>
                                            <fmt:message key="showDocument.lblActiveOnly"/><br/>
                                            <input type="text" id="autocompletedemo${carlos:forHtmlAttribute(page.docId())}"
                                                   name="demographicKeyword"
                                                   placeholder="${carlos:forHtmlAttribute(placeholderSearchDemographic)}"/>
                                            <div id="autocomplete_choices${carlos:forHtmlAttribute(page.docId())}" class="autocomplete"></div>
                                        </c:otherwise>
                                    </c:choose>
                                    <input type="button" class="btn btn-light btn-sm" id="createNewDemo"
                                           value="${carlos:forHtmlAttribute(btnCreateNewDemoText)}"
                                           data-on-click="documentManager.showDocument.popup"
                                           data-height="700" data-width="960"
                                           data-window-name="demographic"
                                           data-url="${pageContext.servletContext.contextPath}/demographic/ViewDemographicAddARecordHtm"/>
                                    <input id="saved_${carlos:forHtmlAttribute(page.docId())}" type="hidden" value="false"/>
                                    <br/>
                                    <input id="mrp_${carlos:forHtmlAttribute(page.docId())}" style="display: none;"
                                           type="checkbox" name="demoLink"
                                           data-on-click="documentManager.showDocument.sendMrp"/>
                                    <span id="mrp_fail_${carlos:forHtmlAttribute(page.docId())}"
                                          style="color:red;font-style: italic;display: none;">
                                        <fmt:message key="inboxmanager.document.SendToMRPFailedMsg"/>
                                    </span>
                                </td>
                            </tr>
                            <tr>
                                <td class="valign-top"><fmt:message key="inboxmanager.document.FlagProviderMsg"/></td>
                                <td>
                                    <input type="hidden" name="provi" id="provfind${carlos:forHtmlAttribute(page.docId())}"/>
                                    <input type="text" id="autocompleteprov${carlos:forHtmlAttribute(page.docId())}"
                                           name="demographicKeyword"
                                           placeholder="${carlos:forHtmlAttribute(placeholderSearchProvider)}"/>
                                    <div id="autocomplete_choicesprov${carlos:forHtmlAttribute(page.docId())}" class="autocomplete"></div>
                                    <div class="provider-list-additions" id="providerList${carlos:forHtmlAttribute(page.docId())}"></div>
                                </td>
                            </tr>
                            <tr>
                                <td style="width: 30%;">
                                    <span id="saveSucessMsg_${carlos:forHtmlAttribute(page.docId())}"
                                          style="display:none;color:blue;">
                                        <fmt:message key="inboxmanager.document.SuccessfullySavedMsg"/>
                                    </span>
                                </td>
                                <td style="width: 30%;">
                                    <input type="submit" class="btn btn-primary btn-sm" name="save"
                                           id="save${carlos:forHtmlAttribute(page.docId())}"
                                           value="${carlos:forHtmlAttribute(btnSaveText)}"
                                           <c:if test="${not page.linkedToDemographic()}">disabled="disabled"</c:if>/>
                                    <input type="button" class="btn btn-light btn-sm" name="save"
                                           id="saveNext${carlos:forHtmlAttribute(page.docId())}"
                                           value="${carlos:forHtmlAttribute(btnSaveAndNextText)}"
                                           <c:if test="${not page.linkedToDemographic()}">disabled="disabled"</c:if>
                                           data-on-click="documentManager.showDocument.saveNext"
                                           data-doc-id="${carlos:forHtmlAttribute(page.docId())}"/>
                                </td>
                            </tr>
                            <tr>
                                <td colspan="2">
                                    <fmt:message key="inboxmanager.document.LinkedProvidersMsg"/>
                                    <ul>
                                        <c:forEach items="${page.linkedProviders()}" var="linked">
                                            <li><carlos:encode value="${linked.label()}"/><a href="#"
                                                    data-on-click="documentManager.showDocument.removeLink"
                                                    data-doc-id="${carlos:forHtmlAttribute(page.docId())}"
                                                    data-provider-no="${carlos:forHtmlAttribute(linked.providerNo())}"><fmt:message key="inboxmanager.document.RemoveLinkedProviderMsg"/></a></li>
                                        </c:forEach>
                                    </ul>
                                </td>
                            </tr>
                        </table>
                    </form>
                </fieldset>

                <c:if test="${not empty page.acknowledgements()}">
                    <fieldset>
                        <table style="width: 100%;">
                            <tr>
                                <td class="align-center bg-white">
                                    <div class="FieldData">
                                        <c:forEach items="${page.acknowledgements()}" var="ack">
                                            <carlos:encode value="${ack.providerName()}"/> :
                                            <span style="color: red;"><fmt:message key="${ack.statusKey()}"/></span>
                                            <span id="timestamp_${carlos:forHtmlAttribute(page.docId())}_${carlos:forHtmlAttribute(ack.providerNo())}"><c:if test="${not empty ack.timestamp()}"><carlos:encode value="${ack.timestamp()}"/></c:if>&nbsp;</span>,
                                            <fmt:message key="inboxmanager.document.Comment"/>
                                            <span id="comment_${carlos:forHtmlAttribute(page.docId())}_${carlos:forHtmlAttribute(ack.providerNo())}"><c:choose><c:when test="${empty ack.comment()}"><fmt:message key="showDocument.noComment"/></c:when><c:otherwise><carlos:encode value="${ack.comment()}"/></c:otherwise></c:choose></span>
                                            <br/>
                                        </c:forEach>
                                    </div>
                                </td>
                            </tr>
                        </table>
                    </fieldset>
                </c:if>

                <fieldset>
                    <legend><span class="FieldData"><i><fmt:message key="inboxmanager.document.NextAppointmentMsg"/> <carlos:encode value="${page.nextApptText()}"/></i></span></legend>
                    <c:if test="${not empty page.appointments()}">
                        <table style="background-color: #c0c0c0; margin: 0 auto;">
                            <tr style="background-color: #ccccff;">
                                <th colspan="4"><fmt:message key="appointment.addappointment.msgOverview"/></th>
                            </tr>
                            <tr style="background-color: #ccccff;">
                                <th><fmt:message key="Appointment.formDate"/></th>
                                <th><fmt:message key="Appointment.formStartTime"/></th>
                                <th><fmt:message key="appointment.addappointment.msgProvider"/></th>
                                <th><fmt:message key="appointment.addappointment.msgComments"/></th>
                            </tr>
                            <c:forEach items="${page.appointments()}" var="appt">
                                <tr style="background-color: ${appt.highlight() ? '#CCFFCC' : '#FFFFFF'};">
                                    <td><carlos:encode value="${appt.date()}"/></td>
                                    <td><carlos:encode value="${appt.startTime()}"/></td>
                                    <td><c:choose><c:when test="${empty appt.providerName()}"><fmt:message key="showDocument.msgNA"/></c:when><c:otherwise><carlos:encode value="${appt.providerName()}"/></c:otherwise></c:choose></td>
                                    <td><c:if test="${not empty appt.statusKey()}"><fmt:message key="${appt.statusKey()}"/></c:if></td>
                                </tr>
                            </c:forEach>
                        </table>
                    </c:if>
                    <form name="reassignForm_${carlos:forHtmlAttribute(page.docId())}"
                          id="reassignForm_${carlos:forHtmlAttribute(page.docId())}" method="post">
                        <input type="hidden" name="flaggedLabs" value="${carlos:forHtmlAttribute(page.docId())}"/>
                        <input type="hidden" name="selectedProviders" value=""/>
                        <input type="hidden" name="labType" value="DOC"/>
                        <input type="hidden" name="labType${carlos:forHtmlAttribute(page.docId())}DOC" value="imNotNull"/>
                        <input type="hidden" name="providerNo" value="${carlos:forHtmlAttribute(page.providerNo())}"/>
                        <input type="hidden" name="favorites" value=""/>
                        <input type="hidden" name="ajax" value="yes"/>
                    </form>
                </fieldset>
            </td>
        </tr>

        <tr>
            <td colspan="2">
                <hr style="width: 100%; border-color: red;"/>
            </td>
        </tr>
    </table>
</div>

<carlos:script src="/library/dompurify/purify.min.js" defer="defer"/>
<carlos:script src="/js/documentImageLoader.js" defer="defer"/>
<%@ include file="/WEB-INF/jsp/documentManager/documentMutationScripts.jspf" %>
<carlos:script src="/js/carlosPage.js" defer="defer"/>
<carlos:script src="/share/javascript/oscarMDSIndex.js" defer="defer"/>
<carlos:script src="/documentManager/showDocument.js" defer="defer"/>
<c:if test="${not page.inWindow()}">
    <carlos:script src="/share/javascript/csrfTokenFetch.js" defer="defer"/>
</c:if>
<carlos:script src="/js/documentManager/showDocumentViewer.js" defer="defer"/>
<jsp:include page="/WEB-INF/jsp/includes/spinner.jspf"/>
<c:if test="${page.inWindow()}">
    </body>
    </html>
</c:if>

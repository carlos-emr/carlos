<%--

    Copyright (c) 2012- Centre de Medecine Integree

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

    This software was written for
    Centre de Medecine Integree, Saint-Laurent, Quebec, Canada to be provided
    as part of the OSCAR McMaster EMR System


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>

<%--
    The documents that have come in and are not filed yet: one queue and folder, one document in the frame, and the
    form that files it. IncomingDocumentsController fills the attribute "incoming" (IncomingDocumentsViewModel).
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.javascript.calendar" var="calendarLangFile"/>
<fmt:message key="dms.incomingDocs.nothingSelected" var="msgNothingSelected"/>
<fmt:message key="dms.incomingDocs.selectDocumentFirst" var="msgSelectDocumentFirst"/>
<fmt:message key="dms.incomingDocs.areYouSureToDelete" var="msgAreYouSureToDelete"/>
<fmt:message key="dms.incomingDocs.nothingToDelete" var="msgNothingToDelete"/>
<fmt:message key="dms.incomingDocs.onlyOneToDeleteUseDeletePDF" var="msgOnlyOneToDeleteUseDeletePdf"/>
<fmt:message key="dms.incomingDocs.areYouSureToDeletePage" var="msgAreYouSureToDeletePage"/>
<fmt:message key="dms.incomingDocs.nothingToExtract" var="msgNothingToExtract"/>
<fmt:message key="dms.incomingDocs.enterPagesToExtract" var="msgEnterPagesToExtract"/>
<fmt:message key="dms.incomingDocs.invalidPages" var="msgInvalidPages"/>
<fmt:message key="dms.incomingDocs.MRP" var="msgMrp"/>
<fmt:message key="dms.incomingDocs.of" var="msgOf"/>
<fmt:message key="dms.incomingDocs.nothingToSave" var="msgNothingToSave"/>
<fmt:message key="dms.incomingDocs.missingDocumentType" var="msgMissingDocumentType"/>
<fmt:message key="dms.incomingDocs.missingDocumentDescription" var="msgMissingDocumentDescription"/>
<fmt:message key="dms.error.descriptionTooLong" var="msgDescriptionTooLongText"/>
<fmt:message key="dms.incomingDocs.invalidDate" var="msgInvalidDate"/>
<fmt:message key="dms.incomingDocs.saveWithoutFlagging" var="msgSaveWithoutFlagging"/>
<fmt:message key="dms.incomingDocs.selectDemographicFirst" var="msgSelectDemographicFirst"/>
<fmt:message key="dms.incomingDocs.noMRP" var="msgNoMrp"/>
<fmt:message key="dms.incomingDocs.descriptionShortcutsUnavailable" var="descriptionShortcutsUnavailable"/>
<fmt:message key="dms.incomingDocs.createNewDemographic" var="createNewDemographicLabel"/>
<fmt:message key="dms.incomingDocs.selectPatientToSave" var="selectPatientToSaveMessage"/>
<fmt:message key="faxAnnotateViewer.status.documentServerBusy" var="incomingWaitMessage"/>
<fmt:message key="faxAnnotateViewer.alert.saveUnconfirmed" var="incomingUnconfirmedMessage"/>
<fmt:message key="faxAnnotateViewer.status.saving" var="incomingSavingMessage"/>
<c:set var="fast" value="${incoming.entryMode() eq 'Fast'}"/>
<c:set var="ctx" value="${pageContext.request.contextPath}" scope="request"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
<style>
    .autocomplete_style {
        background: #fff;
        text-align: left;
        z-index: 2;
    }

    .autocomplete_style ul {
        border: 1px solid #aaa;
        margin: 0px;
        padding: 2px;
        list-style: none;
    }

    .autocomplete_style ul li.selected {
        background-color: #ffa;
        text-decoration: underline;
    }

    /* Save & Next stays unmistakably grey until a patient is selected; Bootstrap's
       default disabled state keeps the primary blue and reads as clickable.
       pointer-events must come back on: Bootstrap's .btn:disabled removes hit testing,
       which would silently kill both the tooltip and the not-allowed cursor. The
       disabled attribute still prevents activation, so the button stays unclickable. */
    #save:disabled {
        background-color: #adb5bd;
        border-color: #adb5bd;
        color: #495057;
        opacity: 1;
        cursor: not-allowed;
        pointer-events: auto;
    }

    /* Constrain the left panel so fields don't extend off-page */
    #incoming-docs-wrapper > table { width: 100%; table-layout: fixed; }
    #incoming-docs-wrapper > table > tbody > tr > td:first-child { width: 380px; overflow: hidden; }
    #incoming-docs-wrapper > table > tbody > tr > td:first-child table { width: 100% !important; }
    #incoming-docs-wrapper > table > tbody > tr > td:first-child input[type="text"],
    #incoming-docs-wrapper > table > tbody > tr > td:first-child select {
        max-width: 100%;
        box-sizing: border-box;
    }
    #incoming-docs-wrapper fieldset { border: 1px solid #ddd; border-radius: 4px; padding: 8px; margin-bottom: 8px; }
    #incoming-docs-wrapper legend { font-size: 12px; font-weight: bold; padding: 0 4px; width: auto; float: none; }
    #incoming-docs-wrapper fieldset input[type="button"] {
        font-size: 11px; padding: 2px 6px; margin: 1px;
    }


    .multiPage {
        background-color: #dc3545;
        color: #ffffff;
        font-weight: 600;
        padding: 0.15rem 0.45rem;
        border-radius: 0.25rem;
        font-size: 0.85em;
    }

    .topalign {
        vertical-align: text-top;
    }

    #incoming-docs-wrapper {
        margin: auto 15px;
    }

    * table {
        border-collapse: collapse;
        width: 100%;
    }
</style>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/share/css/global.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
    <carlos:script src="/share/calendar/lang/${calendarLangFile}" defer="defer"/>
    <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
    <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
    <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
    <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
    <carlos:script src="/js/demographicProviderAutocomplete.js" defer="defer"/>
    <carlos:script src="/js/carlosAutocomplete.js" defer="defer"/>
    <carlos:script src="/js/documentDescriptionTypeahead.js" defer="defer"/>
    <carlos:stylesheet href="/share/css/demographicProviderAutocomplete.css" media="all"/>
    <carlos:stylesheet href="/css/autocomplete.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/documentManager/incomingDocs.js" defer="defer"/>
    <carlos:script src="/js/incomingDocumentFiling.js" defer="defer"/>
</head>
<body>
<div class="page-header-bar">
    <h4 class="page-header-title"><fmt:message key="inboxmanager.document.incomingDocs"/></h4>
    <button type="button" class="btn btn-secondary btn-sm" data-on-click="close-window">Back</button>
</div>
<div id="incoming-docs-wrapper" class="container-fluid"
     data-start="documentManager.incomingDocs"
     data-context-path="${carlos:forHtmlAttribute(ctx)}"
     data-queue-id="${carlos:forHtmlAttribute(incoming.queueId())}"
     data-folder="${carlos:forHtmlAttribute(incoming.folder())}"
     data-name="${carlos:forHtmlAttribute(incoming.name())}"
     data-number="${carlos:forHtmlAttribute(incoming.number())}"
     data-page="${carlos:forHtmlAttribute(incoming.page())}"
     data-pages="${carlos:forHtmlAttribute(incoming.pages())}"
     data-provider-no="${carlos:forHtmlAttribute(incoming.providerNo())}"
     data-template-type="${carlos:forHtmlAttribute(incoming.templateType())}"
     data-description-max-length="${carlos:forHtmlAttribute(incoming.descriptionMaxLength())}"
     data-sub-classes="${carlos:forJsonAttribute(incoming.subClasses())}"
     data-msg-nothing-selected="${carlos:forHtmlAttribute(msgNothingSelected)}"
     data-msg-select-document-first="${carlos:forHtmlAttribute(msgSelectDocumentFirst)}"
     data-msg-are-you-sure-to-delete="${carlos:forHtmlAttribute(msgAreYouSureToDelete)}"
     data-msg-nothing-to-delete="${carlos:forHtmlAttribute(msgNothingToDelete)}"
     data-msg-only-one-to-delete-use-delete-pdf="${carlos:forHtmlAttribute(msgOnlyOneToDeleteUseDeletePdf)}"
     data-msg-are-you-sure-to-delete-page="${carlos:forHtmlAttribute(msgAreYouSureToDeletePage)}"
     data-msg-nothing-to-extract="${carlos:forHtmlAttribute(msgNothingToExtract)}"
     data-msg-enter-pages-to-extract="${carlos:forHtmlAttribute(msgEnterPagesToExtract)}"
     data-msg-invalid-pages="${carlos:forHtmlAttribute(msgInvalidPages)}"
     data-msg-mrp="${carlos:forHtmlAttribute(msgMrp)}"
     data-msg-of="${carlos:forHtmlAttribute(msgOf)}"
     data-msg-nothing-to-save="${carlos:forHtmlAttribute(msgNothingToSave)}"
     data-msg-missing-document-type="${carlos:forHtmlAttribute(msgMissingDocumentType)}"
     data-msg-missing-document-description="${carlos:forHtmlAttribute(msgMissingDocumentDescription)}"
     data-msg-description-too-long="${carlos:forHtmlAttribute(msgDescriptionTooLongText)}"
     data-msg-invalid-date="${carlos:forHtmlAttribute(msgInvalidDate)}"
     data-msg-save-without-flagging="${carlos:forHtmlAttribute(msgSaveWithoutFlagging)}"
     data-msg-select-demographic-first="${carlos:forHtmlAttribute(msgSelectDemographicFirst)}"
     data-msg-no-mrp="${carlos:forHtmlAttribute(msgNoMrp)}"
     data-msg-description-shortcuts-unavailable="${carlos:forHtmlAttribute(descriptionShortcutsUnavailable)}">
    <table>
        <tr style="display: flex;">
            <td align="left" valign="top">
                <form method="post" name="PdfInfoForm" action="${carlos:forHtmlAttribute(ctx)}/documentManager/ViewIncomingDocs">
                    <input type="hidden" name="pdfNo" value="${carlos:forHtmlAttribute(incoming.number())}">
                    <input type="hidden" name="pdfDir" value="${carlos:forHtmlAttribute(incoming.folder())}">
                    <input type="hidden" name="pdfName" value="${carlos:forHtmlAttribute(incoming.name())}">
                    <input type="hidden" name="sourceRevision" value="${carlos:forHtmlAttribute(incoming.revision())}">
                    <input type="hidden" name="queueId" value="${carlos:forHtmlAttribute(incoming.queueId())}">
                    <input type="hidden" name="pdfPageNumber" value="1">
                    <input type="hidden" name="pdfExtractPageNumber" value="">
                    <input type="hidden" name="degrees" value="">
                    <input type="hidden" name="imageType" value="${carlos:forHtmlAttribute(incoming.viewAs())}">
                    <input type="hidden" name="entryMode" value="${carlos:forHtmlAttribute(incoming.entryMode())}">
                    <%-- Sent only when something is chosen, see choose(). --%>
                    <input type="hidden" name="defaultQueue" disabled>
                    <input type="hidden" name="defaultImageType" disabled>
                    <input type="hidden" name="defaultEntryMode" disabled>
                    <table width="350">
                        <c:if test="${not empty incoming.error()}">
                        <tr>
                            <td><div class="alert alert-danger py-1 px-2 mb-1" role="alert"><carlos:encode value="${incoming.error()}"/></div></td>
                        </tr>
                        </c:if>
                        <tr>
                            <td><fmt:message key="dms.incomingDocs.queue"/>:
                                <select id="queueList" name="queueList" data-on-change="documentManager.incomingDocs.setQueue" class="form-select form-select-sm" style="display:inline-block;width:auto;">
                                    <c:forEach items="${incoming.queues()}" var="queue">
                                    <option value="${carlos:forHtmlAttribute(queue.id())}" ${queue.id() eq incoming.queueId() ? 'selected' : ''}><carlos:encode value="${queue.name()}"/></option>
                                    </c:forEach>
                                </select>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <div class="d-flex gap-1 flex-wrap">
                                    <button type="button" class="btn btn-outline-secondary btn-sm" data-on-click="documentManager.incomingDocs.loadPdf" data-pdf-no="1" data-pdf-dir="Fax"><fmt:message key="dms.incomingDocs.fax"/></button>
                                    <button type="button" class="btn btn-outline-secondary btn-sm" data-on-click="documentManager.incomingDocs.loadPdf" data-pdf-no="1" data-pdf-dir="Mail"><fmt:message key="dms.incomingDocs.mail"/></button>
                                    <button type="button" class="btn btn-outline-secondary btn-sm" data-on-click="documentManager.incomingDocs.loadPdf" data-pdf-no="1" data-pdf-dir="File"><fmt:message key="dms.incomingDocs.file"/></button>
                                    <button type="button" class="btn btn-outline-secondary btn-sm" data-on-click="documentManager.incomingDocs.loadPdf" data-pdf-no="1" data-pdf-dir="Refile"><fmt:message key="dms.incomingDocs.refile"/></button>
                                </div>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <fieldset>
                                    <legend>[<carlos:encode value="${incoming.folder()}"/>]: <c:choose><c:when test="${incoming.number() eq 0}"><fmt:message key="dms.incomingDocs.noFile"/></c:when><c:otherwise> <carlos:encode value="${incoming.number()}"/>/ <carlos:encode value="${incoming.files().size()}"/>
                                        <b><carlos:encode value="${incoming.name()}"/></b></c:otherwise></c:choose></legend>
                                    <table>
                                        <tr>
                                            <td>
                                                <select tabIndex="0" name="SelectPdfList"
                                                        id="SelectPdfList" data-on-change="documentManager.incomingDocs.loadSelectedPdf"
                                                        data-folder="${carlos:forHtmlAttribute(incoming.folder())}">
                                                    <option value=""><fmt:message key="dms.incomingDocs.selectPDF"/></option>
                                                    <c:forEach items="${incoming.files()}" var="file" varStatus="place">
                                                    <option value="${carlos:forHtmlAttribute(file.name())}" title="${carlos:forHtmlAttribute(file.name())}">${place.count}
                                                        ) <carlos:encode value="${file.modified()}"/>
                                                    </option>
                                                    </c:forEach>
                                                </select></td>
                                        </tr>
                                        <tr>
                                            <td>
                                                <div class="d-flex gap-1 flex-wrap mb-1">
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" data-on-click="documentManager.incomingDocs.loadPdf" data-pdf-no="1" data-pdf-dir="${carlos:forHtmlAttribute(incoming.folder())}"><fmt:message key="dms.incomingDocs.first"/></button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" data-on-click="documentManager.incomingDocs.loadPdf" data-pdf-no="${carlos:forHtmlAttribute(incoming.number() - 1)}" data-pdf-dir="${carlos:forHtmlAttribute(incoming.folder())}"><fmt:message key="dms.incomingDocs.previous"/></button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" data-on-click="documentManager.incomingDocs.loadPdf" data-pdf-no="${carlos:forHtmlAttribute(incoming.number() + 1)}" data-pdf-dir="${carlos:forHtmlAttribute(incoming.folder())}"><fmt:message key="dms.incomingDocs.next"/></button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" data-on-click="documentManager.incomingDocs.loadPdf" data-pdf-no="${carlos:forHtmlAttribute(incoming.files().size())}" data-pdf-dir="${carlos:forHtmlAttribute(incoming.folder())}"><fmt:message key="dms.incomingDocs.last"/></button>
                                                </div>
                                            </td>
                                        </tr>
                                        <tr>
                                            <td>
                                                <div class="d-flex gap-1 flex-wrap mb-1">
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" data-on-click="documentManager.incomingDocs.printPdf"><fmt:message key="global.btnPrint"/></button>
                                                    <button type="button" class="btn btn-outline-danger btn-sm" data-on-click="documentManager.incomingDocs.deletePdf"><fmt:message key="dms.incomingDocs.deletePDF"/></button>
                                                </div>
                                            </td>
                                        </tr>
                                    </table>
                                </fieldset>
                                <fieldset>
                                    <legend><fmt:message key="dms.incomingDocs.page"/></legend>
                                    <table>
                                        <tr>
                                            <td>
                                                <select tabIndex="1" name="SelectPageList"
                                                        id="SelectPageList"
                                                        data-on-change="documentManager.incomingDocs.loadSelectedPage">
                                                    <option value=""><fmt:message key="dms.incomingDocs.selectPage"/></option>
                                                    <c:forEach begin="1" end="${incoming.pages()}" var="pageNum">
                                                    <option value="${carlos:forHtmlAttribute(pageNum)}"><carlos:encode value="${pageNum}"/></option>
                                                    </c:forEach>
                                                </select>
                                            </td>
                                        </tr>
                                        <tr>
                                            <td>
                                                <div class="d-flex gap-1 flex-wrap mb-1">
                                                    <button type="button" id="firstP" class="btn btn-outline-secondary btn-sm" data-on-click="documentManager.incomingDocs.firstPage"><fmt:message key="dms.incomingDocs.first"/></button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" data-on-click="documentManager.incomingDocs.prevPage"><fmt:message key="dms.incomingDocs.previous"/></button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" data-on-click="documentManager.incomingDocs.nextPage"><fmt:message key="dms.incomingDocs.next"/></button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" data-on-click="documentManager.incomingDocs.lastPage"><fmt:message key="dms.incomingDocs.last"/></button>
                                                </div>
                                            </td>
                                        </tr>
                                        <tr>
                                            <td>
                                                <small class="text-muted"><fmt:message key="dms.incomingDocs.rotateThisPage"/>:</small>
                                                <div class="d-flex gap-1 flex-wrap mb-1">
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" data-on-click="documentManager.incomingDocs.rotatePdf" data-degrees="180">180</button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" data-on-click="documentManager.incomingDocs.rotatePdf" data-degrees="90">+90</button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" data-on-click="documentManager.incomingDocs.rotatePdf" data-degrees="-90">-90</button>
                                                </div>
                                            </td>
                                        </tr>
                                        <tr>
                                            <td>
                                                <small class="text-muted"><fmt:message key="dms.incomingDocs.rotateAllPages"/>:</small>
                                                <div class="d-flex gap-1 flex-wrap mb-1">
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" data-on-click="documentManager.incomingDocs.rotateAllPagePdf" data-degrees="180">180</button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" data-on-click="documentManager.incomingDocs.rotateAllPagePdf" data-degrees="90">+90</button>
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" data-on-click="documentManager.incomingDocs.rotateAllPagePdf" data-degrees="-90">-90</button>
                                                </div>
                                            </td>
                                        </tr>
                                        <tr>
                                            <td>
                                                <div class="d-flex gap-1 flex-wrap">
                                                    <button type="button" class="btn btn-outline-secondary btn-sm" data-on-click="documentManager.incomingDocs.extractPagePdf"><fmt:message key="dms.incomingDocs.extractPage"/></button>
                                                    <button type="button" class="btn btn-outline-danger btn-sm" data-on-click="documentManager.incomingDocs.deletePagePdf"><fmt:message key="dms.incomingDocs.deletePage"/></button>
                                                </div>
                                            </td>
                                        </tr>
                                    </table>
                                </fieldset>
                            </td>
                        </tr>
                    </table>
                </form>
                <fieldset>
                    <legend><fmt:message key="dms.incomingDocs.dataEntryMode"/>:
                        <select tabIndex="2" name="entryModeList" id="entryModeList"
                                data-on-change="documentManager.incomingDocs.setEntryMode">
                            <option value="Normal" ${incoming.entryMode() eq 'Normal' ? 'selected' : ''}><fmt:message key="dms.incomingDocs.normal"/></option>
                            <option value="Fast" ${incoming.entryMode() eq 'Fast' ? 'selected' : ''}><fmt:message key="dms.incomingDocs.fast"/></option>
                        </select>
                    </legend>
                    <form id="forms_" method="post" action="ManageDocumentAddIncoming" data-incoming-filing="true"
                          data-saving-message="${carlos:forHtmlAttribute(incomingSavingMessage)}"
                          data-wait-message="${carlos:forHtmlAttribute(incomingWaitMessage)}"
                          data-unconfirmed-message="${carlos:forHtmlAttribute(incomingUnconfirmedMessage)}">
                        <input type="hidden" name="pdfDir" value="${carlos:forHtmlAttribute(incoming.folder())}">
                        <input type="hidden" name="pdfName" value="${carlos:forHtmlAttribute(incoming.name())}">
                        <input type="hidden" name="sourceRevision" value="${carlos:forHtmlAttribute(incoming.revision())}">
                        <input type="hidden" name="queueId" value="${carlos:forHtmlAttribute(incoming.queueId())}">
                        <input type="hidden" name="pdfNo" value="${carlos:forHtmlAttribute(incoming.number())}">
                        <input type="hidden" name="queue" value="1">
                        <input type="hidden" name="lastdemographic_no" id="lastdemographic_no" value="">
                        <input type="hidden" name="entryMode" value="${carlos:forHtmlAttribute(incoming.entryMode())}">
                        <input type="hidden" name="imageType" value="${carlos:forHtmlAttribute(incoming.viewAs())}">
                        <table border="0" width="350">
                            <c:if test="${fast}">
                            <tr>
                                <td colspan="2" width="350">
                                    <c:forEach items="${incoming.documentTypes()}" var="documentType" varStatus="place">
                                    <input type="button" value="${carlos:forHtmlAttribute(fn:substring(documentType, 0, 3))}"
                                           title="${carlos:forHtmlAttribute(documentType)}"
                                           data-on-click="documentManager.incomingDocs.selectDocType"
                                           data-index="${place.count}">
                                    </c:forEach>
                                </td>
                            </tr>
                            </c:if>
                            <tr>
                                <td><fmt:message key="dms.incomingDocs.type"/>:</td>
                                <td>
                                    <select tabIndex="3" name="docType" id="docType"
                                            data-on-change="documentManager.incomingDocs.loadDescriptionTemplates">
                                        <option value=""><fmt:message key="dms.incomingDocs.selectType"/></option>
                                        <c:forEach items="${incoming.documentTypes()}" var="documentType">
                                        <option value="${carlos:forHtmlAttribute(documentType)}"><carlos:encode value="${documentType}"/></option>
                                        </c:forEach>
                                    </select>
                                </td>
                            </tr>
                            <tr>
                                <td><fmt:message key="dms.incomingDocs.class"/>:</td>
                                <td><select name="docClass" id="docClass">
                                    <option value=""><fmt:message key="dms.incomingDocs.selectClass"/></option>
                                    <c:forEach items="${incoming.classes()}" var="documentClass">
                                    <option value="${carlos:forHtmlAttribute(documentClass)}"><carlos:encode value="${documentClass}"/></option>
                                    </c:forEach>
                                </select>
                                </td>
                            </tr>
                            <tr>
                                <td colspan="2"><fmt:message key="dms.incomingDocs.docSubClass"/>:
                                    <input type="text" name="docSubClass" id="docSubClass" style="width:100%;">
                                    <div class="autocomplete_style" id="docSubClass_list"></div>
                                </td>
                            </tr>
                            <tr>
                                <td colspan="2">
                                    <div id="docDescriptionList"></div>
                                </td>
                            </tr>
                            <tr>
                                <td colspan="2"><label for="documentDescription"><fmt:message key="dms.incomingDocs.description"/>:</label></td>
                            </tr>
                            <tr>
                                <%-- No maxlength: a browser clips a paste to maxlength in UTF-16 units before any check
                                     runs. checkDocument() and ManageDocumentController refuse a description longer than
                                     Document.DESCRIPTION_MAX_LENGTH code points. --%>
                                <td colspan="2"><input tabIndex="4" type="text" style="width:100%;"
                                                       id="documentDescription" name="documentDescription" value=""
                                                       data-on-focus="documentManager.incomingDocs.setDescriptionIfEmpty"/></td>
                            </tr>
                            <tr>
                                <td><fmt:message key="dms.incomingDocs.obsDate"/>:
                                    <a id="obsdate" href="#"
                                       data-on-click="documentManager.incomingDocs.openCalendar"
                                       data-on-mouseenter="documentManager.incomingDocs.renderCalendar"
                                       data-input-field="observationDate"><img title="Calendar"
                                                                               src="${carlos:forHtmlAttribute(ctx)}/images/cal.gif"
                                                                               alt="Calendar" border="0"/></a></td>
                                <td>
                                    <input tabIndex="5" id="observationDate" name="observationDate"
                                           type="text" maxlength="10" size="10" value="${carlos:forHtmlAttribute(incoming.today())}">
                                </td>
                            </tr>
                            <c:if test="${fast}">
                            <tr>
                                <td><fmt:message key="dms.incomingDocs.lastPatients"/>:</td>
                            </tr>
                            <tr>
                                <td colspan="2">
                                    <c:forEach items="${incoming.recentPatients()}" var="patient">
                                    <input type="button" value="${carlos:forHtmlAttribute(patient.label())}"
                                           id="demvalueid${carlos:forHtmlAttribute(patient.number())}"
                                           data-on-click="documentManager.incomingDocs.choosePatient"
                                           data-demographic-no="${carlos:forHtmlAttribute(patient.number())}"
                                           data-label="${carlos:forHtmlAttribute(patient.label())}"
                                           data-mrp-no="${carlos:forHtmlAttribute(patient.providerNo())}"
                                           data-mrp-name="${carlos:forHtmlAttribute(patient.providerName())}"/>
                                    </c:forEach>
                                </td>
                            </tr>
                            </c:if>
                            <tr>
                                <td colspan="2"><fmt:message key="dms.incomingDocs.demographic"/>:
                                    <input type="button" value="M" data-on-click="documentManager.incomingDocs.loadMaster">
                                    <input type="button" value="H" data-on-click="documentManager.incomingDocs.loadApptHistory">
                                </td>
                            </tr>
                            <tr>
                                <td colspan="2">
                                    <input id="saved" type="hidden" name="saved" value="false"/>
                                    <input type="hidden" name="demog" value="-1" id="demofind"/>
                                    <input tabIndex="6" type="text" id="autocompletedemo"
                                           data-on-change="documentManager.incomingDocs.checkPatientSave"
                                           name="demographicKeyword" style="width:100%;"/>
                                    <div id="autocomplete_choices" class="autocomplete"></div>
                                </td>
                            </tr>
                            <tr>
                                <td colspan="2"><input type="button" id="createNewDemo"
                                                       value="${carlos:forHtmlAttribute(createNewDemographicLabel)}"
                                                       data-on-click="documentManager.incomingDocs.createNewDemographic"/>
                                </td>
                            </tr>
                            <tr>
                                <td valign="top" colspan="2"><fmt:message key="dms.incomingDocs.flagProvider"/>:</td>
                            </tr>
                            <tr>
                                <td colspan="2">
                                    <input type="hidden" name="provi" id="provfind"/>
                                    <input type="hidden" name="MRPNo" id="MRPNo"/>
                                    <input type="hidden" name="MRPName" id="MRPName"/>
                                    <input type="button" value="MRP" data-on-click="documentManager.incomingDocs.addMRP">
                                    <c:forEach items="${incoming.recentProviders()}" var="recent">
                                    <input type="button" value="${carlos:forHtmlAttribute(recent.initials())}"
                                           title="${carlos:forHtmlAttribute(recent.firstName())} ${carlos:forHtmlAttribute(recent.lastName())}"
                                           data-on-click="documentManager.incomingDocs.addFlagProvider"
                                           data-first-name="${carlos:forHtmlAttribute(recent.firstName())}"
                                           data-last-name="${carlos:forHtmlAttribute(recent.lastName())}"
                                           data-provider-no="${carlos:forHtmlAttribute(recent.number())}">
                                    </c:forEach>

                                    <input tabIndex="7" type="text" id="autocompleteprov"
                                           name="ProvKeyword" style="width:100%;"/>
                                    <div id="autocomplete_choicesprov" class="autocomplete"></div>
                                    <div id="providerList"></div>
                                </td>
                            </tr>
                            <tr>
                                <td colspan="2" align="left">
                                    <button type="submit" name="save"
                                            tabIndex="8" id="save" disabled class="btn btn-primary btn-sm"
                                            title="<carlos:encode value='${selectPatientToSaveMessage}' context="htmlAttribute"/>"
                                            data-disabled-title="<carlos:encode value='${selectPatientToSaveMessage}' context="htmlAttribute"/>"
                                            aria-describedby="save-disabled-help"><fmt:message key="inboxmanager.document.SaveAndNext"/></button>
                                    <p id="incoming-filing-status" role="status" aria-live="polite"></p>
                                    <div id="save-disabled-help" class="form-text text-muted">
                                        <carlos:encode value='${selectPatientToSaveMessage}' context="html"/>
                                    </div>
                                </td>
                            </tr>
                        </table>
                    </form>
                </fieldset>
            </td>
            <td class="topalign">
                <div>
                    <c:if test="${incoming.number() gt 0}">Page : <b id="pgnum"><carlos:encode value="${incoming.page()}"/> <fmt:message key="dms.incomingDocs.of"/><span
                        class="${incoming.pages() gt 1 ? "multiPage" : "singlePage"}"> <carlos:encode value="${incoming.pages()}"/> </span></b></c:if>
                    <fmt:message key="dms.incomingDocs.viewAs"/>:
                    <select tabIndex="9" name="imageTypeList" id="imageTypeList"
                            data-on-change="documentManager.incomingDocs.setImageType">
                        <option value="Pdf" ${incoming.viewAs() eq 'Pdf' ? 'selected' : ''}><fmt:message key="dms.incomingDocs.PDF"/></option>
                        <option value="Image" ${incoming.viewAs() eq 'Image' ? 'selected' : ''}><fmt:message key="dms.incomingDocs.image"/></option>
                    </select>
                </div>
                <div id="docdisp"></div>
            </td>
        </tr>
    </table>
</div>
</body>
</html>

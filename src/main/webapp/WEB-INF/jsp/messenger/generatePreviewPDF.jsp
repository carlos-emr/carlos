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
  generatePreviewPDF.jsp - Choose chart documents to preview or attach as PDFs.

  View model: PreviewPdfViewModel (request attribute "page") prepared by
  MessageAttachmentController#showChoices / PreviewPdfViewModelAssembler.
  Behavior lives in /js/messenger/generatePreviewPdf.js.

  @since 2003
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setLocale value="${page.locale}"/>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="messenger.generatePreviewPDF.information" var="informationLabel"/>
<fmt:message key="messenger.generatePreviewPDF.currentEncounter" var="currentEncounterTitle"/>
<fmt:message key="messenger.generatePreviewPDF.currentPrescriptions" var="currentPrescTitle"/>
<fmt:message key="global.btnClose" var="closeLabel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(page.language)}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta charset="UTF-8"/>
    <title>CARLOS - <fmt:message key="messenger.generatePreviewPDF.title"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/share/css/global.css"/>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/css/messenger/messengerCommon.css"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/messenger/messengerCommon.js" defer="defer"/>
    <carlos:script src="/js/messenger/generatePreviewPdf.js" defer="defer"/>
</head>
<body>
<div class="container-fluid px-2 py-2"
     data-start="messenger.generatePreviewPdf"
     data-settings="${carlos:forJsonAttribute(page.settings)}">

    <div id="jsAlertBanner"
         class="alert alert-danger alert-dismissible msg-alert-banner-hidden"
         role="alert">
        <span id="jsAlertText"></span>
        <button type="button"
                class="btn-close"
                data-on-click="messenger.dismissAlert"
                aria-label="${carlos:forHtmlAttribute(closeLabel)}"></button>
    </div>

    <div class="page-header-bar d-flex align-items-center justify-content-between py-2 mb-2 border-bottom"
         id="header">
        <div class="d-flex align-items-center gap-2">
            <i class="fa-regular fa-paperclip" aria-hidden="true"></i>
            <span class="fw-semibold"><fmt:message key="messenger.CreateMessage.msgMessenger"/></span>
        </div>
        <div class="d-flex align-items-center gap-3">
            <span class="text-muted small">
                <fmt:message key="messenger.generatePreviewPDF.attachDocFor"/>
                ${carlos:forHtml(page.demoName)}
            </span>
            <a href="${pageContext.request.contextPath}/encounter/ViewAbout" target="_blank" rel="noopener" class="small text-decoration-none">
                <fmt:message key="global.about"/>
            </a>
            <a href="${pageContext.request.contextPath}/encounter/ViewLicense" target="_blank" rel="noopener" class="small text-decoration-none">
                <fmt:message key="global.license"/>
            </a>
        </div>
    </div>

    <div class="bg-light border rounded p-2">
        <div class="mb-2">
            <button type="button"
                    class="btn btn-outline-secondary btn-sm"
                    data-on-click="messenger.closePreview">
                <i class="fa-regular fa-circle-xmark" aria-hidden="true"></i>
                <fmt:message key="messenger.generatePreviewPDF.btnClose"/>
            </button>
        </div>

        <form id="attachForm" action="${pageContext.request.contextPath}/messenger/Doc2PDF" method="post" data-on-submit="messenger.preventSubmit">
            <table class="table table-sm table-bordered">
                <tr class="table-secondary">
                    <th colspan="3">
                        <fmt:message key="messenger.generatePreviewPDF.secDemographic"/>
                    </th>
                </tr>
                <c:if test="${page.canDemographic}">
                    <tr>
                        <td class="align-middle msg-preview-check-col">
                            <input type="checkbox" name="item" value="demographic"
                                   aria-label="${carlos:forHtmlAttribute(page.demoName)} ${carlos:forHtmlAttribute(informationLabel)}"/>
                        </td>
                        <td class="align-middle">
                            ${carlos:forHtml(page.demoName)}
                            <fmt:message key="messenger.generatePreviewPDF.information"/>
                        </td>
                        <td class="align-middle msg-preview-action-col">
                            <button type="button"
                                    class="btn btn-outline-secondary btn-sm"
                                    data-preview-item="demographic"
                                    data-on-click="messenger.previewPdf">
                                <fmt:message key="messenger.generatePreviewPDF.btnPreview"/>
                            </button>
                        </td>
                    </tr>
                </c:if>

                <tr class="table-secondary">
                    <th colspan="3">
                        <fmt:message key="messenger.generatePreviewPDF.secEncounters"/>
                    </th>
                </tr>
                <c:if test="${page.canCurrentEncounter}">
                    <tr>
                        <td class="align-middle">
                            <input type="checkbox" name="item" value="currentEncounter"
                                   aria-label="${carlos:forHtmlAttribute(currentEncounterTitle)}"/>
                        </td>
                        <td class="align-middle">${carlos:forHtml(currentEncounterTitle)}</td>
                        <td class="align-middle">
                            <button type="button"
                                    class="btn btn-outline-secondary btn-sm"
                                    data-preview-item="currentEncounter"
                                    data-on-click="messenger.previewPdf">
                                <fmt:message key="messenger.generatePreviewPDF.btnPreview"/>
                            </button>
                        </td>
                    </tr>
                </c:if>
                <c:if test="${page.hasEncounter}">
                    <tr>
                        <td class="align-middle">
                            <input type="checkbox" name="item" value="encounter"
                                   aria-label="${carlos:forHtmlAttribute(page.encounterTitle)}"/>
                        </td>
                        <td class="align-middle">${carlos:forHtml(page.encounterTitle)}</td>
                        <td class="align-middle">
                            <button type="button"
                                    class="btn btn-outline-secondary btn-sm"
                                    data-preview-item="encounter"
                                    data-on-click="messenger.previewPdf">
                                <fmt:message key="messenger.generatePreviewPDF.btnPreview"/>
                            </button>
                        </td>
                    </tr>
                </c:if>

                <tr class="table-secondary">
                    <th colspan="3">
                        <fmt:message key="messenger.generatePreviewPDF.secPrescriptions"/>
                    </th>
                </tr>
                <c:if test="${page.canPrescriptions}">
                    <tr>
                        <td class="align-middle">
                            <input type="checkbox" name="item" value="prescriptions"
                                   aria-label="${carlos:forHtmlAttribute(currentPrescTitle)}"/>
                        </td>
                        <td class="align-middle">
                            <fmt:message key="messenger.generatePreviewPDF.currentPrescriptions"/>
                        </td>
                        <td class="align-middle">
                            <button type="button"
                                    class="btn btn-outline-secondary btn-sm"
                                    data-preview-item="prescriptions"
                                    data-on-click="messenger.previewPdf">
                                <fmt:message key="messenger.generatePreviewPDF.btnPreview"/>
                            </button>
                        </td>
                    </tr>
                </c:if>

                <tr>
                    <td colspan="3" class="text-center">
                        <button type="button"
                                class="btn btn-primary btn-sm"
                                name="Attach"
                                data-on-click="messenger.attachPdf">
                            <fmt:message key="messenger.generatePreviewPDF.btnAttach"/>
                        </button>
                    </td>
                </tr>
            </table>

            <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>
            <input type="hidden" name="attachmentKey" value="${carlos:forHtmlAttribute(page.attachmentKey)}"/>
            <input type="hidden" name="previewItem" value=""/>
        </form>
    </div>
</div>
</body>
</html>

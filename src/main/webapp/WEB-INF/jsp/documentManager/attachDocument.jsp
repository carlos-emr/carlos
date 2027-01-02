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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%-- Access to _con, _eform, or _tickler is enforced by AttachmentPickerController before rendering.
     The server's busy message (EFormPreviewController) replaces the preview's first busy line. Both use the locale
     LocaleUtils picks (published by AttachmentPickerController as bundleLocale), so an unusual Accept-Language
     cannot switch the notice's language part way through. --%>
<fmt:setLocale value="${not empty bundleLocale ? bundleLocale : pageContext.request.locale}"/>
<fmt:setBundle basename="oscarResources"/>
<fmt:message var="previewAction" key="encounter.oscarConsultationRequest.AttachDocPopup.previewAction"/>
<fmt:message var="hrmVersionsLabel" key="encounter.oscarConsultationRequest.AttachDocPopup.earlierVersions"/>
<%-- Completeness-report category labels, shared with EFormRenderMissingContent.jsp and
     fax/EFormMissingContent.jsp so the nine categories cannot drift between surfaces. --%>
<fmt:message var="lblFailedContentResources" key="eform.renderIssue.failedContentResources"/>
<fmt:message var="lblExcludedContentElements" key="eform.renderIssue.excludedContentElements"/>
<fmt:message var="lblSignatureMissing" key="eform.renderIssue.signatureMissing"/>
<fmt:message var="lblProviderStampMissing" key="eform.renderIssue.providerStampMissing"/>
<fmt:message var="lblTimerCompatibilityFailure" key="eform.renderIssue.timerCompatibilityFailure"/>
<fmt:message var="lblSevereConsoleErrors" key="eform.renderIssue.severeConsoleErrors"/>
<fmt:message var="lblSevereConsoleErrorDetails" key="eform.renderIssue.severeConsoleErrorDetails"/>
<fmt:message var="lblSevereConsoleErrorsMore" key="eform.renderIssue.severeConsoleErrorsMore"/>
<fmt:message var="lblContainedInteractions" key="eform.renderIssue.containedInteractions"/>
<fmt:message var="lblDecorativeExcludedElements" key="eform.renderIssue.decorativeExcludedElements"/>
<fmt:message var="lblStabilizationCapped" key="eform.renderIssue.stabilizationCapped"/>
<fmt:message var="lblLabDecisionSupportStubbed" key="eform.renderIssue.labDecisionSupportStubbed"/>
<%-- The rest of the render-failure dialog, also in the page's language (#6162). --%>
<fmt:message var="lblYes" key="eform.renderIssue.yes"/>
<fmt:message var="lblNo" key="eform.renderIssue.no"/>
<fmt:message var="msgPreviewFailed" key="document.preview.msgFailed"/>
<fmt:message var="msgConfirmApprove" key="eform.preview.confirmApprove"/>
<fmt:message var="msgAdvisoryScriptErrors" key="eform.preview.advisoryScriptErrors"/>
<c:set var="attachmentSelectionDisabled" value="${canManageAttachments ne true}"/>
<fmt:message var="unavailableAttachment" key="eform.attachment.unavailable"/>
<c:if test="${requestScope.canReadLabs eq true}">
    <fmt:message var="unavailableLab" key="eform.attachment.unavailableLab"/>
</c:if>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="encounter.oscarConsultationRequest.AttachDocPopup.title"/></title>

    <style>

        .attachmentContainer * {
            font-family: "Helvetica Neue", Helvetica, Arial, sans-serif !important;
            font-size: 12px !important;
            color: black;
        }

        .attachmentContainer table {
            border-collapse: collapse;
            border: none;
        }

        .attachmentContainer table, .attachmentContainer table tr td {
            background-color: white !important;
        }

        .attachmentContainer {
            display: flex;
            width: 95vw;
            background-color: white !important;
        }

        @media (min-width: 2400px) {
            .attachmentContainer {
                width: 97vw;
            }
        }

        .attachmentList {
            overflow-y: scroll;
            min-width: 320px;
            min-height: 580px;
            width: 100%;
            flex-basis: 40%;
        }

        @media (min-height: 1600px) {
            .attachmentList {
                height: 97vh;
            }
        }

        #attachDocumentsPanel {
            width: 100%;
            font-size: x-small;
        }

        .preview-button {
            padding: 2px 4px;
            color: black;
            border: none;
            border-radius: 2px;
            cursor: pointer;
        }

        #attachDocumentsForm li.selectAllHeading {
            justify-content: space-between;
            align-items: center;
            border-bottom: black thin inset
        }

        .show-all-button {
            padding: 2px 4px;
            color: black;
            border: none;
            border-radius: 2px;
            cursor: pointer;
            margin-left: auto;
            background-color: lightblue;
        }

        #pdfPreview {
            width: 100%;
            display: flex;
            justify-content: center;
            align-items: center;
            flex-basis: 60%;
        }

        #pdfObject {
            width: 100%;
            height: 100%;
        }

        .preview-filler {
            border: 2px solid black;
            border-radius: 7px;
            padding: 10px;
        }

        .preview-pane {
            background-color: lightgray;
        }

        /* Sits above the preview iframe, which fills the pane; the banner must not overlay the
           document it is warning about. */
        .preview-advisory {
            background-color: #fff3cd;
            border: 1px solid #ffc107;
            border-radius: 4px;
            color: #664d03;
            font-weight: bold;
            margin-bottom: 6px;
            padding: 8px 10px;
        }

        .flex {
            display: flex !important;
        }

        /* Bootstrap 5: using .d-none utility for display:none */

        .attachmentContainer ul li:nth-of-type(odd) {
            background-color: white;
        }

        .attachmentContainer ul li:nth-of-type(even) {
            background-color: whitesmoke;
        }

        .attachmentContainer .collapse-arrow {
            cursor: pointer;
        }

        .attachmentContainer .collapsible-content {
            display: none;
            padding: 0 0 0 20px !important;
        }

        .attachmentContainer .collapse-arrow {
            display: inline-block;
            width: 6px;
            height: 6px;
            border: solid black;
            border-width: 0 3px 3px 0;
            transform: rotate(-45deg);
            border-radius: 0px;
        }

        .attachmentContainer .caret-down {
            transform: rotate(45deg) !important;
        }

        .attachmentContainer .hrm-version-toggle {
            min-width: 24px;
            min-height: 24px;
        }
    </style>


</head>
<body>
<form id="attachDocumentsForm"
      data-start="documentManager.attachDocument"
      data-context-path="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"
      data-unavailable-attachment="${carlos:forHtmlAttribute(unavailableAttachment)}"
      data-unavailable-lab="${carlos:forHtmlAttribute(pageScope.unavailableLab)}"
      data-lbl-failed-content-resources="${carlos:forHtmlAttribute(lblFailedContentResources)}"
      data-lbl-excluded-content-elements="${carlos:forHtmlAttribute(lblExcludedContentElements)}"
      data-lbl-signature-missing="${carlos:forHtmlAttribute(lblSignatureMissing)}"
      data-lbl-provider-stamp-missing="${carlos:forHtmlAttribute(lblProviderStampMissing)}"
      data-lbl-timer-compatibility-failure="${carlos:forHtmlAttribute(lblTimerCompatibilityFailure)}"
      data-lbl-severe-console-errors="${carlos:forHtmlAttribute(lblSevereConsoleErrors)}"
      data-lbl-severe-console-error-details="${carlos:forHtmlAttribute(lblSevereConsoleErrorDetails)}"
      data-lbl-severe-console-errors-more="${carlos:forHtmlAttribute(lblSevereConsoleErrorsMore)}"
      data-lbl-contained-interactions="${carlos:forHtmlAttribute(lblContainedInteractions)}"
      data-lbl-decorative-excluded-elements="${carlos:forHtmlAttribute(lblDecorativeExcludedElements)}"
      data-lbl-stabilization-capped="${carlos:forHtmlAttribute(lblStabilizationCapped)}"
      data-lbl-lab-decision-support-stubbed="${carlos:forHtmlAttribute(lblLabDecisionSupportStubbed)}"
      data-lbl-yes="${carlos:forHtmlAttribute(lblYes)}"
      data-lbl-no="${carlos:forHtmlAttribute(lblNo)}"
      data-msg-preview-failed="${carlos:forHtmlAttribute(msgPreviewFailed)}"
      data-msg-confirm-approve="${carlos:forHtmlAttribute(msgConfirmApprove)}"
      data-msg-advisory-script-errors="${carlos:forHtmlAttribute(msgAdvisoryScriptErrors)}">
    <%-- Scripts placed in body so functions are available when loaded via jQuery .load() into a parent page --%>
    <carlos:script src="/js/carlosPage.js"/>
    <carlos:script src="/js/document-preview-retry.js"/>
    <carlos:script src="/js/documentManager/attachDocument.js"/>
    <div class="attachmentContainer">
        <div class="attachmentList">
            <table id="attachDocumentsPanel">
                <c:if test="${not empty allEForms}">
                    <tr>
                        <td><h2><fmt:message key="encounter.oscarConsultationRequest.AttachDocPopup.eFormsExcludingAttachments"/></h2></td>
                    </tr>
                    <tr>
                        <td>
                            <ul id="eFormList" style="list-style-type: none;padding:0;">
                                <li class="selectAllHeading ${allEForms.size() > 5 ? 'flex' : ''}">
                                    <input id="selectAllEForms" type="checkbox"
                                           data-on-click="documentManager.attachDocument.toggleSelectAll"
                                           data-prefix="eForm_" value="eForm_check"
                                           title="Select/un-select all eForms."
                                           <c:if test="${attachmentSelectionDisabled}">disabled="disabled"</c:if>/>
                                    <label for="selectAllEForms"><fmt:message key="encounter.oscarConsultationRequest.AttachDocPopup.selectAll"/></label>
                                    <fmt:message var="showMoreEFormsLabel" key="encounter.oscarConsultationRequest.AttachDocPopup.showMoreEForms">
                                        <fmt:param value="${allEForms.size() - 5}"/>
                                    </fmt:message>
                                    <button class="show-all-button ${allEForms.size() > 5 ? '' : 'd-none'}" type="button"
                                            data-on-click="documentManager.attachDocument.showAll"
                                            data-attachment-type="eForm"><carlos:encode value="${showMoreEFormsLabel}"/></button>
                                </li>
                                <c:forEach items="${allEForms}" var="eForm" varStatus="loop">
                                    <c:set var="eFormPreview">previewEForm?eFormId=${carlos:forUriComponent(eForm.id)}&demographicNo=${carlos:forUriComponent(demographicNo)}</c:set>
                                    <li class="eForm ${loop.index > 4 ? 'd-none' : ''}">
                                        <c:set var="eFormDisplayName" value="${empty eForm.subject ? eForm.formName : eForm.subject}"/>
                                        <input class="eForm_check" type="checkbox" name="eFormNo"
                                               id="eFormNo${carlos:forHtmlAttribute(eForm.id)}"
                                               value="${carlos:forHtmlAttribute(eForm.id)}"
                                               title="${carlos:forHtmlAttribute(eForm.formName)}"
                                               <c:if test="${attachmentSelectionDisabled}">disabled="disabled"</c:if>/>
                                        <label for="eFormNo${carlos:forHtmlAttribute(eForm.id)}">
                                            ${carlos:forHtml(eFormDisplayName)} ${carlos:forHtml(eForm.getFormDate())}
                                        </label>
                                        <button class="preview-button" type="button"
                                                title="${carlos:forHtmlAttribute(previewAction)}"
                                                data-on-click="documentManager.attachDocument.preview"
                                                data-attachment-name="EFORM"
                                                data-attachment-id="${carlos:forHtmlAttribute(eForm.id)}"
                                                data-preview-url="${carlos:forHtmlAttribute(eFormPreview)}">
                                            ${carlos:forHtmlContent(previewAction)}
                                        </button>
                                    </li>
                                </c:forEach>
                            </ul>
                        </td>
                    </tr>
                </c:if>

                <c:if test="${not empty allDocuments}">
                    <tr>
                        <td><h2><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.sectionDocuments"/></h2></td>
                    </tr>
                    <tr>
                        <td>
                            <ul id="documentList" style="list-style-type: none;padding:0px;">
                                <li class="selectAllHeading ${allDocuments.size() > 20 ? 'flex' : ''}">
                                    <input id="selectAllDocuments" type="checkbox"
                                           data-on-click="documentManager.attachDocument.toggleSelectAll"
                                           data-prefix="document_" value="document_check"
                                           title="Select/un-select all documents."
                                           <c:if test="${attachmentSelectionDisabled}">disabled="disabled"</c:if>/>
                                    <label for="selectAllDocuments"><fmt:message key="encounter.oscarConsultationRequest.AttachDocPopup.selectAll"/></label>
                                    <fmt:message var="showMoreDocumentsLabel" key="encounter.oscarConsultationRequest.AttachDocPopup.showMoreDocuments">
                                        <fmt:param value="${allDocuments.size() - 20}"/>
                                    </fmt:message>
                                    <button class="show-all-button ${allDocuments.size() > 20 ? '' : 'd-none'}" type="button"
                                            data-on-click="documentManager.attachDocument.showAll"
                                            data-attachment-type="doc"><carlos:encode value="${showMoreDocumentsLabel}"/></button>
                                </li>
                                <c:forEach items="${allDocuments}" var="document" varStatus="loop">
                                    <c:set var="documentPreview">previewStoredDocument?eDocId=${carlos:forUriComponent(document.docId)}&demographicNo=${carlos:forUriComponent(demographicNo)}</c:set>
                                    <li class="doc ${loop.index > 19 ? 'd-none' : ''}">
                                        <input class="document_check" type="checkbox" name="docNo"
                                               id="docNo${carlos:forHtmlAttribute(document.docId)}"
                                               value="${carlos:forHtmlAttribute(document.docId)}"
                                               title="${carlos:forHtmlAttribute(document.description)}"
                                               <c:if test="${attachmentSelectionDisabled}">disabled="disabled"</c:if>/>
                                        <label for="docNo${carlos:forHtmlAttribute(document.docId)}">${carlos:forHtml(document.description)} ${carlos:forHtml(document.observationDate)}</label>
                                        <button class="preview-button" type="button"
                                                title="${carlos:forHtmlAttribute(previewAction)}"
                                                data-on-click="documentManager.attachDocument.preview"
                                                data-attachment-name="DOC"
                                                data-attachment-id="${carlos:forHtmlAttribute(document.docId)}"
                                                data-preview-url="${carlos:forHtmlAttribute(documentPreview)}">
                                            ${carlos:forHtmlContent(previewAction)}
                                        </button>
                                    </li>
                                </c:forEach>
                            </ul>
                        </td>
                    </tr>
                </c:if>

                <c:if test="${not empty allLabsSortedByVersions}">
                    <tr>
                        <td><h2><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.sectionLabs"/></h2></td>
                    </tr>
                    <tr>
                        <td>
                            <ul id="labList" style="list-style-type: none;padding:0px;">
                                <li class="selectAllHeading ${allLabsSortedByVersions.size() > 20 ? 'flex' : ''}">
                                    <input id="selectAllLabs" type="checkbox"
                                           data-on-click="documentManager.attachDocument.toggleSelectAll"
                                           data-prefix="lab_" value="lab_check"
                                           title="Select/un-select all documents."
                                           <c:if test="${attachmentSelectionDisabled}">disabled="disabled"</c:if>/>
                                    <label for="selectAllLabs"><fmt:message key="encounter.oscarConsultationRequest.AttachDocPopup.selectAll"/></label>
                                    <fmt:message var="showMoreLabsLabel" key="encounter.oscarConsultationRequest.AttachDocPopup.showMoreLabs">
                                        <fmt:param value="${allLabsSortedByVersions.size() - 20}"/>
                                    </fmt:message>
                                    <button class="show-all-button ${allLabsSortedByVersions.size() > 20 ? '' : 'd-none'}" type="button"
                                            data-on-click="documentManager.attachDocument.showAll"
                                            data-attachment-type="lab"><carlos:encode value="${showMoreLabsLabel}"/></button>
                                </li>
                                <c:forEach items="${allLabsSortedByVersions}" var="lab" varStatus="loop">
                                    <c:set var="labName" value="${fn:substring(lab.labName, 0, 30)}"/>
                                    <c:set var="totalVersions" value="${fn:length(lab.labVersionIds)}"/>
                                    <c:set var="labPreview">previewLabReport?labType=${carlos:forUriComponent(lab.labType)}&segmentId=${carlos:forUriComponent(lab.segmentID)}&demographicNo=${carlos:forUriComponent(demographicNo)}</c:set>
                                    <li class="lab ${loop.index > 19 ? 'd-none' : ''}">
                                        <%-- Lab ids are only unique within their source, so the DOM id carries the
                                             source too (labNoHL7123); the submitted value stays the bare segment id. --%>
                                        <input class="lab_check" type="checkbox" name="labNo"
                                               id="labNo${carlos:forHtmlAttribute(lab.labType)}${carlos:forHtmlAttribute(lab.segmentID)}"
                                               value="${carlos:forHtmlAttribute(lab.segmentID)}"
                                               data-lab-type="${carlos:forHtmlAttribute(lab.labType)}"
                                               title="${carlos:forHtmlAttribute(labName)}"
                                               <c:if test="${attachmentSelectionDisabled}">disabled="disabled"</c:if>/>
                                        <label for="labNo${carlos:forHtmlAttribute(lab.labType)}${carlos:forHtmlAttribute(lab.segmentID)}"
                                               title="${carlos:forHtmlAttribute(labName)}">
                                            ${carlos:forHtml(labName)} (${carlos:forHtml(lab.labType)}:${carlos:forHtml(lab.segmentID)})&nbsp;
                                        </label>
                                        <label for="labNo${carlos:forHtmlAttribute(lab.labType)}${carlos:forHtmlAttribute(lab.segmentID)}"
                                               class="lab-date">${carlos:forHtml(lab.labDateFormated)}</label>
                                        <c:if test="${not empty lab.labVersionIds}">
                                            &nbsp;<i class="collapse-arrow" data-on-click="documentManager.attachDocument.toggleVersions"></i>&nbsp;
                                        </c:if>
                                        <button class="preview-button" type="button"
                                                title="${carlos:forHtmlAttribute(previewAction)}"
                                                data-on-click="documentManager.attachDocument.preview"
                                                data-attachment-name="LAB"
                                                data-attachment-id="${carlos:forHtmlAttribute(lab.labType)}:${carlos:forHtmlAttribute(lab.segmentID)}"
                                                data-preview-url="${carlos:forHtmlAttribute(labPreview)}">
                                            ${carlos:forHtmlContent(previewAction)}
                                        </button>
                                        <ul class="collapsible-content" style="list-style-type: none;padding:0px;">
                                            <c:forEach items="${lab.labVersionIds}" var="version" varStatus="versionLoop">
                                                <c:set var="labVersionPreview">previewLabReport?labType=${carlos:forUriComponent(lab.labType)}&segmentId=${carlos:forUriComponent(version.key)}&demographicNo=${carlos:forUriComponent(demographicNo)}</c:set>
                                                <c:set var="versionNumber" value="${totalVersions - versionLoop.index}"/>
                                                <li>
                                                    <input class="lab_check"
                                                           data-version="${carlos:forHtmlAttribute(versionNumber)}"
                                                           data-lab-type="${carlos:forHtmlAttribute(lab.labType)}"
                                                           type="checkbox" name="labNo"
                                                           id="labNo${carlos:forHtmlAttribute(lab.labType)}${carlos:forHtmlAttribute(version.key)}"
                                                           value="${carlos:forHtmlAttribute(version.key)}"
                                                           title="v${carlos:forHtmlAttribute(versionNumber)} ${carlos:forHtmlAttribute(labName)}"
                                                           <c:if test="${attachmentSelectionDisabled}">disabled="disabled"</c:if>/>
                                                    <em>
                                                        <fmt:message var="earlierVersionOfLabel" key="encounter.oscarConsultationRequest.AttachDocPopup.earlierVersionOf">
                                                            <fmt:param value="${versionNumber}"/>
                                                            <fmt:param value="${totalVersions + 1}"/>
                                                        </fmt:message>
                                                        <label for="labNo${carlos:forHtmlAttribute(lab.labType)}${carlos:forHtmlAttribute(version.key)}"
                                                               title="v${carlos:forHtmlAttribute(versionNumber)} ${carlos:forHtmlAttribute(labName)}">
                                                            <carlos:encode value="${earlierVersionOfLabel}"/> (${carlos:forHtml(lab.labType)}:${carlos:forHtml(version.key)})&nbsp;
                                                        </label>
                                                        <label for="labNo${carlos:forHtmlAttribute(lab.labType)}${carlos:forHtmlAttribute(version.key)}"
                                                               class="lab-date">(${carlos:forHtml(version.value)})</label>
                                                    </em>
                                                    <button class="preview-button" type="button"
                                                            title="${carlos:forHtmlAttribute(previewAction)}"
                                                            data-on-click="documentManager.attachDocument.preview"
                                                            data-attachment-name="LAB"
                                                            data-attachment-id="${carlos:forHtmlAttribute(lab.labType)}:${carlos:forHtmlAttribute(version.key)}"
                                                            data-preview-url="${carlos:forHtmlAttribute(labVersionPreview)}">
                                                        ${carlos:forHtmlContent(previewAction)}
                                                    </button>
                                                </li>
                                            </c:forEach>
                                        </ul>
                                    </li>
                                </c:forEach>
                            </ul>
                        </td>
                    </tr>
                </c:if>

                <c:if test="${not empty allHRMDocuments}">
                    <tr>
                        <td><h2><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.sectionHRM"/></h2></td>
                    </tr>
                    <tr>
                        <td>
                            <ul id="hrmList" style="list-style-type: none;padding:0;">
                                <li class="selectAllHeading ${allHRMDocuments.size() > 20 ? 'flex' : ''}">
                                    <input id="selectAllHRMS" type="checkbox"
                                           data-on-click="documentManager.attachDocument.toggleSelectAll"
                                           data-prefix="hrm_" value="hrm_check"
                                           title="Select/un-select all HRM documents."
                                           <c:if test="${attachmentSelectionDisabled}">disabled="disabled"</c:if>/>
                                    <label for="selectAllHRMS"><fmt:message key="encounter.oscarConsultationRequest.AttachDocPopup.selectAll"/></label>
                                    <fmt:message var="showMoreHrmLabel" key="encounter.oscarConsultationRequest.AttachDocPopup.showMoreHRM">
                                        <fmt:param value="${allHRMDocuments.size() - 20}"/>
                                    </fmt:message>
                                    <button class="show-all-button ${allHRMDocuments.size() > 20 ? '' : 'd-none'}" type="button"
                                            data-on-click="documentManager.attachDocument.showAll"
                                            data-attachment-type="hrm"><carlos:encode value="${showMoreHrmLabel}"/></button>
                                </li>
                                <c:forEach items="${allHRMDocuments}" var="hrm" varStatus="loop">
                                    <c:set var="hrmPreview">previewHrmReport?hrmId=${carlos:forUriComponent(hrm['id'])}&demographicNo=${carlos:forUriComponent(demographicNo)}</c:set>
                                    <li class="hrm ${loop.index > 19 ? 'd-none' : ''}">
                                        <input class="hrm_check" type="checkbox" name="hrmNo"
                                               id="hrmNo${carlos:forHtmlAttribute(hrm['id'])}"
                                               value="${carlos:forHtmlAttribute(hrm['id'])}"
                                               title="${carlos:forHtmlAttribute(hrm['name'])}"
                                               <c:if test="${attachmentSelectionDisabled}">disabled="disabled"</c:if>/>
                                        <label for="hrmNo${carlos:forHtmlAttribute(hrm['id'])}">
                                            ${carlos:forHtml(hrm['name'])} ${carlos:forHtml(hrm['report_date'])}
                                        </label>
                                        <%-- Keep prior versions grouped under their report so existing delegates
                                             can be pre-checked and removed without silently changing attachments. --%>
                                        <c:if test="${not empty hrm['duplicateLabIds']}">
                                            <button class="preview-button hrm-version-toggle" type="button"
                                                    data-on-click="documentManager.attachDocument.toggleVersions"
                                                    aria-label="${carlos:forHtmlAttribute(hrmVersionsLabel)}" aria-expanded="false"
                                                    aria-controls="hrmVersions${carlos:forHtmlAttribute(hrm['id'])}"><i class="collapse-arrow" aria-hidden="true"></i></button>
                                        </c:if>
                                        <button class="preview-button" type="button"
                                                title="${carlos:forHtmlAttribute(previewAction)}"
                                                data-on-click="documentManager.attachDocument.preview"
                                                data-attachment-name="HRM"
                                                data-attachment-id="${carlos:forHtmlAttribute(hrm['id'])}"
                                                data-preview-url="${carlos:forHtmlAttribute(hrmPreview)}">
                                            ${carlos:forHtmlContent(previewAction)}
                                        </button>
                                        <c:if test="${not empty hrm['duplicateLabIds']}">
                                            <ul id="hrmVersions${carlos:forHtmlAttribute(hrm['id'])}" class="collapsible-content" style="list-style-type: none;padding:0;">
                                                <c:forEach items="${hrm['versions']}" var="hrmVersion">
                                                    <c:set var="hrmVersionId" value="${hrmVersion.id}"/>
                                                    <c:set var="hrmVersionLabel" value="${hrmVersion.label}"/>
                                                    <c:set var="hrmVersionPreview">previewHrmReport?hrmId=${carlos:forUriComponent(hrmVersionId)}&demographicNo=${carlos:forUriComponent(demographicNo)}</c:set>
                                                    <li>
                                                        <input class="hrm_check" type="checkbox" name="hrmNo"
                                                               id="hrmNo${carlos:forHtmlAttribute(hrmVersionId)}"
                                                               value="${carlos:forHtmlAttribute(hrmVersionId)}" data-version="true"
                                                               title="${carlos:forHtmlAttribute(hrmVersionLabel)} ${carlos:forHtmlAttribute(hrm['name'])}"
                                                               <c:if test="${attachmentSelectionDisabled}">disabled="disabled"</c:if>/>
                                                        <label for="hrmNo${carlos:forHtmlAttribute(hrmVersionId)}">${carlos:forHtmlContent(hrmVersionLabel)}</label>
                                                        <button class="preview-button" type="button"
                                                                title="${carlos:forHtmlAttribute(previewAction)}"
                                                                data-on-click="documentManager.attachDocument.preview"
                                                                data-attachment-name="HRM"
                                                                data-attachment-id="${carlos:forHtmlAttribute(hrmVersionId)}"
                                                                data-preview-url="${carlos:forHtmlAttribute(hrmVersionPreview)}">${carlos:forHtmlContent(previewAction)}</button>
                                                    </li>
                                                </c:forEach>
                                            </ul>
                                        </c:if>
                                    </li>
                                </c:forEach>
                            </ul>
                        </td>
                    </tr>
                </c:if>

                <c:if test="${not empty allForms or not empty formsUnavailableWarning}">
                    <tr>
                        <td><h2><fmt:message key="encounter.oscarConsultationRequest.AttachDocPopup.formsCurrentOnly"/></h2></td>
                    </tr>
                    <c:if test="${not empty formsUnavailableWarning}">
                        <tr>
                            <td>
                                <div class="alert alert-warning" role="alert">
                                    <carlos:encode value="${formsUnavailableWarning}"/>
                                </div>
                            </td>
                        </tr>
                    </c:if>
                    <c:if test="${not empty allForms}">
                    <tr>
                        <td>
                            <ul id="formList" style="list-style-type: none;padding:0;">
                                <li class="selectAllHeading ${allForms.size() > 20 ? 'flex' : ''}">
                                    <input id="selectAllForms" type="checkbox"
                                           data-on-click="documentManager.attachDocument.toggleSelectAll"
                                           data-prefix="form_" value="form_check"
                                           title="Select/un-select all forms."
                                           <c:if test="${attachmentSelectionDisabled}">disabled="disabled"</c:if>/>
                                    <label for="selectAllForms"><fmt:message key="encounter.oscarConsultationRequest.AttachDocPopup.selectAll"/></label>
                                    <fmt:message var="showMoreFormsLabel" key="encounter.oscarConsultationRequest.AttachDocPopup.showMoreForms">
                                        <fmt:param value="${allForms.size() - 20}"/>
                                    </fmt:message>
                                    <button class="show-all-button ${allForms.size() > 20 ? '' : 'd-none'}" type="button"
                                            data-on-click="documentManager.attachDocument.showAll"
                                            data-attachment-type="form"><carlos:encode value="${showMoreFormsLabel}"/></button>
                                </li>
                                <c:forEach items="${allForms}" var="form" varStatus="loop">
                                    <c:set var="formPreview">previewEncounterForm?formId=${carlos:forUriComponent(form.formId)}&formName=${carlos:forUriComponent(form.formName)}&demographicNo=${carlos:forUriComponent(demographicNo)}</c:set>
                                    <li class="form ${loop.index > 19 ? 'd-none' : ''}">
                                        <input class="form_check" type="checkbox" name="formNo"
                                               id="formNo${carlos:forHtmlAttribute(form.formId)}"
                                               value="${carlos:forHtmlAttribute(form.formId)}"
                                               title="${carlos:forHtmlAttribute(form.formName)}"
                                               <c:if test="${attachmentSelectionDisabled}">disabled="disabled"</c:if>/>
                                        <label for="formNo${carlos:forHtmlAttribute(form.formId)}">
                                            ${carlos:forHtml(form.formName)} ${carlos:forHtml(form.getEdited())}
                                        </label>
                                        <button class="preview-button" type="button"
                                                title="${carlos:forHtmlAttribute(previewAction)}"
                                                data-on-click="documentManager.attachDocument.preview"
                                                data-attachment-name="FORM"
                                                data-attachment-id="${carlos:forHtmlAttribute(form.formId)}"
                                                data-preview-url="${carlos:forHtmlAttribute(formPreview)}">
                                            ${carlos:forHtmlContent(previewAction)}
                                        </button>
                                    </li>
                                </c:forEach>
                            </ul>
                        </td>
                    </tr>
                    </c:if>
                </c:if>
            </table>
        </div>

        <div id="pdfPreview" class="preview-pane">
            <%-- iframe, not <object>: the eForm pages harden with CSP object-src 'none', which
                 silently blocked <object>-based PDF previews. Iframes are governed by frame-src,
                 which those pages open to 'self' and blob: for exactly this preview. --%>
            <div id="preview-advisory" class="preview-advisory d-none" role="status"></div>
            <fmt:message key="eform.preview.msgRenderBusy" var="previewBusyText"/>
            <fmt:message key="document.preview.btnCancel" var="previewCancelText"/>
            <fmt:message key="document.preview.frameTitle" var="previewFrameTitle"/>
            <div id="preview-waiting" class="preview-advisory d-none" role="status">
                <span id="preview-waiting-text"><carlos:encode value="${previewBusyText}"/></span>
                <button type="button" data-on-click="documentManager.attachDocument.cancelPreview"><carlos:encode value="${previewCancelText}"/></button>
            </div>
            <iframe id="pdfObject" class="d-none" title="${carlos:forHtmlAttribute(previewFrameTitle)}"></iframe>
            <div id="preview-filler" class="preview-filler">
                <fmt:message key="encounter.oscarConsultationRequest.AttachDocPopup.clickAnyItemToPreview"/>
            </div>
        </div>
    </div>
</form>
</body>
</html>

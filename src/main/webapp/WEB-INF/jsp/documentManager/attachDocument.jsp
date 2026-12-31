<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    Modified by CARLOS Contributors in 2026 for consultation document grouping.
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






<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    String attachmentSecurityObjectRequest = (String) request.getAttribute("attachmentSecurityObject");
    // The picker is shared by consultation requests, eForms and ticklers; each host route sets
    // the object its own users hold. Anything else falls back to the consultation gate, so a
    // caller cannot pick a weaker object than the ones the routes vouch for.
    String attachmentSecurityObject = "_con";
    if ("_eform".equals(attachmentSecurityObjectRequest) || "_tickler".equals(attachmentSecurityObjectRequest)) {
        attachmentSecurityObject = attachmentSecurityObjectRequest;
    }
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="<%=attachmentSecurityObject%>" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=" + attachmentSecurityObject);%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%-- The server's busy message (DocumentPreview2Action) replaces the preview's first busy line. Both use the locale
     LocaleUtils picks, so an unusual Accept-Language cannot switch the notice's language part way through. --%>
<fmt:setLocale value="<%= io.github.carlos_emr.carlos.utility.LocaleUtils.resolveBundleLocale(request) %>"/>
<fmt:setBundle basename="oscarResources"/>
<fmt:message var="previewAction" key="encounter.oscarConsultationRequest.AttachDocPopup.previewAction"/>
<fmt:message var="hrmVersionsLabel" key="encounter.oscarConsultationRequest.AttachDocPopup.earlierVersions"/>
<%-- Completeness-report category labels, shared with EFormRenderMissingContent.jsp and
     fax/EFormMissingContent.jsp so the nine categories cannot drift between surfaces. Resolved into
     vars here because they are consumed inside a JavaScript string literal further down. --%>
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

<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<c:set var="attachmentSelectionDisabled" value="${canManageAttachments ne true}"/>
<fmt:message var="unavailableAttachment" key="eform.attachment.unavailable"/>
<c:if test="${requestScope.canReadLabs eq true}">
    <fmt:message var="unavailableLab" key="eform.attachment.unavailableLab"/>
</c:if>

<!DOCTYPE html >
<html>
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

        #documentList h3 {
            margin: 0;
            padding: 6px 0 2px;
            font-weight: bold;
            overflow-wrap: anywhere;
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
<form id="attachDocumentsForm" data-unavailable-attachment="${carlos:forHtmlAttribute(unavailableAttachment)}"
      data-unavailable-lab="${carlos:forHtmlAttribute(pageScope.unavailableLab)}">
    <%-- Script placed in body so functions are available when loaded via jQuery .load() into a parent page --%>
    <script src="${pageContext.request.contextPath}/js/document-preview-retry.js"></script>
    <script type="text/javascript">
        if (typeof attachmentPreviewController !== 'undefined') {
            attachmentPreviewController.cancel();
        }
        var attachmentPreviewController = (function (owner) {
            return CarlosDocumentPreviewRetry.create({
                beforeStart: function () {
                    // Cached previews return before starting a request. For a new render, clear
                    // the old document before a busy response releases the blocking spinner.
                    previewBlobUrl = CarlosDocumentPreviewRetry.clearDisplay(
                        document, URL.revokeObjectURL.bind(URL), previewBlobUrl);
                },
                send: function (parameters, callbacks) {
                    return jQuery.ajax({
                        type: 'POST',
                        url: "${pageContext.request.contextPath}/previewDocs",
                        data: parameters,
                        dataType: 'json',
                        success: callbacks.success,
                        error: callbacks.error
                    });
                },
                isCurrent: function () {
                    return owner.isConnected && jQuery(owner).is(':visible');
                }
            });
        }(document.getElementById('attachDocumentsForm')));

        function cancelAttachmentPreview() {
            attachmentPreviewController.cancel();
            HideSpin();
            var waiting = document.getElementById('preview-waiting');
            if (waiting) waiting.classList.add('d-none');
        }

        // This fragment is reloaded into both jQuery UI and Bootstrap dialogs. Namespace and
        // replace handlers so reopening does not accumulate listeners or retain old controllers.
        jQuery(document).off('.carlosDocumentPreview').on(
            'dialogclose.carlosDocumentPreview hidden.bs.modal.carlosDocumentPreview',
            function (event) {
                var owner = document.getElementById('attachDocumentsForm');
                if (owner && event.target.contains(owner)) cancelAttachmentPreview();
            });
        jQuery(window).off('pagehide.carlosDocumentPreview').on(
            'pagehide.carlosDocumentPreview', cancelAttachmentPreview);

        function toggleLabVersionList(collapseBtn) {
            var arrow = jQuery(collapseBtn).is('button') ? jQuery(collapseBtn).find('.collapse-arrow') : jQuery(collapseBtn);
            arrow.toggleClass('caret-down');
            arrow.closest('li').children('.collapsible-content').slideToggle(100);
            arrow.closest('li').children('.hrm-version-toggle').attr('aria-expanded', String(arrow.hasClass('caret-down')));
        }

        function expandLabVersionList(collapseBtn) {
            var arrow = jQuery(collapseBtn).is('button') ? jQuery(collapseBtn).find('.collapse-arrow') : jQuery(collapseBtn);
            arrow.addClass('caret-down');
            arrow.closest('li').children('.collapsible-content').slideDown(100);
            arrow.closest('li').children('.hrm-version-toggle').attr('aria-expanded', 'true');
        }

        if (typeof pdfCache == 'undefined') {
            var pdfCache = []; //because this is a global variable, only redeclare it if it doesn't exist. This is relevant when opening the attachment window multiple times in sequence
        }

        function toggleSelectAll(element, startClassName) {
            var checked = jQuery(element).prop("checked");
            // Selecting every report must not add its older HRM versions as extra attachments.
            var currentVersionsOnly = startClassName === 'hrm_' && checked ? ':not([data-version])' : '';
            jQuery("[class^='" + startClassName + "']:not(input[disabled='disabled'])" + currentVersionsOnly).prop('checked', checked);
        }

        // advisoryIssues is cached with the PDF: a re-preview is served from here without another
        // request, so storing only the bytes would silently drop the "this form reported a script
        // error" notice the second time the same document is opened.
        function addPdfAttachment(attachmentName, attachmentId, base64Data, advisoryIssues) {
            const newAttachment = {
                attachmentName,
                attachmentId,
                base64Data,
                advisoryIssues
            };
            pdfCache.push(newAttachment);
        }

        function getPdfAttachment(attachmentName, attachmentId) {
            const foundAttachment = pdfCache.find(
                attachment =>
                    attachment.attachmentName === attachmentName &&
                    attachment.attachmentId === attachmentId
            );

            return foundAttachment ? foundAttachment : null;
        }

        // var + typeof guard (not a top-level `let`): this script is re-evaluated in the parent
        // page's global scope every time the attach dialog is reopened via jQuery .load(), and a
        // re-declared top-level `let`/`const` throws a SyntaxError that discards the whole block.
        // Same idiom the pdfCache global above uses; preserving the value across reopens also lets a
        // prior blob URL still be revoked.
        if (typeof previewBlobUrl === 'undefined') {
            var previewBlobUrl = null;
        }

        function showPDF(base64Data) {
            if (!base64Data) {
                showError();
                return;
            }

            const previewFiller = document.getElementById('preview-filler');
            previewFiller.classList.add('d-none');
            // Render via a blob: URL in the iframe. A data:application/pdf <object> was silently
            // blocked by the eForm pages' CSP (object-src 'none'); iframes fall under frame-src,
            // which those pages permit for blob:. The blob also avoids giant data: URLs. Revoke the
            // previous preview's URL so repeated previews do not leak object URLs.
            // atob() throws InvalidCharacterError on corrupt/truncated base64; without this guard the
            // throw escapes after the spinner is already in its locked state, leaving an
            // undismissable full-screen overlay with no message. Route the failure to showError,
            // which restores the spinner and tells the user.
            let previewUrl;
            try {
                const bytes = Uint8Array.from(atob(base64Data), (c) => c.charCodeAt(0));
                const blob = new Blob([bytes], { type: 'application/pdf' });
                previewUrl = URL.createObjectURL(blob);
            } catch (e) {
                previewFiller.classList.remove('d-none');
                showError("The preview data could not be decoded.");
                return;
            }
            if (previewBlobUrl) {
                URL.revokeObjectURL(previewBlobUrl);
            }
            previewBlobUrl = previewUrl;
            const pdfFrame = document.getElementById('pdfObject');
            pdfFrame.classList.remove('d-none');
            pdfFrame.src = previewBlobUrl;
            HideSpin();
        }

        // Advisory conditions never withhold the document, so this is a banner rather than the
        // confirm() dialog the blocking path uses. Cleared on every preview so a clean render does
        // not inherit the previous document's notice.
        function showAdvisory(advisoryIssues) {
            const advisory = document.getElementById('preview-advisory');
            if (!advisory) {
                return;
            }
            const count = Number(advisoryIssues) || 0;
            if (count < 1) {
                advisory.classList.add('d-none');
                advisory.textContent = '';
                return;
            }
            // textContent, not innerHTML: the count is server-generated, but this element sits in a
            // page that renders clinical documents and must never become an HTML sink.
            // The bundle text names the count after a colon, so it needs no plural forms.
            advisory.textContent = "${carlos:forJavaScript(msgAdvisoryScriptErrors)}".replace("{0}", count);
            advisory.classList.remove('d-none');
        }

        function showError(errorMessage) {
            if (errorMessage) {
                alert("${carlos:forJavaScript(msgPreviewFailed)}\n\n" + errorMessage);
            } else {
                alert("${carlos:forJavaScript(msgPreviewFailed)}");
            }
            HideSpin();
        }

        function getPdf(attachmentName, attachmentId, parameters) {
            cancelAttachmentPreview();
            // Please include "<%=request.getContextPath()%>/WEB-INF/jsp/includes/spinner.jspf" into the parent page to control the visibility of the spinner (show/hide).
            ShowSpin(true);
            const cached = getPdfAttachment(attachmentName, attachmentId);
            if (cached !== null) {
                showPDF(cached.base64Data);
                showAdvisory(cached.advisoryIssues);
                return;
            }

            attachmentPreviewController.start(parameters, {
                waiting: function (message) {
                    // Release the blocking spinner so waiting remains cancellable. The next
                    // admitted request keeps this notice visible until its PDF actually arrives.
                    HideSpin();
                    // The server's busy message is already in the viewer's language; set as text only.
                    if (typeof message === 'string' && message.trim() !== '') {
                        document.getElementById('preview-waiting-text').textContent = message;
                    }
                    document.getElementById('preview-waiting').classList.remove('d-none');
                },
                success: function (data, currentParameters) {
                    document.getElementById('preview-waiting').classList.add('d-none');
                    if (data.base64Data) {
                        addPdfAttachment(attachmentName, attachmentId, data.base64Data, data.advisoryIssues);
                        showPDF(data.base64Data);
                        showAdvisory(data.advisoryIssues);
                    } else if (data.missingContent) {
                        HideSpin();
                        // Every category EFormRenderCompletenessReport carries must appear here.
                        // The approval digest binds to the COMPLETE issue set, so omitting a
                        // category asks the clinician to approve issues they were never shown.
                        //
                        // Labels come from the SAME eform.renderIssue.* keys the two JSP surfaces use.
                        // They were previously duplicated as hardcoded English in three files and could
                        // drift independently; one key per category means all three move together, and
                        // this dialog stops being English-only. forJavaScript, not forHtmlContent:
                        // these are interpolated into a JS string literal.
                        // Yes/no values are words, not raw true/false (#6162).
                        const yesNo = function (value) {
                            return value ? "${carlos:forJavaScript(lblYes)}" : "${carlos:forJavaScript(lblNo)}";
                        };
                        const details = "\n\n${carlos:forJavaScript(lblFailedContentResources)}: " + data.failedContentResources
                            + "\n${carlos:forJavaScript(lblExcludedContentElements)}: " + data.excludedContentElements
                            + "\n${carlos:forJavaScript(lblSignatureMissing)}: " + yesNo(data.signatureMissing)
                            + "\n${carlos:forJavaScript(lblProviderStampMissing)}: " + yesNo(data.providerStampMissing)
                            + "\n${carlos:forJavaScript(lblTimerCompatibilityFailure)}: " + yesNo(data.timerCompatibilityFailure)
                            + "\n${carlos:forJavaScript(lblSevereConsoleErrors)}: " + data.severeConsoleErrors
                            + "\n${carlos:forJavaScript(lblContainedInteractions)}: " + data.containedInteractions
                            + "\n${carlos:forJavaScript(lblDecorativeExcludedElements)}: " + data.decorativeExcludedElements
                            + "\n${carlos:forJavaScript(lblStabilizationCapped)}: " + yesNo(data.stabilizationCapped)
                            + "\n${carlos:forJavaScript(lblLabDecisionSupportStubbed)}: " + yesNo(data.labDecisionSupportStubbed);
                        // PHI-safe per-error descriptions (script error type + source location only)
                        // so the clinician can judge the errors before approving the override.
                        let severeConsoleDetailText = "";
                        if (Array.isArray(data.severeConsoleErrorDetails) && data.severeConsoleErrorDetails.length) {
                            severeConsoleDetailText = "\n${carlos:forJavaScript(lblSevereConsoleErrorDetails)}:";
                            data.severeConsoleErrorDetails.forEach(function (severeConsoleErrorDetail) {
                                severeConsoleDetailText += "\n  \u2022 " + severeConsoleErrorDetail;
                            });
                            // The detail list is deduplicated and capped (10 mirrors the renderer's
                            // MAX_CONSOLE_DETAILS). Show the overflow only when the cap actually
                            // truncated the list — below the cap, a higher count means repeats of the
                            // shown lines, not hidden distinct errors.
                            var severeConsoleErrorsMore =
                                Number(data.severeConsoleErrors) - data.severeConsoleErrorDetails.length;
                            if (data.severeConsoleErrorDetails.length >= 10 && severeConsoleErrorsMore > 0) {
                                severeConsoleDetailText += "\n  \u2022 "
                                    + "${carlos:forJavaScript(lblSevereConsoleErrorsMore)}".replace("{0}", severeConsoleErrorsMore);
                            }
                        }
                        if (data.renderApproval
                                && confirm(data.errorMessage + details + severeConsoleDetailText + "\n\n${carlos:forJavaScript(msgConfirmApprove)}")) {
                            getPdf(attachmentName, attachmentId,
                                CarlosDocumentPreviewRetry.replaceApproval(currentParameters, data.renderApproval));
                        }
                    } else {
                        showError(data.errorMessage);
                    }
                },
                error: function (xhr, status, error) {
                    document.getElementById('preview-waiting').classList.add('d-none');
                    // A non-JSON response (typically a login redirect after session expiry) lands here.
                    // Give the actionable hint instead of the context-free generic message.
                    if (xhr.responseJSON && xhr.responseJSON.errorMessage) {
                        showError(xhr.responseJSON.errorMessage);
                    } else if (xhr.status === 0 || xhr.status === 401 || xhr.status === 403 || status === "parsererror") {
                        showError("Your session may have expired. Reload the page and sign in again.");
                    } else {
                        showError("");
                    }
                }
            });
        }

        function showAll(showButton, attachmentType) {
            let hiddenAttachments = document.getElementsByClassName(attachmentType);
            Array.from(hiddenAttachments).forEach(function (attachment) {
                attachment.classList.remove('d-none');
            });
            showButton.classList.add('d-none');
            showButton.parentNode.classList.remove('flex');
        }
    </script>
    <div class="attachmentContainer">
        <div class="attachmentList">
            <table id="attachDocumentsPanel">
                <c:if test="${not empty allEForms }">
                    <tr>
                        <td><h2><fmt:message key="encounter.oscarConsultationRequest.AttachDocPopup.eFormsExcludingAttachments"/></h2></td>
                    </tr>
                    <tr>
                        <td>
                            <ul id="eFormList" style="list-style-type: none;padding:0;">
                                <li class="selectAllHeading ${allEForms.size() > 5 ? 'flex' : ''}">
                                    <input id="selectAllEForms" type="checkbox"
                                           onclick="toggleSelectAll(this, 'eForm_');" value="eForm_check"
                                           title="Select/un-select all eForms."
                                           <c:if test="${attachmentSelectionDisabled}">disabled="disabled"</c:if>/>
                                     <label for="selectAllEForms"><fmt:message key="encounter.oscarConsultationRequest.AttachDocPopup.selectAll"/></label>
                                     <button class="show-all-button ${allEForms.size() > 5 ? '' : 'd-none'}" type="button"
                                             onclick="showAll(this, 'eForm')"><fmt:message key="encounter.oscarConsultationRequest.AttachDocPopup.showMoreEForms"><fmt:param value="${allEForms.size() - 5}"/></fmt:message>
                                     </button>
                                 </li>
                                 <c:forEach items="${ allEForms }" var="eForm" varStatus="loop">
                                     <c:set var="eFormPreviewParameters">method=renderEFormPDF&eFormId=${carlos:forUriComponent(eForm.id)}&demographicNo=${carlos:forUriComponent(demographicNo)}</c:set>
                                     <c:set var="eFormPreviewOnclick">getPdf('EFORM', '${carlos:forJavaScript(eForm.id)}', '${carlos:forJavaScript(eFormPreviewParameters)}')</c:set>
                                     <li class="eForm ${loop.index > 4 ? 'd-none' : ''}">
                                         <c:set var="eFormDisplayName" value="${empty eForm.subject ? eForm.formName : eForm.subject}"/>
                                         <input class="eForm_check" type="checkbox" name="eFormNo"
                                                id="eFormNo${ eForm.id }" value="${eForm.id}" title="${carlos:forHtmlAttribute(eForm.formName)}"
                                                <c:if test="${attachmentSelectionDisabled}">disabled="disabled"</c:if>/>
                                         <label for="eFormNo${eForm.id}">
                                             ${carlos:forHtml(eFormDisplayName)} ${carlos:forHtml(eForm.getFormDate())}
                                         </label>
                                         <button class="preview-button" type="button" title="${carlos:forHtmlAttribute(previewAction)}"
                                                 onclick="${carlos:forHtmlAttribute(eFormPreviewOnclick)}">
                                             ${carlos:forHtmlContent(previewAction)}
                                         </button>
                                     </li>
                                 </c:forEach>
                            </ul>
                        </td>
                    </tr>
                </c:if>

                <c:if test="${not empty allDocuments }">
                    <tr>
                        <td><h2><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.sectionDocuments"/></h2></td>
                    </tr>
                    <tr>
                        <td>
                            <ul id="documentList" style="list-style-type: none;padding:0px;">
                                <li class="selectAllHeading ${allDocuments.size() > 20 ? 'flex' : ''}">
                                    <input id="selectAllDocuments" type="checkbox"
                                           onclick="toggleSelectAll(this, 'document_');" value="document_check"
                                           title="Select/un-select all documents."
                                           <c:if test="${attachmentSelectionDisabled}">disabled="disabled"</c:if>/>
                                    <label for="selectAllDocuments"><fmt:message key="encounter.oscarConsultationRequest.AttachDocPopup.selectAll"/></label>
                                    <button class="show-all-button ${allDocuments.size() > 20 ? '' : 'd-none'}"
                                            type="button"
                                            onclick="showAll(this, 'doc')"><fmt:message key="encounter.oscarConsultationRequest.AttachDocPopup.showMoreDocuments"><fmt:param value="${allDocuments.size() - 20}"/></fmt:message>
                                    </button>
                                </li>
                                <%-- A flat picker has one unlabelled group. Count only documents toward Show More. --%>
                                <c:set var="groupedDocuments" value="${not empty requestScope.documentGroups}"/>
                                <fmt:message var="otherDocuments" key="encounter.LeftNavBar.docs.otherFolder"/>
                                <c:set var="groupOffset" value="${0}"/>
                                <c:forEach items="${groupedDocuments ? requestScope.documentGroups : {'': allDocuments}}" var="group">
                                    <c:forEach items="${group.value}" var="document" varStatus="loop">
                                        <c:set var="documentPreviewParameters">method=renderEDocPDF&eDocId=${carlos:forUriComponent(document.docId)}&demographicNo=${carlos:forUriComponent(demographicNo)}</c:set>
                                        <c:set var="documentPreviewOnclick">getPdf('DOC', '${carlos:forJavaScript(document.docId)}', '${carlos:forJavaScript(documentPreviewParameters)}')</c:set>
                                        <li class="doc ${groupOffset + loop.index >= 20 ? 'd-none' : ''}">
                                            <c:if test="${groupedDocuments and loop.first}">
                                                <h3>${carlos:forHtmlContent(empty group.key ? otherDocuments : group.key)}</h3>
                                            </c:if>
                                            <input class="document_check" type="checkbox" name="docNo"
                                                   id="docNo${document.docId}" value="${document.docId}"
                                                   title="${ carlos:forHtmlAttribute(document.description) }"
                                                   <c:if test="${attachmentSelectionDisabled}">disabled="disabled"</c:if>/>
                                            <label for="docNo${document.docId}">${carlos:forHtml(document.description)} ${carlos:forHtml(document.observationDate)}</label>
                                            <button class="preview-button" type="button" title="${carlos:forHtmlAttribute(previewAction)}"
                                                     onclick="${carlos:forHtmlAttribute(documentPreviewOnclick)}">
                                                ${carlos:forHtmlContent(previewAction)}
                                            </button>
                                        </li>
                                    </c:forEach>
                                    <c:set var="groupOffset" value="${groupOffset + fn:length(group.value)}"/>
                                </c:forEach>
                            </ul>
                        </td>
                    </tr>
                </c:if>

                <c:if test="${not empty allLabsSortedByVersions }">
                    <tr>
                        <td><h2><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.sectionLabs"/></h2></td>
                    </tr>
                    <tr>
                        <td>
                            <ul id="labList" style="list-style-type: none;padding:0px;">
                                <li class="selectAllHeading ${allLabsSortedByVersions.size() > 20 ? 'flex' : ''}">
                                    <input id="selectAllLabs" type="checkbox" onclick="toggleSelectAll(this, 'lab_');"
                                           value="lab_check" title="Select/un-select all documents."
                                           <c:if test="${attachmentSelectionDisabled}">disabled="disabled"</c:if>/>
                                    <label for="selectAllLabs"><fmt:message key="encounter.oscarConsultationRequest.AttachDocPopup.selectAll"/></label>
                                    <button class="show-all-button ${allLabsSortedByVersions.size() > 20 ? '' : 'd-none'}"
                                            type="button"
                                            onclick="showAll(this, 'lab')"><fmt:message key="encounter.oscarConsultationRequest.AttachDocPopup.showMoreLabs"><fmt:param value="${allLabsSortedByVersions.size() - 20}"/></fmt:message>
                                    </button>
                                </li>
                                <c:forEach items="${ allLabsSortedByVersions }" var="lab" varStatus="loop">
                                    <c:set var="labName" value="${fn:substring(lab.labName, 0, 30)}"/>
                                    <c:set var="totalVersions" value="${fn:length(lab.labVersionIds)}"/>
                                    <c:set var="labPreviewParameters">method=renderLabPDF&labType=${carlos:forUriComponent(lab.labType)}&segmentId=${carlos:forUriComponent(lab.segmentID)}&demographicNo=${carlos:forUriComponent(demographicNo)}</c:set>
                                    <c:set var="labPreviewOnclick">getPdf('LAB', '${carlos:forJavaScript(lab.labType)}:${carlos:forJavaScript(lab.segmentID)}', '${carlos:forJavaScript(labPreviewParameters)}')</c:set>
                                    <li class="lab ${loop.index > 19 ? 'd-none' : ''}">
                                        <%-- Lab ids are only unique within their source, so the DOM id carries the
                                             source too (labNoHL7123); the submitted value stays the bare segment id. --%>
                                        <input class="lab_check" type="checkbox" name="labNo"
                                               id="labNo${ lab.labType }${ lab.segmentID }" value="${lab.segmentID}"
                                               data-lab-type="${carlos:forHtmlAttribute(lab.labType)}"
                                               title="${carlos:forHtmlAttribute(labName)}"
                                               <c:if test="${attachmentSelectionDisabled}">disabled="disabled"</c:if>/>
                                        <label for="labNo${lab.labType}${lab.segmentID}" title="${carlos:forHtmlAttribute(labName)}">
                                            ${carlos:forHtml(labName)} (${carlos:forHtml(lab.labType)}:${carlos:forHtml(lab.segmentID)})&nbsp;
                                        </label>
                                        <label for="labNo${lab.labType}${lab.segmentID}"
                                               class="lab-date">${lab.labDateFormated}</label>
                                        <c:if test="${not empty lab.labVersionIds}">
                                            &nbsp;<i class="collapse-arrow" onclick="toggleLabVersionList(this)"></i>&nbsp;
                                        </c:if>
                                        <button class="preview-button" type="button" title="${carlos:forHtmlAttribute(previewAction)}"
                                                 onclick="${carlos:forHtmlAttribute(labPreviewOnclick)}">
                                            ${carlos:forHtmlContent(previewAction)}
                                        </button>
                                        <ul class="collapsible-content" style="list-style-type: none;padding:0px;">
                                            <c:forEach items="${ lab.labVersionIds }" var="version"
                                                       varStatus="versionLoop">
                                                <c:set var="labVersionPreviewParameters">method=renderLabPDF&labType=${carlos:forUriComponent(lab.labType)}&segmentId=${carlos:forUriComponent(version.key)}&demographicNo=${carlos:forUriComponent(demographicNo)}</c:set>
                                                <c:set var="labVersionPreviewOnclick">getPdf('LAB', '${carlos:forJavaScript(lab.labType)}:${carlos:forJavaScript(version.key)}', '${carlos:forJavaScript(labVersionPreviewParameters)}')</c:set>
                                                <li>
                                                    <input class="lab_check"
                                                           data-version="${totalVersions - versionLoop.index}"
                                                           data-lab-type="${carlos:forHtmlAttribute(lab.labType)}"
                                                           type="checkbox" name="labNo" id="labNo${ lab.labType }${ version.key }"
                                                           value="${version.key}"
                                                           title="v${totalVersions - versionLoop.index} ${carlos:forHtmlAttribute(labName)}"
                                                           <c:if test="${attachmentSelectionDisabled}">disabled="disabled"</c:if>/>
                                                    <em>
                                                        <label for="labNo${lab.labType}${version.key}"
                                                               title="v${totalVersions - versionLoop.index} ${carlos:forHtmlAttribute(labName)}">
                                                             <fmt:message key="encounter.oscarConsultationRequest.AttachDocPopup.earlierVersionOf">
                                                                 <fmt:param value="${totalVersions - versionLoop.index}"/>
                                                                 <fmt:param value="${totalVersions + 1}"/>
                                                             </fmt:message> (${carlos:forHtml(lab.labType)}:${carlos:forHtml(version.key)})&nbsp;
                                                         </label>
                                                        <label for="labNo${lab.labType}${version.key}"
                                                               class="lab-date">(${version.value})</label>
                                                    </em>
                                                     <button class="preview-button" type="button" title="${carlos:forHtmlAttribute(previewAction)}"
                                                             onclick="${carlos:forHtmlAttribute(labVersionPreviewOnclick)}">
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

                <c:if test="${not empty allHRMDocuments }">
                    <tr>
                        <td><h2><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.sectionHRM"/></h2></td>
                    </tr>
                    <tr>
                        <td>
                            <ul id="hrmList" style="list-style-type: none;padding:0;">
                                <li class="selectAllHeading ${allHRMDocuments.size() > 20 ? 'flex' : ''}">
                                    <input id="selectAllHRMS" type="checkbox" onclick="toggleSelectAll(this, 'hrm_');"
                                           value="hrm_check" title="Select/un-select all HRM documents."
                                           <c:if test="${attachmentSelectionDisabled}">disabled="disabled"</c:if>/>
                                    <label for="selectAllHRMS"><fmt:message key="encounter.oscarConsultationRequest.AttachDocPopup.selectAll"/></label>
                                    <button class="show-all-button ${allHRMDocuments.size() > 20 ? '' : 'd-none'}"
                                            type="button"
                                            onclick="showAll(this, 'hrm')"><fmt:message key="encounter.oscarConsultationRequest.AttachDocPopup.showMoreHRM"><fmt:param value="${allHRMDocuments.size() - 20}"/></fmt:message>
                                     </button>
                                 </li>
                                <c:forEach items="${ allHRMDocuments }" var="hrm" varStatus="loop">
                                    <c:set var="hrmPreviewParameters">method=renderHrmPDF&hrmId=${carlos:forUriComponent(hrm['id'])}&demographicNo=${carlos:forUriComponent(demographicNo)}</c:set>
                                    <c:set var="hrmPreviewOnclick">getPdf('HRM', '${carlos:forJavaScript(hrm['id'])}', '${carlos:forJavaScript(hrmPreviewParameters)}')</c:set>
                                    <li class="hrm ${loop.index > 19 ? 'd-none' : ''}">
                                        <input class="hrm_check" type="checkbox" name="hrmNo" id="hrmNo${ hrm['id'] }"
                                               value="${hrm['id']}" title="${carlos:forHtmlAttribute(hrm['name'])}"
                                               <c:if test="${attachmentSelectionDisabled}">disabled="disabled"</c:if>/>
                                        <label for="hrmNo${hrm['id']}">
                                            ${carlos:forHtml(hrm['name'])} ${carlos:forHtml(hrm['report_date'])}
                                        </label>
                                        <%-- Keep prior versions grouped under their report so existing delegates
                                             can be pre-checked and removed without silently changing attachments. --%>
                                        <c:if test="${not empty hrm['duplicateLabIds']}">
                                            <button class="preview-button hrm-version-toggle" type="button" onclick="toggleLabVersionList(this)"
                                                    aria-label="${carlos:forHtmlAttribute(hrmVersionsLabel)}" aria-expanded="false"
                                                    aria-controls="hrmVersions${carlos:forHtmlAttribute(hrm['id'])}"><i class="collapse-arrow" aria-hidden="true"></i></button>
                                        </c:if>
                                        <button class="preview-button" type="button" title="${carlos:forHtmlAttribute(previewAction)}"
                                                 onclick="${carlos:forHtmlAttribute(hrmPreviewOnclick)}">
                                            ${carlos:forHtmlContent(previewAction)}
                                        </button>
                                        <c:if test="${not empty hrm['duplicateLabIds']}">
                                            <c:set var="hrmVersionIds" value="${fn:split(hrm['duplicateLabIds'], ',')}"/>
                                            <ul id="hrmVersions${carlos:forHtmlAttribute(hrm['id'])}" class="collapsible-content" style="list-style-type: none;padding:0;">
                                                <c:forEach items="${hrm['versions']}" var="hrmVersion">
                                                    <c:set var="hrmVersionId" value="${hrmVersion.id}"/>
                                                    <c:set var="hrmVersionLabel" value="${hrmVersion.label}"/>

                                                    <c:set var="hrmVersionPreviewParameters">method=renderHrmPDF&hrmId=${carlos:forUriComponent(hrmVersionId)}&demographicNo=${carlos:forUriComponent(demographicNo)}</c:set>
                                                    <c:set var="hrmVersionPreviewOnclick">getPdf('HRM', '${carlos:forJavaScript(hrmVersionId)}', '${carlos:forJavaScript(hrmVersionPreviewParameters)}')</c:set>
                                                    <li>
                                                        <input class="hrm_check" type="checkbox" name="hrmNo"
                                                               id="hrmNo${carlos:forHtmlAttribute(hrmVersionId)}"
                                                               value="${carlos:forHtmlAttribute(hrmVersionId)}" data-version="true"
                                                               title="${carlos:forHtmlAttribute(hrmVersionLabel)} ${carlos:forHtmlAttribute(hrm['name'])}"
                                                               <c:if test="${attachmentSelectionDisabled}">disabled="disabled"</c:if>/>
                                                        <label for="hrmNo${carlos:forHtmlAttribute(hrmVersionId)}">${carlos:forHtmlContent(hrmVersionLabel)}</label>
                                                        <button class="preview-button" type="button" title="${carlos:forHtmlAttribute(previewAction)}"
                                                                onclick="${carlos:forHtmlAttribute(hrmVersionPreviewOnclick)}">${carlos:forHtmlContent(previewAction)}</button>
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
                                    <input id="selectAllForms" type="checkbox" onclick="toggleSelectAll(this, 'form_');"
                                           value="form_check" title="Select/un-select all forms."
                                           <c:if test="${attachmentSelectionDisabled}">disabled="disabled"</c:if>/>
                                    <label for="selectAllForms"><fmt:message key="encounter.oscarConsultationRequest.AttachDocPopup.selectAll"/></label>
                                    <button class="show-all-button ${allForms.size() > 20 ? '' : 'd-none'}" type="button"
                                            onclick="showAll(this, 'form')"><fmt:message key="encounter.oscarConsultationRequest.AttachDocPopup.showMoreForms"><fmt:param value="${allForms.size() - 20}"/></fmt:message>
                                    </button>
                                </li>
                                <c:forEach items="${ allForms }" var="form" varStatus="loop">
                                    <c:set var="formPreviewParameters">method=renderFormPDF&formId=${carlos:forUriComponent(form.formId)}&formName=${carlos:forUriComponent(form.formName)}&demographicNo=${carlos:forUriComponent(demographicNo)}</c:set>
                                    <c:set var="formPreviewOnclick">getPdf('FORM', '${carlos:forJavaScript(form.formId)}', '${carlos:forJavaScript(formPreviewParameters)}')</c:set>
                                    <li class="form ${loop.index > 19 ? 'd-none' : ''}">
                                         <input class="form_check" type="checkbox" name="formNo"
                                                id="formNo${ form.formId }" value="${form.formId}"
                                                title="${carlos:forHtmlAttribute(form.formName)}"
                                                <c:if test="${attachmentSelectionDisabled}">disabled="disabled"</c:if>/>
                                        <label for="formNo${form.formId}">
                                            ${carlos:forHtml(form.formName)} ${carlos:forHtml(form.getEdited())}
                                        </label>
                                        <button class="preview-button" type="button" title="${carlos:forHtmlAttribute(previewAction)}"
                                                onclick="${carlos:forHtmlAttribute(formPreviewOnclick)}">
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
            <%-- Advisory banner: shown when a render completed but reported a non-blocking
                 condition, such as a suppressed browser interaction or failed legacy timer. The
                 PDF is still delivered — this must never gate the preview — but the reader has to
                 be told. Severe page-script errors are blocking and reach this preview only after
                 an exact approval. --%>
            <div id="preview-advisory" class="preview-advisory d-none" role="status"></div>
            <%-- Busy notice: the bundle line shows first; the server's own translated busy message
                 (eform.preview.msgRenderBusy in its JSON answer) replaces it, as text, when one arrives. --%>
            <fmt:message key="eform.preview.msgRenderBusy" var="previewBusyText"/>
            <fmt:message key="document.preview.btnCancel" var="previewCancelText"/>
            <fmt:message key="document.preview.frameTitle" var="previewFrameTitle"/>
            <div id="preview-waiting" class="preview-advisory d-none" role="status">
                <span id="preview-waiting-text"><carlos:encode value="${previewBusyText}"/></span>
                <button type="button" onclick="cancelAttachmentPreview()"><carlos:encode value="${previewCancelText}"/></button>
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

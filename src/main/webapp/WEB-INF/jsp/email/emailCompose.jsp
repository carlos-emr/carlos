<%--
    Copyright (c) 2023. Magenta Health. All Rights Reserved.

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
    Magenta Health
    Toronto, Ontario, Canada

    SPDX-License-Identifier: GPL-3.0-or-later
--%>
<!DOCTYPE html>

<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>



<%@ taglib uri="carlos" prefix="carlos" %>
<%@ page import="io.github.carlos_emr.carlos.email.core.EmailFieldLengthValidator" %>
<fmt:setBundle basename="oscarResources"/>

<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <fmt:message key="email.compose.title" var="emailComposeTitle"/>
    <fmt:message key="email.compose.label.sender" var="emailComposeSenderLabel"/>
    <fmt:message key="email.compose.label.patient" var="emailComposePatientLabel"/>
    <fmt:message key="email.compose.placeholder.searchPatient" var="emailComposeSearchPatientPlaceholder"/>
    <fmt:message key="email.compose.label.emailAddresses" var="emailComposeEmailAddressesLabel"/>
    <fmt:message key="email.compose.btn.removeEmail" var="emailComposeRemoveEmail"/>
    <fmt:message key="email.compose.msg.warning" var="emailComposeWarning"/>
    <fmt:message key="email.compose.msg.additionalEmailAddressData" var="emailComposeAdditionalEmailAddressData"/>
    <fmt:message key="email.compose.msg.noOutgoingEmailAccount" var="emailComposeNoOutgoingEmailAccount"/>
    <fmt:message key="email.compose.msg.noValidEmail" var="emailComposeNoValidEmail"/>
    <fmt:message key="email.compose.msg.updateDemographic" var="emailComposeUpdateDemographic"/>
    <fmt:message key="email.compose.msg.andTryAgain" var="emailComposeAndTryAgain"/>
    <fmt:message key="email.compose.msg.additionalSnippets" var="emailComposeAdditionalSnippets"/>
    <fmt:message key="email.compose.msg.warningAdditionalSnippets" var="emailComposeWarningAdditionalSnippets"/>
    <fmt:message key="email.compose.msg.correctEmailBeforeProceeding" var="emailComposeCorrectEmailBeforeProceeding"/>
    <fmt:message key="email.compose.heading.body" var="emailComposeBodyLabel"/>
    <fmt:message key="email.compose.placeholder.body" var="emailComposeBodyPlaceholder"/>
    <fmt:message key="email.compose.msg.unencryptedBody" var="emailComposeUnencryptedBody"/>
    <fmt:message key="email.compose.msg.unencryptedSubject" var="emailComposeUnencryptedSubject"/>
    <fmt:message key="email.compose.msg.encryptionDisabledWarning" var="emailComposeEncryptionDisabledWarning"/>
    <fmt:message key="email.compose.label.encryption" var="emailComposeEncryptionLabel"/>
    <fmt:message key="email.compose.tooltip.encryption" var="emailComposeEncryptionTooltip"/>
    <fmt:message key="email.compose.label.encryptedMessage" var="emailComposeEncryptedMessageLabel"/>
    <fmt:message key="email.compose.tooltip.encryptedMessage" var="emailComposeEncryptedMessageTooltip"/>
    <fmt:message key="email.compose.placeholder.encryptedMessage" var="emailComposeEncryptedMessagePlaceholder"/>
    <fmt:message key="email.compose.label.password" var="emailComposePasswordLabel"/>
    <fmt:message key="email.compose.placeholder.password" var="emailComposePasswordPlaceholder"/>
    <fmt:message key="email.compose.label.clue" var="emailComposeClueLabel"/>
    <fmt:message key="email.compose.tooltip.clue" var="emailComposeClueTooltip"/>
    <fmt:message key="email.compose.placeholder.clue" var="emailComposeCluePlaceholder"/>
    <fmt:message key="email.compose.label.encryptAttachments" var="emailComposeEncryptAttachmentsLabel"/>
    <fmt:message key="email.compose.tooltip.encryptAttachments" var="emailComposeEncryptAttachmentsTooltip"/>
    <fmt:message key="email.compose.section.additionalOptions" var="emailComposeAdditionalOptions"/>
    <fmt:message key="email.compose.label.chartOptions" var="emailComposeChartOptions"/>
    <fmt:message key="email.compose.btn.addAdditionalParameters" var="emailComposeAddAdditionalParameters"/>
    <fmt:message key="email.compose.btn.send" var="emailComposeSend"/>
    <fmt:message key="email.compose.btn.cancel" var="emailComposeCancel"/>
    <fmt:message key="email.compose.msg.windowClosing" var="emailComposeWindowClosing"/>
    <fmt:message key="email.compose.btn.close" var="emailComposeClose"/>
    <fmt:message key="email.compose.msg.unconfirmedCopyConfirm" var="emailComposeUnconfirmedCopyConfirm"/>
    <fmt:message key="email.compose.msg.subjectRequired" var="emailComposeSubjectRequired"/>
    <fmt:message key="email.compose.msg.bodyRequired" var="emailComposeBodyRequired"/>
    <fmt:message key="email.compose.msg.passwordRequired" var="emailComposePasswordRequired"/>
    <fmt:message key="email.compose.msg.clueRequired" var="emailComposeClueRequired"/>
    <fmt:message key="email.compose.msg.passwordMinLength" var="emailComposePasswordMinLength"/>
    <%-- Length messages are read without fmt:param so the page script can fill {0} (entered size)
         and {1} (limit) itself; see checkLength(). --%>
    <fmt:message key="email.compose.msg.subjectTooLong" var="emailComposeSubjectTooLong"/>
    <fmt:message key="email.compose.msg.bodyTooLong" var="emailComposeBodyTooLong"/>
    <fmt:message key="email.compose.msg.encryptedMessageTooLong" var="emailComposeEncryptedMessageTooLong"/>
    <fmt:message key="email.compose.msg.passwordTooLong" var="emailComposePasswordTooLong"/>
    <fmt:message key="email.compose.msg.clueTooLong" var="emailComposeClueTooLong"/>
    <fmt:message key="email.compose.msg.internalCommentTooLong" var="emailComposeInternalCommentTooLong"/>
    <fmt:message key="email.compose.msg.minimumRecipient" var="emailComposeMinimumRecipient"/>
    <fmt:message key="email.compose.state.on" var="emailComposeStateOn"/>
    <fmt:message key="email.compose.state.off" var="emailComposeStateOff"/>

    <title>${emailComposeTitle}</title>

    <c:set var="ctx" value="${ pageContext.request.contextPath }" scope="page"/>
    <link rel="stylesheet" href="${ctx}/library/bootstrap/5.3.8/css/bootstrap.min.css" type="text/css"/>
    <link href="${ctx}/library/jquery/jquery-ui-1.14.2.min.css" rel="stylesheet" type="text/css"/>
    <link href="${ctx}/css/fontawesome-all.min.css" rel="stylesheet">

    <script type="text/javascript" src="${ctx}/library/jquery/jquery-3.7.1.min.js"></script>
    <script src="${ctx}/library/jquery/jquery-compat.js"></script>
    <script type="text/javascript" src="${ctx}/library/jquery/jquery.validate-1.21.0.min.js"></script>
    <script type="text/javascript" src="${ctx}/library/jquery/jquery-ui-1.14.2.min.js"></script>
    <script type="text/javascript" src="${ctx}/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"></script>

    <%--
        Action return flashy confirmation messages.
    --%>
    <c:if test="${ not empty isEmailSuccessful }">
        <script type="text/javascript">
            $(document).ready(function () {
                $("#page-body").slideUp("slow");
            })
        </script>
    </c:if>

    <style type="text/css">

        * {
            font-family: Arial, Helvetica, sans-serif;
            font-size: small;
        }

        body {
            max-width: 1600px;
            margin: auto;
        }

        #additionalRecipientControlPanel, #form-control-buttons {
            margin-bottom: 15px;
        }

        #form-control-buttons button {
            margin-left: 15px;
        }

        ul.ui-widget {
            margin: 10px;
            max-width: 100%;
            height: auto;
            max-height: 400px;
            overflow-y: scroll;
        }

        .recipientGroup {
            margin-bottom: 3px;
        }

        #oscarEmailHeader {
            width: 100%;
            border-collapse: collapse;
            margin-top: .5%;
            margin-bottom: 15px;
        }

        table#oscarEmailHeader tr td {
            padding: 1px 5px;
            background-color: #F3F3F3;
        }

        #oscarEmailHeader #oscarEmailHeaderLeftColumn {
            background-color: white;
            padding: 0px;
            padding-right: .5% !important;
            width: 20%;
        }

        #oscarEmailHeader #oscarEmailHeaderLeftColumn h1 {
            margin: 0px;
            padding: 7px !important;
            display: block;
            font-size: large !important;
            background-color: black;
            color: white;
            font-weight: bold;
        }

        #oscarEmailHeaderRightColumn {
            vertical-align: top;
            text-align: right;
            padding-top: 3px;
            padding-right: 3px;
        }

        span.HelpAboutLogout a {
            font-size: x-small;
            color: black;
            float: right;
            padding: 0 3px;
        }

        label.invalid {
            color: red;
            font-weight: normal;
        }

        input.invalid {
            border-color: red;
        }

        /*
         * Compose form is a normal vertical document, not a flex/grid dashboard.
         * Each major section is a full-width card stacked top to bottom; constraining
         * the overall width keeps line lengths readable on wide desktops.
         */
        .email-compose-form {
            max-width: 980px;
        }

        .email-compose-form > .card,
        .email-compose-form > #additionalParams,
        .email-compose-form > #form-control-buttons {
            width: 100%;
        }

        #isEncryption {
            color: green;
            font-size: 15px;
        }

        #isEncryption.off {
            color: red;
        }

        .accordion-button * {
            margin-right: 5px;
        }

        /* Bootstrap 5: using .d-none utility for display:none */

        .error-message {
            color: red;
            font-size: 12px;
            margin-top: 5px;
        }

        .custom-toast {
            position: fixed;
            z-index: 9999;
        }
    </style>

</head>
<body>
<jsp:include page="/WEB-INF/jsp/includes/spinner.jspf" flush="true"/>
<div id="bodyrow" class="container-fluid">

    <div id="bodycolumn" class="col-sm-12">

        <div id="page-header">
            <table id="oscarEmailHeader">
                <tr>
                    <td id="oscarEmailHeaderLeftColumn"><h1>${emailComposeTitle}</h1></td>

                    <td id="oscarEmailHeaderRightColumn" align=right>
                    </td>
                </tr>
            </table>
        </div>

        <div id="page-body">

            <c:choose>
                <c:when test="${transactionType eq 'EFORM'}">
                    <c:set var="emailSendAction" value="${ctx}/email/emailSendAction?method=sendEFormEmail"/>
                </c:when>
                <c:when test="${transactionType eq 'DIRECT'}">
                    <c:set var="emailSendAction" value="${ctx}/email/emailSendAction?method=sendDirectEmail"/>
                </c:when>
            </c:choose>

            <c:if test="${requestScope.recipientCheckUnavailable}">
                <div class="alert alert-warning" role="alert">
                    Email was not sent. Patient addresses are temporarily unavailable. Please retry.
                </div>
            </c:if>
            <c:if test="${ not empty failedEmailLog }">
                <%-- Nothing was delivered. The form below still holds everything that was entered. --%>
                <div class="alert alert-danger" role="alert" id="emailNotSentMessage">
                    <p><fmt:message key="email.compose.msg.yourEmailTo"/> <b>${carlos:forHtml(fn:join(failedEmailLog.toEmail, ', '))}</b> <fmt:message key="email.compose.msg.wasNotSent"/>
                        <fmt:message key="email.compose.msg.reviewErrorAndTryAgain"/></p>
                    <b><fmt:message key="email.compose.msg.errorMessage"/></b><br>
                    ${carlos:forHtml(failedEmailLog.errorMessage)}
                </div>
            </c:if>
            <c:if test="${ requestScope.emailConsentRefused or emailConsentStatus eq 'Explicit Opt-Out' }">
                <%-- EmailManager reads the consent again at every send, so the form stays usable: once the
                     consent in the chart is changed, the email can go from here. --%>
                <div class="alert alert-danger" role="alert" id="emailConsentRefusedMessage">
                    <c:if test="${ requestScope.emailConsentRefused }"><b><fmt:message key="email.compose.msg.consentRefusedNotSent"/></b></c:if>
                    <fmt:message key="email.compose.msg.consentRefused"/>
                </div>
            </c:if>
            <c:if test="${ isUnconfirmedEmailCopy }">
                <div class="alert alert-warning" role="alert" id="unconfirmedCopyMessage">
                    <fmt:message key="email.compose.msg.unconfirmedCopy"/>
                </div>
            </c:if>
            <c:if test="${ emailAttachmentsLeftOut }">
                <div class="alert alert-warning" role="alert" id="emailAttachmentsLeftOutMessage">
                    <fmt:message key="email.compose.msg.attachmentsLeftOut"/>
                </div>
            </c:if>
            <c:if test="${ not empty emailLengthViolations }">
                <%-- EmailSend2Action rejected the submission before persisting or sending it
                     because a field would not fit the emailLog table (issue #3905). It re-renders
                     this form with everything the provider entered, so the fields can be
                     shortened and sent again from here. Only bundle text and integer sizes are
                     rendered in this panel, never field content. --%>
                <div class="alert alert-danger" role="alert" id="emailLengthErrorMessage">
                    <p><fmt:message key="email.compose.msg.fieldsTooLong"/></p>
                    <ul class="mb-0">
                        <c:forEach items="${ emailLengthViolations }" var="violation">
                            <li><fmt:message key="${ violation.messageKey }"><fmt:param value="${ violation.actual }"/><fmt:param value="${ violation.limit }"/></fmt:message></li>
                        </c:forEach>
                    </ul>
                </div>
            </c:if>
            <input type="hidden" name="emailRejectedForLength" id="emailRejectedForLength"
                   value="${ not empty emailLengthViolations }"/>
            <input type="hidden" name="isEmailError" id="isEmailError" value="${isEmailError}"/>
            <input type="hidden" id="isEmailViewOnly" value="${ emailViewOnly eq true }"/>
            <input type="hidden" name="emailErrorMessage" id="emailErrorMessage" value="${carlos:forHtmlAttribute(emailErrorMessage)}"/>
            <input type="hidden" name="isEmailSuccessful" id="isEmailSuccessful" value="${isEmailSuccessful}"/>
            <input type="hidden" name="emailPatientChartOption" id="emailPatientChartOption"
                   value="${carlos:forHtmlAttribute(empty param.emailPatientChartOption ? emailPatientChartOption : param.emailPatientChartOption)}"/>
            <input type="hidden" name="totalSenderEmails" id="totalSenderEmails" value="${fn:length(senderAccounts)}"/>
            <input type="hidden" name="totalRecipintEmails" id="totalRecipintEmails"
                   value="${fn:length(receiverEmailList)}"/>
            <input type="hidden" name="totalInvalidRecipintEmails" id="totalInvalidRecipintEmails"
                   value="${fn:length(invalidReceiverEmailList)}"/>

            <form id="emailComposeForm" class="email-compose-form" action='${ emailSendAction }' method="post"
                  onsubmit="return validateEmailForm()" novalidate>
                <input type="hidden" name="demographicId" value="${demographicId}"/>
                <input type="hidden" name="fdid" value="${carlos:forHtmlAttribute(fdid)}"/>
                <input type="hidden" name="fid" id="fid" value="${carlos:forHtmlAttribute(fid)}"/>
                <input type="hidden" name="openEFormAfterEmail" value="${openEFormAfterEmail}"/>
                <input type="hidden" name="deleteEFormAfterEmail" value="${deleteEFormAfterEmail}"/>
                <input type="hidden" name="transactionType" id="transactionType" value="${transactionType}"/>
                <input type="hidden" name="unconfirmedEmailCopy" id="unconfirmedEmailCopy" value="${ isUnconfirmedEmailCopy eq true }"/>
                <%-- This window's own attachments: the send takes exactly the entry staged under this key,
                     bound to this patient, so another window's compose cannot change them (#4425). --%>
                <input type="hidden" name="emailAttachmentKey" id="emailAttachmentKey"
                       value="${carlos:forHtmlAttribute(emailAttachmentKey)}"/>

                <%-- To and From sit side by side: recipient (To) first/leftmost, sender (From) on the right.
                     Equal-height cards keep the row tidy when the To card grows with extra recipients. --%>
                <div class="row g-3">
                    <div class="col-md-6">
                        <div class="card h-100">
                            <div class="card-header">
                                <h5 class="card-title"><fmt:message key="messenger.ViewMessage.msgTo"/></h5>
                            </div>
                            <div class="card-body">
                                <div class="mb-3">
                                    <label class="form-label" for="receiverName">${emailComposePatientLabel}</label>
                                    <input class="autocomplete form-control" type="text" name="recipient"
                                           value="${carlos:forHtmlAttribute(receiverName)}" id="receiverName" placeholder="${emailComposeSearchPatientPlaceholder}"
                                           disabled/>
                                </div>
                                <div id="receiverEmailsContainer">
                                    <c:forEach items="${ receiverEmailList }" var="receiverEmail" varStatus="loop">
                                        <div class="mb-3">
                                            <label class="form-label" for="receiverEmailAddress${loop.count}">${emailComposeEmailAddressesLabel}</label>
                                            <div class="input-group">
                                                <input class="form-control" type="email" name="receiverEmailAddress"
                                                       value="${carlos:forHtmlAttribute(receiverEmail)}" id="receiverEmailAddress${loop.count}"
                                                       placeholder="example@example.com" disabled/>
                                                <button type="button" title="${emailComposeRemoveEmail}" class="btn btn-danger"
                                                        onclick="removeReceiverEmail(this)"><i class="fa-solid fa-xmark"></i>
                                                </button>
                                            </div>
                                            <c:if test="${not empty receiverEmail}">
                                                <input type="hidden" name="receiverEmailAddress"
                                                       value="${carlos:forHtmlAttribute(receiverEmail)}"/>
                                            </c:if>
                                        </div>
                                    </c:forEach>
                                </div>
                            </div>
                            <div class="card-footer">
                                <span class="fa-solid fa-triangle-exclamation"></span> ${carlos:forHtml(emailConsentName)}:
                                <b><c:choose>
                                    <c:when test="${emailConsentStatus eq 'Explicit Opt-In'}"><fmt:message key="email.compose.consent.explicitOptIn"/></c:when>
                                    <c:when test="${emailConsentStatus eq 'Implied Opt-In'}"><fmt:message key="email.compose.consent.impliedOptIn"/></c:when>
                                    <c:when test="${emailConsentStatus eq 'Explicit Opt-Out'}"><fmt:message key="email.compose.consent.explicitOptOut"/></c:when>
                                    <c:when test="${emailConsentStatus eq 'Unknown'}"><fmt:message key="email.compose.consent.unknown"/></c:when>
                                    <c:otherwise>${carlos:forHtml(emailConsentStatus)}</c:otherwise>
                                </c:choose></b>
                                <input type="hidden" name="emailConsentStatus" value="${carlos:forHtmlAttribute(emailConsentStatus)}"/>
                            </div>
                        </div>
                    </div>
                    <div class="col-md-6">
                        <div class="card h-100">
                            <div class="card-header">
                                <h5 class="card-title"><fmt:message key="messenger.ViewMessage.msgFrom"/></h5>
                            </div>
                            <div class="card-body">
                                <div class="mb-3">
                                    <label class="form-label" for="senderEmailAddress">${emailComposeSenderLabel}</label>
                                    <select class="form-select" name="senderConfigId" id="senderEmailAddress"
                                            onchange="showAdditionalParamOption()">
                                        <c:forEach items="${ senderAccounts }" var="senderAccount">
                                            <option value="${carlos:forHtmlAttribute(senderAccount.id)}"
                                                    data-email-type="${carlos:forHtmlAttribute(senderAccount.emailType)}"
                                                    <c:if test="${ senderAccount.id eq senderConfigId or senderAccount.senderEmail eq senderEmail }">selected</c:if>>
                                                ${carlos:forHtml(senderAccount.senderFirstName)} ${carlos:forHtml(senderAccount.senderLastName)} (${carlos:forHtml(senderAccount.senderEmail)})
                                            </option>
                                        </c:forEach>
                                    </select>
                                </div>
                            </div>
                        </div>
                    </div>
                </div>

                <div class="modal fade" id="errorMessageModal" tabindex="-1"
                     aria-labelledby="errorMessageModalLabel" aria-hidden="true">
                    <div class="modal-dialog">
                        <div class="modal-content">
                            <div class="modal-header">
                                <h5 class="modal-title" id="errorMessageModalLabel">${empty receiverEmailList or empty senderAccounts ? emailComposeWarning : emailComposeAdditionalEmailAddressData}</h5>
                                <button type="button" name="close" class="btn-close" data-bs-dismiss="modal"
                                        aria-label="${emailComposeClose}"></button>
                            </div>
                            <div class="modal-body">
                                <c:if test="${empty senderAccounts}">
                                    <p>${emailComposeNoOutgoingEmailAccount}</p>
                                    <c:if test="${empty receiverEmailList or not empty invalidReceiverEmailList}">
                                        <hr>
                                    </c:if>
                                </c:if>
                                <c:choose>
                                    <c:when test="${empty receiverEmailList && empty invalidReceiverEmailList}">
                                        <p>${emailComposeNoValidEmail}
                                            ${emailComposeUpdateDemographic} (<a href="#"
                                                                                onclick="openDemographicPage(event)"
                                                                                class="alert-link">${carlos:forHtmlContent(receiverName)}</a>)
                                            ${emailComposeAndTryAgain}</p>
                                    </c:when>
                                    <c:when test="${empty receiverEmailList && not empty invalidReceiverEmailList}">
                                        <p>${emailComposeNoValidEmail}
                                            ${emailComposeAdditionalSnippets} <a
                                                    href="#" onclick="openDemographicPage(event)"
                                                    class="alert-link">${carlos:forHtmlContent(receiverName)}</a></p>
                                        <ul>
                                            <c:forEach items="${ invalidReceiverEmailList }" var="invalidEmail">
                                                <li>${carlos:forHtml(invalidEmail)}</li>
                                            </c:forEach>
                                        </ul>
                                    </c:when>
                                    <c:when test="${not empty invalidReceiverEmailList}">
                                        <p><strong>${emailComposeWarning}:</strong> ${emailComposeWarningAdditionalSnippets}
                                            <a href="#" onclick="openDemographicPage(event)"
                                                                class="alert-link">${carlos:forHtmlContent(receiverName)}</a></p>
                                        <ul>
                                            <c:forEach items="${ invalidReceiverEmailList }" var="invalidEmail">
                                                <li>${carlos:forHtml(invalidEmail)}</li>
                                            </c:forEach>
                                        </ul>
                                    </c:when>
                                </c:choose>
                            </div>
                            <c:if test="${not empty invalidReceiverEmailList}">
                                <div class="modal-footer justify-content-start">
                                    <p>${emailComposeCorrectEmailBeforeProceeding}</p>
                                </div>
                            </c:if>
                        </div>
                    </div>
                </div>

                <div class="card mt-4">
                    <div class="card-header">
                        <h5 class="card-title"><fmt:message key="messenger.ViewMessage.msgSubject"/></h5>
                    </div>
                    <div class="card-body">
                        <div class="container">
                            <div class="row">
                                <div class="col-sm-12">
                                    <c:set var="subjectEmail"
                                           value="${ empty param.subjectEmail ? subjectEmail : param.subjectEmail }"/>
                                    <input class="form-control" type="text" name="subjectEmail" id="subjectEmail"
                                           placeholder="<fmt:message key='messenger.ViewMessage.msgSubject'/>" value="${carlos:forHtmlAttribute(subjectEmail)}"
                                           autocomplete="off"/>
                                    <div class="error-message" id="subjectError"></div>
                                </div>
                            </div>
                        </div>
                    </div>
                    <div class="card-footer text-danger">
                        <span class="fa-solid fa-triangle-exclamation me-2"></span> ${emailComposeUnencryptedSubject}
                    </div>
                </div>

                <div class="card mt-4">
                    <div class="card-header">
                        <h5 class="card-title"><label class="mb-0" for="bodyEmail">${emailComposeBodyLabel}</label></h5>
                    </div>
                    <div class="card-body">
                        <div class="container">
                            <div class="row">
                                <div class="col-sm-12">
                                    <label class="visually-hidden" for="bodyEmail">${emailComposeBodyLabel}</label>
                                    <textarea class="form-control" name="bodyEmail" id="bodyEmail" rows="7"
                                              placeholder="${emailComposeBodyPlaceholder}">${carlos:forHtml(empty param.bodyEmail ? bodyEmail : param.bodyEmail)}</textarea>
                                    <div class="error-message" id="bodyError"></div>
                                </div>
                            </div>
                        </div>
                    </div>
                    <div class="card-footer text-danger">
                        <span class="fa-solid fa-triangle-exclamation me-2"></span> ${emailComposeUnencryptedBody}
                    </div>
                </div>

                <div class="card mt-4">
                    <div class="card-header d-flex justify-content-between align-items-center">
                        <h5 class="card-title mb-0">
                            <span class="fa-solid fa-lock"></span> ${emailComposeEncryptionLabel} <span id="encryptionOptionsInfo"
                                                                             class="fa-solid fa-circle-info"
                                                                             data-bs-toggle="tooltip"
                                                                             data-bs-placement="right"
                                                                             title="${emailComposeEncryptionTooltip}"></span>
                        </h5>
                        <div class="form-check form-switch mb-0">
                            <input class="form-check-input" type="checkbox" id="encryptionSwitch"
                                   onClick="showEncryptionOptions()" ${ isEmailEncrypted ? 'checked' : '' }>
                            <%-- Rendered from the same flag as the switch: the page script only corrects these when it
                                 reaches showEncryptionOptions(), and it returns early on an error or a send result. --%>
                            <label class="form-check-label${ isEmailEncrypted ? '' : ' off' }" for="encryptionSwitch"
                                   id="isEncryption">${ isEmailEncrypted ? emailComposeStateOn : emailComposeStateOff }</label>
                        </div>
                    </div>
                    <div class="alert alert-danger rounded-0 border-0 mb-0 d-flex align-items-center ${ isEmailEncrypted ? 'd-none' : '' }" id="encryptionDisabledWarning" role="alert">
                        <span class="fa-solid fa-triangle-exclamation me-2"></span> ${emailComposeEncryptionDisabledWarning}
                    </div>
                    <div class="card-body ${ isEmailEncrypted ? '' : 'd-none' }" id="encryptionOptions">
                        <div class="container">
                            <c:choose>
                            <c:when test="${ emailViewOnly }">
                            <p id="encryptedPartNotShownMessage"><fmt:message key="email.compose.msg.encryptedPartNotShown"/></p>
                            </c:when>
                            <c:otherwise>
                            <div class="row">
                                <div class="col-sm-12 mb-3">
                                    <label for="encryptedMessage">${emailComposeEncryptedMessageLabel} <span id="encryptedMessageInfo" class="fa-solid fa-circle-info"
                                                                   data-bs-toggle="tooltip" data-bs-placement="right"
                                                                   title="${emailComposeEncryptedMessageTooltip}"></span></label>
                                    <textarea class="form-control" name="encryptedMessage" id="encryptedMessage"
                                              rows="5" placeholder="${emailComposeEncryptedMessagePlaceholder}">${carlos:forHtml(empty param.encryptedMessageEmail ? encryptedMessageEmail : param.encryptedMessageEmail)}</textarea>
                                    <div class="error-message" id="encryptedMessageError"></div>
                                </div>
                            </div>
                            <div class="row mt-3 mb-3 align-items-center">
                                <div class="col-sm-3">
                                    <label class="col-form-label" for="emailPDFPassword">${emailComposePasswordLabel}</label>
                                </div>
                                <div class="col-sm-9">
                                    <input class="form-control" type="text" name="emailPDFPassword"
                                           id="emailPDFPassword" placeholder="${emailComposePasswordPlaceholder}"
                                           value="${carlos:forHtmlAttribute(not empty param.passwordEmail ? param.passwordEmail : emailPDFPassword)}"
                                           autocomplete="off"/>
                                    <div class="error-message" id="emailPDFPasswordError"></div>
                                    <c:if test="${emailPasswordProposed}">
                                        <div class="form-text" id="emailPDFPasswordProposed"><fmt:message key="email.compose.text.passwordProposed"/></div>
                                        <input type="hidden" name="emailPasswordProposed" value="true"/>
                                    </c:if>
                                </div>
                            </div>
                            </c:otherwise>
                            </c:choose>
                            <div class="row mt-3 mb-3 align-items-center">
                                <div class="col-sm-3">
                                    <label class="col-form-label" for="emailPDFPasswordClue">${emailComposeClueLabel} <span id="clueInfo" class="fa-solid fa-circle-info" data-bs-toggle="tooltip"
                                                      data-bs-placement="right"
                                                      title="${emailComposeClueTooltip}"></span></label>
                                </div>
                                <div class="col-sm-9">
                                    <textarea class="form-control" name="emailPDFPasswordClue" id="emailPDFPasswordClue"
                                              rows="2" placeholder="${emailComposeCluePlaceholder}">${carlos:forHtml(not empty param.passwordClueEmail ? param.passwordClueEmail : emailPDFPasswordClue)}</textarea>
                                    <div class="error-message" id="emailPDFPasswordClueError"></div>
                                </div>
                            </div>
                            <div class="row mt-3 mb-3 align-items-center">
                                <div class="col-sm-3">
                                    <label class="col-form-label" for="encryptAttachmentSwitch">${emailComposeEncryptAttachmentsLabel} <span id="encryptAttachmentInfo" class="fa-solid fa-circle-info"
                                                                     data-bs-toggle="tooltip" data-bs-placement="right"
                                                                     title="${emailComposeEncryptAttachmentsTooltip}"></span></label>
                                </div>
                                <div class="col-sm-9">
                                    <div class="form-check form-switch">
                                        <input class="form-check-input" type="checkbox" id="encryptAttachmentSwitch"
                                               onClick="toggleEncryptAttachmentStatus(this)" ${ isEmailAttachmentEncrypted ? 'checked' : '' }>
                                    </div>
                                </div>
                            </div>
                            <input type="hidden" name="isEmailAttachmentEncrypted" id="isEmailAttachmentEncrypted"
                                   value="${ isEmailAttachmentEncrypted ? 'true' : 'false' }"/>
                            <input type="hidden" name="isEmailEncrypted" id="isEmailEncrypted"
                                   value="${ isEmailEncrypted ? 'true' : 'false' }"/>
                        </div>
                    </div>
                </div>

                <div class="card mt-4">
                    <div class="card-header">
                        <h5 class="card-title">
                            ${emailComposeAdditionalOptions}
                        </h5>
                    </div>
                    <div class="card-body">
                        <div class="container">
                            <div class="row">
                                <div class="col-sm-12">
                                    <label>${emailComposeChartOptions}</label>
                                    <div class="form-check">
											<input class="form-check-input" type="radio" name="patientChartOption" id="doNotAddAsNoteOption" value="doNotAddAsNote" onClick="toggleInternalTextArea()">
                                            <label class="form-check-label" for="doNotAddAsNoteOption">
                                                <fmt:message key="email.compose.chart.doNotAdd"/>
                                            </label>
                                    </div>
                                    <div class="form-check">
											<input class="form-check-input" type="radio" name="patientChartOption" id="addFullNoteOption" value="addFullNote" checked onClick="toggleInternalTextArea()">
                                            <label class="form-check-label" for="addFullNoteOption">
                                                <fmt:message key="email.compose.chart.addNote"/>
                                            </label>
										<div id="internalCommentContainer" class="d-none">
											<textarea class="form-control" id="internalComment" name="internalComment" placeholder="<fmt:message key='email.compose.chart.internalComment'/>" rows="3">${carlos:forHtml(not empty param.internalComment ? param.internalComment : internalComment)}</textarea>
                                            <div class="error-message" id="internalCommentError"></div>
                                        </div>
                                    </div>
                                </div>
                            </div>
                        </div>
                    </div>
                </div>

                <div class="card mt-4">
                    <div class="card-header">
                        <h5 class="card-title"><fmt:message key="messenger.ViewMessage.msgAttachments"/></h5>
                    </div>
                    <div class="card-body">
                        <div class="container">
                            <div class="row">
                                <div class="accordion col-sm-12" id="emailAttachmentList">
                                    <c:forEach items="${ emailAttachmentList }" var="emailAttachment" varStatus="loop">
                                        <div class="accordion-item emailAttachmentItem">
                                            <div class="accordion-header" id="emailAttachmentHeader${loop.count}">
                                                <button class="accordion-button collapsed" type="button"
                                                        data-bs-toggle="collapse"
                                                        data-bs-target="#emailAttachmentBody${loop.count}"
                                                        aria-expanded="false"
                                                        aria-controls="emailAttachmentBody${loop.count}">
                                                    <i class="fa-solid fa-file attachmentIcon"></i> <span
                                                        class="attachmentName">${carlos:forHtml(emailAttachment.fileName)}</span>
                                                    <span class="text-muted attachmentSize">${carlos:forHtml(emailAttachment.fileSize)}</span>
                                                </button>
                                            </div>
                                            <div id="emailAttachmentBody${loop.count}"
                                                 class="accordion-collapse collapse"
                                                 aria-labelledby="emailAttachmentHeader${loop.count}"
                                                 data-bs-parent="#emailAttachmentList">
                                                <div class="accordion-body">
                                                    <%-- iframe, not <object>: the packaged CSP sets object-src 'none',
                                                         which silently blanks an <object>-based PDF preview. --%>
                                                    <%-- The title carries the filename: this loop renders one frame per
                                                         attachment, and a shared title makes them indistinguishable in a
                                                         screen reader's frame list. --%>
                                                    <iframe id="emailAttachmentPDF${loop.count}"
                                                            title="Attachment preview: ${carlos:forHtmlAttribute(emailAttachment.fileName)}"
                                                            src="${ctx}/previewDocs?method=renderPDF&amp;previewToken=${emailAttachment.previewToken}"
                                                            style="width: 100%; height: 500px; border: 0;"></iframe>
                                                    <%-- Outside the iframe on purpose. Unlike <object>, which this preview
                                                         used to be, an iframe's child markup is ignored by every browser
                                                         that supports iframes — so a fallback nested inside it can never
                                                         be reached. A sibling link to the same URL is reachable whether
                                                         or not the inline PDF renders. --%>
                                                    <p class="text-muted mb-0 mt-1">
                                                        <a href="${ctx}/previewDocs?method=renderPDF&amp;previewToken=${emailAttachment.previewToken}"
                                                           target="_blank" rel="noopener">
                                                            ${carlos:forHtml(emailAttachment.fileName)}
                                                        </a>
                                                    </p>
                                                </div>
                                            </div>
                                        </div>
                                    </c:forEach>
                                </div>
                            </div>
                        </div>
                    </div>
                </div>

                <div id="additionalParams" class="m-2 row d-none">
                    <div class="col-sm-3">
                        <button type="button" class="btn btn-link text-decoration-none"
                                onclick="showAdditionalParamsTextBox()">${emailComposeAddAdditionalParameters}
                        </button>
                    </div>
                    <div class="col-sm-9">
                        <c:set var="emailAdditionalParams"
                               value="${not empty emailAdditionalParams ? emailAdditionalParams : ''}"/>
                        <input type="text" class="form-control ${ not empty emailAdditionalParams ? '' : 'd-none' }"
                               name="additionalURLParams" id="additionalURLParams"
                               placeholder="<fmt:message key='email.compose.additionalParams.placeholder'/>"
                               value="${carlos:forHtmlAttribute(emailAdditionalParams)}">
                    </div>
                </div>

                <div class="container mt-4" id="form-control-buttons">
                    <div class="row">
                        <div class="col-sm-12">
                            <c:choose>
                                <c:when test="${ emailViewOnly }">
                                    <button type="button" id="btnClose" class="btn btn-danger btn-md float-end"
                                            name="close" onclick="window.close()">${emailComposeClose}</button>
                                </c:when>
                                <c:otherwise>
                                    <button type="submit" id="btnSend" class="btn btn-primary btn-md float-end" value="${emailComposeSend}">
                                        <span class="btn-label"><i class="fa-solid fa-location-arrow"></i></span>
                                        ${emailComposeSend}
                                    </button>
                                    <button type="button" id="btnCancel"
                                            class="btn btn-danger btn-md float-end" value="${emailComposeCancel}" name="close"
                                            onclick="cancelEmail()">
                                        <span class="btn-label"><i class="fa-solid fa-xmark"></i></span>
                                        ${emailComposeCancel}
                                    </button>
                                </c:otherwise>
                            </c:choose>
                        </div>
                    </div>
                </div>
            </form>
        </div>

        <%-- the confirmation tags. --%>
        <c:if test="${ not empty isEmailSuccessful }">
            <c:choose>
                <c:when test="${ emailLog.status eq 'SUCCESS' }">
				<div class="alert alert-success" role="alert" id="successMessage">
					<p><fmt:message key="email.compose.msg.sentTo"/> <b>${carlos:forHtml(fn:join(emailLog.toEmail, ', '))}</b> <fmt:message key="email.compose.msg.successfullySent"/></p>
                    </div>
                    <c:choose>
                        <c:when test="${emailLog.chartNoteMissing}">
                            <div class="alert alert-warning" role="alert" id="chartNoteMissingMessage">
                                <fmt:message key="email.compose.msg.chartNoteMissing"/>
                            </div>
                        </c:when>
                        <c:otherwise>
				<p class="mt-1" id="windowCloseMessage">${emailComposeWindowClosing}</p>
                        </c:otherwise>
                    </c:choose>
                </c:when>
                <%-- Only an unconfirmed send gets here; a failed one shows the form again. --%>
                <c:otherwise>
                    <div class="alert alert-warning" role="alert" id="deliveryUnconfirmedMessage">
                        <p><fmt:message key="email.compose.msg.yourEmailTo"/> <b>${carlos:forHtml(fn:join(emailLog.toEmail, ', '))}</b> <fmt:message key="email.compose.msg.wasNotConfirmed"/></p>
                        ${carlos:forHtml(emailLog.errorMessage)}
                    </div>
                </c:otherwise>
            </c:choose>
            <input type="button" class="btn btn-danger btn-md float-end" value="${emailComposeClose}" onclick="window.close();"/>
        </c:if>
    </div>
</div>

<script type="text/javascript">
    document.addEventListener("DOMContentLoaded", function () {
        // Lock a sent email that is only viewed first: nothing below can then leave its fields open.
        const isViewOnly = document.getElementById('isEmailViewOnly').value === 'true';
        if (isViewOnly) {
            lockEmailFields();
        }

        // Initialize BS5 tooltips
        document.querySelectorAll('[data-bs-toggle="tooltip"]').forEach(function (el) {
            new bootstrap.Tooltip(el);
        });

        // Check if any error
        if (document.getElementById('isEmailError').value === 'true') {
            // Open EForm again on sent
            showErrorAndClose();
            return;
        }

        // After sending email
        if (document.getElementById('isEmailSuccessful').value === 'true' || document.getElementById('isEmailSuccessful').value === 'false') {
            // Open EForm again on sent
            openEFormAfterSend();

		<%-- The sender has to read and act on a missing chart note, so that window stays open. --%>
		<c:if test="${not emailLog.chartNoteMissing}">
		if (document.getElementById('isEmailSuccessful').value === 'true') {
			// Close the window after 3 seconds
			setTimeout(() => {
				window.close();
			}, 3000);
		}
		</c:if>
            return;
        }

        // Convert attachment size into kb/mb
        convertAttachmentSize();

        // Display an error if there are 0 senders, 0 recipients, or if the recipients' addresses are invalid.
        if (!isViewOnly) {
            displayErrorOnInvalidEmail();
        }

        // Show encryption options
        showEncryptionOptions();

        // Select chart option from user's preference
        selectPatientChartOption();

        // Show additional field option if API type sender is selected
        showAdditionalParamOption();

	// Toggle internal note text area
	toggleInternalTextArea();

        if (isViewOnly) {
            return;
        }

        if (document.getElementById('emailRejectedForLength').value === 'true') {
            // The server refused the last send. Mark the fields it reported (where the page can
            // measure them) and wait for the provider; a rejected retry is never auto-sent.
            validateForm();
            return;
        }

        // Auto-send email. Runs last: validateForm() and the submitted form data depend on the
        // chart option, encryption state and internal-comment visibility set just above. Before,
        // an auto-sent email always went with the default chart option and was length-checked
        // against the wrong set of fields.
        autoSendEmail();
    });

    document.addEventListener("keydown", function (event) {
        if (event.key === "Enter" && event.target.tagName.toLowerCase() !== "textarea") {
            event.preventDefault();
        }
    });

    const emailComposeUnconfirmedCopyConfirmMsg = "<carlos:encode value='${emailComposeUnconfirmedCopyConfirm}' context="javaScript"/>";
    const emailComposeSubjectRequiredMsg = "<carlos:encode value='${emailComposeSubjectRequired}' context="javaScript"/>";
    const emailComposeBodyRequiredMsg = "<carlos:encode value='${emailComposeBodyRequired}' context="javaScript"/>";
    const emailComposePasswordRequiredMsg = "<carlos:encode value='${emailComposePasswordRequired}' context="javaScript"/>";
    const emailComposeClueRequiredMsg = "<carlos:encode value='${emailComposeClueRequired}' context="javaScript"/>";
    const emailComposePasswordMinLengthMsg = "<carlos:encode value='${emailComposePasswordMinLength}' context="javaScript"/>";
    const emailComposeSubjectTooLongMsg = "<carlos:encode value='${emailComposeSubjectTooLong}' context="javaScript"/>";
    const emailComposeBodyTooLongMsg = "<carlos:encode value='${emailComposeBodyTooLong}' context="javaScript"/>";
    const emailComposeEncryptedMessageTooLongMsg = "<carlos:encode value='${emailComposeEncryptedMessageTooLong}' context="javaScript"/>";
    const emailComposePasswordTooLongMsg = "<carlos:encode value='${emailComposePasswordTooLong}' context="javaScript"/>";
    const emailComposeClueTooLongMsg = "<carlos:encode value='${emailComposeClueTooLong}' context="javaScript"/>";
    const emailComposeInternalCommentTooLongMsg = "<carlos:encode value='${emailComposeInternalCommentTooLong}' context="javaScript"/>";

    // emailLog column limits, from EmailFieldLengthValidator (the authoritative server-side check).
    // These are checked on submit rather than with maxlength: maxlength silently cuts pasted text
    // and does not flag an over-long pre-filled value, which is the silent loss issue #3905 removed.
    const EMAIL_MAX_SUBJECT_CHARS = <%= EmailFieldLengthValidator.MAX_SUBJECT_CHARS %>;
    const EMAIL_MAX_PASSWORD_CHARS = <%= EmailFieldLengthValidator.MAX_PASSWORD_CHARS %>;
    const EMAIL_MAX_PASSWORD_CLUE_CHARS = <%= EmailFieldLengthValidator.MAX_PASSWORD_CLUE_CHARS %>;
    const EMAIL_MAX_BLOB_TEXT_UTF8_BYTES = <%= EmailFieldLengthValidator.MAX_BLOB_TEXT_UTF8_BYTES %>;
    const emailComposeMinimumRecipientMsg = "<carlos:encode value='${emailComposeMinimumRecipient}' context="javaScript"/>";
    const emailComposeStateOnMsg = "<carlos:encode value='${emailComposeStateOn}' context="javaScript"/>";
    const emailComposeStateOffMsg = "<carlos:encode value='${emailComposeStateOff}' context="javaScript"/>";

    function validateEmailForm() {
        if (!validateForm()) {
            return false;
        }
        if (document.getElementById('unconfirmedEmailCopy').value === 'true' && !confirm(emailComposeUnconfirmedCopyConfirmMsg)) {
            return false;
        }
        ShowSpin(true);
        return true;
    }

    function validateForm() {
        const subjectEmail = document.getElementById('subjectEmail');
        const bodyEmail = document.getElementById('bodyEmail');
        const isEncrypted = document.getElementById('encryptionSwitch').checked;
        const hasEncryptedMessage = document.getElementById('encryptedMessage').value.trim() !== '';
        const isAttachmentEncrypted = document.getElementById('encryptAttachmentSwitch').checked;
        const emailPDFPassword = document.getElementById('emailPDFPassword');
        const emailPDFPasswordClue = document.getElementById('emailPDFPasswordClue');
        const hasAttachments = document.querySelectorAll('.emailAttachmentItem').length > 0;
        const hasSender = document.getElementById('totalSenderEmails') && document.getElementById('totalSenderEmails').value > 0;
        const hasRecipint = document.getElementById('totalRecipintEmails') && document.getElementById('totalRecipintEmails').value > 0;

        if (!hasSender || !hasRecipint) {
            return false;
        }

        const errors = {};

        validateField(subjectEmail, emailComposeSubjectRequiredMsg, errors, 'subjectError');
        validateField(bodyEmail, emailComposeBodyRequiredMsg, errors, 'bodyError');
        if (isEncrypted) {
            if (hasEncryptedMessage) {
                validateField(emailPDFPassword, emailComposePasswordRequiredMsg, errors, 'emailPDFPasswordError');
                validateField(emailPDFPasswordClue, emailComposeClueRequiredMsg, errors, 'emailPDFPasswordClueError');
            } else if (hasAttachments && isAttachmentEncrypted) {
                validateField(emailPDFPassword, emailComposePasswordRequiredMsg, errors, 'emailPDFPasswordError');
                validateField(emailPDFPasswordClue, emailComposeClueRequiredMsg, errors, 'emailPDFPasswordClueError');
            } else {
                clearError('emailPDFPasswordError');
                clearError('emailPDFPasswordClueError');
            }
        }

        // Length limits mirror EmailManager: encryption fields and the internal comment are only
        // stored when they are used, so they are only checked in that case. The additional API
        // parameters (1000 characters) are left to the server-side check. The encrypted message
        // and internal comment have no required-field check, so reset their earlier errors here.
        clearError('encryptedMessageError');
        clearError('internalCommentError');
        checkLength(subjectEmail, 'chars', EMAIL_MAX_SUBJECT_CHARS, emailComposeSubjectTooLongMsg, errors, 'subjectError');
        checkLength(bodyEmail, 'bytes', EMAIL_MAX_BLOB_TEXT_UTF8_BYTES, emailComposeBodyTooLongMsg, errors, 'bodyError');
        if (isEncrypted) {
            checkLength(document.getElementById('encryptedMessage'), 'bytes', EMAIL_MAX_BLOB_TEXT_UTF8_BYTES,
                emailComposeEncryptedMessageTooLongMsg, errors, 'encryptedMessageError');
            if (hasEncryptedMessage || (hasAttachments && isAttachmentEncrypted)) {
                checkLength(withoutControlChars(emailPDFPassword), 'chars', EMAIL_MAX_PASSWORD_CHARS, emailComposePasswordTooLongMsg, errors, 'emailPDFPasswordError');
                checkLength(withoutControlChars(emailPDFPasswordClue), 'chars', EMAIL_MAX_PASSWORD_CLUE_CHARS, emailComposeClueTooLongMsg, errors, 'emailPDFPasswordClueError');
            }
        }
        const addFullNoteOption = document.getElementById('addFullNoteOption');
        if (addFullNoteOption && addFullNoteOption.checked) {
            checkLength(document.getElementById('internalComment'), 'bytes', EMAIL_MAX_BLOB_TEXT_UTF8_BYTES,
                emailComposeInternalCommentTooLongMsg, errors, 'internalCommentError');
        }

        if (Object.keys(errors).length === 0) {
            return true;
        }
        return false;
    }

    function validateField(field, errorMessage, errors, errorElementId) {
        clearError(errorElementId);

        if (field.value.trim() === '') {
            errors[field.name] = errorMessage;
            displayError(errorElementId, errorMessage);
        } else if (field.value.trim().length < 5 && field.id === 'emailPDFPassword') {
            errorMessage = emailComposePasswordMinLengthMsg;
            errors[field.name] = errorMessage;
            displayError(errorElementId, errorMessage);
        }
    }

    // Size of a field as the database will count it: code points for varchar columns (utf8mb4),
    // UTF-8 bytes for the Base64-encoded BLOB columns. A textarea's value uses LF, but form
    // submission sends CRLF, so count line breaks the way the server will receive them.
    function measureLength(value, unit) {
        const submitted = value.replace(/\r\n|\r|\n/g, '\r\n');
        return unit === 'bytes' ? new TextEncoder().encode(submitted).length : Array.from(submitted).length;
    }

    // The password and clue are stored with ASCII control characters (including line breaks)
    // removed, as EmailAttachmentSettings.sanitizePassword does on the server, so count them the
    // same way: a clue with line breaks must not be refused here and accepted there.
    function withoutControlChars(field) {
        return {name: field.name, value: field.value.replace(/[\x00-\x1F\x7F]/g, '')};
    }

    // Flags a field that exceeds its limit. Runs after validateField, so it never replaces an
    // error that validateField already reported for the same field.
    function checkLength(field, unit, limit, messageTemplate, errors, errorElementId) {
        if (!field || errors[field.name]) {
            return;
        }
        const length = measureLength(field.value, unit);
        if (length > limit) {
            const errorMessage = messageTemplate
                .replace('{0}', length.toLocaleString())
                .replace('{1}', limit.toLocaleString());
            errors[field.name] = errorMessage;
            displayError(errorElementId, errorMessage);
        }
    }

    function displayError(errorElementId, errorMessage) {
        const errorElement = document.getElementById(errorElementId);
        errorElement.innerHTML = errorMessage;
        errorElement.parentNode.firstElementChild.classList.add("is-invalid");
        setTimeout(function () {
            errorElement.scrollIntoView({block: 'center'});
        }, 100);
    }

    function clearError(errorElementId) {
        const errorElement = document.getElementById(errorElementId);
        errorElement.innerHTML = '';
        errorElement.parentNode.firstElementChild.classList.remove("is-invalid");
    }

    function showEncryptionOptions() {
        const checkbox = document.getElementById("encryptionSwitch");
        document.getElementById("encryptionOptions").classList.toggle('d-none', !checkbox.checked);
        document.getElementById("isEmailEncrypted").value = checkbox.checked ? "true" : "false";
        document.getElementById("isEncryption").innerHTML = checkbox.checked ? emailComposeStateOnMsg : emailComposeStateOffMsg;
        document.getElementById("isEncryption").classList.toggle("off", !checkbox.checked);
        // Make the risk explicit whenever encryption is turned off: the message and any
        // attachments will leave CARLOS unencrypted, so PHI must not be included.
        document.getElementById("encryptionDisabledWarning").classList.toggle('d-none', checkbox.checked);
    }

    function toggleEncryptAttachmentStatus(checkbox) {
        document.getElementById("isEmailAttachmentEncrypted").value = checkbox.checked ? "true" : "false";
    }

    function removeReceiverEmail(button) {
        let receiverEmailsContainer = document.getElementById("receiverEmailsContainer");
        let formGroup = button.closest('.mb-3');
        if (receiverEmailsContainer.children.length > 1) {
            receiverEmailsContainer.removeChild(formGroup);
        } else {
            alert(emailComposeMinimumRecipientMsg);
        }
    }

    // Open EForm again on sent
    function openEFormAfterSend() {
        // fdid and isOpenEForm are echoed from the send request on the result page, so encode them.
        const isOpenEForm = "${carlos:forJavaScript(isOpenEForm)}" === "true";
        if (isOpenEForm) {
            window.open("${ctx}/eform/efmshowform_data?fdid=${carlos:forJavaScript(carlos:forUriComponent(fdid))}", "_blank", "width=800,height=600");
        }
    }

    // Auto-send email
    function autoSendEmail() {
        const emailComposeForm = document.getElementById('emailComposeForm');
        const isAutoSend = "${isEmailAutoSend}" === "true";
        if (isAutoSend && validateForm()) {
            ShowSpin(true);
            emailComposeForm.submit();
        }
    }

    // Convert attachment size into kb/mb
    function convertAttachmentSize() {
        let sizeElements = document.getElementsByClassName("attachmentSize");

        for (let i = 0; i < sizeElements.length; i++) {
            let attachmentSize;

            let sizeInBytes = parseFloat(sizeElements[i].innerHTML);

            if (isNaN(sizeInBytes) || sizeInBytes <= 0) {
                attachmentSize = '0bytes';
            } else {
                const units = ['bytes', 'KB', 'MB'];
                let j = 0;

                while (sizeInBytes >= 1024 && j < units.length - 1) {
                    sizeInBytes /= 1024;
                    j++;
                }

                attachmentSize = sizeInBytes.toFixed(1) + units[j];
            }

            sizeElements[i].innerHTML = attachmentSize;
        }
    }

    // Display an error if there are 0 senders, 0 recipients, or if the recipients' addresses are invalid.
    function displayErrorOnInvalidEmail() {
        const hasSender = document.getElementById('totalSenderEmails') && document.getElementById('totalSenderEmails').value > 0;
        const hasValidRecipient = document.getElementById('totalRecipintEmails') && document.getElementById('totalRecipintEmails').value > 0;
        const hasInvalidRecipint = document.getElementById('totalInvalidRecipintEmails') && document.getElementById('totalInvalidRecipintEmails').value > 0;

        if (!hasSender || !hasValidRecipient || hasInvalidRecipint) {
            const errorMessageModal = new bootstrap.Modal(document.getElementById('errorMessageModal'));
            errorMessageModal.show();
        }

        if (!hasSender || !hasValidRecipient) {
            disableForm();
        }
    }

    // Select chart option from user's preference
    function selectPatientChartOption() {
        const emailPatientChartOptionValue = document.getElementById('emailPatientChartOption').value;
        const radioButton = document.querySelector('input[name="patientChartOption"][value="' + emailPatientChartOptionValue + '"]');

        // Check the radio button if it exists
        radioButton && (radioButton.checked = true);
    }

    function disableForm() {
        const emailComposeFormFields = document.getElementById("emailComposeForm").getElementsByTagName('*');
        for (let i = 0; i < emailComposeFormFields.length; i++) {
            if (emailComposeFormFields[i].name === "close") {
                continue;
            }
            emailComposeFormFields[i].disabled = true;
        }
    }

    // A sent email opened from the chart: its text can be selected and its attachments opened, nothing changed.
    function lockEmailFields() {
        const form = document.getElementById('emailComposeForm');
        form.querySelectorAll('input, textarea').forEach((field) => { field.readOnly = true; });
        form.querySelectorAll('select, input[type="checkbox"], input[type="radio"], #receiverEmailsContainer button, #additionalParams button')
            .forEach((field) => { field.disabled = true; });
    }

    function openDemographicPage(event) {
        event.preventDefault();
        window.open("${ctx}/demographic/DemographicEdit?demographic_no=${demographicId}", "_blank", "width=1027,height=700");
    }

    function cancelEmail() {
        const transactionType = document.getElementById("transactionType").value;
        if (transactionType === 'DIRECT') {
            window.close();
        }
        const emailComposeForm = document.getElementById("emailComposeForm");
        emailComposeForm.action = "${ctx}/email/emailSendAction?method=cancel";
        emailComposeForm.submit();
    }

    function showAdditionalParamOption() {
        const senderEmailAddress = document.getElementById('senderEmailAddress');
        const selectedSender = senderEmailAddress.options[senderEmailAddress.selectedIndex];
        if (selectedSender === null) {
            return;
        }

        const senderEmailType = selectedSender.getAttribute('data-email-type');
        if (senderEmailType && senderEmailType === "API") {
            document.getElementById('additionalParams').classList.remove('d-none');
        } else {
            document.getElementById('additionalParams').classList.add('d-none');
        }
    }

    function showAdditionalParamsTextBox() {
        document.getElementById('additionalURLParams').classList.toggle('d-none');
    }

    function showErrorAndClose() {
        const errorMessage = document.getElementById('emailErrorMessage').value.replace(/\\n/g, '\n');
        alert(errorMessage);
        // The page can also say that the chart note is missing, which has to be read first.
        if (document.getElementById('chartNoteMissingMessage')) {
            return;
        }
        window.close();
    }

function toggleInternalTextArea() {
	const addFullNoteOption = document.getElementById('addFullNoteOption');
	const internalCommentContainer = document.getElementById('internalCommentContainer');

	if (addFullNoteOption.checked) {
		internalCommentContainer.classList.remove('d-none'); // Show the textarea
	} else {
		internalCommentContainer.classList.add('d-none'); // Hide the textarea
	}
}

</script>
</body>
</html>

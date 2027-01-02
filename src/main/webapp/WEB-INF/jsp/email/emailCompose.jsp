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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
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
<fmt:message key="email.compose.msg.subjectTooLong" var="emailComposeSubjectTooLong"/>
<fmt:message key="email.compose.msg.bodyTooLong" var="emailComposeBodyTooLong"/>
<fmt:message key="email.compose.msg.encryptedMessageTooLong" var="emailComposeEncryptedMessageTooLong"/>
<fmt:message key="email.compose.msg.passwordTooLong" var="emailComposePasswordTooLong"/>
<fmt:message key="email.compose.msg.clueTooLong" var="emailComposeClueTooLong"/>
<fmt:message key="email.compose.msg.internalCommentTooLong" var="emailComposeInternalCommentTooLong"/>
<fmt:message key="email.compose.msg.minimumRecipient" var="emailComposeMinimumRecipient"/>
<fmt:message key="email.compose.state.on" var="emailComposeStateOn"/>
<fmt:message key="email.compose.state.off" var="emailComposeStateOff"/>
<fmt:message key="messenger.ViewMessage.msgSubject" var="emailComposeSubjectPlaceholder"/>
<fmt:message key="email.compose.additionalParams.placeholder" var="emailComposeAdditionalParamsPlaceholder"/>
<fmt:message key="email.compose.chart.internalComment" var="emailComposeInternalCommentPlaceholder"/>
<c:set var="ctx" value="${pageContext.request.contextPath}" scope="page"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${ctx}/images/favicon.ico"/>
    <title><carlos:encode value="${emailComposeTitle}"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/css/email/emailCompose.css"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery.validate-1.21.0.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/email/emailCompose.js" defer="defer"/>
</head>
<body>
<jsp:include page="/WEB-INF/jsp/includes/spinner.jspf" flush="true"/>
<div id="bodyrow" class="container-fluid"
     data-start="email.compose"
     data-slide-up="${not empty isEmailSuccessful ? 'true' : 'false'}"
     data-chart-note-missing="${not empty emailLog and emailLog.chartNoteMissing ? 'true' : 'false'}"
     data-open-eform="${carlos:forHtmlAttribute(isOpenEForm)}"
     data-open-eform-url="${ctx}/eform/efmshowform_data?fdid=${carlos:forUriComponent(fdid)}"
     data-auto-send="${carlos:forHtmlAttribute(isEmailAutoSend)}"
     data-max-subject-chars="${carlos:forHtmlAttribute(emailFieldLimits.maxSubjectChars)}"
     data-max-password-chars="${carlos:forHtmlAttribute(emailFieldLimits.maxPasswordChars)}"
     data-max-password-clue-chars="${carlos:forHtmlAttribute(emailFieldLimits.maxPasswordClueChars)}"
     data-max-blob-text-utf8-bytes="${carlos:forHtmlAttribute(emailFieldLimits.maxBlobTextUtf8Bytes)}"
     data-msg-unconfirmed-copy-confirm="${carlos:forHtmlAttribute(emailComposeUnconfirmedCopyConfirm)}"
     data-msg-subject-required="${carlos:forHtmlAttribute(emailComposeSubjectRequired)}"
     data-msg-body-required="${carlos:forHtmlAttribute(emailComposeBodyRequired)}"
     data-msg-password-required="${carlos:forHtmlAttribute(emailComposePasswordRequired)}"
     data-msg-clue-required="${carlos:forHtmlAttribute(emailComposeClueRequired)}"
     data-msg-password-min-length="${carlos:forHtmlAttribute(emailComposePasswordMinLength)}"
     data-msg-subject-too-long="${carlos:forHtmlAttribute(emailComposeSubjectTooLong)}"
     data-msg-body-too-long="${carlos:forHtmlAttribute(emailComposeBodyTooLong)}"
     data-msg-encrypted-message-too-long="${carlos:forHtmlAttribute(emailComposeEncryptedMessageTooLong)}"
     data-msg-password-too-long="${carlos:forHtmlAttribute(emailComposePasswordTooLong)}"
     data-msg-clue-too-long="${carlos:forHtmlAttribute(emailComposeClueTooLong)}"
     data-msg-internal-comment-too-long="${carlos:forHtmlAttribute(emailComposeInternalCommentTooLong)}"
     data-msg-minimum-recipient="${carlos:forHtmlAttribute(emailComposeMinimumRecipient)}"
     data-msg-state-on="${carlos:forHtmlAttribute(emailComposeStateOn)}"
     data-msg-state-off="${carlos:forHtmlAttribute(emailComposeStateOff)}">

    <div id="bodycolumn" class="col-sm-12">

        <div id="page-header">
            <table id="carlosEmailHeader">
                <tr>
                    <td id="carlosEmailHeaderLeftColumn"><h1><carlos:encode value="${emailComposeTitle}"/></h1></td>
                    <td id="carlosEmailHeaderRightColumn" class="align-right"></td>
                </tr>
            </table>
        </div>

        <div id="page-body">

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
                <%-- A field does not fit the emailLog table (#3905), so nothing was stored or sent. The form
                     below still holds everything that was entered. This panel has only texts and sizes,
                     never what a field contains. --%>
                <div class="alert alert-danger" role="alert" id="emailLengthErrorMessage">
                    <p><fmt:message key="email.compose.msg.fieldsTooLong"/></p>
                    <ul class="mb-0">
                        <c:forEach items="${ emailLengthViolations }" var="violation">
                            <fmt:message key="${ violation.messageKey }" var="violationMsg">
                                <fmt:param value="${ violation.actual }"/>
                                <fmt:param value="${ violation.limit }"/>
                            </fmt:message>
                            <li><carlos:encode value="${violationMsg}"/></li>
                        </c:forEach>
                    </ul>
                </div>
            </c:if>
            <input type="hidden" name="emailRejectedForLength" id="emailRejectedForLength"
                   value="${ not empty emailLengthViolations }"/>
            <input type="hidden" name="isEmailError" id="isEmailError" value="${carlos:forHtmlAttribute(isEmailError)}"/>
            <input type="hidden" id="isEmailViewOnly" value="${ emailViewOnly eq true }"/>
            <input type="hidden" name="emailErrorMessage" id="emailErrorMessage" value="${carlos:forHtmlAttribute(emailErrorMessage)}"/>
            <input type="hidden" name="isEmailSuccessful" id="isEmailSuccessful" value="${carlos:forHtmlAttribute(isEmailSuccessful)}"/>
            <input type="hidden" name="emailPatientChartOption" id="emailPatientChartOption"
                   value="${carlos:forHtmlAttribute(emailPatientChartOption)}"/>
            <input type="hidden" name="totalSenderEmails" id="totalSenderEmails" value="${fn:length(senderAccounts)}"/>
            <input type="hidden" name="totalRecipintEmails" id="totalRecipintEmails"
                   value="${fn:length(receiverEmailList)}"/>
            <input type="hidden" name="totalInvalidRecipintEmails" id="totalInvalidRecipintEmails"
                   value="${fn:length(invalidReceiverEmailList)}"/>

            <form id="emailComposeForm" class="email-compose-form" action="${ctx}/email/SendEmail" method="post"
                  data-on-submit="email-compose.submit" novalidate>
                <input type="hidden" name="demographicId" value="${carlos:forHtmlAttribute(demographicId)}"/>
                <input type="hidden" name="openEFormAfterEmail" value="${carlos:forHtmlAttribute(openEFormAfterEmail)}"/>
                <input type="hidden" name="unconfirmedEmailCopy" id="unconfirmedEmailCopy" value="${ isUnconfirmedEmailCopy eq true }"/>
                <%-- This window's own attachments: the send takes exactly the entry staged under this key,
                     bound to this patient, so another window's compose cannot change them (#4425). --%>
                <input type="hidden" name="emailAttachmentKey" id="emailAttachmentKey"
                       value="${carlos:forHtmlAttribute(emailAttachmentKey)}"/>

                <div class="row g-3">
                    <div class="col-md-6">
                        <div class="card h-100">
                            <div class="card-header">
                                <h5 class="card-title"><fmt:message key="messenger.ViewMessage.msgTo"/></h5>
                            </div>
                            <div class="card-body">
                                <div class="mb-3">
                                    <label class="form-label" for="receiverName"><carlos:encode value="${emailComposePatientLabel}"/></label>
                                    <input class="autocomplete form-control" type="text" name="recipient"
                                           value="${carlos:forHtmlAttribute(receiverName)}" id="receiverName"
                                           placeholder="${carlos:forHtmlAttribute(emailComposeSearchPatientPlaceholder)}"
                                           disabled/>
                                </div>
                                <div id="receiverEmailsContainer">
                                    <c:forEach items="${ receiverEmailList }" var="receiverEmail" varStatus="loop">
                                        <div class="mb-3">
                                            <label class="form-label" for="receiverEmailAddress${loop.count}"><carlos:encode value="${emailComposeEmailAddressesLabel}"/></label>
                                            <div class="input-group">
                                                <input class="form-control" type="email" name="receiverEmailAddress"
                                                       value="${carlos:forHtmlAttribute(receiverEmail)}" id="receiverEmailAddress${loop.count}"
                                                       placeholder="example@example.com" disabled/>
                                                <button type="button" title="${carlos:forHtmlAttribute(emailComposeRemoveEmail)}" class="btn btn-danger"
                                                        data-on-click="email-compose.remove-recipient"><i class="fa-solid fa-xmark"></i>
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
                                    <label class="form-label" for="senderEmailAddress"><carlos:encode value="${emailComposeSenderLabel}"/></label>
                                    <select class="form-select" name="senderConfigId" id="senderEmailAddress"
                                            data-on-change="email-compose.sender-change">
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
                                <h5 class="modal-title" id="errorMessageModalLabel"><carlos:encode value="${empty receiverEmailList or empty senderAccounts ? emailComposeWarning : emailComposeAdditionalEmailAddressData}"/></h5>
                                <button type="button" name="close" class="btn-close" data-bs-dismiss="modal"
                                        aria-label="${carlos:forHtmlAttribute(emailComposeClose)}"></button>
                            </div>
                            <div class="modal-body">
                                <c:if test="${empty senderAccounts}">
                                    <p><carlos:encode value="${emailComposeNoOutgoingEmailAccount}"/></p>
                                    <c:if test="${empty receiverEmailList or not empty invalidReceiverEmailList}">
                                        <hr>
                                    </c:if>
                                </c:if>
                                <c:choose>
                                    <c:when test="${empty receiverEmailList && empty invalidReceiverEmailList}">
                                        <p><carlos:encode value="${emailComposeNoValidEmail}"/>
                                            <carlos:encode value="${emailComposeUpdateDemographic}"/> (<a href="${ctx}/demographic/DemographicEdit?demographic_no=${carlos:forUriComponent(demographicId)}"
                                                                                data-on-click="open-window"
                                                                                data-window="_blank"
                                                                                data-window-size="1027x700"
                                                                                class="alert-link">${carlos:forHtmlContent(receiverName)}</a>)
                                            <carlos:encode value="${emailComposeAndTryAgain}"/></p>
                                    </c:when>
                                    <c:when test="${empty receiverEmailList && not empty invalidReceiverEmailList}">
                                        <p><carlos:encode value="${emailComposeNoValidEmail}"/>
                                            <carlos:encode value="${emailComposeAdditionalSnippets}"/> <a
                                                    href="${ctx}/demographic/DemographicEdit?demographic_no=${carlos:forUriComponent(demographicId)}"
                                                    data-on-click="open-window"
                                                    data-window="_blank"
                                                    data-window-size="1027x700"
                                                    class="alert-link">${carlos:forHtmlContent(receiverName)}</a></p>
                                        <ul>
                                            <c:forEach items="${ invalidReceiverEmailList }" var="invalidEmail">
                                                <li>${carlos:forHtml(invalidEmail)}</li>
                                            </c:forEach>
                                        </ul>
                                    </c:when>
                                    <c:when test="${not empty invalidReceiverEmailList}">
                                        <p><strong><carlos:encode value="${emailComposeWarning}"/>:</strong> <carlos:encode value="${emailComposeWarningAdditionalSnippets}"/>
                                            <a href="${ctx}/demographic/DemographicEdit?demographic_no=${carlos:forUriComponent(demographicId)}"
                                               data-on-click="open-window"
                                               data-window="_blank"
                                               data-window-size="1027x700"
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
                                    <p><carlos:encode value="${emailComposeCorrectEmailBeforeProceeding}"/></p>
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
                                    <input class="form-control" type="text" name="subjectEmail" id="subjectEmail"
                                           placeholder="${carlos:forHtmlAttribute(emailComposeSubjectPlaceholder)}" value="${carlos:forHtmlAttribute(subjectEmail)}"
                                           autocomplete="off"/>
                                    <div class="error-message" id="subjectError"></div>
                                </div>
                            </div>
                        </div>
                    </div>
                    <div class="card-footer text-danger">
                        <span class="fa-solid fa-triangle-exclamation me-2"></span> <carlos:encode value="${emailComposeUnencryptedSubject}"/>
                    </div>
                </div>

                <div class="card mt-4">
                    <div class="card-header">
                        <h5 class="card-title"><label class="mb-0" for="bodyEmail"><carlos:encode value="${emailComposeBodyLabel}"/></label></h5>
                    </div>
                    <div class="card-body">
                        <div class="container">
                            <div class="row">
                                <div class="col-sm-12">
                                    <label class="visually-hidden" for="bodyEmail"><carlos:encode value="${emailComposeBodyLabel}"/></label>
                                    <textarea class="form-control" name="bodyEmail" id="bodyEmail" rows="7"
                                              placeholder="${carlos:forHtmlAttribute(emailComposeBodyPlaceholder)}">${carlos:forHtml(bodyEmail)}</textarea>
                                    <div class="error-message" id="bodyError"></div>
                                </div>
                            </div>
                        </div>
                    </div>
                    <div class="card-footer text-danger">
                        <span class="fa-solid fa-triangle-exclamation me-2"></span> <carlos:encode value="${emailComposeUnencryptedBody}"/>
                    </div>
                </div>

                <div class="card mt-4">
                    <div class="card-header d-flex justify-content-between align-items-center">
                        <h5 class="card-title mb-0">
                            <span class="fa-solid fa-lock"></span> <carlos:encode value="${emailComposeEncryptionLabel}"/>
                            <span id="encryptionOptionsInfo"
                                  class="fa-solid fa-circle-info"
                                  data-bs-toggle="tooltip"
                                  data-bs-placement="right"
                                  title="${carlos:forHtmlAttribute(emailComposeEncryptionTooltip)}"></span>
                        </h5>
                        <div class="form-check form-switch mb-0">
                            <input class="form-check-input" type="checkbox" id="encryptionSwitch"
                                   data-on-click="email-compose.toggle-encryption" ${ isEmailEncrypted ? 'checked' : '' }>
                            <%-- Rendered from the same flag as the switch: the page script only corrects these when it
                                 reaches showEncryptionOptions(), and it returns early on an error or a send result. --%>
                            <label class="form-check-label${ isEmailEncrypted ? '' : ' off' }" for="encryptionSwitch"
                                   id="isEncryption"><carlos:encode value="${ isEmailEncrypted ? emailComposeStateOn : emailComposeStateOff }"/></label>
                        </div>
                    </div>
                    <div class="alert alert-danger rounded-0 border-0 mb-0 d-flex align-items-center ${ isEmailEncrypted ? 'd-none' : '' }" id="encryptionDisabledWarning" role="alert">
                        <span class="fa-solid fa-triangle-exclamation me-2"></span> <carlos:encode value="${emailComposeEncryptionDisabledWarning}"/>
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
                                    <label for="encryptedMessage"><carlos:encode value="${emailComposeEncryptedMessageLabel}"/> <span id="encryptedMessageInfo" class="fa-solid fa-circle-info"
                                                                   data-bs-toggle="tooltip" data-bs-placement="right"
                                                                   title="${carlos:forHtmlAttribute(emailComposeEncryptedMessageTooltip)}"></span></label>
                                    <textarea class="form-control" name="encryptedMessage" id="encryptedMessage"
                                              rows="5" placeholder="${carlos:forHtmlAttribute(emailComposeEncryptedMessagePlaceholder)}">${carlos:forHtml(encryptedMessageEmail)}</textarea>
                                    <div class="error-message" id="encryptedMessageError"></div>
                                </div>
                            </div>
                            <div class="row mt-3 mb-3 align-items-center">
                                <div class="col-sm-3">
                                    <label class="col-form-label" for="emailPDFPassword"><carlos:encode value="${emailComposePasswordLabel}"/></label>
                                </div>
                                <div class="col-sm-9">
                                    <input class="form-control" type="text" name="emailPDFPassword"
                                           id="emailPDFPassword" placeholder="${carlos:forHtmlAttribute(emailComposePasswordPlaceholder)}"
                                           value="${carlos:forHtmlAttribute(emailPDFPassword)}"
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
                                    <label class="col-form-label" for="emailPDFPasswordClue"><carlos:encode value="${emailComposeClueLabel}"/> <span id="clueInfo" class="fa-solid fa-circle-info" data-bs-toggle="tooltip"
                                                      data-bs-placement="right"
                                                      title="${carlos:forHtmlAttribute(emailComposeClueTooltip)}"></span></label>
                                </div>
                                <div class="col-sm-9">
                                    <textarea class="form-control" name="emailPDFPasswordClue" id="emailPDFPasswordClue"
                                              rows="2" placeholder="${carlos:forHtmlAttribute(emailComposeCluePlaceholder)}">${carlos:forHtml(emailPDFPasswordClue)}</textarea>
                                    <div class="error-message" id="emailPDFPasswordClueError"></div>
                                </div>
                            </div>
                            <div class="row mt-3 mb-3 align-items-center">
                                <div class="col-sm-3">
                                    <label class="col-form-label" for="encryptAttachmentSwitch"><carlos:encode value="${emailComposeEncryptAttachmentsLabel}"/> <span id="encryptAttachmentInfo" class="fa-solid fa-circle-info"
                                                                     data-bs-toggle="tooltip" data-bs-placement="right"
                                                                     title="${carlos:forHtmlAttribute(emailComposeEncryptAttachmentsTooltip)}"></span></label>
                                </div>
                                <div class="col-sm-9">
                                    <div class="form-check form-switch">
                                        <input class="form-check-input" type="checkbox" id="encryptAttachmentSwitch"
                                               data-on-click="email-compose.toggle-encrypt-attachment" ${ isEmailAttachmentEncrypted ? 'checked' : '' }>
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
                            <carlos:encode value="${emailComposeAdditionalOptions}"/>
                        </h5>
                    </div>
                    <div class="card-body">
                        <div class="container">
                            <div class="row">
                                <div class="col-sm-12">
                                    <label><carlos:encode value="${emailComposeChartOptions}"/></label>
                                    <div class="form-check">
                                        <input class="form-check-input" type="radio" name="patientChartOption" id="doNotAddAsNoteOption" value="doNotAddAsNote" data-on-click="email-compose.toggle-internal-note">
                                        <label class="form-check-label" for="doNotAddAsNoteOption">
                                            <fmt:message key="email.compose.chart.doNotAdd"/>
                                        </label>
                                    </div>
                                    <div class="form-check">
                                        <input class="form-check-input" type="radio" name="patientChartOption" id="addFullNoteOption" value="addFullNote" checked data-on-click="email-compose.toggle-internal-note">
                                        <label class="form-check-label" for="addFullNoteOption">
                                            <fmt:message key="email.compose.chart.addNote"/>
                                        </label>
                                        <div id="internalCommentContainer" class="d-none">
                                            <textarea class="form-control" id="internalComment" name="internalComment" placeholder="${carlos:forHtmlAttribute(emailComposeInternalCommentPlaceholder)}" rows="3">${carlos:forHtml(internalComment)}</textarea>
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
                                                    <iframe id="emailAttachmentPDF${loop.count}"
                                                            title="Attachment preview: ${carlos:forHtmlAttribute(emailAttachment.fileName)}"
                                                            src="${ctx}/previewPreparedPdf?previewToken=${carlos:forUriComponent(emailAttachment.previewToken)}"
                                                            class="email-attachment-preview-frame"></iframe>
                                                    <p class="text-muted mb-0 mt-1">
                                                        <a href="${ctx}/previewPreparedPdf?previewToken=${carlos:forUriComponent(emailAttachment.previewToken)}"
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
                                data-on-click="email-compose.toggle-additional-params"><carlos:encode value="${emailComposeAddAdditionalParameters}"/>
                        </button>
                    </div>
                    <div class="col-sm-9">
                        <input type="text" class="form-control ${ not empty emailAdditionalParams ? '' : 'd-none' }"
                               name="additionalURLParams" id="additionalURLParams"
                               placeholder="${carlos:forHtmlAttribute(emailComposeAdditionalParamsPlaceholder)}"
                               value="${carlos:forHtmlAttribute(emailAdditionalParams)}">
                    </div>
                </div>

                <div class="container mt-4" id="form-control-buttons">
                    <div class="row">
                        <div class="col-sm-12">
                            <c:choose>
                                <c:when test="${ emailViewOnly }">
                                    <button type="button" id="btnClose" class="btn btn-danger btn-md float-end"
                                            name="close" data-on-click="close-window"><carlos:encode value="${emailComposeClose}"/></button>
                                </c:when>
                                <c:otherwise>
                                    <button type="submit" id="btnSend" class="btn btn-primary btn-md float-end" value="${carlos:forHtmlAttribute(emailComposeSend)}">
                                        <span class="btn-label"><i class="fa-solid fa-location-arrow"></i></span>
                                        <carlos:encode value="${emailComposeSend}"/>
                                    </button>
                                    <button type="submit" id="btnCancel" form="cancelEmailForm"
                                            class="btn btn-danger btn-md float-end" value="${carlos:forHtmlAttribute(emailComposeCancel)}" name="close">
                                        <span class="btn-label"><i class="fa-solid fa-xmark"></i></span>
                                        <carlos:encode value="${emailComposeCancel}"/>
                                    </button>
                                </c:otherwise>
                            </c:choose>
                        </div>
                    </div>
                </div>
            </form>
            <form id="cancelEmailForm" action="${ctx}/email/CancelEmail" method="post">
                <input type="hidden" name="emailAttachmentKey" value="${carlos:forHtmlAttribute(emailAttachmentKey)}"/>
                <input type="hidden" name="fdid" value="${carlos:forHtmlAttribute(fdid)}"/>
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
                            <p class="mt-1" id="windowCloseMessage"><carlos:encode value="${emailComposeWindowClosing}"/></p>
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
            <input type="button" class="btn btn-danger btn-md float-end" value="${carlos:forHtmlAttribute(emailComposeClose)}" data-on-click="close-window"/>
        </c:if>
    </div>
</div>
</body>
</html>

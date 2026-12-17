<!DOCTYPE html>

<%--
  Purpose: Presents the provider-to-patient email composer.
  Key features: Selects sender and recipients, composes one message, controls message and
  attachment encryption, manages attachments, and displays send or validation results.
  Request attributes: senderAccounts, receiverEmailList, invalidReceiverEmailList, message,
  footerEmail, emailAttachmentList, isEmailEncrypted,
  isEmailAttachmentEncrypted, and emailLog.
  Request parameters: demographicId, transactionType, senderConfigId, subjectEmail, message,
  footerEmail, isEmailEncrypted, isEmailAttachmentEncrypted, and patientChartOption.
  @since 2023-12-21
--%>

<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>



<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<%@ page import="io.github.carlos_emr.carlos.email.core.EmailFieldLengthValidator" %>
<fmt:setBundle basename="oscarResources"/>
<%@ page import="io.github.carlos_emr.carlos.integration.patientportal.PortalEmailDeliveryService" %>
<%@ page import="io.github.carlos_emr.carlos.email.core.EmailFooterHtml" %>
<%@ page import="io.github.carlos_emr.carlos.integration.patientportal.PatientPortalConfigurationException" %>
<%
    // A malformed setting must not break unencrypted email. Treat it as portal delivery so no
    // manual password is collected; the send path refuses encrypted email until it is fixed.
    boolean portalEmailMisconfigured = false;
    boolean portalEmailEnabled;
    try {
        portalEmailEnabled = PortalEmailDeliveryService.isEnabled();
    } catch (PatientPortalConfigurationException malformed) {
        portalEmailEnabled = true;
        portalEmailMisconfigured = true;
    }
    request.setAttribute("portalEmailEnabled", portalEmailEnabled);
    request.setAttribute("portalEmailMisconfigured", portalEmailMisconfigured);
%>
<c:set var="portalDeliveryNeedsRecovery" value="${not empty emailLog and emailLog.portalDeliveryUnresolved}"/>


<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <fmt:message key="email.compose.title" var="emailComposeTitle"/>
    <fmt:message key="email.compose.msg.sentTo" var="emailComposeSentTo"/>
    <fmt:message key="email.compose.msg.acceptedForDelivery" var="emailComposeAcceptedForDelivery"/>
    <fmt:message key="email.compose.msg.acceptedNotDelivered" var="emailComposeAcceptedNotDelivered"/>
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
    <fmt:message key="email.compose.heading.message" var="emailComposeMessageLabel"/>
    <fmt:message key="email.compose.placeholder.message" var="emailComposeMessagePlaceholder"/>
    <fmt:message key="email.compose.msg.encryptedMessageNotice" var="emailComposeEncryptedMessageNotice"/>
    <fmt:message key="email.compose.footer.heading" var="emailComposeFooterLabel"/>
    <fmt:message key="email.compose.footer.help" var="emailComposeFooterHelp"/>
    <fmt:message key="email.compose.msg.unencryptedSubject" var="emailComposeUnencryptedSubject"/>
    <fmt:message key="email.compose.msg.encryptionDisabledWarning" var="emailComposeEncryptionDisabledWarning"/>
    <fmt:message key="email.compose.modal.disableEncryption.title" var="emailComposeDisableEncryptionTitle"/>
    <fmt:message key="email.compose.modal.disableEncryption.body" var="emailComposeDisableEncryptionBody"/>
    <fmt:message key="email.compose.modal.disableEncryption.confirm" var="emailComposeDisableEncryptionConfirm"/>
    <fmt:message key="email.compose.modal.disableEncryption.cancel" var="emailComposeDisableEncryptionCancel"/>
    <fmt:message key="email.compose.label.encryption" var="emailComposeEncryptionLabel"/>
    <fmt:message key="email.compose.tooltip.encryption" var="emailComposeEncryptionTooltip"/>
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
    <%-- One number for the auto-close after a send: the timer at the end of this page and the
         message that announces it, so the two cannot drift apart again. A number, not the text "8":
         the Polish message picks its word for "seconds" by the number and fails on text. --%>
    <c:set var="windowCloseSeconds" value="${8}"/>
    <fmt:message key="email.compose.msg.windowClosing" var="emailComposeWindowClosing">
        <fmt:param value="${windowCloseSeconds}"/>
    </fmt:message>
    <fmt:message key="email.compose.btn.close" var="emailComposeClose"/>
    <fmt:message key="email.compose.msg.subjectRequired" var="emailComposeSubjectRequired"/>
    <fmt:message key="email.compose.msg.messageRequired" var="emailComposeMessageRequired"/>
    <fmt:message key="email.compose.portal.misconfigured" var="emailComposePortalMisconfigured"/>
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
    <fmt:message key="email.compose.label.consentOverride" var="emailComposeConsentOverrideLabel"/>
    <fmt:message key="email.compose.label.consentOverrideReason" var="emailComposeConsentOverrideReasonLabel"/>
    <fmt:message key="email.compose.msg.consentOverrideReasonRequired" var="emailComposeConsentOverrideReasonRequired"/>
    <c:if test="${not empty emailConsentMessageKey}">
        <fmt:message key="${emailConsentMessageKey}" var="emailConsentStatusLabel"/>
    </c:if>
    <fmt:message key="email.compose.state.on" var="emailComposeStateOn"/>
    <fmt:message key="email.compose.state.off" var="emailComposeStateOff"/>
    <fmt:message key="email.compose.msg.pendingResendWarning" var="emailComposePendingResendWarning"/>
    <fmt:message key="email.compose.msg.statusTrackingFailed" var="emailComposeStatusTrackingFailed"/>
    <fmt:message key="email.compose.msg.deliveryUnconfirmed" var="emailComposeDeliveryUnconfirmed"/>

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
    <%-- Keep failed sends editable for retry; only a successful send collapses the composer. --%>
    <c:if test="${ isEmailSuccessful eq true or isEmailDeliveryUnconfirmed eq true or portalDeliveryNeedsRecovery }">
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

            <c:if test="${isPendingEmailResend}">
                <div class="alert alert-warning" id="emailResendWarning" role="alert">
                    <span class="fa-solid fa-triangle-exclamation" aria-hidden="true"></span>
                    ${carlos:forHtml(emailComposePendingResendWarning)}
                </div>
                <input type="hidden" id="emailResendWarningMessage"
                       value="${carlos:forHtmlAttribute(emailComposePendingResendWarning)}"/>
            </c:if>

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
            <input type="hidden" name="isEmailError" id="isEmailError"
                   value="${carlos:forHtmlAttribute(isEmailError)}"/>
            <input type="hidden" name="isEmailComposeStateError" id="isEmailComposeStateError"
                   value="${carlos:forHtmlAttribute(isEmailComposeStateError)}"/>
            <input type="hidden" name="emailErrorMessage" id="emailErrorMessage"
                   value="${carlos:forHtmlAttribute(emailErrorMessage)}"/>
            <input type="hidden" name="isEmailSuccessful" id="isEmailSuccessful"
                   value="${carlos:forHtmlAttribute(isEmailSuccessful)}"/>
            <input type="hidden" name="isEmailStatusRecorded" id="isEmailStatusRecorded" value="${carlos:forHtmlAttribute(isEmailStatusRecorded)}"/>
            <input type="hidden" name="emailPatientChartOption" id="emailPatientChartOption"
                   value="${carlos:forHtmlAttribute(empty param.emailPatientChartOption ? emailPatientChartOption : param.emailPatientChartOption)}"/>
            <input type="hidden" name="totalSenderEmails" id="totalSenderEmails" value="${fn:length(senderAccounts)}"/>
            <input type="hidden" name="totalRecipintEmails" id="totalRecipintEmails"
                   value="${fn:length(receiverEmailList)}"/>
            <input type="hidden" name="totalInvalidRecipintEmails" id="totalInvalidRecipintEmails"
                   value="${fn:length(invalidReceiverEmailList)}"/>
            <c:if test="${isEmailComposeStateError}">
                <div class="alert alert-danger mt-3" role="alert">
                    ${carlos:forHtmlContent(emailErrorMessage)}
                </div>
            </c:if>

            <c:if test="${not empty myCarlosRouteDocumentId}">
                <div class="alert alert-info" id="mycarlos-compose-route">
                    <a class="btn btn-outline-primary" href="${carlos:forHtmlAttribute(ctx)}/demographic/PortalDelivery?demographicNo=${carlos:forUriComponent(demographicId)}&amp;documentId=${carlos:forUriComponent(myCarlosRouteDocumentId)}">
                        <fmt:message key="mycarlos.delivery.route"/>
                    </a>
                </div>
            </c:if>
            <c:if test="${myCarlosRouteUnavailable}"><p class="alert alert-warning"><fmt:message key="mycarlos.delivery.unavailable"/></p></c:if>

            <form id="emailComposeForm" class="email-compose-form" action="${carlos:forHtmlAttribute(emailSendAction)}" method="post"
                  onsubmit="return validateEmailForm()" novalidate>
                <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
                <input type="hidden" name="demographicId" value="${carlos:forHtmlAttribute(demographicId)}"/>
                <input type="hidden" name="fdid" value="${carlos:forHtmlAttribute(fdid)}"/>
                <input type="hidden" name="fid" id="fid" value="${carlos:forHtmlAttribute(fid)}"/>
                <input type="hidden" name="openEFormAfterEmail"
                       value="${carlos:forHtmlAttribute(openEFormAfterEmail)}"/>
                <input type="hidden" name="deleteEFormAfterEmail"
                       value="${carlos:forHtmlAttribute(deleteEFormAfterEmail)}"/>
                <input type="hidden" name="transactionType" id="transactionType"
                       value="${carlos:forHtmlAttribute(transactionType)}"/>
                <input type="hidden" name="emailPDFPasswordToken"
                       value="${carlos:forHtmlAttribute(emailPDFPasswordToken)}"/>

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
                                <span class="fa-solid fa-triangle-exclamation"></span> ${carlos:forHtml(emailConsentName)}: <b>${emailConsentStatusLabel}</b>
                                <input type="hidden" name="emailConsentName" value="${carlos:forHtmlAttribute(emailConsentName)}"/>
                                <input type="hidden" name="emailConsentStatus" value="${carlos:forHtmlAttribute(emailConsentStatus)}"/>
                                <c:if test="${emailConsentStatus eq 'UNKNOWN'}">
                                    <div class="form-check mt-2">
                                        <input class="form-check-input" type="checkbox" name="consentOverride" id="consentOverride" value="true" ${consentOverride ? 'checked' : ''}/>
                                        <label class="form-check-label" for="consentOverride">${emailComposeConsentOverrideLabel}</label>
                                    </div>
                                    <label class="form-label mt-2" for="consentOverrideReason">${emailComposeConsentOverrideReasonLabel}</label>
                                    <textarea class="form-control" name="consentOverrideReason" id="consentOverrideReason" rows="2" maxlength="255"><carlos:encode value="${consentOverrideReason}"/></textarea>
                                    <div class="invalid-feedback d-block" id="consentOverrideReasonError"></div>
                                </c:if>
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
                                        aria-label="${carlos:forHtmlAttribute(emailComposeClose)}"></button>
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

                <%-- Message + encryption combined into a single card (issue #3118 follow-up): the one
                     "Message" field and the controls that govern its protection now live together — the
                     encryption toggle in this header, and the password / clue / encrypt-attachments in the
                     body below. Delivery is governed entirely by the toggle: when encryption is ON the
                     message is rendered into the password-protected PDF (server-side routing in
                     EmailSend2Action maps it to encryptedMessage) and the visible email body is a fixed,
                     PHI-free notice; when OFF it is sent as the cleartext MIME body. The initial value is
                     seeded server-side into the "message" request attribute (from bodyEmail/encryptedMessage
                     on compose and resend) so the client can never populate both channels. The encryption
                     control ids are unchanged, so showEncryptionOptions() keeps swapping the options and
                     footer notice/warning on toggle to keep the protection unambiguous. --%>
                <div class="card mt-4">
                    <div class="card-header d-flex justify-content-between align-items-center">
                        <h5 class="card-title mb-0">${emailComposeMessageLabel}</h5>
                        <div class="d-flex align-items-center gap-2">
                            <span class="fa-solid fa-lock"></span>
                            <span>${emailComposeEncryptionLabel}</span>
                            <span id="encryptionOptionsInfo" class="fa-solid fa-circle-info"
                                  data-bs-toggle="tooltip" data-bs-placement="right"
                                  title="${carlos:forHtmlAttribute(emailComposeEncryptionTooltip)}"></span>
                            <div class="form-check form-switch mb-0">
                                <input class="form-check-input" type="checkbox" id="encryptionSwitch"
                                       onClick="showEncryptionOptions()" ${ isEmailEncrypted ? 'checked' : '' }>
                                <label class="form-check-label${ isEmailEncrypted ? '' : ' off' }" for="encryptionSwitch" id="isEncryption">${ isEmailEncrypted ? emailComposeStateOn : emailComposeStateOff }</label>
                            </div>
                        </div>
                    </div>
                    <div class="card-body">
                        <div class="container">
                            <div class="row">
                                <div class="col-sm-12">
                                    <%-- Visually-hidden label: the visible "Message" heading lives in the card
                                         header, but the textarea still needs a programmatically associated label
                                         for accessibility (SonarCloud Web:InputWithoutLabelCheck). The submitted
                                         content is preserved across a failed-send re-render server-side, by
                                         EmailSend2Action re-seeding the "message" request attribute. --%>
                                    <label for="message" class="visually-hidden">${emailComposeMessageLabel}</label>
                                    <textarea class="form-control" name="message" id="message" rows="7"
                                              placeholder="${carlos:forHtmlAttribute(emailComposeMessagePlaceholder)}"><carlos:encode value="${message}"/></textarea>
                                    <div class="error-message" id="messageError"></div>
                                </div>
                            </div>
                        </div>
                    </div>
                    <div class="card-footer text-success ${ isEmailEncrypted ? '' : 'd-none' }" id="messageEncryptedNotice">
                        <span class="fa-solid fa-lock me-2"></span> ${emailComposeEncryptedMessageNotice}
                    </div>
                    <%-- Encryption controls for the message above (issue #3118 follow-up): the disable-off
                         warning plus the password / clue / encrypt-attachments controls now live in this
                         same card, governed by the encryption toggle in the header. Ids are unchanged so
                         showEncryptionOptions() keeps toggling them. --%>
                    <div class="alert alert-danger rounded-0 border-0 mb-0 d-flex align-items-center ${ isEmailEncrypted ? 'd-none' : '' }" id="encryptionDisabledWarning" role="alert">
                        <span class="fa-solid fa-triangle-exclamation me-2"></span> ${emailComposeEncryptionDisabledWarning}
                    </div>
                    <div class="card-body ${ isEmailEncrypted ? '' : 'd-none' }" id="encryptionOptions">
                        <c:if test="${portalEmailMisconfigured}">
                            <div class="alert alert-danger" role="alert"><fmt:message key="email.compose.portal.misconfigured"/></div>
                        </c:if>
                        <c:if test="${portalEmailEnabled and not portalEmailMisconfigured}">
                            <p><fmt:message key="email.compose.portal.notice"/></p>
                        </c:if>
                        <div class="container">
                            <%-- The message content itself now lives in the single "Message" field above;
                                 this card only carries the password / clue / encrypt-attachments controls
                                 that govern how that message (and any attachments) are protected. --%>
                            <div class="row mt-3 mb-3 align-items-center ${portalEmailEnabled ? 'd-none' : ''}">
                                <div class="col-sm-3">
                                    <label class="col-form-label" for="emailPDFPassword">${emailComposePasswordLabel}</label>
                                </div>
                                <div class="col-sm-9">
                                    <input class="form-control" type="text"
                                           id="emailPDFPassword" placeholder="${emailComposePasswordPlaceholder}"
                                           value="${carlos:forHtmlAttribute(portalEmailEnabled ? '' : emailPDFPassword)}"
                                           autocomplete="off" spellcheck="false" autocapitalize="none"
                                           autocorrect="off" readonly/>
                                    <div class="error-message" id="emailPDFPasswordError"></div>
                                </div>
                            </div>
                            <div class="row mt-3 mb-3 align-items-center ${portalEmailEnabled ? 'd-none' : ''}">
                                <div class="col-sm-3">
                                    <label class="col-form-label" for="emailPDFPasswordClue">${emailComposeClueLabel} <span id="clueInfo" class="fa-solid fa-circle-info" data-bs-toggle="tooltip"
                                                      data-bs-placement="right"
                                                      title="${emailComposeClueTooltip}"></span></label>
                                </div>
                                <div class="col-sm-9">
                                    <textarea class="form-control" id="emailPDFPasswordClue"
                                              rows="2" placeholder="${emailComposeCluePlaceholder}" readonly>${carlos:forHtmlContent(portalEmailEnabled ? '' : emailPDFPasswordClue)}</textarea>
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

                <%-- Personal text is optional; the trusted clinic snapshot below is read-only. --%>
                <div class="card mt-4">
                    <div class="card-header d-flex justify-content-between align-items-center">
                        <h5 class="card-title mb-0" id="footerEmailLabel">${emailComposeFooterLabel}</h5>
                        <button type="button" class="btn btn-outline-primary btn-sm" id="footerEmailEdit"
                                data-bs-toggle="modal" data-bs-target="#footerEditorModal"
                                data-footer-editor-target="footerEmail" data-footer-editor-preview="footerEmailPreview"
                                aria-describedby="footerEmailHelp">
                            <fmt:message key="email.footerEditor.open"/></button>
                    </div>
                    <div class="card-body">
                        <input type="hidden" name="footerEmail" id="footerEmail" value="<carlos:encode value='${footerEmail}' context='htmlAttribute'/>"/>
                        <div id="footerEmailPreview" class="footer-editor-mail" style="white-space: pre-wrap;" aria-labelledby="footerEmailLabel"
                             data-empty-text="<fmt:message key='email.footerEditor.none'/>"><%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlContent(EmailFooterHtml.toPlainText(EmailFooterHtml.clean((String) request.getAttribute("footerEmail")))) %></div>
                    </div>
                    <div class="card-body border-top">
                        <div class="form-check">
                            <input type="hidden" name="personalFooterRevision" value="${carlos:forHtmlAttribute(personalFooterRevision)}"/>
                            <input type="checkbox" class="form-check-input" id="saveFooterAsMine" name="saveFooterAsMine"
                                   value="true" ${param.saveFooterAsMine eq 'true' ? 'checked' : ''}>
                            <label class="form-check-label" for="saveFooterAsMine"><fmt:message key="email.compose.footer.saveAsMine"/></label>
                        </div>
                        <%-- "Edit my saved personal footer" opens this page's footer window in server-save mode: it
                             reads and saves the saved footer, not this email's (Ben's demo of 15 Oct 2026), and gives
                             the hidden revision above the new one. Without the window's scripts it stays a link to
                             My Email Footer. --%>
                        <c:set var="myFooterScopeText"><fmt:message key="email.footerEditor.scopeMine"/></c:set>
                        <c:set var="myFooterApplyText"><fmt:message key="email.footerEditor.save"/></c:set>
                        <c:set var="myFooterSavedText"><fmt:message key="email.compose.footer.savedMineThisEmailKept"/></c:set>
                        <a href="${ctx}/email/myEmailFooter" target="_blank" rel="noopener noreferrer" class="small" id="myFooterEdit"
                           data-bs-toggle="modal" data-bs-target="#footerEditorModal"
                           data-footer-editor-load="${carlos:forHtmlAttribute(ctx)}/email/myEmailFooter"
                           data-footer-editor-remote-save="${carlos:forHtmlAttribute(ctx)}/email/saveMyEmailFooter"
                           data-footer-editor-scope-text="${carlos:forHtmlAttribute(myFooterScopeText)}"
                           data-footer-editor-apply-text="${carlos:forHtmlAttribute(myFooterApplyText)}"
                           data-footer-editor-saved-text="${carlos:forHtmlAttribute(myFooterSavedText)}"
                           data-footer-editor-revision-field="personalFooterRevision"
                           data-footer-editor-status="myFooterSavedStatus">
                            <fmt:message key="email.compose.footer.myFooterLink"/></a>
                        <p class="form-text text-success d-none mb-0" role="status" id="myFooterSavedStatus"></p>
                        <c:if test="${footerSaveAsMineNotDone}"><p class="form-text text-warning"><fmt:message key="email.compose.footer.saveAsMineNotDone"/></p></c:if>
                    </div>
                    <div class="card-footer text-danger" id="footerEmailHelp">
                        <span class="fa-solid fa-triangle-exclamation me-2"></span> ${emailComposeFooterHelp}
                    </div>
                </div>
                <div class="card shadow-sm rounded mt-3 mb-3" id="clinicFooterCard">
                    <div class="card-body">
                        <h5><fmt:message key="email.compose.footer.clinicHeading"/></h5>
                        <c:choose>
                            <c:when test="${clinicFooterOff}">
                                <p class="small text-muted" id="clinicFooterOffNote"><fmt:message key="email.compose.footer.clinicOff"/></p>
                            </c:when>
                            <c:otherwise>
                        <p class="small"><fmt:message key="email.compose.footer.clinicReadonly"/></p>
                        <div class="d-flex align-items-start" style="gap: 12px;">
                            <c:if test="${not empty clinicFooterLogoPreview}">
                                <img src="${carlos:forHtmlAttribute(clinicFooterLogoPreview)}" alt=""
                                     style="display: block; max-width: 160px; height: auto; flex-shrink: 0;"/>
                            </c:if>
                            <div id="clinicFooterPreview" class="footer-editor-mail" style="white-space: pre-wrap; min-width: 0;"
                                 data-footer-html="${carlos:forHtmlAttribute(clinicFooter)}"><%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlContent(EmailFooterHtml.toPlainText((String) request.getAttribute("clinicFooter"))) %></div>
                        </div>
                            </c:otherwise>
                        </c:choose>
                        <c:if test="${clinicFooterMissing}">
                            <p class="alert alert-warning mt-2"><fmt:message key="email.compose.footer.clinicRequired"/></p>
                        </c:if>
                    </div>
                </div>

                <%-- Confirmation gate shown when the provider turns encryption OFF. Disabling encryption
                     sends the message and any attachments as unencrypted plain text, so require an explicit
                     acknowledgement before applying it; dismissing/cancelling reverts the toggle to ON
                     (see showEncryptionOptions / confirmDisableEncryption). --%>
                <div class="modal fade" id="disableEncryptionModal" tabindex="-1"
                     aria-labelledby="disableEncryptionModalLabel" aria-hidden="true">
                    <div class="modal-dialog">
                        <div class="modal-content">
                            <div class="modal-header">
                                <h5 class="modal-title text-danger" id="disableEncryptionModalLabel">
                                    <span class="fa-solid fa-triangle-exclamation me-2"></span>${emailComposeDisableEncryptionTitle}
                                </h5>
                                <button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="${carlos:forHtmlAttribute(emailComposeClose)}"></button>
                            </div>
                            <div class="modal-body">
                                <p class="mb-0">${emailComposeDisableEncryptionBody}</p>
                            </div>
                            <div class="modal-footer">
                                <button type="button" class="btn btn-secondary" data-bs-dismiss="modal">${emailComposeDisableEncryptionCancel}</button>
                                <button type="button" class="btn btn-danger" id="confirmDisableEncryptionBtn" onclick="confirmDisableEncryption()">${emailComposeDisableEncryptionConfirm}</button>
                            </div>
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
                                                            src="${carlos:forHtmlAttribute(ctx)}/previewDocs?method=renderPDF&amp;previewToken=${carlos:forHtmlAttribute(carlos:forUriComponent(emailAttachment.previewToken))}"
                                                            style="width: 100%; height: 500px; border: 0;"></iframe>
                                                    <%-- Outside the iframe on purpose. Unlike <object>, which this preview
                                                         used to be, an iframe's child markup is ignored by every browser
                                                         that supports iframes — so a fallback nested inside it can never
                                                         be reached. A sibling link to the same URL is reachable whether
                                                         or not the inline PDF renders. --%>
                                                    <p class="text-muted mb-0 mt-1">
                                                        <a href="${carlos:forHtmlAttribute(ctx)}/previewDocs?method=renderPDF&amp;previewToken=${carlos:forHtmlAttribute(carlos:forUriComponent(emailAttachment.previewToken))}"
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

                <div id="emailCancelError" class="alert alert-danger d-none" role="alert">
                    <fmt:message key="email.compose.msg.cancelFailed"/>
                </div>
                <div class="container mt-4" id="form-control-buttons">
                    <div class="row">
                        <div class="col-sm-12">
                            <button type="submit" ${isEmailSuccessful or isEmailDeliveryUnconfirmed or portalDeliveryNeedsRecovery or clinicFooterMissing ? 'disabled' : ''} id="btnSend" class="btn btn-primary btn-md float-end" value="${emailComposeSend}">
                                <span class="btn-label"><i class="fa-solid fa-location-arrow"></i></span>
                                ${emailComposeSend}
                            </button>
                            <button type="button" id="btnCancel"
                                    class="btn btn-danger btn-md float-end" value="${emailComposeCancel}" name="close"
                                    onclick="cancelEmail()">
                                <span class="btn-label"><i class="fa-solid fa-xmark"></i></span>
                                ${emailComposeCancel}
                            </button>
                        </div>
                    </div>
                </div>
            </form>
        </div>

        <%-- the confirmation tags. --%>
        <c:if test="${ not empty isEmailSuccessful }">
            <c:choose>
                <c:when test="${portalDeliveryNeedsRecovery}">
                    <div class="alert alert-warning" role="alert">
                        <p><fmt:message key="email.compose.portal.needsRecovery"/></p>
                        <a href="${carlos:forHtmlAttribute(ctx)}/email/portalDelivery?emailLogId=${carlos:forUriComponent(emailLog.id)}"><fmt:message key="email.compose.portal.checkDelivery"/></a>
                    </div>
                </c:when>
                <c:when test="${ isEmailSuccessful }">
					<div class="alert alert-success" role="alert" id="successMessage">
						<p>${carlos:forHtml(emailComposeSentTo)} <b>${carlos:forHtml(fn:join(emailLog.toEmail, ', '))}</b> ${carlos:forHtml(emailComposeAcceptedForDelivery)}</p>
						<%-- CARLOS observes the transport handing off, nothing beyond it: a provider can --%>
						<%-- still bounce or discard the message afterwards without telling us. Saying    --%>
						<%-- "sent" alone invites a clinician to treat unread lab results as received.    --%>
						<p class="small text-muted mb-0" id="acceptedNotDeliveredNotice">${carlos:forHtml(emailComposeAcceptedNotDelivered)}</p>
                    </div>
					<c:if test="${not isEmailStatusRecorded}">
						<div class="alert alert-warning" role="alert" id="statusTrackingWarning">
							${carlos:forHtml(emailComposeStatusTrackingFailed)}
						</div>
					</c:if>
                    <c:if test="${isEmailFollowUpRequired}">
                        <div class="alert alert-warning" role="alert" id="emailFollowUpWarning">
                            <fmt:message key="email.compose.msg.followUpRequired"/>
                        </div>
                    </c:if>
                    <c:if test="${isEmailStatusRecorded and not isEmailFollowUpRequired and not footerSaveAsMineFailed and not footerSaveAsMineStale}">
                        <p class="mt-1" id="windowCloseMessage">${emailComposeWindowClosing}</p>
                    </c:if>
                </c:when>
                <c:when test="${ isEmailDeliveryUnconfirmed }">
                    <div class="alert alert-warning" role="alert" id="deliveryUnconfirmedWarning">
                        ${carlos:forHtml(emailComposeDeliveryUnconfirmed)}
                    </div>
                </c:when>
                <c:otherwise>
                    <div class="alert alert-danger" role="alert">
                        <p><fmt:message key="email.compose.msg.yourEmailTo"/> <b>${carlos:forHtml(fn:join(emailLog.toEmail, ', '))}</b> <fmt:message key="email.compose.msg.wasNotSent"/>
                            <fmt:message key="email.compose.msg.reviewErrorAndTryAgain"/><br><br>
                            <b><fmt:message key="email.compose.msg.errorMessage"/></b> <br>
                            ${carlos:forHtml(emailLog.errorMessage)}</p>
                        <%-- Set only when the transport proved the server refused an address, so --%>
                        <%-- the sender knows whether to fix the patient's address or call an admin. --%>
                        <c:choose>
                            <c:when test="${emailRefusal eq 'RECIPIENT'}">
                                <p class="mb-0" id="recipientRefusedHint"><fmt:message key="email.compose.msg.recipientRefusedHint"/></p>
                            </c:when>
                            <c:when test="${emailRefusal eq 'SENDER'}">
                                <p class="mb-0" id="senderRefusedHint"><fmt:message key="email.compose.msg.senderRefusedHint"/></p>
                            </c:when>
                        </c:choose>
                    </div>
                </c:otherwise>
            </c:choose>
            <c:if test="${footerSavedAsMine}"><p class="alert alert-info" role="status"><fmt:message key="email.compose.footer.savedAsMine"/></p></c:if>
            <c:if test="${footerSavedEmpty}"><p class="alert alert-info" role="status"><fmt:message key="email.compose.footer.savedEmpty"/></p></c:if>
            <c:if test="${footerSaveAsMineNotDone and (isEmailDeliveryUnconfirmed or portalDeliveryNeedsRecovery)}"><p class="alert alert-info" role="status"><fmt:message key="email.compose.footer.saveAsMineNotDone"/></p></c:if>
            <c:if test="${footerSaveAsMineFailed or footerSaveAsMineStale}">
                <div class="alert alert-warning" role="alert" id="footerSaveAsMineFailed">
                    <c:choose>
                        <c:when test="${footerSaveAsMineStale}"><fmt:message key="email.compose.footer.saveAsMineStale"/></c:when>
                        <c:otherwise><fmt:message key="email.compose.footer.saveAsMineFailed"/></c:otherwise>
                    </c:choose>
                    <%-- As above, the window in server-save mode; the email has gone, so the saved message says only
                         that. Without the window's scripts it stays a link to My Email Footer. --%>
                    <c:set var="myFooterScopeText"><fmt:message key="email.footerEditor.scopeMine"/></c:set>
                    <c:set var="myFooterApplyText"><fmt:message key="email.footerEditor.save"/></c:set>
                    <a href="${ctx}/email/myEmailFooter" target="_blank" rel="noopener noreferrer" id="myFooterEditAfterSend"
                       data-bs-toggle="modal" data-bs-target="#footerEditorModal"
                       data-footer-editor-load="${carlos:forHtmlAttribute(ctx)}/email/myEmailFooter"
                       data-footer-editor-remote-save="${carlos:forHtmlAttribute(ctx)}/email/saveMyEmailFooter"
                       data-footer-editor-scope-text="${carlos:forHtmlAttribute(myFooterScopeText)}"
                       data-footer-editor-apply-text="${carlos:forHtmlAttribute(myFooterApplyText)}"
                       data-footer-editor-status="myFooterSavedAfterSend"><fmt:message key="email.compose.footer.myFooterLink"/></a>
                    <p class="mb-0 mt-2 d-none" role="status" id="myFooterSavedAfterSend"></p>
                </div>
            </c:if>
            <input type="button" class="btn btn-danger btn-md float-end" value="${emailComposeClose}" onclick="window.close();"/>
        </c:if>
    </div>
</div>

<script type="text/javascript">
    document.addEventListener("DOMContentLoaded", function () {
        // Initialize BS5 tooltips
        document.querySelectorAll('[data-bs-toggle="tooltip"]').forEach(function (el) {
            new bootstrap.Tooltip(el);
        });

        // Synchronize every visible control with the server-resolved encryption state before any
        // success/error branch returns. This is especially important after a failed cleartext send:
        // the label and password controls must not imply encryption while the hidden value is false.
        applyEncryptionState();

        // If the disable-encryption confirmation is dismissed (Cancel / X / Esc / backdrop) without
        // confirming, revert the toggle back to ON so encryption is never silently disabled.
        const disableEncryptionModalEl = document.getElementById("disableEncryptionModal");
        if (disableEncryptionModalEl) {
            disableEncryptionModalEl.addEventListener("hidden.bs.modal", function () {
                if (!disableEncryptionConfirmed) {
                    document.getElementById("encryptionSwitch").checked = true;
                    applyEncryptionState();
                }
            });
        }

        // Check if any error
        if (document.getElementById('isEmailError').value === 'true') {
            if (document.getElementById('isEmailComposeStateError').value === 'true') {
                convertAttachmentSize();
                selectPatientChartOption();
                toggleInternalTextArea();
                disableForm();
                return;
            }
            // Open EForm again on sent
            showErrorAndClose();
            return;
        }

        // A successful send is terminal for this composer. A failed send deliberately continues
        // through normal initialization below so the fully restored form remains usable for retry.
        const portalDeliveryNeedsRecovery = ${portalDeliveryNeedsRecovery};
        if (document.getElementById('isEmailSuccessful').value === 'true') {
            // The email was delivered even when its portal password still needs attention, so
            // the eForm steps still run; only the auto-close waits for the recovery link.
            openEFormAfterSend();

            if (document.getElementById('isEmailStatusRecorded').value === 'true'
                    && !document.getElementById('emailFollowUpWarning')
                    && !document.getElementById('footerSaveAsMineFailed')
                    && !portalDeliveryNeedsRecovery) {
                // Long enough to read the acceptedNotDeliveredNotice caveat. At 3 seconds the
                // window closed before anyone could, which made the notice decorative.
                setTimeout(() => window.close(), ${windowCloseSeconds * 1000});
            }
            return;
        }
        if (portalDeliveryNeedsRecovery) {
            return; // Recovery never resends the email.
        }

        if (document.getElementById('deliveryUnconfirmedWarning')) {
            return;
        }

        // Convert attachment size into kb/mb
        convertAttachmentSize();

        // Display an error if there are 0 senders, 0 recipients, or if the recipients' addresses are invalid.
        displayErrorOnInvalidEmail();

        // Select chart option from user's preference
        selectPatientChartOption();

        // Show additional field option if API type sender is selected
        showAdditionalParamOption();

	// Toggle internal note text area
	toggleInternalTextArea();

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
        const targetTag = event.target.tagName.toLowerCase();
        // Enter must not submit the form from a single-line field. Multi-line places keep it: the
        // message textarea and the Edit footer window's editor (contenteditable, issue #3981).
        if (event.key === "Enter" && targetTag !== "textarea" && targetTag !== "button"
                && !event.target.isContentEditable) {
            event.preventDefault();
        }
    });

    const emailComposeSubjectRequiredMsg = "<carlos:encode value='${emailComposeSubjectRequired}' context="javaScript"/>";
    const emailComposeMessageRequiredMsg = "<carlos:encode value='${emailComposeMessageRequired}' context="javaScript"/>";
    const emailComposePortalMisconfiguredMsg = "<carlos:encode value='${emailComposePortalMisconfigured}' context="javaScript"/>";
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
    const emailComposeConsentOverrideReasonRequiredMsg = "<carlos:encode value='${emailComposeConsentOverrideReasonRequired}' context="javaScript"/>";
    const emailComposeStateOnMsg = "<carlos:encode value='${emailComposeStateOn}' context="javaScript"/>";
    const emailComposeStateOffMsg = "<carlos:encode value='${emailComposeStateOff}' context="javaScript"/>";

    function validateEmailForm() {
        if (!validateForm()) {
            return false;
        }
        const resendWarning = document.getElementById('emailResendWarningMessage');
        if (resendWarning && !window.confirm(resendWarning.value)) {
            return false;
        }
        ShowSpin(true);
        return true;
    }

    function validateForm() {
        const subjectEmail = document.getElementById('subjectEmail');
        const message = document.getElementById('message');
        const isEncrypted = document.getElementById('encryptionSwitch').checked;
        const isAttachmentEncrypted = document.getElementById('encryptAttachmentSwitch').checked;
        const emailPDFPassword = document.getElementById('emailPDFPassword');
        const emailPDFPasswordClue = document.getElementById('emailPDFPasswordClue');
        const hasMessage = message.value.trim() !== '';
        const hasAttachments = document.querySelectorAll('.emailAttachmentItem').length > 0;
        const hasSender = document.getElementById('totalSenderEmails') && document.getElementById('totalSenderEmails').value > 0;
        const hasRecipint = document.getElementById('totalRecipintEmails') && document.getElementById('totalRecipintEmails').value > 0;
        const consentOverride = document.getElementById('consentOverride');
        const consentOverrideReason = document.getElementById('consentOverrideReason');

        if (!hasSender || !hasRecipint) {
            return false;
        }

        const errors = {};

        validateField(subjectEmail, emailComposeSubjectRequiredMsg, errors, 'subjectError');
        validateField(message, emailComposeMessageRequiredMsg, errors, 'messageError');
        const needsPdfPassword = !${portalEmailEnabled} && (isEncrypted || (hasAttachments && isAttachmentEncrypted));
        if (needsPdfPassword) {
            validateField(emailPDFPassword, emailComposePasswordRequiredMsg, errors, 'emailPDFPasswordError');
            validateField(emailPDFPasswordClue, emailComposeClueRequiredMsg, errors, 'emailPDFPasswordClueError');
        } else {
            clearError('emailPDFPasswordError');
            clearError('emailPDFPasswordClueError');
        }
        // A malformed portal setting refuses encrypted email on the server. Stop it here instead, so
        // staff stay on this draft and can turn encryption off rather than land on a bare error page.
        const portalEmailMisconfigured = ${portalEmailMisconfigured};
        if (portalEmailMisconfigured && (isEncrypted || (hasAttachments && isAttachmentEncrypted))) {
            errors.portalEmailMisconfigured = emailComposePortalMisconfiguredMsg;
            displayError('messageError', emailComposePortalMisconfiguredMsg, message);
        }
        if (consentOverride && consentOverride.checked) {
            validateField(consentOverrideReason, emailComposeConsentOverrideReasonRequiredMsg, errors, 'consentOverrideReasonError');
        } else if (consentOverrideReason) {
            clearError('consentOverrideReasonError', consentOverrideReason);
        }

        // Length limits mirror EmailManager: encryption fields and the internal comment are only
        // stored when they are used, so they are only checked in that case. The additional API
        // parameters (1000 characters) are left to the server-side check. The encrypted message
        // and internal comment have no required-field check, so reset their earlier errors here.
        clearError('internalCommentError');
        checkLength(subjectEmail, 'chars', EMAIL_MAX_SUBJECT_CHARS, emailComposeSubjectTooLongMsg, errors, 'subjectError');
        checkLength(message, 'bytes', EMAIL_MAX_BLOB_TEXT_UTF8_BYTES,
            isEncrypted ? emailComposeEncryptedMessageTooLongMsg : emailComposeBodyTooLongMsg, errors, 'messageError');
        if (needsPdfPassword) {
            checkLength(withoutControlChars(emailPDFPassword), 'chars', EMAIL_MAX_PASSWORD_CHARS, emailComposePasswordTooLongMsg, errors, 'emailPDFPasswordError');
            checkLength(withoutControlChars(emailPDFPasswordClue), 'chars', EMAIL_MAX_PASSWORD_CLUE_CHARS, emailComposeClueTooLongMsg, errors, 'emailPDFPasswordClueError');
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
        clearError(errorElementId, field);
        const errorKey = field.name || field.id;

        if (field.value.trim() === '') {
            errors[errorKey] = errorMessage;
            displayError(errorElementId, errorMessage, field);
        } else if (field.value.trim().length < 5 && field.id === 'emailPDFPassword') {
            errorMessage = emailComposePasswordMinLengthMsg;
            errors[errorKey] = errorMessage;
            displayError(errorElementId, errorMessage, field);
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

    function displayError(errorElementId, errorMessage, field) {
        const errorElement = document.getElementById(errorElementId);
        errorElement.innerHTML = errorMessage;
        const invalidField = field || errorElement.previousElementSibling;
        invalidField.classList.add("is-invalid");
        setTimeout(function () {
            errorElement.scrollIntoView({block: 'center'});
        }, 100);
    }

    function clearError(errorElementId, field) {
        const errorElement = document.getElementById(errorElementId);
        errorElement.innerHTML = '';
        const invalidField = field || errorElement.previousElementSibling;
        invalidField.classList.remove("is-invalid");
    }

    let disableEncryptionConfirmed = false;

    // Applies the current encryption toggle state to the form: shows/hides the password/clue/attachment
    // options, updates the hidden isEmailEncrypted flag and the On/Off label, and swaps the single
    // message notice (green "secure PDF" when on) for the "encryption is off" warning (when off).
    function applyEncryptionState() {
        const checkbox = document.getElementById("encryptionSwitch");
        const attachmentCheckbox = document.getElementById("encryptAttachmentSwitch");
        document.getElementById("encryptionOptions").classList.toggle('d-none', !checkbox.checked);
        document.getElementById("isEmailEncrypted").value = checkbox.checked ? "true" : "false";
        document.getElementById("isEmailAttachmentEncrypted").value =
            checkbox.checked && attachmentCheckbox.checked ? "true" : "false";
        document.getElementById("isEncryption").innerHTML = checkbox.checked ? emailComposeStateOnMsg : emailComposeStateOffMsg;
        document.getElementById("isEncryption").classList.toggle("off", !checkbox.checked);
        document.getElementById("encryptionDisabledWarning").classList.toggle('d-none', checkbox.checked);
        if (!checkbox.checked) {
            const encryptAttachmentSwitch = document.getElementById("encryptAttachmentSwitch");
            encryptAttachmentSwitch.checked = false;
            document.getElementById("isEmailAttachmentEncrypted").value = "false";
        }
        document.getElementById("messageEncryptedNotice").classList.toggle('d-none', !checkbox.checked);
    }

    // Guards the encryption toggle. Turning encryption OFF sends the message and any attachments as
    // plain text, so require an explicit confirmation via the modal before applying the off state;
    // dismissing/cancelling the modal reverts the toggle to ON (handled by the hidden.bs.modal
    // listener registered on load). Turning encryption back ON needs no confirmation.
    function showEncryptionOptions() {
        const checkbox = document.getElementById("encryptionSwitch");
        if (!checkbox.checked) {
            disableEncryptionConfirmed = false;
            bootstrap.Modal.getOrCreateInstance(document.getElementById("disableEncryptionModal")).show();
            return;
        }
        applyEncryptionState();
    }

    // Invoked by the modal's confirm button: the provider has acknowledged the risk, so record the
    // confirmation, close the modal and apply the encryption-off state.
    function confirmDisableEncryption() {
        disableEncryptionConfirmed = true;
        bootstrap.Modal.getOrCreateInstance(document.getElementById("disableEncryptionModal")).hide();
        applyEncryptionState();
    }

    function toggleEncryptAttachmentStatus(checkbox) {
        document.getElementById("isEmailAttachmentEncrypted").value =
            document.getElementById("encryptionSwitch").checked && checkbox.checked ? "true" : "false";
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
        const isOpenEForm = "${carlos:forJavaScript(isOpenEForm)}" === "true";
        if (isOpenEForm) {
            window.open("${carlos:forJavaScript(ctx)}/eform/efmshowform_data?fdid=${carlos:forJavaScript(carlos:forUriComponent(fdid))}", "_blank", "width=800,height=600");
        }
    }

    // Auto-send email
    function autoSendEmail() {
        const emailComposeForm = document.getElementById('emailComposeForm');
        const isAutoSend = "${carlos:forJavaScript(isEmailAutoSend)}" === "true";
        if (isAutoSend && !document.getElementById('emailResendWarningMessage') && validateEmailForm()) {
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
        // Disabled controls are omitted from submission; Cancel still needs routing and cleanup state.
        const cancelFieldNames = new Set(["close", "transactionType", "fdid", "emailPDFPasswordToken", "CSRF-TOKEN"]);
        for (let i = 0; i < emailComposeFormFields.length; i++) {
            if (cancelFieldNames.has(emailComposeFormFields[i].name)) {
                continue;
            }
            emailComposeFormFields[i].disabled = true;
        }
    }

    function openDemographicPage(event) {
        event.preventDefault();
        window.open("${carlos:forJavaScript(ctx)}/demographic/DemographicEdit?demographic_no=${carlos:forJavaScript(carlos:forUriComponent(demographicId))}", "_blank", "width=1027,height=700");
    }

    async function cancelEmail() {
        const emailComposeForm = document.getElementById("emailComposeForm");
        const cancelUrl = "${carlos:forJavaScript(ctx)}/email/emailSendAction?method=cancel";
        if (document.getElementById("transactionType").value !== 'DIRECT') {
            emailComposeForm.action = cancelUrl;
            emailComposeForm.submit();
            return;
        }
        const cancelButton = document.getElementById("btnCancel");
        const cancelError = document.getElementById("emailCancelError");
        cancelButton.disabled = true;
        cancelError.classList.add('d-none');
        try {
            const response = await fetch(cancelUrl, {
                method: 'POST',
                credentials: 'same-origin',
                // Preserve normal form encoding so CSRF filters can read the token before Struts.
                body: new URLSearchParams(new FormData(emailComposeForm))
            });
            if (response.status !== 204) {
                throw new Error('Cancellation was not acknowledged');
            }
            // Wait for server-side token/file cleanup before closing this browsing context.
            window.close();
        } catch (error) {
            cancelError.classList.remove('d-none');
        } finally {
            cancelButton.disabled = false;
        }
    }

    function showAdditionalParamOption() {
        const senderEmailAddress = document.getElementById('senderEmailAddress');
        const selectedSender = senderEmailAddress.options[senderEmailAddress.selectedIndex];
        if (!selectedSender) {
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
<c:set var="footerEditorPersonalOnly" value="${true}"/>
<c:set var="footerEditorScopeKey" value="email.footerEditor.scopeThisEmail"/>
<c:set var="footerEditorApplyKey" value="email.footerEditor.applyThisEmail"/>
<%@ include file="/WEB-INF/jsp/email/footerEditorModal.jspf" %>
</body>
</html>

<%--
    SPDX-License-Identifier: GPL-3.0-or-later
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
    Displays the authorized prescription workspace, preview and print/fax controls (CARLOS Rx).
    Renders from RxViewScriptViewModel populated by PrintedPrescriptionController with strict
    script policy and external deferred scripts.

    @since 2026-07-07
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="ViewScript.js.msieNotPermitted" var="msg_msieNotPermitted"/>
<fmt:message key="ViewScript.js.signatureSent" var="msg_signatureSent"/>
<fmt:message key="carlosrx.print.noteRefused" var="msg_noteRefused"/>
<fmt:message key="carlosrx.print.noteDraft" var="msg_noteDraft"/>
<fmt:message key="ViewScript.js.signatureDirty" var="msg_signatureDirty"/>
<fmt:message key="admin.configureFax.unsavedChangesPrompt" var="msg_leaveUnsaved"/>
<fmt:message key="tickler.ticklerMain.errorNoteSaveFailed" var="msg_noteSaveFailed"/>
<fmt:message key="RxPreview.title" var="msg_previewTitle"/>
<fmt:message key="ViewScript.msgSignature" var="msg_signature"/>
<fmt:message key="carlosrx.print.faxAgain" var="msg_faxAgain"/>
<fmt:message key="ViewScript.msgFaxRecoveryText" var="msg_faxRecoveryText"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
    <head>
        <meta charset="UTF-8">
        <meta name="viewport" content="width=device-width, initial-scale=1">
        <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
        <title><fmt:message key="RxPreview.title"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/carlosrx/print/workspace.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
        <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
        <carlos:script src="/carlosrx/js/rx-patient-context.js" defer="defer"
                       data-demographic-no="${viewScript.demographicNo}"
                       data-chart-context="${viewScript.chartContext}"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/carlosrx/viewScript.js" defer="defer"/>
        <carlos:script src="/carlosrx/print/actions.js" defer="defer"/>
    </head>
    <body>
        <%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>
        <div id="rxViewScriptConfig" hidden="hidden"
             data-config="${carlos:forHtmlAttribute(viewScript.configJson)}"
             data-msg-msie-not-permitted="${carlos:forHtmlAttribute(msg_msieNotPermitted)}"
             data-msg-signature-sent="${carlos:forHtmlAttribute(msg_signatureSent)}"
             data-msg-note-refused="${carlos:forHtmlAttribute(msg_noteRefused)}"
             data-msg-note-draft="${carlos:forHtmlAttribute(msg_noteDraft)}"
             data-msg-signature-dirty="${carlos:forHtmlAttribute(msg_signatureDirty)}"
             data-msg-leave-unsaved="${carlos:forHtmlAttribute(msg_leaveUnsaved)}"
             data-msg-note-save-failed="${carlos:forHtmlAttribute(msg_noteSaveFailed)}"></div>
        <header class="rx-title" id="standaloneTitle" hidden="hidden">
            <c:choose>
                <c:when test="${viewScript.reprint}"><fmt:message key="SearchDrug.Reprint"/></c:when>
                <c:otherwise><fmt:message key="ViewScript.section1Title"/></c:otherwise>
            </c:choose>
            <button type="button" data-on-click="rx-view.close-window"><fmt:message key="global.btnClose"/></button>
        </header>
        <main class="rx-workspace" id="bodyView">
            <section class="rx-stage">
                <c:choose>
                    <c:when test="${viewScript.previewAvailable}">
                        <c:if test="${viewScript.rxFaxEnabled}">
                            <div class="rx-switch">
                                <button type="button" id="onPaper" aria-pressed="true"><fmt:message key="carlosrx.print.paper"/></button>
                                <button type="button" id="asFax" aria-pressed="false"><fmt:message key="carlosrx.print.asFax"/></button>
                            </div>
                        </c:if>
                        <iframe id="preview" name="preview" height="590" title="${carlos:forHtmlAttribute(msg_previewTitle)}"
                                src="${carlos:forHtmlAttribute(viewScript.previewIframeSrc)}"></iframe>
                    </c:when>
                    <c:otherwise>
                        <p role="alert"><fmt:message key="SearchDrug.js.previewUnavailable"/></p>
                    </c:otherwise>
                </c:choose>
            </section>
            <aside>
                <p id="signatureAssociationError" role="alert" hidden="hidden"><fmt:message key="ViewScript.js.signatureAssociationFailed"/></p>
                <c:if test="${viewScript.previewAvailable}">
                    <fieldset>
                        <legend><fmt:message key="ViewScript.msgSignature"/></legend>
                        <output id="signedNotice" <c:if test="${not viewScript.faxTargetSigned}">hidden="hidden"</c:if>><fmt:message key="carlosrx.print.signed"/></output>
                        <c:choose>
                            <c:when test="${viewScript.showSignaturePad}">
                                <c:if test="${not viewScript.faxTargetSigned}">
                                    <div id="signatureChoices">
                                        <label><input type="radio" name="signingMode" checked="checked"> <fmt:message key="carlosrx.print.sign"/></label>
                                        <label><input type="radio" name="signingMode" id="paperSignature"> <fmt:message key="carlosrx.print.byHand"/></label>
                                    </div>
                                </c:if>
                                <input type="hidden" name="${carlos:forHtmlAttribute(viewScript.signatureRequestIdKey)}"
                                       value="${carlos:forHtmlAttribute(viewScript.signatureRequestId)}">
                                <div class="rx-pad">
                                    <iframe id="signatureFrame" title="${carlos:forHtmlAttribute(msg_signature)}"
                                            src="${carlos:forHtmlAttribute(viewScript.signatureIframeSrc)}"></iframe>
                                </div>
                            </c:when>
                            <c:when test="${not viewScript.faxTargetSigned}">
                                <fmt:message key="carlosrx.print.unsigned"/>
                            </c:when>
                        </c:choose>
                    </fieldset>
                </c:if>
                <p id="voidedOrderNotice" role="alert" class="warning-note" <c:if test="${not viewScript.hasVoidedOrder}">hidden="hidden"</c:if>><fmt:message key="carlosrx.print.voidedOrder"/></p>
                <button type="button" id="printButton" class="primary" disabled="disabled">
                    <c:choose>
                        <c:when test="${viewScript.reprint}"><fmt:message key="SearchDrug.Reprint"/></c:when>
                        <c:otherwise><fmt:message key="ViewScript.msgPrint"/></c:otherwise>
                    </c:choose>
                </button>
                <output id="printNotice" hidden="hidden"><fmt:message key="carlosrx.print.dialogOpened"/></output>
                <p id="paperOverflow" role="alert" hidden="hidden"><fmt:message key="carlosrx.print.paperOverflow"/></p>
                <p id="qrUnavailable" role="alert" hidden="hidden"><fmt:message key="carlosrx.print.qrUnavailable"/></p>
                <output id="rxPreviewLoading" <c:if test="${not viewScript.previewAvailable or viewScript.hasVoidedOrder}">hidden="hidden"</c:if>><fmt:message key="oscarRx.previewLoading"/></output>
                <p id="faxCancelledBeforeSend" role="alert" hidden="hidden"><fmt:message key="ViewScript.faxCancelledBeforeSend"/></p>
                <p id="faxPreviewChanged" role="alert" hidden="hidden"><fmt:message key="ViewScript.msgFaxPreviewChanged"/></p>
                <c:if test="${viewScript.rxFaxEnabled}">
                    <button type="button" id="faxButton" class="fax" disabled="disabled"
                            data-confirm="${carlos:forHtmlAttribute(msg_faxAgain)}">
                        <fmt:message key="ViewScript.msgFax"/>
                        <c:if test="${viewScript.hasPharmacy}">
                            <carlos:encode value="${viewScript.pharmacyName}" context="html"/> <carlos:encode value="${viewScript.pharmacyFax}" context="html"/>
                        </c:if>
                    </button>
                    <c:if test="${viewScript.previewAvailable and not viewScript.hasVoidedOrder}">
                        <c:choose>
                            <c:when test="${not viewScript.canFaxScript}">
                                <p class="warning-note"><fmt:message key="carlosrx.print.noRights"/></p>
                            </c:when>
                            <c:when test="${not viewScript.hasFaxSenderAccount}">
                                <p class="warning-note"><fmt:message key="carlosrx.print.noSender"/></p>
                            </c:when>
                            <c:when test="${not viewScript.hasPharmacy}">
                                <p class="warning-note"><fmt:message key="carlosrx.print.noPharmacy"/></p>
                            </c:when>
                            <c:when test="${not viewScript.hasPharmacyFax}">
                                <p class="warning-note"><fmt:message key="ViewScript.msgFaxWarning"/></p>
                            </c:when>
                            <c:when test="${not viewScript.faxTargetSigned and viewScript.canWriteScript and not viewScript.reprint and viewScript.rxSignatureEnabled}">
                                <p class="warning-note" id="signFirst"><fmt:message key="carlosrx.print.signFirst"/></p>
                            </c:when>
                        </c:choose>
                    </c:if>
                    <output id="faxQueuedNotice" hidden="hidden"><fmt:message key="carlosrx.print.queued"/></output>
                    <p id="faxRecipientChanged" role="alert" hidden="hidden"><fmt:message key="carlosrx.print.recipientChanged"/></p>
                    <p id="faxRefusal" role="alert" hidden="hidden"></p>
                    <div id="faxSubmissionUncertain" hidden="hidden">
                        <p role="alert"><fmt:message key="ViewScript.msgFaxUncertain"/></p>
                        <textarea id="faxSubmissionRecoveryText" hidden="hidden" readonly="readonly" rows="6" aria-label="${carlos:forHtmlAttribute(msg_faxRecoveryText)}"></textarea>
                    </div>
                    <div id="faxPasteRetryRow" style="display:none">
                        <button type="button" id="faxPasteRetryButton" data-on-click="rx-view.retry-fax-paste"><fmt:message key="ViewScript.msgRetryPaste"/></button>
                        <p id="faxPasteUncertain" hidden="hidden" role="alert"><fmt:message key="ViewScript.msgPasteUncertain"/></p>
                        <textarea id="faxPasteRecoveryText" readonly="readonly" rows="6" aria-label="${carlos:forHtmlAttribute(msg_faxRecoveryText)}"></textarea>
                    </div>
                </c:if>
                <c:if test="${viewScript.canWriteScript and not viewScript.reprint and viewScript.previewAvailable}">
                    <label><input type="checkbox" id="addToNote"> <fmt:message key="carlosrx.print.addToNote"/></label>
                </c:if>
                <fieldset>
                    <legend><fmt:message key="carlosrx.print.destination"/></legend>
                    <div class="rx-contact">
                        <c:if test="${not empty viewScript.satelliteAddresses}">
                            <label for="addressSel"><fmt:message key="ViewScript.msgAddress"/></label>
                            <select name="addressSel" id="addressSel" data-on-change="rx-view.address-change">
                                <c:forEach var="addr" items="${viewScript.satelliteAddresses}">
                                    <option value="${carlos:forHtmlAttribute(addr.index)}" <c:if test="${addr.selected}">selected="selected"</c:if>><carlos:encode value="${addr.name}" context="html"/></option>
                                </c:forEach>
                            </select>
                        </c:if>
                        <c:if test="${viewScript.hasPharmacy}">
                            <span><fmt:message key="SearchDrug.pharmacyLabel"/></span>
                            <strong><carlos:encode value="${viewScript.pharmacyName}" context="html"/></strong>
                            <span><fmt:message key="SearchDrug.pharmacy.msgFax"/></span>
                            <span><carlos:encode value="${viewScript.pharmacyFax}" context="html"/></span>
                        </c:if>
                        <c:if test="${viewScript.rxFaxEnabled and viewScript.hasFaxSenderAccount}">
                            <label for="faxNumber"><fmt:message key="ViewScript.msgFromFaxNumber"/></label>
                            <select id="faxNumber" name="faxNumber">
                                <c:forEach var="sender" items="${viewScript.faxSenders}">
                                    <option value="${carlos:forHtmlAttribute(sender.faxNumber)}"
                                            <c:if test="${sender.disabled}">disabled="disabled"</c:if>
                                            <c:if test="${sender.selected}">selected="selected"</c:if>><carlos:encode value="${sender.accountName}" context="html"/> <carlos:encode value="${sender.faxNumber}" context="html"/></option>
                                </c:forEach>
                            </select>
                        </c:if>
                        <label for="printPageSize"><fmt:message key="ViewScript.msgPageSize"/></label>
                        <select name="printPageSize" id="printPageSize">
                            <c:forEach var="size" items="${viewScript.pageSizes}">
                                <option value="${carlos:forHtmlAttribute(size.value)}" <c:if test="${size.selected}">selected="selected"</c:if>><carlos:encode value="${size.label}" context="html"/></option>
                            </c:forEach>
                        </select>
                    </div>
                    <c:if test="${viewScript.hasPharmacy}">
                        <c:if test="${viewScript.showFaxExtensionWarning}">
                            <p role="alert"><fmt:message key="phone.faxExtensionNotDialled"/></p>
                        </c:if>
                        <label><input type="checkbox" id="removePharmacy"> <fmt:message key="ViewScript.msgRemovePharmacyInfo"/></label>
                    </c:if>
                </fieldset>
                <c:if test="${viewScript.canWriteScript and not viewScript.reprint and viewScript.previewAvailable}">
                    <div>
                        <label for="additionalNotes"><strong><fmt:message key="ViewScript.msgAddNotesRx"/></strong></label>
                        <textarea id="additionalNotes" rows="2"
                                  data-on-input="rx-view.notes-input"><carlos:encode value="${viewScript.comment}" context="html"/></textarea>
                        <p id="notesSavingNotice" role="status" hidden="hidden"><fmt:message key="web.record.details.saving"/></p>
                        <p id="additionalNotesSaveError" role="alert" hidden="hidden"><fmt:message key="oscarRx.notesUnconfirmed"/>
                            <button type="button" data-on-click="rx-view.reload-form"><fmt:message key="oscarRx.reloadCurrentForm"/></button>
                        </p>
                    </div>
                </c:if>
                <div class="rx-drug-info">
                    <c:if test="${not empty viewScript.drugInfoLinks}">
                        <strong><fmt:message key="ViewScript.msgDrugInfo"/></strong>
                        <c:forEach var="info" items="${viewScript.drugInfoLinks}">
                            <a target="_blank" rel="noopener" href="${carlos:forHtmlAttribute(info.url)}">
                                <carlos:encode value="${info.genericName}" context="html"/> (<carlos:encode value="${info.brandName}" context="html"/>)
                            </a>
                        </c:forEach>
                    </c:if>
                </div>
                <div class="rx-actions">
                    <c:if test="${viewScript.canWriteScript and not viewScript.reprint}">
                        <button type="button" data-on-click="rx-view.new-rx"><fmt:message key="ViewScript.msgCreateNewRx"/></button>
                    </c:if>
                    <button type="button" data-on-click="rx-view.back-to-oscar"><fmt:message key="ViewScript.msgBackToOscar"/></button>
                </div>
            </aside>
        </main>
    </body>
</html>

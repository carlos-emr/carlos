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
    Displays the authorized prescription workspace, preview and print/fax controls (Classic Rx).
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
<fmt:message key="ViewScript.js.signatureDirty" var="msg_signatureDirty"/>
<fmt:message key="ViewScript.msgRemovePharmacyInfo" var="msg_removePharmacyInfo"/>
<fmt:message key="carlosrx.print.noteRefused" var="msg_noteRefused"/>
<fmt:message key="carlosrx.print.noteDraft" var="msg_noteDraft"/>
<fmt:message key="tickler.ticklerMain.errorNoteSaveFailed" var="msg_noteSaveFailed"/>
<fmt:message key="SearchDrug.js.removeRefused" var="msg_removeRefused"/>
<fmt:message key="RxPreview.title" var="msg_previewTitle"/>
<fmt:message key="ViewScript.msgFaxRecoveryText" var="msg_faxRecoveryText"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
    <head>
        <meta name="viewport" content="width=device-width, initial-scale=1">
        <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
        <title><fmt:message key="ViewScript.title"/></title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
        <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
        <carlos:script src="/share/javascript/rx-patient-context.js" defer="defer"
                       data-demographic-no="${viewScript.demographicNo}"
                       data-chart-context="${viewScript.chartContext}"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/rx/viewScript.js" defer="defer"/>
        <style media="all">
            * {
                font: 13px/1.231 arial, helvetica, clean, sans-serif;
            }

            .warning-note {
                background-color: #ffffcc;
                color: #cc6600;
                padding: 20px;
                border: 1px solid #cc6600;
                border-radius: 5px;
                display: none;
            }
        </style>
    </head>
    <body style="margin:0;">
    <div id="rxViewScriptConfig" hidden="hidden"
         data-config="${carlos:forHtmlAttribute(viewScript.configJson)}"
         data-msg-msie-not-permitted="${carlos:forHtmlAttribute(msg_msieNotPermitted)}"
         data-msg-signature-sent="${carlos:forHtmlAttribute(msg_signatureSent)}"
         data-msg-signature-dirty="${carlos:forHtmlAttribute(msg_signatureDirty)}"
         data-msg-remove-pharmacy-info="${carlos:forHtmlAttribute(msg_removePharmacyInfo)}"
         data-msg-note-refused="${carlos:forHtmlAttribute(msg_noteRefused)}"
         data-msg-note-draft="${carlos:forHtmlAttribute(msg_noteDraft)}"
         data-msg-note-save-failed="${carlos:forHtmlAttribute(msg_noteSaveFailed)}"
         data-msg-remove-refused="${carlos:forHtmlAttribute(msg_removeRefused)}"></div>

    <div id="bodyView">
        <p id="signatureAssociationError" class="alert alert-danger" role="alert" hidden="hidden"><fmt:message key="ViewScript.js.signatureAssociationFailed"/></p>

        <table role="presentation" style="border-collapse: collapse; width: 100%; height: 100%;" id="AutoNumber1">
            <tr>
                <td style="width: 100%; padding: 2px 3px; height: 0%;" colspan="2"></td>
            </tr>
            <tr>
                <td class="leftGreyLine" style="width: 100%; height: 100%; vertical-align: top;">
                    <table role="presentation" style="border-collapse: collapse; width: 100%; height: 100%;">
                        <tr>
                            <td>
                                <div class="DivContentPadding">
                                    <c:if test="${viewScript.previewAvailable}">
                                        <iframe id="preview" name="preview" width="420" height="890"
                                                title="${carlos:forHtmlAttribute(msg_previewTitle)}"
                                                style="border: 0;"
                                                src="${carlos:forHtmlAttribute(viewScript.previewIframeSrc)}"></iframe>
                                    </c:if>
                                </div>
                                <p id="selectedPharmacy" role="status" hidden="hidden"><fmt:message key="oscarRx.printPharmacyInfo.paperSizeWarning"/></p>
                            </td>

                            <td style="vertical-align: top;">
                                <form name="RxClearPendingForm" action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/rx/clearPending" method="post">
                                    <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(viewScript.demographicNo)}"/>
                                    <div class="warning-note" id="faxWarningNote">
                                        <strong><fmt:message key="ViewScript.msgWarning"/></strong> <fmt:message key="ViewScript.msgFaxWarning"/><br/><br/><fmt:message key="ViewScript.msgFaxWarningHelp"/>
                                    </div>
                                </form>

                                <table role="presentation" style="border-spacing: 0;">
                                    <c:if test="${not empty viewScript.satelliteAddresses}">
                                        <tr>
                                            <td style="text-align: left; padding: 10px;" colspan="2">
                                                <label for="addressSel"><fmt:message key="ViewScript.msgAddress"/></label>
                                                <select name="addressSel" id="addressSel" style="width:200px;" data-on-change="rx-view.address-change">
                                                    <c:forEach var="addr" items="${viewScript.satelliteAddresses}">
                                                        <option value="${carlos:forHtmlAttribute(addr.index)}" <c:if test="${addr.selected}">selected="selected"</c:if>><carlos:encode value="${addr.name}" context="html"/></option>
                                                    </c:forEach>
                                                </select>
                                            </td>
                                        </tr>
                                    </c:if>
                                    <tr>
                                        <td colspan="2" style="font-weight: bold; padding: 10px;"><span><fmt:message key="ViewScript.msgActions"/></span></td>
                                    </tr>
                                    <tr>
                                        <td style="padding: 10px;">
                                            <label for="printPageSize"><fmt:message key="ViewScript.msgPageSize"/></label>
                                            <select name="printPageSize" id="printPageSize" style="height:20px;font-size:10px">
                                                <c:forEach var="size" items="${viewScript.pageSizes}">
                                                    <option value="${carlos:forHtmlAttribute(size.value)}" <c:if test="${size.selected}">selected="selected"</c:if>><carlos:encode value="${size.label}" context="html"/></option>
                                                </c:forEach>
                                            </select>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td style="padding: 10px 10px 0 10px;">
                                            <input type="button" id="printButton"
                                                   <c:if test="${not viewScript.previewAvailable}">disabled="disabled"</c:if>
                                                   value="<fmt:message key='ViewScript.msgPrint'/>"
                                                   class="btn btn-outline-secondary"
                                                   style="width: 210px"
                                                   data-on-click="rx-view.print"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td style="padding: 0 10px 10px 10px;">
                                            <input type="button" id="printPasteButton"
                                                   <c:if test="${viewScript.reprint or not viewScript.previewAvailable}">disabled="disabled"</c:if>
                                                   value="<fmt:message key='ViewScript.msgPrintAndPaste'/>"
                                                   class="btn btn-outline-primary"
                                                   style="width: 210px"
                                                   data-on-click="rx-view.print-paste"/>
                                        </td>
                                    </tr>
                                    <c:if test="${viewScript.rxFaxEnabled}">
                                        <tr>
                                            <td style="padding: 10px 10px 0 10px;">
                                                <c:if test="${viewScript.showFaxExtensionWarning}">
                                                    <p class="alert alert-warning" role="alert"><fmt:message key="phone.faxExtensionNotDialled"/></p>
                                                </c:if>
                                                <label for="faxNumber"><fmt:message key="ViewScript.msgFromFaxNumber"/></label>
                                                <select id="faxNumber" name="faxNumber">
                                                    <c:forEach var="sender" items="${viewScript.faxSenders}">
                                                        <option value="${carlos:forHtmlAttribute(sender.faxNumber)}"
                                                                <c:if test="${sender.disabled}">disabled="disabled"</c:if>
                                                                <c:if test="${sender.selected}">selected="selected"</c:if>><carlos:encode value="${sender.accountName}" context="html"/></option>
                                                    </c:forEach>
                                                </select>
                                            </td>
                                        </tr>
                                        <tr>
                                            <td style="padding: 0 10px;">
                                                <input type="button" value="<fmt:message key='ViewScript.msgFax'/>"
                                                       class="btn btn-outline-secondary" id="faxButton" style="width: 210px"
                                                       data-on-click="rx-view.fax"
                                                       <c:if test="${viewScript.faxDisabled}">disabled="disabled"</c:if>/>
                                            </td>
                                        </tr>
                                        <tr>
                                            <td style="padding: 0 10px 10px 10px;">
                                                <input type="button" value="<fmt:message key='ViewScript.msgFaxAndPaste'/>"
                                                       class="btn btn-outline-primary" id="faxPasteButton" style="width: 210px"
                                                       data-on-click="rx-view.fax-paste"
                                                       <c:if test="${viewScript.faxDisabled}">disabled="disabled"</c:if>/>
                                            </td>
                                        </tr>
                                        <tr id="faxSubmissionUncertain" hidden="hidden">
                                            <td style="padding: 10px;">
                                                <p role="alert"><fmt:message key="ViewScript.msgFaxUncertain"/></p>
                                                <textarea id="faxSubmissionRecoveryText" hidden="hidden" readonly="readonly" rows="6" style="width: 100%"
                                                          aria-label="${carlos:forHtmlAttribute(msg_faxRecoveryText)}"></textarea>
                                            </td>
                                        </tr>
                                        <tr id="rxPreviewLoading" hidden="hidden">
                                            <td colspan="4" style="padding: 10px;"><p role="status"><fmt:message key="oscarRx.previewLoading"/></p></td>
                                        </tr>
                                        <tr id="faxPreviewChanged" hidden="hidden">
                                            <td style="padding: 10px;"><p role="alert"><fmt:message key="ViewScript.msgFaxPreviewChanged"/></p></td>
                                        </tr>
                                        <tr id="faxPasteRetryRow" style="display: none">
                                            <td style="padding: 0 10px 10px 10px;">
                                                <input type="button" value="<fmt:message key='ViewScript.msgRetryPaste'/>"
                                                       class="btn btn-outline-danger" id="faxPasteRetryButton" style="width: 210px"
                                                       data-on-click="rx-view.retry-fax-paste"/>
                                                <p id="faxPasteUncertain" hidden="hidden" role="alert"><fmt:message key="ViewScript.msgPasteUncertain"/></p>
                                                <textarea id="faxPasteRecoveryText" readonly="readonly" rows="6" style="width: 100%"
                                                          aria-label="${carlos:forHtmlAttribute(msg_faxRecoveryText)}"></textarea>
                                            </td>
                                        </tr>
                                    </c:if>
                                    <tr>
                                        <td style="padding: 10px;">
                                            <input type="button" value="<fmt:message key='ViewScript.msgCreateNewRx'/>"
                                                   class="btn btn-outline-secondary" style="width: 210px"
                                                   data-on-click="rx-view.new-rx"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td style="padding: 10px;">
                                            <input type="button" value="<fmt:message key='ViewScript.msgBackToOscar'/>"
                                                   class="btn btn-outline-secondary" style="width: 210px"
                                                   data-on-click="rx-view.back-to-oscar"/>
                                        </td>
                                    </tr>
                                    <c:if test="${not viewScript.reprint}">
                                        <tr>
                                            <td colspan="2" style="font-weight: bold; padding: 10px;"><span><fmt:message key="ViewScript.msgAddNotesRx"/></span></td>
                                        </tr>
                                        <tr>
                                            <td style="padding: 10px;">
                                                <textarea id="additionalNotes" style="width: 200px" data-on-change="rx-view.notes-change"><carlos:encode value="${viewScript.comment}" context="html"/></textarea>
                                                <input type="button" id="saveAdditionalNotes" value="<fmt:message key='ViewScript.msgAdditionalRxNotes'/>"
                                                       class="btn btn-outline-secondary" data-on-click="rx-view.save-notes"/>
                                                <p id="additionalNotesSaveError" class="alert alert-danger" role="alert" hidden="hidden">
                                                    <fmt:message key="oscarRx.notesUnconfirmed"/>
                                                    <button type="button" data-on-click="rx-view.reload-form"><fmt:message key="oscarRx.reloadCurrentForm"/></button>
                                                </p>
                                            </td>
                                        </tr>
                                    </c:if>
                                    <c:if test="${viewScript.showSignaturePad}">
                                        <tr>
                                            <td colspan="2" style="font-weight: bold; padding: 10px;"><span><fmt:message key="ViewScript.msgSignature"/></span></td>
                                        </tr>
                                        <tr>
                                            <td style="padding: 10px;">
                                                <input type="hidden" name="${carlos:forHtmlAttribute(viewScript.signatureRequestIdKey)}"
                                                       value="${carlos:forHtmlAttribute(viewScript.signatureRequestId)}"/>
                                                <iframe style="width:500px; height:132px;" id="signatureFrame"
                                                        title="<fmt:message key='ViewScript.msgSignature'/>"
                                                        src="${carlos:forHtmlAttribute(viewScript.signatureIframeSrc)}"></iframe>
                                            </td>
                                        </tr>
                                    </c:if>
                                    <tr>
                                        <td colspan="2" style="font-weight: bold; padding: 10px;"><span><fmt:message key="ViewScript.msgDrugInfo"/></span></td>
                                    </tr>
                                    <c:forEach var="info" items="${viewScript.drugInfoLinks}">
                                        <tr>
                                            <td style="padding: 10px;">
                                                <a href="${carlos:forHtmlAttribute(info.url)}"
                                                   data-gn="${carlos:forHtmlAttribute(info.genericName)}"
                                                   data-din="${carlos:forHtmlAttribute(info.regionalIdentifier)}"
                                                   data-on-click="rx-view.drug-info">
                                                    <carlos:encode value="${info.genericName}" context="html"/> (<carlos:encode value="${info.brandName}" context="html"/>)
                                                </a>
                                            </td>
                                        </tr>
                                    </c:forEach>
                                </table>
                            </td>
                        </tr>
                        <tr style="height: 100%;">
                            <td></td>
                        </tr>
                    </table>
                </td>
            </tr>
            <tr>
                <td style="height: 0%;" class="leftBottomGreyLine"></td>
                <td style="height: 0%;" class="leftBottomGreyLine"></td>
            </tr>
            <tr>
                <td style="width: 100%; height: 0%;" colspan="2">&nbsp;</td>
            </tr>
        </table>
    </div>
    </body>
</html>

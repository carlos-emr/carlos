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

    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%--
    CoverPage.jsp — Fax cover-page composition and pre-send preview.

    Access control:
      All callers (FaxController, ConsultationRequestController, ConsultationFaxSubmissionService)
      enforce _fax privilege before rendering this view.

    Note:
      Two residual Java calls remain (FaxDestination.coverSender and DEFAULT_FAX_COVERPAGE_COMMENT)
      until unassigned callers (FaxController, ConsultationRequestController,
      ConsultationFaxSubmitController) supply them in a view model.

    @since 2014-08-29
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ page import="io.github.carlos_emr.CarlosProperties" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.FaxConfig" %>
<%@ page import="java.util.List" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="coverPage.ph.nameSearch" var="phNameSearch"/>
<fmt:message key="coverPage.ph.faxNumber" var="phFaxNumber"/>
<fmt:message key="coverPage.btn.addRecipient" var="btnAddRecipient"/>
<fmt:message key="coverPage.btn.close" var="btnClose"/>
<c:set var="ctx" value="${pageContext.request.contextPath}" scope="page"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${ctx}/images/favicon.ico"/>
    <title><fmt:message key="coverPage.title"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/css/fax/coverPage.css"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery.validate-1.21.0.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/js/faxRecipientAutocomplete.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/fax/coverPage.js" defer="defer"/>
</head>
<body>
    <%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>
<jsp:include page="/WEB-INF/jsp/includes/spinner.jspf" flush="true"/>
<div id="bodyrow" class="container-fluid"
     data-start="fax.cover-page"
     data-context-path="${ctx}"
     data-slide-up="${not empty faxSuccessful and faxSuccessful ? 'true' : 'false'}">

    <div id="bodycolumn" class="col-sm-12">

        <div id="page-header">
            <table id="carlosFaxHeader">
                <tr>
                    <td id="carlosFaxHeaderLeftColumn"><h1><fmt:message key="coverPage.title"/></h1></td>
                    <td id="carlosFaxHeaderCenterColumn"><carlos:encode value='${transactionType}' context="forHtml"/></td>
                    <td id="carlosFaxHeaderRightColumn" class="align-right">
                        <span class="HelpAboutLogout">
                            <a href="${ctx}/encounter/ViewAbout" target="_blank" rel="noopener">About</a>
                        </span>
                    </td>
                </tr>
            </table>
        </div>

        <div id="page-body">

            <%-- Send and Cancel have an address each. The fax of a consultation request belongs to the consultation pages. --%>
            <c:set var="sendAddress" value="${ctx}/fax/QueueFax"/>
            <c:set var="cancelAddress" value="${ctx}/fax/CancelFax"/>
            <c:if test="${transactionType eq 'CONSULTATION'}">
                <c:set var="sendAddress" value="${ctx}/encounter/oscarConsultationRequest/ConsultationFormFaxQueue"/>
                <c:set var="cancelAddress" value="${ctx}/encounter/oscarConsultationRequest/ConsultationFormFaxCancel"/>
            </c:if>

            <c:if test="${not empty faxCorrection}">
                <div class="alert alert-danger" role="alert">${carlos:forHtml(faxCorrection)}</div>
            </c:if>
            <c:if test="${signatureNotApplied eq true}">
                <fmt:message key="encounter.oscarConsultationRequest.ConfirmConsultationRequest.signatureNotApplied" var="signatureNotAppliedWarning"/>
                <div id="signatureNotAppliedWarning" class="alert alert-warning" role="alert"><carlos:encode value="${signatureNotAppliedWarning}"/></div>
            </c:if>
            <form id="coverPageForm" class="d-flex flex-wrap align-items-center gap-2" action="${carlos:forHtmlAttribute(sendAddress)}" method="post" novalidate>

                <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
                <input type="hidden" name="requestId" value="${carlos:forHtmlAttribute(reqId)}"/>
                <input type="hidden" name="reqId" value="${carlos:forHtmlAttribute(reqId)}"/>
                <input type="hidden" name="transactionId" value="${carlos:forHtmlAttribute(not empty reqId ? reqId : transactionId)}"/>
                <input type="hidden" name="transactionType" value="${carlos:forHtmlAttribute(transactionType)}"/>
                <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(not empty demographicNo ? demographicNo : param.demographicNo)}"/>
                <input type="hidden" name="faxFilePath" value="${carlos:forHtmlAttribute(faxFilePath)}"/>

                <%-- to be removed soon below --%>
                <input type="hidden" name="documents" value="${carlos:forHtmlAttribute(documents)}"/>
                <input type="hidden" name="transType" value="${carlos:forHtmlAttribute(transType)}"/>

                <div class="card">
                    <div class="card-header">
                        <h3 class="card-title"><fmt:message key="coverPage.card.from"/></h3>
                    </div>
                    <div class="card-body">
                        <div class="container">
                            <div class="row">
                            <div class="col-sm-12 mb-3">
                              <label for="senderFaxAccount"><fmt:message key="coverPage.lbl.faxAccount"/></label>
                              <%
                                  @SuppressWarnings("unchecked")
                                  List<FaxConfig> coverAccounts = (List<FaxConfig>) request.getAttribute("accounts");
                                  String coverLetterhead = (String) request.getAttribute("letterheadFax");
                                  pageContext.setAttribute("chosenSenderFax",
                                          io.github.carlos_emr.carlos.fax.provider.FaxDestination.coverSender(
                                                  coverAccounts, (String) request.getAttribute("faxAccount"),
                                                  coverLetterhead == null ? request.getParameter("letterheadFax") : coverLetterhead));
                              %>
                              <c:set var="chosenSenderOffered" value="${not empty chosenSenderFax}"/>
                              <select class="form-select" name="senderFaxNumber" id="senderFaxAccount">
                                    <c:if test="${not empty requestScope.faxAccount and not chosenSenderOffered}">
                                        <fmt:message var="faxAccountUnavailable" key="coverPage.msg.faxAccountUnavailable">
                                            <fmt:param value="${requestScope.faxAccount}"/>
                                        </fmt:message>
                                        <option value="" selected><carlos:encode value="${faxAccountUnavailable}" context="html"/></option>
                                    </c:if>
                                    <c:forEach items="${requestScope.accounts}" var="account">
                                        <option value="${carlos:forHtmlAttribute(account.faxNumber)}" ${chosenSenderOffered and account.faxNumber eq chosenSenderFax ? 'selected' : ''}>
                                            ${carlos:forHtml(account.accountName)} (${carlos:forHtml(account.faxNumber)})
                                        </option>
                                    </c:forEach>
                              </select>
                              <input type="hidden" name="sendersFax" value="${carlos:forHtmlAttribute(not empty letterheadFax ? letterheadFax : param.letterheadFax)}"/>
                            </div>
                            </div>
                        </div>
                    </div>
                </div>

                <div class="card">
                    <div class="card-header">
                        <h3 class="card-title"><fmt:message key="coverPage.card.to"/></h3>
                    </div>
                    <div class="card-body">
                        <div class="container">
                            <div class="row" id="fax-recipients">
                                <div class="col-sm-8 mb-3 position-relative">
                                    <label for="searchProfessionalSpecialist_name"><fmt:message key="coverPage.lbl.name"/></label>
                                    <input class="form-control" type="text" name="recipient" value="${carlos:forHtmlAttribute(professionalSpecialistName)}"
                                        id="searchProfessionalSpecialist_name" placeholder="${carlos:forHtmlAttribute(phNameSearch)}" required autocomplete="off"/>
                                    <div id="faxRecipientDropdown" class="fax-ac-dropdown"></div>
                                 </div>
                                 <div class="col-sm-4 mb-3">
                                    <label for="searchProfessionalSpecialist_fax"><fmt:message key="coverPage.lbl.fax"/></label>
                                    <input data-carlos-phone="fax" class="form-control" type="text" name="recipientFaxNumber" value="${carlos:forHtmlAttribute(not empty faxCorrection or not empty fax ? fax : param.fax)}"
                                        id="searchProfessionalSpecialist_fax" placeholder="${carlos:forHtmlAttribute(phFaxNumber)}" required/>
                                    <small class="form-text"><fmt:message key="phone.faxExtensionNotDialled"/></small>
                                </div>
                            </div>
                        </div>
                    </div>
                </div>

                <div class="card">
                    <div class="card-header">
                        <h3 class="card-title"><fmt:message key="coverPage.card.copies"/></h3>
                    </div>
                    <div class="card-body">
                        <div class="container" id="fax-additional-recipients">

                            <div class="row" id="additionalRecipientControlPanel">
                                <div class="col-sm-7 mb-3 position-relative">
                                    <label for="additionalRecipient_name"><fmt:message key="coverPage.lbl.name"/></label>
                                    <input class="form-control" type="text" value="${carlos:forHtmlAttribute(correctionCopies[0].name)}"
                                        id="additionalRecipient_name" name="additionalRecipient_name" placeholder="${carlos:forHtmlAttribute(phNameSearch)}" autocomplete="off"/>
                                    <div id="faxCcDropdown" class="fax-ac-dropdown"></div>
                                </div>
                                <div class="col-sm-3 mb-3">
                                    <label for="additionalRecipient_fax"><fmt:message key="coverPage.lbl.fax"/></label>
                                    <input data-carlos-phone="fax" class="autocomplete form-control" name="additionalRecipient_fax" type="text" value="${carlos:forHtmlAttribute(correctionCopies[0].rawFax)}"
                                        id="additionalRecipient_fax" placeholder="${carlos:forHtmlAttribute(phFaxNumber)}"/>
                                    <small class="form-text"><fmt:message key="phone.faxExtensionNotDialled"/></small>
                                </div>
                                <div class="col-sm-2 mb-3">
                                    <label for="additionalRecipient_fax_btn">&nbsp;</label>
                                    <button class="btn btn-primary" id="additionalRecipient_fax_btn" title="${carlos:forHtmlAttribute(btnAddRecipient)}" type="button">
                                        <i class="fa-solid fa-plus"></i>
                                    </button>
                               </div>
                            </div>

                            <c:forEach items="${correctionCopies}" begin="1" var="copy" varStatus="row">
                                <div class="row">
                                    <div class="col-sm-7 mb-3">
                                        <label for="copyName${row.index}"><fmt:message key="coverPage.lbl.name"/></label>
                                        <input class="form-control" id="copyName${row.index}" name="additionalRecipient_name"
                                               value="${carlos:forHtmlAttribute(copy.name)}"/>
                                    </div>
                                    <div class="col-sm-3 mb-3">
                                        <label for="copyFax${row.index}"><fmt:message key="coverPage.lbl.fax"/></label>
                                        <input class="form-control" id="copyFax${row.index}" name="additionalRecipient_fax"
                                               data-carlos-phone="fax" type="text" value="${carlos:forHtmlAttribute(copy.rawFax)}"/>
                                    </div>
                                </div>
                            </c:forEach>
                            <%-- Only show existing recipients if not displaying submission results --%>
                            <c:if test="${empty faxCorrection and (empty faxSuccessful or not faxSuccessful)}">
                                <c:forEach items="${copyToRecipients}" var="recipient" varStatus="recipientStatus">
                                    <div class="row">
                                        <div class="col-sm-12 input-group recipientGroup">
                                            <label for="existingCopyRecipient${recipientStatus.index}" class="visually-hidden"><fmt:message key="coverPage.card.copies"/></label>
                                            <input type="text" id="existingCopyRecipient${recipientStatus.index}" class="form-control" value="${carlos:forHtmlAttribute(recipient.name)} ${carlos:forHtmlAttribute(recipient.rawFax)}" disabled/>
                                            <button class="btn btn-danger" type="button" data-on-click="cover-page.remove-recipient">
                                                <i class="fa-solid fa-xmark"></i>
                                            </button>
                                        </div>
                                        <input type="hidden" name="copyToRecipients"
                                               value="${carlos:forHtmlAttribute(recipient.formFragment)}"/>
                                        <input type="hidden" name="faxRecipients"
                                               value="${carlos:forHtmlAttribute(recipient.formFragment)}"/>
                                    </div>
                                </c:forEach>
                            </c:if>
                        </div>
                    </div>
                </div>

                <c:if test="${(not empty documents or not empty consultLabsNotIncluded or not empty consultAttachmentsNotIncluded) and transactionType eq 'CONSULTATION'}">
                    <div class="card">
                        <div class="card-header">
                            <h3 class="card-title"><fmt:message key="coverPage.card.attachments"/></h3>
                        </div>
                        <div class="card-body">
                            <%@ include file="/WEB-INF/jsp/encounter/oscarConsultationRequest/attachmentsNotIncludedNotice.jspf" %>
                            <div class="container">
                                <c:if test="${not empty documents}">
                                <div class="row">
                                    <ol class="list-group list-group-numbered col-sm-12">
                                        <c:forEach items="${documents}" var="document">
                                            <li class="list-group-item">${carlos:forHtml(document)}</li>
                                            <input type="hidden" name="documents" value="${carlos:forHtmlAttribute(document)}"/>
                                        </c:forEach>
                                    </ol>
                                </div>
                                </c:if>
                                <c:if test="${not empty consultLabsNotIncluded}">
                                <div class="row">
                                    <div id="consultLabsNotIncluded" class="alert alert-warning col-sm-12 mt-3 mb-0" role="alert">
                                        <p class="mb-1"><fmt:message key="coverPage.msg.labsNotIncluded"/></p>
                                        <ul class="mb-0">
                                            <c:forEach items="${consultLabsNotIncluded}" var="labNotIncluded">
                                                <li><carlos:encode value="${labNotIncluded}"/></li>
                                            </c:forEach>
                                        </ul>
                                    </div>
                                </div>
                                </c:if>
                            </div>
                        </div>
                    </div>
                </c:if>

                <div class="card">
                    <div class="card-header">
                        <h3 class="card-title"><fmt:message key="coverPage.card.coverPage"/></h3>
                    </div>
                    <div class="card-body">
                        <div class="container">
                            <div class="row">
                                <div class="col-sm-12">
                                    <div class="form-check form-check-inline">
                                        <input class="form-check-input" type="radio" name="coverpage" id="coverpageyes" value="true" ${not empty faxCorrection and param.coverpage eq 'true' ? 'checked' : ''}
                                               data-on-change="cover-page.toggle-cover"/>
                                        <label class="form-check-label" for="coverpageyes"><fmt:message key="coverPage.lbl.yes"/></label>
                                    </div>
                                    <div class="form-check form-check-inline">
                                        <input class="form-check-input" type="radio" ${empty faxCorrection or param.coverpage ne 'true' ? 'checked' : ''} name="coverpage" id="coverpageno"
                                               value="false"
                                               data-on-change="cover-page.toggle-cover"/>
                                        <label class="form-check-label" for="coverpageno"><fmt:message key="coverPage.lbl.no"/></label>
                                    </div>
                                </div>
                            </div>
                            <div class="row" id="comments_container">
                                <div class="col-sm-12">
                                    <label for="commentsTextArea"><fmt:message key="coverPage.lbl.comments"/></label>
                                    <textarea class="form-control" name="comments" id="commentsTextArea"
                                              rows="5"><c:choose><c:when test="${not empty faxCorrection}">${carlos:forHtml(param.comments)}</c:when><c:otherwise><carlos:encode value='<%= CarlosProperties.getInstance().getProperty("DEFAULT_FAX_COVERPAGE_COMMENT", "") %>' context="html"/></c:otherwise></c:choose></textarea>
                                </div>
                            </div>
                        </div>
                    </div>
                </div>
                <div class="container" id="form-control-buttons">
                    <div class="row">
                        <div class="col-sm-12">
                            <button type="submit" id="btnSend" class="btn btn-primary btn-md float-end"
                                    <c:if test="${not empty faxCleanupFailed}">disabled="disabled"</c:if>>
                                <span class="btn-label"><i class="fa-solid fa-paper-plane"></i></span>
                                <fmt:message key="coverPage.btn.send"/>
                            </button>
                            <button formnovalidate="formnovalidate" formaction="${carlos:forHtmlAttribute(cancelAddress)}" id="btnCancel" type="submit"
                                    class="btn btn-danger btn-md float-end">
                                <i class="fa-solid fa-circle-xmark"></i>
                                <fmt:message key="coverPage.btn.cancel"/>
                            </button>
                        </div>
                    </div>
                </div>
            </form>
            <%-- Only show preview before submission, not after --%>
            <c:if test="${transactionType ne 'CONSULTATION' and (empty faxSuccessful or not faxSuccessful)}">
                <div class="card" id="preview-panel">
                    <div class="card-header">
                        <h3 class="card-title"><fmt:message key="coverPage.card.preview"/></h3>
                    </div>
                    <div class="card-body">
                        <div class="container">
                            <p class="text-muted">
                                Preview shows the generated fax PDF as server-rendered images.
                                <a id="previewPdfLink"
                                   href="${ctx}/fax/PreviewFax?faxFilePath=${carlos:forUriComponent(faxFilePath)}"
                                   target="_blank" rel="noopener noreferrer">Open PDF</a>
                            </p>
                            <div id="previewStatus" class="text-muted">Loading preview&#8230;</div>
                            <div id="previewImages" class="d-flex flex-column gap-3"></div>
                        </div>
                    </div>
                </div>
            </c:if>
        </div>

        <%-- the confirmation tags. --%>
        <c:if test="${not empty faxSuccessful}">
            <c:forEach items="${faxJobList}" var="faxJob">
                <c:choose>
                    <c:when test="${faxJob.status eq 'ERROR'}">
                        <div class="alert alert-danger" role="alert">
                            <fmt:message key="coverPage.msg.faxError">
                                <fmt:param value="${carlos:forHtml(faxJob.recipient)}"/>
                                <fmt:param value="${carlos:forHtml(faxJob.destination)}"/>
                                <fmt:param value="${carlos:forHtml(faxJob.status)}"/>
                                <fmt:param value="${carlos:forHtml(faxJob.statusString)}"/>
                            </fmt:message>
                        </div>
                    </c:when>
                    <c:otherwise>
                        <div class="alert alert-success" role="alert">
                            <fmt:message key="coverPage.msg.faxSuccess">
                                <fmt:param value="${carlos:forHtml(faxJob.recipient)}"/>
                                <fmt:param value="${carlos:forHtml(faxJob.destination)}"/>
                            </fmt:message>
                        </div>
                    </c:otherwise>
                </c:choose>
            </c:forEach>
            <input type="button" class="btn btn-danger btn-md float-end" value="${carlos:forHtmlAttribute(btnClose)}" data-on-click="close-window"/>
        </c:if>

        <c:if test="${not empty faxCleanupFailed}">
            <div class="alert alert-danger" role="alert">
                The fax was cancelled, but the preview cache or temporary file could not be fully removed.
                Please retry Cancel or contact your system administrator.
            </div>
        </c:if>
    </div>
</div>
</body>
</html>

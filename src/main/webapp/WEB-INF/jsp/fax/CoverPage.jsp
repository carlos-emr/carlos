<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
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
    CoverPage.jsp — Fax cover-page composition and pre-send preview.

    Purpose:
      Renders the "compose fax" screen shown before an eForm (and any attachments) is queued for
      faxing. The user reviews the assembled document, sets the recipient/cover-page details, and
      submits the job. Also reached from the document fax flow: FaxAnnotateViewer.jsp navigates
      the browser (GET) to FaxDocument?faxReady=true, whose Struts action forwards here.

    Access control:
      Requires the _fax READ security object. The gate scriptlet redirects to
      /securityError?type=_fax when the session lacks it, so the page never renders for
      unauthorized users.

    Preview behavior (see docs/eform-browser-pdf-renderer.md):
      The document is previewed two ways. Inline page IMAGES are produced via
      NioFileManager.createCacheVersion2 and require _edoc READ; a user without _edoc still gets a
      working "Open PDF" link (soft degradation), so the preview never hard-fails on missing _edoc.

    Key request parameters / attributes:
      faxFilePath   - server-generated path of the assembled PDF being previewed/faxed
      showAs        - "image" selects the inline page-image preview; otherwise the PDF is served
      pageNumber    - 1-based page selector for the image preview
      demographicNo - patient the fax relates to
      letterheadFax - clinic/sender fax number used to select and prefill the sending fax account
      fax           - recipient fax number prefilled into the form
      docId         - document number when arriving from the document fax flow

    @since 2014-08-29
--%>

<!DOCTYPE html>

<%@ page import="io.github.carlos_emr.CarlosProperties" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.FaxConfig" %>
<%@ page import="java.util.List" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<%@ taglib uri="carlos" prefix="carlos" %>

<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_fax" rights="r" reverse="<%=true%>">
	<%authed=false; %>
	<%response.sendRedirect(request.getContextPath() + "/securityError?type=_fax");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <fmt:setBundle basename="oscarResources"/>
<%-- Attribute-context localized strings are resolved into variables here and rendered below
     through carlos:forHtmlAttribute. fmt:message writes the bundle value raw, so a future
     translation containing a quote would break out of the attribute it sits in. The bundles are
     developer-controlled, so this is hardening rather than a live XSS, but the encoder is what
     keeps it that way. --%>
<fmt:message key="coverPage.ph.nameSearch" var="phNameSearch"/>
<fmt:message key="coverPage.ph.faxNumber" var="phFaxNumber"/>
<fmt:message key="coverPage.btn.addRecipient" var="btnAddRecipient"/>
<fmt:message key="coverPage.btn.close" var="btnClose"/>

    <title><fmt:message key="coverPage.title"/></title>

    <c:set var="ctx" value="${ pageContext.request.contextPath }" scope="page"/>
    <link rel="stylesheet" href="${ctx}/library/bootstrap/5.3.8/css/bootstrap.min.css" type="text/css"/>
    <link href="${ctx}/library/jquery/jquery-ui-1.14.2.min.css" rel="stylesheet" type="text/css"/>
    <link rel="stylesheet" href="${ctx}/css/fontawesome-all.min.css" type="text/css"/>

    <script type="text/javascript" src="${ctx}/library/jquery/jquery-3.7.1.min.js"></script>
    <script type="text/javascript" src="${ctx}/library/jquery/jquery.validate-1.21.0.min.js"></script>
    <script type="text/javascript" src="${ctx}/library/jquery/jquery-ui-1.14.2.min.js"></script>
    <script type="text/javascript" src="${ctx}/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"></script>
    <script type="text/javascript" src="${ctx}/js/faxRecipientAutocomplete.js"></script>

    <script type="text/javascript">

        top.window.resizeTo("1050", "850");

        // Action to remove additional recipients from the form.
        function removeRecipient(element) {
            $(element).closest('.row').remove();
        }

        // Show loading screen after submiting and validating the form.
        function submitForm(event) {
            const submit = event.submitter;
            if (submit && submit.id === 'btnCancel') {
                return true;
            }

            // Attachments that will be left out must be confirmed before the fax goes.
            const confirmLeftOut = document.getElementById('confirmSendWithoutUnavailable');
            if (confirmLeftOut && !confirmLeftOut.checked) {
                confirmLeftOut.reportValidity();
                confirmLeftOut.focus();
                return false;
            }

            const coverPageForm = document.getElementById('coverPageForm');
            if (coverPageForm.checkValidity()) {
                return ShowSpin(true);
            }
            return false;
        }
    </script>

    <%--
        Action return flashy confirmation messages.
    --%>
    <c:if test="${ not empty faxSuccessful and faxSuccessful }">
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

        img {
            max-width: 100%;
            height: auto;
            width: auto \9;
        }

        /* Keep composition and review in a predictable reading order at every popup size. */
        .fax-compose {
            display: grid;
            grid-template-columns: repeat(2, minmax(0, 1fr));
            align-items: stretch;
            gap: 1rem;
        }

        .fax-compose-wide {
            grid-column: 1 / -1;
        }

        .fax-section {
            min-width: 0;
            border: 1px solid var(--bs-border-color);
        }

        .fax-section .card-header {
            padding: .75rem 1rem;
        }

        .fax-section .card-title {
            margin: 0;
            font-size: 1.125rem;
        }

        .fax-section .card-body {
            padding: 1rem;
        }

        .fax-section .card-body > .container {
            max-width: none;
            padding-right: 0;
            padding-left: 0;
        }

        .fax-section .form-control,
        .fax-section .form-select {
            min-width: 0;
        }

        .fax-review-warning {
            overflow-wrap: anywhere;
        }

        #form-control-buttons {
            display: flex;
            flex-wrap: wrap;
            justify-content: flex-end;
            gap: .75rem;
            padding: 1rem;
            border-top: 1px solid var(--bs-border-color);
            background-color: var(--bs-tertiary-bg);
        }

        #form-control-buttons button {
            min-width: 6rem;
        }

        /* Retain the existing visual Cancel/Send order and the form's DOM/tab order. */
        #btnSend {
            order: 1;
        }

        .fax-preview {
            margin-top: 1rem;
        }

        @media (max-width: 767.98px) {
            .fax-compose {
                grid-template-columns: minmax(0, 1fr);
            }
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

        #oscarFaxHeader {
            width: 100%;
            border-collapse: collapse;
            margin-top: .5%;
            margin-bottom: 15px;
        }

        table#oscarFaxHeader tr td {
            padding: 1px 5px;
            background-color: #F3F3F3;
        }

        #oscarFaxHeader #oscarFaxHeaderLeftColumn {
            width: 19.5% !important;
            background-color: white;
            padding: 0px;
            padding-right: .5% !important;
            width: 20%;
        }

        #oscarFaxHeader #oscarFaxHeaderLeftColumn h1 {
            margin: 0px;
            padding: 7px !important;
            display: block;
            font-size: large !important;
            background-color: black;
            color: white;
            font-weight: bold;
        }

        #oscarFaxHeaderRightColumn {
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

    </style>

</head>
<body>
    <%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>
<jsp:include page="/WEB-INF/jsp/includes/spinner.jspf" flush="true"/>
<div id="bodyrow" class="container-fluid">

    <div id="bodycolumn" class="col-sm-12">

        <div id="page-header">

            <table id="oscarFaxHeader">
                <tr>
                    <td id="oscarFaxHeaderLeftColumn"><h1><fmt:message key="coverPage.title"/></h1></td>

                    <td id="oscarFaxHeaderCenterColumn"><carlos:encode value='${ transactionType }' context="forHtml"/></td>
                    <td id="oscarFaxHeaderRightColumn" align=right>
						<span class="HelpAboutLogout"> 
							<a style="font-size: 10px; font-style: normal;" href="${pageContext.request.contextPath}/encounter/ViewAbout"
                               target="_new">About</a>
						</span>
					</td>
				</tr>
			</table>
		</div>
		
		<div id="page-body">
		
			<c:set var="formAction" value="${ctx}/fax/faxAction" />
			<c:if test="${ transactionType eq 'CONSULTATION' }">
				<c:set var="formAction" value="${ctx}/encounter/oscarConsultationRequest/ConsultationFormFax" />
			</c:if>
			
			<c:if test="${not empty faxCorrection}">
                <div class="alert alert-danger" role="alert">${carlos:forHtml(faxCorrection)}</div>
            </c:if>
            <form id="coverPageForm" class="d-flex flex-wrap align-items-center gap-2" action='${ formAction }' onsubmit="return submitForm(event)" method="post" novalidate>
			
				<input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
                <input type="hidden" name="requestId" value="<carlos:encode value='${ reqId }' context="htmlAttribute"/>" />
				<input type="hidden" name="reqId" value="<carlos:encode value='${ reqId }' context="htmlAttribute"/>" />
				<input type="hidden" name="transactionId" value="<carlos:encode value='${ not empty reqId ? reqId : transactionId }' context="htmlAttribute"/>" />
				<input type="hidden" name="transactionType" value="<carlos:encode value='${ transactionType }' context="htmlAttribute"/>" />
				<input type="hidden" name="demographicNo" value="<carlos:encode value='${ not empty demographicNo ? demographicNo : param.demographicNo }' context="htmlAttribute"/>" />
				<input type="hidden" name="faxFilePath" value="<carlos:encode value='${ faxFilePath }' context="htmlAttribute"/>" />
		  		
		  		<%-- to be removed soon below --%>
		  		<input type="hidden" name="documents" value="<carlos:encode value='${ documents }' context="htmlAttribute"/>" />
		  		<input type="hidden" name="transType" value="<carlos:encode value='${ transType }' context="htmlAttribute"/>" />
							
				<div class="card fax-section">
				  	<div class="card-header">
						<h3 class="card-title"><fmt:message key="coverPage.card.from"/></h3>
					</div>
					<div class="card-body">
						<div class="container">
							<div class="row">
							<div class="col-sm-12 mb-3">
							  <label for="senderFaxAccount"><fmt:message key="coverPage.lbl.faxAccount"/></label>
							  <%-- The consultation form posts the chosen Fax Account as that account's fax
							       number (faxAccount). Comparing it with the account id, as this used to, never
							       matched, so the cover page fell back to the letterhead's fax or the first
							       account and sent from a sender nobody chose (issue #5278). With no choice
							       posted (the other fax entry points) the letterhead fax picks, as before. --%>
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
							  <select class="form-select" name="senderFaxNumber"  id="senderFaxAccount">
									<%-- A chosen account that is no longer active is not replaced by another:
									     the empty value makes Send refuse until the clinician picks one. --%>
									<c:if test="${ not empty requestScope.faxAccount and not chosenSenderOffered }">
										<fmt:message var="faxAccountUnavailable" key="coverPage.msg.faxAccountUnavailable">
											<fmt:param value="${ requestScope.faxAccount }"/>
										</fmt:message>
										<option value="" selected><carlos:encode value='${ faxAccountUnavailable }' context="html"/></option>
									</c:if>
									<c:forEach items="${ requestScope.accounts }" var="account">
										<option value="<carlos:encode value='${ account.faxNumber }' context="htmlAttribute"/>" ${ chosenSenderOffered and account.faxNumber eq chosenSenderFax ? 'selected' : '' } >
							    			${carlos:forHtml(account.accountName)} (${carlos:forHtml(account.faxNumber)})
							    		</option>
									</c:forEach>
							  </select>
	
							  <%-- to be removed soon below --%>
							  <input type="hidden" name="sendersFax" value="<carlos:encode value='${ not empty letterheadFax ? letterheadFax : param.letterheadFax }' context="htmlAttribute"/>" />
							</div>
							</div>
							<!-- <div class="row">
								<label >Override Return Fax Number?</label>
							</div>
							<div class="row">
							
								<label class="form-check form-check-inline" for="overridefaxyes">
									<input type="radio" name="isOverrideFaxNumber" id="overridefaxyes" value="true" 
										onchange="document.getElementById('overridefax_container').style.display = 'block';" />Yes
								</label>
								<label class="form-check form-check-inline" for="overridefaxno">
									<input type="radio" checked="checked" name="isOverrideFaxNumber" id="overridefaxno" 
										value="false" onchange="document.getElementById('overridefax_container').style.display = 'none';" />No
								</label>
							</div>
							<div class="row" id="overridefax_container" style="display:none;">
								<input type="text" class="form-control" name="overrideFaxNumber" value="" placeholder="${carlos:forHtmlAttribute(phFaxNumber)}"/>
							</div> -->
						</div>
					</div>
				</div>
				
				<div class="card fax-section">
				  	<div class="card-header">
						<h3 class="card-title"><fmt:message key="coverPage.card.to"/></h3>
					</div>
				  	<div class="card-body">
						<div class="container">
                            <div class="row" id="fax-recipients">
								<div class="col-sm-8 mb-3" style="position:relative;">
									<label for="searchProfessionalSpecialist_name"><fmt:message key="coverPage.lbl.name"/></label>
                                    <input class="form-control" type="text" name="recipient" value="<carlos:encode value='${ professionalSpecialistName }' context="htmlAttribute"/>"
                                        id="searchProfessionalSpecialist_name" placeholder="${carlos:forHtmlAttribute(phNameSearch)}" required autocomplete="off"/>
                                    <div id="faxRecipientDropdown" class="fax-ac-dropdown"></div>
								 </div>
								 <div class="col-sm-4 mb-3">
									<label for="searchProfessionalSpecialist_fax"><fmt:message key="coverPage.lbl.fax"/></label>
									<input data-carlos-phone="fax" class="form-control" type="text" name="recipientFaxNumber" value="<carlos:encode value='${ not empty faxCorrection or not empty fax ? fax : param.fax }' context="htmlAttribute"/>"
										id="searchProfessionalSpecialist_fax" placeholder="${carlos:forHtmlAttribute(phFaxNumber)}" required/>
                                            <small class="form-text"><fmt:message key="phone.faxExtensionNotDialled"/></small>
								</div>
							</div>
						</div>
					</div>
				</div>
		
				<div class="card fax-section fax-compose-wide">
				  	<div class="card-header">
						<h3 class="card-title"><fmt:message key="coverPage.card.copies"/></h3>
					</div>
				  	<div class="card-body">
				  		<div class="container" id="fax-additional-recipients" >

                            <div class="row" id="additionalRecipientControlPanel">
                                <div class="col-sm-7 mb-3" style="position:relative;">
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
                            <c:if test="${ empty faxCorrection and (empty faxSuccessful or not faxSuccessful) }">
                                        <c:forEach items="${ copyToRecipients }" var="recipient" varStatus="recipientStatus">
							  			<div class="row">
								  			<div class="col-sm-12 input-group recipientGroup">
                                        <label for="existingCopyRecipient${recipientStatus.index}" class="visually-hidden"><fmt:message key="coverPage.card.copies"/></label>
											      <input type="text" id="existingCopyRecipient${recipientStatus.index}" class="form-control" value="<carlos:encode value='${ recipient.name }' context="htmlAttribute"/> <carlos:encode value='${ recipient.rawFax }' context="htmlAttribute"/>" disabled/>
											      <button class="btn btn-danger" type="button" onclick="removeRecipient(this)">
											        <i class="fa-solid fa-xmark"></i>
											      </button>
	                                    </div>
	                                    <input type="hidden" name="copyToRecipients"
	                                           value="${carlos:forHtmlAttribute(recipient.formFragment)}"/>

	                                        <%-- to be removed below --%>
	                                    <input type="hidden" name="faxRecipients"
	                                           value="${carlos:forHtmlAttribute(recipient.formFragment)}"/>
	                                </div>
	                            </c:forEach>
                            </c:if>
                        </div>
                    </div>
                </div>

                <c:if test="${ transactionType eq 'CONSULTATION' and (not empty documents or not empty attachmentWarnings or not empty consultLabsNotIncluded or not empty consultAttachmentsNotIncluded) }">
                    <div class="card fax-section fax-compose-wide">
                        <div class="card-header">
                            <h3 class="card-title"><fmt:message key="coverPage.card.attachments"/></h3>
                        </div>
                        <div class="card-body">
                            <%@ include file="/WEB-INF/jsp/encounter/oscarConsultationRequest/attachmentsNotIncludedNotice.jspf" %>
                <c:if test="${ not empty attachmentWarnings and transactionType eq 'CONSULTATION' }">
                    <div id="consult-attachment-warnings" class="alert alert-warning fax-review-warning" role="alert">
                        <fmt:message key="encounter.oscarConsultationRequest.msgAttachmentsUnavailable"/>
                        <ul class="mb-0">
                            <c:forEach items="${ attachmentWarnings }" var="attachmentWarning">
                                <%-- Type and id only, worded from the bundle; see ConsultAttachmentWarning. --%>
                                <c:set var="attachmentTypeLabel"><fmt:message key="${ attachmentWarning.typeLabelKey }"/></c:set>
                                <c:set var="attachmentWarningText"><fmt:message key="${ attachmentWarning.messageKey }"><fmt:param value="${ attachmentTypeLabel }"/><fmt:param value="${ attachmentWarning.id }"/></fmt:message></c:set>
                                <li><carlos:encode value="${ attachmentWarningText }"/></li>
                            </c:forEach>
                        </ul>
                        <%-- The opaque ticket binds consent to the server-observed warning set.
                             Rendering must find the same issues before the fax can be queued. --%>
                        <input type="hidden" name="consultAttachmentApproval" value="${carlos:forHtmlAttribute(consultAttachmentApproval)}"/>
                        <div class="form-check mt-2">
                            <%-- required for checkValidity() in submitForm, which shows the browser's own
                                 prompt. The validate() rules below turn jQuery Validate's required check off
                                 for this box, so it adds no untranslated "This field is required." label. --%>
                            <input class="form-check-input" type="checkbox" id="confirmSendWithoutUnavailable"
                                   name="confirmAttachmentOmissions" value="true" required>
                            <label class="form-check-label" for="confirmSendWithoutUnavailable">
                                <fmt:message key="consultation.fax.confirmSendWithoutUnavailable"/>
                            </label>
                        </div>
                    </div>
                </c:if>

                <c:if test="${ not empty documents and transactionType eq 'CONSULTATION' }">
                            <div class="container">
                                <c:if test="${ not empty documents }">
                                <div class="row">
                                    <ol class="list-group list-group-numbered col-sm-12">
                                        <c:forEach items="${ documents }" var="document">
                                            <li class="list-group-item">${carlos:forHtml(document)}</li>
                                            <input type="hidden" name="documents" value="<carlos:encode value='${ document }' context="htmlAttribute"/>"/>
                                        </c:forEach>
                                    </ol>
                                </div>
                                </c:if>
                                <%-- Issue #4693: attached labs the faxed PDF cannot draw (CML, MDS, PathNet, or
                                     an unconfirmed source). The fax names them on a page after the
                                     consultation letter; the sender sees them here before sending.
                                     consultLabsNotIncluded is ConsultationLabsNotIncluded.REQUEST_ATTRIBUTE. --%>
                                <c:if test="${ not empty consultLabsNotIncluded }">
                                <div class="row">
                                    <div id="consultLabsNotIncluded" class="alert alert-warning col-sm-12 mt-3 mb-0" role="alert">
                                        <p class="mb-1"><fmt:message key="coverPage.msg.labsNotIncluded"/></p>
                                        <ul class="mb-0">
                                            <c:forEach items="${ consultLabsNotIncluded }" var="labNotIncluded">
                                                <li><carlos:encode value="${ labNotIncluded }"/></li>
                                            </c:forEach>
                                        </ul>
                                    </div>
                                </div>
                                </c:if>
                            </div>
                </c:if>
                        </div>
                    </div>
                </c:if>

                <div class="card fax-section fax-compose-wide">
                    <div class="card-header">
                        <h3 class="card-title"><fmt:message key="coverPage.card.coverPage"/></h3>
                    </div>
                    <div class="card-body">
                        <div class="container">
                            <div class="row">
                                <div class="col-sm-12">
                                    <div class="form-check form-check-inline">
                                        <input class="form-check-input" type="radio" name="coverpage" id="coverpageyes" value="true" ${not empty faxCorrection and param.coverpage eq 'true' ? 'checked' : ''}
                                               onchange="document.getElementById('comments_container').style.display = 'block';"/>
                                        <label class="form-check-label" for="coverpageyes"><fmt:message key="coverPage.lbl.yes"/></label>
                                    </div>
                                    <div class="form-check form-check-inline">
                                        <input class="form-check-input" type="radio" ${empty faxCorrection or param.coverpage ne 'true' ? 'checked' : ''} name="coverpage" id="coverpageno"
                                               value="false"
                                               onchange="document.getElementById('comments_container').style.display = 'none';"/>
                                        <label class="form-check-label" for="coverpageno"><fmt:message key="coverPage.lbl.no"/></label>
                                    </div>
                                </div>
                            </div>
                            <div class="row" id="comments_container">
                                <div class="col-sm-12">
                                    <label for="commentsTextArea"><fmt:message key="coverPage.lbl.comments"/></label>
                                    <textarea class="form-control" name="comments" id="commentsTextArea"
                                              rows="5"><c:choose><c:when test="${not empty faxCorrection}">${carlos:forHtml(param.comments)}</c:when><c:otherwise><%= org.owasp.encoder.Encode.forHtmlContent(CarlosProperties.getInstance().getProperty("DEFAULT_FAX_COVERPAGE_COMMENT", "")) %></c:otherwise></c:choose></textarea>
                                </div>
                            </div>
                        </div>
                    </div>
                </div>
                <div class="container" id="form-control-buttons">
                    <div class="row">
                        <div class="col-sm-12">
                            <button type="submit" id="btnSend" class="btn btn-primary btn-md float-end" name="method" value="queue"
                                    <c:if test="${ not empty faxCleanupFailed }">disabled="disabled"</c:if>>
                                <span class="btn-label"><i class="fa-solid fa-paper-plane"></i></span>
                                <fmt:message key="coverPage.btn.send"/>
                            </button>
                            <button formnovalidate="formnovalidate" id="btnCancel" type="submit"
                                    class="btn btn-danger btn-md float-end" name="method" value="cancel">
                                <i class="fa-solid fa-circle-xmark"></i>
                                <fmt:message key="coverPage.btn.cancel"/>
                            </button>
                </div>
            </form>
            <%-- Only show preview before submission, not after --%>
            <c:if test="${ transactionType ne 'CONSULTATION' and (empty faxSuccessful or not faxSuccessful) }">
                <div class="card fax-section fax-preview" id="preview-panel">
                    <div class="card-header">
                        <h3 class="card-title"><fmt:message key="coverPage.card.preview"/></h3>
                    </div>
                    <div class="card-body">
                        <div class="container">
                            <p class="text-muted">
                                Preview shows the generated fax PDF as server-rendered images.
                                <a id="previewPdfLink"
                                   href="${ctx}/fax/faxAction?method=getPreview&faxFilePath=${carlos:forUriComponent(faxFilePath)}"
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
        <c:if test="${ not empty faxSuccessful }">
            <c:forEach items="${ faxJobList }" var="faxJob">
                <c:choose>
                    <c:when test="${ faxJob.status eq 'ERROR' }">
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
            <input type="button" class="btn btn-danger btn-md float-end" value="${carlos:forHtmlAttribute(btnClose)}" onclick="window.close();"/>
        </c:if>

        <%-- cancel() no longer redirects (and silently discards the message) when
             faxManager.flush fails to clear the preview cache / temporary file; render the
             failure here instead so the user knows the cleanup (and PHI removal) did not
             complete. --%>
        <c:if test="${ not empty faxCleanupFailed }">
            <div class="alert alert-danger" role="alert">
                The fax was cancelled, but the preview cache or temporary file could not be fully removed.
                Please retry Cancel or contact your system administrator.
            </div>
        </c:if>
    </div>
</div>

<script type="text/javascript">
    var ctx = "${carlos:forJavaScript(ctx)}";
    
    // HTML entity encoding function to prevent XSS
    function escapeHtml(text) {
        if (!text) return '';
        var map = {
            '&': '&amp;',
            '<': '&lt;',
            '>': '&gt;',
            '"': '&quot;',
            "'": '&#039;'
        };
        return text.toString().replace(/[&<>"']/g, function(m) { return map[m]; });
    }

    function getPreviewPageCount(callback) {
        var faxFilePath = $("input[name='faxFilePath']").val();
        if (!faxFilePath) {
            callback(0);
            return;
        }

        $.post(ctx + "/fax/faxAction", {
            method: "getPageCount",
            faxFilePath: faxFilePath
        }).done(function (resultdata) {
            callback(resultdata.pageCount || 0);
        }).fail(function (jqXHR) {
            // Surface the status: a 403 (missing document privilege) needs different operator
            // action than a 404/500, and collapsing them all into "Preview unavailable" hid that.
            console.error("Fax preview page count request failed with HTTP status " + jqXHR.status);
            callback(0, jqXHR.status);
        });
    }

    // Cap how many page-image elements are materialized up front so a very large PDF cannot make the
    // cover page slow or unresponsive; the rest render on demand via a "Show remaining" button. Each
    // <img> is also natively lazy-loaded.
    var PREVIEW_INITIAL_PAGE_CAP = 25;

    function appendPreviewImage(container, faxFilePath, pageNumber) {
        var image = $("<img />")
            .attr("src", ctx + "/fax/faxAction?method=getPreview&showAs=image&faxFilePath=" + encodeURIComponent(faxFilePath) + "&pageNumber=" + pageNumber)
            .attr("alt", "Fax preview page " + pageNumber)
            .attr("loading", "lazy")
            .addClass("img-fluid border rounded bg-white")
            .css("background-image", "url('" + ctx + "/images/loader.gif')")
            .css("background-position", "50% 50%")
            .css("background-repeat", "no-repeat")
            // A user without the _edoc privilege gets a 403 from getPreview for every page image;
            // without this handler each broken <img> sits on the page captioned
            // "Showing N pages", which reads as a successful preview instead of a degraded one.
            .on("error", function () {
                $(this).remove();
                var previewStatus = $("#previewStatus");
                if (!previewStatus.data("degraded")) {
                    previewStatus.data("degraded", true)
                        .text("Preview images are not available for your role or this document. Use Open PDF to review the generated fax document.");
                }
            });

        $("<div />")
            .addClass("mb-3")
            .append($("<div />").addClass("small text-muted mb-1").text("Page " + pageNumber))
            .append(image)
            .appendTo(container);
    }

    function renderPreviewImages(pageCount, failureStatus) {
        var faxFilePath = $("input[name='faxFilePath']").val();
        var previewStatus = $("#previewStatus");
        var previewImages = $("#previewImages");

        previewImages.empty();

        if (!faxFilePath || pageCount < 1) {
            // A 403 means this user lacks the document privilege the inline image preview needs
            // (soft degradation: Open PDF still works); other failures are generic.
            if (failureStatus === 403) {
                previewStatus.text("Preview images are not available for your role. Use Open PDF to review the generated fax document.");
            } else {
                previewStatus.text("Preview unavailable. Use Open PDF to review the generated fax document.");
            }
            return;
        }

        var initialCount = Math.min(pageCount, PREVIEW_INITIAL_PAGE_CAP);
        // Reflect the initial cap so the count is not misleading for a large fax: only the first
        // initialCount pages render up front until the user clicks "Show remaining …".
        if (pageCount > initialCount) {
            previewStatus.text("Showing first " + initialCount + " of " + pageCount + " pages.");
        } else {
            previewStatus.text("Showing " + pageCount + " page" + (pageCount === 1 ? "" : "s") + ".");
        }

        for (var i = 1; i <= initialCount; i++) {
            appendPreviewImage(previewImages, faxFilePath, i);
        }

        if (pageCount > initialCount) {
            var remaining = pageCount - initialCount;
            var showMore = $("<button />")
                .attr("type", "button")
                .addClass("btn btn-outline-secondary btn-sm mb-3")
                .text("Show remaining " + remaining + " page" + (remaining === 1 ? "" : "s"))
                .on("click", function () {
                    $(this).remove();
                    for (var j = initialCount + 1; j <= pageCount; j++) {
                        appendPreviewImage(previewImages, faxFilePath, j);
                    }
                    // All pages are now materialized, so the "first N of M" status no longer holds.
                    previewStatus.text("Showing all " + pageCount + " page" + (pageCount === 1 ? "" : "s") + ".");
                });
            previewImages.append(showMore);
        }
    }

    $(document).ready(function () {
        $("#comments_container").toggle($("#coverpageyes").prop("checked"));
        if ($("#previewImages").length) {
            getPreviewPageCount(renderPreviewImages);
        }

        /*
        * Fax recipient autocomplete (pharmacy + specialist) for the primary To field.
        */
        setupFaxRecipientAutocomplete({
            contextPath: ctx,
            nameInputId: 'searchProfessionalSpecialist_name',
            faxInputId:  'searchProfessionalSpecialist_fax',
            dropdownId:  'faxRecipientDropdown'
        });

        /*
        * Fax recipient autocomplete for the CC field.
        */
        setupFaxRecipientAutocomplete({
            contextPath: ctx,
            nameInputId: 'additionalRecipient_name',
            faxInputId:  'additionalRecipient_fax',
            dropdownId:  'faxCcDropdown'
        });

        /*
        * Action to add additional recipients to this fax transmission
        */
        $("#additionalRecipient_fax_btn").click(function () {

            var nameElement = $("#additionalRecipient_name");
            var faxElement = $("#additionalRecipient_fax");
            var name = nameElement.val();
            const phone = window.carlosPhoneInput;
            if (phone && !phone.check(faxElement[0])) return;
            const answer = phone?.read(faxElement.val(), 'fax');
            if (answer?.outcome === 'flagged') {
                alert(phone.messageText(answer));
                faxElement.focus();
                return;
            }
            var fax = answer?.shown ?? faxElement.val();

            if (!fax.trim()) {
                faxElement.addClass('invalid').focus();
                return;
            }

            // For display
            var inputValue = name + " " + fax;

            // Both native form fields carry the JSON object members without the outer braces.
            var submitValue = JSON.stringify({name: name, fax: fax}).slice(1, -1);

            // Build the row as DOM nodes and assign the user-derived values with .val(), never by
            // splicing them into an HTML string. A name containing an apostrophe (e.g. O'Brien) would
            // otherwise break out of a single-quoted value attribute and inject markup (DOM XSS);
            // .val() sets the value property directly, so no HTML parsing of the value occurs.
            var $group = $('<div class="col-sm-12 input-group recipientGroup"></div>')
                .append($('<input type="text" class="form-control" disabled/>').val(inputValue))
                .append($('<button class="btn btn-danger remove-additional-recipient-btn" type="button"></button>')
                    .attr('onclick', 'removeRecipient(this)')
                    .append('<span class="fa-solid fa-trash"></span>'));
            var $row = $('<div class="row"></div>')
                .append($group)
                .append($('<input type="hidden" name="copyToRecipients"/>').val(submitValue))
                .append($('<input type="hidden" name="faxRecipients"/>').val(submitValue));
            $("#fax-additional-recipients").append($row);

            if (phone) phone.setValue(faxElement[0], '');
            else faxElement.val('');
            nameElement.val("");

        })

        /*
         * Validate the form before submission
         */
        // The reader owns the localized refusal message. Validate must use the same result
        // when it writes aria-invalid after focusout, including for a pending copy.
        $.validator.addMethod('coverFaxAccepted', function (value, element) {
            return window.carlosPhoneInput?.tidy(element).outcome !== 'flagged';
        }, '');

        $('#coverPageForm').validate({
            onkeyup: function (element, event) {
                // Let the user finish typing before tidy formats or reports the number.
                if (window.carlosPhoneInput && element.matches('[data-carlos-phone="fax"]')) return;
                $.validator.defaults.onkeyup.call(this, element, event);
            },
            rules: {
                // submitForm checks this box itself and shows the browser's own prompt.
                confirmAttachmentOmissions: {
                    required: false
                },
                recipientFaxNumber: {
                    required: true,
                    coverFaxAccepted: true
                },
                recipient: {
                    required: true
                },
                additionalRecipient_fax: {
                    required: {
                        depends: function (element) {
                            return $("#additionalRecipient_name").val().length > 0;
                        }
                    },
                    coverFaxAccepted: true
                }
            },
            messages: {
                additionalRecipient_fax: {
                    required: "Recipient fax number required"
                },
                recipientFaxNumber: {
                    required: "Recipient fax number required"
                },
                recipient: "Recipient name required"
            },
            errorClass: 'invalid',
            validClass: 'valid'

        })

    })

</script>
</body>
</html>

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
    ConsultationFormRequest.jsp — Consultation Request create/edit form.

    Renders the full consultation request UI including patient demographics,
    referring practitioner, specialist selection, clinical data (allergies,
    medications, reason), attachment management, and action buttons
    (submit/update/print/fax). Handles both new requests (no requestId) and
    editing existing requests (requestId present).

    Model attribute: page (CarlosConsultationFormRequestViewModel)

    @since 2005-01-11
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <title><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.title"/></title>
    <base href="${pageContext.request.contextPath}/">
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/css/healthCareTeam.css"/>
    <carlos:stylesheet href="/css/encounter/carlosConsultationFormRequest.css"/>
    <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
    <carlos:script src="/js/jquery_oscar_defaults.js" defer="defer"/>
    <c:if test="${page.oceanEnabled}">
        <carlos:script src="/js/custom/ocean/global.js" defer="defer"/>
        <carlos:script id="mainScript" src="/js/custom/ocean/conreq.js" ocean-host="${carlos:forHtmlAttribute(page.oceanHost)}" defer="defer"/>
    </c:if>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/encounter/carlosConsultationFormRequest.js" defer="defer"/>
    <carlos:script src="/js/encounter/carlosConsultationFormSpecialists.js" defer="defer"/>
    <carlos:script src="/js/encounter/carlosConsultationFormAttachments.js" defer="defer"/>
</head>
<body>
<div id="consultationFormRoot" data-start="consultation.form" data-settings="${carlos:forJsonAttribute(page.settings)}">
    <c:if test="${not empty requestScope.phoneFaxError}">
        <p class="alert alert-danger" role="alert"><carlos:encode value="${requestScope.errorMessage}" context="html"/></p>
    </c:if>
    <%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>
    <jsp:include page="/WEB-INF/jsp/includes/spinner.jspf" flush="true"/>
    <c:if test="${not empty actionErrors}">
        <div class="alert alert-danger m-2">
            <carlos:messages value="${actionErrors}" cssClass="errorMessage mb-0"/>
        </div>
    </c:if>
    <c:if test="${page.consultationEditConflict}">
        <p class="mx-2"><a target="_blank" rel="noopener" href="${carlos:forHtmlAttribute(page.reopenUrl)}"><fmt:message key="consultation.editConflict.reopen"/></a></p>
    </c:if>

    <form id="EctConsultationFormRequest2Form" name="EctConsultationFormRequest2Form"
          action="${pageContext.request.contextPath}/encounter/RequestConsultationUpdate" method="post">
        <c:if test="${page.postSignedInProvider}">
            <input type="hidden" name="providerNo" value="${carlos:forHtmlAttribute(page.signedInProviderNo)}">
        </c:if>
        <input type="hidden" name="demographicNo" id="demographicNo" value="${carlos:forHtmlAttribute(page.demographicNo)}">
        <c:choose>
            <c:when test="${page.existingRequest}">
                <input type="hidden" name="consultationVersion" value="${carlos:forHtmlAttribute(page.editVersion)}">
            </c:when>
            <c:otherwise>
                <input type="hidden" name="${carlos:forHtmlAttribute(page.submissionParamName)}" value="${carlos:forHtmlAttribute(page.submissionToken)}">
            </c:otherwise>
        </c:choose>
        <input type="hidden" name="requestId" id="requestId" value="${carlos:forHtmlAttribute(page.requestId)}">
        <input type="hidden" name="ext_appNo" value="${carlos:forHtmlAttribute(page.appNo)}">
        <input type="hidden" name="source" value="${carlos:forHtmlAttribute(page.source)}">
        <input type="hidden" id="saved" value="false">
        <input type="hidden" id="contextPath" value="${pageContext.request.contextPath}">

        <%-- Page Header --%>
        <div class="page-header-bar d-flex align-items-center justify-content-between">
            <h4 class="page-header-title mb-0">
                <i class="fa-solid fa-file-medical me-2"></i><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.title"/>
            </h4>
            <div class="d-flex align-items-center gap-2">
                <span class="badge bg-light text-dark border consult-text-sm">
                    <carlos:encode value="${page.patientName}" context="html"/> &mdash; <carlos:encode value="${page.patientSex}" context="html"/> <carlos:encode value="${page.patientAge}" context="html"/>
                </span>
                <c:if test="${page.oceanEnabled}">
                    <fmt:message var="oceanAttachmentsFailed" key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgOceanAttachmentsFailed"/>
                    <fmt:message var="oceanAttachmentsWaiting" key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgOceanAttachmentsWaiting"/>
                    <span id="ocean" class="consult-hidden"
                          data-attachments-failed="${carlos:forHtmlAttribute(oceanAttachmentsFailed)}"
                          data-attachments-waiting="${carlos:forHtmlAttribute(oceanAttachmentsWaiting)}"></span>
                    <c:if test="${not page.existingRequest}">
                        <span id="oceanReferButton" class="oceanRefer"></span>
                    </c:if>
                </c:if>
                <button type="button" class="btn btn-secondary btn-sm ms-1" data-on-click="close-window">
                    <fmt:message key="global.btnBack"/>
                </button>
            </div>
        </div>

        <%-- Main Content: Sidebar + Form --%>
        <div class="container-fluid py-2">
            <div class="row g-3">

                <%-- Left Sidebar: Status & Attachments --%>
                <div class="col-md-3 col-lg-2 consult-sidebar">
                    <div class="card mb-2">
                        <div class="card-body p-2">
                            <small class="text-muted d-block"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgCreated"/></small>
                            <small class="fw-semibold"><carlos:encode value="${page.createdByProviderName}" context="html"/></small>
                        </div>
                    </div>

                    <div class="card mb-2">
                        <div class="card-header p-2 fw-semibold consult-text-sm">
                            <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgStatus"/>
                        </div>
                        <div class="card-body p-2">
                            <div class="form-check">
                                <input class="form-check-input" type="radio" name="status" value="1" id="status1" ${page.status eq '1' ? 'checked' : ''}/>
                                <label class="form-check-label consult-text-sm" for="status1"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgNoth"/></label>
                            </div>
                            <div class="form-check">
                                <input class="form-check-input" type="radio" name="status" value="2" id="status2" ${page.status eq '2' ? 'checked' : ''}/>
                                <label class="form-check-label consult-text-sm" for="status2"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgSpecCall"/></label>
                            </div>
                            <div class="form-check">
                                <input class="form-check-input" type="radio" name="status" value="3" id="status3" ${page.status eq '3' ? 'checked' : ''}/>
                                <label class="form-check-label consult-text-sm" for="status3"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgPatCall"/></label>
                            </div>
                            <c:if test="${page.eReferral}">
                                <div class="form-check">
                                    <input class="form-check-input" type="radio" name="status" value="5" id="status5" ${page.status eq '5' ? 'checked' : ''}/>
                                    <label class="form-check-label consult-text-sm" for="status5"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgBookCon"/></label>
                                </div>
                            </c:if>
                            <div class="form-check">
                                <input class="form-check-input" type="radio" name="status" value="4" id="status4" ${page.status eq '4' ? 'checked' : ''}/>
                                <label class="form-check-label consult-text-sm" for="status4"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgCompleted"/></label>
                            </div>
                        </div>
                    </div>

                    <div class="card mb-2 consult-attachments" data-start="consultation.attachments">
                        <%@ include file="/WEB-INF/jsp/encounter/oscarConsultationRequest/attachmentsNotIncludedNotice.jspf" %>
                        <div class="card-body p-2">
                            <table id="attachedDocumentTable" class="border-0 bg-transparent" role="presentation">
                                <tr>
                                    <td>
                                        <fmt:message var="manageAttachmentsTitle" key="encounter.oscarConsultationRequest.ConsultationFormRequest.titleManageAttachments"/>
                                        <button type="button" class="link-button" id="attachDocumentPanelBtn"
                                                title="${carlos:forHtmlAttribute(manageAttachmentsTitle)}"
                                                data-poload="${carlos:forHtmlAttribute(page.manageAttachmentsUrl)}"
                                                data-on-click="consultation.openAttachments">
                                            <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.btnManageAttachments"/>
                                        </button>
                                        <c:if test="${page.eReferral}">
                                            <input type="hidden" id="isOceanEReferral" value="true"/>
                                        </c:if>
                                    </td>
                                </tr>

                                <tr>
                                    <td>
                                        <table id="attachedEFormsTable">
                                            <tr>
                                                <td><h3><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.sectionEForms"/></h3></td>
                                            </tr>
                                            <c:forEach items="${page.attachedEForms}" var="attachedEForm">
                                                <tr id="${carlos:forHtmlAttribute(attachedEForm.rowId)}">
                                                    <td>
                                                        <carlos:encode value="${attachedEForm.label}" context="html"/>
                                                        <input name="${carlos:forHtmlAttribute(attachedEForm.fieldName)}"
                                                               value="${carlos:forHtmlAttribute(attachedEForm.fieldValue)}"
                                                               id="${carlos:forHtmlAttribute(attachedEForm.delegateId)}"
                                                               class="delegateAttachment" type="hidden">
                                                    </td>
                                                </tr>
                                            </c:forEach>
                                            <c:set var="unavailableField" value="eFormNo"/>
                                            <c:set var="unavailableRecords" value="${page.unavailableEForms}"/>
                                            <%@ include file="/WEB-INF/jsp/encounter/oscarConsultationRequest/unavailableAttachmentRows.jspf" %>
                                        </table>
                                    </td>
                                </tr>

                                <tr>
                                    <td>
                                        <table id="attachedDocumentsTable">
                                            <tr>
                                                <td><h3><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.sectionDocuments"/></h3></td>
                                            </tr>
                                            <c:forEach items="${page.attachedDocuments}" var="attachedDocument">
                                                <tr id="${carlos:forHtmlAttribute(attachedDocument.rowId)}">
                                                    <td>
                                                        <carlos:encode value="${attachedDocument.label}" context="html"/>
                                                        <input name="${carlos:forHtmlAttribute(attachedDocument.fieldName)}"
                                                               value="${carlos:forHtmlAttribute(attachedDocument.fieldValue)}"
                                                               id="${carlos:forHtmlAttribute(attachedDocument.delegateId)}"
                                                               class="delegateAttachment" type="hidden">
                                                    </td>
                                                </tr>
                                            </c:forEach>
                                            <c:set var="unavailableField" value="docNo"/>
                                            <c:set var="unavailableRecords" value="${page.unavailableDocuments}"/>
                                            <%@ include file="/WEB-INF/jsp/encounter/oscarConsultationRequest/unavailableAttachmentRows.jspf" %>
                                        </table>
                                    </td>
                                </tr>

                                <tr>
                                    <td>
                                        <table id="attachedLabsTable">
                                            <tr>
                                                <td><h3><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.sectionLabs"/></h3></td>
                                            </tr>
                                            <c:forEach items="${page.attachedLabs}" var="attachedLab">
                                                <tr id="${carlos:forHtmlAttribute(attachedLab.rowId)}">
                                                    <td>
                                                        <carlos:encode value="${attachedLab.label}" context="html"/>
                                                        <input name="${carlos:forHtmlAttribute(attachedLab.fieldName)}"
                                                               value="${carlos:forHtmlAttribute(attachedLab.fieldValue)}"
                                                               id="${carlos:forHtmlAttribute(attachedLab.delegateId)}"
                                                               class="delegateAttachment" type="hidden">
                                                        <c:if test="${attachedLab.unavailable}">
                                                            <button type="button" class="removeUnavailableLab"
                                                                    data-on-click="consultation.removeRow"><fmt:message key="admin.eformReportTool.remove"/></button>
                                                        </c:if>
                                                    </td>
                                                </tr>
                                            </c:forEach>
                                        </table>
                                    </td>
                                </tr>

                                <tr>
                                    <td>
                                        <c:if test="${not empty page.unavailableHrmSelection}">
                                            <button type="button" id="removeUnavailableHrm"
                                                    data-selection="${carlos:forHtmlAttribute(page.unavailableHrmSelection)}"
                                                    data-on-click="consultation.removeUnavailableHrm"><fmt:message key="consult.removeUnavailable"/></button>
                                            <output id="removeUnavailableHrmStatus" aria-live="polite"></output>
                                        </c:if>
                                        <table id="attachedHRMDocumentsTable">
                                            <tr>
                                                <td><h3><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.sectionHRM"/></h3></td>
                                            </tr>
                                            <c:forEach items="${page.unavailableHrms}" var="unavailableHrm">
                                                <tr class="unavailable-consult-hrm">
                                                    <td>
                                                        <fmt:message key="consultation.hrm.unavailable"/>
                                                        <button type="button" class="remove-unavailable-hrm btn btn-sm btn-outline-secondary"
                                                                data-request="${carlos:forHtmlAttribute(page.requestId)}"
                                                                data-association="${carlos:forHtmlAttribute(unavailableHrm.associationId)}"
                                                                data-on-click="consultation.detachUnavailableHrm">
                                                            <fmt:message key="consultation.hrm.remove"/>
                                                        </button>
                                                        <span class="hrm-detach-result" role="status"></span>
                                                    </td>
                                                </tr>
                                            </c:forEach>
                                            <c:forEach items="${page.attachedHrms}" var="attachedHrm">
                                                <tr id="${carlos:forHtmlAttribute(attachedHrm.rowId)}">
                                                    <td>
                                                        <carlos:encode value="${attachedHrm.label}" context="html"/>
                                                        <input name="${carlos:forHtmlAttribute(attachedHrm.fieldName)}"
                                                               value="${carlos:forHtmlAttribute(attachedHrm.fieldValue)}"
                                                               id="${carlos:forHtmlAttribute(attachedHrm.delegateId)}"
                                                               class="delegateAttachment" type="hidden">
                                                    </td>
                                                </tr>
                                            </c:forEach>
                                        </table>
                                    </td>
                                </tr>

                                <tr>
                                    <td>
                                        <table id="attachedFormsTable">
                                            <tr>
                                                <td><h3><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.sectionForms"/></h3></td>
                                            </tr>
                                            <c:forEach items="${page.attachedForms}" var="attachedForm">
                                                <tr id="${carlos:forHtmlAttribute(attachedForm.rowId)}"
                                                    data-formName="${carlos:forHtmlAttribute(attachedForm.dataFormName)}"
                                                    data-formDate="${carlos:forHtmlAttribute(attachedForm.dataFormDate)}">
                                                    <td>
                                                        <carlos:encode value="${attachedForm.label}" context="html"/>
                                                        <input name="${carlos:forHtmlAttribute(attachedForm.fieldName)}"
                                                               value="${carlos:forHtmlAttribute(attachedForm.fieldValue)}"
                                                               id="${carlos:forHtmlAttribute(attachedForm.delegateId)}"
                                                               class="delegateAttachment" type="hidden">
                                                    </td>
                                                </tr>
                                            </c:forEach>
                                        </table>
                                    </td>
                                </tr>
                            </table>
                        </div>
                    </div>
                </div><%-- end sidebar --%>

                <%-- Right Main Column --%>
                <div class="col-md-9 col-lg-10" data-start="consultation.specialists">
                    <c:if test="${page.existingRequest and page.oceanEnabled and not empty page.eReferralId}">
                        <input id="ereferral_ref" type="hidden" value="${carlos:forHtmlAttribute(page.eReferralId)}"/>
                        <span id="editOnOcean" class="oceanRefer"></span>
                    </c:if>

                    <c:if test="${page.showActionButtons}">
                        <div class="consult-control-panel consult-control-panel-sticky mb-2">
                            <c:choose>
                                <c:when test="${page.existingRequest}">
                                    <input name="update" type="button" class="btn btn-primary btn-sm"
                                           value="<fmt:message key='encounter.oscarConsultationRequest.ConsultationFormRequest.btnUpdate'/>"
                                           data-on-click="consultation.submit"
                                           data-action="${pageContext.request.contextPath}/encounter/RequestConsultationUpdate"/>
                                    <input name="updateAndPrint" type="button" class="btn btn-primary btn-sm"
                                           value="<fmt:message key='encounter.oscarConsultationRequest.ConsultationFormRequest.btnUpdateAndPrint'/>"
                                           data-on-click="consultation.submit"
                                           data-action="${pageContext.request.contextPath}/encounter/RequestConsultationUpdateAndPrintPreview"/>
                                    <input name="printPreview" type="button" class="btn btn-primary btn-sm"
                                           value="<fmt:message key='global.btnPrint'/>"
                                           data-on-click="consultation.submit"
                                           data-action="${pageContext.request.contextPath}/encounter/RequestConsultationPrintPreview"
                                           data-unsaved="true"/>
                                    <c:if test="${page.canFaxConsult}">
                                        <input id="fax_button" name="updateAndFax" type="button" class="btn btn-primary btn-sm"
                                               value="<fmt:message key='encounter.oscarConsultationRequest.ConsultationFormRequest.btnUpdateAndFax'/>"
                                               data-on-click="consultation.submit"
                                               data-action="${pageContext.request.contextPath}/encounter/RequestConsultationUpdateAndFax"/>
                                    </c:if>
                                </c:when>
                                <c:otherwise>
                                    <input name="submitSaveOnly" type="button" class="btn btn-primary btn-sm"
                                           value="<fmt:message key='encounter.oscarConsultationRequest.ConsultationFormRequest.btnSubmit'/>"
                                           data-on-click="consultation.submit"
                                           data-action="${pageContext.request.contextPath}/encounter/RequestConsultationCreate"/>
                                    <input name="submitAndPrint" type="button" class="btn btn-primary btn-sm"
                                           value="<fmt:message key='encounter.oscarConsultationRequest.ConsultationFormRequest.btnSubmitAndPrint'/>"
                                           data-on-click="consultation.submit"
                                           data-action="${pageContext.request.contextPath}/encounter/RequestConsultationCreateAndPrintPreview"/>
                                    <c:if test="${page.canFaxConsult}">
                                        <input id="fax_button" name="submitAndFax" type="button" class="btn btn-primary btn-sm"
                                               value="<fmt:message key='encounter.oscarConsultationRequest.ConsultationFormRequest.btnSubmitAndFax'/>"
                                               data-on-click="consultation.submit"
                                               data-action="${pageContext.request.contextPath}/encounter/RequestConsultationCreateAndFax"
                                               data-require-fax="true"/>
                                    </c:if>
                                </c:otherwise>
                            </c:choose>
                        </div>
                    </c:if>

                    <%-- Patient Demographics Card --%>
                    <div class="card mb-2">
                        <div class="card-header p-2 fw-semibold consult-text-sm">
                            <i class="fa-solid fa-user me-1"></i>
                            <a href="${carlos:forHtmlAttribute(page.demographicEditUrl)}"
                               data-on-click="consultation.openDemographic"><carlos:encode value="${page.patientName}" context="html"/></a>
                        </div>
                        <div class="card-body p-2">
                            <div class="row g-2 consult-text-sm">
                                <div class="col-md-4">
                                    <small class="text-muted"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgAddress"/></small><br>
                                    <div>${carlos:forHtmlContentWithBreaks(page.patientAddress)}</div>
                                </div>
                                <div class="col-md-4">
                                    <small class="text-muted"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgPhone"/></small>: <carlos:encode value="${page.patientPhone}" context="html"/><br>
                                    <small class="text-muted"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgWPhone"/></small>: <carlos:encode value="${page.patientWPhone}" context="html"/><br>
                                    <small class="text-muted"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgCellPhone"/></small>: <carlos:encode value="${page.patientCellPhone}" context="html"/><br>
                                    <small class="text-muted"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgEmail"/></small>: <carlos:encode value="${page.patientEmail}" context="html"/>
                                </div>
                                <div class="col-md-4">
                                    <small class="text-muted"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgBirthDate"/></small>: <carlos:encode value="${page.patientDOB}" context="html"/><br>
                                    <small class="text-muted"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgSex"/></small>: <carlos:encode value="${page.patientSex}" context="html"/><br>
                                    <small class="text-muted"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgHealthCard"/></small>: <carlos:encode value="${page.formattedHealthCard}" context="html"/>
                                </div>
                            </div>
                        </div>
                    </div>

                    <div class="consultDemographicData">
                        <div class="row g-3">
                            <div class="col-md-7">
                                <table role="presentation">
                                    <c:if test="${page.showProviderSelect}">
                                        <tr>
                                            <td class="consult-form-label consult-w-30"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgAssociated2"/></td>
                                            <td class="consult-form-value consult-w-70">
                                                <select name="providerNo" id="providerNoSelect" class="form-select form-select-sm"
                                                        data-on-change="consultation.changeProvider">
                                                    <c:forEach items="${page.providerOptions}" var="prov">
                                                        <option value="${carlos:forHtmlAttribute(prov.providerNo)}" ${prov.selected ? 'selected' : ''}>
                                                            <carlos:encode value="${prov.displayName}" context="html"/>
                                                        </option>
                                                    </c:forEach>
                                                </select>
                                            </td>
                                        </tr>
                                    </c:if>
                                    <tr>
                                        <td class="consult-form-label">
                                            <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formRefDate"/>
                                        </td>
                                        <td class="consult-form-value">
                                            <c:choose>
                                                <c:when test="${page.lockReferralDate}">
                                                    <input type="date" class="form-control form-control-sm" id="referalDate" name="referalDate" readonly
                                                           value="${carlos:forHtmlAttribute(page.referralDate)}"/>
                                                </c:when>
                                                <c:otherwise>
                                                    <input type="date" class="form-control form-control-sm" id="referalDate" name="referalDate"
                                                           value="${carlos:forHtmlAttribute(page.referralDate)}"/>
                                                </c:otherwise>
                                            </c:choose>
                                        </td>
                                    </tr>

                                    <c:if test="${not page.healthCareTeamEnabled}">
                                        <tr>
                                            <td class="consult-form-label"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formService"/></td>
                                            <td class="consult-form-value">
                                                <c:choose>
                                                    <c:when test="${page.hasEReferralService}">
                                                        <carlos:encode value="${page.eReferralService}" context="html"/>
                                                    </c:when>
                                                    <c:otherwise>
                                                        <input type="hidden" id="service" name="service" value=""/>
                                                        <input type="hidden" name="serviceRendered" value="1"/>
                                                        <input type="text" id="serviceInput" class="form-control form-control-sm"
                                                               autocomplete="off"
                                                               placeholder="<fmt:message key='consultationList.header.service'/>"/>
                                                    </c:otherwise>
                                                </c:choose>
                                            </td>
                                        </tr>
                                    </c:if>

                                    <tr>
                                        <td class="consult-form-label"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formCons"/></td>
                                        <td class="consult-form-value">
                                            <c:choose>
                                                <c:when test="${page.eReferral}">
                                                    <carlos:encode value="${page.specialistName}" context="html"/>
                                                </c:when>
                                                <c:when test="${page.healthCareTeamEnabled}">
                                                    <label for="specialist" class="visually-hidden"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formCons"/></label>
                                                    <select name="specialist" id="specialist" class="form-select form-select-sm"
                                                            aria-describedby="hctConsultantHints"
                                                            data-on-change="consultation.selectHctSpecialist">
                                                        <c:if test="${empty page.healthCareTeamOptions}">
                                                            <option value="" disabled selected><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.hctEmpty"/></option>
                                                        </c:if>
                                                        <c:forEach items="${page.healthCareTeamOptions}" var="contact">
                                                            <option value="${carlos:forHtmlAttribute(contact.contactId)}" ${contact.selected ? 'selected' : ''}
                                                                    data-referral-number="${contact.missingReferralNumber ? 'missing' : 'present'}">
                                                                <carlos:encode value="${contact.displayName}"/> ( <carlos:encode value="${contact.role}"/> )<c:if test="${contact.missingReferralNumber}"> &#8211; <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.hctNoNumberMarker"/></c:if>
                                                            </option>
                                                        </c:forEach>
                                                    </select>
                                                    <div id="hctConsultantHints" class="form-text">
                                                        <c:if test="${page.hctHasWithoutReferralNumber}">
                                                            <div id="hctNoNumberHint"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.hctNoNumberHint"/></div>
                                                        </c:if>
                                                        <c:if test="${page.hctWithoutConsentCount gt 0}">
                                                            <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.hctNoConsentHint" var="hctNoConsentText">
                                                                <fmt:param value="${page.hctWithoutConsentCount}"/>
                                                            </fmt:message>
                                                            <div id="hctNoConsentHint"><carlos:encode value="${hctNoConsentText}"/></div>
                                                        </c:if>
                                                    </div>
                                                </c:when>
                                                <c:otherwise>
                                                    <span id="consult-disclaimer"
                                                          class="consult-disclaimer-indicator"
                                                          title="When consult was saved this was the saved consultant but is no longer on this specialist list.">*</span>
                                                    <input type="hidden" id="specialist" name="specialist" value=""/>
                                                    <label for="specialistInput" class="visually-hidden"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formCons"/></label>
                                                    <input type="text" id="specialistInput" class="form-control form-control-sm"
                                                           autocomplete="off"
                                                           placeholder="<fmt:message key='consultationList.header.consultant'/>"/>
                                                </c:otherwise>
                                            </c:choose>
                                        </td>
                                    </tr>

                                    <c:if test="${page.healthCareTeamEnabled}">
                                        <tr>
                                            <td class="consult-form-label">
                                                <input type="hidden" id="hctService" name="service" value="0"/>
                                            </td>
                                            <td class="consult-form-label small">
                                                <a href="${carlos:forHtmlAttribute(page.contactEditUrl)}"
                                                   data-on-click="consultation.openContact">
                                                    edit Health Care Team
                                                </a>
                                            </td>
                                        </tr>
                                    </c:if>

                                    <tr>
                                        <td class="consult-form-label">
                                            <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formInstructions"/><br><br>
                                            <button type="button" id="eFormButton" class="consult-hidden"
                                                    data-on-click="consultation.openEForm"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.eFormReferralInstructions"/></button>
                                        </td>
                                        <td class="consult-form-value">
                                            <textarea id="annotation" class="form-control form-control-sm" rows="4" readonly></textarea>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="consult-form-label"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formUrgency"/></td>
                                        <td class="consult-form-value">
                                            <select name="urgency" id="urgency" class="form-select form-select-sm">
                                                <option value="2" ${page.urgency eq '2' ? 'selected' : ''}>
                                                    <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgNUrgent"/>
                                                </option>
                                                <option value="1" ${page.urgency eq '1' ? 'selected' : ''}>
                                                    <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgUrgent"/>
                                                </option>
                                                <option value="3" ${page.urgency eq '3' ? 'selected' : ''}>
                                                    <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgReturn"/>
                                                </option>
                                            </select>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="consult-form-label"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formPhone"/></td>
                                        <td class="consult-form-value">
                                            <input readonly type="text" name="phone" class="form-control form-control-sm"
                                                   value="${carlos:forHtmlAttribute(page.specialistPhone)}"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="consult-form-label">
                                            <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formFax"/>
                                            <c:if test="${not empty page.specialistFaxStatus}">
                                                <span class="consult-fax-status">Status: <carlos:encode value="${page.specialistFaxStatus}"/><c:if test="${not empty page.specialistFaxSent}"> <carlos:encode value="${page.specialistFaxSent}"/></c:if></span>
                                            </c:if>
                                        </td>
                                        <td class="consult-form-value">
                                            <input readonly type="text" name="fax" class="form-control form-control-sm"/>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="consult-form-label"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formAddr"/></td>
                                        <td class="consult-form-value">
                                            <textarea readonly name="address" class="form-control form-control-sm" rows="5"><carlos:encode value="${page.specialistAddress}" context="html"/></textarea>
                                        </td>
                                    </tr>

                                    <c:if test="${page.appointmentInstructionsEnabled}">
                                        <tr>
                                            <td class="consult-form-label"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.appointmentInstr"/></td>
                                            <td class="consult-form-value">
                                                <select name="appointmentInstructions" class="form-select form-select-sm" id="appointmentInstructions">
                                                    <option value=""></option>
                                                    <c:forEach items="${page.appointmentInstructionOptions}" var="inst">
                                                        <option value="${carlos:forHtmlAttribute(inst.itemValue)}" ${inst.selected ? 'selected' : ''}>
                                                            <carlos:encode value="${inst.itemLabel}"/>
                                                        </option>
                                                    </c:forEach>
                                                </select>
                                            </td>
                                        </tr>
                                    </c:if>

                                    <c:if test="${page.patientWillBookEnabled}">
                                        <tr>
                                            <td class="consult-form-label"><label for="patientWillBook"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formPatientBook"/></label></td>
                                            <td class="consult-form-value">
                                                <input type="checkbox" id="patientWillBook" name="patientWillBook" value="1"
                                                       data-on-click="consultation.togglePatientWillBook" ${page.patientWillBookChecked ? 'checked' : ''}/>
                                                <input type="hidden" name="patientWillBookRendered" value="1"/>
                                            </td>
                                        </tr>
                                    </c:if>

                                    <tr>
                                        <td class="consult-form-label"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.btnAppointmentDate"/></td>
                                        <td class="consult-form-value">
                                            <div class="input-group input-group-sm consult-max-w-220">
                                                <input type="date" class="form-control form-control-sm" id="appointmentDate" name="appointmentDate"
                                                       value="${carlos:forHtmlAttribute(page.appointmentDate)}"/>
                                            </div>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="consult-form-label"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formAppointmentTime"/></td>
                                        <td class="consult-form-value">
                                            <input type="hidden" id="appointmentHour" name="appointmentHour" value="${carlos:forHtmlAttribute(page.appointmentHour)}"/>
                                            <input type="hidden" id="appointmentMinute" name="appointmentMinute" value="${carlos:forHtmlAttribute(page.appointmentMinute)}"/>
                                            <input type="hidden" id="appointmentPm" name="appointmentPm" value="${carlos:forHtmlAttribute(page.appointmentPm)}"/>
                                            <div class="input-group input-group-sm consult-max-w-180">
                                                <input type="time" class="form-control form-control-sm" id="appointmentTimeDisplay"
                                                       data-on-input="consultation.syncTime"/>
                                                <button type="button" class="btn btn-outline-secondary" id="clearTimeBtn"
                                                        title="<fmt:message key='encounter.oscarConsultationRequest.ConsultationFormRequest.btnClearTime'/>"
                                                        data-on-click="consultation.clearTime">&times;</button>
                                            </div>
                                        </td>
                                    </tr>

                                    <c:if test="${page.multisitesEnabled}">
                                        <tr>
                                            <td class="consult-form-label"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.siteName"/></td>
                                            <td>
                                                <select name="siteName" id="siteName" class="form-select form-select-sm"
                                                        data-on-change="consultation.changeSite">
                                                    <c:forEach items="${page.siteOptions}" var="site">
                                                        <c:choose>
                                                            <c:when test="${not empty site.bgColor}">
                                                                <option value="${carlos:forHtmlAttribute(site.siteName)}"
                                                                        style="background-color:${carlos:forCssString(site.bgColor)}"
                                                                        ${site.selected ? 'selected' : ''}><carlos:encode value="${site.siteName}" context="html"/></option>
                                                            </c:when>
                                                            <c:otherwise>
                                                                <option value="${carlos:forHtmlAttribute(site.siteName)}"
                                                                        ${site.selected ? 'selected' : ''}><carlos:encode value="${site.siteName}" context="html"/></option>
                                                            </c:otherwise>
                                                        </c:choose>
                                                    </c:forEach>
                                                </select>
                                            </td>
                                        </tr>
                                    </c:if>
                                </table>
                            </div><%-- end col-md-7 --%>

                            <div class="col-md-5">
                                <table class="table table-sm table-bordered mb-0 consult-text-sm" role="presentation">
                                    <tr id="conReqSendTo">
                                        <td class="consult-form-label"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgSendTo"/></td>
                                        <td class="consult-form-value">
                                            <select name="sendTo" id="sendTo" class="form-select form-select-sm">
                                                <option value="-1" ${page.sendTo eq '-1' ? 'selected' : ''}>---- <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.msgTeams"/> ----</option>
                                                <c:forEach items="${page.teamOptions}" var="team">
                                                    <option value="${carlos:forHtmlAttribute(team.teamName)}" ${team.selected ? 'selected' : ''}><carlos:encode value="${team.teamName}" context="html"/></option>
                                                </c:forEach>
                                            </select>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td colspan="2" class="consult-form-label"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formAppointmentNotes"/></td>
                                    </tr>
                                    <tr>
                                        <td colspan="2" class="consult-form-value">
                                            <textarea class="form-control form-control-sm" name="appointmentNotes"><carlos:encode value="${page.appointmentNotes}" context="html"/></textarea>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td class="consult-form-label"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formLastFollowup"/></td>
                                        <td class="consult-form-value">
                                            <input type="date" class="form-control form-control-sm" id="followUpDate" name="followUpDate"
                                                   value="${carlos:forHtmlAttribute(page.followUpDate)}"/>
                                        </td>
                                    </tr>
                                    <c:if test="${not empty page.fdid}">
                                        <tr>
                                            <td class="consult-form-label"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.labelEForm"/></td>
                                            <td class="consult-form-value">
                                                <a href="${pageContext.request.contextPath}/eform/efmshowform_data?fdid=${carlos:forUriComponent(page.fdid)}"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.linkClick"/> <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.linkToView"/></a>
                                            </td>
                                        </tr>
                                    </c:if>
                                </table>
                            </div><%-- end col-md-5 --%>
                        </div><%-- end row --%>
                    </div><%-- end consultDemographicData --%>

                    <%-- Letterhead (collapsible, default collapsed) --%>
                    <div class="consult-section-heading">
                        <a class="consult-collapse-heading text-decoration-none text-dark w-100" data-bs-toggle="collapse" href="#collapseLetterhead" role="button" aria-expanded="false" aria-controls="collapseLetterhead">
                            Letterhead
                            <i class="fa-solid fa-chevron-down collapse-icon"></i>
                        </a>
                    </div>
                    <div class="collapse" id="collapseLetterhead">
                        <table class="w-100" role="presentation">
                            <tr>
                                <td class="consult-form-label">
                                    <label for="letterheadName"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.letterheadName"/></label>
                                </td>
                                <td class="consult-form-value">
                                    <select name="letterheadName" id="letterheadName" class="form-select form-select-sm"
                                            data-on-change="consultation.changeLetterhead">
                                        <c:forEach items="${page.letterheadOptions}" var="lh">
                                            <option value="${carlos:forHtmlAttribute(lh.optionValue)}" ${lh.selected ? 'selected' : ''}>
                                                <carlos:encode value="${lh.displayLabel}" context="html"/>
                                            </option>
                                        </c:forEach>
                                    </select>
                                    <c:if test="${page.canFaxConsult}">
                                        <div>
                                            <input type="hidden" name="letterheadTitleShown" value="true">
                                            <input type="checkbox" id="ext_letterheadTitle" name="ext_letterheadTitle" value="Dr"
                                                   ${page.letterheadTitleChecked ? 'checked' : ''}>
                                            <label for="ext_letterheadTitle">Include Dr. with name</label>
                                        </div>
                                    </c:if>
                                </td>
                            </tr>
                            <tr>
                                <td class="consult-form-label"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.letterheadAddress"/></td>
                                <td class="consult-form-value">
                                    <input type="hidden" name="letterheadAddress" id="letterheadAddress" value="${carlos:forHtmlAttribute(page.letterheadAddress)}"/>
                                    <span id="letterheadAddressSpan"><carlos:encode value="${page.letterheadAddress}" context="html"/></span>
                                </td>
                            </tr>
                            <tr>
                                <td class="consult-form-label"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.letterheadPhone"/></td>
                                <td class="consult-form-value">
                                    <input type="hidden" name="letterheadPhone" id="letterheadPhone" value="${carlos:forHtmlAttribute(page.letterheadPhone)}"/>
                                    <span id="letterheadPhoneSpan"><carlos:encode value="${page.letterheadPhone}" context="html"/></span>
                                </td>
                            </tr>
                            <tr>
                                <td class="consult-form-label">
                                    <label for="letterheadFax"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.letterheadFax"/></label>
                                </td>
                                <td class="consult-form-value consult-w-70">
                                    <input type="hidden" name="letterheadFax" id="letterheadFax" value="${carlos:forHtmlAttribute(page.letterheadFax)}"/>
                                    <span id="letterheadFaxSpan"><carlos:encode value="${page.letterheadFax}" context="html"/></span>
                                </td>
                            </tr>
                        </table>

                        <c:if test="${page.canFaxConsult}">
                            <div class="consult-section-heading">Fax Account</div>
                            <table class="w-100" role="presentation">
                                <tr>
                                    <td class="consult-form-label consult-w-30"><label for="faxAccount">Select Account</label></td>
                                    <td class="consult-form-value consult-w-70">
                                        <select name="faxAccount" id="faxAccount" class="form-select form-select-sm">
                                            <c:forEach items="${page.faxAccountOptions}" var="faxConfig">
                                                <option value="${carlos:forHtmlAttribute(faxConfig.faxNumber)}" ${faxConfig.selected ? 'selected' : ''}><carlos:encode value="${faxConfig.accountName}" context="html"/></option>
                                            </c:forEach>
                                        </select>
                                    </td>
                                </tr>
                            </table>
                            <div class="consult-section-heading">Additional Fax Recipients</div>
                            <table id="addFaxRecipient" class="w-100 consult-border-collapse" role="presentation">
                                <tr>
                                    <td class="consult-form-label">
                                        Name <input type="text" id="searchHealthCareTeamInput" value="" placeholder="last, first"/>
                                    </td>
                                    <td class="consult-form-label">
                                        <fmt:message key="coverPage.ph.faxNumber" var="phFaxNumber"/>
                                        <label for="copytoSpecialistFax">Fax</label>
                                        <input data-carlos-phone="fax" type="text" id="copytoSpecialistFax"
                                               placeholder="${carlos:forHtmlAttribute(phFaxNumber)}" value=""/>
                                        <small class="form-text"><fmt:message key="phone.faxExtensionNotDialled"/></small>
                                    </td>
                                    <td class="consult-form-label">
                                        <button type="button" data-on-click="consultation.addFaxRecipient">Add Recipient</button>
                                    </td>
                                </tr>
                                <c:forEach items="${page.copyToFaxLogs}" var="faxLog">
                                    <tr>
                                        <td class="consult-form-label"><carlos:encode value="${faxLog.name}" context="html"/></td>
                                        <td class="consult-form-label"><carlos:encode value="${faxLog.fax}" context="html"/></td>
                                        <td class="consult-form-label">
                                            <carlos:encode value="${faxLog.status}" context="html"/>
                                            <carlos:encode value="${faxLog.sent}" context="html"/>
                                        </td>
                                    </tr>
                                </c:forEach>
                            </table>
                        </c:if>
                    </div><%-- end collapseLetterhead --%>

                    <%-- Clinical Sections --%>
                    <div class="consult-section-heading">
                        <a class="consult-collapse-heading text-decoration-none text-dark w-100" data-bs-toggle="collapse" href="#collapseReason" role="button" aria-expanded="true" aria-controls="collapseReason">
                            <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formReason"/>
                            <i class="fa-solid fa-chevron-down collapse-icon"></i>
                        </a>
                    </div>
                    <div class="collapse show" id="collapseReason">
                        <textarea rows="6" name="reasonForConsultation" class="form-control"><carlos:encode value="${page.reasonForConsultation}" context="html"/></textarea>
                    </div>

                    <div class="consult-section-heading">
                        <div class="d-flex align-items-center justify-content-between w-100">
                            <a class="consult-collapse-heading text-decoration-none text-dark" data-bs-toggle="collapse" href="#collapseClinical" role="button" aria-expanded="true" aria-controls="collapseClinical">
                                <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formClinInf"/>
                                <i class="fa-solid fa-chevron-down collapse-icon"></i>
                            </a>
                            <c:if test="${page.showEditControls}">
                                <div class="dropdown consult-import-dropdown">
                                    <button class="btn btn-outline-secondary btn-sm dropdown-toggle consult-btn-xs" type="button" data-bs-toggle="dropdown" aria-expanded="false">
                                        <i class="fa-solid fa-file-import me-1"></i>Import
                                    </button>
                                    <ul class="dropdown-menu dropdown-menu-end consult-import-menu" data-target="clinicalInformation"></ul>
                                </div>
                            </c:if>
                        </div>
                    </div>
                    <div class="collapse show" id="collapseClinical">
                        <textarea rows="6" id="clinicalInformation" class="form-control" name="clinicalInformation"><carlos:encode value="${page.clinicalInformation}" context="html"/></textarea>
                    </div>

                    <div class="consult-section-heading">
                        <div class="d-flex align-items-center justify-content-between w-100">
                            <a class="consult-collapse-heading text-decoration-none text-dark" data-bs-toggle="collapse" href="#collapseConcurrent" role="button" aria-expanded="true" aria-controls="collapseConcurrent">
                                <c:choose>
                                    <c:when test="${not empty page.concurrentProblemsTitle}">
                                        <carlos:encode value="${page.concurrentProblemsTitle}" context="html"/>
                                    </c:when>
                                    <c:otherwise>
                                        <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formSignificantProblems"/>
                                    </c:otherwise>
                                </c:choose>
                                <i class="fa-solid fa-chevron-down collapse-icon"></i>
                            </a>
                            <c:if test="${page.showEditControls}">
                                <div class="dropdown consult-import-dropdown">
                                    <button class="btn btn-outline-secondary btn-sm dropdown-toggle consult-btn-xs" type="button" data-bs-toggle="dropdown" aria-expanded="false">
                                        <i class="fa-solid fa-file-import me-1"></i>Import
                                    </button>
                                    <ul class="dropdown-menu dropdown-menu-end consult-import-menu" data-target="concurrentProblems"></ul>
                                </div>
                            </c:if>
                        </div>
                    </div>
                    <div id="trConcurrentProblems">
                        <div class="collapse show" id="collapseConcurrent">
                            <textarea rows="6" id="concurrentProblems" class="form-control" name="concurrentProblems"><carlos:encode value="${page.concurrentProblems}" context="html"/></textarea>
                        </div>
                    </div>

                    <div class="consult-section-heading">
                        <div class="d-flex align-items-center justify-content-between w-100">
                            <a class="consult-collapse-heading text-decoration-none text-dark" data-bs-toggle="collapse" href="#collapseMedications" role="button" aria-expanded="true" aria-controls="collapseMedications">
                                <c:choose>
                                    <c:when test="${not empty page.currentMedicationsTitle}">
                                        <carlos:encode value="${page.currentMedicationsTitle}" context="html"/>
                                    </c:when>
                                    <c:otherwise>
                                        <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formCurrMedications"/>
                                    </c:otherwise>
                                </c:choose>
                                <i class="fa-solid fa-chevron-down collapse-icon"></i>
                            </a>
                            <c:if test="${page.showEditControls}">
                                <div class="dropdown consult-import-dropdown">
                                    <button class="btn btn-outline-secondary btn-sm dropdown-toggle consult-btn-xs" type="button" data-bs-toggle="dropdown" aria-expanded="false">
                                        <i class="fa-solid fa-file-import me-1"></i>Import
                                    </button>
                                    <ul class="dropdown-menu dropdown-menu-end consult-import-menu-meds" data-target="currentMedications"></ul>
                                </div>
                            </c:if>
                        </div>
                    </div>
                    <div class="collapse show" id="collapseMedications">
                        <c:if test="${page.consultationCppUnavailable}">
                            <output class="alert alert-warning d-block"><fmt:message key="encounter.oscarConsultationRequest.cppPrefillUnavailable"/></output>
                        </c:if>
                        <textarea rows="6" id="currentMedications" class="form-control" name="currentMedications"><carlos:encode value="${page.currentMedications}" context="html"/></textarea>
                    </div>

                    <div class="consult-section-heading">
                        <div class="d-flex align-items-center justify-content-between w-100">
                            <a class="consult-collapse-heading text-decoration-none text-dark" data-bs-toggle="collapse" href="#collapseAllergies" role="button" aria-expanded="true" aria-controls="collapseAllergies">
                                <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formAllergies"/>
                                <i class="fa-solid fa-chevron-down collapse-icon"></i>
                            </a>
                            <c:if test="${page.showEditControls}">
                                <button type="button" class="btn btn-outline-secondary btn-sm medicationData consult-btn-xs" id="fetchAllergies_allergies"
                                        data-on-click="consultation.importClinicalData">
                                    <i class="fa-solid fa-file-import me-1"></i>Import Allergies
                                </button>
                            </c:if>
                        </div>
                    </div>
                    <div class="collapse show" id="collapseAllergies">
                        <textarea rows="6" id="allergies" name="allergies" class="form-control"><carlos:encode value="${page.allergies}" context="html"/></textarea>
                    </div>

                    <%-- Signature Section --%>
                    <c:if test="${page.signatureEnabled}">
                        <div class="consult-section-heading"><fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.formSignature"/></div>
                        <div>
                            <c:choose>
                                <c:when test="${page.showSignaturePad}">
                                    <input type="hidden" name="newSignature" id="newSignature" value="${page.newSignature ? 'true' : 'false'}"/>
                                    <input type="hidden" name="signatureProviderNo" id="signatureProviderNo" value="${carlos:forHtmlAttribute(page.signatureProviderNo)}"/>
                                    <input type="hidden" name="signatureImg" id="signatureImg" value="${carlos:forHtmlAttribute(page.signatureImg)}"/>
                                    <input type="hidden" name="newSignatureImg" id="newSignatureImg" value="${carlos:forHtmlAttribute(page.signatureRequestId)}"/>
                                    <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.altProviderSig" var="providerSigAlt"/>
                                    <c:choose>
                                        <c:when test="${page.hasStampSignature}">
                                            <div id="signatureShow" class="consult-block">
                                                <img id="signatureImgTag" src="${carlos:forHtmlAttribute(page.signaturePreviewImgUrl)}"
                                                     alt="${carlos:forHtmlAttribute(providerSigAlt)}" class="consult-signature-img"/>
                                            </div>
                                            <div id="signatureFrame" class="consult-hidden">
                                                <iframe class="consult-signature-frame" title="${carlos:forHtmlAttribute(providerSigAlt)}"
                                                        src="${carlos:forHtmlAttribute(page.signaturePadUrl)}"></iframe>
                                            </div>
                                        </c:when>
                                        <c:otherwise>
                                            <div id="signatureShow" class="consult-hidden">
                                                <img id="signatureImgTag" src="" alt="${carlos:forHtmlAttribute(providerSigAlt)}" class="consult-signature-img"/>
                                            </div>
                                            <iframe class="consult-signature-frame" id="signatureFrame" title="${carlos:forHtmlAttribute(providerSigAlt)}"
                                                    src="${carlos:forHtmlAttribute(page.signaturePadUrl)}"></iframe>
                                        </c:otherwise>
                                    </c:choose>
                                    <div class="mt-1">
                                        <button type="button" class="link-button" data-on-click="consultation.resignManually">
                                            <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.linkResignManually"/>
                                        </button>
                                    </div>
                                </c:when>
                                <c:when test="${page.showReadOnlySignature}">
                                    <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.altProviderSig" var="providerSigAlt"/>
                                    <div id="signatureReadOnlyShow" class="consult-block">
                                        <img id="signatureReadOnlyImgTag"
                                             src="${carlos:forHtmlAttribute(page.storedSignatureImgUrl)}"
                                             alt="${carlos:forHtmlAttribute(providerSigAlt)}"
                                             class="consult-signature-img"/>
                                    </div>
                                </c:when>
                                <c:otherwise>
                                    <div id="signatureUnsignedReadOnly" class="text-muted fst-italic">
                                        <fmt:message key="encounter.oscarConsultationRequest.ConsultationFormRequest.signatureUnsignedReadOnly"/>
                                    </div>
                                </c:otherwise>
                            </c:choose>
                        </div>
                    </c:if>
                </div><%-- end main column --%>
            </div><%-- end row --%>
        </div><%-- end container-fluid --%>
        <div id="attachDocumentDisplay" class="consult-hidden"></div>
    </form>
</div>
</body>
</html>

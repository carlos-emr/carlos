<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GNU Affero General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU Affero General Public License
    as published by the Free Software Foundation; version 3
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program; if not, see <https://www.gnu.org/licenses/>.

    SPDX-License-Identifier: AGPL-3.0-or-later

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos

    Purpose:
    Clinician OntarioMD OLIS v4.4 Patient Lab Search, Consent Override (PCOI/CMS + HL7 inline),
    Result Viewer, Chart/Inbox Import, and PDF Print interface.

    Parameters:
    Populated by ViewOlisSearchController (GET olis/search) after enforcing _lab r, Ontario region,
    and OLIS enabled status. Emits PcoiFramePolicyResolver CSP frame-src headers.

    Security:
    Zero JSP scriptlets; all dynamic outputs encoded via carlos taglib; query/import/consent
    submissions travel over POST with CSRFGuard protection.

    @since 2026-12-20
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <title><fmt:message key="olis.search.title"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctx)}/share/css/olis.css"/>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/share/javascript/olis-resume.js"></script>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/share/javascript/olis-search.js"></script>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/share/javascript/olis-code-lookup.js"></script>
</head>
<body class="bg-light">
<main id="olisSearchApp" class="container-fluid py-3 olis-shell"
      data-context-path="${carlos:forHtmlAttribute(ctx)}"
      data-query-url="${carlos:forHtmlAttribute(ctx)}/olis/query"
      data-import-url="${carlos:forHtmlAttribute(ctx)}/olis/import"
      data-pdf-url="${carlos:forHtmlAttribute(ctx)}/olis/pdf"
      data-consent-decision-url="${carlos:forHtmlAttribute(ctx)}/olis/consentDecision"
      data-consent-context-url="${carlos:forHtmlAttribute(ctx)}/olis/consentContext"
      data-viewlet-attempt-url="${carlos:forHtmlAttribute(ctx)}/olis/viewletAttempt"
      data-viewlet-outcome-url="${carlos:forHtmlAttribute(ctx)}/olis/viewletOutcome"
      data-can-import="${olisCanImport ? 'true' : 'false'}"
      data-codes-url="${carlos:forHtmlAttribute(ctx)}/olis/codes"
      data-codes-shortened="<fmt:message key="olis.search.codes.shortened"/>"
      data-codes-none="<fmt:message key="olis.search.codes.none"/>"
      data-codes-failed="<fmt:message key="olis.search.codes.failed"/>"
      data-already-stored="<fmt:message key="olis.search.import.alreadyStored"/>"
      data-import-unknown="<fmt:message key="olis.search.import.unknown"/>"
      data-left-out="<fmt:message key="olis.search.import.leftOut"/>"
      data-merged-into="<fmt:message key="olis.search.import.mergedInto"/>"
      data-no-answer="<fmt:message key="olis.search.noAnswer"/>"
      data-consent-cancelled="<fmt:message key="olis.search.consent.result.cancelled"/>"
      data-consent-failed="<fmt:message key="olis.search.consent.result.failed"/>"
      data-consent-partly="<fmt:message key="olis.search.consent.result.partly"/>"
      data-consent-none="<fmt:message key="olis.search.consent.result.none"/>"
      data-consent-not-recorded="<fmt:message key="olis.search.consent.result.notRecorded"/>"
      data-demographic-no="${carlos:forHtmlAttribute(olisDemographicNo)}">

    <header class="d-flex flex-wrap justify-content-between align-items-center mb-3 gap-2">
        <h1 class="h4 mb-0">
            <i class="fa-solid fa-flask-vial me-2" aria-hidden="true"></i>
            <fmt:message key="olis.search.heading"/>
        </h1>
        <c:if test="${not empty olisPatient}">
            <div class="olis-patient-pill small px-3 py-1 rounded border bg-white">
                <strong><fmt:message key="olis.search.patientBanner"/>:</strong>
                <carlos:encode value="${olisPatient.lastName}"/>, <carlos:encode value="${olisPatient.firstName}"/>
                <c:if test="${not empty olisPatient.hin}">
                    &middot; <span class="font-monospace"><carlos:encode value="${olisPatient.hin}"/></span>
                </c:if>
            </div>
        </c:if>
    </header>

    <div id="olisStatusBanner" class="alert d-none" role="status" aria-live="polite"></div>

    <div id="olisReauthBanner" class="alert alert-warning d-none" role="alert">
        <i class="fa-solid fa-key me-2" aria-hidden="true"></i>
        <span><fmt:message key="olis.search.reauth.notice"/></span>
        <button id="olisConnectOneIdBtn" type="button" class="btn btn-sm btn-warning ms-3">
            <fmt:message key="olis.search.reauth.btn"/>
        </button>
    </div>

    <section class="card mb-3" aria-labelledby="olisQueryFormHeading">
        <div class="card-header">
            <h2 id="olisQueryFormHeading" class="h6 mb-0"><fmt:message key="olis.search.title"/></h2>
        </div>
        <div class="card-body">
            <c:set var="olisNoTransport" value="${not olisFhirEnabled and not olisHl7SoapEnabled}"/>
            <c:if test="${olisNoTransport}">
                <div id="olisNoTransport" class="alert alert-warning" role="alert"><fmt:message key="olis.search.transport.none"/></div>
            </c:if>
            <form id="olisQueryForm" method="post" action="${carlos:forHtmlAttribute(ctx)}/olis/query"
                  class="row g-3" autocomplete="off" novalidate>
                <div class="col-md-2">
                    <label for="olisDemographicNo" class="form-label small mb-1"><fmt:message key="olis.search.label.demographicNo"/></label>
                    <input id="olisDemographicNo" name="demographicNo" type="text" class="form-control form-control-sm"
                           value="${carlos:forHtmlAttribute(olisDemographicNo)}"/>
                </div>
                <div class="col-md-3">
                    <label for="olisHin" class="form-label small mb-1"><fmt:message key="olis.search.label.hin"/></label>
                    <input id="olisHin" name="hin" type="text" class="form-control form-control-sm font-monospace"
                           value="${carlos:forHtmlAttribute(olisPatient.hin)}"/>
                </div>
                <div class="col-md-2">
                    <label for="olisBirthDate" class="form-label small mb-1"><fmt:message key="olis.search.label.birthDate"/></label>
                    <input id="olisBirthDate" name="birthDate" type="date" class="form-control form-control-sm"
                           value="${carlos:forHtmlAttribute(olisPatientBirthDate)}"/>
                </div>
                <div class="col-md-3">
                    <label for="olisTransport" class="form-label small mb-1"><fmt:message key="olis.search.label.transport"/></label>
                    <select id="olisTransport" name="transport" class="form-select form-select-sm">
                        <c:if test="${olisFhirEnabled}">
                            <option value="FHIR_R4"><fmt:message key="olis.search.transport.fhir"/></option>
                        </c:if>
                        <c:if test="${olisHl7SoapEnabled}">
                            <option value="HL7_SOAP"><fmt:message key="olis.search.transport.hl7"/></option>
                        </c:if>
                    </select>
                </div>
                <div class="col-md-2">
                    <label for="olisDateAxis" class="form-label small mb-1"><fmt:message key="olis.search.label.dateAxis"/></label>
                    <select id="olisDateAxis" name="dateAxis" class="form-select form-select-sm">
                        <option value="specimen.collected"><fmt:message key="olis.search.dateAxis.observation"/></option>
                        <option value="issued"><fmt:message key="olis.search.dateAxis.lastUpdated"/></option>
                    </select>
                </div>
                <div class="col-md-2">
                    <label for="olisStartDate" class="form-label small mb-1"><fmt:message key="olis.search.label.startDate"/></label>
                    <input id="olisStartDate" name="startDate" type="date" class="form-control form-control-sm"/>
                </div>
                <div class="col-md-2">
                    <label for="olisEndDate" class="form-label small mb-1"><fmt:message key="olis.search.label.endDate"/></label>
                    <input id="olisEndDate" name="endDate" type="date" class="form-control form-control-sm"/>
                </div>
                <div class="col-md-2">
                    <label for="olisStatus" class="form-label small mb-1"><fmt:message key="olis.search.label.status"/></label>
                    <select id="olisStatus" name="status" class="form-select form-select-sm">
                        <option value=""><fmt:message key="olis.search.status.any"/></option>
                        <option value="final"><fmt:message key="olis.search.status.final"/></option>
                        <option value="preliminary"><fmt:message key="olis.search.status.preliminary"/></option>
                        <option value="amended"><fmt:message key="olis.search.status.amended"/></option>
                        <option value="cancelled"><fmt:message key="olis.search.status.cancelled"/></option>
                    </select>
                </div>
                <div class="col-md-2">
                    <label for="olisAbnormalFlag" class="form-label small mb-1"><fmt:message key="olis.search.label.abnormalFlag"/></label>
                    <select id="olisAbnormalFlag" name="abnormalFlag" class="form-select form-select-sm">
                        <option value=""><fmt:message key="olis.search.abnormal.any"/></option>
                        <option value="AB"><fmt:message key="olis.search.abnormal.abnormal"/></option>
                        <option value="CR"><fmt:message key="olis.search.abnormal.critical"/></option>
                    </select>
                </div>
                <div class="col-md-6">
                    <label for="olisRequestCodes" class="form-label small mb-1"><fmt:message key="olis.search.label.requestCodes"/></label>
                    <input id="olisRequestCodeFind" type="search" maxlength="100" class="form-control form-control-sm mb-1"
                           data-code-table="REQUEST" data-code-list="olisRequestCodes" aria-describedby="olisRequestCodesNote"
                           aria-label="<fmt:message key="olis.search.codes.findRequest"/>" placeholder="<fmt:message key="olis.search.codes.findRequest"/>"/>
                    <select id="olisRequestCodes" name="requestCodes" class="form-select form-select-sm" multiple size="3">
                        <c:forEach var="rc" items="${olisRequestCodes}">
                            <option value="${carlos:forHtmlAttribute(rc.code)}">
                                <carlos:encode value="${rc.code}"/> - <carlos:encode value="${rc.name}"/>
                            </option>
                        </c:forEach>
                    </select>
                    <div id="olisRequestCodesNote" class="form-text" aria-live="polite"><c:if test="${olisRequestCodesShortened}"><fmt:message key="olis.search.codes.shortened"/></c:if></div>
                </div>
                <div class="col-md-6">
                    <label for="olisResultCodes" class="form-label small mb-1"><fmt:message key="olis.search.label.resultCodes"/></label>
                    <input id="olisResultCodeFind" type="search" maxlength="100" class="form-control form-control-sm mb-1"
                           data-code-table="RESULT" data-code-list="olisResultCodes" aria-describedby="olisResultCodesNote"
                           aria-label="<fmt:message key="olis.search.codes.findResult"/>" placeholder="<fmt:message key="olis.search.codes.findResult"/>"/>
                    <select id="olisResultCodes" name="resultCodes" class="form-select form-select-sm" multiple size="3">
                        <c:forEach var="res" items="${olisResultCodes}">
                            <option value="${carlos:forHtmlAttribute(res.code)}">
                                <carlos:encode value="${res.code}"/> - <carlos:encode value="${res.name}"/>
                            </option>
                        </c:forEach>
                    </select>
                    <div id="olisResultCodesNote" class="form-text" aria-live="polite"><c:if test="${olisResultCodesShortened}"><fmt:message key="olis.search.codes.shortened"/></c:if></div>
                </div>
                <div class="col-12 d-flex gap-2">
                    <button id="olisSearchSubmitBtn" type="submit" class="btn btn-primary btn-sm" ${olisNoTransport ? 'disabled' : ''}>
                        <i class="fa-solid fa-magnifying-glass me-1" aria-hidden="true"></i>
                        <fmt:message key="olis.search.btn.search"/>
                    </button>
                    <button id="olisSearchResetBtn" type="reset" class="btn btn-outline-secondary btn-sm">
                        <fmt:message key="olis.search.btn.reset"/>
                    </button>
                </div>
            </form>
        </div>
    </section>

    <section id="olisConsentPanel" class="card border-warning mb-3 d-none" aria-labelledby="olisConsentHeading">
        <div class="card-header bg-warning-subtle">
            <h2 id="olisConsentHeading" class="h6 mb-0">
                <i class="fa-solid fa-shield-halved me-2" aria-hidden="true"></i>
                <fmt:message key="olis.search.consent.heading"/>
            </h2>
        </div>
        <div class="card-body">
            <p id="olisConsentNotice" class="small mb-3"></p>
            <div class="row g-2 mb-3">
                <div class="col-md-4">
                    <label for="olisConsentBasis" class="form-label small mb-1"><fmt:message key="olis.search.consent.label.basis"/></label>
                    <select id="olisConsentBasis" class="form-select form-select-sm">
                        <option value="PATIENT_EXPRESS"><fmt:message key="olis.search.consent.basis.express"/></option>
                        <option value="SDM_EXPRESS"><fmt:message key="olis.search.consent.basis.sdm"/></option>
                        <option value="EMERGENCY"><fmt:message key="olis.search.consent.basis.emergency"/></option>
                    </select>
                </div>
                <div class="col-md-8">
                    <label for="olisConsentReason" class="form-label small mb-1"><fmt:message key="olis.search.consent.label.reason"/></label>
                    <input id="olisConsentReason" type="text" maxlength="500" required pattern=".*\S.*" class="form-control form-control-sm"/>
                </div>
            </div>
            <c:if test="${olisHl7SoapEnabled}">
                <%-- Over HL7 CARLOS itself states the consent to OLIS; for FHIR the Ontario Health window asks for this. --%>
                <div id="olisConsentSdm" class="row g-2 mb-3 d-none">
                    <div class="col-md-4">
                        <label for="olisConsentSdmFirstName" class="form-label small mb-1"><fmt:message key="olis.search.consent.label.sdmFirstName"/></label>
                        <input id="olisConsentSdmFirstName" type="text" maxlength="20" required pattern=".*\S.*" autocomplete="off" class="form-control form-control-sm"/>
                    </div>
                    <div class="col-md-4">
                        <label for="olisConsentSdmLastName" class="form-label small mb-1"><fmt:message key="olis.search.consent.label.sdmLastName"/></label>
                        <input id="olisConsentSdmLastName" type="text" maxlength="30" required pattern=".*\S.*" autocomplete="off" class="form-control form-control-sm"/>
                    </div>
                </div>
                <div id="olisConsentRisk" class="row g-2 mb-3 d-none">
                    <div class="col-md-4">
                        <label for="olisConsentRiskOf" class="form-label small mb-1"><fmt:message key="olis.search.consent.label.risk"/></label>
                        <select id="olisConsentRiskOf" class="form-select form-select-sm" required>
                            <option value=""></option>
                            <option value="PATIENT"><fmt:message key="olis.search.consent.risk.patient"/></option>
                            <option value="OTHERS"><fmt:message key="olis.search.consent.risk.others"/></option>
                        </select>
                    </div>
                </div>
            </c:if>
            <div class="d-flex flex-wrap gap-2 mb-3">
                <button id="olisConsentContinueBtn" type="button" class="btn btn-warning btn-sm">
                    <fmt:message key="olis.search.consent.btn.continue"/>
                </button>
                <button id="olisConsentRefuseBtn" type="button" class="btn btn-outline-danger btn-sm">
                    <fmt:message key="olis.search.consent.btn.refuse"/>
                </button>
                <button id="olisConsentCancelBtn" type="button" class="btn btn-outline-secondary btn-sm">
                    <fmt:message key="olis.search.consent.btn.cancel"/>
                </button>
            </div>
            <div id="olisPcoiFrameContainer" class="olis-pcoi-frame-wrap d-none">
                <iframe id="olisPcoiFrame" title="Ontario Health PCOI Viewlet" class="olis-pcoi-frame"
                        sandbox="allow-forms allow-scripts allow-same-origin allow-modals" referrerpolicy="no-referrer"></iframe>
            </div>
        </div>
    </section>

    <section class="card" aria-labelledby="olisResultsHeading">
        <div class="card-header d-flex flex-wrap justify-content-between align-items-center gap-2">
            <h2 id="olisResultsHeading" class="h6 mb-0"><fmt:message key="olis.search.resultsHeading"/></h2>
            <div class="d-flex gap-2">
                <c:if test="${olisCanImport}">
                    <button id="olisImportBtn" type="button" class="btn btn-success btn-sm" disabled>
                        <i class="fa-solid fa-file-import me-1" aria-hidden="true"></i>
                        <fmt:message key="olis.search.btn.import"/>
                    </button>
                </c:if>
                <button id="olisPrintPdfBtn" type="button" class="btn btn-outline-primary btn-sm" disabled>
                    <i class="fa-solid fa-file-pdf me-1" aria-hidden="true"></i>
                    <fmt:message key="olis.search.btn.pdf"/>
                </button>
            </div>
        </div>
        <div class="card-body">
            <div id="olisIncompleteNotice" class="d-none"></div>
            <div id="olisResultTools" class="row g-2 mb-3 d-none">
                <div class="col-6 col-md-3">
                    <label for="olisSortBy" class="form-label small mb-1"><fmt:message key="olis.search.results.sortBy"/></label>
                    <select id="olisSortBy" class="form-select form-select-sm">
                        <option value="newest"><fmt:message key="olis.search.results.sort.newest"/></option>
                        <option value="oldest"><fmt:message key="olis.search.results.sort.oldest"/></option>
                        <option value="test"><fmt:message key="olis.search.results.sort.test"/></option>
                        <option value="discipline"><fmt:message key="olis.search.results.discipline"/></option>
                        <option value="status"><fmt:message key="olis.search.results.status"/></option>
                        <option value="practitioner"><fmt:message key="olis.search.results.practitioner"/></option>
                        <option value="lab"><fmt:message key="olis.search.results.lab"/></option>
                        <option value="patient"><fmt:message key="olis.search.results.sort.patient"/></option>
                        <option value="result"><fmt:message key="olis.search.results.sort.result"/></option>
                        <option value="value"><fmt:message key="olis.search.results.sort.value"/></option>
                        <option value="units"><fmt:message key="olis.search.results.sort.units"/></option>
                        <option value="flag"><fmt:message key="olis.search.results.sort.flag"/></option>
                        <option value="resultStatus"><fmt:message key="olis.search.results.resultStatus"/></option>
                    </select>
                </div>
                <div class="col-6 col-md-3">
                    <label for="olisFilterFrom" class="form-label small mb-1"><fmt:message key="olis.search.results.collectedFrom"/></label>
                    <input id="olisFilterFrom" type="date" class="form-control form-control-sm"/>
                </div>
                <div class="col-6 col-md-3">
                    <label for="olisFilterTo" class="form-label small mb-1"><fmt:message key="olis.search.results.collectedTo"/></label>
                    <input id="olisFilterTo" type="date" class="form-control form-control-sm"/>
                </div>
                <div class="col-6 col-md-3">
                    <label for="olisFilterDiscipline" class="form-label small mb-1"><fmt:message key="olis.search.results.discipline"/></label>
                    <select id="olisFilterDiscipline" class="form-select form-select-sm"></select>
                </div>
                <div class="col-6 col-md-3">
                    <label for="olisFilterStatus" class="form-label small mb-1"><fmt:message key="olis.search.results.status"/></label>
                    <select id="olisFilterStatus" class="form-select form-select-sm"></select>
                </div>
                <div class="col-6 col-md-3">
                    <label for="olisFilterPractitioner" class="form-label small mb-1"><fmt:message key="olis.search.results.practitioner"/></label>
                    <select id="olisFilterPractitioner" class="form-select form-select-sm"></select>
                </div>
                <div class="col-6 col-md-3">
                    <label for="olisFilterLab" class="form-label small mb-1"><fmt:message key="olis.search.results.lab"/></label>
                    <select id="olisFilterLab" class="form-select form-select-sm"></select>
                </div>
                <div class="col-6 col-md-3">
                    <label for="olisFilterPatient" class="form-label small mb-1"><fmt:message key="olis.search.results.patient"/></label>
                    <select id="olisFilterPatient" class="form-select form-select-sm"></select>
                </div>
                <div class="col-6 col-md-3">
                    <label for="olisFilterText" class="form-label small mb-1"><fmt:message key="olis.search.results.contains"/></label>
                    <input id="olisFilterText" type="search" class="form-control form-control-sm" autocomplete="off"/>
                </div>
                <div class="col-6 col-md-3">
                    <label for="olisFilterFlag" class="form-label small mb-1"><fmt:message key="olis.search.results.flag"/></label>
                    <select id="olisFilterFlag" class="form-select form-select-sm"></select>
                </div>
                <div class="col-6 col-md-3">
                    <label for="olisFilterResultStatus" class="form-label small mb-1"><fmt:message key="olis.search.results.resultStatus"/></label>
                    <select id="olisFilterResultStatus" class="form-select form-select-sm"></select>
                </div>
                <p id="olisShownCount" class="col-12 small mb-0" role="status" aria-live="polite"></p>
            </div>
            <%-- The words that olis-search.js puts beside the results. --%>
            <div id="olisResultWords" class="d-none"
                 data-all="<fmt:message key="olis.search.results.all"/>"
                 data-collected="<fmt:message key="olis.search.results.collected"/>"
                 data-issued="<fmt:message key="olis.search.results.issued"/>"
                 data-discipline="<fmt:message key="olis.search.results.discipline"/>"
                 data-status="<fmt:message key="olis.search.results.status"/>"
                 data-specimen="<fmt:message key="olis.search.results.specimen"/>"
                 data-ordered-by="<fmt:message key="olis.search.results.orderedBy"/>"
                 data-attending="<fmt:message key="olis.search.results.attending"/>"
                 data-admitting="<fmt:message key="olis.search.results.admitting"/>"
                 data-copied-to="<fmt:message key="olis.search.results.copiedTo"/>"
                 data-patient="<fmt:message key="olis.search.results.patient"/>"
                 data-matched="<fmt:message key="olis.search.results.matched"/>"
                 data-unmatched="<fmt:message key="olis.search.results.unmatched"/>"
                 data-from-laboratory="<fmt:message key="olis.search.results.fromLaboratory"/>"
                 data-not-stated="<fmt:message key="olis.search.results.notStated"/>"
                 data-shown="<fmt:message key="olis.search.results.shown"/>"
                 data-none-match="<fmt:message key="olis.search.results.noneMatch"/>"
                 data-searching="<fmt:message key="olis.search.results.searching"/>"
                 data-status-o="<fmt:message key="olis.search.status.ordered"/>"
                 data-status-i="<fmt:message key="olis.search.status.collected"/>"
                 data-status-p="<fmt:message key="olis.search.status.preliminary"/>"
                 data-status-a="<fmt:message key="olis.search.status.partial"/>"
                 data-status-f="<fmt:message key="olis.search.status.final"/>"
                 data-status-c="<fmt:message key="olis.search.status.amended"/>"
                 data-status-x="<fmt:message key="olis.search.status.cancelled"/>"
                 data-status-e="<fmt:message key="olis.search.status.expired"/>"
                 data-result-n="<fmt:message key="olis.search.resultStatus.notPerformed"/>"
                 data-result-w="<fmt:message key="olis.search.resultStatus.notValid"/>"
                 data-result-x="<fmt:message key="olis.search.resultStatus.notObtained"/>"
                 data-result-z="<fmt:message key="olis.search.resultStatus.orderInformation"/>"></div>
            <div id="olisResultsContainer" class="small text-body-secondary">
                <fmt:message key="olis.search.empty"/>
            </div>
        </div>
    </section>

    <form id="olisConnectOneIdForm" method="post" action="${carlos:forHtmlAttribute(ctx)}/oneId/connect" class="d-none">
        <input type="hidden" name="returnDestination" value="OLIS_RESUME"/>
        <input type="hidden" name="returnTo" value="OLIS_RESUME"/>
    </form>

    <form id="olisPdfPostForm" method="post" action="${carlos:forHtmlAttribute(ctx)}/olis/pdf" target="_blank" class="d-none">
        <input type="hidden" name="demographicNo" id="olisPdfDemographicNo" value="${carlos:forHtmlAttribute(olisDemographicNo)}"/>
        <input type="hidden" name="resultHandle" id="olisPdfResultHandle" value=""/>
        <input type="hidden" name="format" id="olisPdfFormat" value=""/>
    </form>
</main>
</body>
</html>

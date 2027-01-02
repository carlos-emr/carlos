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
<%-- Modifications by CARLOS Contributors, 2026. --%>
<%--
    edit.jsp - Patient Demographic Edit Form (Master Page)

    Served by DemographicEditController which loads all data into request attributes.
    This page includes 3 data-sharing fragments via <jsp:include> to stay under
    the JVM's 64KB bytecode method limit:
      - edit-view.jsp: Read-only demographic display
      - edit-form-personal.jsp: Edit form personal info, address, HIN
      - edit-form-clinical.jsp: Roster, consent, programs, notes
    A 4th include (zdemographicfulltitlesearch.jsp) is self-contained.

    @since 2026-04-04
--%>
<%@ taglib prefix="source" tagdir="/WEB-INF/tags" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%-- The shared demographic-field-length-limits.jspf static include declares carlos. --%>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>

<fmt:message key="demographic.add.msgInvalidPostalCode" var="msgInvalidPostalCode"/>
<fmt:message key="demographic.search.msgWrongDOB" var="msgWrongDOB"/>
<fmt:message key="demographic.demographiceditdemographic.msgNameRequired" var="msgNameRequired"/>
<fmt:message key="demographic.demographiceditdemographic.msgWrongDate" var="msgWrongDate"/>
<fmt:message key="demographic.demographiceditdemographic.msgWrongHIN" var="msgWrongHIN"/>
<fmt:message key="demographic.demographiceditdemographic.msgBlankRoster" var="msgBlankRoster"/>
<fmt:message key="demographic.search.msgForbiddenRosterDate" var="msgForbiddenRosterDate"/>
<fmt:message key="demographic.search.msgLeaveBlank" var="msgLeaveBlank"/>
<fmt:message key="demographic.search.msgWrongRosterDate" var="msgWrongRosterDate"/>
<fmt:message key="demographic.search.msgWrongRosterEnrolledTo" var="msgWrongRosterEnrolledTo"/>
<fmt:message key="demographic.search.msgWrongRosterTerminationDate" var="msgWrongRosterTerminationDate"/>
<fmt:message key="demographic.demographiceditdemographic.msgNoTerminationReason" var="msgNoTerminationReason"/>
<fmt:message key="demographic.search.msgWrongPatientStatusDate" var="msgWrongPatientStatusDate"/>
<fmt:message key="demographic.demographiceditdemographic.msgWrongReferral" var="msgWrongReferral"/>
<fmt:message key="demographic.demographiceditdemographic.msgPromptStatus" var="msgPromptStatus"/>
<fmt:message key="demographic.demographiceditdemographic.msgInvalidEntry" var="msgInvalidEntry"/>
<fmt:message key="global.btnCancel" var="btnCancelLabel"/>
<fmt:message key="global.btnBack" var="btnBackLabel"/>
<fmt:message key="demographic.demographiceditdemographic.msgConfirmClearConsent" var="msgConfirmClearConsent"/>
<fmt:message key="demographic.demographiceditdemographic.msgConfirmEnrolledToMRP" var="msgConfirmEnrolledToMRP"/>
<fmt:message key="demographic.demographiceditdemographic.msgConfirmClearEnrolledTo" var="msgConfirmClearEnrolledTo"/>
<fmt:message key="demographic.demographiceditdemographic.msgAjaxError" var="msgAjaxError"/>
<fmt:message key="demographic.healthCard.notChecked" var="msgHealthCardNotChecked"/>
<fmt:message key="demographic.healthCard.notCheckedReason" var="msgHealthCardNotCheckedReason"/>
<fmt:message key="demographic.demographiceditdemographic.msgBillPatient" var="billPatientTitle"/>
<fmt:message key="demographic.demographiceditdemographic.btnEChart" var="eChartTitle"/>
<fmt:message key="demographic.demographiceditdemographic.btnCreatePDFEnvelope" var="pdfEnvelopeLabel"/>
<fmt:message key="demographic.demographiceditdemographic.btnCreatePDFLabel" var="pdfLabelLabel"/>
<fmt:message key="demographic.demographiceditdemographic.btnCreatePDFAddressLabel" var="pdfAddressLabel"/>
<fmt:message key="demographic.demographiceditdemographic.btnCreatePDFChartLabel" var="pdfChartLabel"/>
<fmt:message key="demographic.demographiceditdemographic.btnCreatePublicHealthLabel" var="pdfPublicHealthLabel"/>
<fmt:message key="demographic.demographiceditdemographic.btnPrintLabel" var="printHtmlLabel"/>
<fmt:message key="demographic.demographiceditdemographic.btnClientLabLabel" var="clientLabLabel"/>
<fmt:message key="demographic.demographiceditdemographic.msgExport" var="exportLabel"/>
<fmt:message key="demographic.demographiceditdemographic.btnSwipeCard" var="swipeCardLabel"/>

<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
    <head>
        <%@ include file="record-policy.jspf" %>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <title><fmt:message key="demographic.demographiceditdemographic.title"/></title>

        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">

        <carlos:stylesheet href="/css/carlosPage.css"/>
        <c:if test="${editPage.healthCareTeamEnabled}">
            <carlos:stylesheet href="/css/healthCareTeam.css"/>
        </c:if>
        <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
        <carlos:stylesheet href="/demographic/demographiceditdemographic.css"/>
        <carlos:stylesheet href="/demographic/master-record-forms.css"/>
        <carlos:stylesheet href="/css/demographic/edit-form.css"/>

        <script src="${pageContext.request.contextPath}/library/flatpickr/flatpickr.min.js" integrity="sha384-0DtMdCQCFL8O5lXJYl4eGBuRsCtqCfnkUr/L//e5gjGSBLG5U2ITNQ4YJq1pD1mE"></script>
        <script type="text/javascript" src="${pageContext.request.contextPath}/share/calendar/calendar.js" integrity="sha384-60uRzsSJmOa61IeRhpvfrK4aurAGKFw9gbvkgzOdWr1BhqmRYkELNs0khcLeq+UR"></script>

        <%@ include file="record-calendar-language.jspf" %>

        <script type="text/javascript" src="${pageContext.request.contextPath}/share/calendar/calendar-setup.js" integrity="sha384-v81FyBA/7l9xgcWA7+1iGuDXPvNlSd9J9JwMsKwXZCw7L5bP2YVB4qfSKJkCAEb0"></script>
        <script type="text/javascript" src="${pageContext.request.contextPath}/library/jquery/jquery-ui-1.14.2.min.js" integrity="sha384-tBcEcHGtNy7/Mx08+YxuvQ6v6s0N2jgehtFiT+bLtGwTj/txXtB/L5GqXfggm5sS"></script>
        <script defer src="${carlos:forHtmlAttribute(ctx)}/demographic/eligibilityDialog.js" integrity="sha384-bNtNvumVs+UgGr43HiLSuUNYzCjdUfKi1SpxV8j0EY8RbkgHocdRM3uWKol1pRCb"></script>
        <script defer src="${carlos:forHtmlAttribute(ctx)}/js/demographic/custom-selects.js" integrity="sha384-kj97obCmkUFnRG9Khtatsj0Z9nJaPBM9ft65vjyGsYJODOL+cVvHf4GNbe5HZH2N"></script>
        <script defer src="${carlos:forHtmlAttribute(ctx)}/js/demographic/master-record.js" integrity="sha384-xlBPigSZjalDOcs0AZEV9xVQyK/jikJd6dezz2lfDJYY34AlEONJ2eIbPE3ujZqz"></script>
        <script type="text/javascript" src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/javascript/carlosCsrfForm.js" integrity="sha384-vN9dM5J4ospaq8CZuqeh1D+AeQ02LkUodsWOLny6SYTZ6YRNIPkxArDWRU+T/d6B"></script>
        <script type="text/javascript" src="${pageContext.request.contextPath}/js/check_hin.js" integrity="sha384-UK2gkt/XKuab4squS7DSA4CFubV0f/2rlZkPPfKEuRGxUwgoav4K5zY9d2FfEipy"></script>
        <%@ include file="/WEB-INF/jspf/demographic-field-length-limits.jspf" %>
        <script src="${pageContext.request.contextPath}/js/demographic/record-inputs.js" integrity="sha384-aF3G4u4qLe4iYA/GN1zQbsVb+mgAuiQuR9mhAJcXMHOAyDQ1RbXoN18VroVoShOm"></script>
        <script type="text/javascript" src="${pageContext.request.contextPath}/js/popup.js" integrity="sha384-GO2F6MfDLrEJ1mBYYSZU003fNMJLeynsCci6K5G62yv3dBgSYqnT3WuUVpoyYAPq"></script>

        <c:if test="${editPage.mobileOptimized}">
            <carlos:stylesheet href="/mobile/editdemographicstyle.css"/>
        </c:if>

        <script src="${carlos:forHtmlAttribute(ctx)}/share/javascript/popupmenu.js" integrity="sha384-4SP+6LqgYmgMih3k/ZwK/8VP8isiL7tK6njEUxw842g2AitBeTJNxMJ1ezDy8FVy" type="text/javascript"></script>
        <script src="${carlos:forHtmlAttribute(ctx)}/share/javascript/menutility.js" integrity="sha384-jZ4kOU0+Bw6RLGU0DJQ9HpoI3t8ZzXpfPQVJ6zMMTA9J6hiY43V8zwrS41xC1QVi" type="text/javascript"></script>

        <script src="${pageContext.request.contextPath}/js/demographic/record-navigation.js" integrity="sha384-dyRhpqhzgwTq18n+XfjQ40fa8dOr60rPqMJ+PvLo9QOng36AL5n1qi0XmpzmPLWm"
                data-validate-postal="${recordScripts.validatePostal ? 'true' : 'false'}"
                data-msg-invalid-postal-code="${carlos:forHtmlAttribute(msgInvalidPostalCode)}"
                data-open-encounter-in-tab="${recordScripts.openEncounterInTab ? 'true' : 'false'}"
                data-context-path="${pageContext.request.contextPath}"></script>

        <script src="${pageContext.request.contextPath}/js/demographic/record-labels-and-alerts.js" integrity="sha384-C6yguslzYD/xggEIkZPx/FhqblD+OeA/g7RlzWh+q/MrzaAMUql4Zw8N1QarjWWb"
                data-msg-wrong-d-o-b="${carlos:forHtmlAttribute(msgWrongDOB)}"
                data-msg-name-required="${carlos:forHtmlAttribute(msgNameRequired)}"
                data-msg-wrong-date="${carlos:forHtmlAttribute(msgWrongDate)}"
                data-msg-wrong-h-i-n="${carlos:forHtmlAttribute(msgWrongHIN)}"
                data-msg-blank-roster="${carlos:forHtmlAttribute(msgBlankRoster)}"
                data-msg-forbidden-roster-date="${carlos:forHtmlAttribute(msgForbiddenRosterDate)}"
                data-msg-leave-blank="${carlos:forHtmlAttribute(msgLeaveBlank)}"
                data-msg-wrong-roster-date="${carlos:forHtmlAttribute(msgWrongRosterDate)}"
                data-msg-wrong-roster-enrolled-to="${carlos:forHtmlAttribute(msgWrongRosterEnrolledTo)}"
                data-msg-wrong-roster-termination-date="${carlos:forHtmlAttribute(msgWrongRosterTerminationDate)}"
                data-msg-no-termination-reason="${carlos:forHtmlAttribute(msgNoTerminationReason)}"
                data-msg-wrong-patient-status-date="${carlos:forHtmlAttribute(msgWrongPatientStatusDate)}"
                data-msg-wrong-referral="${carlos:forHtmlAttribute(msgWrongReferral)}"
                data-msg-prompt-status="${carlos:forHtmlAttribute(msgPromptStatus)}"
                data-msg-invalid-entry="${carlos:forHtmlAttribute(msgInvalidEntry)}"
                data-btn-cancel="${carlos:forHtmlAttribute(btnCancelLabel)}"
                data-btn-back="${carlos:forHtmlAttribute(btnBackLabel)}"
                data-msg-confirm-clear-consent="${carlos:forHtmlAttribute(msgConfirmClearConsent)}"
                data-msg-confirm-enrolled-to-m-r-p="${carlos:forHtmlAttribute(msgConfirmEnrolledToMRP)}"
                data-msg-confirm-clear-enrolled-to="${carlos:forHtmlAttribute(msgConfirmClearEnrolledTo)}"
                data-msg-ajax-error="${carlos:forHtmlAttribute(msgAjaxError)}"
                data-msg-health-card-not-checked="${carlos:forHtmlAttribute(msgHealthCardNotChecked)}"
                data-msg-health-card-not-checked-reason="${carlos:forHtmlAttribute(msgHealthCardNotCheckedReason)}"></script>

        <script src="${pageContext.request.contextPath}/js/demographic/record-validation.js" integrity="sha384-N78LJUhPmYNYsDcYQrZIlZCi96CaVmPNKMY30DqZdxBJtZBUyT/KIhNq5GGSriw7"
                data-check-referral="${recordScripts.checkReferral ? 'true' : 'false'}"></script>
        <c:if test="${editPage.canReadEChart}">
            <script src="${pageContext.request.contextPath}/js/demographic/record-encounter.js" integrity="sha384-vTkMA1qI4K/CT/3+H9aj22ROpb0H+J6ZrKpuG0VZfKyOXD/O8SKIcCoi0CyNOFQf"
                    data-context-path="${pageContext.request.contextPath}"></script>
            <c:if test="${editPage.workflowEnhanced}">
                <script src="${pageContext.request.contextPath}/js/demographic/record-appointments.js" integrity="sha384-POuY8kWNtoWX3dAlvamHBKGI76nuFy7LlK5XabPkDLUcKtOZfJIA3G05Eops6loc"></script>
            </c:if>
        </c:if>
        <script src="${pageContext.request.contextPath}/js/demographic/record-details.js" integrity="sha384-sLhAR53ZP4fRsus/I3rRoUvBIsvrxNs/aUmAyYUaMRu7w5G9QSRuVaPK7pxBKbiP"
                data-patient="${carlos:forHtmlAttribute(editPage.demographicNo)}"
                data-current-program="${carlos:forHtmlAttribute(requestScope.currentProgram)}"
                data-context-path="${pageContext.request.contextPath}"></script>
        <%@ include file="record-extension.jspf" %>
        <c:if test="${editPage.isoEnabled}">
            <script src="${pageContext.request.contextPath}/js/demographic/record-provinces.js" integrity="sha384-9BRhZF85UVCD1UZqdCrp1KSnZUlLDcETLoaOUSYw6US/tXEQ1Qox7Epe+Jen18TK"
                    data-province="${carlos:forHtmlAttribute(editPage.province)}"
                    data-residential-province="${carlos:forHtmlAttribute(editPage.residentialProvince)}"
                    data-default-province="${carlos:forHtmlAttribute(recordScripts.defaultProvince)}"
                    data-context-path="${pageContext.request.contextPath}"></script>
        </c:if>
        <script src="${pageContext.request.contextPath}/js/demographic/province-lists.js" integrity="sha384-S1tgbj24/rvMA90OI1r169aSJH2LrH4KwBRQpwT7MgYseLxAduF+VwD7e0Es2/8Z"
                data-context-path="${pageContext.request.contextPath}"></script>
    </head>
    <body data-record-load="record" id="demographiceditdemographic">
        <%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>
        <div><source:cdsSourceFields demographicNo="${requestScope.demographic_no}" category="Demographics"/></div>
        <div id="carlos-alert-container" class="record-alert-container" aria-live="polite"></div>

        <main id="editDemographicWrapper" class="${requestScope.patientPhoneEdit ? 'editing' : ''}">
            <table role="presentation" class="MainTable" id="scrollNumber1">
                <colgroup><col class="record-rail"><col></colgroup>
                <tr class="MainTableTopRow">
                    <td class="MainTableTopRowLeftColumn" colspan="2">
                        <header class="TopStatusBar d-flex align-items-center flex-wrap">
                            <h1 class="patient-header-name"><carlos:encode value="${masterRecord.lastName}" context="html"/>, <carlos:encode value="${masterRecord.firstName}" context="html"/></h1>
                            <span class="patient-header-details">
                                <carlos:encode value="${masterRecord.sexLabel}" context="html"/> &middot;
                                <carlos:encode value="${masterRecord.age}" context="html"/> &middot;
                                <fmt:message key="demographic.demographicaddrecordhtm.formDOB"/>: <carlos:encode value="${masterRecord.birthDate}" context="html"/>
                            </span>
                            <c:if test="${not empty masterRecord.hin}">
                                <span class="patient-header-hin">
                                    <fmt:message key="demographic.patient.context.hin"/>: <carlos:encode value="${masterRecord.hin}" context="html"/>
                                    <c:if test="${not empty masterRecord.version}">&nbsp;<carlos:encode value="${masterRecord.version}" context="html"/></c:if>
                                </span>
                            </c:if>
                            <span class="patient-header-appt">
                                <i class="fa-regular fa-calendar" aria-hidden="true"></i>
                                <fmt:message key="demographic.demographiceditdemographic.msgNextAppt"/>:
                                <c:choose>
                                    <c:when test="${masterRecord.appointmentUnavailable}"><fmt:message key="appointment.appointmentgrouprecords.legendUnavailable"/></c:when>
                                    <c:when test="${empty masterRecord.nextAppointment}"><fmt:message key="global.none"/></c:when>
                                    <c:otherwise><carlos:encode value="${masterRecord.nextAppointment}" context="html"/></c:otherwise>
                                </c:choose>
                            </span>
                        </header>
                    </td>
                </tr>
                <c:if test="${not empty fn:trim(requestScope.alert)}">
                    <tr class="record-alert-row">
                        <td colspan="2">
                            <section id="alert" class="record-patient-alert" aria-labelledby="record-alert-title">
                                <h2 id="record-alert-title">
                                    <i class="fa-solid fa-triangle-exclamation" aria-hidden="true"></i>
                                    <fmt:message key="demographic.demographiceditdemographic.formAlert"/>
                                </h2>
                                <p><carlos:encode value="${requestScope.alert}" context="html"/></p>
                            </section>
                        </td>
                    </tr>
                </c:if>
                <tr>
                    <td class="MainTableLeftColumn valign-top">
                        <button type="button" id="recordShortcuts" aria-expanded="false" aria-controls="recordLinks" hidden>
                            <i class="fa-solid fa-bars" aria-hidden="true"></i>
                            <fmt:message key="demographic.demographicsearchresults.module"/>
                        </button>
                        <nav id="recordLinks">
                            <table role="presentation" class="w-100" id="appt_table">
                                <tr class="Header">
                                    <td><h2><i class="fa-solid fa-calendar-days" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.msgAppt"/></h2></td>
                                </tr>
                                <tr id="appt_hx">
                                    <td><a href="${pageContext.request.contextPath}/demographic/DemographicApptHistory?demographic_no=${carlos:forUriComponent(editPage.demographicNo)}&amp;orderby=appttime&amp;dboperation=appt_history&amp;limit1=0&amp;limit2=25"><fmt:message key="demographic.demographiceditdemographic.btnApptHist"/></a></td>
                                </tr>
                                <c:if test="${requestScope.waitingListLinkVisible}">
                                    <tr>
                                        <td><a href="${pageContext.request.contextPath}/waitinglist/SetupDisplayPatientWaitingList?demographic_no=${carlos:forUriComponent(editPage.demographicNo)}"><fmt:message key="demographic.demographiceditdemographic.msgWaitList"/></a></td>
                                    </tr>
                                </c:if>
                            </table>
                            <table role="presentation" class="w-100">
                                <c:if test="${editPage.canReadBilling}">
                                    <tr class="Header">
                                        <td><h2><i class="fa-solid fa-file-invoice-dollar" aria-hidden="true"></i> <fmt:message key="admin.admin.billing"/></h2></td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <c:choose>
                                                <c:when test="${editPage.ontario}">
                                                    <a href="${carlos:forHtmlAttribute(editPage.billingHistoryUrl)}"
                                                       data-popup="page" data-height="500" data-width="800">
                                                        <fmt:message key="demographic.demographiceditdemographic.msgBillHistory"/></a>
                                                </c:when>
                                                <c:otherwise>
                                                    <a href="${carlos:forHtmlAttribute(editPage.invoiceListUrl)}"
                                                       data-popup="page" data-height="800" data-width="1000">
                                                        <fmt:message key="demographic.demographiceditdemographic.msgInvoiceList"/></a>
                                                    <br/>
                                                    <fmt:message key="demographic.demographiceditdemographic.btnCheckElig" var="eligibilityTitle"/>
                                                    <fmt:message key="global.btnClose" var="eligibilityClose"/>
                                                    <fmt:message key="inboxhub.form.ajaxError" var="eligibilityError"/>
                                                    <button type="button" id="checkEligibility" class="eligibility-trigger" aria-haspopup="dialog"
                                                            aria-controls="menu2" aria-expanded="false"><carlos:encode value="${eligibilityTitle}"/></button>
                                                    <%-- Kept out of table layout even before JavaScript loads; the dialog moves it to body. --%>
                                                    <div id="menu2" hidden
                                                         data-url="${carlos:forHtmlAttribute(ctx)}/billing/CA/BC/ManageTeleplanCheckEligibility"
                                                         data-demographic="${carlos:forHtmlAttribute(editPage.demographicNo)}"
                                                         data-title="${carlos:forHtmlAttribute(eligibilityTitle)}"
                                                         data-close="${carlos:forHtmlAttribute(eligibilityClose)}"
                                                         data-error="${carlos:forHtmlAttribute(eligibilityError)}">
                                                        <output id="search_spinner"><fmt:message key="demographic.demographiceditdemographic.msgLoading"/></output>
                                                        <span id="returnTeleplanMsg"></span>
                                                    </div>
                                                </c:otherwise>
                                            </c:choose>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <c:url var="masterRecordLink2" value="/billing">
                                                <c:param name="billRegion" value="${editPage.billingRegion}"/>
                                                <c:param name="billForm" value="${editPage.defaultBillForm}"/>
                                                <c:param name="hotclick" value=""/>
                                                <c:param name="appointment_no" value="0"/>
                                                <c:param name="demographic_no" value="${editPage.demographicNo}"/>
                                                <c:param name="providerview" value="${editPage.providerNo}"/>
                                                <c:param name="user_no" value="${editPage.curProviderNo}"/>
                                                <c:param name="apptProvider_no" value="none"/>
                                                <c:param name="appointment_date" value="${editPage.dateString}"/>
                                                <c:param name="start_time" value="00:00:00"/>
                                                <c:param name="bNewForm" value="1"/>
                                                <c:param name="status" value="t"/>
                                            </c:url>
                                            <a href="${carlos:forHtmlAttribute(masterRecordLink2)}"
                                               data-popup="page" data-height="700" data-width="1000"
                                               title="${carlos:forHtmlAttribute(billPatientTitle)}"><fmt:message key="demographic.demographiceditdemographic.msgCreateInvoice"/></a>
                                        </td>
                                    </tr>
                                    <c:if test="${editPage.ontario}">
                                        <%-- Ontario hospital (shortcut) billing (#5055). --%>
                                        <tr>
                                            <td>
                                                <c:url var="masterRecordHospitalBilling" value="/billing/CA/ON/billingShortcutPg1View">
                                                    <c:param name="billRegion" value="${editPage.billingRegion}"/>
                                                    <c:param name="billForm" value="${editPage.hospitalBillForm}"/>
                                                    <c:param name="hotclick" value=""/>
                                                    <c:param name="appointment_no" value="0"/>
                                                    <c:param name="demographic_no" value="${editPage.demographicNo}"/>
                                                    <c:param name="providerview" value="${editPage.providerNo}"/>
                                                    <c:param name="user_no" value="${editPage.curProviderNo}"/>
                                                    <c:param name="apptProvider_no" value="none"/>
                                                    <c:param name="appointment_date" value="${editPage.dateString}"/>
                                                    <c:param name="start_time" value="00:00:00"/>
                                                    <c:param name="bNewForm" value="1"/>
                                                    <c:param name="status" value="t"/>
                                                </c:url>
                                                <a id="hospitalBillingLink" href="${carlos:forHtmlAttribute(masterRecordHospitalBilling)}"
                                                   data-popup="page" data-height="700" data-width="1000"
                                                   title="${carlos:forHtmlAttribute(billPatientTitle)}"><fmt:message key="demographic.demographiceditdemographic.msgHospitalBilling"/></a>
                                            </td>
                                        </tr>
                                    </c:if>
                                </c:if>
                                <tr class="Header">
                                    <td><h2><i class="fa-solid fa-stethoscope" aria-hidden="true"></i> <fmt:message key="encounter.Index.clinicalModules"/></h2></td>
                                </tr>
                                <tr>
                                    <td>
                                        <c:url var="masterRecordLink3" value="/encounter/oscarConsultationRequest/ViewDisplayDemographicConsultationRequests">
                                            <c:param name="de" value="${editPage.demographicNo}"/>
                                            <c:param name="proNo" value="${editPage.providerNo}"/>
                                        </c:url>
                                        <a href="${carlos:forHtmlAttribute(masterRecordLink3)}"
                                           data-popup="page" data-height="700" data-width="960"><fmt:message key="demographic.demographiceditdemographic.btnConsultation"/></a>
                                    </td>
                                </tr>
                                <tr>
                                    <td>
                                        <c:url var="masterRecordLink4" value="${editPage.rxEntryPath}">
                                            <c:param name="providerNo" value="${editPage.curProviderNo}"/>
                                            <c:param name="demographicNo" value="${editPage.demographicNo}"/>
                                        </c:url>
                                        <a href="${carlos:forHtmlAttribute(masterRecordLink4)}"
                                           data-popup="prescription" data-height="700" data-width="1027"><fmt:message key="global.prescriptions"/></a>
                                    </td>
                                </tr>
                                <c:if test="${editPage.canReadEChart}">
                                    <tr>
                                        <td>
                                            <c:url var="masterRecordLink5" value="/encounter/IncomingEncounter">
                                                <c:param name="providerNo" value="${editPage.curProviderNo}"/>
                                                <c:param name="appointmentNo" value="${editPage.appointment}"/>
                                                <c:param name="demographicNo" value="${editPage.demographicNo}"/>
                                                <c:param name="curProviderNo" value=""/>
                                                <c:param name="reason" value="${editPage.noteReason}"/>
                                                <c:param name="encType" value="telephone encounter with client"/>
                                                <c:param name="userName" value="${editPage.userFullName}"/>
                                                <c:param name="curDate" value="${editPage.dateString}"/>
                                                <c:param name="appointmentDate" value=""/>
                                                <c:param name="startTime" value=""/>
                                                <c:param name="status" value=""/>
                                            </c:url>
                                            <a href="${carlos:forHtmlAttribute(masterRecordLink5)}"
                                               data-popup="chart" data-height="710" data-width="1024"
                                               title="${carlos:forHtmlAttribute(eChartTitle)}"><fmt:message key="demographic.demographiceditdemographic.btnEChart"/></a>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <c:url var="masterRecordLink6" value="/prevention/ViewPreventionIndex">
                                                <c:param name="demographic_no" value="${editPage.demographicNo}"/>
                                            </c:url>
                                            <a href="${carlos:forHtmlAttribute(masterRecordLink6)}"
                                               data-popup="page" data-height="700" data-width="960"><fmt:message key="encounter.LeftNavBar.Prevent"/></a>
                                        </td>
                                    </tr>
                                </c:if>
                                <tr>
                                    <td>
                                        <c:url var="masterRecordLink7" value="/tickler/ViewTicklerMain">
                                            <c:param name="demoview" value="${editPage.demographicNo}"/>
                                        </c:url>
                                        <a href="${carlos:forHtmlAttribute(masterRecordLink7)}"
                                           data-popup="page" data-height="700" data-width="1000"><fmt:message key="global.tickler"/></a>
                                    </td>
                                </tr>
                                <c:if test="${editPage.clinic1022}">
                                    <tr>
                                        <td>
                                            <c:url var="masterRecordLink8" value="/form/forwardshortcutname">
                                                <c:param name="formname" value="AR1"/>
                                                <c:param name="demographic_no" value="${editPage.demographicNo}"/>
                                            </c:url>
                                            <a href="${carlos:forHtmlAttribute(masterRecordLink8)}"
                                               data-popup="page" data-height="700" data-width="1000">AR1</a>
                                        </td>
                                    </tr>
                                    <tr>
                                        <td>
                                            <c:url var="masterRecordLink9" value="/form/forwardshortcutname">
                                                <c:param name="formname" value="AR2"/>
                                                <c:param name="demographic_no" value="${editPage.demographicNo}"/>
                                            </c:url>
                                            <a href="${carlos:forHtmlAttribute(masterRecordLink9)}"
                                               data-popup="page" data-height="700" data-width="1000">AR2</a>
                                        </td>
                                    </tr>
                                </c:if>
                                <tr class="Header">
                                    <td><h2><i class="fa-solid fa-folder-open" aria-hidden="true"></i> <fmt:message key="encounter.Index.clinicalResources"/></h2></td>
                                </tr>
                                <c:choose>
                                    <c:when test="${editPage.inboxManagerEnabled}">
                                        <tr>
                                            <td>
                                                <c:url var="masterRecordLink10" value="/mod/docmgmtComp/DocList">
                                                    <c:param name="method" value="list"/>
                                                    <c:param name="demographic_no" value="${editPage.demographicNo}"/>
                                                </c:url>
                                                <a href="${carlos:forHtmlAttribute(masterRecordLink10)}"
                                                   data-record-click="inbox">Inbox Manager</a><br>
                                            </td>
                                        </tr>
                                    </c:when>
                                    <c:otherwise>
                                        <tr>
                                            <td>
                                                <c:url var="masterRecordLink11" value="/documentManager/ViewDocumentReport">
                                                    <c:param name="function" value="demographic"/>
                                                    <c:param name="doctype" value="lab"/>
                                                    <c:param name="functionid" value="${editPage.demographicNo}"/>
                                                </c:url>
                                                <a href="${carlos:forHtmlAttribute(masterRecordLink11)}"
                                                   data-popup="page" data-height="710" data-width="970"><fmt:message key="demographic.demographiceditdemographic.msgDocuments"/></a>
                                            </td>
                                        </tr>
                                        <c:if test="${masterRecord.documentBrowser}">
                                            <tr>
                                                <td>
                                                    <c:url var="masterRecordLink12" value="/documentManager/ViewDocumentBrowser">
                                                        <c:param name="function" value="demographic"/>
                                                        <c:param name="doctype" value="lab"/>
                                                        <c:param name="functionid" value="${editPage.demographicNo}"/>
                                                        <c:param name="categorykey" value="private"/>
                                                    </c:url>
                                                    <a href="${carlos:forHtmlAttribute(masterRecordLink12)}"
                                                       data-popup="page" data-height="710" data-width="970"><fmt:message key="demographic.demographiceditdemographic.msgDocumentBrowser"/></a>
                                                </td>
                                            </tr>
                                        </c:if>
                                    </c:otherwise>
                                </c:choose>
                                <tr>
                                    <td><a href="${pageContext.request.contextPath}/eform/efmpatientformlist?demographic_no=${carlos:forUriComponent(editPage.demographicNo)}&amp;apptProvider=${carlos:forUriComponent(editPage.apptProvider)}&amp;appointment=${carlos:forUriComponent(editPage.appointment)}"><fmt:message key="demographic.demographiceditdemographic.btnEForm"/></a></td>
                                </tr>
                            </table>
                        </nav>
                    </td>
                    <td class="MainTableRightColumn valign-top">
                        <div id="mobileDetailSections" style="display:${editPage.mobileOptimized ? 'block' : 'none'};">
                            <ul class="wideList">
                                <li><button type="button" class="btn btn-link p-0" data-record-click="sections" data-sections="demographic"><fmt:message key="demographic.demographiceditdemographic.msgDemographic"/></button></li>
                                <li><button type="button" class="btn btn-link p-0" data-record-click="sections" data-sections="contactInformation"><fmt:message key="demographic.demographiceditdemographic.msgContactInfo"/></button></li>
                                <li><button type="button" class="btn btn-link p-0" data-record-click="sections" data-sections="otherContacts,otherContacts2"><fmt:message key="demographic.demographiceditdemographic.msgOtherContacts"/></button></li>
                                <li><button type="button" class="btn btn-link p-0" data-record-click="sections" data-sections="healthInsurance"><fmt:message key="demographic.demographiceditdemographic.msgHealthIns"/></button></li>
                                <li><button type="button" class="btn btn-link p-0" data-record-click="sections" data-sections="patientClinicStatus,clinicStatus"><fmt:message key="demographic.demographiceditdemographic.msgClinicStatus"/></button></li>
                                <li><button type="button" class="btn btn-link p-0" data-record-click="sections" data-sections="notes"><fmt:message key="demographic.demographiceditdemographic.formNotes"/></button></li>
                            </ul>
                        </div>
                        <table role="presentation" class="w-100">
                            <c:if test="${editPage.canSearch}">
                                <tr id="searchTable">
                                    <td>
                                        <jsp:include page="/demographic/ViewZdemographicFullTitleSearch"/>
                                    </td>
                                </tr>
                            </c:if>
                            <tr>
                                <td>
                                    <form method="post" name="updatedelete" id="updatedelete"
                                          action="${pageContext.request.contextPath}/demographic/DemographicUpdate"
                                          data-record-submit="check-type-in-edit" autocomplete="off">
                                        <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(editPage.demographicNo)}">
                                        <input type="hidden" name="demographicVersion" value="${carlos:forHtmlAttribute(demographicEditVersion)}">
                                        <table role="presentation" class="demographicDetail w-100">
                                            <tr>
                                                <td>
                                                    <div class="demo-toolbar d-flex flex-wrap align-items-center gap-2">
                                                        <div class="demo-toolbar-id me-auto">
                                                            <h2><fmt:message key="encounter.Index.masterFile"/></h2>
                                                            <c:forEach var="chart" items="${masterRecord.charts}" varStatus="row">
                                                                <c:if test="${not row.first}">, </c:if>
                                                                <c:choose>
                                                                    <c:when test="${chart.link}">
                                                                        <c:url var="recordUrl" value="/demographic/DemographicEdit">
                                                                            <c:param name="demographic_no" value="${chart.number}"/>
                                                                        </c:url>
                                                                        <a href="${carlos:forHtmlAttribute(recordUrl)}">#<carlos:encode value="${chart.number}" context="html"/></a>
                                                                    </c:when>
                                                                    <c:otherwise>#<carlos:encode value="${chart.number}" context="html"/></c:otherwise>
                                                                </c:choose>
                                                            </c:forEach>
                                                            <c:if test="${masterRecord.charts.size() gt 1}">
                                                                <span class="small"><fmt:message key="demographic.merged.reviewSourceCharts"/></span>
                                                            </c:if>
                                                        </div>
                                                        <c:if test="${editPage.canSearch}">
                                                            <button type="button" id="masterRecordSearch" class="btn btn-sm btn-primary"
                                                                    aria-controls="searchTable" aria-expanded="false">
                                                                <i class="fa-solid fa-magnifying-glass" aria-hidden="true"></i>
                                                                <fmt:message key="demographic.demographiceditdemographic.searchPatient"/>
                                                            </button>
                                                        </c:if>
                                                        <fmt:message key="demographic.demographiceditdemographic.showAllFields" var="showFields"/>
                                                        <fmt:message key="demographic.demographiceditdemographic.hideEmptyFields" var="hideFields"/>
                                                        <button type="button" id="toggleEmptyFields" class="btn btn-sm btn-primary"
                                                                aria-controls="viewDemographics2" aria-expanded="false" hidden
                                                                data-show-text="${carlos:forHtmlAttribute(showFields)}" data-hide-text="${carlos:forHtmlAttribute(hideFields)}">
                                                            <i class="fa-solid fa-list" aria-hidden="true"></i>
                                                            <span><carlos:encode value="${showFields}" context="html"/></span>
                                                        </button>
                                                        <c:if test="${editPage.canWriteDemographic}">
                                                            <c:set var="masterRecordEditable" value="${masterRecord.head}" scope="request"/>
                                                            <c:if test="${requestScope.masterRecordEditable}">
                                                                <button type="button" id="editBtn" aria-controls="editDemographic" class="btn btn-sm btn-primary demo-toolbar-btn">
                                                                    <i class="fa-solid fa-pen-to-square" aria-hidden="true"></i>
                                                                    <fmt:message key="demographic.demographiceditdemographic.msgEdit"/>
                                                                </button>
                                                                <button type="button" id="closeBtn" aria-controls="viewDemographics2" class="btn btn-sm btn-primary demo-toolbar-btn" style="display:none;"><fmt:message key="global.btnClose"/></button>
                                                            </c:if>
                                                        </c:if>
                                                    </div>
                                                </td>
                                            </tr>
                                            <c:if test="${editPage.workflowEnhanced}">
                                                <tr>
                                                    <td>
                                                        <div class="record-actions d-flex flex-wrap align-items-start gap-1">
                                                            <input type="hidden" name="displaymode" value="Update Record">
                                                            <input type="hidden" name="dboperation" value="update_record">
                                                            <c:if test="${requestScope.masterRecord.cdsExportVisible}">
                                                                <c:set var="cdsExportUrl" value="${pageContext.request.contextPath}/form/cdsExport#patient=${carlos:forUriComponent(editPage.demographicNo)}"/>
                                                                <input type="button" value="${carlos:forHtmlAttribute(exportLabel)}"
                                                                       data-record-click="open" data-url="${carlos:forHtmlAttribute(cdsExportUrl)}">
                                                            </c:if>
                                                            <c:if test="${requestScope.masterRecordEditable}">
                                                                <span id="swipeButton" style="display: inline;">
                                                                    <input type="button" name="Button" value="${carlos:forHtmlAttribute(swipeCardLabel)}"
                                                                           data-record-click="swipe" data-url="${pageContext.request.contextPath}/demographic/ViewZdemographicSwipe">
                                                                </span>
                                                            </c:if>
                                                            <c:if test="${editPage.canReadReport}">
                                                                <a href="${pageContext.request.contextPath}/report/ViewGenerateLetters?demo=${carlos:forUriComponent(editPage.demographicNo)}" target="_blank" rel="noopener"><fmt:message key="report.GenerateLetters.title"/></a>
                                                            </c:if>
                                                            <details class="record-print">
                                                                <summary>
                                                                    <i class="fa-solid fa-file-pdf" aria-hidden="true"></i>
                                                                    <fmt:message key="demographic.demographiceditdemographic.pdfAndLabels"/>
                                                                    <i class="fa-solid fa-chevron-down" aria-hidden="true"></i>
                                                                </summary>
                                                                <div class="d-flex align-items-center flex-wrap gap-1">
                                                                    <input type="button" size="110" name="Button" value="${carlos:forHtmlAttribute(pdfEnvelopeLabel)}"
                                                                           data-popup="page" data-height="400" data-width="700" data-popup-url="${carlos:forHtmlAttribute(editPage.printEnvelopeUrl)}${carlos:forUriComponent(editPage.demographicNo)}">
                                                                    <input type="button" size="110" name="Button" value="${carlos:forHtmlAttribute(pdfLabelLabel)}"
                                                                           data-popup="page" data-height="400" data-width="700" data-popup-url="${carlos:forHtmlAttribute(editPage.printLabelUrl)}${carlos:forUriComponent(editPage.demographicNo)}">
                                                                    <input type="button" size="110" name="Button" value="${carlos:forHtmlAttribute(pdfAddressLabel)}"
                                                                           data-popup="page" data-height="400" data-width="700" data-popup-url="${carlos:forHtmlAttribute(editPage.printAddressLabelUrl)}${carlos:forUriComponent(editPage.demographicNo)}">
                                                                    <input type="button" size="110" name="Button" value="${carlos:forHtmlAttribute(pdfChartLabel)}"
                                                                           data-popup="page" data-height="400" data-width="700" data-popup-url="${carlos:forHtmlAttribute(editPage.printChartLabelUrl)}${carlos:forUriComponent(editPage.demographicNo)}">
                                                                    <c:if test="${editPage.showSexualHealthLabel}">
                                                                        <input type="button" size="110" name="Button" value="${carlos:forHtmlAttribute(pdfPublicHealthLabel)}"
                                                                               data-popup="page" data-height="400" data-width="700" data-popup-url="${carlos:forHtmlAttribute(editPage.printSexHealthLabelUrl)}${carlos:forUriComponent(editPage.demographicNo)}">
                                                                    </c:if>
                                                                    <input type="button" name="Button" size="110" value="${carlos:forHtmlAttribute(printHtmlLabel)}"
                                                                           data-popup="page" data-height="600" data-width="800" data-popup-url="${carlos:forHtmlAttribute(editPage.printHtmlLabelUrl)}${carlos:forUriComponent(editPage.demographicNo)}">
                                                                    <input type="button" size="110" name="Button" value="${carlos:forHtmlAttribute(clientLabLabel)}"
                                                                           data-popup="page" data-height="400" data-width="700" data-popup-url="${carlos:forHtmlAttribute(editPage.printLabLabelUrl)}${carlos:forUriComponent(editPage.demographicNo)}">
                                                                </div>
                                                            </details>
                                                        </div>
                                                    </td>
                                                </tr>
                                            </c:if>
                                            <tr>
                                                <td class="lightPurple">
                                                    <jsp:include page="edit-view.jsp"/>
                                                    <jsp:include page="edit-form-personal.jsp"/>
                                                    <jsp:include page="edit-form-clinical.jsp"/>
                        </table>
                    </td>
                </tr>
                <tr>
                    <td class="MainTableBottomRowLeftColumn"></td>
                    <td class="MainTableBottomRowRightColumn"></td>
                </tr>
            </table>
            <dialog id="recordHistory" aria-labelledby="historyHeading">
                <h2 id="historyHeading"><fmt:message key="web.record.details.history"/></h2>
                <div aria-live="polite" aria-atomic="true" id="historyItems"></div>
                <button type="button" class="btn btn-primary"><fmt:message key="global.btnClose"/></button>
            </dialog>
            <span hidden id="historyLoading"><fmt:message key="demographic.demographiceditdemographic.msgLoading"/></span>
            <span hidden id="historyEmpty"><fmt:message key="global.none"/></span>
            <span hidden id="historyUnavailable"><fmt:message key="appointment.appointmentgrouprecords.legendUnavailable"/></span>
            <%@ include file="record-labels.jspf" %>
        </main>
        <c:if test="${editPage.waitingListEnabled}">
            <script src="${pageContext.request.contextPath}/js/demographic/waiting-list-calendar.js" integrity="sha384-oaav1VmiHJI+zI5upPkPvTvCjl9D97X7+Ibf9IGK83Rvg0CIKF4u3M/WriWXVBqh"></script>
        </c:if>
        <script src="${pageContext.request.contextPath}/js/demographic/record-calendar.js" integrity="sha384-fF5p/hXV7NGRDfEf0UP05/3oVA/W1P9hzlyMWbsSW52WivGM84ImQat2LAaSa9cN"
                data-private-consent="${requestScope.privateConsentEnabled ? 'true' : 'false'}"></script>
    </body>
</html>

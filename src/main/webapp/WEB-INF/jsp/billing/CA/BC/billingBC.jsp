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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="billing.bc.title" var="billingTitle"/>
<fmt:message key="billing.patient" var="patientBadge"/>
<fmt:message key="billing.patient.age" var="ageBadge"/>
<fmt:message key="billing.provider.assignedProvider" var="assignedProviderBadge"/>
<fmt:message key="billing.patient.encounter" var="encounterBtnLabel"/>
<fmt:message key="demographic.demographiceditdemographic.msgInvoiceList" var="invoiceListBtnLabel"/>
<fmt:message key="billing.billingform" var="billingFormLabel"/>
<fmt:message key="billing.provider.billProvider" var="billProviderLabel"/>
<fmt:message key="billing.billingtype" var="billingTypeLabel"/>
<fmt:message key="billing.servicedate" var="serviceDateLabel"/>
<fmt:message key="billing.admissiondate" var="admissionDateLabel"/>
<fmt:message key="billing.referral.doctor" var="referralDoctorLabel"/>
<fmt:message key="billing.referral.type" var="referralTypeLabel"/>
<fmt:message key="billing.service.otherservice" var="otherServiceLabel"/>
<fmt:message key="billing.service.unit" var="serviceUnitLabel"/>
<fmt:message key="billing.diagnostic.code" var="diagnosticCodeLabel"/>
<fmt:message key="billing.service.desc" var="serviceDescLabel"/>
<fmt:message key="billing.service.fee" var="serviceFeeLabel"/>
<fmt:message key="global.javascript.calendar" var="calendarLang"/>
<c:set var="bcForm" value="${billingBcForm}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><carlos:encode value="${billingTitle}"/></title>
    <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
    <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css" media="all"/>
    <carlos:stylesheet href="/share/calendar/calendar.css" media="all" title="win2k-cold-1"/>
    <carlos:stylesheet href="/library/flatpickr/flatpickr.min.css" media="all"/>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css" media="all"/>
    <%-- Required so referral, fee, diagnostic search and clock buttons show Font Awesome glyphs (#6945). --%>
    <carlos:stylesheet href="/css/fontawesome-all.min.css" media="all"/>
    <carlos:stylesheet href="/css/billing/CA/BC/billingBC.css" media="all"/>

    <carlos:script src="/library/flatpickr/flatpickr.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/share/calendar/calendar.js" defer="defer"/>
    <c:choose>
        <c:when test="${calendarLang == 'calendar-fr.js'}">
            <carlos:script src="/share/calendar/lang/calendar-fr.js" defer="defer"/>
        </c:when>
        <c:when test="${calendarLang == 'calendar-es.js'}">
            <carlos:script src="/share/calendar/lang/calendar-es.js" defer="defer"/>
        </c:when>
        <c:when test="${calendarLang == 'calendar-pl.js'}">
            <carlos:script src="/share/calendar/lang/calendar-pl.js" defer="defer"/>
        </c:when>
        <c:when test="${calendarLang == 'calendar-pt.js'}">
            <carlos:script src="/share/calendar/lang/calendar-pt.js" defer="defer"/>
        </c:when>
        <c:otherwise>
            <carlos:script src="/share/calendar/lang/calendar-en.js" defer="defer"/>
        </c:otherwise>
    </c:choose>
    <carlos:script src="/share/calendar/calendar-setup.js" defer="defer"/>
    <carlos:script src="/share/javascript/Oscar.js" defer="defer"/>
    <carlos:script src="/share/javascript/carlos-tooltip.js" defer="defer"/>
    <carlos:script src="/js/dxJSONCodeSearch.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery.validate-1.21.0.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/BC/billingBC.js" defer="defer"/>
</head>

<body class="carlos-bc-billing-body">
<div id="page-header"
     data-start="billing.bc.form"
     data-ctx="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"
     data-patient-no="${carlos:forHtmlAttribute(bcForm.patientNo)}"
     data-appt-no="${carlos:forHtmlAttribute(bcForm.apptNo)}"
     data-appt-provider-no="${carlos:forHtmlAttribute(bcForm.apptProviderNo)}"
     data-wcb-query="${carlos:forHtmlAttribute(bcForm.wcbQuery)}"
     data-new-wcb-claim="${carlos:forHtmlAttribute(bcForm.newWcbClaim)}"
     data-show-dx-reference="${carlos:forHtmlAttribute(bcForm.showDxReference)}"
     data-assoc-codes="${carlos:forHtmlAttribute(bcForm.jsAssocCodesJson)}"
     data-tray-assoc-codes="${carlos:forHtmlAttribute(bcForm.trayAssocCodesJson)}">
    <div class="icon-container">
        <img alt="CARLOS EMR" src="${pageContext.request.contextPath}/images/oscar_logo_small.png" width="19px">
    </div>
    <h3><carlos:encode value="${billingTitle}"/></h3>
    <span class="badge bg-primary"><carlos:encode value="${patientBadge}"/></span>
    <label class="label-text"><carlos:encode value="${bcForm.patientLastName}"/>, <carlos:encode value="${bcForm.patientFirstName}"/></label>

    <span class="badge bg-primary"><carlos:encode value="${ageBadge}"/></span>
    <label class="label-text"><carlos:encode value="${bcForm.patientAge}"/></label>

    <span class="badge bg-primary" title="Most Responsible Provider"><carlos:encode value="${assignedProviderBadge}"/></span>
    <label class="label-text"><carlos:encode value="${bcForm.assignedProviderName}"/></label>

    <c:if test="${bcForm.canViewEChart}">
        <button type="button" class="btn btn-link" title="View this patient's Electronic Chart"
                data-on-click="billing.bc.openPopup"
                data-height="710"
                data-width="1024"
                data-window="encounter"
                data-url="${carlos:forHtmlAttribute(bcForm.encounterUrl)}">
            <carlos:encode value="${encounterBtnLabel}"/>
        </button>
    </c:if>

    <button type="button" class="btn btn-link" title="View previous invoices for this patient"
            data-on-click="billing.bc.openPopup"
            data-height="800"
            data-width="1000"
            data-window="InvoiceList"
            data-url="${carlos:forHtmlAttribute(bcForm.invoiceListUrl)}">
        <carlos:encode value="${invoiceListBtnLabel}"/>
    </button>
</div>
<div class="wrapper">
    <div class="container-fluid">
        <c:if test="${not empty actionErrors}">
            <div class="action-errors">
                <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
            </div>
        </c:if>

        <c:if test="${not empty WCBFormNeeds}">
            <div>
                WCB Form needs:
                <ul>
                    <c:forEach var="wcbNeedKey" items="${WCBFormNeeds}">
                        <fmt:message key="${wcbNeedKey}" var="wcbNeedText"/>
                        <li><carlos:encode value="${wcbNeedText}"/></li>
                    </c:forEach>
                </ul>
            </div>
        </c:if>

        <form name="BillingCreateBillingForm" id="bcBillingForm" class="d-flex flex-wrap align-items-center gap-2" method="post"
              action="${pageContext.request.contextPath}/billing/CA/BC/CreateBilling">

            <input autocomplete="false" name="hidden" type="text" class="carlos-bc-hidden">
            <input type="hidden" name="fromBilling" value="">
            <%-- This window's own bill (BcBillStaging); review and save read exactly this bill (issue #4673). --%>
            <input type="hidden" name="billKey" value="${carlos:forHtmlAttribute(bcForm.billKey)}">

            <table>
                <tr>
                    <td>
                        <div id="billingPatientInfoWrapper">
                            <table class="tool-bar" id="billingPatientInfo">
                                <tr>
                                    <td>
                                        <div class="mb-3">
                                            <label for="selectBillingForm"><carlos:encode value="${billingFormLabel}"/></label>
                                            <select class="form-select" id="selectBillingForm" name="billForm">
                                                <c:forEach var="formOption" items="${bcForm.billForms}">
                                                    <option value="${carlos:forHtmlAttribute(formOption.code)}" ${formOption.selected ? 'selected' : ''}>
                                                        <carlos:encode value="${formOption.description}"/>
                                                    </option>
                                                </c:forEach>
                                            </select>
                                        </div>
                                    </td>
                                    <td>
                                        <div class="mb-3">
                                            <label for="xml_provider"><carlos:encode value="${billProviderLabel}"/></label>
                                            <select id="xml_provider" class="form-select" name="xml_provider">
                                                <option value="">Select Provider</option>
                                                <c:forEach var="physician" items="${bcForm.physicians}">
                                                    <option value="${carlos:forHtmlAttribute(physician.providerNo)}" ${physician.selected ? 'selected' : ''}>
                                                        <carlos:encode value="${physician.providerName}"/>
                                                    </option>
                                                </c:forEach>
                                            </select>
                                        </div>
                                    </td>
                                    <td>
                                        <div class="mb-3">
                                            <label for="xml_billtype"><carlos:encode value="${billingTypeLabel}"/></label>
                                            <select class="form-select" id="xml_billtype"
                                                    name="xml_billtype" data-carry="${carlos:forHtmlAttribute(bcForm.carryBillType)}">
                                                <option value="MSP" ${bcForm.billType eq 'MSP' ? 'selected' : ''}>Bill MSP</option>
                                                <option value="WCB" ${bcForm.billType eq 'WCB' ? 'selected' : ''}>Bill WCB</option>
                                                <option value="ICBC" ${bcForm.billType eq 'ICBC' ? 'selected' : ''}>Bill ICBC</option>
                                                <option value="Pri" ${bcForm.billType eq 'Pri' ? 'selected' : ''}>Private</option>
                                                <option value="DONOTBILL" ${bcForm.billType eq 'DONOTBILL' ? 'selected' : ''}>Do Not Bill</option>
                                            </select>
                                        </div>
                                    </td>
                                    <td>
                                        <div class="mb-3">
                                            <label for="xml_location">Clarification Code</label>
                                            <select class="form-select" id="xml_location" name="xml_location">
                                                <c:forEach var="loc" items="${bcForm.locations}">
                                                    <option value="${carlos:forHtmlAttribute(loc.value)}" ${loc.selected ? 'selected' : ''}>
                                                        <carlos:encode value="${loc.description}"/>
                                                    </option>
                                                </c:forEach>
                                            </select>
                                        </div>
                                    </td>
                                    <td>
                                        <div class="mb-3">
                                            <label for="xml_visittype">Service Location</label>
                                            <select class="form-select" id="xml_visittype" name="xml_visittype">
                                                <c:forEach var="visit" items="${bcForm.visits}">
                                                    <option value="${carlos:forHtmlAttribute(visit.visitType)}" ${visit.selected ? 'selected' : ''}>
                                                        <carlos:encode value="${visit.description}"/>
                                                    </option>
                                                </c:forEach>
                                            </select>
                                        </div>
                                    </td>
                                </tr>
                            </table>
                        </div>
                    </td>
                </tr>
                <tr>
                    <td>
                        <table class="tool-bar">
                            <tr>
                                <td>
                                    <div class="mb-3">
                                        <a href="#" id="hlSDate" data-on-click="billing.bc.noop">
                                            <label for="xml_appointment_date"><carlos:encode value="${serviceDateLabel}"/></label>
                                        </a>
                                        <input type="text" class="form-control carlos-bc-date-input"
                                               name="xml_appointment_date" size="10" readonly="readonly"
                                               id="xml_appointment_date" value="${carlos:forHtmlAttribute(bcForm.serviceDate)}"/>
                                    </div>
                                </td>
                                <td>
                                    <div class="mb-3">
                                        <a href="#" id="serviceToDate" data-on-click="billing.bc.noop">
                                            <label for="service_to_date">To Date</label>
                                        </a>
                                        <input type="text" class="form-control" name="service_to_date" size="2"
                                               maxlength="2" id="service_to_date"/>
                                    </div>
                                </td>
                                <td>
                                    <div class="mb-3">
                                        <label for="afterHours">After Hours</label>
                                        <select class="form-select" name="afterHours" id="afterHours">
                                            <option value="0">No</option>
                                            <option value="E">Evening</option>
                                            <option value="N">Night</option>
                                            <option value="W">Weekend</option>
                                        </select>
                                    </div>
                                </td>
                                <td title="(HHMM 24hr):">
                                    <div class="mb-3">
                                        <label for="timeCall">Time Call</label>
                                        <input type="text" class="form-control" name="timeCall" id="timeCall"/>
                                    </div>
                                </td>
                                <td>
                                    <div class="mb-3">
                                        <label for="serviceStartTime">Start</label>
                                        <div class="input-group date datetimepicker">
                                            <input type="text" id="serviceStartTime" class="form-control" data-input="data-input"/>
                                            <input type="hidden" id="xml_starttime_hr" name="xml_starttime_hr"/>
                                            <input type="hidden" id="xml_starttime_min" name="xml_starttime_min"/>
                                            <span class="input-group-text">
                                                <span class="fa-solid fa-clock"></span>
                                            </span>
                                        </div>
                                    </div>
                                </td>
                                <td>
                                    <div class="mb-3">
                                        <label for="serviceEndTime">End</label>
                                        <div class="input-group date datetimepicker">
                                            <input type="text" id="serviceEndTime" class="form-control" data-input="data-input"/>
                                            <input type="hidden" id="xml_endtime_hr" name="xml_endtime_hr"/>
                                            <input type="hidden" id="xml_endtime_min" name="xml_endtime_min"/>
                                            <span class="input-group-text">
                                                <span class="fa-solid fa-clock"></span>
                                            </span>
                                        </div>
                                    </div>
                                </td>
                                <td>
                                    <div class="mb-3">
                                        <label for="dependent">Dependent</label>
                                        <select class="form-select" name="dependent" id="dependent">
                                            <option value="00">No</option>
                                            <option value="66" ${bcForm.dependent eq '66' ? 'selected' : ''}>Yes</option>
                                        </select>
                                    </div>
                                </td>
                                <td title="Submission Code">
                                    <div class="mb-3">
                                        <label for="submissionCode">Sub Code</label>
                                        <select class="form-select" name="submissionCode" id="submissionCode">
                                            <option value="0">O - Normal</option>
                                            <option value="D">D - Duplicate</option>
                                            <option value="E">E - Debit</option>
                                            <option value="C">C - Subscriber Coverage</option>
                                            <option value="R">R - Resubmitted</option>
                                            <option value="I">I - ICBC Claim &gt; 90 Days</option>
                                            <option value="A">A - Requested Preapproval</option>
                                            <option value="W">W - WCB Rejected Claim</option>
                                            <option value="X">X - Resubmitting Refused / Partially Paid Claim</option>
                                        </select>
                                    </div>
                                </td>
                                <td>
                                    <div class="mb-3">
                                        <label for="xml_encounter">Payment Method</label>
                                        <select class="form-select" id="xml_encounter" name="xml_encounter">
                                            <c:forEach items="${bcForm.paymentMethods}" var="paymentMethod">
                                                <option value="${carlos:forHtmlAttribute(paymentMethod.id)}" ${paymentMethod.selected ? 'selected' : ''}>
                                                    <carlos:encode value="${paymentMethod.label}"/>
                                                </option>
                                            </c:forEach>
                                        </select>
                                    </div>
                                </td>
                                <td>
                                    <div class="mb-3">
                                        <label for="facilityNum">BCP Facility</label>
                                        <input type="text" class="form-control" name="facilityNum"
                                               id="facilityNum" size="5" maxlength="5"/>
                                    </div>
                                </td>
                                <td class="carlos-bc-hidden">
                                    <div class="mb-3">
                                        <label for="facilitySubNum">Sub Facility</label>
                                        <input type="text" class="form-control" name="facilitySubNum"
                                               id="facilitySubNum" size="5" maxlength="5"/>
                                    </div>
                                </td>
                            </tr>
                        </table>
                    </td>
                </tr>
                <tr>
                    <td>
                        <div class="carlos-bc-hidden">
                            <table class="tool-bar">
                                <tr>
                                    <td>
                                        <carlos:encode value="${admissionDateLabel}"/>
                                        <div class="mb-3">
                                            <div class="input-group text">
                                                <input type="text" name="xml_vdate" readonly="readonly" value="" size="10"
                                                       id="xml_vdate"/>
                                                <a id="hlADate">
                                                    <img title="Calendar"
                                                         src="${pageContext.request.contextPath}/images/cal.gif"
                                                         alt="Calendar" border="0"/>
                                                </a>
                                            </div>
                                        </div>
                                    </td>
                                </tr>
                            </table>
                        </div>

                        <div id="ICBC">
                            <table class="tool-bar">
                                <tr>
                                    <td>
                                        <div class="mb-3">
                                            <label for="icbc_claim_no">ICBC Claim No</label>
                                            <input type="text" class="form-control" name="icbc_claim_no"
                                                   id="icbc_claim_no" maxlength="8"/>
                                        </div>
                                        <div class="mb-3">
                                            <label for="mva_claim_code">MVA?</label>
                                            <select class="form-select" name="mva_claim_code" id="mva_claim_code">
                                                <option value="N">No</option>
                                                <option value="Y">Yes</option>
                                            </select>
                                        </div>
                                    </td>
                                </tr>
                            </table>
                        </div>
                    </td>
                </tr>
                <tr>
                    <td class="carlos-bc-tools-row">
                        <div class="tool-table table-responsive carlos-bc-panel-25">
                            <table class="table table-sm table-borderless">
                                <tr>
                                    <td>
                                        <table class="table table-sm table-borderless">
                                            <tr>
                                                <td><label><carlos:encode value="${referralDoctorLabel}"/></label></td>
                                                <td><label><carlos:encode value="${referralTypeLabel}"/></label></td>
                                            </tr>
                                            <tr>
                                                <td>
                                                    <div class="input-group">
                                                        <input type="text" class="form-control" name="xml_refer1"
                                                               value="${carlos:forHtmlAttribute(bcForm.refer1)}"
                                                               data-on-keypress="billing.bc.referKeyPress"
                                                               data-field-name="xml_refer1"/>
                                                        <button type="button" class="btn btn-primary"
                                                                data-on-click="billing.bc.referSearch"
                                                                data-field-name="xml_refer1">
                                                            <span class="fa-solid fa-magnifying-glass"></span>
                                                        </button>
                                                    </div>
                                                </td>
                                                <td>
                                                    <select class="form-select" name="refertype1">
                                                        <option value="">Select Type</option>
                                                        <option value="T" ${bcForm.referType1 eq 'T' ? 'selected' : ''}>Refer To</option>
                                                        <option value="B" ${bcForm.referType1 eq 'B' ? 'selected' : ''}>Refer By</option>
                                                    </select>
                                                </td>
                                            </tr>
                                            <tr>
                                                <td>
                                                    <div class="input-group">
                                                        <input type="text" class="form-control" name="xml_refer2"
                                                               data-on-keypress="billing.bc.referKeyPress"
                                                               data-field-name="xml_refer2"/>
                                                        <button type="button" class="btn btn-primary"
                                                                data-on-click="billing.bc.referSearch"
                                                                data-field-name="xml_refer2">
                                                            <span class="fa-solid fa-magnifying-glass"></span>
                                                        </button>
                                                    </div>
                                                </td>
                                                <td>
                                                    <select class="form-select" name="refertype2">
                                                        <option value="">Select Type</option>
                                                        <option value="T" ${bcForm.referType2 eq 'T' ? 'selected' : ''}>Refer To</option>
                                                        <option value="B" ${bcForm.referType2 eq 'B' ? 'selected' : ''}>Refer By</option>
                                                    </select>
                                                </td>
                                            </tr>
                                        </table>
                                    </td>
                                </tr>
                                <tr>
                                    <td>
                                        <table class="table table-sm table-borderless carlos-bc-recent-referrals">
                                            <tr>
                                                <td>
                                                    <table class="table table-sm table-borderless">
                                                        <tr>
                                                            <td colspan="2">Recent Referral Doctors</td>
                                                        </tr>
                                                        <c:choose>
                                                            <c:when test="${not empty bcForm.recentReferralDoctors}">
                                                                <c:forEach var="refDoc" items="${bcForm.recentReferralDoctors}" varStatus="refStatus">
                                                                    <tr class="${refStatus.index % 2 == 0 ? 'carlos-bc-ref-odd' : 'carlos-bc-ref-even'}">
                                                                        <td>
                                                                            <a href="#" class="referral-doctor"
                                                                               data-on-click="billing.bc.pickReferralDoctor"
                                                                               data-num="${carlos:forHtmlAttribute(refDoc.number)}"
                                                                               data-doc="${carlos:forHtmlAttribute(refDoc.name)}"><carlos:encode value="${refDoc.number}"/></a>
                                                                        </td>
                                                                        <td><carlos:encode value="${refDoc.name}"/></td>
                                                                    </tr>
                                                                </c:forEach>
                                                            </c:when>
                                                            <c:otherwise>
                                                                <tr>
                                                                    <td></td>
                                                                    <td>none</td>
                                                                </tr>
                                                            </c:otherwise>
                                                        </c:choose>
                                                    </table>
                                                </td>
                                                <td>
                                                    <table class="table table-sm table-borderless">
                                                        <tr>
                                                            <td class="carlos-bc-master-ref-header" colspan="2">Referral Doctor on Master Record</td>
                                                        </tr>
                                                        <tr>
                                                            <td>
                                                                <a href="#"
                                                                   title="Populate referral doctor from master record"
                                                                   class="referral-doctor"
                                                                   data-on-click="billing.bc.pickReferralDoctor"
                                                                   data-num="${carlos:forHtmlAttribute(bcForm.masterReferralDoctorNumber)}"
                                                                   data-doc="${carlos:forHtmlAttribute(bcForm.masterReferralDoctorName)}"><carlos:encode value="${bcForm.masterReferralDoctorNumber}"/></a>
                                                            </td>
                                                            <td><carlos:encode value="${bcForm.masterReferralDoctorName}"/></td>
                                                        </tr>
                                                    </table>
                                                </td>
                                            </tr>
                                        </table>
                                    </td>
                                </tr>
                            </table>
                        </div>

                        <div class="tool-table table-responsive carlos-bc-panel-25">
                            <table class="table table-sm table-borderless">
                                <tr>
                                    <td><label><carlos:encode value="${otherServiceLabel}"/></label></td>
                                    <td><label><carlos:encode value="${serviceUnitLabel}"/></label></td>
                                </tr>
                                <tr>
                                    <td>
                                        <div class="input-group">
                                            <span class="input-group-text">1</span>
                                            <input type="text" class="form-control" name="xml_other1"
                                                   value="${carlos:forHtmlAttribute(bcForm.other1)}"
                                                   data-on-input="billing.bc.clearFavouriteMeta"
                                                   data-on-blur="billing.bc.checkSelectedCodes"
                                                   data-on-keypress="billing.bc.otherKeyPress"/>
                                            <button type="button" class="btn btn-primary" title="Search code"
                                                    data-on-click="billing.bc.otherSearch">
                                                <span class="fa-solid fa-magnifying-glass"></span>
                                            </button>
                                        </div>
                                    </td>
                                    <td class="carlos-bc-unit-col">
                                        <div class="input-group">
                                            <input type="text" class="form-control" name="xml_other1_unit" size="6"
                                                   maxlength="6" id="xml_other1_unit"/>
                                            <span class="input-group-btn">
                                                <button type="button" class="btn btn-primary" value=".5"
                                                        data-on-click="billing.bc.setHalfUnit"
                                                        data-target="xml_other1_unit">.5</button>
                                            </span>
                                        </div>
                                    </td>
                                </tr>
                                <tr>
                                    <td>
                                        <div class="input-group">
                                            <span class="input-group-text">2</span>
                                            <input type="text" class="form-control" name="xml_other2"
                                                   value="${carlos:forHtmlAttribute(bcForm.other2)}"
                                                   data-on-input="billing.bc.clearFavouriteMeta"
                                                   data-on-blur="billing.bc.checkSelectedCodes"
                                                   data-on-keypress="billing.bc.otherKeyPress"/>
                                            <button type="button" class="btn btn-primary" title="Search code"
                                                    data-on-click="billing.bc.otherSearch">
                                                <span class="fa-solid fa-magnifying-glass"></span>
                                            </button>
                                        </div>
                                    </td>
                                    <td>
                                        <div class="input-group">
                                            <input type="text" class="form-control" name="xml_other2_unit" size="6"
                                                   maxlength="6" id="xml_other2_unit"/>
                                            <span class="input-group-btn">
                                                <button type="button" class="btn btn-primary" value=".5"
                                                        data-on-click="billing.bc.setHalfUnit"
                                                        data-target="xml_other2_unit">.5</button>
                                            </span>
                                        </div>
                                    </td>
                                </tr>
                                <tr>
                                    <td>
                                        <div class="input-group">
                                            <span class="input-group-text">3</span>
                                            <input type="text" class="form-control" name="xml_other3"
                                                   data-on-input="billing.bc.clearFavouriteMeta"
                                                   data-on-blur="billing.bc.checkSelectedCodes"
                                                   data-on-keypress="billing.bc.otherKeyPress"/>
                                            <button type="button" class="btn btn-primary" title="Search code"
                                                    data-on-click="billing.bc.otherSearch">
                                                <span class="fa-solid fa-magnifying-glass"></span>
                                            </button>
                                        </div>
                                    </td>
                                    <td>
                                        <div class="input-group">
                                            <input type="text" class="form-control" name="xml_other3_unit"
                                                   id="xml_other3_unit"/>
                                            <span class="input-group-btn">
                                                <button type="button" class="btn btn-primary" value=".5"
                                                        data-on-click="billing.bc.setHalfUnit"
                                                        data-target="xml_other3_unit">.5</button>
                                            </span>
                                        </div>
                                    </td>
                                </tr>
                            </table>
                        </div>

                        <div class="tool-table table-responsive carlos-bc-panel-15">
                            <table class="table table-sm table-borderless">
                                <tr>
                                    <td class="carlos-bc-dx-col">
                                        <div class="input-group">
                                            <c:choose>
                                                <c:when test="${bcForm.icd10Available}">
                                                    <span class="input-group-text">
                                                        <carlos:encode value="${diagnosticCodeLabel}"/>
                                                    </span>
                                                    <select class="form-select carlos-bc-coding-select"
                                                            name="dxCodeSystem" id="codingSystem">
                                                        <c:if test="${bcForm.showMspDxSystem}">
                                                            <option value="msp" selected>MSP Dx</option>
                                                        </c:if>
                                                        <c:forEach var="codeSystem" items="${bcForm.codingSystems}">
                                                            <option value="${carlos:forHtmlAttribute(codeSystem)}">
                                                                <carlos:encode value="${codeSystem}"/>
                                                            </option>
                                                        </c:forEach>
                                                    </select>
                                                </c:when>
                                                <c:otherwise>
                                                    <input type="hidden" id="codingSystem" value="msp"/>
                                                    <label><carlos:encode value="${diagnosticCodeLabel}"/></label>
                                                </c:otherwise>
                                            </c:choose>
                                        </div>
                                    </td>
                                </tr>
                                <tr>
                                    <td>
                                        <div class="input-group">
                                            <span class="input-group-text">1</span>
                                            <input type="text" class="form-control jsonDxSearchInput"
                                                   id="jsonDxSearchInput-1" name="xml_diagnostic_detail1"
                                                   value="${carlos:forHtmlAttribute(bcForm.dx1)}"/>
                                            <button type="button" title="Search diagnostic code"
                                                    class="btn btn-primary jsonDxSearchButton" value="jsonDxSearchInput-1">
                                                <span class="fa-solid fa-magnifying-glass"></span>
                                            </button>
                                        </div>
                                    </td>
                                </tr>
                                <tr>
                                    <td>
                                        <div class="input-group">
                                            <span class="input-group-text">2</span>
                                            <input type="text" class="form-control jsonDxSearchInput"
                                                   id="jsonDxSearchInput-2" name="xml_diagnostic_detail2"/>
                                            <button type="button" title="Search Dx Description"
                                                    class="btn btn-primary jsonDxSearchButton" value="jsonDxSearchInput-2">
                                                <span class="fa-solid fa-magnifying-glass"></span>
                                            </button>
                                        </div>
                                    </td>
                                </tr>
                                <tr>
                                    <td>
                                        <div class="input-group">
                                            <span class="input-group-text">3</span>
                                            <input type="text" class="form-control jsonDxSearchInput"
                                                   id="jsonDxSearchInput-3" name="xml_diagnostic_detail3"/>
                                            <button type="button" title="Search Dx Description"
                                                    class="btn btn-primary jsonDxSearchButton" value="jsonDxSearchInput-3">
                                                <span class="fa-solid fa-magnifying-glass"></span>
                                            </button>
                                        </div>
                                    </td>
                                </tr>
                            </table>
                        </div>

                        <div class="tool-table table-responsive carlos-bc-panel-10">
                            <label for="DX_REFERENCE">Recent Dx codes</label>
                            <div id="DX_REFERENCE"></div>
                        </div>

                        <div class="tool-table table-responsive carlos-bc-panel-25">
                            <table class="table table-sm table-borderless carlos-bc-full-height">
                                <tr>
                                    <td>
                                        <label for="shortClaimNote">Short Claim Note</label>
                                        <input type="text" id="shortClaimNote" class="form-control"
                                               name="shortClaimNote"/>
                                    </td>
                                </tr>
                                <tr>
                                    <td align="left" colspan="2">
                                        <select class="form-select" name="correspondenceCode"
                                                data-on-change="billing.bc.correspondenceChange">
                                            <option value="0">No Correspondence</option>
                                            <option value="N" ${bcForm.correspondenceCode eq 'N' ? 'selected' : ''}>Electronic Correspondence</option>
                                            <option value="C" ${bcForm.correspondenceCode eq 'C' ? 'selected' : ''}>Paper Correspondence</option>
                                            <option value="B" ${bcForm.correspondenceCode eq 'B' ? 'selected' : ''}>Both</option>
                                        </select>
                                    </td>
                                </tr>
                                <tr>
                                    <td>
                                        <div id="CORRESPONDENCENOTE" class="carlos-bc-hidden">
                                            <textarea class="form-control notes-box" name="notes"
                                                      data-on-keyup="billing.bc.checkTextLimit"
                                                      data-max="400"></textarea>
                                            <small>400 characters max.</small>
                                        </div>
                                        <div>
                                            <div>
                                                <label for="billing-notes-box">Billing Notes
                                                    <small>(Internal use. Not sent to MSP)</small></label>
                                            </div>
                                            <textarea class="form-control notes-box" id="billing-notes-box" name="messageNotes"></textarea>
                                        </div>
                                    </td>
                                </tr>
                                <tr>
                                    <td class="carlos-bc-bottom-cell">
                                        <div class="row float-end">
                                            <div id="ignoreWarningsButton">
                                                <div class="form-check" title="Check to ignore validation warnings">
                                                    <input type="checkbox" class="form-check-input" name="ignoreWarn" id="ignoreWarn"/>
                                                    <label class="form-check-label" for="ignoreWarn">Ignore Warnings</label>
                                                </div>
                                            </div>
                                            <div id="buttonRow" class="button-bar">
                                                <input class="btn btn-md btn-primary" type="submit" name="Submit"
                                                       value="Continue">
                                                <input class="btn btn-md btn-danger" type="button" name="Button"
                                                       value="Cancel" data-on-click="close-window">
                                            </div>
                                        </div>
                                    </td>
                                </tr>
                            </table>
                        </div>
                    </td>
                </tr>
                <tr>
                    <td>
                        <div id="bcBillingError"></div>
                    </td>
                </tr>
                <tr>
                    <td>
                        <div id="billingFormTableWrapper">
                            <table id="billingFormTable" data-day="${carlos:forHtmlAttribute(bcForm.feeDay)}" data-private-bill="${carlos:forHtmlAttribute(bcForm.privateBill)}">
                                <tr>
                                    <td class="carlos-bc-service-col">
                                        <table class="table table-sm serviceCodesTable">
                                            <tr class="carlos-bc-header-row">
                                                <td width="25%"><div align="left"><label><carlos:encode value="${bcForm.group1Header}"/></label></div></td>
                                                <td width="61%" class="carlos-bc-header-row"><label><carlos:encode value="${serviceDescLabel}"/></label></td>
                                                <td width="14%"><div align="right"><label>&dollar;<carlos:encode value="${serviceFeeLabel}"/></label></div></td>
                                            </tr>
                                            <c:forEach var="item" items="${bcForm.group1Services}">
                                                <tr>
                                                    <td width="25%" valign="middle">
                                                        <div class="form-check"><label class="form-check-label">
                                                            <input type="checkbox" class="form-check-input" name="service"
                                                                   value="${carlos:forHtmlAttribute(item.code)}"
                                                                   data-on-click="billing.bc.toggleService"/>
                                                            <carlos:encode value="${item.code}"/>
                                                        </label></div>
                                                    </td>
                                                    <td width="61%"><carlos:encode value="${item.description}"/></td>
                                                    <td width="14%"><div align="right"><carlos:encode value="${item.price}"/></div></td>
                                                </tr>
                                            </c:forEach>
                                        </table>
                                    </td>
                                    <td valign="top" class="carlos-bc-service-col">
                                        <table class="table table-sm serviceCodesTable">
                                            <tr class="carlos-bc-header-row">
                                                <td width="21%"><label><carlos:encode value="${bcForm.group2Header}"/></label></td>
                                                <td width="60%" class="carlos-bc-header-row"><label><carlos:encode value="${serviceDescLabel}"/></label></td>
                                                <td width="19%" align="right"><label>&dollar;<carlos:encode value="${serviceFeeLabel}"/></label></td>
                                            </tr>
                                            <c:forEach var="item" items="${bcForm.group2Services}">
                                                <tr>
                                                    <td width="25%">
                                                        <div class="form-check"><label class="form-check-label">
                                                            <input type="checkbox" class="form-check-input" name="service"
                                                                   value="${carlos:forHtmlAttribute(item.code)}"
                                                                   data-on-click="billing.bc.toggleService"/>
                                                            <carlos:encode value="${item.code}"/>
                                                        </label></div>
                                                    </td>
                                                    <td width="61%"><carlos:encode value="${item.description}"/></td>
                                                    <td width="14%"><div align="right"><carlos:encode value="${item.price}"/></div></td>
                                                </tr>
                                            </c:forEach>
                                        </table>
                                    </td>
                                    <td valign="top" class="carlos-bc-service-col">
                                        <table class="table table-sm serviceCodesTable">
                                            <tr class="carlos-bc-header-row">
                                                <td width="25%" align="left" valign="middle"><label><carlos:encode value="${bcForm.group3Header}"/></label></td>
                                                <td width="61%" class="carlos-bc-header-row"><label><carlos:encode value="${serviceDescLabel}"/></label></td>
                                                <td width="14%" align="right"><label>&dollar;<carlos:encode value="${serviceFeeLabel}"/></label></td>
                                            </tr>
                                            <c:forEach var="item" items="${bcForm.group3Services}">
                                                <tr>
                                                    <td width="25%">
                                                        <div class="form-check"><label class="form-check-label">
                                                            <input type="checkbox" class="form-check-input" name="service"
                                                                   value="${carlos:forHtmlAttribute(item.code)}"
                                                                   data-on-click="billing.bc.toggleService"/>
                                                            <carlos:encode value="${item.code}"/>
                                                        </label></div>
                                                    </td>
                                                    <td width="61%"><carlos:encode value="${item.description}"/></td>
                                                    <td width="14%" align="right"><carlos:encode value="${item.price}"/></td>
                                                </tr>
                                            </c:forEach>
                                        </table>
                                    </td>
                                </tr>
                            </table>
                        </div>
                    </td>
                </tr>
            </table>

            <div class="container-fluid">
                <div id="wcbForms"></div>
            </div>
        </form>
    </div>
</div>
</body>
</html>

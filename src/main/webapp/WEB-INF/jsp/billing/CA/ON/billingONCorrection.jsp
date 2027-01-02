<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.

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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  Purpose: Look up and correct existing Ontario billing claims.
  Features: invoice/claim lookup, service and status edits, Rebill, Settle and Reprint actions.
  Parameters: correctionModel request attribute supplies the claim and lookup/save feedback;
    billing_no or claim_no selects a bill; admin/adminSubmit presence preserves Administration navigation.
  @since 2026-07-07
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="billing.billingCorrection.title"/></title>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/library/flatpickr/flatpickr.min.css"/>
        <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
        <carlos:script src="/library/flatpickr/flatpickr.min.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/billing/CA/ON/billingONCorrection.js" defer="defer"/>
    </head>

    <body>

    <h3><fmt:message key="admin.admin.btnBillingCorrection"/></h3>

    <div class="container-fluid"
         data-start="billing.correction"
         data-context-path="${pageContext.request.contextPath}"
         data-due-date-available="${correctionModel.dueDateAvailable ? 'true' : 'false'}"
         data-bill-provider="${carlos:forHtmlAttribute(correctionModel.billProvider)}">

        <c:if test="${not empty correctionModel.requestParamEchoes['adminSubmit']}">
        <div class="alert alert-success" id="alert_message">
            <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
            <strong>Success! </strong> Your entry was saved!
        </div>
        </c:if>

        <c:if test="${correctionModel.billNoErr}">
        <div class="alert alert-danger" id="alert_message">
            <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
            <strong>Error! </strong> Invoice number does not exist!
        </div>
        </c:if>

        <%-- Banners for the demoLoadError / raLookupError flags set by
             BillingOnCorrectionViewModelAssembler.loadBillRecord. Without these,
             the operator might mistake an empty patient context or empty
             claimNo for authoritative data. --%>
        <c:if test="${correctionModel.demoLoadError}">
        <div class="alert alert-warning" role="alert">
            <strong>Warning:</strong> The patient demographic could not be
            loaded for this bill. Patient name, DOB, sex, HIN, and roster
            status are unavailable below &mdash; do <em>not</em> rely on the empty
            fields as authoritative. The system administrator has been
            notified via the server log; please retry shortly.
        </div>
        </c:if>
        <c:if test="${correctionModel.raLookupError}">
        <div class="alert alert-warning" role="alert">
            <strong>Warning:</strong> The OHIP RA claim number lookup failed
            for this bill. The claim number field below may be empty &mdash;
            cross-reference with ministry remittance is unavailable until
            the lookup is restored. The system administrator has been
            notified via the server log.
        </div>
        </c:if>
        <c:if test="${correctionModel.visitDateInvalid}">
        <div class="alert alert-warning" role="alert">
            <strong>Warning:</strong> The stored admission date for this bill
            could not be parsed; the visit-date field has been left empty.
            Re-enter the correct value before submitting to avoid persisting
            a blank admission_date.
        </div>
        </c:if>

        <div class="row card card-body bg-body-tertiary">
            <c:if test="${not empty correctionModel.createTimestamp}">
            <fmt:message key="billing.billingCorrection.msgLastUpdate"/>: <carlos:encode value="${correctionModel.createTimestamp}" context="html"/>
            </c:if>

            <c:set var="adminContext" value="${correctionModel.requestParamEchoes.containsKey('admin') or correctionModel.requestParamEchoes.containsKey('adminSubmit')}"/>
            <c:set var="__formAction" value="${pageContext.request.contextPath}/billing/CA/ON/BillingONCorrection"/>
            <form name="form1" method="get"
                  action="${carlos:forHtmlAttribute(__formAction)}">
                <c:if test="${adminContext}">
                    <input type="hidden" name="admin" value="true"/>
                </c:if>
                <input type="hidden" id="billTotal" value="${carlos:forHtmlAttribute(correctionModel.billTotal)}"/>

                <div class="col-md-2">
                    <a href="#" data-on-click="billing.correction.openInvoice"
                       data-billing-no="${carlos:forHtmlAttribute(correctionModel.billingNo)}"
                       data-bill-no-err="${correctionModel.billNoErr ? 'true' : 'false'}"><fmt:message key="billing.billingCorrection.formInvoiceNo"/></a><br>
                    <label for="billing_no" class="visually-hidden"><fmt:message key="billing.billingCorrection.formInvoiceNo"/></label>
                    <input type="text" id="billing_no" name="billing_no" value="${carlos:forHtmlAttribute(correctionModel.billingNo)}" class="col-md-2">
                </div>

                <div class="col-md-2">
                    OHIP Claim No <br>
                    <input type="text" name="claim_no" value="${carlos:forHtmlAttribute(correctionModel.claimNo)}" class="col-md-2">
                </div>

                <div class="col-md-2">
                    <br>
                    <input class="btn btn-primary" type="submit" value="Search">
                </div>

            </form>
        </div><!-- /well -->

        <!-- RA error -->
        <c:set var="__bFlag" value="${correctionModel.billLoaded or correctionModel.billNoErr or not empty correctionModel.billingNo}"/>
        <c:if test="${__bFlag and not empty correctionModel.errorReportEntries}">
        <table>
            <c:forEach var="__err" items="${correctionModel.errorReportEntries}">
            <tr>
                <th style="width:10%"><b><carlos:encode value="${__err.code}" context="html"/></b></th>
                <td style="text-align:left"><carlos:encode value="${__err.description}" context="html"/></td>
            </tr>
            </c:forEach>
        </table>
        </c:if>

        <%-- The address that saves the correction takes only POST. --%>
        <form action="${pageContext.request.contextPath}/billing/CA/ON/UpdateBillingONCorrection" method="post">
            <input type="hidden" name="xml_billing_no" value="${carlos:forHtmlAttribute(correctionModel.billingNo)}"/>
            <%-- The bill as rendered: the save refuses this form if the bill changed since (#7154 A18). --%>
            <input type="hidden" name="correctionVersion" value="${carlos:forHtmlAttribute(correctionModel.correctionVersion)}"/>
            <input type="hidden" name="update_date" value="${carlos:forHtmlAttribute(correctionModel.createTimestamp)}"/>
            <input type="hidden" name="payDate" value=""/>
            <input type="hidden" name="demoNo" value="${carlos:forHtmlAttribute(correctionModel.demoNo)}"/>
            <input type="hidden" name="oldStatus" value="${correctionModel.thirdParty ? 'thirdParty' : ''}"/>

            <div class="row card card-body bg-body-tertiary">
                <div class="col-md-10">
                    <table>
                        <tr>
                            <th style="text-align:left" colspan="2"><fmt:message key="billing.billingCorrection.msgPatientInformation"/></th>
                        </tr>
                        <tr>
                            <td style="width:54%"><fmt:message key="billing.billingCorrection.msgPatientName"/>: <a href="${pageContext.request.contextPath}/demographic/DemographicEdit?demographic_no=${carlos:forUriComponent(correctionModel.demoNo)}"
                                                                                         data-on-click="open-window" data-window="billcorrection" data-window-size="860x720">
                                <carlos:encode value="${correctionModel.demoName}" context="html"/>
                            </a> <input type="hidden" name="demo_name"
                                        value="${carlos:forHtmlAttribute(correctionModel.demoName)}"></td>
                            <td style="width:46%"><fmt:message key="billing.billingCorrection.formHealth"/>: <carlos:encode value="${correctionModel.hin}" context="html"/> <input
                                    type="hidden" name="xml_hin" value="${carlos:forHtmlAttribute(correctionModel.hin)}">
                                RS: <carlos:encode value="${correctionModel.demoRosterStatus}" context="html"/>
                            </td>
                        </tr>
                        <tr>
                            <td><fmt:message key="billing.billingCorrection.msgSex"/>:
                                <carlos:encode value="${correctionModel.demoSex}" context="html"/> <input type="hidden" name="demo_sex" value="${carlos:forHtmlAttribute(correctionModel.demoSex)}">
                                <input type="hidden" name="hc_sex" value="${carlos:forHtmlAttribute(correctionModel.hcSex)}"></td>
                            <td><fmt:message key="billing.billingCorrection.formDOB"/>:
                                <input type="hidden" name="xml_dob" value="${carlos:forHtmlAttribute(correctionModel.demoDob)}"> <carlos:encode value="${correctionModel.demoDob}" context="html"/>
                            </td>
                        </tr>
                        <tr>
                            <td><fmt:message key="billing.billingCorrection.msgDoctor"/>:<br>
                                <input type="text" name="rd" value="${carlos:forHtmlAttribute(correctionModel.referralDoctor)}" size=20 readonly>
                            </td>
                            <td>

                                <fmt:message key="billing.billingCorrection.msgDoctorNo"/>:
                                <div class="input-group">
                                    <input type="text" name="rdohip" value="${carlos:forHtmlAttribute(correctionModel.referralDoctorOhip)}" class="col-md-2" readonly/>
                                    <a href="#" data-on-click="billing.correction.searchReferral" data-param="rdohip" data-param2="rd" class="btn btn-secondary"><i
                                            class="fa-solid fa-magnifying-glass"></i></a>
                                </div>
                            </td>
                        </tr>
                    </table>
                </div><!--span-->
            </div>

            <div class="row card card-body bg-body-tertiary">
                <div class="col-md-10">

                    <strong><fmt:message key="billing.billingCorrection.msgAditInfo"/></strong><br>

                    <fmt:message key="billing.billingCorrection.formHCType"/>:
                    <select name="hc_type" style="font-size: 80%;">
                        <c:set var="__hc" value="${correctionModel.hcType}"/>
                        <option value="OT" ${__hc eq 'OT' ? 'selected' : ''}>OT-Other</option>
                        <option value="AB" ${__hc eq 'AB' ? 'selected' : ''}>AB-Alberta</option>
                        <option value="BC" ${__hc eq 'BC' ? 'selected' : ''}>BC-British Columbia</option>
                        <option value="MB" ${__hc eq 'MB' ? 'selected' : ''}>MB-Manitoba</option>
                        <option value="NB" ${__hc eq 'NB' ? 'selected' : ''}>NB-New Brunswick</option>
                        <option value="NL" ${__hc eq 'NL' ? 'selected' : ''}>NL-Newfoundland and Labrador</option>
                        <option value="NF" ${__hc eq 'NF' ? 'selected' : ''}>NF-Newfoundland &amp; Labrador
                        </option>
                        <option value="NT" ${__hc eq 'NT' ? 'selected' : ''}>NT-Northwest Territory</option>
                        <option value="NS" ${__hc eq 'NS' ? 'selected' : ''}>NS-Nova Scotia</option>
                        <option value="NU" ${__hc eq 'NU' ? 'selected' : ''}>NU-Nunavut</option>
                        <option value="ON" ${__hc eq 'ON' ? 'selected' : ''}>ON-Ontario</option>
                        <option value="PE" ${__hc eq 'PE' ? 'selected' : ''}>PE-Prince Edward Island</option>
                        <option value="QC" ${__hc eq 'QC' ? 'selected' : ''}>QC-Quebec</option>
                        <option value="SK" ${__hc eq 'SK' ? 'selected' : ''}>SK-Saskatchewan</option>
                        <option value="YT" ${__hc eq 'YT' ? 'selected' : ''}>YT-Yukon</option>
                        <option value="US" ${__hc eq 'US' ? 'selected' : ''}>US resident</option>
                        <option value="US-AK" ${__hc eq 'US-AK' ? 'selected' : ''}>US-AK-Alaska</option>
                        <option value="US-AL" ${__hc eq 'US-AL' ? 'selected' : ''}>US-AL-Alabama</option>
                        <option value="US-AR" ${__hc eq 'US-AR' ? 'selected' : ''}>US-AR-Arkansas</option>
                        <option value="US-AZ" ${__hc eq 'US-AZ' ? 'selected' : ''}>US-AZ-Arizona</option>
                        <option value="US-CA" ${__hc eq 'US-CA' ? 'selected' : ''}>US-CA-California</option>
                        <option value="US-CO" ${__hc eq 'US-CO' ? 'selected' : ''}>US-CO-Colorado</option>
                        <option value="US-CT" ${__hc eq 'US-CT' ? 'selected' : ''}>US-CT-Connecticut</option>
                        <option value="US-CZ" ${__hc eq 'US-CZ' ? 'selected' : ''}>US-CZ-Canal Zone</option>
                        <option value="US-DC" ${__hc eq 'US-DC' ? 'selected' : ''}>US-DC-District Of
                            Columbia
                        </option>
                        <option value="US-DE" ${__hc eq 'US-DE' ? 'selected' : ''}>US-DE-Delaware</option>
                        <option value="US-FL" ${__hc eq 'US-FL' ? 'selected' : ''}>US-FL-Florida</option>
                        <option value="US-GA" ${__hc eq 'US-GA' ? 'selected' : ''}>US-GA-Georgia</option>
                        <option value="US-GU" ${__hc eq 'US-GU' ? 'selected' : ''}>US-GU-Guam</option>
                        <option value="US-HI" ${__hc eq 'US-HI' ? 'selected' : ''}>US-HI-Hawaii</option>
                        <option value="US-IA" ${__hc eq 'US-IA' ? 'selected' : ''}>US-IA-Iowa</option>
                        <option value="US-ID" ${__hc eq 'US-ID' ? 'selected' : ''}>US-ID-Idaho</option>
                        <option value="US-IL" ${__hc eq 'US-IL' ? 'selected' : ''}>US-IL-Illinois</option>
                        <option value="US-IN" ${__hc eq 'US-IN' ? 'selected' : ''}>US-IN-Indiana</option>
                        <option value="US-KS" ${__hc eq 'US-KS' ? 'selected' : ''}>US-KS-Kansas</option>
                        <option value="US-KY" ${__hc eq 'US-KY' ? 'selected' : ''}>US-KY-Kentucky</option>
                        <option value="US-LA" ${__hc eq 'US-LA' ? 'selected' : ''}>US-LA-Louisiana</option>
                        <option value="US-MA" ${__hc eq 'US-MA' ? 'selected' : ''}>US-MA-Massachusetts
                        </option>
                        <option value="US-MD" ${__hc eq 'US-MD' ? 'selected' : ''}>US-MD-Maryland</option>
                        <option value="US-ME" ${__hc eq 'US-ME' ? 'selected' : ''}>US-ME-Maine</option>
                        <option value="US-MI" ${__hc eq 'US-MI' ? 'selected' : ''}>US-MI-Michigan</option>
                        <option value="US-MN" ${__hc eq 'US-MN' ? 'selected' : ''}>US-MN-Minnesota</option>
                        <option value="US-MO" ${__hc eq 'US-MO' ? 'selected' : ''}>US-MO-Missouri</option>
                        <option value="US-MS" ${__hc eq 'US-MS' ? 'selected' : ''}>US-MS-Mississippi</option>
                        <option value="US-MT" ${__hc eq 'US-MT' ? 'selected' : ''}>US-MT-Montana</option>
                        <option value="US-NC" ${__hc eq 'US-NC' ? 'selected' : ''}>US-NC-North Carolina
                        </option>
                        <option value="US-ND" ${__hc eq 'US-ND' ? 'selected' : ''}>US-ND-North Dakota</option>
                        <option value="US-NE" ${__hc eq 'US-NE' ? 'selected' : ''}>US-NE-Nebraska</option>
                        <option value="US-NH" ${__hc eq 'US-NH' ? 'selected' : ''}>US-NH-New Hampshire
                        </option>
                        <option value="US-NJ" ${__hc eq 'US-NJ' ? 'selected' : ''}>US-NJ-New Jersey</option>
                        <option value="US-NM" ${__hc eq 'US-NM' ? 'selected' : ''}>US-NM-New Mexico</option>
                        <option value="US-NU" ${__hc eq 'US-NU' ? 'selected' : ''}>US-NU-Nunavut</option>
                        <option value="US-NV" ${__hc eq 'US-NV' ? 'selected' : ''}>US-NV-Nevada</option>
                        <option value="US-NY" ${__hc eq 'US-NY' ? 'selected' : ''}>US-NY-New York</option>
                        <option value="US-OH" ${__hc eq 'US-OH' ? 'selected' : ''}>US-OH-Ohio</option>
                        <option value="US-OK" ${__hc eq 'US-OK' ? 'selected' : ''}>US-OK-Oklahoma</option>
                        <option value="US-OR" ${__hc eq 'US-OR' ? 'selected' : ''}>US-OR-Oregon</option>
                        <option value="US-PA" ${__hc eq 'US-PA' ? 'selected' : ''}>US-PA-Pennsylvania</option>
                        <option value="US-PR" ${__hc eq 'US-PR' ? 'selected' : ''}>US-PR-Puerto Rico</option>
                        <option value="US-RI" ${__hc eq 'US-RI' ? 'selected' : ''}>US-RI-Rhode Island</option>
                        <option value="US-SC" ${__hc eq 'US-SC' ? 'selected' : ''}>US-SC-South Carolina
                        </option>
                        <option value="US-SD" ${__hc eq 'US-SD' ? 'selected' : ''}>US-SD-South Dakota</option>
                        <option value="US-TN" ${__hc eq 'US-TN' ? 'selected' : ''}>US-TN-Tennessee</option>
                        <option value="US-TX" ${__hc eq 'US-TX' ? 'selected' : ''}>US-TX-Texas</option>
                        <option value="US-UT" ${__hc eq 'US-UT' ? 'selected' : ''}>US-UT-Utah</option>
                        <option value="US-VA" ${__hc eq 'US-VA' ? 'selected' : ''}>US-VA-Virginia</option>
                        <option value="US-VI" ${__hc eq 'US-VI' ? 'selected' : ''}>US-VI-Virgin Islands
                        </option>
                        <option value="US-VT" ${__hc eq 'US-VT' ? 'selected' : ''}>US-VT-Vermont</option>
                        <option value="US-WA" ${__hc eq 'US-WA' ? 'selected' : ''}>US-WA-Washington</option>
                        <option value="US-WI" ${__hc eq 'US-WI' ? 'selected' : ''}>US-WI-Wisconsin</option>
                        <option value="US-WV" ${__hc eq 'US-WV' ? 'selected' : ''}>US-WV-West Virginia
                        </option>
                        <option value="US-WY" ${__hc eq 'US-WY' ? 'selected' : ''}>US-WY-Wyoming</option>
                    </select>

                    <fmt:message key="billing.billingCorrection.formManualReview"/>: <input type="checkbox"
                                                                                             name="m_review"
                                                                                             value="Y" ${correctionModel.manReview eq 'Y' ? 'checked' : ''} >
                </div><!--span-->
            </div>

            <div class="row card card-body bg-body-tertiary">

                <div class="col-md-10">
                    <b><fmt:message key="billing.billingCorrection.msgBillingInf"/></b><br>

                    <div class="col-md-4">

                        <div class="col-md-4" style="margin-left:0px;">
                            <label><fmt:message key="billing.billingCorrection.btnBillingDate"/>:</label>
                            <div class="input-group">
                                <input type="text" name="xml_appointment_date" id="xml_appointment_date"
                                       class="form-control" value="${carlos:forHtmlAttribute(correctionModel.billDate)}" style="width:90px"
                                       pattern="^\d{4}-((0\d)|(1[012]))-(([012]\d)|3[01])$" autocomplete="off"/>
                                <span class="input-group-text"><i class="fa-solid fa-calendar"></i></span>
                            </div>
                        </div><!--cal col-md-2-->

                        <fmt:message key="billing.billingCorrection.formBillingType"/>:<br>
                        <input type="hidden" name="xml_status" value="${carlos:forHtmlAttribute(correctionModel.billStatus)}">
                        <c:set var="__bt" value="${correctionModel.billStatus}"/>
                        <select style="font-size: 80%;" id="status" name="status"
                                data-on-change="billing.correction.statusChange">
                            <option value=""><fmt:message key="billing.billingCorrection.formSelectBillType"/></option>
                            <option value="H" ${__bt eq 'H' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formBillTypeH"/></option>
                            <option value="O" ${__bt eq 'O' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formBillTypeO"/></option>
                            <option value="P" ${__bt eq 'P' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formBillTypeP"/></option>
                            <option value="N" ${__bt eq 'N' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formBillTypeN"/></option>
                            <option value="W" ${__bt eq 'W' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formBillTypeW"/></option>
                            <option value="B" ${__bt eq 'B' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formBillTypeB"/></option>
                            <option value="S" ${__bt eq 'S' ? 'selected' : ''}>S
                                | Settled
                            </option>
                            <option value="X" ${__bt eq 'X' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formBillTypeX"/></option>
                            <option value="D" ${__bt eq 'D' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formBillTypeD"/></option>
                            <option value="I" ${__bt eq 'I' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formBillTypeI"/></option>
                        </select><br>

                        Pay Program:<br>
                        <input type="hidden" name="xml_payProgram" value="${carlos:forHtmlAttribute(correctionModel.payProgram)}"/>
                        <select style="font-size: 80%;" id="payProgram" name="payProgram"
                                data-on-change="billing.correction.payProgramChange">
                            <c:forEach var="__pt" items="${correctionModel.paymentTypes}">
                            <option value="${carlos:forHtmlAttribute(__pt.code)}"
                                    ${correctionModel.payProgram eq __pt.code ? 'selected' : ''}><carlos:encode value="${__pt.label}" context="html"/>
                            </option>
                            </c:forEach>
                        </select><br>
                        <fmt:message key="billing.billingCorrection.formBillingPhysician"/>: <br>

                        <%-- multisite start ========================================== --%>
                        <c:choose>
                        <c:when test="${correctionModel.multisites}">
                        <select id="site" name="site" style="font-size: 80%;"
                                data-on-change="billing.correction.siteChange"
                                data-sites="${carlos:forJsonAttribute(correctionModel.multisiteSites)}">
                            <option value="none" style="background-color:white">---select clinic---</option>
                            <c:forEach var="__msite" items="${correctionModel.multisiteSites}">
                            <option value="${carlos:forHtmlAttribute(__msite.name)}"
                                    style="background-color:${carlos:forCssString(__msite.bgColor)}"
                                    ${__msite.name eq correctionModel.currentSite ? 'selected' : ''}><carlos:encode value="${__msite.name}" context="html"/>
                            </option>
                            </c:forEach>
                        </select>
                        <select id="provider_no" name="provider_no" style="font-size: 80%;width:140px"></select>
                        </c:when>
                        <c:otherwise>
                        <select
                                id="provider_no" style="font-size: 80%;" name="provider_no">
                            <option value=""><fmt:message key="billing.billingCorrection.msgSelectProvider"/></option>
                            <c:forEach var="__po" items="${correctionModel.providerOptions}">
                            <option value="${carlos:forHtmlAttribute(__po.providerNo)}"
                                    ${correctionModel.billProvider eq __po.providerNo ? 'selected' : ''}><carlos:encode value="${__po.providerNo}" context="html"/> |
                                <carlos:encode value="${__po.lastName}" context="html"/>, <carlos:encode value="${__po.firstName}" context="html"/>
                            </option>
                            </c:forEach>
                        </select>
                        </c:otherwise>
                        </c:choose>
                        <%-- multisite end ========================================== --%>
                        <input type="hidden" name="xml_provider_no" value="${carlos:forHtmlAttribute(correctionModel.billProvider)}">
                    </div><!--span4-->

                    <div class="col-md-4">
                        <input type="hidden" name="xml_visitdate" value="${carlos:forHtmlAttribute(correctionModel.visitDate)}"/>
                        <div class="col-md-4" style="margin-left:0px;">
                            <label><fmt:message key="billing.billingCorrection.btnAdmissionDate"/>:</label>
                            <div class="input-group">
                                <input type="text" name="xml_vdate" id="xml_vdate" class="form-control"
                                       value="${carlos:forHtmlAttribute(correctionModel.visitDate)}"
                                       pattern="^\d{4}-((0\d)|(1[012]))-(([012]\d)|3[01])$" style="width:90px"
                                       autocomplete="off"/>
                                <span class="input-group-text"><i class="fa-solid fa-calendar"></i></span>
                            </div>
                        </div><!--date span-->
                        <br>

                        <fmt:message key="billing.billingCorrection.formVisit"/>: <br>
                        <input type="hidden" name="xml_clinic_ref_code" value="${carlos:forHtmlAttribute(correctionModel.billLocationNo)}">
                        <select name="clinic_ref_code">
                            <option value=""><fmt:message key="billing.billingCorrection.msgSelectLocation"/></option>
                            <c:forEach var="__cl" items="${correctionModel.clinicLocations}">
                            <option value="${carlos:forHtmlAttribute(__cl.no)}"
                                    ${correctionModel.billLocationNo eq __cl.no ? 'selected' : ''}><carlos:encode value="${__cl.no}" context="html"/>
                                | <carlos:encode value="${__cl.name}" context="html"/>
                            </option>
                            </c:forEach>
                        </select><br>

                        <c:choose>
                        <c:when test="${correctionModel.rmaEnabled}"> Clinic
                        Nbr </c:when>
                        <c:otherwise> <fmt:message key="billing.billingCorrection.formVisitType"/> </c:otherwise>
                        </c:choose>: <br>

                        <input type="hidden" name="xml_visittype" value="${carlos:forHtmlAttribute(correctionModel.visitType)}">
                        <c:set var="__vt" value="${correctionModel.visitType}"/>
                        <select style="font-size: 80%;" name="visittype">
                            <option value=""><fmt:message key="billing.billingCorrection.msgSelectVisitType"/></option>
                            <c:choose>
                            <c:when test="${correctionModel.rmaEnabled}">
                            <c:forEach var="__cn" items="${correctionModel.clinicNbrs}">
                            <option value="${carlos:forHtmlAttribute(__cn.displayLabel)}" ${fn:startsWith(__vt, __cn.nbrValue) ? 'selected' : ''}><carlos:encode value="${__cn.displayLabel}" context="html"/>
                            </option>
                            </c:forEach>
                            </c:when>
                            <c:otherwise>
                            <option value="00" ${__vt eq '00' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formClinicVisit"/></option>
                            <option value="01" ${__vt eq '01' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formOutpatientVisit"/></option>
                            <option value="02" ${__vt eq '02' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formHospitalVisit"/></option>
                            <option value="03" ${__vt eq '03' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formER"/></option>
                            <option value="04" ${__vt eq '04' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formNursingHome"/></option>
                            <option value="05" ${__vt eq '05' ? 'selected' : ''}><fmt:message key="billing.billingCorrection.formHomeVisit"/></option>
                            </c:otherwise>
                            </c:choose>
                        </select><br>

                        <c:set var="__sli" value="${correctionModel.sliCode}"/>
                        <fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode"/>: <br>
                        <select name="xml_slicode">
                            <option value="${carlos:forHtmlAttribute(correctionModel.clinicNo)}"><fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.NA"/></option>
                            <option value="HDS " ${fn:startsWith(__sli, 'HDS') ? 'selected' : ''}><fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.HDS"/></option>
                            <option value="HED " ${fn:startsWith(__sli, 'HED') ? 'selected' : ''}><fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.HED"/></option>
                            <option value="HIP " ${fn:startsWith(__sli, 'HIP') ? 'selected' : ''}><fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.HIP"/></option>
                            <option value="HOP " ${fn:startsWith(__sli, 'HOP') ? 'selected' : ''}><fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.HOP"/></option>
                            <option value="HRP " ${fn:startsWith(__sli, 'HRP') ? 'selected' : ''}><fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.HRP"/></option>
                            <option value="IHF " ${fn:startsWith(__sli, 'IHF') ? 'selected' : ''}><fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.IHF"/></option>
                            <option value="OFF " ${fn:startsWith(__sli, 'OFF') ? 'selected' : ''}><fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.OFF"/></option>
                            <option value="OTN " ${fn:startsWith(__sli, 'OTN') ? 'selected' : ''}><fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.OTN"/></option>
                            <option value="PDF " ${fn:startsWith(__sli, 'PDF') ? 'selected' : ''}><fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.PDF"/></option>
                            <option value="RTF " ${fn:startsWith(__sli, 'RTF') ? 'selected' : ''}><fmt:message key="oscar.billing.CA.ON.billingON.OB.SLIcode.RTF"/></option>
                        </select>
                    </div><!--span4-->
                </div><!-- col-md-10 -->
            </div>
            <!--well-->

            <div class="row card card-body bg-body-tertiary">

                <table class="table table-striped table-hover">
                    <thead>
                    <tr>
                        <td colspan=2><b><fmt:message key="billing.billingCorrection.formServiceCode"/></b></td>
                        <th><b><fmt:message key="billing.billingCorrection.formDescription"/></b></th>
                        <th><b><fmt:message key="billing.billingCorrection.formUnit"/></b></th>
                        <th style="text-align:right"><b><fmt:message key="billing.billingCorrection.formFee"/></b></th>
                        <th>Settle</th>
                    </tr>
                    </thead>

                    <tbody>
                    <%-- Per-row line-item table; correctionModel.billItems is
                         pre-resolved by BillingOnCorrectionRenderComposer.
                         Display at least MAXRECORDS (6) rows; pad with empty
                         rows if fewer items exist. --%>
                    <c:if test="${__bFlag and correctionModel.multiSiteProvider and not empty correctionModel.billItems}">
                    <c:set var="__maxRecs" value="${fn:length(correctionModel.billItems) > 6 ? fn:length(correctionModel.billItems) : 6}"/>
                    <c:forEach var="__i" begin="0" end="${__maxRecs - 1}" varStatus="__rowLoop">
                    <c:set var="__rowCount" value="${__rowLoop.index + 1}"/>
                    <c:set var="__rowZero" value="${__rowLoop.index}"/>
                    <c:choose>
                    <c:when test="${__rowLoop.index < fn:length(correctionModel.billItems)}">
                        <c:set var="__bi" value="${correctionModel.billItems[__rowLoop.index]}"/>
                        <c:set var="__sc" value="${__bi.serviceCode}"/>
                        <c:set var="__sd" value="${__bi.serviceDesc}"/>
                        <c:set var="__ba" value="${__bi.fee}"/>
                        <c:set var="__bu" value="${__bi.count}"/>
                        <c:set var="__is" value="${__bi.status}"/>
                    </c:when>
                    <c:otherwise>
                        <c:set var="__sc" value=""/>
                        <c:set var="__sd" value=""/>
                        <c:set var="__ba" value=""/>
                        <c:set var="__bu" value=""/>
                        <c:set var="__is" value=""/>
                    </c:otherwise>
                    </c:choose>
                    <tr>
                        <th style="width:25%"><input type="hidden"
                                                     name="xml_service_code${__rowCount}" value="${carlos:forHtmlAttribute(__sc)}">
                            <input type="text" style="width: 100%"
                                   name="servicecode${__rowZero}" value="${carlos:forHtmlAttribute(__sc)}"></th>
                        <td><a href="#" data-on-click="billing.correction.searchCode" data-field="servicecode${__rowZero}">Search</a></td>
                        <th><carlos:encode value="${__sd}" context="html"/>
                        </th>
                        <th><input type="hidden" name="xml_billing_unit${__rowCount}"
                                   value="${carlos:forHtmlAttribute(__bu)}"> <input type="text"
                                                                    style="width: 100%"
                                                                    name="billingunit${__rowZero}"
                                                                    value="${carlos:forHtmlAttribute(__bu)}" size="5" maxlength="5">
                        </th>
                        <th style="text-align:right"><input type="hidden"
                                                            name="xml_billing_amount${__rowCount}"
                                                            value="${carlos:forHtmlAttribute(__ba)}">
                            <input type="text" style="width: 100%" size="5" maxlength="6"
                                   id="billingamount${__rowZero}" name="billingamount${__rowZero}"
                                   value="${carlos:forHtmlAttribute(__ba)}" data-on-change="billing.correction.validateFee"></th>
                        <td style="text-align:center"><input type="checkbox"
                                                             name="itemStatus${__rowZero}"
                                                             id="itemStatus${__rowZero}"
                                                             value="S" ${__is eq 'checked' ? 'checked' : ''}></td>
                    </tr>
                    </c:forEach>
                    </c:if>
                    </tbody>
                </table>
            </div>

            <div class="row card card-body bg-body-tertiary">
                <div class="col-md-10">

                    <b> <fmt:message key="billing.billingCorrection.formDiagnosticCode"/></b>
                    <br>

                    <%-- diagCode comes from the last bill item in the legacy
                         scriptlet (if any). The composer surfaces it as the
                         dx field on the last billItem. --%>
                    <c:set var="__diagCode" value=""/>
                    <c:forEach var="__bi" items="${correctionModel.billItems}">
                        <c:set var="__diagCode" value="${__bi.dx}"/>
                    </c:forEach>
                    <input type="hidden" name="xml_diagnostic_code" value="${carlos:forHtmlAttribute(__diagCode)}">
                    <input type="hidden" name="xml_dig_search1">
                    <small id="diagnosisScope" class="form-text"><fmt:message key="billing.billingCorrection.diagnosisScope"/></small>

                    <div class="input-group">
                        <input type="text" name="xml_diagnostic_detail" maxlength="4" aria-label="<fmt:message key='billing.billingCorrection.formDiagnosticCode'/>" aria-describedby="diagnosisScope" value="${carlos:forHtmlAttribute(__diagCode)}" class="col-md-8">
                        <a href="#" data-on-click="billing.correction.searchDiagnosis" class="btn btn-secondary"><i class="fa-solid fa-magnifying-glass"></i></a>
                    </div>

                </div>
            </div>

            <div class="row card card-body bg-body-tertiary">
                <div class="col-md-10">

                    <c:if test="${correctionModel.canEditBilling}">
                    <c:if test="${adminContext}">
                    <input type="hidden" name="adminSubmit" value="adminSubmit">
                    </c:if>
                    <input class="btn btn-primary" type="submit" id="saveCorrection" data-on-click="billing.correction.validateSave"
                           value="Save">
                    <c:if test="${not adminContext}">
                    <input class="btn btn-secondary" type="submit" data-on-click="billing.correction.validateSave"
                           formaction="${pageContext.request.contextPath}/billing/CA/ON/UpdateBillingONCorrectionCorrectAnother"
                           value="Save&Correct Another">
                    </c:if>
                    </c:if>

                    <c:if test="${not empty correctionModel.billingNo}">

                    <a id="reprintLink" data-on-click="billing.correction.openInvoice"
                       data-billing-no="${carlos:forHtmlAttribute(correctionModel.billingNo)}"
                       data-bill-no-err="${correctionModel.billNoErr ? 'true' : 'false'}"
                       href="${pageContext.request.contextPath}/billing/CA/ON/ViewBillingON3rdInv?billingNo=${carlos:forUriComponent(correctionModel.billingNo)}" class="btn btn-secondary"><i
                            class="fa-solid fa-print"></i> Reprint</a>
                    <a id="rebillLink" href="#"
                       data-on-click="billing.correction.quickSave" data-status="O"
                       class="btn btn-secondary">Rebill OHIP</a>
                    <a id="settleLink" href="#"
                       data-on-click="billing.correction.quickSave" data-status="S"
                       class="btn btn-secondary">Settle All</a>
                    </c:if>

                    <br><br>

                    <div class="row">
                        <div class="col-md-5">
                            <fmt:message key="billing.billingCorrection.msgNotes"/>:<br>
                            <textarea name="comment" style="width:100%" rows=4><carlos:encode value="${correctionModel.comment}" context="html"/></textarea>
                            <c:if test="${correctionModel.dueDateAvailable}">
                            <br>
                            <!--
                    <fmt:message key="billing.billingCorrection.dueDate"/><img src="${pageContext.request.contextPath}/images/cal.gif" id="invoiceDueDate_cal" />
                    :<input type="text" maxlength="10" id="invoiceDueDate" name="invoiceDueDate" value="${carlos:forHtmlAttribute(correctionModel.dueDateString)}"/>
                    -->
                            <div class="col-md-2">
                                <label><fmt:message key="billing.billingCorrection.dueDate"/>:</label>
                                <div class="input-group">
                                    <input type="text" name="invoiceDueDate" id="invoiceDueDate" class="form-control"
                                           value="${carlos:forHtmlAttribute(correctionModel.dueDateString)}"
                                           pattern="^\d{4}-((0\d)|(1[012]))-(([012]\d)|3[01])$" autocomplete="off"
                                           style="width:90px"/>
                                    <span class="input-group-text"><i class="fa-solid fa-calendar"></i></span>
                                </div>
                            </div>
                            </c:if>
                        </div>

                        <div class="col-md-5" id="thirdParty" style=" ${correctionModel.thirdParty ? '' : 'display:none'}">
                            <a href="#" data-on-click="billing.correction.searchThirdParty" data-field="billTo"><fmt:message key="billing.billingCorrection.msgPayer"/></a><br>
                            <textarea id="billTo" name="billTo" cols="32" rows=4><carlos:encode value="${correctionModel.payer}" context="html"/></textarea>
                            <c:if test="${correctionModel.useDemoContactAvailable}">
                            <br><fmt:message key="billing.billingCorrection.useDemoContactYesNo"/>:<input
                                type="checkbox" name="overrideUseDemoContact"
                                id="overrideUseDemoContact" ${correctionModel.useDemoContactChecked ? 'checked' : ''} />
                            </c:if>
                        </div>
                    </div>

                </div>
            </div>

            <div id="thirdPartyPymnt" style="${correctionModel.thirdParty ? '' : 'display:none'}">
                <c:set var="paymentBlock" value="${correctionModel.paymentBlock}"/>
                <c:if test="${paymentBlock.firstPartyInputs}">
                    Paid<br><input type="text" id="payment" name="payment" size="5"
                                   value="${carlos:forHtmlAttribute(paymentBlock.payment)}"/>
                    <input type="hidden" id="oldPayment" name="oldPayment"
                           value="${carlos:forHtmlAttribute(paymentBlock.oldPayment)}"/>
                    <input type="hidden" id="payDate" name="payDate"
                           value="${carlos:forHtmlAttribute(paymentBlock.payDate)}"/><br>
                    Refund<br><input type="text" id="refund" name="refund" size="5"
                                      value="${carlos:forHtmlAttribute(paymentBlock.refund)}"/><br>
                </c:if>
                <c:if test="${paymentBlock.thirdPartySummary}">
                    <br/>&nbsp;&nbsp;<span style="font-size:large;font-weight:bold">Paid:</span>
                    &nbsp;&nbsp;&nbsp;<span id="payment" style="font-size:large;font-weight:bold">${carlos:forHtml(paymentBlock.payment)}</span>
                    &nbsp;&nbsp;&nbsp;&nbsp;<span style="font-size:large;font-weight:bold">Balance:</span>
                    &nbsp;&nbsp;&nbsp;<span id="balance" style="font-size:large;font-weight:bold">${carlos:forHtml(paymentBlock.balance)}</span>
                    <c:if test="${paymentBlock.paymentsListLink}">
                        &nbsp;&nbsp;&nbsp;&nbsp;&nbsp;<a href="#" data-on-click="billing.correction.paymentsList" data-billing-no="${carlos:forHtmlAttribute(correctionModel.billingNo)}">Payments List</a>
                    </c:if>
                </c:if>
            </div>

        </form>
    </div>
    </body>

</html>

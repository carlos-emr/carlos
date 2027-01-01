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
<%-- add-form-clinical.jsp: Care team, roster, consent, submit.
  Completes markup opened in add-form-personal.jsp and depends on the parent form in add.jsp.
--%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="yyyy-mm-dd" var="datePlaceholder"/>
<fmt:message key="demographic.demographicaddrecordhtm.AddNewRosterStatus" var="addRosterStatusLabel"/>
<fmt:message key="demographic.demographicaddrecordhtm.AddNewPatient" var="addPatientStatusLabel"/>
<fmt:message key="demographic.demographicaddrecordhtm.clear" var="clearConsentLabel"/>
<fmt:message key="demographic.demographicaddrecordhtm.btnAddRecord" var="btnAddRecordLabel"/>
<fmt:message key="demographic.demographicaddrecordhtm.btnSwipeCard" var="btnSwipeCardLabel"/>
<fmt:message key="demographic.demographicaddrecordhtm.btnCancel" var="btnCancelLabel"/>

<%-- Completes the cross-file row opened at the end of add-form-personal.jsp --%>
        <div class="col-sm-2 text-end" id="demoDoctorLbl">
            <label class="fw-bold col-form-label py-0">
                <c:choose>
                    <c:when test="${not empty addPage.customDoctorLabel}"><carlos:encode value="${addPage.customDoctorLabel}"/></c:when>
                    <c:otherwise><fmt:message key="demographic.demographicaddrecordhtm.formDoctor"/></c:otherwise>
                </c:choose>:
            </label>
        </div>
        <div class="col-sm-4" id="demoDoctorCell">
            <select name="staff" class="form-select">
                <option value=""></option>
                <c:forEach items="${addPage.doctorOptions}" var="option">
                    <option id="doc${carlos:forHtmlAttribute(option.value)}" value="${carlos:forHtmlAttribute(option.value)}"><carlos:encode value="${option.label}"/></option>
                </c:forEach>
            </select>
        </div>
        <div class="col-sm-2 text-end" id="nurseLbl">
            <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formNurse"/>:</label>
        </div>
        <div class="col-sm-4" id="nurseCell">
            <select name="cust1" class="form-select">
                <option value=""></option>
                <c:forEach items="${addPage.nurseOptions}" var="option">
                    <option value="${carlos:forHtmlAttribute(option.value)}"><carlos:encode value="${option.label}"/></option>
                </c:forEach>
            </select>
        </div>
    </div><%-- end cross-file row --%>

    <div class="row mb-2 align-items-center">
        <div class="col-sm-2 text-end" id="midwifeLbl">
            <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formMidwife"/>:</label>
        </div>
        <div class="col-sm-4" id="midwifeCell">
            <select name="cust4" class="form-select">
                <option value=""></option>
                <c:forEach items="${addPage.midwifeOptions}" var="option">
                    <option value="${carlos:forHtmlAttribute(option.value)}"><carlos:encode value="${option.label}"/></option>
                </c:forEach>
            </select>
        </div>
        <div class="col-sm-2 text-end" id="residentLbl">
            <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formResident"/>:</label>
        </div>
        <div class="col-sm-4" id="residentCell">
            <select name="cust2" class="form-select">
                <option value=""></option>
                <c:forEach items="${addPage.doctorOptions}" var="option">
                    <option value="${carlos:forHtmlAttribute(option.value)}"><carlos:encode value="${option.label}"/></option>
                </c:forEach>
            </select>
        </div>
    </div>

    <div class="row mb-2 align-items-center" id="rowWithReferralDoc">
        <div class="col-sm-2 text-end" id="referralDocLbl">
            <c:choose>
                <c:when test="${addPage.useReferralDoctorList}">
                    <label for="r_doctor_list" class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formReferalDoctor"/>:</label>
                </c:when>
                <c:otherwise>
                    <label for="r_doctor" class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formReferalDoctor"/>:</label>
                </c:otherwise>
            </c:choose>
        </div>
        <div class="col-sm-4" id="referralDocCell">
            <c:choose>
                <c:when test="${addPage.useReferralDoctorList}">
                    <select name="r_doctor" id="r_doctor_list" data-record-change="referral" class="form-select">
                        <option value=""></option>
                        <c:forEach items="${addPage.referralDoctorOptions}" var="option">
                            <option value="${carlos:forHtmlAttribute(option.value)}"
                                    data-referral-no="${carlos:forHtmlAttribute(option.referralNo)}"><carlos:encode value="${option.label}"/></option>
                        </c:forEach>
                    </select>
                </c:when>
                <c:otherwise>
                    <input type="text" name="r_doctor" id="r_doctor" maxlength="40" class="form-control" value="">
                </c:otherwise>
            </c:choose>
        </div>
        <div class="col-sm-2 text-end" id="referralDocNoLbl">
            <label for="r_doctor_ohip" class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formReferalDoctorN"/>:</label>
        </div>
        <div class="col-sm-4" id="referralDocNoCell">
            <div class="d-flex gap-1 align-items-center">
                <input type="text" name="r_doctor_ohip" id="r_doctor_ohip" maxlength="6" class="form-control">
                <c:if test="${addPage.ontario}">
                    <a href="#" data-record-click="referral-search"><fmt:message key="demographic.demographiceditdemographic.btnSearch"/> #</a>
                </c:if>
            </div>
        </div>
    </div>

    <h2 class="record-heading"><i class="fa-solid fa-hospital" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.msgClinicStatus"/></h2>
    <div class="row mb-2 align-items-center">
        <div class="col-sm-2 text-end" id="rosterStatusLbl">
            <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formPCNRosterStatus"/>:</label>
        </div>
        <div class="col-sm-4" id="rosterStatus">
            <div class="d-flex gap-1 align-items-center">
                <select id="roster_status" name="roster_status" class="form-select">
                    <option value=""></option>
                    <option value="RO"><fmt:message key="demographic.demographicaddrecordhtm.RO-rostered"/></option>
                    <option value="FS"><fmt:message key="demographic.demographicaddrecordhtm.FS-feeforservice"/></option>
                    <c:forEach items="${addPage.rosterStatuses}" var="status">
                        <option value="${carlos:forHtmlAttribute(status)}"><carlos:encode value="${status}"/></option>
                    </c:forEach>
                </select>
                <input type="button" data-record-click="new-status1" class="btn btn-outline-secondary btn-sm"
                       value="${carlos:forHtmlAttribute(addRosterStatusLabel)}"/>
            </div>
        </div>
        <div class="col-sm-2 text-end" id="rosterDateLbl">
            <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formPCNDateJoined"/>:</label>
        </div>
        <div class="col-sm-4">
            <div class="d-flex gap-1 align-items-center">
                <input type="text" placeholder="${carlos:forHtmlAttribute(datePlaceholder)}"
                       name="roster_date" id="roster_date" class="form-control" value="" size="12"
                       data-record-change="date" data-field="roster_date">
                <img src="${pageContext.request.contextPath}/images/cal.gif" id="roster_date_cal" alt="">
                <input type="hidden" name="roster_date_year">
                <input type="hidden" name="roster_date_month">
                <input type="hidden" name="roster_date_date">
            </div>
        </div>
    </div>

    <div class="row mb-2 align-items-center">
        <div class="col-sm-2 text-end" id="rosterEnrolledToLbl">
            <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formRosterEnrolledTo"/>:</label>
        </div>
        <div class="col-sm-4" id="rosterEnrolledTo">
            <select id="roster_enrolled_to" name="roster_enrolled_to" class="form-select">
                <option value=""></option>
                <c:forEach items="${addPage.doctorOptions}" var="option">
                    <option id="${carlos:forHtmlAttribute(option.value)}" value="${carlos:forHtmlAttribute(option.value)}"><carlos:encode value="${option.label}"/></option>
                </c:forEach>
                <option value=""></option>
            </select>
        </div>
        <div class="col-sm-2 text-end" id="chartNoLbl">
            <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formChartNo"/>:</label>
        </div>
        <div class="col-sm-4" id="chartNo">
            <input type="text" id="chart_no" name="chart_no" class="form-control" value="${carlos:forHtmlAttribute(addPage.chartNoVal)}">
        </div>
    </div>

    <div class="row mb-2 align-items-center">
        <div class="col-sm-2 text-end" id="ptStatusLbl">
            <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formPatientStatus"/>:</label>
        </div>
        <div class="col-sm-4" id="ptStatusCell">
            <div class="d-flex gap-1 align-items-center">
                <select id="patient_status" name="patient_status" class="form-select">
                    <option value="AC"><fmt:message key="demographic.demographicaddrecordhtm.AC-Active"/></option>
                    <option value="IN"><fmt:message key="demographic.demographicaddrecordhtm.IN-InActive"/></option>
                    <option value="DE"><fmt:message key="demographic.demographicaddrecordhtm.DE-Deceased"/></option>
                    <option value="MO"><fmt:message key="demographic.demographicaddrecordhtm.MO-Moved"/></option>
                    <option value="FI"><fmt:message key="demographic.demographicaddrecordhtm.FI-Fired"/></option>
                    <c:forEach items="${addPage.patientStatuses}" var="status">
                        <option value="${carlos:forHtmlAttribute(status)}"><carlos:encode value="${status}"/></option>
                    </c:forEach>
                </select>
                <input type="button" data-record-click="new-status" class="btn btn-outline-secondary btn-sm"
                       value="${carlos:forHtmlAttribute(addPatientStatusLabel)}">
            </div>
        </div>
        <div class="col-sm-2 text-end">
            <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.addFormClinical.labelPatientStatusDate"/>:</label>
        </div>
        <div class="col-sm-4">
            <div class="d-flex gap-1 align-items-center">
                <input type="text" placeholder="${carlos:forHtmlAttribute(datePlaceholder)}"
                       name="patient_status_date" id="patient_status_date" class="form-control"
                       value="${carlos:forHtmlAttribute(addPage.today)}" size="12">
                <img src="${pageContext.request.contextPath}/images/cal.gif" id="patient_status_date_cal" alt="">
            </div>
        </div>
    </div>

    <div class="row mb-2 align-items-center">
        <div class="col-sm-2 text-end" id="joinDateLbl">
            <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formDateJoined"/>:</label>
        </div>
        <div class="col-sm-4" id="joinDateCell">
            <div class="d-flex gap-1 align-items-center">
                <input type="text" placeholder="${carlos:forHtmlAttribute(datePlaceholder)}"
                       name="date_joined" id="date_joined" class="form-control" value="" size="12"
                       data-record-change="date" data-field="date_joined">
                <img src="${pageContext.request.contextPath}/images/cal.gif" id="date_joined_cal" alt="">
                <input type="hidden" name="date_joined_year">
                <input type="hidden" name="date_joined_month">
                <input type="hidden" name="date_joined_date">
            </div>
        </div>
        <div class="col-sm-2 text-end" id="endDateLbl">
            <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formEndDate"/>:</label>
        </div>
        <div class="col-sm-4" id="endDateCell">
            <div class="d-flex gap-1 align-items-center">
                <input type="text" placeholder="${carlos:forHtmlAttribute(datePlaceholder)}"
                       name="end_date" id="end_date" class="form-control" value="" size="12"
                       data-record-change="date" data-field="end_date">
                <img src="${pageContext.request.contextPath}/images/cal.gif" id="end_date_cal" alt="">
                <input type="hidden" name="end_date_year">
                <input type="hidden" name="end_date_month">
                <input type="hidden" name="end_date_date">
            </div>
        </div>
    </div>

    <div class="row mb-2 align-items-center">
        <div class="col-sm-2 text-end" id="phuLbl">
            <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formPHU"/>:</label>
        </div>
        <div class="col-sm-4" id="phuLblCell">
            <select id="PHU" name="PHU" class="form-select">
                <option value=""><fmt:message key="demographic.demographicaddrecordhtm.optSelectBelow"/></option>
                <c:choose>
                    <c:when test="${addPage.phuListAvailable}">
                        <c:forEach items="${addPage.phuOptions}" var="item">
                            <option value="${carlos:forHtmlAttribute(item.value)}" ${item.selected ? 'selected="selected"' : ''}><carlos:encode value="${item.label}"/></option>
                        </c:forEach>
                    </c:when>
                    <c:otherwise>
                        <option value=""><fmt:message key="demographic.demographicaddrecordhtm.optNoneAvailable"/></option>
                    </c:otherwise>
                </c:choose>
            </select>
        </div>
    </div>

    <c:if test="${addPage.showPrimaryCarePhysicianCheck or addPage.showEmploymentStatus}">
        <div class="row mb-2 align-items-center">
            <c:if test="${addPage.showPrimaryCarePhysicianCheck}">
                <div class="col-sm-2 text-end">
                    <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.addFormClinical.labelHasPrimaryCarePhy"/>:</label>
                </div>
                <div class="col-sm-4">
                    <select name="HasPrimaryCarePhysician" class="form-select">
                        <option value="N/A" selected><fmt:message key="demographic.addFormClinical.optNA"/></option>
                        <option value="Yes"><fmt:message key="demographic.addFormClinical.optYes"/></option>
                        <option value="No"><fmt:message key="demographic.addFormClinical.optNo"/></option>
                    </select>
                </div>
            </c:if>
            <c:if test="${addPage.showEmploymentStatus}">
                <div class="col-sm-2 text-end">
                    <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.addFormClinical.labelEmploymentStatus"/>:</label>
                </div>
                <div class="col-sm-4">
                    <select name="EmploymentStatus" class="form-select">
                        <option value="N/A" selected><fmt:message key="demographic.addFormClinical.optNA"/></option>
                        <option value="FULL TIME"><fmt:message key="demographic.addFormClinical.optFullTime"/></option>
                        <option value="ODSP"><fmt:message key="demographic.addFormClinical.optODSP"/></option>
                        <option value="OW"><fmt:message key="demographic.addFormClinical.optOW"/></option>
                        <option value="PART TIME"><fmt:message key="demographic.addFormClinical.optPartTime"/></option>
                        <option value="UNEMPLOYED"><fmt:message key="demographic.addFormClinical.optUnemployed"/></option>
                    </select>
                </div>
            </c:if>
        </div>
    </c:if>

    <c:if test="${not empty addPage.customFieldRows}">
        <c:set var="customFieldCss" value="form-control"/>
        <h2 class="record-heading"><i class="fa-solid fa-sliders" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.msgCustom"/></h2>
        <c:forEach items="${addPage.customFieldRows}" var="row">
            <div class="row mb-2 align-items-center record-custom">
                <div class="col-sm-2 text-end"><label class="fw-bold col-form-label py-0"><carlos:encode value="${row.first.label}"/>:</label></div>
                <div class="col-sm-4">
                    <c:set var="customField" value="${row.first}"/>
                    <%@ include file="record-custom-field.jspf" %>
                </div>
                <div class="col-sm-2 text-end">
                    <c:choose>
                        <c:when test="${row.hasSecond}"><label class="fw-bold col-form-label py-0"><carlos:encode value="${row.second.label}"/>:</label></c:when>
                        <c:otherwise>&nbsp;</c:otherwise>
                    </c:choose>
                </div>
                <div class="col-sm-4">
                    <c:choose>
                        <c:when test="${row.hasSecond}">
                            <c:set var="customField" value="${row.second}"/>
                            <%@ include file="record-custom-field.jspf" %>
                        </c:when>
                        <c:otherwise>&nbsp;</c:otherwise>
                    </c:choose>
                </div>
            </div>
        </c:forEach>
    </c:if>
    <%@ include file="record-extension.jspf" %>

    <h2 class="record-heading"><i class="fa-solid fa-clock" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.msgWaitList"/></h2>
    <div class="row mb-2">
        <div class="col-12" id="waitListTbl">
            <div>
                <div class="row mb-2 align-items-center">
                    <div class="col-sm-2 text-end">
                        <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddarecordhtm.msgWaitList"/>:</label>
                    </div>
                    <div class="col-sm-4">
                        <select id="name_list_id" name="list_id" class="form-select">
                            <c:choose>
                                <c:when test="${addPage.waitingListAvailable}">
                                    <option value="0"><fmt:message key="demographic.addFormClinical.optSelectWaitList"/></option>
                                </c:when>
                                <c:otherwise>
                                    <option value="0"><fmt:message key="demographic.demographicaddarecordhtm.optCreateWaitList"/></option>
                                </c:otherwise>
                            </c:choose>
                            <c:forEach items="${addPage.waitingLists}" var="wln">
                                <option value="${carlos:forHtmlAttribute(wln.value)}"><carlos:encode value="${wln.label}"/></option>
                            </c:forEach>
                        </select>
                    </div>
                    <div class="col-sm-2 text-end">
                        <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddarecordhtm.msgWaitListNote"/>:</label>
                    </div>
                    <div class="col-sm-4">
                        <input type="text" id="waiting_list_note" name="waiting_list_note" class="form-control" ${addPage.waitingListAvailable ? '' : 'readonly'}>
                    </div>
                </div>
                <div class="row mb-2 align-items-center">
                    <div class="col-sm-2 text-end">
                        <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddarecordhtm.msgDateOfReq"/>:</label>
                    </div>
                    <div class="col-sm-4">
                        <div class="d-flex gap-1 align-items-center">
                            <input type="text" placeholder="${carlos:forHtmlAttribute(datePlaceholder)}"
                                   name="waiting_list_referral_date" id="waiting_list_referral_date"
                                   class="form-control" value="" size="12" ${addPage.waitingListAvailable ? '' : 'readonly'}>
                            <img src="${pageContext.request.contextPath}/images/cal.gif" id="referral_date_cal" alt="">
                        </div>
                    </div>
                </div>
            </div>
        </div>
    </div>

    <c:if test="${addPage.privateConsentEnabled}">
        <c:if test="${addPage.showProgramConsents}">
            <div class="row mb-2">
                <div class="col-12">
                    <div class="form-check">
                        <input type="checkbox" name="privacyConsent" value="yes" class="form-check-input" id="privacyConsentChk">
                        <label class="form-check-label fw-bold" for="privacyConsentChk"><fmt:message key="demographic.addFormClinical.optPrivacyConsentObtained"/></label>
                    </div>
                    <div class="form-check">
                        <input type="checkbox" name="informedConsent" value="yes" class="form-check-input" id="informedConsentChk">
                        <label class="form-check-label fw-bold" for="informedConsentChk"><fmt:message key="demographic.addFormClinical.optInformedConsentObtained"/></label>
                    </div>
                </div>
            </div>
        </c:if>

        <c:if test="${addPage.useNewPatientConsentModule}">
            <c:forEach items="${consentTypes}" var="consentType" varStatus="count">
                <c:set var="stableConsentKey" value="consent_${consentType.id}"/>
                <div class="row mb-2 align-items-start privacyConsentRow" id="privacyConsentRow_${count.index}">
                    <div class="col-sm-2 text-end">
                        <span class="fw-bold" id="consentName_${count.index}">${carlos:forHtml(consentType.name)}</span>
                    </div>
                    <div class="col-sm-6">
                        ${carlos:forHtml(consentType.description)}
                    </div>
                    <fieldset class="col-sm-4">
                        <legend class="visually-hidden">${carlos:forHtml(consentType.name)}</legend>
                        <div class="form-check form-check-inline">
                            <input type="radio" name="${carlos:forHtmlAttribute(consentType.type)}" id="optin_${carlos:forHtmlAttribute(stableConsentKey)}" value="0" class="form-check-input"/>
                            <label class="form-check-label" for="optin_${carlos:forHtmlAttribute(stableConsentKey)}"><fmt:message key="demographic.demographicaddrecordhtm.optIn"/></label>
                        </div>
                        <div class="form-check form-check-inline">
                            <input type="radio" name="${carlos:forHtmlAttribute(consentType.type)}" id="optout_${carlos:forHtmlAttribute(stableConsentKey)}" value="1" class="form-check-input"/>
                            <label class="form-check-label" for="optout_${carlos:forHtmlAttribute(stableConsentKey)}"><fmt:message key="demographic.demographicaddrecordhtm.optOut"/></label>
                        </div>
                        <input type="button" class="btn btn-outline-secondary btn-sm"
                               name="clearRadio_${carlos:forHtmlAttribute(stableConsentKey)}_btn"
                               data-record-click="clear-consent" data-consent="${carlos:forHtmlAttribute(consentType.type)}"
                               value="${carlos:forHtmlAttribute(clearConsentLabel)}"/>
                    </fieldset>
                </div>
            </c:forEach>
        </c:if>
    </c:if>

    <h2 class="record-heading"><i class="fa-solid fa-note-sticky" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.patientNotes"/></h2>
    <div class="row mb-2">
        <div class="col-12">
            <div class="row mb-2 align-items-center">
                <div class="col-sm-1 text-end" id="alertLbl">
                    <label class="fw-bold col-form-label py-0 text-danger"><fmt:message key="demographic.demographicaddrecordhtm.formAlert"/>:</label>
                </div>
                <div class="col-sm-11" id="alertCell">
                    <textarea id="cust3" name="cust3" class="form-control" rows="2"></textarea>
                </div>
            </div>
            <div class="row mb-2 align-items-center">
                <div class="col-sm-1 text-end" id="notesLbl">
                    <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formNotes"/>:</label>
                </div>
                <div class="col-sm-11" id="notesCell">
                    <textarea id="content" name="content" class="form-control" rows="2"></textarea>
                </div>
            </div>
        </div>
    </div>

    <c:if test="${not empty addPage.registrationIntakeEformId and addPage.registrationIntakeEformId ge 0}">
        <fmt:message key="demographic.demographiceditdemographic.btnEForm" var="eformTitle"/>
        <div class="row mb-2">
            <div class="col-12">
                <iframe id="eform_iframe" name="eform_iframe" class="record-intake-frame"
                        title="${carlos:forHtmlAttribute(eformTitle)}"
                        src="${pageContext.request.contextPath}/eform/efmshowform_data?fid=${carlos:forUriComponent(addPage.registrationIntakeEformId)}"
                        data-record-load="resize-frame"></iframe>
            </div>
        </div>
    </c:if>

    <div class="row record-submit">
        <div class="col-12">
            <input type="hidden" name="dboperation" value="add_record">
            <input type="hidden" name="displaymode" value="Add Record">
            <input type="submit" id="btnAddRecord" name="btnAddRecord" class="btn btn-primary"
                   value="${carlos:forHtmlAttribute(btnAddRecordLabel)}"/>
            <input type="button" id="btnSwipeCard" name="Button" class="btn btn-secondary"
                   value="${carlos:forHtmlAttribute(btnSwipeCardLabel)}"
                   data-record-click="swipe" data-url="${pageContext.request.contextPath}/demographic/ViewZdemographicSwipe">
            <input type="button" name="closeButton" class="btn btn-secondary"
                   value="${carlos:forHtmlAttribute(btnCancelLabel)}"
                   data-record-click="close">
        </div>
    </div>

</div><%-- /#addDemographicTbl --%>
</form>

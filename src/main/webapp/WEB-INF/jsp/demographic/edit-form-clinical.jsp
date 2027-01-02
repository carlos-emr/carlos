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

    Modifications by CARLOS Contributors, 2026.
    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%-- edit-form-clinical.jsp: Roster, consent, notes, toolbar --%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:message key="demographic.demographiceditdemographic.btnAddNew" var="addNewLabel"/>
<fmt:message key="demographic.demographiceditdemographic.clear" var="consentClearLabel"/>
<fmt:message key="demographic.demographiceditdemographic.btnUpdate" var="btnUpdateLabel"/>
<fmt:message key="demographic.demographiceditdemographic.msgExport" var="msgExportLabel"/>
<fmt:message key="demographic.demographiceditdemographic.btnAuditInfo" var="btnAuditInfoLabel"/>
<fmt:message key="demographic.demographiceditdemographic.btnSwipeCard" var="btnSwipeCardLabel"/>
<fmt:message key="global.btnBack" var="btnBackLabel"/>

    <c:if test="${editPage.clinicStatusEnabled}">
        <tr class="category_table_heading">
            <td colspan="4" class="alignLeft"><h3><i class="fa-solid fa-user-doctor" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.msgInternalProviders"/></h3></td>
        </tr>
        <tr class="valign-top">
            <td class="align-right nowrap">
                <b><c:choose>
                    <c:when test="${not empty editPage.customDoctorLabel}"><carlos:encode value="${editPage.customDoctorLabel}"/></c:when>
                    <c:otherwise><fmt:message key="demographic.demographiceditdemographic.formMRP"/></c:otherwise>
                </c:choose>: </b>
            </td>
            <td class="align-left">
                <select id="mrp" name="provider_no" ${editPage.providerNoDisabled ? 'disabled' : ''} class="edit-select-wide">
                    <option value=""></option>
                    <c:forEach items="${requestScope.mrpOptions}" var="option">
                        <option value="${carlos:forHtmlAttribute(option.providerNo)}" ${option.selected ? 'selected' : ''}>
                            <carlos:encode value="${option.name}"/><c:if test="${option.inactive}"> (<fmt:message key="admin.provider.formStatusInactive"/>)</c:if>
                        </option>
                    </c:forEach>
                </select>
            </td>
            <td class="align-right nowrap"><b><fmt:message key="demographic.demographiceditdemographic.formNurse"/>: </b></td>
            <td class="align-left">
                <select name="nurse" ${editPage.nurseDisabled ? 'disabled' : ''} class="edit-select-wide">
                    <option value=""></option>
                    <c:forEach items="${requestScope.nurseOptions}" var="option">
                        <option value="${carlos:forHtmlAttribute(option.providerNo)}" ${option.selected ? 'selected' : ''}>
                            <carlos:encode value="${option.name}"/><c:if test="${option.inactive}"> (<fmt:message key="admin.provider.formStatusInactive"/>)</c:if>
                        </option>
                    </c:forEach>
                </select>
            </td>
        </tr>
        <tr class="valign-top">
            <td class="align-right nowrap"><b><fmt:message key="demographic.demographiceditdemographic.formMidwife"/>: </b></td>
            <td class="align-left">
                <select name="midwife" ${editPage.midwifeDisabled ? 'disabled' : ''} class="edit-select-wide">
                    <option value=""></option>
                    <c:forEach items="${requestScope.midwifeOptions}" var="option">
                        <option value="${carlos:forHtmlAttribute(option.providerNo)}" ${option.selected ? 'selected' : ''}>
                            <carlos:encode value="${option.name}"/><c:if test="${option.inactive}"> (<fmt:message key="admin.provider.formStatusInactive"/>)</c:if>
                        </option>
                    </c:forEach>
                </select>
            </td>
            <td class="align-right"><b><fmt:message key="demographic.demographiceditdemographic.formResident"/>:</b></td>
            <td class="align-left">
                <select name="resident" class="edit-select-wide" ${editPage.residentDisabled ? 'disabled' : ''}>
                    <option value=""></option>
                    <c:forEach items="${requestScope.residentOptions}" var="option">
                        <option value="${carlos:forHtmlAttribute(option.providerNo)}" ${option.selected ? 'selected' : ''}>
                            <carlos:encode value="${option.name}"/><c:if test="${option.inactive}"> (<fmt:message key="admin.provider.formStatusInactive"/>)</c:if>
                        </option>
                    </c:forEach>
                </select>
            </td>
        </tr>
        <tr class="valign-top">
            <td class="align-right nowrap"><b><fmt:message key="demographic.demographiceditdemographic.formRefDoc"/>: </b></td>
            <td class="align-left">
                <c:choose>
                    <c:when test="${editPage.useReferralDoctorList}">
                        <select name="r_doctor" ${editPage.rDoctorDisabled ? 'disabled' : ''} data-record-change="referral" class="edit-select-wide">
                            <option value=""></option>
                            <c:forEach items="${editPage.referralDoctorOptions}" var="option">
                                <option data-referral-no="${carlos:forHtmlAttribute(option.referralNo)}"
                                        value="${carlos:forHtmlAttribute(option.value)}"
                                        ${option.selected ? 'selected' : ''}><carlos:encode value="${option.label}"/></option>
                            </c:forEach>
                        </select>
                    </c:when>
                    <c:otherwise>
                        <input type="text" name="r_doctor" size="30" maxlength="40" ${editPage.rDoctorDisabled ? 'disabled' : ''}
                               value="${carlos:forHtmlAttribute(editPage.rd)}">
                    </c:otherwise>
                </c:choose>
            </td>
            <td class="align-right nowrap"><b><fmt:message key="demographic.demographiceditdemographic.formRefDocNo"/>: </b></td>
            <td class="align-left">
                <input type="text" name="r_doctor_ohip" ${editPage.rDoctorOhipDisabled ? 'disabled' : ''}
                       size="20" maxlength="6" value="${carlos:forHtmlAttribute(editPage.rdohip)}">
                <c:if test="${editPage.ontario}">
                    <a href="#" data-record-click="referral-search"><fmt:message key="demographic.demographiceditdemographic.btnSearch"/> #</a>
                </c:if>
            </td>
        </tr>
    </c:if>

    <c:if test="${editPage.rosteringEnabled}">
        <tr class="category_table_heading">
            <td colspan="4" class="alignLeft"><h3><i class="fa-solid fa-hospital" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.msgClinicStatus"/></h3></td>
        </tr>
        <tr class="valign-top">
            <td class="align-right nowrap"><b><fmt:message key="demographic.demographiceditdemographic.formRosterStatus"/>: </b></td>
            <td class="align-left">
                <input type="hidden" name="initial_rosterstatus" value="${carlos:forHtmlAttribute(editPage.rosterStatus)}"/>
                <select id="roster_status" name="roster_status" class="edit-select-status"
                        ${editPage.rosterStatusDisabled ? 'disabled' : ''} data-record-change="roster">
                    <option value=""></option>
                    <option value="RO" ${editPage.rosterStatus eq 'RO' ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.optRostered"/></option>
                    <option value="TE" ${editPage.rosterStatus eq 'TE' ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.optTerminated"/></option>
                    <option value="FS" ${editPage.rosterStatus eq 'FS' ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.optFeeService"/></option>
                    <c:forEach items="${editPage.rosterStatuses}" var="status">
                        <option value="${carlos:forHtmlAttribute(status)}" ${editPage.rosterStatus eq status ? 'selected' : ''}><carlos:encode value="${status}"/></option>
                    </c:forEach>
                </select>
                <c:if test="${editPage.canReadAdminDemographic}">
                    <input type="button" data-record-click="new-status1" value="${carlos:forHtmlAttribute(addNewLabel)}">
                </c:if>
            </td>
            <td class="align-right nowrap"><b><fmt:message key="demographic.demographiceditdemographic.DateJoined"/>: </b></td>
            <td class="align-left">
                <input type="text" name="roster_date_year" size="4" maxlength="4" value="${carlos:forHtmlAttribute(editPage.rosterDate.year)}">
                <input type="text" name="roster_date_month" size="2" maxlength="2" value="${carlos:forHtmlAttribute(editPage.rosterDate.month)}">
                <input type="text" name="roster_date_day" size="2" maxlength="2" value="${carlos:forHtmlAttribute(editPage.rosterDate.day)}">
            </td>
        </tr>
        <tr class="valign-top">
            <td class="align-right nowrap"><b><fmt:message key="demographic.demographiceditdemographic.RosterEnrolledTo"/>: </b></td>
            <td class="align-left">
                <select id="enrolledTo" name="roster_enrolled_to" ${editPage.rosterEnrolledToDisabled ? 'disabled' : ''} class="edit-select-wide">
                    <option value=""></option>
                    <c:forEach items="${requestScope.enrolledToOptions}" var="option">
                        <option value="${carlos:forHtmlAttribute(option.providerNo)}" ${option.selected ? 'selected' : ''}>
                            <carlos:encode value="${option.name}"/><c:if test="${option.inactive}"> (<fmt:message key="admin.provider.formStatusInactive"/>)</c:if>
                        </option>
                    </c:forEach>
                </select>
            </td>
            <td class="align-right nowrap"></td>
            <td class="align-left" colspan="3"></td>
        </tr>
        <tr class="valign-top">
            <td class="align-right nowrap"><b><fmt:message key="demographic.demographiceditdemographic.RosterTerminationDate"/>: </b></td>
            <td class="align-left">
                <input type="text" placeholder="yyyy" name="roster_termination_date_year" size="4" maxlength="4" value="${carlos:forHtmlAttribute(editPage.rosterTerminationDate.year)}">
                <input type="text" placeholder="mm" name="roster_termination_date_month" size="2" maxlength="2" value="${carlos:forHtmlAttribute(editPage.rosterTerminationDate.month)}">
                <input type="text" placeholder="dd" name="roster_termination_date_day" size="2" maxlength="2" value="${carlos:forHtmlAttribute(editPage.rosterTerminationDate.day)}">
            </td>
            <td class="align-right nowrap"><b><fmt:message key="demographic.demographiceditdemographic.RosterTerminationReason"/>: </b></td>
            <td class="align-left" colspan="3">
                <select name="roster_termination_reason" class="edit-select-wide">
                    <option value=""><fmt:message key="global.na"/></option>
                    <c:forEach items="${editPage.terminationReasonOptions}" var="reason">
                        <option value="${carlos:forHtmlAttribute(reason.value)}" ${reason.selected ? 'selected' : ''}><carlos:encode value="${reason.label}"/></option>
                    </c:forEach>
                    <c:if test="${not empty editPage.unlistedTerminationReason}"><option value="${carlos:forHtmlAttribute(editPage.unlistedTerminationReason)}" selected>${carlos:forHtml(editPage.unlistedTerminationReason)}</option></c:if>
                </select>
            </td>
        </tr>
    </c:if>

    <tr class="valign-top">
        <td class="align-right"><b><fmt:message key="demographic.demographiceditdemographic.formPatientStatus"/>:</b></td>
        <td class="align-left">
            <input type="hidden" name="initial_patientstatus" value="${carlos:forHtmlAttribute(editPage.patientStatus)}">
            <select name="patient_status" class="edit-select-status"
                    ${editPage.patientStatusDisabled ? 'disabled' : ''} data-record-change="update-patient-status-date">
                <option value="AC" ${editPage.patientStatus eq 'AC' ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.optActive"/></option>
                <option value="IN" ${editPage.patientStatus eq 'IN' ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.optInActive"/></option>
                <option value="DE" ${editPage.patientStatus eq 'DE' ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.optDeceased"/></option>
                <option value="MO" ${editPage.patientStatus eq 'MO' ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.optMoved"/></option>
                <option value="FI" ${editPage.patientStatus eq 'FI' ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.optFired"/></option>
                <c:forEach items="${editPage.patientStatuses}" var="status">
                    <option value="${carlos:forHtmlAttribute(status)}" ${editPage.patientStatus eq status ? 'selected' : ''}><carlos:encode value="${status}"/></option>
                </c:forEach>
            </select>
            <c:if test="${editPage.canReadAdminDemographic}">
                <input type="button" data-record-click="new-status" value="${carlos:forHtmlAttribute(addNewLabel)}">
            </c:if>
        </td>
        <td class="align-right nowrap"><b><fmt:message key="demographic.demographiceditdemographic.PatientStatusDate"/>: </b></td>
        <td class="align-left">
            <input type="text" placeholder="yyyy" name="patientstatus_date_year" size="4" maxlength="4" value="${carlos:forHtmlAttribute(editPage.patientStatusDate.year)}">
            <input type="text" placeholder="mm" name="patientstatus_date_month" size="2" maxlength="2" value="${carlos:forHtmlAttribute(editPage.patientStatusDate.month)}">
            <input type="text" placeholder="dd" name="patientstatus_date_day" size="2" maxlength="2" value="${carlos:forHtmlAttribute(editPage.patientStatusDate.day)}">
        </td>
    </tr>

    <tr>
        <c:choose>
            <c:when test="${not editPage.phuHidden}">
                <td class="align-right"><b><fmt:message key="demographic.demographiceditdemographic.formPHU"/>:</b></td>
                <td class="align-left">
                    <select id="PHU" name="PHU">
                        <option value=""><fmt:message key="demographic.demographiceditdemographic.optSelectBelow"/></option>
                        <c:forEach items="${editPage.phuOptions}" var="item">
                            <option value="${carlos:forHtmlAttribute(item.value)}" ${item.selected ? 'selected="selected"' : ''}><carlos:encode value="${item.label}"/></option>
                        </c:forEach>
                        <c:choose>
                            <c:when test="${empty editPage.unlistedHealthUnit}"></c:when>
                            <c:when test="${empty editPage.inactiveHealthUnitName}"><option value="${carlos:forHtmlAttribute(editPage.unlistedHealthUnit)}" selected>${carlos:forHtml(editPage.unlistedHealthUnit)}</option></c:when>
                            <c:otherwise><option data-retired="true" value="${carlos:forHtmlAttribute(editPage.unlistedHealthUnit)}" selected>${carlos:forHtml(editPage.inactiveHealthUnitName)} (<fmt:message key="admin.provider.formStatusInactive"/>)</option></c:otherwise>
                        </c:choose>
                    </select>
                </td>
            </c:when>
            <c:otherwise>
                <td class="align-right"></td>
                <td class="align-left"></td>
            </c:otherwise>
        </c:choose>
        <td class="align-right"><b><fmt:message key="demographic.demographiceditdemographic.formChartNo"/>:</b></td>
        <td class="align-left">
            <input type="text" name="chart_no" size="30" value="${carlos:forHtmlAttribute(editPage.chartNo)}" ${editPage.chartNoDisabled ? 'disabled' : ''}>
        </td>
    </tr>

    <tr>
        <td class="align-right"><b><fmt:message key="web.record.details.archivedPaperChart"/>: </b></td>
        <td class="align-left">
            <select name="paper_chart_archived" id="paper_chart_archived"
                    ${editPage.paperChartArchivedDisabled ? 'disabled' : ''} data-record-change="update-paper-archive">
                <option value="" ${empty editPage.paperChartArchived ? 'selected' : ''}></option>
                <option value="NO" ${editPage.paperChartArchived eq 'NO' ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.paperChartIndicator.no"/></option>
                <option value="YES" ${editPage.paperChartArchived eq 'YES' ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.paperChartIndicator.yes"/></option>
            </select>
            <input type="text" placeholder="yyyy-mm-dd" name="paper_chart_archived_date" id="paper_chart_archived_date"
                   value="${carlos:forHtmlAttribute(editPage.paperChartArchivedDate)}">
            <img src="${pageContext.request.contextPath}/images/cal.gif" id="archive_date_cal" alt="">
            <input type="hidden" name="paper_chart_archived_program" id="paper_chart_archived_program"
                   value="${carlos:forHtmlAttribute(editPage.paperChartArchivedProgram)}"/>
        </td>
        <td></td>
        <td></td>
    </tr>

    <tr class="valign-top">
        <td class="align-right nowrap"><b><fmt:message key="demographic.demographiceditdemographic.formDateJoined1"/>: </b></td>
        <td class="align-left">
            <input type="text" name="date_joined_year" size="4" maxlength="4" placeholder="yyyy" value="${carlos:forHtmlAttribute(editPage.dateJoined.year)}">
            <input type="text" placeholder="mm" name="date_joined_month" size="2" maxlength="2" value="${carlos:forHtmlAttribute(editPage.dateJoined.month)}">
            <input type="text" placeholder="dd" name="date_joined_date" size="2" maxlength="2" value="${carlos:forHtmlAttribute(editPage.dateJoined.day)}">
        </td>
        <td class="align-right"><b><fmt:message key="demographic.demographiceditdemographic.formEndDate"/>: </b></td>
        <td class="align-left">
            <input type="text" name="end_date_year" placeholder="yyyy" size="4" maxlength="4" value="${carlos:forHtmlAttribute(editPage.endDate.year)}">
            <input placeholder="mm" type="text" name="end_date_month" size="2" maxlength="2" value="${carlos:forHtmlAttribute(editPage.endDate.month)}">
            <input type="text" placeholder="dd" name="end_date_date" size="2" maxlength="2" value="${carlos:forHtmlAttribute(editPage.endDate.day)}">
        </td>
    </tr>

    <c:if test="${editPage.showPrimaryCarePhysicianCheck or editPage.showEmploymentStatus}">
        <tr class="valign-top">
            <c:if test="${editPage.showPrimaryCarePhysicianCheck}">
                <td class="align-right"><b><fmt:message key="web.record.details.hasPrimaryCarePhysician"/>:</b></td>
                <td class="align-left">
                    <select name="HasPrimaryCarePhysician">
                        <option value="N/A" ${editPage.hasPrimaryCarePhysician eq 'N/A' ? 'selected' : ''}><fmt:message key="demographic.addFormClinical.optNA"/></option>
                        <option value="Yes" ${editPage.hasPrimaryCarePhysician eq 'Yes' ? 'selected' : ''}><fmt:message key="demographic.addFormClinical.optYes"/></option>
                        <option value="No" ${editPage.hasPrimaryCarePhysician eq 'No' ? 'selected' : ''}><fmt:message key="demographic.addFormClinical.optNo"/></option>
                    </select>
                </td>
            </c:if>
            <c:if test="${editPage.showEmploymentStatus}">
                <td class="align-right"><b><fmt:message key="web.record.details.employmentStatus"/>:</b></td>
                <td class="align-left">
                    <select name="EmploymentStatus">
                        <option value="N/A" ${editPage.employmentStatus eq 'N/A' ? 'selected' : ''}><fmt:message key="demographic.addFormClinical.optNA"/></option>
                        <option value="FULL TIME" ${editPage.employmentStatus eq 'FULL TIME' ? 'selected' : ''}><fmt:message key="demographic.addFormClinical.optFullTime"/></option>
                        <option value="ODSP" ${editPage.employmentStatus eq 'ODSP' ? 'selected' : ''}><fmt:message key="demographic.addFormClinical.optODSP"/></option>
                        <option value="OW" ${editPage.employmentStatus eq 'OW' ? 'selected' : ''}><fmt:message key="demographic.addFormClinical.optOW"/></option>
                        <option value="PART TIME" ${editPage.employmentStatus eq 'PART TIME' ? 'selected' : ''}><fmt:message key="demographic.addFormClinical.optPartTime"/></option>
                        <option value="UNEMPLOYED" ${editPage.employmentStatus eq 'UNEMPLOYED' ? 'selected' : ''}><fmt:message key="demographic.addFormClinical.optUnemployed"/></option>
                    </select>
                </td>
            </c:if>
        </tr>
    </c:if>

    <c:if test="${not empty editPage.customFieldRows}">
        <c:set var="customFieldCss" value=""/>
        <tr class="category_table_heading">
            <td colspan="4" class="alignLeft"><h3><i class="fa-solid fa-sliders" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.msgCustom"/></h3></td>
        </tr>
        <c:forEach items="${editPage.customFieldRows}" var="row">
            <tr class="valign-top">
                <td class="align-right"><b><carlos:encode value="${row.first.label}" context="html"/> : </b></td>
                <td class="align-left" data-custom-select-name="${carlos:forHtmlAttribute(row.first.key)}">
                    <c:set var="customField" value="${row.first}"/>
                    <%@ include file="record-custom-field.jspf" %>
                    <input type="hidden" name="${carlos:forHtmlAttribute(row.first.key)}Orig" value="${carlos:forHtmlAttribute(row.first.savedValue)}"/>
                </td>
                <c:choose>
                    <c:when test="${row.hasSecond}">
                        <td class="align-right"><b><carlos:encode value="${row.second.label}"/>:</b></td>
                        <td class="align-left" data-custom-select-name="${carlos:forHtmlAttribute(row.second.key)}">
                            <c:set var="customField" value="${row.second}"/>
                            <%@ include file="record-custom-field.jspf" %>
                            <input type="hidden" name="${carlos:forHtmlAttribute(row.second.key)}Orig" value="${carlos:forHtmlAttribute(row.second.savedValue)}"/>
                        </td>
                    </c:when>
                    <c:otherwise>
                        <td>&nbsp;</td>
                        <td>&nbsp;</td>
                    </c:otherwise>
                </c:choose>
            </tr>
        </c:forEach>
    </c:if>

    <c:if test="${editPage.privateConsentEnabled}">
        <tr class="valign-top">
            <td colspan="4">
                <table role="presentation" id="privacyConsentTable">
                    <tr id="privacyConsentHeading" class="category_table_heading"
                        <c:if test="${not masterRecord.programConsent and empty consentTypes}">hidden</c:if>>
                        <td class="alignLeft" colspan="4"><h3><i class="fa-solid fa-file-signature" aria-hidden="true"></i> <fmt:message key="web.record.details.privacyConsent"/></h3></td>
                    </tr>
                    <c:if test="${masterRecord.programConsent}">
                        <tr>
                            <td class="edit-consent-program-col">
                                <input type="hidden" name="usSignedOrig" value="${carlos:forHtmlAttribute(editPage.usSignedOrig)}"/>
                                <input type="hidden" name="privacyConsentOrig" value="${carlos:forHtmlAttribute(editPage.privacyConsent)}"/>
                                <input type="hidden" name="informedConsentOrig" value="${carlos:forHtmlAttribute(editPage.informedConsent)}"/>
                                <input type="checkbox" name="privacyConsent" id="privacyConsent" value="yes" ${editPage.privacyConsent eq 'yes' ? 'checked' : ''}>
                                <label class="fw-bold" for="privacyConsent"><fmt:message key="demographic.addFormClinical.optPrivacyConsentObtained"/></label>
                            </td>
                            <td>&nbsp;</td>
                        </tr>
                        <tr>
                            <td>
                                <input type="checkbox" name="informedConsent" id="informedConsent" value="yes" ${editPage.informedConsent eq 'yes' ? 'checked' : ''}>
                                <label class="fw-bold" for="informedConsent"><fmt:message key="demographic.addFormClinical.optInformedConsentObtained"/></label>
                            </td>
                        </tr>
                        <tr>
                            <td>
                                <div id="usSigned">
                                    <input type="radio" name="usSigned" id="usSignedYes" value="signed" ${editPage.usSigned eq 'signed' ? 'checked' : ''}>
                                    <label class="fw-bold" for="usSignedYes"><fmt:message key="demographic.addFormPersonal.optUsConsentSigned"/></label>
                                    <input type="radio" name="usSigned" id="usSignedNo" value="unsigned" ${editPage.usSigned eq 'unsigned' ? 'checked' : ''}>
                                    <label class="fw-bold" for="usSignedNo"><fmt:message key="demographic.addFormPersonal.optUsConsentNotSigned"/></label>
                                </div>
                            </td>
                        </tr>
                    </c:if>

                    <c:if test="${editPage.newPatientConsentEnabled}">
                        <c:forEach items="${consentTypes}" var="consentType" varStatus="count">
                            <c:set var="patientConsent" value=""/>
                            <c:forEach items="${patientConsents}" var="consent">
                                <c:if test="${consent.consentType.id eq consentType.id}">
                                    <c:set var="patientConsent" value="${consent}"/>
                                </c:if>
                            </c:forEach>
                            <tr class="privacyConsentRow" id="${count.index}">
                                <td class="alignRight edit-consent-label-col">
                                    <div id="consentName_${count.index}" class="fw-bold">${carlos:forHtml(consentType.name)}</div>
                                    <c:if test="${not empty patientConsent and not empty patientConsent.optout}">
                                        <c:choose>
                                            <c:when test="${patientConsent.optout}">
                                                <fmt:formatDate value="${patientConsent.optoutDate}" pattern="yyyy-MM-dd" var="formattedOptoutDate"/>
                                                <fmt:message key="demographic.demographiceditdemographic.consentStatusOptedOut" var="consentOptOutText"><fmt:param value="${empty formattedOptoutDate ? '' : formattedOptoutDate}"/></fmt:message>
                                                <div id="consentDate_${carlos:forHtmlAttribute(consentType.type)}" class="edit-consent-optout"><carlos:encode value="${consentOptOutText}"/></div>
                                            </c:when>
                                            <c:otherwise>
                                                <fmt:formatDate value="${patientConsent.consentDate}" pattern="yyyy-MM-dd" var="formattedConsentDate"/>
                                                <fmt:message key="demographic.demographiceditdemographic.consentStatusConsented" var="consentInText"><fmt:param value="${empty formattedConsentDate ? '' : formattedConsentDate}"/></fmt:message>
                                                <div id="consentDate_${carlos:forHtmlAttribute(consentType.type)}" class="edit-consent-optin"><carlos:encode value="${consentInText}"/></div>
                                            </c:otherwise>
                                        </c:choose>
                                    </c:if>
                                </td>
                                <td colspan="2" class="edit-consent-desc-col">${carlos:forHtml(consentType.description)}</td>
                                <td class="edit-consent-actions-col">
                                    <fieldset>
                                        <legend class="visually-hidden">${carlos:forHtml(consentType.name)}</legend>
                                        <input type="radio" name="${carlos:forHtmlAttribute(consentType.type)}"
                                               id="optin_${carlos:forHtmlAttribute(consentType.type)}" value="0"
                                               <c:if test="${not empty patientConsent and not empty patientConsent.optout and not patientConsent.optout}">checked</c:if>/>
                                        <label for="optin_${carlos:forHtmlAttribute(consentType.type)}"><fmt:message key="demographic.demographiceditdemographic.optIn"/></label>
                                        <input type="radio" name="${carlos:forHtmlAttribute(consentType.type)}"
                                               id="optout_${carlos:forHtmlAttribute(consentType.type)}" value="1"
                                               <c:if test="${not empty patientConsent and not empty patientConsent.optout and patientConsent.optout}">checked</c:if>/>
                                        <label for="optout_${carlos:forHtmlAttribute(consentType.type)}"><fmt:message key="demographic.demographiceditdemographic.optOut"/></label>
                                        <input type="button" name="clearRadio_${carlos:forHtmlAttribute(consentType.type)}_btn"
                                               data-record-click="clear-consent" data-consent="${carlos:forHtmlAttribute(consentType.type)}"
                                               value="${carlos:forHtmlAttribute(consentClearLabel)}"/>
                                        <input type="hidden" name="consentPreset_${carlos:forHtmlAttribute(consentType.type)}"
                                               id="consentPreset_${carlos:forHtmlAttribute(consentType.type)}" value="${not empty patientConsent}"/>
                                        <input type="hidden" name="deleteConsent_${carlos:forHtmlAttribute(consentType.type)}"
                                               id="deleteConsent_${carlos:forHtmlAttribute(consentType.type)}" value="0"/>
                                    </fieldset>
                                </td>
                            </tr>
                        </c:forEach>
                    </c:if>
                </table>
            </td>
        </tr>
    </c:if>

    <c:if test="${editPage.meditechIdEnabled}">
        <tr>
            <td class="align-right"><b>Meditech ID: </b></td>
            <td class="align-left">
                <input type="text" name="meditech_id" size="30" value="${carlos:forHtmlAttribute(editPage.meditechId)}">
                <input type="hidden" name="meditech_idOrig" value="${carlos:forHtmlAttribute(editPage.meditechId)}">
            </td>
            <td></td>
            <td></td>
        </tr>
    </c:if>

    <c:if test="${editPage.waitingListEnabled}">
        <tr class="valign-top">
            <td colspan="4">
                <table role="presentation" class="w-100" id="waitingListTable">
                    <tr id="waitingListHeading" class="category_table_heading">
                        <td colspan="4" class="alignLeft"><h3><i class="fa-solid fa-clock" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.msgWaitList"/></h3></td>
                    </tr>
                    <tr>
                        <td class="align-right nowrap"><b><fmt:message key="demographic.demographiceditdemographic.msgWaitList"/>:</b></td>
                        <td class="align-left">
                            <input type="hidden" name="wlId" value="${carlos:forHtmlAttribute(editPage.waitingListId)}">
                            <select name="list_id">
                                <c:choose>
                                    <c:when test="${editPage.waitingListEditable}">
                                        <option value="0"><fmt:message key="demographic.demographiceditdemographic.optSelectWaitList"/></option>
                                    </c:when>
                                    <c:otherwise>
                                        <option value="0"><fmt:message key="demographic.demographiceditdemographic.optCreateWaitList"/></option>
                                    </c:otherwise>
                                </c:choose>
                                <c:forEach items="${requestScope.selectableWaitingLists}" var="wln">
                                    <option value="${carlos:forHtmlAttribute(wln.id)}" ${wln.id.toString() eq editPage.waitingListSelectedId ? 'selected' : ''}><carlos:encode value="${wln.name}" context="html"/></option>
                                </c:forEach>
                            </select>
                        </td>
                        <td class="align-right nowrap"><b><fmt:message key="demographic.demographiceditdemographic.msgWaitListNote"/>: </b></td>
                        <td class="align-left">
                            <input type="text" name="waiting_list_note" value="${carlos:forHtmlAttribute(editPage.waitingListNote)}" ${editPage.waitingListEditable ? '' : 'readonly'}>
                        </td>
                    </tr>
                    <tr>
                        <td class="align-right nowrap"><b><fmt:message key="demographic.demographiceditdemographic.msgDateOfReq"/>: </b></td>
                        <td class="align-left">
                            <input type="text" placeholder="yyyy-mm-dd" name="waiting_list_referral_date" id="waiting_list_referral_date"
                                   size="11" value="${carlos:forHtmlAttribute(editPage.waitingListReferralDate)}" ${editPage.waitingListEditable ? '' : 'readonly'}>
                            <img src="${pageContext.request.contextPath}/images/cal.gif" id="referral_date_cal" alt="">
                        </td>
                        <td></td>
                        <td></td>
                    </tr>
                </table>
            </td>
        </tr>
    </c:if>

    <c:if test="${editPage.healthCareTeamEnabled}">
        <tr>
            <td colspan="4">
                <jsp:include page="/WEB-INF/jsp/demographic/manageHealthCareTeam.jsp">
                    <jsp:param name="demographicNo" value="${editPage.demographicNo}"/>
                </jsp:include>
            </td>
        </tr>
    </c:if>

    <tr class="valign-top">
        <td colspan="4">
            <table role="presentation" id="rxinteractionTable" class="w-100">
                <tr class="category_table_heading">
                    <td class="alignLeft" colspan="4"><h3><i class="fa-solid fa-pills" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.rxInteractionWarningLevel"/></h3></td>
                </tr>
                <tr>
                    <td class="alignRight"><strong><fmt:message key="demographic.demographiceditdemographic.level"/></strong></td>
                    <td>
                        <input type="hidden" name="rxInteractionWarningLevelOrig" value="${carlos:forHtmlAttribute(editPage.warningLevelOrig)}"/>
                        <select id="rxInteractionWarningLevel" name="rxInteractionWarningLevel">
                            <option value="0" ${editPage.warningLevel eq '0' ? 'selected="selected"' : ''}><fmt:message key="demographic.demographiceditdemographic.notSpecified"/></option>
                            <option value="1" ${editPage.warningLevel eq '1' ? 'selected="selected"' : ''}><fmt:message key="demographic.demographiceditdemographic.low"/></option>
                            <option value="2" ${editPage.warningLevel eq '2' ? 'selected="selected"' : ''}><fmt:message key="demographic.demographiceditdemographic.medium"/></option>
                            <option value="3" ${editPage.warningLevel eq '3' ? 'selected="selected"' : ''}><fmt:message key="demographic.demographiceditdemographic.high"/></option>
                            <option value="4" ${editPage.warningLevel eq '4' ? 'selected="selected"' : ''}><fmt:message key="demographic.demographiceditdemographic.none"/></option>
                        </select>
                    </td>
                    <td></td>
                    <td></td>
                </tr>
            </table>
        </td>
    </tr>

    <tr>
        <td class="nowrap" colspan="4">
            <table role="presentation" class="w-100" id="demographicPatientNotes">
                <tr id="paitientNotesHeading" class="category_table_heading">
                    <td colspan="4" class="alignLeft"><h3><i class="fa-solid fa-note-sticky" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.patientNotes"/></h3></td>
                </tr>
                <tr>
                    <td class="edit-alert-label-col align-right"><b><fmt:message key="demographic.demographiceditdemographic.formAlert"/>: </b></td>
                    <td><textarea name="alert" class="edit-notes-area" rows="8"><carlos:encode value="${editPage.alert}" context="html"/></textarea></td>
                    <td class="align-right"><b><fmt:message key="demographic.demographiceditdemographic.formNotes"/>: </b></td>
                    <td><textarea name="notes" class="edit-notes-area" rows="8"><carlos:encode value="${editPage.notes}" context="html"/></textarea></td>
                </tr>
            </table>
        </td>
    </tr>

</table>

                </td>
            </tr>
            <tr class="darkPurple">
                <td>
                    <input type="hidden" name="dboperation" value="update_record">
                    <input type="hidden" name="displaymode" value="Update Record">

                    <div class="toolbar-row toolbar-primary">
                        <div class="toolbar-left">
                            <span id="updateButton" style="display: none;">
                                <c:if test="${requestScope.masterRecordEditable}">
                                    <input type="submit" class="btn-toolbar-update" value="${carlos:forHtmlAttribute(btnUpdateLabel)}">
                                </c:if>
                            </span>
                            <c:if test="${requestScope.masterRecord.cdsExportVisible}">
                                <c:set var="cdsExportUrl" value="${pageContext.request.contextPath}/form/cdsExport#patient=${carlos:forUriComponent(editPage.demographicNo)}"/>
                                <input type="button" class="btn-toolbar-secondary" value="${carlos:forHtmlAttribute(msgExportLabel)}"
                                       data-record-click="open" data-url="${carlos:forHtmlAttribute(cdsExportUrl)}"/>
                            </c:if>
                            <input type="button" class="btn-toolbar-secondary" value="${carlos:forHtmlAttribute(btnAuditInfoLabel)}"
                                   data-record-click="open" data-url="${pageContext.request.contextPath}/demographic/ViewDemographicAudit?demographic_no=${carlos:forUriComponent(editPage.demographicNo)}"/>
                        </div>
                        <div class="toolbar-right">
                            <c:if test="${requestScope.masterRecordEditable}">
                                <span id="swipeButtonBottom">
                                    <input type="button" name="Button" class="btn-toolbar-secondary" value="${carlos:forHtmlAttribute(btnSwipeCardLabel)}"
                                           data-record-click="swipe" data-url="${pageContext.request.contextPath}/demographic/ViewZdemographicSwipe">
                                </span>
                            </c:if>
                            <div class="dropdown">
                                <button class="btn-toolbar-secondary dropdown-toggle" type="button" data-bs-toggle="dropdown" aria-expanded="false">
                                    <fmt:message key="demographic.demographiceditdemographic.printAndLabels"/>
                                </button>
                                <ul class="dropdown-menu dropdown-menu-end">
                                    <c:if test="${editPage.canReadReport}">
                                        <li><a class="dropdown-item" href="${pageContext.request.contextPath}/report/ViewGenerateLetters?demo=${carlos:forUriComponent(editPage.demographicNo)}" target="_blank" rel="noopener"><fmt:message key="report.GenerateLetters.title"/></a></li>
                                    </c:if>
                                    <li><a class="dropdown-item" href="#" data-popup="page" data-height="400" data-width="700" data-popup-url="${carlos:forHtmlAttribute(editPage.printEnvelopeUrl)}${carlos:forUriComponent(editPage.demographicNo)}"><fmt:message key="demographic.demographiceditdemographic.btnCreatePDFEnvelope"/></a></li>
                                    <li><a class="dropdown-item" href="#" data-popup="page" data-height="400" data-width="700" data-popup-url="${carlos:forHtmlAttribute(editPage.printLabelUrl)}${carlos:forUriComponent(editPage.demographicNo)}&amp;appointment_no=${carlos:forUriComponent(editPage.appointment)}"><fmt:message key="demographic.demographiceditdemographic.btnCreatePDFLabel"/></a></li>
                                    <li><a class="dropdown-item" href="#" data-popup="page" data-height="400" data-width="700" data-popup-url="${carlos:forHtmlAttribute(editPage.printAddressLabelUrl)}${carlos:forUriComponent(editPage.demographicNo)}"><fmt:message key="demographic.demographiceditdemographic.btnCreatePDFAddressLabel"/></a></li>
                                    <li><a class="dropdown-item" href="#" data-popup="page" data-height="400" data-width="700" data-popup-url="${carlos:forHtmlAttribute(editPage.printChartLabelUrl)}${carlos:forUriComponent(editPage.demographicNo)}"><fmt:message key="demographic.demographiceditdemographic.btnCreatePDFChartLabel"/></a></li>
                                    <c:if test="${editPage.showSexualHealthLabel}">
                                        <li><a class="dropdown-item" href="#" data-popup="page" data-height="400" data-width="700" data-popup-url="${carlos:forHtmlAttribute(editPage.printSexHealthLabelUrl)}${carlos:forUriComponent(editPage.demographicNo)}"><fmt:message key="demographic.demographiceditdemographic.btnCreatePublicHealthLabel"/></a></li>
                                    </c:if>
                                    <li><a class="dropdown-item" href="#" data-popup="page" data-height="600" data-width="800" data-popup-url="${carlos:forHtmlAttribute(editPage.printHtmlLabelUrl)}${carlos:forUriComponent(editPage.demographicNo)}"><fmt:message key="demographic.demographiceditdemographic.btnPrintLabel"/></a></li>
                                    <li><a class="dropdown-item" href="#" data-popup="page" data-height="400" data-width="700" data-popup-url="${carlos:forHtmlAttribute(editPage.printLabLabelUrl)}${carlos:forUriComponent(editPage.demographicNo)}"><fmt:message key="demographic.demographiceditdemographic.btnClientLabLabel"/></a></li>
                                </ul>
                            </div>
                            <input type="button" name="Button" id="cancelButton" class="btn-toolbar-back"
                                   value="${carlos:forHtmlAttribute(btnBackLabel)}" data-record-click="close">
                        </div>
                    </div>
                </td>
            </tr>
        </table>
    </form>

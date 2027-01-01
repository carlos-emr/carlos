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
<%-- Modifications by CARLOS Contributors, 2026. --%>
<%-- add-form-personal.jsp: Name, address, phone, demographics, HIN
  Purpose: Personal-details section of the demographic registration form included by add.jsp.
  Relies on the parent form and JavaScript in add.jsp and opens the care-team row completed by add-form-clinical.jsp.
--%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:message key="demographic.demographicaddrecordhtm.btnAddRecord" var="btnAddRecordLabel"/>
<fmt:message key="demographic.demographicaddrecordhtm.btnSwipeCard" var="btnSwipeCardLabel"/>
<fmt:message key="demographic.demographicaddrecordhtm.btnCancel" var="btnCancelLabel"/>
<fmt:message key="yyyy-mm-dd" var="datePlaceholder"/>

<c:forEach items="${addPage.appointmentHiddenFields}" var="field">
    <input type="hidden" name="${carlos:forHtmlAttribute(field.name)}" value="${carlos:forHtmlAttribute(field.value)}">
</c:forEach>

<div id="addDemographicTbl">

    <c:if test="${addPage.workflowEnhanced}">
        <div class="row mb-2">
            <div class="col-12">
                <input type="hidden" name="dboperation" value="add_record">
                <input type="hidden" name="displaymode" value="Add Record">
                <input type="submit" name="submit" class="btn btn-primary" value="${carlos:forHtmlAttribute(btnAddRecordLabel)}">
                <input type="button" name="Button" class="btn btn-secondary"
                       value="${carlos:forHtmlAttribute(btnSwipeCardLabel)}"
                       data-record-click="swipe" data-url="${pageContext.request.contextPath}/demographic/ViewZdemographicSwipe">
                <input type="button" name="Button" class="btn btn-secondary"
                       value="${carlos:forHtmlAttribute(btnCancelLabel)}"
                       data-record-click="close">
            </div>
        </div>
    </c:if>

    <h2 class="record-heading"><i class="fa-solid fa-id-card" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.msgDemographic"/></h2>
    <div class="row mb-2 align-items-center" id="rowWithLastName">
        <div class="col-sm-2 text-end">
            <label for="last_name" class="fw-bold col-form-label py-0"><span class="record-required-mark">*</span><fmt:message key="demographic.demographicaddrecordhtm.formLastName"/>:</label>
        </div>
        <div class="col-sm-4" id="lastName">
            <input type="text" name="last_name" id="last_name" data-record-blur="up-case-ctrl"
                   class="form-control" required
                   value="${carlos:forHtmlAttribute(addPage.lastNameVal)}">
            <div class="invalid-feedback">
                <fmt:message key="demographic.demographiceditdemographic.msgNameRequired"/>
            </div>
        </div>
        <div class="col-sm-2 text-end" id="firstNameLbl">
            <label for="first_name" class="fw-bold col-form-label py-0"><span class="record-required-mark">*</span><fmt:message key="demographic.demographicaddrecordhtm.formFirstName"/>:</label>
        </div>
        <div class="col-sm-4" id="firstName">
            <input type="text" name="first_name" id="first_name" data-record-blur="up-case-ctrl"
                   class="form-control" required
                   value="${carlos:forHtmlAttribute(addPage.firstNameVal)}">
            <div class="invalid-feedback">
                <fmt:message key="demographic.demographiceditdemographic.msgNameRequired"/>
            </div>
        </div>
    </div>

    <div class="row mb-2 align-items-center">
        <div class="col-sm-2 text-end">
            <label for="middleNames" class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formMiddleNames"/>:</label>
        </div>
        <div class="col-sm-4" id="middleName">
            <input type="text" name="middleNames" id="middleNames" data-record-blur="up-case-ctrl" class="form-control" value="">
        </div>
        <div class="col-sm-2 text-end">
            <label for="nameUsed" class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formNameUsed"/>:</label>
        </div>
        <div class="col-sm-4">
            <input type="text" name="nameUsed" id="nameUsed" class="form-control" value="" data-record-blur="up-case-ctrl"/>
        </div>
    </div>

    <div class="row mb-2 align-items-center">
        <div class="col-sm-2 text-end" id="languageLbl">
            <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.msgDemoLanguage"/>:</label>
        </div>
        <div class="col-sm-4" id="languageCell">
            <select id="official_lang" name="official_lang" class="form-select">
                <option value="English" ${addPage.englishDefault ? 'selected' : ''}><fmt:message key="demographic.demographiceaddrecordhtm.msgEnglish"/></option>
                <option value="French" ${addPage.frenchDefault ? 'selected' : ''}><fmt:message key="demographic.demographiceaddrecordhtm.msgFrench"/></option>
            </select>
        </div>
        <div class="col-sm-2 text-end" id="titleLbl">
            <label for="title" class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.msgDemoTitle"/>:</label>
        </div>
        <div class="col-sm-4" id="titleCell">
            <select id="title" name="title" data-record-change="check-title-sex" class="form-select">
                <option value=""><fmt:message key="demographic.demographicaddrecordhtm.msgNotSet"/></option>
                <option value="DR"><fmt:message key="demographic.demographicaddrecordhtm.msgDr"/></option>
                <option value="MS"><fmt:message key="demographic.demographicaddrecordhtm.msgMs"/></option>
                <option value="MISS"><fmt:message key="demographic.demographicaddrecordhtm.msgMiss"/></option>
                <option value="MRS"><fmt:message key="demographic.demographicaddrecordhtm.msgMrs"/></option>
                <option value="MR"><fmt:message key="demographic.demographicaddrecordhtm.msgMr"/></option>
                <option value="MSSR"><fmt:message key="demographic.demographicaddrecordhtm.msgMssr"/></option>
                <option value="PROF"><fmt:message key="demographic.demographicaddrecordhtm.msgProf"/></option>
                <option value="REEVE"><fmt:message key="demographic.demographicaddrecordhtm.msgReeve"/></option>
                <option value="REV"><fmt:message key="demographic.demographicaddrecordhtm.msgRev"/></option>
                <option value="RT_HON"><fmt:message key="demographic.demographicaddrecordhtm.msgRtHon"/></option>
                <option value="SEN"><fmt:message key="demographic.demographicaddrecordhtm.msgSen"/></option>
                <option value="SGT"><fmt:message key="demographic.demographicaddrecordhtm.msgSgt"/></option>
                <option value="SR"><fmt:message key="demographic.demographicaddrecordhtm.msgSr"/></option>
                <option value="MADAM"><fmt:message key="demographic.demographicaddrecordhtm.msgMadam"/></option>
                <option value="MME"><fmt:message key="demographic.demographicaddrecordhtm.msgMme"/></option>
                <option value="MLLE"><fmt:message key="demographic.demographicaddrecordhtm.msgMlle"/></option>
                <option value="MAJOR"><fmt:message key="demographic.demographicaddrecordhtm.msgMajor"/></option>
                <option value="MAYOR"><fmt:message key="demographic.demographicaddrecordhtm.msgMayor"/></option>
                <option value="BRO"><fmt:message key="demographic.demographicaddrecordhtm.msgBro"/></option>
                <option value="CAPT"><fmt:message key="demographic.demographicaddrecordhtm.msgCapt"/></option>
                <option value="Chief"><fmt:message key="demographic.demographicaddrecordhtm.msgChief"/></option>
                <option value="Cst"><fmt:message key="demographic.demographicaddrecordhtm.msgCst"/></option>
                <option value="Corp"><fmt:message key="demographic.demographicaddrecordhtm.msgCorp"/></option>
                <option value="FR"><fmt:message key="demographic.demographicaddrecordhtm.msgFr"/></option>
                <option value="HON"><fmt:message key="demographic.demographicaddrecordhtm.msgHon"/></option>
                <option value="LT"><fmt:message key="demographic.demographicaddrecordhtm.msgLt"/></option>
            </select>
        </div>
    </div>

    <div class="row mb-2 align-items-center">
        <div class="col-sm-2 text-end" id="spokenLbl">
            <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.msgSpoken"/>:</label>
        </div>
        <div class="col-sm-4" id="spokenCell">
            <select name="spoken_lang" class="form-select">
                <%-- Keep indentation outside the loop so the correction form fits the error response. --%>
                <c:forEach items="${addPage.spokenLanguages}" var="language"><option value="${carlos:forHtmlAttribute(language)}">${carlos:forHtml(language)}</option></c:forEach>
            </select>
        </div>
    </div>

    <h2 class="record-heading"><i class="fa-solid fa-phone" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.msgContactInfo"/></h2>
    <div class="row mb-2 align-items-center">
        <div class="col-sm-2 text-end" id="addrLbl">
            <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formAddress"/>:</label>
        </div>
        <div class="col-sm-4" id="addressCell">
            <input id="address" type="text" name="address" class="form-control" value="${carlos:forHtmlAttribute(addPage.prefillAddress)}"/>
        </div>
        <div class="col-sm-2 text-end" id="cityLbl">
            <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formCity"/>:</label>
        </div>
        <div class="col-sm-4" id="cityCell">
            <input type="text" id="city" name="city" class="form-control" value="${carlos:forHtmlAttribute(addPage.cityVal)}"/>
        </div>
    </div>

    <div class="row mb-2 align-items-center">
        <div class="col-sm-2 text-end" id="provLbl">
            <label for="province" class="fw-bold col-form-label py-0">
                <c:choose>
                    <c:when test="${empty addPage.customProvinceLabel}"><fmt:message key="demographic.demographicaddrecordhtm.formprovince"/></c:when>
                    <c:otherwise><carlos:encode value="${addPage.customProvinceLabel}"/></c:otherwise>
                </c:choose>:
            </label>
        </div>
        <div class="col-sm-4" id="provCell">
            <c:choose>
                <c:when test="${addPage.isoEnabled}">
                    <%-- registration.js fills this list and starts it on the laboratory's province. --%>
                    <select name="province" id="province" class="form-select" data-lab-province="${carlos:forHtmlAttribute(addPage.prefillProvince)}"></select>
                    <div class="mt-1">
                        <label class="me-1"><fmt:message key="demographic.addFormPersonal.labelFilterByCountry"/></label>
                        <select name="country" id="country" class="form-select d-inline-block w-auto"></select>
                    </div>
                </c:when>
                <c:otherwise>
                    <select id="province" name="province" class="form-select">
                        <option value="OT" ${addPage.provinceOtherSelected ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.optOther"/></option>
                        <c:forEach items="${addPage.provinceOptions}" var="option"><option value="${carlos:forHtmlAttribute(option.value)}" ${option.selected ? 'selected' : ''}><carlos:encode value="${option.label}"/></option></c:forEach>
                    </select>
                </c:otherwise>
            </c:choose>
        </div>
        <div class="col-sm-2 text-end">
            <label class="fw-bold col-form-label py-0">
                <c:choose>
                    <c:when test="${empty addPage.customPostalLabel}">
                        <c:if test="${not addPage.skipPostalCodeValidation}"><span class="record-required-mark">*</span></c:if>
                        <fmt:message key="demographic.demographicaddrecordhtm.formPostal"/>
                    </c:when>
                    <c:otherwise><carlos:encode value="${addPage.customPostalLabel}"/></c:otherwise>
                </c:choose>:
            </label>
        </div>
        <div class="col-sm-4">
            <input type="text" id="postal" name="postal" class="form-control"
                   <c:if test="${not addPage.skipPostalCodeValidation}">required</c:if>
                   data-record-blur="up-case-ctrl" value="${carlos:forHtmlAttribute(addPage.prefillPostal)}">
            <div class="invalid-feedback">
                <fmt:message key="global.msgInvalidPrefix"/>&nbsp;<fmt:message key="demographic.demographicaddrecordhtm.formPostal"/>
            </div>
        </div>
    </div>

    <div class="row mb-2 align-items-center">
        <div class="col-sm-2 text-end">
            <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formResidentialAddress"/>:</label>
        </div>
        <div class="col-sm-4">
            <input id="residentialAddress" type="text" name="residentialAddress" class="form-control"/>
        </div>
        <div class="col-sm-2 text-end">
            <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formResidentialCity"/>:</label>
        </div>
        <div class="col-sm-4">
            <input type="text" id="residentialCity" name="residentialCity" class="form-control" value=""/>
        </div>
    </div>

    <div class="row mb-2 align-items-center">
        <div class="col-sm-2 text-end">
            <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formResidentialProvince"/>:</label>
        </div>
        <div class="col-sm-4">
            <c:choose>
                <c:when test="${addPage.isoEnabled}">
                    <select name="residentialProvince" id="residentialProvince" class="form-select"></select>
                    <div class="mt-1">
                        <label class="me-1"><fmt:message key="demographic.addFormPersonal.labelFilterByCountry"/></label>
                        <select name="residentialCountry" id="residentialCountry" class="form-select d-inline-block w-auto"></select>
                    </div>
                </c:when>
                <c:otherwise>
                    <select id="residentialProvince" name="residentialProvince" class="form-select">
                        <option value="OT" ${addPage.residentialProvinceOtherSelected ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.optOther"/></option>
                        <c:forEach items="${addPage.residentialProvinceOptions}" var="option"><option value="${carlos:forHtmlAttribute(option.value)}" ${option.selected ? 'selected' : ''}><carlos:encode value="${option.label}"/></option></c:forEach>
                    </select>
                </c:otherwise>
            </c:choose>
        </div>
        <div class="col-sm-2 text-end">
            <label for="residentialPostal" class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formResidentialPostal"/>:</label>
        </div>
        <div class="col-sm-4">
            <input type="text" id="residentialPostal" name="residentialPostal" class="form-control" data-record-blur="up-case-ctrl" value="${carlos:forHtmlAttribute(addPage.prefillPostal)}">
        </div>
    </div>

    <div class="row mb-2 align-items-center">
        <input type="hidden" name="phonePreferenceControls" value="true"/>
        <div class="col-sm-2 text-end" id="phoneLbl">
            <label for="phone" class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formPhoneHome"/>:</label>
        </div>
        <div class="col-sm-4" id="phoneCell">
            <div class="d-flex gap-1 align-items-center">
                <input data-carlos-phone="patient" data-carlos-phone-ext="hPhoneExt" data-carlos-phone-preferred="homePreferred" data-carlos-phone-notes="patientNotes" type="text" id="phone" name="phone" class="form-control"
                       value="${carlos:forHtmlAttribute(addPage.shownHomePhone)}">
                <label for="hPhoneExt" class="text-nowrap"><fmt:message key="demographic.demographicaddrecordhtm.Ext"/>:</label>
                <input data-carlos-phone="ext" data-carlos-phone-notes="patientNotes" type="text" id="hPhoneExt" name="hPhoneExt" value="" class="form-control record-short-input"/>
                <label class="text-nowrap"><input type="checkbox" name="homePreferred"/> <fmt:message key="phone.preferred"/></label>
            </div>
        </div>
        <div class="col-sm-2 text-end" id="phoneWorkLbl">
            <label for="phone2" class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formPhoneWork"/>:</label>
        </div>
        <div class="col-sm-4" id="phoneWorkCell">
            <div class="d-flex gap-1 align-items-center">
                <input data-carlos-phone="patient" data-carlos-phone-ext="wPhoneExt" data-carlos-phone-preferred="workPreferred" data-carlos-phone-notes="patientNotes" type="text" name="phone2" id="phone2" class="form-control" value="">
                <label for="wPhoneExt" class="text-nowrap"><fmt:message key="demographic.demographicaddrecordhtm.Ext"/>:</label>
                <input data-carlos-phone="ext" data-carlos-phone-notes="patientNotes" type="text" name="wPhoneExt" id="wPhoneExt" value="" class="form-control record-short-input"/>
                <label class="text-nowrap"><input type="checkbox" name="workPreferred"/> <fmt:message key="phone.preferred"/></label>
            </div>
        </div>
    </div>

    <div class="row mb-2 align-items-center">
        <div class="col-sm-2 text-end" id="phoneCellLbl">
            <label for="demo_cell" class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formPhoneCell"/>:</label>
        </div>
        <div class="col-sm-4" id="phoneCellCell">
            <input data-carlos-phone="patient" data-carlos-phone-preferred="cellPreferred" data-carlos-phone-notes="patientNotes" type="text" name="demo_cell" id="demo_cell" class="form-control">
            <label class="text-nowrap"><input type="checkbox" name="cellPreferred"/> <fmt:message key="phone.preferred"/></label>
        </div>
        <div class="col-sm-2 text-end">
            <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formPhoneComment"/>:</label>
        </div>
        <div class="col-sm-4">
            <textarea rows="2" class="form-control" name="phoneComment"></textarea>
        </div>
    </div>

    <div class="row mb-2 align-items-center">
        <div class="col-sm-2 text-end" id="newsletterLbl">
            <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formNewsLetter"/>:</label>
        </div>
        <div class="col-sm-4" id="newsletterCell">
            <select name="newsletter" class="form-select">
                <option value="Unknown" selected><fmt:message key="demographic.demographicaddrecordhtm.formNewsLetter.optUnknown"/></option>
                <option value="No"><fmt:message key="demographic.demographicaddrecordhtm.formNewsLetter.optNo"/></option>
                <option value="Paper"><fmt:message key="demographic.demographicaddrecordhtm.formNewsLetter.optPaper"/></option>
                <option value="Electronic"><fmt:message key="demographic.demographicaddrecordhtm.formNewsLetter.optElectronic"/></option>
            </select>
        </div>
        <div class="col-sm-2 text-end">
            <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographiceditdemographic.aboriginal"/>:</label>
        </div>
        <div class="col-sm-4">
            <select name="aboriginal" class="form-select">
                <option value=""><fmt:message key="demographic.addFormPersonal.optAboriginalUnknown"/></option>
                <option value="No"><fmt:message key="demographic.addFormPersonal.optAboriginalNo"/></option>
                <option value="Yes"><fmt:message key="demographic.addFormPersonal.optAboriginalYes"/></option>
            </select>
        </div>
    </div>

    <div class="row mb-2 align-items-center">
        <div class="col-sm-2 text-end" id="emailLbl">
            <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formEMail"/>:</label>
        </div>
        <div class="col-sm-4" id="emailCell">
            <input type="text" id="email" name="email" class="form-control" value="">
        </div>
    </div>

    <h2 class="record-heading"><i class="fa-solid fa-user" aria-hidden="true"></i> <fmt:message key="demographic.enrollementhistory.patientinformation"/></h2>
    <div class="row mb-2 align-items-center">
        <div class="col-sm-2 text-end" id="dobLbl">
            <label class="fw-bold col-form-label py-0"><span class="record-required-mark">*</span><fmt:message key="demographic.demographicaddrecordhtm.formDOB"/>:</label>
        </div>
        <div class="col-sm-4" id="dobTbl">
            <div class="d-flex gap-1 align-items-center">
                <input type="text" placeholder="${carlos:forHtmlAttribute(datePlaceholder)}"
                       name="inputDOB" id="inputDOB" class="form-control" size="12" required
                       data-record-change="sync-input-dob-parts" value="${carlos:forHtmlAttribute(addPage.prefillDob)}">
                <img src="${pageContext.request.contextPath}/images/cal.gif" id="inputDOB_cal" alt="">
                <div class="invalid-feedback">
                    <fmt:message key="demographic.add.msgInvalidDOB"/>
                </div>
                <input type="hidden" name="year_of_birth" id="year_of_birth" value="${carlos:forHtmlAttribute(addPage.prefillYearOfBirth)}">
                <input type="hidden" name="month_of_birth" id="month_of_birth" value="${carlos:forHtmlAttribute(addPage.prefillMonthOfBirth)}">
                <input type="hidden" name="date_of_birth" id="date_of_birth" value="${carlos:forHtmlAttribute(addPage.prefillDateOfBirth)}">
            </div>
        </div>
        <div class="col-sm-2 text-end">
            <label for="patientPronouns" class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formPronouns"/></label>
        </div>
        <div class="col-sm-4">
            <input type="text" id="patientPronouns" name="pronouns" class="form-control"/>
        </div>
    </div>

    <div class="row mb-2 align-items-center">
        <div class="col-sm-2 text-end" id="genderLbl">
            <label class="fw-bold col-form-label py-0"><span class="record-required-mark">*</span><fmt:message key="demographic.demographicaddrecordhtm.formSex"/>:</label>
        </div>
        <div class="col-sm-4" id="gender">
            <select name="sex" id="sex" class="form-select" required>
                <option value=""></option>
                <c:forEach items="${addPage.genderOptions}" var="option">
                    <option value="${carlos:forHtmlAttribute(option.value)}" ${option.selected ? 'selected' : ''}><carlos:encode value="${option.label}"/></option>
                </c:forEach>
            </select>
            <div class="invalid-feedback">
                <fmt:message key="demographic.add.msgSexRequired"/>
            </div>
        </div>
        <div class="col-sm-2 text-end">
            <label for="patientGender" class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formGender"/></label>
        </div>
        <div class="col-sm-4">
            <input type="text" id="patientGender" name="gender" class="form-control"/>
        </div>
    </div>

    <h2 class="record-heading"><i class="fa-solid fa-shield-halved" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.msgHealthIns"/></h2>
    <div class="row mb-2 align-items-center">
        <div class="col-sm-2 text-end" id="hinLbl">
            <label for="hin" class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formHIN"/>:</label>
        </div>
        <div class="col-sm-4" id="hinVer">
            <div class="d-flex gap-1 align-items-center">
                <input type="text" name="hin" id="hin" class="form-control" data-record-focus="auto-fill-hin" data-record-blur="parse-h-i-nfor-v-c" value="${carlos:forHtmlAttribute(addPage.prefillHin)}">
                <label for="ver" class="text-nowrap"><fmt:message key="demographic.demographicaddrecordhtm.formVer"/>:</label>
                <input type="text" id="ver" name="ver" class="form-control record-short-input" data-record-blur="up-case-ctrl" value="${carlos:forHtmlAttribute(addPage.prefillVer)}">
            </div>
        </div>
        <div class="col-sm-2 text-end" id="effDateLbl">
            <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formEFFDate"/>:</label>
        </div>
        <div class="col-sm-4" id="effDate">
            <div class="d-flex gap-1">
                <input type="text" placeholder="${carlos:forHtmlAttribute(datePlaceholder)}"
                       name="eff_date" id="eff_date" class="form-control" value="" size="12"
                       data-record-change="date" data-field="eff_date">
                <img src="${pageContext.request.contextPath}/images/cal.gif" id="eff_date_cal" alt="">
                <input type="hidden" name="eff_date_year">
                <input type="hidden" name="eff_date_month">
                <input type="hidden" name="eff_date_date">
            </div>
        </div>
    </div>

    <div class="row mb-2 align-items-center">
        <div class="col-sm-2 text-end" id="hcTypeLbl">
            <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.formHCType"/>:</label>
        </div>
        <div class="col-sm-4" id="hcType">
            <select name="hc_type" id="hc_type" class="form-select">
                <option value="OT" ${addPage.hcTypeOtherSelected ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.optOther"/></option>
                <c:forEach items="${addPage.hcTypeOptions}" var="option"><option value="${carlos:forHtmlAttribute(option.value)}" ${option.selected ? 'selected' : ''}><carlos:encode value="${option.label}"/></option></c:forEach>
            </select>
        </div>
        <div class="col-sm-2 text-end" id="renewDateLbl">
            <label class="fw-bold col-form-label py-0">*<fmt:message key="demographic.demographiceditdemographic.formHCRenewDate"/>:</label>
        </div>
        <div class="col-sm-4" id="renewDate">
            <div class="d-flex gap-1">
                <input type="text" placeholder="${carlos:forHtmlAttribute(datePlaceholder)}"
                       name="hc_renew_date" id="hc_renew_date" class="form-control" value="" size="12"
                       data-record-change="date" data-field="hc_renew_date">
                <img src="${pageContext.request.contextPath}/images/cal.gif" id="hc_renew_date_cal" alt="">
                <input type="hidden" name="hc_renew_date_year">
                <input type="hidden" name="hc_renew_date_month">
                <input type="hidden" name="hc_renew_date_date">
            </div>
        </div>
    </div>

    <div class="row mb-2 align-items-center">
        <div class="col-sm-2 text-end" id="countryLbl">
            <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.msgCountryOfOrigin"/>:</label>
        </div>
        <div class="col-sm-4" id="countryCell">
            <select id="countryOfOrigin" name="countryOfOrigin" class="form-select">
                <option value="-1"><fmt:message key="demographic.demographicaddrecordhtm.msgNotSet"/></option>
                <%-- Keep indentation outside the loop so the correction form fits the error response. --%>
                <c:forEach items="${requestScope.countryList}" var="origin"><option value="${carlos:forHtmlAttribute(origin.countryId)}">${carlos:forHtml(origin.countryName)}</option></c:forEach>
            </select>
        </div>
        <c:if test="${addPage.showProgramConsents}">
            <div class="col-sm-4">
                <div class="form-check">
                    <input type="radio" name="usSigned" value="signed" class="form-check-input" id="usConsentSigned">
                    <label class="form-check-label" for="usConsentSigned"><fmt:message key="demographic.addFormPersonal.optUsConsentSigned"/></label>
                </div>
                <div class="form-check">
                    <input type="radio" name="usSigned" value="unsigned" class="form-check-input" id="usConsentUnsigned">
                    <label class="form-check-label" for="usConsentUnsigned"><fmt:message key="demographic.addFormPersonal.optUsConsentNotSigned"/></label>
                </div>
            </div>
        </c:if>
    </div>

    <div class="row mb-2 align-items-center">
        <c:if test="${addPage.firstNationsModuleEnabled}">
            <jsp:include page="/WEB-INF/jsp/demographic/manageFirstNationsModule.jsp" flush="true">
                <jsp:param name="demo" value="0"/>
            </jsp:include>
        </c:if>
        <div class="col-sm-2 text-end" id="sinNoLbl">
            <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.msgSIN"/>:</label>
        </div>
        <div class="col-sm-4" id="sinNoCell">
            <input type="text" name="sin" class="form-control">
        </div>
        <div class="col-sm-2 text-end" id="cytologyLbl">
            <label class="fw-bold col-form-label py-0"><fmt:message key="demographic.demographicaddrecordhtm.cytolNum"/>:</label>
        </div>
        <div class="col-sm-4" id="cytologyCell">
            <input type="text" name="cytolNum" class="form-control">
        </div>
    </div>

    <h2 class="record-heading"><i class="fa-solid fa-user-doctor" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.msgInternalProviders"/></h2>
    <%-- Cross-file row: label cells are in add-form-clinical.jsp --%>
    <div class="row mb-2 align-items-center">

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
<%-- edit-form-personal.jsp: Edit form personal info, address, HIN --%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:message key="web.record.details.validate" var="validateLabel"/>

<table role="presentation" id="editDemographic" style="display: none;">
    <tr class="category_table_heading">
        <td colspan="4" class="alignLeft"><h3><i class="fa-solid fa-id-card" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.msgDemographic"/></h3></td>
    </tr>
    <tr>
        <td class="align-right" title="${carlos:forHtmlAttribute(editPage.demographicNo)}">
            <b><fmt:message key="demographic.demographiceditdemographic.formLastName"/>: </b>
        </td>
        <td class="align-left">
            <input type="text" name="last_name" ${editPage.lastNameDisabled ? 'disabled' : ''} size="30"
                   value="${carlos:forHtmlAttribute(editPage.lastName)}" data-record-blur="up-case-ctrl">
        </td>
        <td class="align-right"><b><fmt:message key="demographic.demographiceditdemographic.formFirstName"/>: </b></td>
        <td class="align-left">
            <input type="text" name="first_name" ${editPage.firstNameDisabled ? 'disabled' : ''} size="30"
                   value="${carlos:forHtmlAttribute(editPage.firstName)}" data-record-blur="up-case-ctrl">
        </td>
    </tr>
    <tr>
        <td class="align-right"><b><fmt:message key="demographic.demographiceditdemographic.formMiddleNames"/>: </b></td>
        <td class="align-left">
            <input type="text" name="middleNames" ${editPage.middleNamesDisabled ? 'disabled' : ''} size="30"
                   value="${carlos:forHtmlAttribute(editPage.middleNames)}" data-record-blur="up-case-ctrl">
        </td>
        <td class="align-right"><b><fmt:message key="demographic.demographiceditdemographic.msgDemoTitle"/>: </b></td>
        <td class="align-left">
            <select name="title" ${editPage.titleDisabled ? 'disabled' : ''}>
                <option value="" ${empty editPage.title ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgNotSet"/></option>
                <option value="DR" ${editPage.title.equalsIgnoreCase('DR') ? 'selected' : ''}><fmt:message key="demographic.demographicaddrecordhtm.msgDr"/></option>
                <option value="MS" ${editPage.title.equalsIgnoreCase('MS') ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgMs"/></option>
                <option value="MISS" ${editPage.title.equalsIgnoreCase('MISS') ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgMiss"/></option>
                <option value="MRS" ${editPage.title.equalsIgnoreCase('MRS') ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgMrs"/></option>
                <option value="MR" ${editPage.title.equalsIgnoreCase('MR') ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgMr"/></option>
                <option value="MSSR" ${editPage.title.equalsIgnoreCase('MSSR') ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgMssr"/></option>
                <option value="PROF" ${editPage.title.equalsIgnoreCase('PROF') ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgProf"/></option>
                <option value="REEVE" ${editPage.title.equalsIgnoreCase('REEVE') ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgReeve"/></option>
                <option value="REV" ${editPage.title.equalsIgnoreCase('REV') ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgRev"/></option>
                <option value="RT_HON" ${editPage.title.equalsIgnoreCase('RT_HON') ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgRtHon"/></option>
                <option value="SEN" ${editPage.title.equalsIgnoreCase('SEN') ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgSen"/></option>
                <option value="SGT" ${editPage.title.equalsIgnoreCase('SGT') ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgSgt"/></option>
                <option value="SR" ${editPage.title.equalsIgnoreCase('SR') ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgSr"/></option>
                <option value="MADAM" ${editPage.title.equalsIgnoreCase('MADAM') ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgMadam"/></option>
                <option value="MME" ${editPage.title.equalsIgnoreCase('MME') ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgMme"/></option>
                <option value="MLLE" ${editPage.title.equalsIgnoreCase('MLLE') ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgMlle"/></option>
                <option value="MAJOR" ${editPage.title.equalsIgnoreCase('MAJOR') ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgMajor"/></option>
                <option value="MAYOR" ${editPage.title.equalsIgnoreCase('MAYOR') ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgMayor"/></option>
                <option value="BRO" ${editPage.title.equalsIgnoreCase('BRO') ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgBro"/></option>
                <option value="CAPT" ${editPage.title.equalsIgnoreCase('CAPT') ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgCapt"/></option>
                <option value="CHIEF" ${editPage.title.equalsIgnoreCase('CHIEF') ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgChief"/></option>
                <option value="CST" ${editPage.title.equalsIgnoreCase('CST') ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgCst"/></option>
                <option value="CORP" ${editPage.title.equalsIgnoreCase('CORP') ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgCorp"/></option>
                <option value="FR" ${editPage.title.equalsIgnoreCase('FR') ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgFr"/></option>
                <option value="HON" ${editPage.title.equalsIgnoreCase('HON') ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgHon"/></option>
                <option value="LT" ${editPage.title.equalsIgnoreCase('LT') ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgLt"/></option>
                <c:if test="${not empty editPage.unlistedTitle}"><option value="${carlos:forHtmlAttribute(editPage.unlistedTitle)}" selected>${carlos:forHtml(editPage.unlistedTitle)}</option></c:if>
            </select>
        </td>
    </tr>
    <tr>
        <td class="align-right"><b><label for="patientNameUsed"><fmt:message key="demographic.demographicaddrecordhtm.formNameUsed"/>:</label></b></td>
        <td class="align-left">
            <input type="text" id="patientNameUsed" name="nameUsed" ${editPage.nameUsedDisabled ? 'disabled' : ''}
                   size="30" maxlength="${carlos:forHtmlAttribute(editPage.aliasMaxLength)}"
                   value="${carlos:forHtmlAttribute(editPage.alias)}" data-record-blur="up-case-ctrl">
        </td>
        <td class="align-right"><strong><label for="patientPronouns"><fmt:message key="demographic.demographicaddrecordhtm.formPronouns"/></label></strong></td>
        <td class="align-left">
            <input type="text" id="patientPronouns" name="pronouns" value="${carlos:forHtmlAttribute(editPage.pronoun)}"/>
        </td>
    </tr>
    <tr>
        <td class="align-right"><b><fmt:message key="demographic.demographiceditdemographic.msgDemoLanguage"/>: </b></td>
        <td class="align-left">
            <select name="official_lang" ${editPage.officialLangDisabled ? 'disabled' : ''}>
                <option value="" ${empty editPage.officialLanguage ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgNotSet"/></option>
                <option value="English" ${editPage.officialLanguage eq 'English' ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgEnglish"/></option>
                <option value="French" ${editPage.officialLanguage eq 'French' ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgFrench"/></option>
                <option value="Other" ${editPage.officialLanguage eq 'Other' ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.optOther"/></option>
                <c:if test="${not empty editPage.unlistedOfficialLanguage}"><option value="${carlos:forHtmlAttribute(editPage.unlistedOfficialLanguage)}" selected>${carlos:forHtml(editPage.unlistedOfficialLanguage)}</option></c:if>
            </select>
        </td>
        <td class="align-right"><b><fmt:message key="demographic.demographiceditdemographic.msgSpoken"/>: </b></td>
        <td>
            <select name="spoken_lang" class="edit-select-wide" ${editPage.spokenLangDisabled ? 'disabled' : ''}>
                <%-- Keep indentation outside the loop so the correction form fits the error response. --%>
                <c:forEach items="${editPage.spokenLanguages}" var="language"><option value="${carlos:forHtmlAttribute(language)}" ${language eq editPage.spokenLanguage ? 'selected' : ''}>${carlos:forHtml(language)}</option></c:forEach>
                <c:if test="${not empty editPage.unlistedSpokenLanguage}"><option value="${carlos:forHtmlAttribute(editPage.unlistedSpokenLanguage)}" selected>${carlos:forHtml(editPage.unlistedSpokenLanguage)}</option></c:if>
            </select>
        </td>
    </tr>

    <tr class="category_table_heading">
        <td colspan="4" class="alignLeft"><h3><i class="fa-solid fa-phone" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.msgContactInfo"/></h3></td>
    </tr>
    <tr class="valign-top">
        <td class="align-right"><b><fmt:message key="demographic.demographiceditdemographic.formAddr"/>: </b></td>
        <td class="align-left">
            <input type="text" name="address" ${editPage.addressDisabled ? 'disabled' : ''} size="30"
                   value="${carlos:forHtmlAttribute(editPage.address)}">
        </td>
        <td class="align-right"><b><fmt:message key="demographic.demographiceditdemographic.formCity"/>: </b></td>
        <td class="align-left">
            <input type="text" name="city" size="30" ${editPage.cityDisabled ? 'disabled' : ''}
                   value="${carlos:forHtmlAttribute(editPage.city)}">
        </td>
    </tr>
    <tr class="valign-top">
        <td class="align-right">
            <b><c:choose>
                <c:when test="${empty editPage.customProvinceLabel}"><fmt:message key="demographic.demographiceditdemographic.formProcvince"/></c:when>
                <c:otherwise><carlos:encode value="${editPage.customProvinceLabel}"/></c:otherwise>
            </c:choose> : </b>
        </td>
        <td class="align-left">
            <c:choose>
                <c:when test="${editPage.isoEnabled}">
                    <select name="province" id="province"></select><br/>
                    <fmt:message key="demographic.addFormPersonal.labelFilterByCountry"/> <select name="country" id="country"></select>
                </c:when>
                <c:otherwise>
                    <select name="province" class="edit-select-wide" ${editPage.provinceDisabled ? 'disabled' : ''}>
                        <option value="OT" ${editPage.provinceOtherSelected ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.optOther"/></option>
                        <c:forEach items="${editPage.provinceOptions}" var="option"><option value="${carlos:forHtmlAttribute(option.value)}" ${option.selected ? 'selected' : ''}><carlos:encode value="${option.label}"/></option></c:forEach>
                    </select>
                </c:otherwise>
            </c:choose>
        </td>
        <td class="align-right">
            <b><c:choose>
                <c:when test="${empty editPage.customPostalLabel}"><fmt:message key="demographic.demographiceditdemographic.formPostal"/></c:when>
                <c:otherwise><carlos:encode value="${editPage.customPostalLabel}"/></c:otherwise>
            </c:choose> : </b>
        </td>
        <td class="align-left">
            <input type="text" name="postal" size="30" ${editPage.postalDisabled ? 'disabled' : ''}
                   data-original-province="${carlos:forHtmlAttribute(editPage.province)}"
                   value="${carlos:forHtmlAttribute(editPage.postal)}"
                   data-record-blur="up-case-ctrl" data-record-change="is-postal-code">
        </td>
    </tr>

    <tr class="valign-top">
        <td class="align-right"><b><fmt:message key="demographic.demographiceditdemographic.formResidentialAddr"/>: </b></td>
        <td class="align-left">
            <input type="text" name="residentialAddress" ${editPage.residentialAddressDisabled ? 'disabled' : ''} size="30"
                   value="${carlos:forHtmlAttribute(editPage.residentialAddress)}">
        </td>
        <td class="align-right"><b><fmt:message key="demographic.demographiceditdemographic.formResidentialCity"/>: </b></td>
        <td class="align-left">
            <input type="text" name="residentialCity" size="30" ${editPage.residentialCityDisabled ? 'disabled' : ''}
                   value="${carlos:forHtmlAttribute(editPage.residentialCity)}">
        </td>
    </tr>
    <tr class="valign-top">
        <td class="align-right"><b><fmt:message key="demographic.demographiceditdemographic.formResidentialProvince"/> : </b></td>
        <td class="align-left">
            <c:choose>
                <c:when test="${editPage.isoEnabled}">
                    <select name="residentialProvince" id="residentialProvince"></select><br/>
                    <fmt:message key="demographic.addFormPersonal.labelFilterByCountry"/> <select name="residentialCountry" id="residentialCountry"></select>
                </c:when>
                <c:otherwise>
                    <select name="residentialProvince" class="edit-select-wide" ${editPage.residentialProvinceDisabled ? 'disabled' : ''}>
                        <option value="OT" ${editPage.residentialProvinceOtherSelected ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.optOther"/></option>
                        <c:forEach items="${editPage.residentialProvinceOptions}" var="option"><option value="${carlos:forHtmlAttribute(option.value)}" ${option.selected ? 'selected' : ''}><carlos:encode value="${option.label}"/></option></c:forEach>
                    </select>
                </c:otherwise>
            </c:choose>
        </td>
        <td class="align-right"><b><fmt:message key="demographic.demographiceditdemographic.formResidentialPostal"/> : </b></td>
        <td class="align-left">
            <input type="text" name="residentialPostal" size="30" ${editPage.residentialPostalDisabled ? 'disabled' : ''}
                   value="${carlos:forHtmlAttribute(editPage.residentialPostal)}"
                   data-record-blur="up-case-ctrl" data-record-change="is-postal-code2">
        </td>
    </tr>

    <tr class="valign-top">
        <td class="align-right"><b><label for="phone"><fmt:message key="demographic.demographiceditdemographic.formPhoneH"/>:</label></b></td>
        <td class="align-left">
            <input data-carlos-phone="patient" data-carlos-phone-ext="hPhoneExt" data-carlos-phone-preferred="homePreferred" data-carlos-phone-notes="patientNotes" type="text" name="phone" id="phone" ${editPage.phoneDisabled ? 'disabled' : ''}
                   value="${carlos:forHtmlAttribute(editPage.phone)}">
            <label for="hPhoneExt"><fmt:message key="demographic.demographiceditdemographic.msgExt"/>:</label>
            <input data-carlos-phone="ext" data-carlos-phone-notes="patientNotes" type="text" name="hPhoneExt" id="hPhoneExt" ${editPage.homePhoneExtDisabled ? 'disabled' : ''}
                   value="${carlos:forHtmlAttribute(editPage.homePhoneExt)}" size="4"/>
            <input type="hidden" name="hPhoneExtOrig" value="${carlos:forHtmlAttribute(editPage.homePhoneExt)}"/>
            <input type="hidden" name="phonePreferenceControls" value="true"/>
            <label><input type="checkbox" name="homePreferred" ${editPage.phoneDisabled ? 'disabled' : ''} ${editPage.homePreferred ? 'checked' : ''}/> <fmt:message key="phone.preferred"/></label>
        </td>
        <td class="align-right"><b><label for="phone2"><fmt:message key="demographic.demographiceditdemographic.formPhoneW"/>:</label></b></td>
        <td class="align-left">
            <input data-carlos-phone="patient" data-carlos-phone-ext="wPhoneExt" data-carlos-phone-preferred="workPreferred" data-carlos-phone-notes="patientNotes" type="text" name="phone2" id="phone2" ${editPage.phone2Disabled ? 'disabled' : ''}
                   value="${carlos:forHtmlAttribute(editPage.phone2)}">
            <label for="wPhoneExt"><fmt:message key="demographic.demographiceditdemographic.msgExt"/>:</label>
            <input data-carlos-phone="ext" data-carlos-phone-notes="patientNotes" type="text" name="wPhoneExt" id="wPhoneExt" ${editPage.workPhoneExtDisabled ? 'disabled' : ''}
                   value="${carlos:forHtmlAttribute(editPage.workPhoneExt)}" size="4"/>
            <input type="hidden" name="wPhoneExtOrig" value="${carlos:forHtmlAttribute(editPage.workPhoneExt)}"/>
            <label><input type="checkbox" name="workPreferred" ${editPage.phone2Disabled ? 'disabled' : ''} ${editPage.workPreferred ? 'checked' : ''}/> <fmt:message key="phone.preferred"/></label>
        </td>
    </tr>
    <tr class="valign-top">
        <td class="align-right"><b><label for="demo_cell"><fmt:message key="demographic.demographiceditdemographic.formPhoneC"/>:</label></b></td>
        <td class="align-left">
            <input data-carlos-phone="patient" data-carlos-phone-preferred="cellPreferred" data-carlos-phone-notes="patientNotes" type="text" name="demo_cell" id="demo_cell"
                   class="edit-inline-input" ${editPage.cellPhoneDisabled ? 'disabled' : ''}
                   value="${carlos:forHtmlAttribute(editPage.cellPhone)}">
            <input type="hidden" name="demo_cellOrig" value="${carlos:forHtmlAttribute(editPage.cellPhone)}"/>
            <label><input type="checkbox" name="cellPreferred" ${editPage.cellPhoneDisabled ? 'disabled' : ''} ${editPage.cellPreferred ? 'checked' : ''}/> <fmt:message key="phone.preferred"/></label>
        </td>
        <td class="align-right"><b><fmt:message key="demographic.demographicaddrecordhtm.formPhoneComment"/>: </b></td>
        <td class="align-left" colspan="3">
            <input type="hidden" name="phoneCommentOrig" value="${carlos:forHtmlAttribute(editPage.phoneComment)}"/>
            <textarea rows="2" cols="30" name="phoneComment"><carlos:encode value="${editPage.phoneComment}" context="html"/></textarea>
        </td>
    </tr>
    <tr class="valign-top">
        <td class="align-right"><b><fmt:message key="demographic.demographiceditdemographic.formNewsLetter"/>: </b></td>
        <td class="align-left">
            <select name="newsletter" ${editPage.newsletterDisabled ? 'disabled' : ''}>
                <option value="Unknown" ${editPage.newsletter eq 'Unknown' ? 'selected' : ''}><fmt:message key="demographic.demographicaddrecordhtm.formNewsLetter.optUnknown"/></option>
                <option value="No" ${editPage.newsletter eq 'No' ? 'selected' : ''}><fmt:message key="demographic.demographicaddrecordhtm.formNewsLetter.optNo"/></option>
                <option value="Paper" ${editPage.newsletter eq 'Paper' ? 'selected' : ''}><fmt:message key="demographic.demographicaddrecordhtm.formNewsLetter.optPaper"/></option>
                <option value="Electronic" ${editPage.newsletter eq 'Electronic' ? 'selected' : ''}><fmt:message key="demographic.demographicaddrecordhtm.formNewsLetter.optElectronic"/></option>
                <c:if test="${not empty editPage.unlistedNewsletter}"><option value="${carlos:forHtmlAttribute(editPage.unlistedNewsletter)}" selected>${carlos:forHtml(editPage.unlistedNewsletter)}</option></c:if>
            </select>
        </td>
        <c:if test="${editPage.firstNationsModuleEnabled}">
            <td class="align-right"><b><fmt:message key="demographic.demographiceditdemographic.aboriginal"/>: </b></td>
            <td class="align-left">
                <select name="aboriginal" ${editPage.aboriginalDisabled ? 'disabled' : ''}>
                    <option value="" ${empty editPage.aboriginal ? 'selected' : ''}><fmt:message key="demographic.addFormPersonal.optAboriginalUnknown"/></option>
                    <option value="No" ${editPage.aboriginal eq 'No' ? 'selected' : ''}><fmt:message key="demographic.addFormPersonal.optAboriginalNo"/></option>
                    <option value="Yes" ${editPage.aboriginal eq 'Yes' ? 'selected' : ''}><fmt:message key="demographic.addFormPersonal.optAboriginalYes"/></option>
                </select>
                <input type="hidden" name="aboriginalOrig" value="${carlos:forHtmlAttribute(editPage.aboriginal)}"/>
            </td>
        </c:if>
    </tr>
    <tr class="valign-top">
        <td class="align-right"><b><fmt:message key="demographic.demographiceditdemographic.formEmail"/>: </b></td>
        <td class="align-left">
            <input type="text" name="email" size="30" ${editPage.emailDisabled ? 'disabled' : ''} value="${carlos:forHtmlAttribute(editPage.email)}">
        </td>
        <td class="align-right"><strong><label for="patientGender"><fmt:message key="demographic.demographicaddrecordhtm.formGender"/></label></strong></td>
        <td class="align-left">
            <input type="text" id="patientGender" name="gender" value="${carlos:forHtmlAttribute(editPage.gender)}"/>
        </td>
    </tr>

    <tr class="category_table_heading">
        <td colspan="4" class="alignLeft"><h3><i class="fa-solid fa-user" aria-hidden="true"></i> <fmt:message key="demographic.enrollementhistory.patientinformation"/></h3></td>
    </tr>
    <tr class="valign-top">
        <td class="align-right"><b><fmt:message key="demographic.demographiceditdemographic.formDOB"/> <fmt:message key="demographic.demographiceditdemographic.formDOBDetais"/>:</b></td>
        <td class="align-left nowrap">
            <input type="text" id="dob" name="dob" placeholder="yyyy-mm-dd" pattern="\d{4}-\d{2}-\d{2}" autocomplete="off"
                   value="${carlos:forHtmlAttribute(editPage.dobDisplay)}" ${editPage.dobDisabled ? 'disabled' : ''}>
            <img src="${pageContext.request.contextPath}/images/cal.gif" id="dob_cal" alt="">
            <input type="hidden" name="year_of_birth" id="year_of_birth" value="${carlos:forHtmlAttribute(editPage.birthYear)}">
            <input type="hidden" name="month_of_birth" id="month_of_birth" value="${carlos:forHtmlAttribute(editPage.birthMonth)}">
            <input type="hidden" name="date_of_birth" id="date_of_birth" value="${carlos:forHtmlAttribute(editPage.birthDate)}">
            <label for="age"><fmt:message key="demographic.demographiceditdemographic.msgDemoAge"/>:</label>
            <input type="text" name="age" id="age" value="${carlos:forHtmlAttribute(editPage.ageAsOfToday)}" readonly>
        </td>
        <td class="align-right nowrap"><b><fmt:message key="demographic.demographiceditdemographic.formSex"/>:</b></td>
        <td>
            <select name="sex" id="sex">
                <option value=""></option>
                <c:forEach items="${editPage.genderOptions}" var="option">
                    <option value="${carlos:forHtmlAttribute(option.value)}" ${option.selected ? 'selected="selected"' : ''}><carlos:encode value="${option.label}" context="html"/></option>
                </c:forEach>
            </select>
        </td>
    </tr>

    <tr class="category_table_heading">
        <td colspan="4" class="alignLeft"><h3><i class="fa-solid fa-shield-halved" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.msgHealthIns"/></h3></td>
    </tr>
    <tr class="valign-top">
        <td class="align-right"><b><fmt:message key="demographic.demographiceditdemographic.formHin"/>: </b></td>
        <td class="align-left nowrap">
            <input type="text" name="hin" id="hinBox" ${editPage.hinDisabled ? 'disabled' : ''} value="${carlos:forHtmlAttribute(editPage.hin)}" size="17">
            <fmt:message key="demographic.demographiceditdemographic.formVer"/>
            <input type="text" name="ver" class="edit-ver-input" ${editPage.verDisabled ? 'disabled' : ''}
                   value="${carlos:forHtmlAttribute(editPage.ver)}" data-record-blur="up-case-ctrl" id="verBox">
            <c:if test="${editPage.onlineHcv}">
                <input type="button" value="${carlos:forHtmlAttribute(validateLabel)}" data-record-click="validate-h-c"/>
            </c:if>
        </td>
        <td class="align-right"><b><fmt:message key="demographic.demographiceditdemographic.formEFFDate"/>:</b></td>
        <td class="align-left">
            <input type="text" placeholder="yyyy" name="eff_date_year" ${editPage.effDateYearDisabled ? 'disabled' : ''} size="4" maxlength="4" value="${carlos:forHtmlAttribute(editPage.effDate.year)}">
            <input type="text" placeholder="mm" name="eff_date_month" size="2" maxlength="2" ${editPage.effDateMonthDisabled ? 'disabled' : ''} value="${carlos:forHtmlAttribute(editPage.effDate.month)}">
            <input type="text" placeholder="dd" name="eff_date_date" size="2" maxlength="2" ${editPage.effDateDayDisabled ? 'disabled' : ''} value="${carlos:forHtmlAttribute(editPage.effDate.day)}">
        </td>
    </tr>
    <tr class="valign-top">
        <td class="align-right"><b><fmt:message key="demographic.demographiceditdemographic.formHCType"/>:</b></td>
        <td class="align-left">
            <select name="hc_type" class="edit-select-wide" ${editPage.hcTypeDisabled ? 'disabled' : ''}>
                <%-- "Other" here would bill the patient's next Ontario claim to another province. --%>
                <option value="" ${empty editPage.hcType ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.msgNotSet"/></option>
                <option value="OT" ${editPage.hcType eq 'OT' ? 'selected' : ''}><fmt:message key="demographic.demographiceditdemographic.optOther"/></option>
                <c:forEach items="${editPage.hcTypeOptions}" var="option"><option value="${carlos:forHtmlAttribute(option.value)}" ${option.selected ? 'selected' : ''}><carlos:encode value="${option.label}"/></option></c:forEach>
                <c:if test="${not empty editPage.unlistedHealthCardType}"><option value="${carlos:forHtmlAttribute(editPage.unlistedHealthCardType)}" selected>${carlos:forHtml(editPage.unlistedHealthCardType)}</option></c:if>
            </select>
        </td>
        <td class="align-right"><b><fmt:message key="demographic.demographiceditdemographic.formHCRenewDate"/>:</b></td>
        <td class="align-left">
            <input type="text" placeholder="yyyy" name="hc_renew_date_year" size="4" maxlength="4" value="${carlos:forHtmlAttribute(editPage.hcRenewDate.year)}" ${editPage.hcRenewYearDisabled ? 'disabled' : ''}>
            <input type="text" placeholder="mm" name="hc_renew_date_month" size="2" maxlength="2" value="${carlos:forHtmlAttribute(editPage.hcRenewDate.month)}" ${editPage.hcRenewMonthDisabled ? 'disabled' : ''}>
            <input type="text" placeholder="dd" name="hc_renew_date_date" size="2" maxlength="2" value="${carlos:forHtmlAttribute(editPage.hcRenewDate.day)}" ${editPage.hcRenewDayDisabled ? 'disabled' : ''}>
        </td>
    </tr>
    <tr class="valign-top">
        <td class="align-right"><b><fmt:message key="demographic.demographiceditdemographic.msgCountryOfOrigin"/>: </b></td>
        <td class="align-left">
            <select id="countryOfOrigin" name="countryOfOrigin" class="edit-select-wide" ${editPage.countryOfOriginDisabled ? 'disabled' : ''}>
                <option value="-1"><fmt:message key="demographic.demographiceditdemographic.msgNotSet"/></option>
                <%-- Keep indentation outside the loop so the correction form fits the error response. --%>
                <c:forEach items="${requestScope.countryList}" var="origin"><option value="${carlos:forHtmlAttribute(origin.countryId)}" ${origin.countryId eq requestScope.selectedCountry.countryId ? 'selected' : ''}>${carlos:forHtml(origin.countryName)}</option></c:forEach>
                <c:if test="${empty requestScope.selectedCountry and not empty editPage.countryOfOrigin and editPage.countryOfOrigin ne '-1'}"><option value="${carlos:forHtmlAttribute(editPage.countryOfOrigin)}" selected>${carlos:forHtml(editPage.countryOfOrigin)}</option></c:if>
            </select>
        </td>
        <td></td>
        <td></td>
    </tr>
    <tr class="valign-top">
        <td class="align-right"><b><fmt:message key="web.record.details.sin"/>:</b></td>
        <td class="align-left">
            <input type="text" name="sin" size="30" ${editPage.sinDisabled ? 'disabled' : ''} value="${carlos:forHtmlAttribute(editPage.sin)}">
        </td>
        <td class="align-right nowrap"><b><fmt:message key="demographic.demographiceditdemographic.cytolNum"/>:</b></td>
        <td>
            <input type="text" name="cytolNum" ${editPage.cytolNumDisabled ? 'disabled' : ''} class="edit-inline-input"
                   value="${carlos:forHtmlAttribute(editPage.cytolNum)}">
            <input type="hidden" name="cytolNumOrig" value="${carlos:forHtmlAttribute(editPage.cytolNum)}"/>
        </td>
    </tr>
    <c:if test="${editPage.firstNationsModuleEnabled}">
        <tr>
            <td colspan="8">
                <%-- This editor redirects readers without write access, which breaks an included response. --%>
                <c:if test="${editPage.canWriteDemographic}">
                    <jsp:include page="/WEB-INF/jsp/demographic/manageFirstNationsModule.jsp">
                        <jsp:param name="demo" value="${editPage.demographicNo}"/>
                    </jsp:include>
                </c:if>
            </td>
        </tr>
    </c:if>

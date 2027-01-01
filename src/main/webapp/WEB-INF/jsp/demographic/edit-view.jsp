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
<%-- edit-view.jsp: Read-only demographic display backed by MasterRecordReadViewModel (readView). --%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib prefix="record" tagdir="/WEB-INF/tags" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>

<div style="display: block;" id="viewDemographics2" class="hide-empties">
    <div class="demographicWrapper">
        <div class="leftSection">
            <div class="demographicSection" id="demographic">
                <h3><i class="fa-solid fa-id-card" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.msgDemographic"/></h3>
                <c:if test="${not empty readView.sourceOfIncome}">
                    <div id="legacyDemographicText" style="margin-top: 6px;">
                        <span class="label"><fmt:message key="demographic.legacySourceOfIncome"/></span>
                        <div style="white-space: pre-wrap"><carlos:encode value="${readView.sourceOfIncome}" context="html"/></div>
                    </div>
                </c:if>
                <c:forEach items="${readView.extensionIds}" var="extId">
                    <input type="hidden" name="${carlos:forHtmlAttribute(extId.name)}"
                           value="${carlos:forHtmlAttribute(extId.value)}"/>
                </c:forEach>
                <ul>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.msgDemoTitle"/>:</span>
                        <span class="info"><carlos:encode value="${readView.title}" context="html"/></span>
                    </li>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formLastName"/>:</span>
                        <span class="info"><carlos:encode value="${readView.lastName}" context="html"/></span>
                    </li>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formFirstName"/>:</span>
                        <span class="info"><carlos:encode value="${readView.firstName}" context="html"/></span>
                    </li>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formMiddleNames"/>:</span>
                        <span class="info"> <carlos:encode value="${readView.middleNames}" context="html"/></span>
                    </li>
                    <li>
                        <span class="label" style="color:red;"><fmt:message key="demographic.demographicaddrecordhtm.formNameUsed"/>:</span>
                        <span class="info" style="color:red;"><carlos:encode value="${readView.alias}" context="html"/></span>
                    </li>
                    <li><span class="label"><fmt:message key="demographic.demographicaddrecordhtm.formPronouns"/>:</span>
                        <span class="info"><carlos:encode value="${readView.pronoun}" context="html"/></span>
                    </li>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formSex"/>:</span>
                        <span class="info"><carlos:encode value="${readView.sexDisplay}" context="html"/></span>
                    </li>
                    <li><span class="label"><fmt:message key="demographic.demographicaddrecordhtm.formGender"/>:</span>
                        <span class="info"><carlos:encode value="${readView.gender}" context="html"/></span>
                    </li>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.msgDemoAge"/>:</span>
                        <span class="info"><carlos:encode value="${readView.ageDisplay}" context="html"/>&nbsp;(<fmt:message key="demographic.demographiceditdemographic.formDOB"/>: <carlos:encode value="${readView.birthYear}" context="html"/>-<carlos:encode value="${readView.birthMonth}" context="html"/>-<carlos:encode value="${readView.birthDate}" context="html"/>)</span>
                    </li>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.msgDemoLanguage"/>:</span>
                        <span class="info"><carlos:encode value="${readView.officialLanguage}" context="html"/></span>
                    </li>
                    <c:if test="${not empty readView.selectedCountryName}">
                        <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.msgCountryOfOrigin"/>:</span>
                            <span class="info">${carlos:forHtml(readView.selectedCountryName)}</span>
                        </li>
                    </c:if>
                    <c:if test="${not empty readView.spokenLanguage}">
                        <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.msgSpokenLang"/>:</span>
                            <span class="info"><carlos:encode value="${readView.spokenLanguage}" context="html"/></span>
                        </li>
                    </c:if>
                    <c:if test="${not empty readView.sin}">
                        <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.msgSIN"/>:</span>
                            <span class="info"><carlos:encode value="${readView.sin}" context="html"/></span>
                        </li>
                    </c:if>
                    <c:if test="${readView.firstNationsEnabled}">
                        <li><span class="label">First Nation:</span>
                            <span class="info">${carlos:forHtml(readView.firstNationsAboriginal)}</span>
                        </li>
                        <li><span class="label">Status Number:</span>
                            <span class="info">${carlos:forHtml(readView.firstNationsStatusNum)}</span>
                        </li>
                        <li><span class="label">First Nation Community:</span>
                            <span class="info">${carlos:forHtml(readView.firstNationsCommunity)}</span>
                        </li>
                    </c:if>
                </ul>
            </div>

            <c:choose>
                <c:when test="${not readView.newContactsUi}">
                    <div class="demographicSection" id="otherContacts">
                        <h3><i class="fa-solid fa-address-book" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.msgOtherContacts"/>
                            <a class="h3-pill" href="#"
                               data-popup="named" data-height="700" data-width="960"
                               data-popup-url="${carlos:forHtmlAttribute(ctx)}/demographic/AddRelation?demo=${carlos:forUriComponent(readView.demographicNo)}"
                               data-window="AddRelation">
                                <fmt:message key="demographic.demographiceditdemographic.msgAddRelation"/></a>
                        </h3>
                        <ul>
                            <c:forEach items="${readView.legacyRelationships}" var="rel">
                                <li><span class="label"><carlos:encode value="${rel.relation}" context="html"/><c:if test="${rel.sdm}"><span title="SDM">/SDM</span></c:if><c:if test="${rel.ec}"><span title="Emergency Contact">/EC</span></c:if>:</span>
                                    <span class="info"><carlos:encode value="${rel.lastName}" context="html"/>, <carlos:encode value="${rel.firstName}" context="html"/>, H:<carlos:encode value="${rel.homePhone}" context="html"/><carlos:encode value="${rel.formattedWorkPhone}" context="html"/><carlos:encode value="${rel.formattedCellPhone}" context="html"/>
                                        <a target="demographic${carlos:forHtmlAttribute(rel.demographicNo)}" href="${carlos:forHtmlAttribute(ctx)}/demographic/DemographicEdit?demographic_no=${carlos:forUriComponent(rel.demographicNo)}">M</a>
                                        <a target="encounter${carlos:forHtmlAttribute(rel.demographicNo)}" data-popup="chart" data-height="800" data-width="1200" href="${carlos:forHtmlAttribute(ctx)}${carlos:forHtmlAttribute(rel.encounterUrl)}">E</a>
                                    </span>
                                </li>
                            </c:forEach>
                        </ul>
                    </div>
                </c:when>
                <c:otherwise>
                    <div class="demographicSection" id="otherContacts2">
                        <h3><i class="fa-solid fa-address-book" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.msgOtherContacts"/>:
                            <b><a href="#"
                                  data-popup="named" data-height="700" data-width="960"
                                  data-popup-url="${carlos:forHtmlAttribute(ctx)}/demographic/Contact?demographic_no=${carlos:forUriComponent(readView.demographicNo)}"
                                  data-window="ManageContacts">
                                <fmt:message key="demographic.demographiceditdemographic.msgManageContacts"/></a></b>
                        </h3>
                        <ul>
                            <c:forEach items="${readView.contacts}" var="dContact">
                                <li><span class="label"><carlos:encode value="${dContact.role}" context="html"/>:</span>
                                    <span class="info"><carlos:encode value="${dContact.contactName}" context="html"/><c:if test="${dContact.sdm}"><span title="SDM">/SDM</span></c:if><c:if test="${dContact.ec}"><span title="Emergency Contact">/EC</span></c:if>
                                        <c:choose>
                                            <c:when test="${dContact.linkKind eq 'master'}">
                                                <a target="demographic${carlos:forHtmlAttribute(dContact.contactId)}" href="${carlos:forHtmlAttribute(ctx)}/demographic/DemographicEdit?demographic_no=${carlos:forUriComponent(dContact.contactId)}">M</a>
                                            </c:when>
                                            <c:when test="${dContact.linkKind eq 'details'}">
                                                <a target="_blank" href="${carlos:forHtmlAttribute(ctx)}/demographic/ContactView?id=${carlos:forUriComponent(dContact.contactId)}">details</a>
                                            </c:when>
                                        </c:choose>
                                    </span>
                                </li>
                            </c:forEach>
                        </ul>
                    </div>
                </c:otherwise>
            </c:choose>

            <div class="demographicSection" id="clinicStatus">
                <h3><i class="fa-solid fa-hospital" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.msgClinicStatus"/>
                    <a class="h3-pill" href="#"
                       data-popup="named" data-height="1000" data-width="650"
                       data-popup-url="${carlos:forHtmlAttribute(ctx)}${carlos:forHtmlAttribute(readView.enrollmentHistoryUrl)}"
                       data-window="enrollmentHistory"><fmt:message key="demographic.demographiceditdemographic.msgEnrollmentHistory"/></a>
                </h3>
                <ul>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formRosterStatus"/>:</span>
                        <span class="info"><carlos:encode value="${readView.rosterStatusDisplay}" context="html"/></span>
                    </li>
                    <c:if test="${readView.showRosterDate}">
                        <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.DateJoined"/>:</span>
                            <span class="info"><carlos:encode value="${readView.rosterDate}" context="html"/></span>
                        </li>
                    </c:if>
                    <c:if test="${readView.showEnrolledTo}">
                        <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.RosterEnrolledTo"/>:</span>
                            <span class="info"><carlos:encode value="${readView.enrolledToName}" context="html"/></span>
                        </li>
                    </c:if>
                    <c:if test="${readView.showTerminationDate}">
                        <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.RosterTerminationDate"/>:</span>
                            <span class="info"><carlos:encode value="${readView.rosterTerminationDate}" context="html"/></span>
                        </li>
                        <c:if test="${readView.showTerminationReason}">
                            <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.RosterTerminationReason"/>:</span>
                                <span class="info"><carlos:encode value="${readView.rosterTerminationReason}" context="html"/></span>
                            </li>
                        </c:if>
                    </c:if>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formPatientStatus"/>:</span>
                        <span class="info">
                            <c:choose>
                                <c:when test="${readView.patientStatus eq 'DE'}">
                                    <b style="color: #FF0000;"><carlos:encode value="${readView.patientStatus}" context="html"/></b>
                                </c:when>
                                <c:when test="${readView.patientStatus eq 'IN'}">
                                    <b style="color: #0000FF;"><carlos:encode value="${readView.patientStatus}" context="html"/></b>
                                </c:when>
                                <c:otherwise>
                                    <carlos:encode value="${readView.patientStatus}" context="html"/>
                                </c:otherwise>
                            </c:choose>
                        </span>
                    </li>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.PatientStatusDate"/>:</span>
                        <span class="info"><carlos:encode value="${readView.patientStatusDate}" context="html"/></span>
                    </li>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formChartNo"/>:</span>
                        <span class="info"><carlos:encode value="${readView.chartNo}" context="html"/></span>
                    </li>
                    <c:if test="${readView.showMeditechId}">
                        <li><span class="label">Meditech ID:</span>
                            <span class="info"><carlos:encode value="${readView.meditechId}" context="html"/></span>
                        </li>
                    </c:if>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.cytolNum"/>:</span>
                        <span class="info"><carlos:encode value="${readView.cytolNum}" context="html"/></span>
                    </li>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formDateJoined1"/>:</span>
                        <span class="info"><carlos:encode value="${readView.dateJoined}" context="html"/></span>
                    </li>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formEndDate"/>:</span>
                        <span class="info"><carlos:encode value="${readView.endDate}" context="html"/></span>
                    </li>
                    <c:if test="${readView.showPhu}">
                        <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formPHU"/>:</span>
                            <span class="info">${carlos:forHtml(readView.phuName)}</span>
                        </li>
                    </c:if>
                </ul>
            </div>

            <div class="demographicSection" id="rxInteractionWarningLevelDisplay">
                <h3><i class="fa-solid fa-pills" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.rxInteractionWarningLevel"/></h3>
                <span class="label"><fmt:message key="demographic.demographiceditdemographic.rxInteractionWarningLevel"/>:</span>
                <span class="info"><carlos:encode value="${readView.rxWarningLevelLabel}" context="html"/></span>
            </div>

            <div class="demographicSection" id="paperChartIndicator">
                <h3><i class="fa-solid fa-folder" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.paperChartIndicator"/></h3>
                <ul>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.paperChartIndicator.archived"/>:</span>
                        <span class="info"><carlos:encode value="${readView.paperChartArchivedLabel}" context="html"/></span>
                    </li>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.paperChartIndicator.dateArchived"/>:</span>
                        <span class="info"><carlos:encode value="${readView.paperChartArchivedDate}" context="html"/></span>
                    </li>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.paperChartIndicator.programArchived"/>:</span>
                        <span class="info"><carlos:encode value="${readView.paperChartArchivedProgram}" context="html"/></span>
                    </li>
                </ul>
            </div>

            <c:if test="${readView.privateConsentEnabled}">
                <div class="demographicSection" id="consent">
                    <h3><i class="fa-solid fa-file-signature" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.consent"/></h3>
                    <ul>
                        <c:if test="${masterRecord.programConsent}">
                            <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.privacyConsent"/>:</span>
                                <span class="info"><carlos:encode value="${readView.privacyConsent}" context="html"/></span>
                            </li>
                            <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.informedConsent"/>:</span>
                                <span class="info"><carlos:encode value="${readView.informedConsent}" context="html"/></span>
                            </li>
                            <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.usConsent"/>:</span>
                                <span class="info"><carlos:encode value="${readView.usSigned}" context="html"/></span>
                            </li>
                        </c:if>
                        <c:if test="${readView.useNewConsentModule}">
                            <c:forEach items="${patientConsents}" var="patientConsent">
                                <c:if test="${not empty patientConsent.optout}">
                                    <li>
                                        <c:if test="${patientConsent.consentType.active}">
                                            <%-- The popup shows the consent type's description as text. --%>
                                            <span class="popup label"
                                                  data-record-mouseover="consent-help"
                                                  data-description="${carlos:forHtmlAttribute(carlos:forHtml(patientConsent.consentType.description))}">
                                                ${carlos:forHtml(patientConsent.consentType.name)}
                                                <span class="visually-hidden"> ${carlos:forHtml(patientConsent.consentType.description)}</span>
                                            </span>
                                            <c:choose>
                                                <c:when test="${patientConsent.optout}">
                                                    <span class="info" style="color:red;"><fmt:message key="demographic.demographiceditdemographic.consentStatusOptedOut"><fmt:param value="${carlos:forHtml(patientConsent.optoutDate)}"/></fmt:message></span>
                                                </c:when>
                                                <c:otherwise>
                                                    <span class="info" style="color:green;"><fmt:message key="demographic.demographiceditdemographic.consentStatusConsented"><fmt:param value="${carlos:forHtml(patientConsent.consentDate)}"/></fmt:message></span>
                                                </c:otherwise>
                                            </c:choose>
                                        </c:if>
                                    </li>
                                </c:if>
                            </c:forEach>
                        </c:if>
                    </ul>
                </div>
            </c:if>

            <c:if test="${readView.showCustomSection}">
                <div id="special" class="demographicSection">
                    <h3><i class="fa-solid fa-sliders" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.msgCustom"/></h3>
                    <ul>
                        <c:forEach items="${readView.customFields}" var="field">
                            <li>
                                <carlos:encode value="${field.name}" context="html"/>: <strong><carlos:encode value="${field.value}" context="html"/></strong>
                            </li>
                        </c:forEach>
                        <c:if test="${readView.showHasPrimary}">
                            <li>
                                Has Primary Care Physician: <strong><carlos:encode value="${readView.hasPrimaryCarePhysician}" context="html"/></strong>
                            </li>
                        </c:if>
                        <c:if test="${readView.showEmpStatus}">
                            <li>
                                Employment Status: <strong><carlos:encode value="${readView.employmentStatus}" context="html"/></strong>
                            </li>
                        </c:if>
                    </ul>
                </div>
            </c:if>
        </div>

        <div class="rightSection">
            <div class="demographicSection" id="contactInformation">
                <h3><i class="fa-solid fa-phone" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.msgContactInfo"/></h3>
                <ul>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formPhoneH"/>(<button
                            class="popup" type="button" aria-haspopup="dialog" data-history="phone"
                            title="Home phone History"><fmt:message key="web.record.details.history"/></button>):</span>
                        <span class="info"><carlos:encode value="${readView.phone}" context="html"/> <carlos:encode value="${readView.hPhoneExt}" context="html"/> <c:if test="${readView.homePreferred}"><span class="badge text-bg-secondary"><fmt:message key="phone.preferred"/></span></c:if></span>
                    </li>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formPhoneW"/>(<button
                            class="popup" type="button" aria-haspopup="dialog" data-history="phone2"
                            title="Work phone History"><fmt:message key="web.record.details.history"/></button>):</span>
                        <span class="info"><carlos:encode value="${readView.phone2}" context="html"/> <carlos:encode value="${readView.wPhoneExt}" context="html"/> <c:if test="${readView.workPreferred}"><span class="badge text-bg-secondary"><fmt:message key="phone.preferred"/></span></c:if></span>
                    </li>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formPhoneC"/>(<button
                            class="popup" type="button" aria-haspopup="dialog" data-history="cell"
                            title="cell phone History"><fmt:message key="web.record.details.history"/></button>):</span>
                        <span class="info"><carlos:encode value="${readView.cellPhone}" context="html"/> <c:if test="${readView.cellPreferred}"><span class="badge text-bg-secondary"><fmt:message key="phone.preferred"/></span></c:if></span>
                    </li>
                    <li><span class="label"><fmt:message key="demographic.demographicaddrecordhtm.formPhoneComment"/>:</span>
                        <span class="info"><carlos:encode value="${readView.phoneComment}" context="html"/></span>
                    </li>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formAddr"/>(<button
                            class="popup" type="button" aria-haspopup="dialog" data-history="address"
                            title="Address History"><fmt:message key="web.record.details.history"/></button>):</span>
                        <span class="info"><carlos:encode value="${readView.address}" context="html"/></span>
                    </li>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formCity"/>:</span>
                        <span class="info"><carlos:encode value="${readView.city}" context="html"/></span>
                    </li>
                    <li><span class="label">
                        <c:choose>
                            <c:when test="${not empty readView.provinceLabelCustom}"><carlos:encode value="${readView.provinceLabelCustom}" context="html"/></c:when>
                            <c:otherwise><fmt:message key="demographic.demographiceditdemographic.formProcvince"/></c:otherwise>
                        </c:choose>:</span>
                        <span class="info"><carlos:encode value="${readView.provinceDisplay}" context="html"/></span>
                    </li>
                    <li><span class="label">
                        <c:choose>
                            <c:when test="${not empty readView.postalLabelCustom}"><carlos:encode value="${readView.postalLabelCustom}" context="html"/></c:when>
                            <c:otherwise><fmt:message key="demographic.demographiceditdemographic.formPostal"/></c:otherwise>
                        </c:choose>:</span>
                        <span class="info"><carlos:encode value="${readView.postal}" context="html"/></span>
                    </li>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formResidentialAddr"/>:</span>
                        <span class="info"><carlos:encode value="${readView.residentialAddress}" context="html"/></span>
                    </li>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formResidentialCity"/>:</span>
                        <span class="info"><carlos:encode value="${readView.residentialCity}" context="html"/></span>
                    </li>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formResidentialProvince"/>:</span>
                        <span class="info"><carlos:encode value="${readView.residentialProvinceDisplay}" context="html"/></span>
                    </li>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formResidentialPostal"/>:</span>
                        <span class="info"><carlos:encode value="${readView.residentialPostal}" context="html"/></span>
                    </li>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formEmail"/>:</span>
                        <span class="info"><carlos:encode value="${readView.email}" context="html"/></span>
                    </li>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formNewsLetter"/>:</span>
                        <span class="info"><carlos:encode value="${readView.newsletter}" context="html"/></span>
                    </li>
                </ul>
            </div>

            <div class="demographicSection" id="healthInsurance">
                <h3><i class="fa-solid fa-shield-halved" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.msgHealthIns"/></h3>
                <ul>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formHin"/>:</span>
                        <span class="info"><carlos:encode value="${readView.hin}" context="html"/>&nbsp;<carlos:encode value="${readView.ver}" context="html"/></span>
                    </li>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formHCType"/>:</span>
                        <span class="info"><carlos:encode value="${readView.hcType}" context="html"/></span>
                    </li>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formEFFDate"/>:</span>
                        <span class="info"><carlos:encode value="${readView.effDate}" context="html"/></span>
                    </li>
                    <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formHCRenewDate"/>:</span>
                        <span class="info"><carlos:encode value="${readView.hcRenewDate}" context="html"/></span>
                    </li>
                </ul>
                <c:if test="${readView.firstNationsEnabled}">
                    <jsp:include page="/WEB-INF/jsp/demographic/displayFirstNationsModule.jsp" flush="false">
                        <jsp:param name="demo" value="${readView.demographicNo}"/>
                        <jsp:param name="fncommunity" value="${readView.firstNationsCommunity}"/>
                    </jsp:include>
                </c:if>
            </div>

            <c:if test="${readView.workflowEnhanceEnabled}">
                <div class="demographicSection">
                    <h3><i class="fa-solid fa-user-doctor" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.msgInternalProviders"/></h3>
                    <div class="provider-schedule">
                        <ul>
                            <c:forEach items="${readView.quickBookingProviders}" var="qb">
                                <li>
                                    <c:choose>
                                        <c:when test="${not empty qb.altLabel}"><carlos:encode value="${qb.altLabel}" context="html"/></c:when>
                                        <c:when test="${not empty readView.doctorLabelCustom}"><carlos:encode value="${readView.doctorLabelCustom}" context="html"/></c:when>
                                        <c:otherwise><fmt:message key="demographic.demographiceditdemographic.formDoctor"/></c:otherwise>
                                    </c:choose>:
                                    <b><carlos:encode value="${qb.displayName}" context="html"/></b>
                                    <record:appointmentDays providerRole="${qb.role}" days="${qb.days}"/>
                                </li>
                            </c:forEach>
                        </ul>
                    </div>
                </div>
            </c:if>

            <c:if test="${readView.healthCareTeamEnabled}">
                <jsp:include page="/WEB-INF/jsp/demographic/displayHealthCareTeam.jsp">
                    <jsp:param name="demographicNo" value="${readView.demographicNo}"/>
                </jsp:include>
            </c:if>

            <c:if test="${readView.clinicStatusModuleEnabled}">
                <div class="demographicSection" id="patientClinicStatus">
                    <h3><i class="fa-solid fa-users" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.msgPatientClinicStatus"/></h3>
                    <ul>
                        <li><span class="label">
                            <c:choose>
                                <c:when test="${not empty readView.doctorLabelCustom}"><carlos:encode value="${readView.doctorLabelCustom}" context="html"/></c:when>
                                <c:otherwise><fmt:message key="demographic.demographiceditdemographic.formMRP"/></c:otherwise>
                            </c:choose>:</span>
                            <span class="info"><carlos:encode value="${readView.mrpName}" context="html"/></span>
                        </li>
                        <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formNurse"/>:</span>
                            <span class="info"><carlos:encode value="${readView.nurseName}" context="html"/></span>
                        </li>
                        <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formMidwife"/>:</span>
                            <span class="info"><carlos:encode value="${readView.midwifeName}" context="html"/></span>
                        </li>
                        <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formResident"/>:</span>
                            <span class="info"><carlos:encode value="${readView.residentName}" context="html"/></span>
                        </li>
                        <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formRefDoc"/>:</span>
                            <span class="info"><carlos:encode value="${readView.refDoc}" context="html"/></span>
                        </li>
                        <li><span class="label"><fmt:message key="demographic.demographiceditdemographic.formRefDocNo"/>:</span>
                            <span class="info"><carlos:encode value="${readView.refDocNo}" context="html"/></span>
                        </li>
                    </ul>
                </div>
            </c:if>

            <div class="demographicSection" id="notes">
                <h3><i class="fa-solid fa-note-sticky" aria-hidden="true"></i> <fmt:message key="demographic.demographiceditdemographic.formNotes"/></h3>
                <div class="record-text"><carlos:encode value="${readView.notes}" context="html"/></div>
            </div>

            <c:if test="${readView.programAdmissionsEnabled}">
                <div class="demographicSection" id="programs">
                    <h3><i class="fa-solid fa-building" aria-hidden="true"></i> Programs</h3>
                    <ul>
                        <c:forEach items="${readView.serviceProgramNames}" var="programName">
                            <li><span class="label">Service:</span><span class="info"><carlos:encode value="${programName}" context="html"/></span></li>
                        </c:forEach>
                    </ul>
                </div>
            </c:if>

            <c:if test="${readView.canReadPrograms}">
                <div class="demographicSection" id="clinicalPrograms">
                    <h3><i class="fa-solid fa-hospital-user" aria-hidden="true"></i> Clinical Programs
                        <c:if test="${readView.canWritePrograms}">
                            <a href="${carlos:forHtmlAttribute(ctx)}${carlos:forHtmlAttribute(readView.programReferralUrl)}"
                               target="_blank" rel="noopener"
                               style="font-size:12px;margin-left:8px;">[+ Refer to Program]</a>
                        </c:if>
                    </h3>
                    <ul>
                        <c:choose>
                            <c:when test="${empty readView.clinicalPrograms}">
                                <li><span class="info text-muted">No clinical program referrals.</span></li>
                            </c:when>
                            <c:otherwise>
                                <c:forEach items="${readView.clinicalPrograms}" var="progSummary">
                                    <li><span class="label"><carlos:encode value="${progSummary.status}" context="html"/>:</span>
                                        <span class="info"><carlos:encode value="${progSummary.displayName}" context="html"/></span>
                                    </li>
                                </c:forEach>
                            </c:otherwise>
                        </c:choose>
                    </ul>
                </div>
            </c:if>
        </div>
    </div>
</div>
<!--newEnd-->

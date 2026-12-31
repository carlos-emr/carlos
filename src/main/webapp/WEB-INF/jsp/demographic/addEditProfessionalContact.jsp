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

<%--
    Add/edit form for a professional contact, shown in the search popup's window.
    Features: posts to /demographic/ContactSaveProfessional, then hands the saved
    contact back to the opener.
    Model: contact, the entry to show (a new one has no id); contactType, 2 for an
    external professional contact or 3 for a specialist; demographicContactId, the
    member of a patient's team for whom the form is open, or 0; contactRole, what
    the list of specialties selects; saved, set after a save.
    The hand-back goes to the opener's popUpData callback when it has one (Health
    Care Team panel, which links the contact to the patient). Otherwise (Contacts
    editor) it fills the opener's fields that the parameters parentForm,
    parentElementId and parentElementName name, provided that row's type select
    still matches the saved contact; the Contacts editor links the patient when it
    is saved.
    @since 2026.08 (#4987)
--%>


<%@ include file="/taglibs.jsp" %>
<fmt:setBundle basename="oscarResources"/>




<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>

<html>
    <head>
        <%@ include file="record-policy.jspf" %>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="${pageContext.request.contextPath}/js/global.js" integrity="sha384-fN13EUrYXZkbgbPSDU5hWZG8zBI2EHSoHj5OJGWyMTO+MqbTug8sZw1T1UfHsWAq"></script>
        <title><fmt:message key="demographic.profContactForm.title"/></title>
        <script src="${pageContext.request.contextPath}/js/demographic/professional-contact-editor.js" integrity="sha384-CI3kBseR51QzsGBU15E/sqIxphFbqfPfF4S6O/KUDBuFnp/V3pqWutf4loTjXqdz"
                data-contact-id="${carlos:forHtmlAttribute(saved ? contact.id : '')}"
                data-demographic-contact-id="${carlos:forHtmlAttribute(demographicContactId)}"
                data-contact-role="${carlos:forHtmlAttribute(contactRole)}"
                data-contact-name="${carlos:forHtmlAttribute(contact.formattedName)}"
                data-contact-type="${carlos:forHtmlAttribute(contactType)}"
                data-parent-form="${carlos:forHtmlAttribute(param.parentForm)}"
                data-parent-element-id="${carlos:forHtmlAttribute(param.parentElementId)}"
                data-parent-element-name="${carlos:forHtmlAttribute(param.parentElementName)}"></script>
    </head>
    <body bgcolor="ivory" data-record-load="setfocus" topmargin="0" leftmargin="0" rightmargin="0">
        <%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>
    <table BORDER="0" CELLPADDING="0" CELLSPACING="0" WIDTH="100%">
        <tr>
            <td align="left">&nbsp;</td>
        </tr>
    </table>

        <table BORDER="1" CELLPADDING="0" CELLSPACING="0" WIDTH="100%">
            <tr BGCOLOR="#CCFFFF">
                <th style="text-align:center;">
                    <c:choose>
                        <c:when test="${ contact.id gt 0 }"><fmt:message key="demographic.profContactForm.edit"/></c:when>
                        <c:otherwise><fmt:message key="demographic.profContactForm.add"/></c:otherwise>
                    </c:choose>
                    <fmt:message key="demographic.profContactForm.titleSuffix"/>
            </th>
        </tr>
    </table>

    <div id="contactReturnError" role="alert" hidden>
        <fmt:message key="demographic.demographiceditdemographic.msgAjaxError"/>
    </div>
    <form action="${pageContext.request.contextPath}/demographic/ContactSaveProfessional" method="post" id="addEditProfessionalForm" name="contactForm">
        <c:if test="${not empty actionErrors}">
            <div class="alert alert-danger" role="alert"><carlos:messages value="${actionErrors}" cssClass="errorMessage"/></div>
        </c:if>
        <input type="hidden" name="specialistEditVersion" value="${carlos:forHtmlAttribute(specialistEditVersion)}"/>
        <c:if test="${ contact.id gt 0 }">
            <input type="hidden" name="id" value="${ contact.id }"/>
        </c:if>

        <input type="hidden" name="demographicContactId" value="${carlos:forHtmlAttribute(demographicContactId)}"/>
        <input type="hidden" name="contactType" id="contactType" value="${carlos:forHtmlAttribute(contactType)}"/>
        <input type="hidden" name="parentForm" value="${carlos:forHtmlAttribute(param.parentForm)}"/>
        <input type="hidden" name="parentElementId" value="${carlos:forHtmlAttribute(param.parentElementId)}"/>
        <input type="hidden" name="parentElementName" value="${carlos:forHtmlAttribute(param.parentElementName)}"/>

        <table width="100%" border="0" cellspacing="2" cellpadding="2">
            <tr>
                <td>&nbsp;</td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.lastName"/></b></td>
                <td>
                    <input type="text" name="lastName" id="lastName"
                           value="${carlos:forHtmlAttribute(contact.lastName)}" size="30">
                </td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.firstName"/></b></td>
                <td>
                    <input type="text" name="firstName" id="firstName"
                           value="${carlos:forHtmlAttribute(contact.firstName)}" size="30">
                </td>
            </tr>
            <tr>
                <td align="right"><b><label for="address"><fmt:message key="demographic.contactForm.address"/></label></b></td>
                <td>
                    <textarea name="address" id="address" cols="50" rows="2">${carlos:forHtmlContent(contact.address)}</textarea>
                </td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.address2"/></b></td>
                <td>
                    <input type="text" name="address2" id="address2"
                           value="${carlos:forHtmlAttribute(contact.address2)}" size="50">
                </td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.city"/></b></td>
                <td>
                    <input type="text" name="city" id="city" value="${carlos:forHtmlAttribute(contact.city)}"
                           size="30">
                </td>
            </tr>
            <tr bgcolor="#EEEEFF">
                <td align="right"><b><fmt:message key="demographic.contactForm.province"/></b></td>
                <td>

                    <select name="province" id="province">
                        <c:set var="provinceToken" value="|${contact.province}|"/>
                        <c:if test="${empty contact.province or fn:contains(contact.province, '|') or not fn:contains('|AB|BC|MB|NB|NL|NT|NS|NU|ON|PE|QC|SK|YT|US|', provinceToken)}">
                            <option value="${carlos:forHtmlAttribute(contact.province)}" selected="selected">${carlos:forHtmlContent(contact.province)}</option>
                        </c:if>
                        <option value="AB" ${ contact.province eq 'AB' ? 'selected' : '' }><fmt:message key="admin.sitesAdminDetail.province.AB"/></option>
                        <option value="BC" ${ contact.province eq 'BC' ? 'selected' : '' }><fmt:message key="admin.sitesAdminDetail.province.BC"/></option>
                        <option value="MB" ${ contact.province eq 'MB' ? 'selected' : '' }><fmt:message key="admin.sitesAdminDetail.province.MB"/></option>
                        <option value="NB" ${ contact.province eq 'NB' ? 'selected' : '' }><fmt:message key="admin.sitesAdminDetail.province.NB"/></option>
                        <option value="NL" ${ contact.province eq 'NL' ? 'selected' : '' }><fmt:message key="admin.sitesAdminDetail.province.NL"/></option>
                        <option value="NT" ${ contact.province eq 'NT' ? 'selected' : '' }><fmt:message key="admin.sitesAdminDetail.province.NT"/></option>
                        <option value="NS" ${ contact.province eq 'NS' ? 'selected' : '' }><fmt:message key="admin.sitesAdminDetail.province.NS"/></option>
                        <option value="NU" ${ contact.province eq 'NU' ? 'selected' : '' }><fmt:message key="admin.sitesAdminDetail.province.NU"/></option>
                        <option value="ON" ${ contact.province eq 'ON' ? 'selected' : '' }><fmt:message key="admin.sitesAdminDetail.province.ON"/></option>
                        <option value="PE" ${ contact.province eq 'PE' ? 'selected' : '' }><fmt:message key="admin.sitesAdminDetail.province.PE"/></option>
                        <option value="QC" ${ contact.province eq 'QC' ? 'selected' : '' }><fmt:message key="admin.sitesAdminDetail.province.QC"/></option>
                        <option value="SK" ${ contact.province eq 'SK' ? 'selected' : '' }><fmt:message key="admin.sitesAdminDetail.province.SK"/></option>
                        <option value="YT" ${ contact.province eq 'YT' ? 'selected' : '' }><fmt:message key="admin.sitesAdminDetail.province.YT"/></option>
                        <option value="US" ${ contact.province eq 'US' ? 'selected' : '' }><fmt:message key="demographic.contactForm.usResident"/></option>
                    </select>

                    <label for="country"><fmt:message key="demographic.contactForm.country"/> </label>
                    <input type="text" name="country" id="country"
                           value="${carlos:forHtmlAttribute(contact.country)}" size="2" maxlength="2">
                </td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.postal"/></b></td>
                <td>
                    <input type="text" name="postal" id="postal"
                           value="${carlos:forHtmlAttribute(contact.postal)}" size="30">
                </td>
            </tr>
            <tr>
                <td align="right"><b><label for="residencePhone"><fmt:message key="demographic.contactForm.resPhone"/></label></b></td>
                <td>
                    <input data-carlos-phone="phone" data-carlos-phone-notes="contactNotes" type="text" name="residencePhone" id="residencePhone"
                           value="${carlos:forHtmlAttribute(contact.residencePhone)}" size="30">
                </td>
            </tr>
            <tr>
                <td align="right"><b><label for="cellPhone"><fmt:message key="demographic.contactForm.cellPhone"/></label></b></td>
                <td>
                    <input data-carlos-phone="phone" data-carlos-phone-notes="contactNotes" type="text" name="cellPhone" id="cellPhone"
                           value="${carlos:forHtmlAttribute(contact.cellPhone)}" size="30">
                </td>
            </tr>
            <tr>
                <td align="right"><b><label for="workPhone"><fmt:message key="demographic.contactForm.workPhone"/></label></b></td>
                <td>
                    <input data-carlos-phone="phone" data-carlos-phone-ext="workPhoneExtension" data-carlos-phone-notes="contactNotes" type="text" name="workPhone" id="workPhone"
                           value="${carlos:forHtmlAttribute(contact.workPhone)}" size="15"/>
                    <label for="workPhoneExtension"><fmt:message key="demographic.contactForm.ext"/></label> <input data-carlos-phone="ext" data-carlos-phone-notes="contactNotes" type="text" name="workPhoneExtension" id="workPhoneExtension"
                                data-carlos-phone-joined-base="${contactType eq 3 ? 'workPhone' : ''}"
                                value="${carlos:forHtmlAttribute(contact.workPhoneExtension)}" size="10"/>
                </td>
            </tr>
            <tr>
                <td align="right"><b><label for="fax"><fmt:message key="demographic.contactForm.fax"/></label></b></td>
                <td>
                    <input data-carlos-phone="fax" data-carlos-phone-notes="contactNotes" type="text" name="fax" id="fax" value="${carlos:forHtmlAttribute(contact.fax)}"
                           size="30">
                </td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.email"/></b></td>
                <td>
                    <input type="text" name="email" id="email"
                           value="${carlos:forHtmlAttribute(contact.email)}" size="30">
                </td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.specialty"/></b></td>
                <td>
                    <oscar:oscarPropertiesCheck property="DEMOGRAPHIC_PATIENT_HEALTH_CARE_TEAM" value="true">
                        <c:set var="selectedSpecialty" value="${ not empty contactRole ? contactRole : contact.specialty }"/>
                        <select id="specialty" name="specialty">
                            <%-- The role may be text, as the Contacts editor writes it: compare as text and keep a role the list does not hold. --%>
                            <c:set var="specialtyListed" value="${ empty selectedSpecialty }"/>
                            <c:forEach items="${ specialties }" var="specialtyType">
                                <c:set var="specialtyId" value="${ '' += specialtyType.id }"/>
                                <c:if test="${ specialtyId eq selectedSpecialty }"><c:set var="specialtyListed" value="${ true }"/></c:if>
                                <option value="${ specialtyId }" ${ specialtyId eq selectedSpecialty ? 'selected' : '' } >
                                    ${carlos:forHtml(specialtyType.specialty)}
                                </option>
                            </c:forEach>
                            <c:if test="${ not specialtyListed }">
                                <option value="${carlos:forHtmlAttribute(selectedSpecialty)}" selected>${carlos:forHtmlContent(selectedSpecialty)}</option>
                            </c:if>
                        </select>
                    </oscar:oscarPropertiesCheck>
                    <oscar:oscarPropertiesCheck property="DEMOGRAPHIC_PATIENT_HEALTH_CARE_TEAM" value="false">
                        <input type="text" name="specialty" value="${carlos:forHtmlAttribute(contact.specialty)}"
                               size="30">
                    </oscar:oscarPropertiesCheck>
                </td>
            </tr>
            <tr>
                <td style="text-align: right;"><b><label for="cpso"><fmt:message key="demographic.contactForm.cpso"/></label></b></td>
                <td>
                    <input type="text" name="cpso" id="cpso" value="${carlos:forHtmlAttribute(contact.cpso)}" size="30"
                           aria-describedby="cpsoHint">
                    <%-- Issue #6202: the number is optional for a consultation request; say what it is used for. --%>
                    <div id="cpsoHint" style="font-size: smaller;"><fmt:message key="demographic.contactForm.cpsoHint"/></div>
                </td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.systemId"/></b></td>
                <td>
                    <input type="text" readonly="readonly"
                           name="systemId" value="${carlos:forHtmlAttribute(contact.systemId)}" size="30">
                </td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.note"/></b></td>
                <td>
                    <input type="text" name="note" value="${carlos:forHtmlAttribute(contact.note)}" size="30">
                </td>
            </tr>
            <tr>
                <td>&nbsp;</td>
                <td>&nbsp;</td>
            </tr>
            <tr>
                <td align="center" bgcolor="#CCCCFF" colspan="2">
                    <%-- Check before blur adds a message that can move this button out from under the pointer. --%>
                    <input type="button" name="submitbtn" value="<fmt:message key="admin.resourcebaseurl.btnSave"/>"
                           data-record-pointerdown="check-phone"
                           data-record-click="on-save">
                    <input type="button" name="cancelbtn" value="<fmt:message key="admin.resourcebaseurl.btnExit"/>"
                           data-record-click="close">
                </td>
            </tr>
        </table>
    </form>
    </body>
</html>

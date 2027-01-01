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

<%--
Purpose: Render a new professional-contact association row in the contact editor.
Features: Provider/contact selection, role, consent, active status and notes.
Parameters: id identifies the form row; the hidden association ID starts at zero
            until the window is saved.
@since 2026.08 new-association ID contract
--%>

<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="demographic.procontact.title.consentToContact" var="procontactConsentTitle"/>
<fmt:message key="demographic.procontact.title.active" var="procontactActiveTitle"/>
<carlos:stylesheet href="/css/carlosPage.css"/>
<carlos:script src="/js/carlosPage.js"/>
<carlos:script src="/js/demographic/procontact.js"/>

<div id="procontact_${carlos:forHtmlAttribute(page.id)}">
    <input type="hidden" name="procontact_${carlos:forHtmlAttribute(page.id)}.id" id="procontact_${carlos:forHtmlAttribute(page.id)}.id" value="0"/>

    <button type="button" class="link-button" data-on-click="procontact.delete" data-row-id="${carlos:forHtmlAttribute(page.id)}">[<fmt:message key="global.btnDelete"/>]</button>

    &nbsp;

    <select name="procontact_${carlos:forHtmlAttribute(page.id)}.role" id="procontact_${carlos:forHtmlAttribute(page.id)}.role">
        <option value="Referring Doctor"><fmt:message key="demographic.procontact.role.referringDoctor"/></option>
        <option value="Family Doctor"><fmt:message key="demographic.procontact.role.familyDoctor"/></option>
        <option value="Specialist"><fmt:message key="demographic.procontact.role.specialist"/></option>
        <option value="Dietician"><fmt:message key="demographic.procontact.role.dietician"/></option>
    </select>

    &nbsp;

    <select name="procontact_${carlos:forHtmlAttribute(page.id)}.consentToContact" id="procontact_${carlos:forHtmlAttribute(page.id)}.consentToContact"
            title="${carlos:forHtmlAttribute(procontactConsentTitle)}">
        <option value="1"><fmt:message key="demographic.procontact.consent"/></option>
        <option value="0"><fmt:message key="demographic.procontact.noConsent"/></option>
        <option value="">Unknown</option>
    </select>

    &nbsp;

    <select name="procontact_${carlos:forHtmlAttribute(page.id)}.active" id="procontact_${carlos:forHtmlAttribute(page.id)}.active"
            title="${carlos:forHtmlAttribute(procontactActiveTitle)}">
        <option value="1"><fmt:message key="demographic.procontact.active"/></option>
        <option value="0"><fmt:message key="demographic.procontact.inactive"/></option>
    </select>

    &nbsp;

    <!--  they can be an internal (Demographic) or external (Contact) contact -->

    <select name="procontact_${carlos:forHtmlAttribute(page.id)}.type" id="procontact_${carlos:forHtmlAttribute(page.id)}.type">
        <option value="${carlos:forHtmlAttribute(page.providerType)}"><fmt:message key="demographic.procontact.internal"/></option>
        <c:if test="${page.externalContactEnabled}">
            <option value="${carlos:forHtmlAttribute(page.contactType)}"><fmt:message key="demographic.procontact.external"/></option>
        </c:if>
        <option value="${carlos:forHtmlAttribute(page.specialistType)}"><fmt:message key="demographic.procontact.professionalSpecialist"/></option>
    </select>

    &nbsp;

    <input type="hidden" name="procontact_${carlos:forHtmlAttribute(page.id)}.contactId" value="0"/>
    <input type="text" name="procontact_${carlos:forHtmlAttribute(page.id)}.contactName" id="procontact_${carlos:forHtmlAttribute(page.id)}.contactName" size="20"
           readonly="readonly"/>
    <c:if test="${not empty page.searchLabel}">
        <button type="button" class="link-button" data-on-click="procontact.search" data-row-id="${carlos:forHtmlAttribute(page.id)}"><carlos:encode value="${page.searchLabel}"/></button>
    </c:if>
</div>

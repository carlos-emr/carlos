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

<%--
Purpose: Render a new personal-contact association row in the contact editor.
Features: Contact selection, relationship, SDM/emergency flags, consent and notes.
Parameters: id identifies the form row; the hidden association ID starts at zero
            until the window is saved.
@since 2026.08 new-association ID contract
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:stylesheet href="/css/carlosPage.css"/>
<carlos:script src="/js/carlosPage.js"/>
<carlos:script src="/js/demographic/contact-row.js"/>

<div id="contact_${carlos:forHtmlAttribute(page.id)}">
    <input type="hidden" name="contact_${carlos:forHtmlAttribute(page.id)}.id" id="contact_${carlos:forHtmlAttribute(page.id)}.id" value="0"/>

    <button type="button" class="link-button" data-on-click="contact.delete" data-row-id="${carlos:forHtmlAttribute(page.id)}">[<fmt:message key="global.btnDelete"/>]</button>

    <select name="contact_${carlos:forHtmlAttribute(page.id)}.role" id="contact_${carlos:forHtmlAttribute(page.id)}.role">
        <option value="Mother">Mother</option>
        <option value="Father">Father</option>
        <option value="Parent">Parent</option>
        <option value="Wife">Wife</option>
        <option value="Husband">Husband</option>
        <option value="Partner">Partner</option>
        <option value="Son">Son</option>
        <option value="Daughter">Daughter</option>
        <option value="Brother">Brother</option>
        <option value="Sister">Sister</option>
        <option value="Aunt">Aunt</option>
        <option value="Uncle">Uncle</option>
        <option value="GrandFather">GrandFather</option>
        <option value="GrandMother">GrandMother</option>
        <option value="Neighbour">Neighbour</option>
        <option value="Guardian">Guardian</option>
        <option value="Foster Parent">Foster Parent</option>
        <option value="Next of Kin">Next of Kin</option>
        <option value="Administrative Staff">Administrative Staff</option>
        <option value="Care Giver">Care Giver</option>
        <option value="Power of Attorney">Power of Attorney</option>
        <option value="Insurance">Insurance</option>
        <option value="Guarantor">Guarantor</option>
        <option value="Other">Other</option>
        <option value="">Unknown</option>
    </select>

    &nbsp;

    <select name="contact_${carlos:forHtmlAttribute(page.id)}.consentToContact" id="contact_${carlos:forHtmlAttribute(page.id)}.consentToContact" title="Consent to Contact">
        <option value="1">Consent</option>
        <option value="0">No Consent</option>
        <option value="">Unknown</option>
    </select>

    &nbsp;

    <select name="contact_${carlos:forHtmlAttribute(page.id)}.active" id="contact_${carlos:forHtmlAttribute(page.id)}.active" title="Active">
        <option value="1">Active</option>
        <option value="0">Inactive</option>
    </select>

    &nbsp;
    <!--  they can be an internal (Demographic) or external (Contact) contact -->

    <select name="contact_${carlos:forHtmlAttribute(page.id)}.type" id="contact_${carlos:forHtmlAttribute(page.id)}.type">
        <option value="${carlos:forHtmlAttribute(page.demographicType)}">Internal</option>
        <option value="${carlos:forHtmlAttribute(page.contactType)}">External</option>
    </select>

    <input type="hidden" name="contact_${carlos:forHtmlAttribute(page.id)}.contactId" value="0"/>
    <input type="text" name="contact_${carlos:forHtmlAttribute(page.id)}.contactName" id="contact_${carlos:forHtmlAttribute(page.id)}.contactName" size="20"
           readonly="readonly"/>
    <c:if test="${not empty page.searchLabel}">
        <button type="button" class="link-button" data-on-click="contact.search" data-row-id="${carlos:forHtmlAttribute(page.id)}"><carlos:encode value="${page.searchLabel}"/></button>
    </c:if>

    &nbsp;
    <label for="contact_${carlos:forHtmlAttribute(page.id)}.sdm">SDM:</label>
    <input type="checkbox" name="contact_${carlos:forHtmlAttribute(page.id)}.sdm" id="contact_${carlos:forHtmlAttribute(page.id)}.sdm"/>
    <label for="contact_${carlos:forHtmlAttribute(page.id)}.ec">EC:</label>
    <input type="checkbox" name="contact_${carlos:forHtmlAttribute(page.id)}.ec" id="contact_${carlos:forHtmlAttribute(page.id)}.ec"/>
    <label for="contact_${carlos:forHtmlAttribute(page.id)}.note">Contact Note:</label>
    <textarea name="contact_${carlos:forHtmlAttribute(page.id)}.note" id="contact_${carlos:forHtmlAttribute(page.id)}.note" rows="3" cols="25" title="Contact Note"></textarea>
</div>

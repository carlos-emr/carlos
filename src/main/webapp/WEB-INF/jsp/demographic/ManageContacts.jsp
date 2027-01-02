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
    Manages a patient's personal and professional contact associations.
    Model attribute: page (ManageContactsViewModel).
    Access: PatientContactsController enforces _demographic read access; save enforces POST and patient write access.
    @since 2026.08 (contact workflow corrections and contract documentation)
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.btnAdd" var="manageContactsAdd"/>
<fmt:message key="global.btnSubmit" var="manageContactsSubmit"/>
<fmt:message key="global.btnCancel" var="manageContactsCancel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="demographic.manageContacts.title"/></title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/share/css/OscarStandardLayout.css"/>
    <carlos:stylesheet href="/share/css/extractedFromPages.css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/demographic/contact-row.js" defer="defer"/>
    <carlos:script src="/js/demographic/procontact.js" defer="defer"/>
    <carlos:script src="/js/demographic/manage-contacts.js" defer="defer"/>
</head>
<body class="BodyStyle">
<table class="MainTable" id="scrollNumber1"
       data-start="demographic.manage-contacts"
       data-settings="${carlos:forJsonAttribute(page.settings)}">
    <tr class="MainTableTopRow">
        <td class="MainTableTopRowLeftColumn"><fmt:message key="demographic.manageContacts.title"/></td>
        <td class="MainTableTopRowRightColumn">
            <table class="TopStatusBar">
                <tr>
                    <td><carlos:encode value="${page.patientNameAge}"/></td>
                    <td>&nbsp;</td>
                    <td class="align-right">
                        <a href="${pageContext.request.contextPath}/encounter/ViewAbout" target="_blank" rel="noopener"><fmt:message key="global.about"/></a> |
                        <a href="${pageContext.request.contextPath}/encounter/ViewLicense" target="_blank" rel="noopener"><fmt:message key="global.license"/></a>
                    </td>
                </tr>
            </table>
        </td>
    </tr>
    <tr>
        <td class="MainTableLeftColumn valign-top">
            &nbsp;
            <button type="button" class="link-button" data-on-click="close-window">
                <fmt:message key="demographic.manageContacts.closeWindow"/>
            </button>
        </td>
        <td class="MainTableRightColumn valign-top">
            <output id="manageContactsStatus" role="status"></output>
            <form method="post" name="contactForm" id="contactForm"
                  action="${pageContext.request.contextPath}/demographic/ContactSaveList">
                <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(page.demographicNo)}"/>

                <b><fmt:message key="demographic.manageContacts.personalContacts"/></b>
                <br/>
                <div id="contact_container"></div>
                <input type="hidden" id="contact_num" name="contact_num" value="0"/>
                <button type="button" class="link-button" data-on-click="manage-contacts.add-personal">[<carlos:encode value="${manageContactsAdd}"/>]</button>

                <br/><br/>
                <b><fmt:message key="demographic.manageContacts.professionalContacts"/></b>
                <br/>
                <div id="procontact_container"></div>
                <input type="hidden" id="procontact_num" name="procontact_num" value="0"/>
                <button type="button" class="link-button" data-on-click="manage-contacts.add-professional">[<carlos:encode value="${manageContactsAdd}"/>]</button>

                <br/>

                <input type="submit" value="${carlos:forHtmlAttribute(manageContactsSubmit)}"/>
                &nbsp;&nbsp;
                <input type="button" name="cancel" value="${carlos:forHtmlAttribute(manageContactsCancel)}" data-on-click="close-window"/>
            </form>
        </td>
    </tr>
    <tr>
        <td class="MainTableBottomRowLeftColumn">&nbsp;</td>
        <td class="MainTableBottomRowRightColumn valign-top">&nbsp;</td>
    </tr>
</table>
</body>
</html>

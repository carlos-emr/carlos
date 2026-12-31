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
    Purpose: Adds or changes a person in the contact directory of the clinic.
    Features: Focuses the last name; Save posts the form to /demographic/ContactSave.
    Model: contact, the entry to show. A new one has no id.
    @since 2026-07-07
--%>

<!--
/*
*
* This software is published under the GPL GNU General Public License.
* This program is free software; you can redistribute it and/or
* modify it under the terms of the GNU General Public License
* as published by the Free Software Foundation; either version 3
* of the License, or (at your option) any later version. *
* This program is distributed in the hope that it will be useful,
* but WITHOUT ANY WARRANTY; without even the implied warranty of
* MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
* GNU General Public License for more details.
* You should have received a copy of the GNU General Public License
* along with this program; if not, write to the Free Software
* Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA. *
*
* <OSCAR TEAM>
*/
-->

<%@ include file="/taglibs.jsp" %>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:message key="demographic.contactForm.msgLastNameRequired" var="contactLastNameRequired"/>
<fmt:message key="demographic.contactForm.msgFirstNameRequired" var="contactFirstNameRequired"/>
<html>
    <head>
        <%@ include file="record-policy.jspf" %>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="${pageContext.request.contextPath}/js/global.js" integrity="sha384-fN13EUrYXZkbgbPSDU5hWZG8zBI2EHSoHj5OJGWyMTO+MqbTug8sZw1T1UfHsWAq"></script>
        <title><fmt:message key="demographic.contactForm.title"/></title>
        <script src="${pageContext.request.contextPath}/js/demographic/contact-editor.js" integrity="sha384-Z+6+ALI7ZqMXxw7oiuK9HNmTraCs8xZg9Vg9F1FhPuR75nNmS81YG9HJthWFWYtn"
                data-contact-last-name-required="${carlos:forHtmlAttribute(contactLastNameRequired)}"
                data-contact-first-name-required="${carlos:forHtmlAttribute(contactFirstNameRequired)}"></script>
    </head>
    <body bgcolor="ivory" data-record-load="setfocus" topmargin="0" leftmargin="0"
          rightmargin="0">
        <%@ include file="/WEB-INF/jspf/carlos-phone-input.jspf" %>
    <table BORDER="0" CELLPADDING="0" CELLSPACING="0" WIDTH="100%">
        <tr>
            <td align="left">&nbsp;</td>
        </tr>
    </table>

    <center>
        <table BORDER="1" CELLPADDING="0" CELLSPACING="0" WIDTH="80%">
            <tr BGCOLOR="#CCFFFF">
                <th><fmt:message key="demographic.contactForm.heading"/>
                </th>
            </tr>
        </table>
    </center>
    <form action="${pageContext.request.contextPath}/demographic/ContactSave" method="post">
        <c:if test="${not empty actionErrors}">
            <div class="alert alert-danger" role="alert"><carlos:messages value="${actionErrors}" cssClass="errorMessage"/></div>
        </c:if>
        <input type="hidden" name="id" value="${carlos:forHtmlAttribute(contact.id)}"/>
        <table width="100%" border="0" cellspacing="2" cellpadding="2">
            <tr>
                <td>&nbsp;</td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.lastName"/></b></td>
                <td>
                    <input type="text" name="lastName" value="${carlos:forHtmlAttribute(contact.lastName)}" size="30">
                </td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.firstName"/></b></td>
                <td>
                    <input type="text" name="firstName" value="${carlos:forHtmlAttribute(contact.firstName)}" size="30">
                </td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.address"/></b></td>
                <td>
                    <input type="text" name="address" value="${carlos:forHtmlAttribute(contact.address)}" size="50">
                </td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.address2"/></b></td>
                <td>
                    <input type="text" name="address2" value="${carlos:forHtmlAttribute(contact.address2)}" size="50">
                </td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.city"/></b></td>
                <td>
                    <input type="text" name="city" value="${carlos:forHtmlAttribute(contact.city)}" size="30">
                </td>
            </tr>
            <tr bgcolor="#EEEEFF">
                <td align="right"><label for="contactProvince"><b><fmt:message key="demographic.contactForm.province"/></b></label></td>
                <td>
                    <c:set var="provinceKey" value=",${contact.province},"/>
                    <select name="province" id="contactProvince">
                    <c:if test="${empty contact.province or not fn:contains(',AB,BC,MB,NB,NL,NT,NS,NU,ON,PE,QC,SK,YT,US,', provinceKey)}">
                        <option value="${carlos:forHtmlAttribute(contact.province)}" selected>${carlos:forHtml(contact.province)}</option>
                    </c:if>
                    <option value="AB" ${contact.province eq 'AB' ? 'selected' : ''}><fmt:message key="admin.sitesAdminDetail.province.AB"/></option>
                    <option value="BC" ${contact.province eq 'BC' ? 'selected' : ''}><fmt:message key="admin.sitesAdminDetail.province.BC"/></option>
                    <option value="MB" ${contact.province eq 'MB' ? 'selected' : ''}><fmt:message key="admin.sitesAdminDetail.province.MB"/></option>
                    <option value="NB" ${contact.province eq 'NB' ? 'selected' : ''}><fmt:message key="admin.sitesAdminDetail.province.NB"/></option>
                    <option value="NL" ${contact.province eq 'NL' ? 'selected' : ''}><fmt:message key="admin.sitesAdminDetail.province.NL"/></option>
                    <option value="NT" ${contact.province eq 'NT' ? 'selected' : ''}><fmt:message key="admin.sitesAdminDetail.province.NT"/></option>
                    <option value="NS" ${contact.province eq 'NS' ? 'selected' : ''}><fmt:message key="admin.sitesAdminDetail.province.NS"/></option>
                    <option value="NU" ${contact.province eq 'NU' ? 'selected' : ''}><fmt:message key="admin.sitesAdminDetail.province.NU"/></option>
                    <option value="ON" ${contact.province eq 'ON' ? 'selected' : ''}><fmt:message key="admin.sitesAdminDetail.province.ON"/></option>
                    <option value="PE" ${contact.province eq 'PE' ? 'selected' : ''}><fmt:message key="admin.sitesAdminDetail.province.PE"/></option>
                    <option value="QC" ${contact.province eq 'QC' ? 'selected' : ''}><fmt:message key="admin.sitesAdminDetail.province.QC"/></option>
                    <option value="SK" ${contact.province eq 'SK' ? 'selected' : ''}><fmt:message key="admin.sitesAdminDetail.province.SK"/></option>
                    <option value="YT" ${contact.province eq 'YT' ? 'selected' : ''}><fmt:message key="admin.sitesAdminDetail.province.YT"/></option>
                    <option value="US" ${contact.province eq 'US' ? 'selected' : ''}><fmt:message key="demographic.contactForm.usResident"/></option>
                </select> <fmt:message key="demographic.contactForm.country"/>
                    <input type="text" name="country" value="${carlos:forHtmlAttribute(contact.country)}" size="2"
                           maxlength="2">
                </td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.postal"/></b></td>
                <td>
                    <input type="text" name="postal" value="${carlos:forHtmlAttribute(contact.postal)}" size="30">
                </td>
            </tr>
            <tr>
                <td align="right"><b><label for="residencePhone"><fmt:message key="demographic.contactForm.resPhone"/></label></b></td>
                <td>
                    <input data-carlos-phone="phone" data-carlos-phone-notes="contactNotes" type="text" name="residencePhone" id="residencePhone" value="${carlos:forHtmlAttribute(contact.residencePhone)}"
                           size="30">
                </td>
            </tr>
            <tr>
                <td align="right"><b><label for="cellPhone"><fmt:message key="demographic.contactForm.cellPhone"/></label></b></td>
                <td>
                    <input data-carlos-phone="phone" data-carlos-phone-notes="contactNotes" type="text" name="cellPhone" id="cellPhone" value="${carlos:forHtmlAttribute(contact.cellPhone)}" size="30">
                </td>
            </tr>
            <tr>
                <td align="right"><b><label for="workPhone"><fmt:message key="demographic.contactForm.workPhone"/></label></b></td>
                <td>
                    <input data-carlos-phone="phone" data-carlos-phone-ext="workPhoneExtension" data-carlos-phone-notes="contactNotes" type="text" name="workPhone" id="workPhone" value="${carlos:forHtmlAttribute(contact.workPhone)}"
                           size="15"/>
                    <label for="workPhoneExtension"><fmt:message key="demographic.contactForm.ext"/></label> <input data-carlos-phone="ext" data-carlos-phone-notes="contactNotes" type="text" name="workPhoneExtension" id="workPhoneExtension"
                                value="${carlos:forHtmlAttribute(contact.workPhoneExtension)}" size="10"/>
                </td>
            </tr>
            <tr>
                <td align="right"><b><label for="fax"><fmt:message key="demographic.contactForm.fax"/></label></b></td>
                <td>
                    <input data-carlos-phone="fax" data-carlos-phone-notes="contactNotes" type="text" name="fax" id="fax" value="${carlos:forHtmlAttribute(contact.fax)}" size="30">
                </td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.email"/></b></td>
                <td>
                    <input type="text" name="email" value="${carlos:forHtmlAttribute(contact.email)}" size="30">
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
                    <input type="submit" name="submit" value="<fmt:message key="admin.resourcebaseurl.btnSave"/>"
                           data-record-click="on-save">
                    <input type="button" name="Cancel" value="<fmt:message key="admin.resourcebaseurl.btnExit"/>"
                           data-record-click="close">
                </td>
            </tr>
        </table>
    </form>
    </body>
</html>

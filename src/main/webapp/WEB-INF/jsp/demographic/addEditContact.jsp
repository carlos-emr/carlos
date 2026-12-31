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
    Purpose: Create or edit a contact in the personal contact directory.
    Features: Focus the last-name control and submit the contact form through its Save handler.
    Parameters: The controller supplies the contact model; POST method=saveContact submits contact.* fields.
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
        <script src="${pageContext.request.contextPath}/js/demographic/contact-editor.js" integrity="sha384-DIz+4X4sFBNKa0f+4z9r1HSFJhN1/qnHyiwo0r+69mE7FJbwd8ZpdX4iQBHI2nDv"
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
    <form action="${pageContext.request.contextPath}/demographic/Contact" method="post">
        <c:if test="${requestScope.contactUnavailable}">
            <div class="alert alert-danger" role="alert"><fmt:message key="contact.directory.unavailable"/></div>
        </c:if>
        <input type="hidden" name="contact.id" value="${carlos:forHtmlAttribute(contact.id)}"/>
        <input type="hidden" name="method" value="saveContact"/>
        <table width="100%" border="0" cellspacing="2" cellpadding="2">
            <tr>
                <td>&nbsp;</td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.lastName"/></b></td>
                <td>
                    <input type="text" name="contact.lastName" value="${carlos:forHtmlAttribute(contact.lastName)}" size="30">
                </td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.firstName"/></b></td>
                <td>
                    <input type="text" name="contact.firstName" value="${carlos:forHtmlAttribute(contact.firstName)}" size="30">
                </td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.address"/></b></td>
                <td>
                    <input type="text" name="contact.address" value="${carlos:forHtmlAttribute(contact.address)}" size="50">
                </td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.address2"/></b></td>
                <td>
                    <input type="text" name="contact.address2" value="${carlos:forHtmlAttribute(contact.address2)}" size="50">
                </td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.city"/></b></td>
                <td>
                    <input type="text" name="contact.city" value="${carlos:forHtmlAttribute(contact.city)}" size="30">
                </td>
            </tr>
            <tr bgcolor="#EEEEFF">
                <td align="right"><label for="contactProvince"><b><fmt:message key="demographic.contactForm.province"/></b></label></td>
                <td>
                    <c:set var="region" value="${empty contact.province and not (contact.id gt 0) ? 'ON' : contact.province}"/>
                    <c:set var="regionKey" value=",${region},"/>
                    <select name="contact.province" id="contactProvince">
                    <c:if test="${empty region or not fn:contains(',AB,BC,MB,NB,NL,NT,NS,NU,ON,PE,QC,SK,YT,US,', regionKey)}">
                        <option value="${carlos:forHtmlAttribute(region)}" selected>${carlos:forHtml(region)}</option>
                    </c:if>
                    <option value="AB" ${region eq 'AB' ? 'selected' : ''}><fmt:message key="admin.sitesAdminDetail.province.AB"/></option>
                    <option value="BC" ${region eq 'BC' ? 'selected' : ''}><fmt:message key="admin.sitesAdminDetail.province.BC"/></option>
                    <option value="MB" ${region eq 'MB' ? 'selected' : ''}><fmt:message key="admin.sitesAdminDetail.province.MB"/></option>
                    <option value="NB" ${region eq 'NB' ? 'selected' : ''}><fmt:message key="admin.sitesAdminDetail.province.NB"/></option>
                    <option value="NL" ${region eq 'NL' ? 'selected' : ''}><fmt:message key="admin.sitesAdminDetail.province.NL"/></option>
                    <option value="NT" ${region eq 'NT' ? 'selected' : ''}><fmt:message key="admin.sitesAdminDetail.province.NT"/></option>
                    <option value="NS" ${region eq 'NS' ? 'selected' : ''}><fmt:message key="admin.sitesAdminDetail.province.NS"/></option>
                    <option value="NU" ${region eq 'NU' ? 'selected' : ''}><fmt:message key="admin.sitesAdminDetail.province.NU"/></option>
                    <option value="ON" ${region eq 'ON' ? 'selected' : ''}><fmt:message key="admin.sitesAdminDetail.province.ON"/></option>
                    <option value="PE" ${region eq 'PE' ? 'selected' : ''}><fmt:message key="admin.sitesAdminDetail.province.PE"/></option>
                    <option value="QC" ${region eq 'QC' ? 'selected' : ''}><fmt:message key="admin.sitesAdminDetail.province.QC"/></option>
                    <option value="SK" ${region eq 'SK' ? 'selected' : ''}><fmt:message key="admin.sitesAdminDetail.province.SK"/></option>
                    <option value="YT" ${region eq 'YT' ? 'selected' : ''}><fmt:message key="admin.sitesAdminDetail.province.YT"/></option>
                    <option value="US" ${region eq 'US' ? 'selected' : ''}><fmt:message key="demographic.contactForm.usResident"/></option>
                </select> <fmt:message key="demographic.contactForm.country"/>
                    <input type="text" name="contact.country" value="${carlos:forHtmlAttribute(contact.country)}" size="2"
                           maxlength="2">
                </td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.postal"/></b></td>
                <td>
                    <input type="text" name="contact.postal" value="${carlos:forHtmlAttribute(contact.postal)}" size="30">
                </td>
            </tr>
            <tr>
                <td align="right"><b><label for="contact.residencePhone"><fmt:message key="demographic.contactForm.resPhone"/></label></b></td>
                <td>
                    <input data-carlos-phone="phone" data-carlos-phone-notes="contactNotes" type="text" name="contact.residencePhone" id="contact.residencePhone" value="${carlos:forHtmlAttribute(contact.residencePhone)}"
                           size="30">
                </td>
            </tr>
            <tr>
                <td align="right"><b><label for="contact.cellPhone"><fmt:message key="demographic.contactForm.cellPhone"/></label></b></td>
                <td>
                    <input data-carlos-phone="phone" data-carlos-phone-notes="contactNotes" type="text" name="contact.cellPhone" id="contact.cellPhone" value="${carlos:forHtmlAttribute(contact.cellPhone)}" size="30">
                </td>
            </tr>
            <tr>
                <td align="right"><b><label for="contact.workPhone"><fmt:message key="demographic.contactForm.workPhone"/></label></b></td>
                <td>
                    <input data-carlos-phone="phone" data-carlos-phone-ext="contact.workPhoneExtension" data-carlos-phone-notes="contactNotes" type="text" name="contact.workPhone" id="contact.workPhone" value="${carlos:forHtmlAttribute(contact.workPhone)}"
                           size="15"/>
                    <label for="contact.workPhoneExtension"><fmt:message key="demographic.contactForm.ext"/></label> <input data-carlos-phone="ext" data-carlos-phone-notes="contactNotes" type="text" name="contact.workPhoneExtension" id="contact.workPhoneExtension"
                                value="${carlos:forHtmlAttribute(contact.workPhoneExtension)}" size="10"/>
                </td>
            </tr>
            <tr>
                <td align="right"><b><label for="contact.fax"><fmt:message key="demographic.contactForm.fax"/></label></b></td>
                <td>
                    <input data-carlos-phone="fax" data-carlos-phone-notes="contactNotes" type="text" name="contact.fax" id="contact.fax" value="${carlos:forHtmlAttribute(contact.fax)}" size="30">
                </td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.email"/></b></td>
                <td>
                    <input type="text" name="contact.email" value="${carlos:forHtmlAttribute(contact.email)}" size="30">
                </td>
            </tr>
            <tr>
                <td align="right"><b><fmt:message key="demographic.contactForm.note"/></b></td>
                <td>
                    <input type="text" name="contact.note" value="${carlos:forHtmlAttribute(contact.note)}" size="30">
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

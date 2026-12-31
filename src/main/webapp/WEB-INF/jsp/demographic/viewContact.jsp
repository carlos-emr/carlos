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
    Purpose: Shows a person of the clinic's contact directory, with a link to the editor.
    Model: contact, the entry to show.
    @since 2026-12-29
--%>
<%@ include file="/taglibs.jsp" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<html>
    <head>
        <%@ include file="record-policy.jspf" %>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="demographic.contactForm.viewTitle"/></title>
    </head>
    <body bgcolor="ivory">
    <table border="1" cellpadding="0" cellspacing="0" width="80%" align="center">
        <tr bgcolor="#CCFFFF">
            <th><fmt:message key="demographic.contactForm.viewTitle"/></th>
        </tr>
    </table>
    <table width="100%" border="0" cellspacing="2" cellpadding="2">
        <tr>
            <td align="right" width="40%"><b><fmt:message key="demographic.contactForm.lastName"/></b></td>
            <td>${carlos:forHtmlContent(contact.lastName)}</td>
        </tr>
        <tr>
            <td align="right"><b><fmt:message key="demographic.contactForm.firstName"/></b></td>
            <td>${carlos:forHtmlContent(contact.firstName)}</td>
        </tr>
        <tr>
            <td align="right"><b><fmt:message key="demographic.contactForm.address"/></b></td>
            <td>${carlos:forHtmlContent(contact.address)}</td>
        </tr>
        <tr>
            <td align="right"><b><fmt:message key="demographic.contactForm.address2"/></b></td>
            <td>${carlos:forHtmlContent(contact.address2)}</td>
        </tr>
        <tr>
            <td align="right"><b><fmt:message key="demographic.contactForm.city"/></b></td>
            <td>${carlos:forHtmlContent(contact.city)}</td>
        </tr>
        <tr>
            <td align="right"><b><fmt:message key="demographic.contactForm.province"/></b></td>
            <td>${carlos:forHtmlContent(contact.province)}</td>
        </tr>
        <tr>
            <td align="right"><b><fmt:message key="demographic.contactForm.country"/></b></td>
            <td>${carlos:forHtmlContent(contact.country)}</td>
        </tr>
        <tr>
            <td align="right"><b><fmt:message key="demographic.contactForm.postal"/></b></td>
            <td>${carlos:forHtmlContent(contact.postal)}</td>
        </tr>
        <tr>
            <td align="right"><b><fmt:message key="demographic.contactForm.resPhone"/></b></td>
            <td>${carlos:forHtmlContent(contact.residencePhone)}</td>
        </tr>
        <tr>
            <td align="right"><b><fmt:message key="demographic.contactForm.cellPhone"/></b></td>
            <td>${carlos:forHtmlContent(contact.cellPhone)}</td>
        </tr>
        <tr>
            <td align="right"><b><fmt:message key="demographic.contactForm.workPhone"/></b></td>
            <td>${carlos:forHtmlContent(contact.workPhone)}
                <c:if test="${not empty contact.workPhoneExtension}">
                    <fmt:message key="demographic.contactForm.ext"/> ${carlos:forHtmlContent(contact.workPhoneExtension)}
                </c:if>
            </td>
        </tr>
        <tr>
            <td align="right"><b><fmt:message key="demographic.contactForm.fax"/></b></td>
            <td>${carlos:forHtmlContent(contact.fax)}</td>
        </tr>
        <tr>
            <td align="right"><b><fmt:message key="demographic.contactForm.email"/></b></td>
            <td>${carlos:forHtmlContent(contact.email)}</td>
        </tr>
        <tr>
            <td align="right"><b><fmt:message key="demographic.contactForm.note"/></b></td>
            <td>${carlos:forHtmlContent(contact.note)}</td>
        </tr>
        <tr>
            <td align="center" bgcolor="#CCCCFF" colspan="2">
                <a href="${pageContext.request.contextPath}/demographic/ContactEdit?id=${carlos:forUriComponent(contact.id)}"><fmt:message key="global.btnEdit"/></a>
                <input type="button" name="Cancel" value="<fmt:message key="admin.resourcebaseurl.btnExit"/>"
                       data-record-click="close">
            </td>
        </tr>
    </table>
    </body>
</html>

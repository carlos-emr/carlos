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
    Purpose:
        Result page of Add a Login Record (/admin/SecurityAddSecurity, POST only).

    Features:
        LoginRecordController#add delegates validation and transactional creation to
        LoginRecordAddService, then exposes the outcome message and assigned role (#2689).

    Model:
        page (SecurityAddResultViewModel), message, assignedRole

    @since 2001; assigned-role confirmation added 2026-10-15 (#2689)
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <meta charset="UTF-8"/>
        <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
        <title><fmt:message key="admin.securityaddsecurity.title"/></title>
        <carlos:stylesheet href="/web.css"/>
    </head>
    <body style="margin-top: 0; margin-left: 0; margin-right: 0;">
    <div style="text-align: center;">
        <table style="border: 0; border-spacing: 0; width: 100%;" role="presentation">
            <tr style="background-color: #486ebd;">
                <th style="text-align: center;"><span style="font-family: Helvetica, Arial, sans-serif; color: #FFFFFF;"><fmt:message key="admin.securityaddsecurity.description"/></span></th>
            </tr>
        </table>
        <h1><fmt:message key="${page.messageKey}"/></h1>
        <c:if test="${page.messageKey eq 'admin.securityaddsecurity.msgAdditionSuccess'}">
            <%-- The login was created with the role chosen on the form (issue #2689). --%>
            <p id="providerRoleAssigned">
                <fmt:message key="admin.securityaddsecurity.msgRoleAssigned"/>
                <strong><carlos:encode value="${page.assignedRole}"/></strong>
            </p>
            <p id="providerRoleGuidance" role="status">
                <fmt:message key="admin.securityaddsecurity.msgReviewRoles"/>
            </p>
            <p>
                <a id="assignProviderRole" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/admin/ProviderRole">
                    <fmt:message key="admin.admin.assignRole"/>
                </a>
            </p>
        </c:if>
    </div>
    </body>
</html>

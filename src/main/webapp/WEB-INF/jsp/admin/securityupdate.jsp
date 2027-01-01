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
    Result page of the Security Records edit form (/admin/SecurityUpdate, LoginRecordController).

    LoginRecordController validates the form and saves it through SecurityRecordUpdateService; this
    page only reports what happened. Access is enforced by LoginRecordController#update.

    Model:
        page (SecurityUpdateResultViewModel)

    @since 2026-04-05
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
        <title><fmt:message key="admin.securityupdate.title"/></title>
        <carlos:stylesheet href="/web.css"/>
    </head>
    <body style="margin-top: 0; margin-left: 0; margin-right: 0;">
    <div style="text-align: center;">
        <table style="border: 0; border-spacing: 0; width: 100%;" role="presentation">
            <tr style="background-color: #486ebd;">
                <th style="padding: 0; text-align: center;"><span style="font-family: Helvetica, Arial, sans-serif; color: #FFFFFF;"><fmt:message key="admin.securityupdate.description"/></span></th>
            </tr>
        </table>
        <c:choose>
            <c:when test="${page.outcome eq 'SAVED'}">
                <h2><fmt:message key="admin.securityupdate.msgUpdateSuccess"/> <carlos:encode value="${page.providerNo}" context="html"/></h2>
            </c:when>
            <c:when test="${page.outcome eq 'EDIT_CONFLICT'}">
                <div id="securityEditConflict" role="alert">
                    <h1><fmt:message key="admin.securityupdate.editConflict.title"/></h1>
                    <p><fmt:message key="admin.securityupdate.editConflict.message"/></p>
                    <p><fmt:message key="admin.securityupdate.editConflict.instructions"/></p>
                    <c:if test="${not empty page.conflictNo}">
                        <%-- The edit page opens a login by its security_no (keyword), as the search results link to it. --%>
                        <c:set var="reopenUrl" value="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/admin/ViewSecurityUpdateSecurity?keyword=${carlos:forUriComponent(page.conflictNo)}"/>
                        <p><a id="securityEditConflictReopen" href="${reopenUrl}"><fmt:message key="admin.securityupdate.editConflict.btnReopen"/></a></p>
                    </c:if>
                </div>
            </c:when>
            <c:when test="${page.outcome eq 'USER_NAME_INVALID'}">
                <h1><fmt:message key="admin.securityupdate.msgUserNameInvalid"/></h1>
            </c:when>
            <c:when test="${page.outcome eq 'PIN_INVALID'}">
                <h1><fmt:message key="admin.securityrecord.msgPinInvalid"/></h1>
            </c:when>
            <c:when test="${page.outcome eq 'PASSWORD_INVALID' and not empty page.passwordError}">
                <fmt:message key="${page.passwordError}" var="passwordErrorText">
                    <fmt:param value="${page.maxPasswordLength}"/>
                </fmt:message>
                <h1><carlos:encode value="${passwordErrorText}" context="html"/></h1>
            </c:when>
            <c:otherwise>
                <h1><fmt:message key="admin.securityupdate.msgUpdateFailure"/><carlos:encode value="${page.providerNo}" context="html"/>.</h1>
            </c:otherwise>
        </c:choose>
    </div>
    </body>
</html>

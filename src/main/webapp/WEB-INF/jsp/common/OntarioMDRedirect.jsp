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
    Posts authenticated OntarioMD session credentials to ontariomd.ca or displays an error status.
    Model attribute: page (OntarioMdRedirectViewModel).
    @since 2027-01-01
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8">
    <title>OntarioMD</title>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/common/ontarioMdRedirect.js" defer="defer"/>
</head>
<body>
<c:choose>
    <c:when test="${page.outcome eq 'UNAVAILABLE'}">
        OntarioMD sign-in is unavailable. Please check your settings or try again later.
    </c:when>
    <c:when test="${page.outcome eq 'INVALID_CREDENTIALS'}">
        Username or Password incorrect.
        <a href="${pageContext.request.contextPath}/viewOntarioMDId">Click here to enter you username and password</a>
    </c:when>
    <c:when test="${page.outcome eq 'INVALID_REQUESTOR'}">
        Invalid Requestor Value. - Please contact your support vendor for configuration
    </c:when>
    <c:otherwise>
        <form id="loginFormID" name="loginForm" action="https://www.ontariomd.ca/AutoAuthentication/redirect.jsp"
              method="post" data-start="common.ontario-md-redirect">
            <input type="hidden" id="jsessionID" name="jsessionID" value="${carlos:forHtmlAttribute(page.jsessionId)}"/>
            <input type="hidden" id="ptLoginToken" name="ptLoginToken" value="${carlos:forHtmlAttribute(page.ptLoginToken)}"/>
            <p>Keyword:</p>
            <input type="text" size="100" id="keyword" name="keyword" value="${carlos:forHtmlAttribute(page.keyword)}"/>
            <p>Params:</p>
            <input type="text" size="200" id="params" name="params" value="${carlos:forHtmlAttribute(page.params)}"/>
            <p>Requestor:</p>
            <input type="text" size="50" id="requestor" name="requestor" value="${carlos:forHtmlAttribute(page.requestor)}"/>
            <p>Username:</p>
            <input type="text" size="50" id="username" name="username" value="${carlos:forHtmlAttribute(page.username)}"/>
            <p></p>
            <input type="submit" value="Submit"/>
        </form>
    </c:otherwise>
</c:choose>
</body>
</html>

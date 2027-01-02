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
    Sign-in failure page for errors that are not a plain wrong username/password/PIN (those
    return to /index?login=failed): expired or locked accounts and in-action security failures.
    Uses the sign-in flow's shared frame (login-shell-head.jspf, login-brand-panel.jspf).
    session="false": this page is reachable before sign-in and must not create a session.
--%>
<%@ page session="false" contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" %>
<%@ page import="io.github.carlos_emr.carlos.login.LoginMessages" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LocaleUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<fmt:setBundle basename="oscarResources"/>
<%
    // In-action security failures pass a request attribute; redirects pass only an allowlisted
    // symbolic resource-bundle key via errorCode so arbitrary attacker prose is never rendered.
    Object errormsgAttr = request.getAttribute("errormsg");
    String errormsg = errormsgAttr instanceof String
            ? (String) errormsgAttr
            : LoginMessages.resolveLoginFailedErrorCode(request, request.getParameter("errorCode"));
    request.setAttribute("errormsg", errormsg);
%>
<carlos:scriptPolicy/>

<!DOCTYPE html>
<%-- lang: the language the page's text is shown in (LocaleUtils.resolveBundleLocale, the locale
     fmt:message resolves against), so screen readers pronounce it correctly. --%>
<html lang="<%= SafeEncode.forHtmlAttribute(LocaleUtils.resolveBundleLocale(request).toLanguageTag()) %>">
    <head>
        <meta charset="UTF-8">
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jspf/login-shell-head.jspf" %>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title><fmt:message key="loginApplication.failedTitle"/></title>
    </head>
    <body class="login-page">
    <div class="login-shell">

        <%@ include file="/WEB-INF/jspf/login-brand-panel.jspf" %>

        <main class="form-panel">
            <div class="login-content">
                <div class="login-card">
                    <h1 class="login-card-title"><fmt:message key="loginApplication.failedTitle"/></h1>
                    <%-- /loginfailed can be opened with no message at all; show the box only
                         when there is something to say, never as an empty red bar. --%>
                    <c:if test="${not empty fn:trim(errormsg)}">
                    <div class="login-error" role="alert"><carlos:encode value="${errormsg}" context="html"/></div>
                    </c:if>
                    <p class="login-card-text"><fmt:message key="loginApplication.failedHint"/></p>
                    <a class="login-button" href="${pageContext.request.contextPath}/index"><fmt:message key="loginApplication.returnToSignIn"/></a>
                </div>
            </div>
        </main>
    </div>
    </body>
</html>

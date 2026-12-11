<%--

   Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
   This software is published under the GPL GNU General Public License.
   This program is free software; you can redistribute it and/or
   modify it under the terms of the GNU General Public License
   as published by the Free Software Foundation; either version 2
   of the License, or (at your option) any later version.
   <p>
   This program is distributed in the hope that it will be useful,
   but WITHOUT ANY WARRANTY; without even the implied warranty of
   MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
   GNU General Public License for more details.
   <p>
   You should have received a copy of the GNU General Public License
   along with this program; if not, write to the Free Software
   Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
   <p>
   This software was written for
   Centre for Research on Inner City Health, St. Michael's Hospital,
   Toronto, Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>

<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" %>
<%
    // The MFA page is shown before a user is fully authenticated. Require the
    // pending-MFA marker instead of the normal "user" session attribute, which
    // LoginFilter treats as an authenticated session. Return immediately after
    // redirect so the MFA form is never written to a committed response.
    if (session.getAttribute("pendingMfaAuthentication") == null) {
        response.sendRedirect(request.getContextPath() + "/logoutPage");
        return;
    }
%>

<%@ page import="io.github.carlos_emr.carlos.utility.LocaleUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>


<!DOCTYPE html>
<%-- lang: the language the page's text is shown in (LocaleUtils.resolveBundleLocale, the locale
     fmt:message resolves against), so screen readers pronounce it correctly. --%>
<html lang="<%= SafeEncode.forHtmlAttribute(LocaleUtils.resolveBundleLocale(request).toLanguageTag()) %>">
<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title><fmt:message key="loginApplication.title"/></title>

    <c:set var="ctx" value="${ pageContext.request.contextPath }" scope="page"/>
    <link rel="stylesheet" href="${ctx}/library/bootstrap/5.3.8/css/bootstrap.min.css" type="text/css"/>
    <script type="text/javascript" src="${ctx}/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"></script>
    <%-- After Bootstrap, so the sign-in flow's shared frame wins over Bootstrap's reboot. --%>
    <%@ include file="/WEB-INF/jspf/login-shell-head.jspf" %>

</head>
<body class="login-page">

<div class="login-shell">

    <%@ include file="/WEB-INF/jspf/login-brand-panel.jspf" %>

    <main class="form-panel">
    <div class="login-content">

        <!-- Main Container: the Bootstrap card that the included MFA views render into -->
        <div class="login-card-frame">
            <div class="card shadow-sm">

                <!-- Card Header -->
                <div class="card-header bg-transparent border-0 pt-4 px-4">
                    <h1 class="login-card-title mb-0"><fmt:message key="mfa.handler.title"/></h1>
                </div>

                <!-- Card Body -->
                <div class="card-body px-4 pb-4">
                    <c:choose>
                        <c:when test="${not empty requestScope.errMsg}">
                            <div class="alert alert-danger" role="alert">
                                <strong><carlos:encode value="${requestScope.errMsg}" context="html"/></strong>
                            </div>
                        </c:when>
                        <c:when test="${requestScope.mfaRegistrationRequired eq true}">
                            <jsp:include page="/WEB-INF/jsp/mfa/mfa_registration.jsp"/>
                        </c:when>
                        <c:otherwise>
                            <jsp:include page="/WEB-INF/jsp/mfa/mfa_otp_handler.jsp"/>
                        </c:otherwise>
                    </c:choose>
                </div>

            </div>
        </div>

    </div>
    </main>
</div>
</body>
</html>

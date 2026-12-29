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

    Logout Broadcast Page
    =====================
    Broadcasts a logout signal to all open browser windows/tabs via
    BroadcastChannel and localStorage, then submits a POST to /logout
    to invalidate the server-side session and clear cookies.

    POST (not GET) is used because /logout is a mutating action:
    session.invalidate() and cookie deletion are side effects that must
    not fire on a plain link click or browser pre-fetch (GET). A form
    POST keeps the HTTP method semantics correct and matches the
    POST-only guard in LogoutController.execute().

    There is no fallback for no-JS environments: without JavaScript neither
    the BroadcastChannel broadcast nor the form POST occurs. The session
    will expire naturally rather than being explicitly invalidated. This is
    an acceptable trade-off given that non-JS browsers are effectively
    unsupported in CARLOS EMR.

    session="false" prevents creating a new session when accessed
    without an active session (e.g., after timeout).

    The "Logged out" message sits in the sign-in flow's shared frame (login-shell-head.jspf,
    login-brand-panel.jspf) so the brief interstitial matches the login page it leads to.

    @since 2026-02-24

--%>
<%@ page session="false" contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LocaleUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<%-- lang: the language the page's text is shown in (LocaleUtils.resolveBundleLocale, the locale
     fmt:message resolves against), so screen readers pronounce it correctly. It reads only the
     request's Accept-Language, so session="false" still holds. --%>
<html lang="<%= SafeEncode.forHtmlAttribute(LocaleUtils.resolveBundleLocale(request).toLanguageTag()) %>"><head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title><fmt:message key="logoutBroadcast.loggedOut"/></title>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <%@ include file="/WEB-INF/jspf/login-shell-head.jspf" %>
    <style>.logout-note{font-size:0.9rem;color:#555;margin-top:0.75rem;}</style>
</head><body class="login-page">
<div class="login-shell">
    <%@ include file="/WEB-INF/jspf/login-brand-panel.jspf" %>
    <main class="form-panel">
        <div class="login-content">
            <div class="login-card">
                <c:choose>
                    <c:when test="${logoutCompleted eq true}">
                        <h1 class="login-card-title" role="status"><fmt:message key="logoutBroadcast.loggedOut"/></h1>
                        <c:if test="${oneIdBrokerLogoutDeferred eq true}">
                            <p class="logout-note"><fmt:message key="oneid.logout.deferredBrokerNotice"/></p>
                        </c:if>
                        <p class="logout-note"><a href="${pageContext.request.contextPath}/index"><fmt:message key="oneid.logout.returnToLogin"/></a></p>
                    </c:when>
                    <c:otherwise>
                        <h1 class="login-card-title" role="status"><fmt:message key="oneid.logout.signingOut"/></h1>
                        <%-- POST to /logout rather than a GET redirect (window.location.href or meta
                             refresh): LogoutController is a mutating action (session invalidation, cookie
                             deletion) and rejects non-POST requests with 405. --%>
                        <form id="logoutForm" action="${pageContext.request.contextPath}/logout" method="post">
                            <noscript>
                                <button type="submit"><fmt:message key="oneid.logout.completeButton"/></button>
                            </noscript>
                        </form>
                    </c:otherwise>
                </c:choose>
            </div>
        </div>
    </main>
</div>
<c:if test="${logoutCompleted ne true}">
<script>
(function(){
    try { var bc = new BroadcastChannel('carlos_logout'); bc.postMessage('logout'); bc.close(); } catch(e) {}
    try { localStorage.setItem('carlos_logout_signal', '' + Date.now()); } catch(e) {}
    try { localStorage.removeItem('carlos_logout_signal'); } catch(e) {}
    setTimeout(function(){ document.getElementById('logoutForm').submit(); }, 500);
})();
</script>
</c:if>
</body></html>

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


<%@ page import="io.github.carlos_emr.carlos.login.UAgentInfo" %>
<%@ page import="io.github.carlos_emr.carlos.managers.MfaManager" %>
<%@ page import="io.github.carlos_emr.carlos.integration.oneid.session.OneIdLoginPageBootstrap" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LocaleUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<% pageContext.setAttribute("pageLocale", LocaleUtils.resolveBundleLocale(request)); %>
<fmt:setLocale value="${pageLocale}"/>
<fmt:setBundle basename="oscarResources"/>
<%@ taglib uri='jakarta.tags.core' prefix="c" %>


<%@ taglib uri="carlos" prefix="carlos" %>
<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" session="false" %>

<%
    // Pre-flush Direct ONE ID Login bootstrap: creates zero HttpSession and runs zero SQL
    // when Direct ONE ID Login is disabled, outside Ontario, before startup readiness, or
    // during an active CDS maintenance/chart hold.
    OneIdLoginPageBootstrap.State oneIdBootstrap = OneIdLoginPageBootstrap.prepare(request);
    pageContext.setAttribute("oneIdDirectLoginEnabled", oneIdBootstrap.directLoginEnabled());
    pageContext.setAttribute("oneIdCsrfTokenName", oneIdBootstrap.csrfTokenName());
    pageContext.setAttribute("oneIdCsrfTokenValue", oneIdBootstrap.csrfTokenValue());

    // detect if mobile device.
    String userAgent = request.getHeader("User-Agent");
    String accept = request.getHeader("Accept");
    UAgentInfo userAgentInfo = new UAgentInfo(userAgent, accept);
    boolean isMobileDevice = userAgentInfo.detectMobileQuick();
    pageContext.setAttribute("isMobileDevice", isMobileDevice);
%>

<jsp:useBean id="LoginResourceBean" beanName="io.github.carlos_emr.carlos.login.LoginResourceBean" type="io.github.carlos_emr.carlos.login.LoginResourceBean"/>
<c:set var="login_error" value="" scope="page"/>
<!DOCTYPE html>
<%-- lang: the language the page's text is shown in (LocaleUtils.resolveBundleLocale, the locale
     fmt:message resolves against), so screen readers pronounce it correctly. --%>
<html lang="<%= SafeEncode.forHtmlAttribute(LocaleUtils.resolveBundleLocale(request).toLanguageTag()) %>">

    <head>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <title>
            <fmt:message key="loginApplication.title"/>
        </title>

        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jspf/login-shell-head.jspf" %>
        <script type="text/javascript">

            function showHideItem(id) {
                if (document.getElementById(id).style.display === 'none') {
                    document.getElementById(id).style.display = 'block';
                } else {
                    document.getElementById(id).style.display = 'none';
                }
            }

            function togglepwd(){
                const passwordInput = document.getElementById('password');
                const toggleBtn = document.getElementById('toggleBtn');
                // Flip the input type first, then read the post-toggle state for ARIA
                passwordInput.type = passwordInput.type === 'password' ? 'text' : 'password';
                const isNowVisible = passwordInput.type === 'text';
                toggleBtn.setAttribute('aria-pressed', isNowVisible ? 'true' : 'false');
                toggleBtn.setAttribute('aria-label', isNowVisible ? 'Hide password' : 'Show password');
            }

            function togglepin(){
                const pinInput = document.getElementById('pin');
                // Toggle the custom security class
                pinInput.classList.toggle('secure-text');
                const toggleBtn = document.getElementById('togglePin');
                const isNowVisible = !(pinInput.classList.contains("secure-text"));
                toggleBtn.setAttribute('aria-pressed', isNowVisible ? 'true' : 'false');
                toggleBtn.setAttribute('aria-label', isNowVisible ? 'Hide PIN' : 'Show PIN');
            }

            function setfocus() {
                // Do not steal focus from a user (or password manager) that
                // began entering credentials before every page asset finished.
                // On a slow load, moving focus back to username can put the
                // PIN or password into the wrong field.
                const activeElement = document.activeElement;
                if (activeElement && activeElement !== document.body && activeElement !== document.documentElement) {
                    return;
                }
                document.loginForm.username.focus();
                document.loginForm.username.select();
            }

            // Clear any stale logout signals from a previous session so they do not
            // cause an immediate logout loop if the user logs in again in this tab.
            try { localStorage.removeItem('carlos_logout_signal'); } catch(e) {}
            // Drain and close any pending BroadcastChannel logout messages, then
            // re-open a channel that ignores messages until the page navigates away.
            try {
                var bc = new BroadcastChannel('carlos_logout');
                bc.onmessage = function() {}; // consume and ignore stale broadcasts
                // Close on form submit so the authenticated page gets a clean channel. The form
                // is looked up once the page has parsed: this script runs in <head>, before the
                // form exists, so an immediate lookup would find nothing and never attach.
                document.addEventListener('DOMContentLoaded', function () {
                    var loginForm = document.querySelector('form[name="loginForm"]');
                    if (loginForm) {
                        loginForm.addEventListener('submit', function() { try { bc.close(); } catch(e) {} });
                    }
                });
            } catch(e) {}

            function popupPage(vheight, vwidth, varpage) {
                var page = "" + varpage;
                windowprops = "height=" + vheight + ",width=" + vwidth + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes";
                window.open(page, "gpl", windowprops);
            }

            function enhancedOrClassic(choice) {
                document.getElementById("loginType").value = choice;
            }

            // Warn while Caps Lock is on in the password field, a common cause of failed
            // sign-ins. Browsers without getModifierState simply never show the warning.
            function updateCapsLockWarning(event) {
                const warning = document.getElementById('capsLockWarning');
                const template = document.getElementById('capsLockText');
                if (!warning || !template || !event.getModifierState) {
                    return;
                }
                const text = event.getModifierState('CapsLock') ? template.content.textContent.trim() : '';
                if (warning.textContent !== text) {
                    warning.textContent = text;
                }
            }

            document.addEventListener('DOMContentLoaded', function () {
                const passwordInput = document.getElementById('password');
                if (!passwordInput) {
                    return;
                }
                passwordInput.addEventListener('keydown', updateCapsLockWarning);
                passwordInput.addEventListener('keyup', updateCapsLockWarning);
                passwordInput.addEventListener('blur', function () {
                    const warning = document.getElementById('capsLockWarning');
                    if (warning) {
                        warning.textContent = '';
                    }
                });
            });
        </script>

        <style media="all">
            /* The split frame, brand panel, colours and phone layout come from
               share/css/login-shell.css (login-shell-head.jspf). The rules below style this
               page's own sign-in card. */
            body, html {
                height: 100%;
            }

            * {
                -webkit-box-sizing: border-box;
                -moz-box-sizing: border-box;
                box-sizing: border-box;
            }

            .extrasmall a {
                color: blue;
            }

            a {
                text-decoration: none;
                border: none;
                padding: 0;
                margin: 0;
                color: black;
            }

            img {
                max-width: 100%;
                height: auto;
                width: auto;
            }

            #clinic_logo {
                max-width: 400px;
                margin: 0 auto;
            }

            .loginContainer .card-header #oscar_logo {
                max-width: 300px;
                margin: 0 auto;
            }

            .loginContainer .card-header {
                margin: 0;
                padding: 32px 40px 8px;
                background: none;
                border: none;
                text-align: left;
            }

            .signin-title {
                margin: 0;
            }

            h1 {
                font-size: 38px;
                font-weight: 300;
            }

            button, input, optgroup, select, textarea {
                margin: 0;
                font: inherit;
                color: inherit;
            }

            input {
                line-height: normal;
            }

            button, input, select, textarea {
                font-family: inherit;
                font-size: inherit;
                line-height: inherit;
            }

            .heading, .loginContainer {
                text-align: center;
            }

            .powered {
                margin-right: auto;
                margin-left: auto;
            }

            .powered .details {
                text-align: right;
                margin: 10px 20px 0 0;
                display: inline-table;
                width: 35%;
            }

            .loginContainer {
                padding: 30px 15px;
                margin-right: auto;
                margin-left: auto;
            }

            .auaContainer {
                margin: 0 auto;
			text-align: left;
                z-index: 3;
                margin-bottom: 30px;
                padding: 15px;
            }

            .auaContainer .card {
                padding: 10px;
            }

            .auaContainer .card-header {
                font-size: small;
			text-align: center;
            }

            /* 13px rather than the browser's x-small (about 10px), which is too small to read
               comfortably. */
            .auaContainer .card-body {
                font-size: 13px;
            }

            .card {
                background-color: #fff;
                border: 1px solid transparent;
                border-radius: 8px;
                -webkit-box-shadow: 0 4px 16px rgba(17, 24, 39, .08);
                box-shadow: 0 4px 16px rgba(17, 24, 39, .08);
            }

            .card-body {
                padding: 16px 40px 36px;
            }

            /* Failed sign-in box (colours from .login-error in login-shell.css), lined up
               with the fields below it. */
            .loginContainer .alert {
                margin: 8px 40px 0;
                text-align: left;
            }

            .caps-lock-warning {
                display: block; /* <output> is inline by default */
                font-size: 13px;
                text-align: left;
                color: var(--carlos-login-warning-text);
            }

            /* The box is drawn only while the warning has text. The element stays rendered when
               empty, with no height: a live region hidden with display: none leaves the
               accessibility tree, and some screen readers then miss the text that appears in it. */
            .caps-lock-warning:not(:empty) {
                margin: -4px 0 15px;
                padding: 6px 10px;
                background-color: var(--carlos-login-warning-bg);
                border: 1px solid var(--carlos-login-warning-border);
                border-radius: 4px;
            }

            .card.border-danger > .card-header {
                color: #a94442;
                background-color: #f2dede;
                border-color: #ebccd1;
            }

            .card.border-danger > .card-header + .collapse > .card-body {
                border-top-color: #ebccd1;
            }

            .card.border-danger > .card-header .badge {
                color: #f2dede;
                background-color: #a94442;
            }

            .card.border-danger > .card-footer + .collapse > .card-body {
                border-bottom-color: #ebccd1;
            }

            .card {
                border-color: #e3e7ee;
            }

            /* Bootstrap 5 migration: .form-group replaced by .mb-3 utility class.
               Custom margin-bottom kept here for login page styling. */
            .mb-3 {
                margin-bottom: 15px;
            }

            .form-control {
                display: block;
                width: 100%;
                height: 40px;
                padding: 8px 12px;
                font-size: 14px;
                line-height: 1.42857143;
                color: #555;
                background-color: #fff;
                background-image: none;
                border: 1px solid #ccc;
                border-radius: 4px;
                -webkit-box-shadow: inset 0 1px 1px rgba(0, 0, 0, .075);
                box-shadow: inset 0 1px 1px rgba(0, 0, 0, .075);
                -webkit-transition: border-color ease-in-out .15s, -webkit-box-shadow ease-in-out .15s;
                -o-transition: border-color ease-in-out .15s, box-shadow ease-in-out .15s;
                transition: border-color ease-in-out .15s, box-shadow ease-in-out .15s;
            }

            .is-invalid .form-control {
                border-color: #a94442;
                -webkit-box-shadow: inset 0 1px 1px rgba(0, 0, 0, .075);
                box-shadow: inset 0 1px 1px rgba(0, 0, 0, .075);
            }

            .alert {
                color: #a94442;
            }

            .btn {
                display: inline-block;
                padding: 6px 12px;
                margin-bottom: 0;
                font-size: 14px;
                font-weight: 400;
                line-height: 1.42857143;
                text-align: center;
                white-space: nowrap;
                vertical-align: middle;
                -ms-touch-action: manipulation;
                touch-action: manipulation;
                cursor: pointer;
                -webkit-user-select: none;
                -moz-user-select: none;
                -ms-user-select: none;
                user-select: none;
                background-image: none;
                border: 1px solid transparent;
                border-radius: 4px;
            }

            .btn-primary {
                color: #fff;
                background-color: var(--carlos-login-navy);
                border-color: var(--carlos-login-navy-dark);
            }

            button, html input[type=button], input[type=reset], input[type=submit] {
                -webkit-appearance: button;
                cursor: pointer;
            }

            .btn.active.focus, .btn.active:focus, .btn.focus, .btn:active.focus,
            .btn:active:focus, .btn:focus {
                outline: 5px auto -webkit-focus-ring-color;
                outline-offset: -2px;
            }

            .btn.focus, .btn:focus, .btn:hover {
                color: #333;
                text-decoration: none;
            }

            .btn.active, .btn:active {
                background-image: none;
                outline: 0;
                -webkit-box-shadow: inset 0 3px 5px rgba(0, 0, 0, .125);
                box-shadow: inset 0 3px 5px rgba(0, 0, 0, .125);
            }

            .btn[disabled="disabled"]:hover {
                cursor: not-allowed;
            }

            .btn-primary.focus, .btn-primary:focus {
                color: #fff;
                background-color: var(--carlos-login-navy-dark);
                border-color: var(--carlos-login-navy-dark);
            }

            .btn-primary:hover {
                color: #fff;
                background-color: var(--carlos-login-navy-dark);
                border-color: var(--carlos-login-navy-dark);
            }

            .btn-primary.active, .btn-primary:active {
                color: #fff;
                background-color: var(--carlos-login-navy-dark);
                border-color: var(--carlos-login-navy-dark);
            }

            .btn-primary.active, .btn-primary:active {
                background-image: none;
            }


            .btn.active.focus, .btn.active:focus, .btn.focus, .btn:active.focus,
            .btn:active:focus, .btn:focus {
                outline: 5px auto -webkit-focus-ring-color;
                outline-offset: -2px;
            }

            .btn-primary.active.focus, .btn-primary.active:focus, .btn-primary.active:hover,
            .btn-primary:active.focus, .btn-primary:active:focus, .btn-primary:active:hover {
                color: #fff;
                background-color: var(--carlos-login-navy-dark);
                border-color: var(--carlos-login-navy-dark);
            }

            span#buildInfo {
                float: right;
                color: grey;
                font-size: x-small;
                text-align: right;
                position: absolute;
                right: 0;
                padding-top: 5px;
                padding-right: 10px;
            }

            /* Small print (the acceptable use agreement link): 12px rather than the browser's
               x-small (about 10px), which is too small to read comfortably. */
            span.extrasmall {
                font-size: 12px;
            }

            .clinic-text {
                display: inline;
                font-weight: 400;
            }

            .loginContainer, .powered, .auaContainer {
                width: 100%;
                max-width: 440px;
            }

            #clinic_logo {
                max-width: min(400px, 100%);
            }

            /* This page's sign-in column: the card is centred vertically beside the brand
               panel, and placed near the top on phones (see the media query below). */
            .content {
                flex: 1 0 auto;
                display: flex;
                flex-direction: column;
                justify-content: center;
                padding-bottom: 24px;
            }

            /* Phone and narrow-tablet widths. The brand panel's banner form comes from
               login-shell.css; these rules tighten the sign-in card to match. */
            @media ( max-width: 767.98px) {
                .content {
                    justify-content: flex-start;
                }

                .loginContainer {
                    padding: 20px 16px;
                }

                .loginContainer .card-header {
                    padding: 24px 24px 4px;
                }

                .card-body {
                    padding: 12px 24px 28px;
                }

                .loginContainer .alert {
                    margin: 8px 24px 0;
                }
            }

            .topbar {
                height: 25px;
            }

            #clinic_name {
                margin-bottom: 0;
            }

            #clinic_text, #support_text, .topbar #buildInfo {
                color: grey;
            }

            .support_details {
                text-align: left;
                width: 35%;
                display: inline-table;
            }

            .support_details div {
                font-size: smaller;
                text-align: center;
            }

            #supportImageLink img {
                max-width: 150px;
                height: auto;
            }

            /* Hide the default browser eye in Edge */
            #password::-ms-reveal,
            #password::-ms-clear {
              display: none;
            }
            .secure-text { -webkit-text-security: disc; }

            .input-wrapper { position: relative; display: inline-block; margin-bottom: 15px; width: 100%; }
            .toggle-input { width: 100%; padding-right: 35px; box-sizing: border-box; }

            /* The show/hide buttons stay out of the Tab order (tabindex="-1"): many users type
               username, Tab, password, Tab, PIN, Enter without looking, and a tabbable eye button
               would swallow the PIN and, on Enter, show the password on a shared workstation. The
               eye icon is drawn on ::before rather than as a mask on the button, so a focus ring
               (e.g. after a click) is not clipped away by the mask. */
            .toggle-btn {
              position: absolute; right: 8px; top: 20px; transform: translateY(-50%);
              display: inline-block;
              width: 28px; height: 28px; /* 24px+ for click area WCAG SC 2.5.8 AA */
              padding: 2px;
              border: none;
              border-radius: 4px;
              background: transparent;
              cursor: pointer;
            }

            .toggle-btn:focus-visible {
              outline: 2px solid var(--carlos-login-navy);
              outline-offset: 1px;
            }

            .toggle-btn::before {
              content: "";
              display: block;
              width: 24px;
              height: 24px;
            }

            /* Svg for "Hidden" state (Class-based OR Type-based) */
            .toggle-input.secure-text + .toggle-btn::before,
            .toggle-input[type="password"] + .toggle-btn::before {
              background-color: #959595; /* 3:1 contrast ratio as per WCAG, alternately use currentColor; to match text color */
              -webkit-mask-image: url('data:image/svg+xml;utf8,<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="black" stroke-width="2"><path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z"/><circle cx="12" cy="12" r="3"/></svg>');
              mask-image: url('data:image/svg+xml;utf8,<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="black" stroke-width="2"><path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z"/><circle cx="12" cy="12" r="3"/></svg>');
              mask-size: contain;
              -webkit-mask-repeat: no-repeat;
              mask-repeat: no-repeat;
              mask-position: center;
            }

            /* Svg for "Visible" state */
            .toggle-input:not(.secure-text):not([type="password"]) + .toggle-btn::before {
              background-color: #959595; /* lightest grey that gives 3:1 contrast ratio */
              -webkit-mask-image: url('data:image/svg+xml;utf8,<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="black" stroke-width="2"><path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z"/><circle cx="12" cy="12" r="3"/><line x1="0" y1="24" x2="24" y2="0" /></svg>');
              mask-image: url('data:image/svg+xml;utf8,<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="black" stroke-width="2"><path d="M1 12s4-8 11-8 11 8 11 8-4 8-11 8-11-8-11-8z"/><circle cx="12" cy="12" r="3"/><line x1="0" y1="24" x2="24" y2="0" /></svg>');
              mask-size: contain;
              -webkit-mask-repeat: no-repeat;
              mask-repeat: no-repeat;
              mask-position: center;
            }
        </style>
    </head>

    <body class="login-page" onLoad="setfocus()">

    <div class="login-shell">

    <%-- Left: CARLOS brand panel, shared with the rest of the sign-in flow. --%>
    <%@ include file="/WEB-INF/jspf/login-brand-panel.jspf" %>

    <%-- Right: clinic identity, sign-in form, acceptable use agreement and support details. --%>
    <main class="form-panel">

    <div class="content">
        <div class="topbar">
            <%-- Build identity is deliberately NOT shown on the login page: it is disclosed to
                 unauthenticated visitors and lets an attacker fingerprint the exact build to match
                 against known CVEs before authenticating (CWE-200). It remains available to
                 authenticated users on the About page (encounter/ViewAbout). The span is kept
                 (empty) so the topbar layout is unchanged. --%>
            <span id="buildInfo" style="color:black;"></span>
        </div>

        <div class="heading">

            <!-- Clinic logo  -->
            <div id="clinic_logo">
                <a target="_blank" rel="noopener noreferrer" href="${carlos:forHtmlAttribute(LoginResourceBean.clinicLink)}">
                    <img src="${ pageContext.request.contextPath }/loginResource/clinicLogo.png"
                         alt="${carlos:forHtmlAttribute(LoginResourceBean.clinicLink)}"
                         onerror="this.style.display='none'"/>
                </a>
            </div>

            <!-- Clinic info -->
            <div id="clinic_text">
                <h2 id="clinic_name">
                    <a target="_blank" rel="noopener noreferrer" href="${carlos:forHtmlAttribute(LoginResourceBean.clinicLink)}">
                        ${carlos:forHtml(LoginResourceBean.clinicName)}
                    </a>
                </h2>
                <div id="clinic_address">
                    ${carlos:forHtml(LoginResourceBean.clinicText)}
                </div>
            </div>

        </div>

        <div class="loginContainer">
            <div class="card">

                <div class="card-header">
                    <h1 class="signin-title"><fmt:message key="index.btnSignIn"/></h1>
                </div>

                <c:if test='${ param.login eq "failed" }'>
                    <c:set var="login_error" value="is-invalid" scope="page"/>
                    <%-- Deliberately generic: naming which credential was wrong would tell an
                         attacker that the others were right. When the PIN is in use it is named
                         too, because a wrong PIN fails the sign-in exactly like a wrong password. --%>
                    <div class="alert login-error" role="alert">
                        <% if (MfaManager.isOscarLegacyPinEnabled()) { %>
                        <fmt:message key="loginApplication.formFailedLabelWithPin"/>
                        <% } else { %>
                        <fmt:message key="loginApplication.formFailedLabel"/>
                        <% } %>
                    </div>
                </c:if>
                <%-- CarlosCsrfGuardFilter sends the ONE ID button of a page that was open too long here. --%>
                <c:if test='${ oneIdDirectLoginEnabled and param.login eq "oneIdExpired" }'>
                    <div class="alert login-error" role="alert"><fmt:message key="oneid.login.pageExpired"/></div>
                </c:if>

                <div class="card-body">
                    <div class="leftinput">
                        <%--
                            Autocomplete attribute strategy (WHATWG HTML spec):
                            - username: "off" \u2014 shared clinical workstations; prevent autofill of another provider's identity
                            - password: "current-password" \u2014 enable browser password manager save/fill per
                              NIST SP 800-63B (https://pages.nist.gov/800-63-3/sp800-63b.html) and
                              OWASP Authentication Cheat Sheet (https://cheatsheetseries.owasp.org/cheatsheets/Authentication_Cheat_Sheet.html)
                              which recommend allowing password managers for stronger credential hygiene
                            - pin: "off" \u2014 shared clinical workstations; prevent autofill of another provider's identity
                        --%>
                        <form action="login" method="POST" name="loginForm">
                            <input type="hidden" name="mobileRequest" value="${carlos:forHtmlAttribute(param.mobileRequest)}">

                            <div class="mb-3 ${ login_error }">
                                <input type="text" name="username" id="username" placeholder="<fmt:message key="Logon.userName"/>"
                                       value="" size="15" maxlength="30" autocomplete="off"
                                       class="form-control" required>
                            </div>

                            <div class="input-wrapper mb-3 ${ login_error }">
                              <input type="password" name="password" id="password" placeholder="<fmt:message key="Logon.passWord"/>" autocomplete="current-password" class="form-control toggle-input" required>
                              <button type="button" tabindex="-1"
                                      id="toggleBtn"
                                      class="toggle-btn"
                                      aria-label="Show password"
                                      aria-pressed="false"
                                      onclick="togglepwd();">
                              </button>
                            </div>

                            <%-- Filled in by updateCapsLockWarning() while Caps Lock is on in the
                                 password field; empty, and taking no space, otherwise. The text is
                                 copied in rather than shown/hidden so screen readers announce it:
                                 <output> is a polite live region (implicit role "status"). It has
                                 no name, so it is never submitted with the form. --%>
                            <output id="capsLockWarning" class="caps-lock-warning" aria-live="polite"></output>
                            <template id="capsLockText"><fmt:message key="loginApplication.capsLockOn"/></template>

							<% if (MfaManager.isOscarLegacyPinEnabled()) { %>
                            <div class="pin-wrapper">
                                <div class="input-wrapper mb-3 ${ login_error }">
                                  <!-- The input starts with the secure-text class -->
                                  <input type="text" id="pin" class="form-control secure-text toggle-input" name="pin" autocomplete="off"
                                               inputmode="numeric"  placeholder="<fmt:message key="admin.securityrecord.formPIN"/>">
                                    <button type="button" tabindex="-1"
                                      id="togglePin"
                                      class="toggle-btn"
                                      aria-label="Show PIN"
                                      aria-pressed="false"
                                      onclick="togglepin();">
                                    </button>
                                </div>
                            </div>
							<% } %>
                            <input type="hidden" id="loginType" name="loginType" value="">
                            <input type=hidden name='propname'
                                   value='<fmt:message key="loginApplication.propertyFile"/>'>

                            <div id="buttonContainer">
                                <c:choose>
                                    <c:when test="${ isMobileDevice }">
                                        <input class="btn btn-oscar btn-primary w-100 mb-2" name="submit" id="fullSubmit"
                                               type="submit" onclick="enhancedOrClassic('C');" value="Full">
                                        <input class="btn btn-oscar btn-primary w-100 mb-2" name="submit"
                                               id="mobileSubmit" type="submit" onclick="enhancedOrClassic('C');"
                                               value="Mobile">
                                    </c:when>
                                    <c:otherwise>
                                        <input class="btn btn-oscar btn-primary w-100 mb-2" name="submit" type="submit"
                                               onclick="enhancedOrClassic('C');" value="<fmt:message key="index.btnSignIn"/>">
                                    </c:otherwise>
                                </c:choose>
                            </div>

                        </form>

                        <c:if test="${ oneIdDirectLoginEnabled }">
                            <form action="${pageContext.request.contextPath}/oneId/login" method="POST" name="oneIdLoginForm" class="mt-2">
                                <c:if test="${ not empty oneIdCsrfTokenValue }">
                                    <input type="hidden" name="${carlos:forHtmlAttribute(oneIdCsrfTokenName)}" value="${carlos:forHtmlAttribute(oneIdCsrfTokenValue)}"/>
                                </c:if>
                                <button type="submit" id="oneIdSignInBtn" class="btn btn-outline-primary w-100 mb-2">
                                    <fmt:message key="oneid.login.signInButton"/>
                                </button>
                            </form>
                        </c:if>

                        <c:if test="${ LoginResourceBean.acceptableUseAgreementManager.auaAvailable }">
    			            <span class="extrasmall">
	                        	<fmt:message key="global.aua"/> &nbsp;
	                        	<a href="javascript:void(0);" onclick="showHideItem('auaText');">
	                        		<fmt:message key="global.showhide"/>
	                        	</a>
	                        </span>
                        </c:if>
                    </div>
                </div>
            </div>
        </div>

        <%-- The agreement is written unencoded because it is markup, so it must be the
             sanitized form (.html, never .text): Administration can publish this file, and
             this page is shown before sign-in. It is rendered only while show_aua enables
             it; uploading text alone does not publish it here. --%>
        <c:if test="${ LoginResourceBean.acceptableUseAgreementManager.auaAvailable }">
        <div id="auaText" class="auaContainer" style="display:none;">
            <div class="card">
                <div class="card-header">
                    Acceptable Use Agreement
                </div>
                <div class="card-body">
                    ${ LoginResourceBean.acceptableUseAgreementManager.html }
                </div>
                <div class="card-footer"></div>
            </div>
        </div>
        </c:if>


        <c:if test="${ LoginResourceBean.acceptableUseAgreementManager.auaAvailable and LoginResourceBean.acceptableUseAgreementManager.alwaysShow }">
            <script type="text/javascript">document.getElementById('auaText').style.display = 'block';</script>
        </c:if>

        <div class="powered">
            <c:if test="${ not empty LoginResourceBean.supportLink
								or not empty LoginResourceBean.supportName
								or not empty LoginResourceBean.supportText }">
                <div class="details">
                    <div>Powered</div>
                    <div>by</div>
                </div>
            </c:if>
            <div class="support_details">
                <a target="_blank" rel="noopener noreferrer" href="${carlos:forHtmlAttribute(LoginResourceBean.supportLink)}" id="supportImageLink">
                    <img src="${ pageContext.request.contextPath }/loginResource/supportLogo.png"
                         alt="Support Image"
                         onerror="this.style.display='none'; document.getElementById('supportImageLink').style.display='none';">
                </a>
                <c:if test="${ not empty LoginResourceBean.supportName }">
                    <div id="support_name">
                        <a target="_blank" rel="noopener noreferrer" href="${carlos:forHtmlAttribute(LoginResourceBean.supportLink)}">
                            ${carlos:forHtml(LoginResourceBean.supportName)}
                        </a>
                    </div>
                </c:if>
                <div id="support_text">
                    ${carlos:forHtml(LoginResourceBean.supportText)}
                </div>
            </div>
        </div>

    </div>

    </main>
    </div>

    </body>
</html>

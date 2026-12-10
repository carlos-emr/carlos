<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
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

    Migrated from Apache CXF to ScribeJava OAuth1 implementation.

    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>


<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib prefix="fn" uri="jakarta.tags.functions" %>
<%@ taglib prefix="fmt" uri="jakarta.tags.fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>



<%@ page import="io.github.carlos_emr.carlos.login.OAuthData" %>
<%@ page import="io.github.carlos_emr.carlos.login.OOBAuthorizationResponse" %>

<%
    // --- Make variables visible to the whole JSP ---
    OAuthData oauthData = (OAuthData) request.getAttribute("oauthData");
    if (oauthData == null) {
        // also check alternate key used elsewhere during the migration
        oauthData = (OAuthData) request.getAttribute("oauthauthorizationdata");
    }
    if (oauthData == null) {
        oauthData = (OAuthData) session.getAttribute("oauthData");
        if (oauthData == null) {
            oauthData = (OAuthData) session.getAttribute("oauthauthorizationdata");
        }
    }

    OOBAuthorizationResponse oauthOobResponse =
        (OOBAuthorizationResponse) request.getAttribute("oobauthorizationresponse");
    if (oauthOobResponse == null) {
        oauthOobResponse = (OOBAuthorizationResponse) session.getAttribute("oobauthorizationresponse");
    }

    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

    boolean loggedIn = (session.getAttribute("user") != null) && (loggedInInfo != null);

    request.setAttribute("loggedIn", loggedIn);

    String providerName = "";
    if (loggedInInfo != null && loggedInInfo.getLoggedInProvider() != null) {
        providerName = loggedInInfo.getLoggedInProvider().getFormattedName();
    }
    request.setAttribute("providerName", providerName);

    if (oauthData != null) {
        request.setAttribute("oauthData", oauthData);
    }
    if (oauthOobResponse != null) {
        request.setAttribute("oauthOobResponse", oauthOobResponse);
    }
%>


<!DOCTYPE html>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta charset="UTF-8">
    <title>Login and Authorize 3rd Party Application</title>
    <link href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">
    <style type="text/css">
        body {
            padding-top: 40px;
            padding-bottom: 40px;
            background-color: #f5f5f5;
        }
        .form-signin {
            max-width: 300px;
            padding: 19px 29px 29px;
            margin: 0 auto 20px;
            background-color: #fff;
            border: 1px solid #e5e5e5;
            border-radius: 5px;
            box-shadow: 0 1px 2px rgba(0, 0, 0, .05);
        }
        .form-signin .form-signin-heading,
        .form-signin .form-check {
            margin-bottom: 10px;
        }
        .form-signin input[type="text"],
        .form-signin input[type="password"] {
            font-size: 16px;
            height: auto;
            margin-bottom: 15px;
            padding: 7px 9px;
        }
    </style>
    <script>
        // tiny DOM helpers
        const el = (id) => document.getElementById(id);
        const show = (id) => { const n = el(id); if (n) n.style.display = ""; };
        const hide = (id) => { const n = el(id); if (n) n.style.display = "none"; };
        const setText = (id, txt) => { const n = el(id); if (n) n.textContent = txt; };

        // expose to inline onclick handlers
        window.deny = () => {
            const decision = el("oauthDecision");
            const form = el("scopeForm");
            if (decision) decision.value = "deny";
            if (form) form.submit();
        };

        let pendingMfaFields = null;

        function showLoginError(message) {
            setText("oauthLoginErrorText", message);
            show("login_error");
        }

        async function submitLogin(url, formData) {
            hide("login_error");
            const response = await fetch(url, {
                method: "POST",
                headers: { "Content-Type": "application/x-www-form-urlencoded;charset=UTF-8" },
                body: formData,
                credentials: "same-origin"
            });
            if (response.headers.get("Content-Type")?.includes("application/json")) {
                const data = await response.json();
                if (data?.success) {
                    pendingMfaFields = null;
                    hide("login_div");
                    hide("oauthMfaForm");
                    hide("oauthFacilityForm");
                    show("scope_div");
                    show("loggedin_div");
                    setText("providerName", data.providerName || "");
                } else {
                    showLoginError(data?.error || "Login failed.");
                }
                return;
            }

            // The shipped MFA view issues CSRF fields for the newly rotated session. Read its
            // form data without inserting or executing anything from the returned HTML.
            const challenge = new DOMParser().parseFromString(await response.text(), "text/html");
            const otp = challenge.getElementById("otpInput");
            if (response.ok && !response.redirected && otp?.form) {
                pendingMfaFields = new URLSearchParams();
                for (const field of otp.form.querySelectorAll('input[type="hidden"][name]')) {
                    pendingMfaFields.set(field.name, field.value);
                }
                const qr = challenge.querySelector('img[src^="data:image/png;base64,"]');
                if (qr) {
                    el("oauthMfaQr").src = qr.getAttribute("src");
                    show("oauthMfaQr");
                } else {
                    hide("oauthMfaQr");
                }
                hide("login_div");
                show("oauthMfaForm");
                el("oauthMfaCode").value = "";
                el("oauthMfaCode").focus();
                const error = challenge.getElementById("otpInputFeedback")?.textContent.trim();
                if (error) showLoginError(error);
                return;
            }

            // A provider assigned to several facilities is sent to the facility picker before the
            // OAuth request is bound. Offer the same choices here; the server binds the request
            // and answers JSON once a permitted facility is chosen, and the consent form resumes.
            if (response.ok && showFacilityChoices(challenge)) {
                pendingMfaFields = null;
                hide("login_div");
                hide("oauthMfaForm");
                return;
            }

            pendingMfaFields = null;
            hide("oauthMfaForm");
            hide("oauthFacilityForm");
            show("login_div");
            showLoginError("Please sign in again.");
        }

        function showFacilityChoices(picker) {
            const list = el("oauthFacilityChoices");
            const choices = [];
            for (const form of picker.querySelectorAll("form")) {
                // Login2Action.SELECTED_FACILITY_ID names the picker's facility field.
                if (!form.querySelector('input[type="hidden"][name="selectedFacilityId"]')) continue;
                const fields = new URLSearchParams();
                for (const field of form.querySelectorAll('input[type="hidden"][name]')) {
                    fields.set(field.name, field.value);
                }
                choices.push({ name: form.querySelector("button")?.textContent.trim() || "", fields });
            }
            if (choices.length === 0 || !list) return false;
            list.replaceChildren();
            for (const choice of choices) {
                const item = document.createElement("li");
                const button = document.createElement("button");
                button.type = "button";
                button.className = "btn btn-outline-primary mb-2 w-100";
                // Facility names are data: textContent only, never markup.
                button.textContent = choice.name;
                button.addEventListener("click", async () => {
                    const formData = new URLSearchParams(choice.fields);
                    formData.set("ajaxResponse", "true");
                    formData.set("oauth_token", el("oauth_token")?.value || "");
                    try {
                        await submitLogin("${pageContext.request.contextPath}/select_facility", formData);
                    } catch (error) {
                        showLoginError("Network error. Please try again.");
                    }
                });
                item.appendChild(button);
                list.appendChild(item);
            }
            show("oauthFacilityForm");
            return true;
        }

        window.submitCredentials = async () => {
            const username = el("username")?.value || "";
            const password = el("password")?.value || "";
            const pin      = el("pin")?.value || "";
            const oauthToken = el("oauth_token")?.value || "";

            // Authentication always rotates the session; rely on the new cookie instead of
            // URL-rewriting the pre-authentication session id into follow-up OAuth requests.
            const loginUrl = "${pageContext.request.contextPath}/login";

            const formData = new URLSearchParams();
            formData.set("username", username);
            formData.set("password", password);
            formData.set("pin", pin);
            formData.set("ajaxResponse", "true");
            formData.set("oauth_token", oauthToken);

            try {
                await submitLogin(loginUrl, formData);
            } catch (error) {
                showLoginError("Network error. Please try again.");
            }
        };

        document.addEventListener("DOMContentLoaded", () => {
            el("oauthMfaForm").addEventListener("submit", async (event) => {
                event.preventDefault();
                if (!pendingMfaFields) return;
                const formData = new URLSearchParams(pendingMfaFields);
                formData.set("code", el("oauthMfaCode").value);
                formData.set("ajaxResponse", "true");
                formData.set("oauth_token", el("oauth_token")?.value || "");
                try {
                    await submitLogin("${pageContext.request.contextPath}/mfa/loginMfa", formData);
                } catch (error) {
                    showLoginError("Network error. Please try again.");
                }
            });
            const loggedIn = ${loggedIn};
            const hasOauthOobResponse = ${not empty oauthOobResponse};
            const safeProviderName = '${carlos:forJavaScript(providerName)}';

            if (loggedIn) {
                hide("login_div");
                show("scope_div");
                show("loggedin_div");
                setText("providerName", safeProviderName);
            } else {
                show("login_div");
                hide("scope_div");
                hide("loggedin_div");
            }

            if (hasOauthOobResponse) {
                hide("login_div");
            }
        });
    </script>
</head>
<body>
<div class="container">
    <div class="row">
        <div class="col-md-5">
            <div style="margin-top:25px;">
                <img src="${pageContext.request.contextPath}/images/OSCAR-LOGO.gif"
                     width="450" height="274" alt="CARLOS Logo">
                <p>
                    <font size="-1" face="Verdana, Arial, Helvetica, sans-serif">
                        CARLOS EMR<br>
                        For more info, visit
                        <a href="http://www.oscarcanada.org">www.oscarcanada.org</a><br>
                    </font>
                </p>
            </div>
        </div>
        <div class="col-md-7">

            <!-- Username / Password Form -->
            <div id="login_div" class="form-container">
                <form class="form-signin">
                    <h2 class="form-signin-heading">Please sign in</h2>
                    <input class="form-control mb-2" placeholder="Username"
                           type="text" id="username">
                    <input class="form-control mb-2" placeholder="Password"
                           type="password" id="password">
                    <input class="form-control mb-2" placeholder="Pin"
                           type="password" id="pin">

                    <button class="btn btn-lg btn-primary"
                            type="button"
                            onclick="submitCredentials()">
                        Sign in
                    </button>
                </form>
            </div>
            <form id="oauthMfaForm" class="form-signin" style="display:none;">
                <fmt:setBundle basename="oscarResources"/>
                <img id="oauthMfaQr" style="display:none;" alt="Authenticator setup QR code">
                <label for="oauthMfaCode"><fmt:message key="mfa.otp.handler.placeholder"/></label>
                <input class="form-control mb-2" id="oauthMfaCode" type="text" required
                       autocomplete="one-time-code" inputmode="numeric" maxlength="6" pattern="\d{6}">
                <button class="btn btn-lg btn-primary" type="submit"><fmt:message key="mfa.otp.handler.verify.button"/></button>
            </form>
            <div id="oauthFacilityForm" class="form-signin" style="display:none;">
                <h2 class="form-signin-heading h5">Choose the facility to work in</h2>
                <ul id="oauthFacilityChoices" class="list-unstyled mb-0"></ul>
            </div>
            <div id="login_error" class="form-text text-danger" style="display:none;" role="alert">
                <strong>Login Failed: </strong><span id="oauthLoginErrorText"></span>
            </div>

            <!-- Out‐of‐band Verifier Display -->
            <div id="oob_div">
            <c:if test="${not empty oauthOobResponse}">
                <h5>
                    Request token <carlos:encode value='${oauthOobResponse.requestToken}' context="html"/>
                    has verifier <carlos:encode value='${oauthOobResponse.verifier}' context="html"/>
                </h5>
            </c:if>
            </div>

            <!-- OAuth Scope Approval -->
            <div id="loggedin_div">
                <c:if test="${not empty oauthData}">
                    <form class="form-signin">
                        <h2 class="form-signin-heading">Welcome</h2>
                        <h4><span id="providerName"></span></h4>
                    </form>
                    <h5>
                        The 3rd party application
                        &quot;<carlos:encode value='${oauthData.applicationName}' context="html"/>&quot;
                        is requesting access to your OSCAR account.<br>
                        URL: <carlos:encode value='${oauthData.applicationURI}' context="html"/>.
                    </h5>
                    <c:if test="${not oauthData.scopesEnforced and oauthData.legacyRestricted}">
                        <%-- The default access mode (#4419): the scopes below are recorded on the token but
                             not checked; the application is held to the legacy integration endpoints
                             instead. --%>
                        <div class="alert alert-warning" role="alert" id="legacyRestrictedWarning">
                            This server does not check the permissions listed below. If you authorize this
                            application, it is limited to the legacy integration operations: creating,
                            updating and reading patient records and attaching documents to them.
                        </div>
                    </c:if>
                    <c:if test="${not oauthData.scopesEnforced and not oauthData.legacyRestricted}">
                        <%-- oauth.scope.legacy.access=full: approving grants the provider's full access. --%>
                        <div class="alert alert-warning" role="alert" id="fullAccessWarning">
                            This server does not check the permissions listed below and gives applications
                            full access. If you authorize this application, it can read and change
                            everything your account can, not only the permissions listed below.
                        </div>
                    </c:if>
                    <h5>Permissions requested:</h5>
                    <form id="scopeForm" method="post"
                        action="${carlos:forHtmlAttribute(oauthData.replyTo)}">
                        <c:forEach var="perm" items="${oauthData.permissions}">
                            <div class="mb-3">
                            <div>
                                <div class="form-check">
                                <input type="checkbox" class="form-check-input" checked="checked" disabled="disabled">
                                <label class="form-check-label"><carlos:encode value='${perm}' context="html"/>
                                <c:if test="${empty fn:trim(perm)}">
                                    <em>(no description)</em>
                                </c:if>
                                </label>
                                </div>
                            </div>
                            </div>
                        </c:forEach>

                        <input type="hidden" name="session_authenticity_token"
                                value="<carlos:encode value='${oauthData.authenticityToken}' context="htmlAttribute"/>"/>

                        <input type="hidden" name="oauth_token" id="oauth_token"
                                value="<carlos:encode value='${oauthData.oauthToken}' context="htmlAttribute"/>"/>

                        <input type="hidden" name="oauthDecision" id="oauthDecision" value="allow"/>

                        <c:if test="${not empty sessionScope.oneIdPrimaryGrantHandle}">
                            <div class="mb-3">
                                <label class="form-label" for="localPassword">
                                    Confirm your local CARLOS password to authorize third-party application access:
                                </label>
                                <input id="localPassword" name="localPassword" type="password"
                                       class="form-control" autocomplete="current-password" required/>
                            </div>
                        </c:if>

                        <button type="submit" class="btn btn-primary">
                            Authorize <carlos:encode value='${oauthData.applicationName}' context="html"/>
                        </button>

                        <button type="button" class="btn btn-danger" onclick="deny();">
                            Cancel
                        </button>
                    </form>
                </c:if>
            </div>

        </div>
    </div>
</div>
</body>
</html>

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


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>

<%--
    Forced password reset view.

    This JSP provides client-side password policy feedback only. The authoritative policy,
    old-password check, CSRF validation, and credential-token consumption are enforced
    by Login2Action on /forcepasswordresetSubmit. Keep this page GET-rendered and avoid adding
    password-changing scriptlets here.

    Layout: the sign-in flow's shared frame (login-shell-head.jspf, login-brand-panel.jspf).
    The reset form must stay the page's first <form>: setfocus() reads document.forms[0], and
    scripts/login-playwright-checks.js inspects the first form's action and hidden CSRF input.
--%>
<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" %>

<%
    String errormsg = "";
    if (request.getAttribute("errormsg") != null) {
        errormsg = String.valueOf(request.getAttribute("errormsg"));
    }
%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<fmt:setBundle basename="oscarResources"/>
<%@ page
        import="java.lang.*,io.github.carlos_emr.*"
        errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ page import="io.github.carlos_emr.CarlosProperties" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LocaleUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.PasswordPolicy" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>

<%!
    CarlosProperties op = CarlosProperties.getInstance();
%>

<%
    // Read the rules from PasswordPolicy, the class the server validates with, so the checklist
    // and the submit-time check describe exactly the policy Login2Action will enforce.
    PasswordPolicy.Requirements policy = PasswordPolicy.requirements(op);
    int passwordMinLength = policy.minLength();
    int passwordMinGroups = policy.minGroups();
    // Page attributes so the checklist's <fmt:param>s read them through EL.
    pageContext.setAttribute("passwordMinLength", passwordMinLength);
    pageContext.setAttribute("passwordMinGroups", passwordMinGroups);
%>
<%-- Messages the script shows in alert() boxes. Each is captured here (var= writes nothing)
     and encoded for the JavaScript string it is used in, never written raw into one: a
     translation may contain a quote (French "Code d'accès est trop court"), which ended
     the string and stopped the whole script from parsing: every check on the page, the live
     checklist included, was then silently skipped in that language. --%>
<fmt:message key="provider.providerchangepassword.errorNewPasswordSameAsOld" var="sameAsOldMessage"/>
<fmt:message key="provider.providerchangepassword.msgOldPasswordError" var="oldPasswordErrorMessage"/>
<fmt:message key="provider.providerchangepassword.msgPasswordConfirmError" var="passwordConfirmErrorMessage"/>
<fmt:message key="password.policy.violation.msgPasswordLengthError" var="passwordLengthErrorMessage"/>
<fmt:message key="password.policy.violation.msgSymbols" var="symbolsMessage"/>
<fmt:message key="password.policy.violation.msgPasswordStrengthError" var="passwordStrengthErrorMessage"/>
<fmt:message key="password.policy.violation.msgPasswordGroups" var="passwordGroupsMessage"/>
<fmt:message key="password.policy.violation.msgPinLengthError" var="pinLengthErrorMessage"/>
<fmt:message key="password.policy.violation.msgDigits" var="digitsMessage"/>
<fmt:message key="password.policy.violation.msgPinGroups" var="pinGroupsMessage"/>

<!DOCTYPE html>
<%-- lang: the language the page's text is shown in (LocaleUtils.resolveBundleLocale, the locale
     fmt:message resolves against), so screen readers pronounce it correctly. --%>
<html lang="<%= SafeEncode.forHtmlAttribute(LocaleUtils.resolveBundleLocale(request).toLanguageTag()) %>">
    <head>
        <meta charset="UTF-8">
        <meta name="viewport" content="width=device-width, initial-scale=1.0">
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jspf/login-shell-head.jspf" %>
        <title><fmt:message key="provider.providerchangepassword.title"/></title>

        <script type="text/javascript">
            function setfocus(el) {
                this.focus();
                document.forms[0].elements[el].focus();
                document.forms[0].elements[el].select();
            }

            function checkPwdPolicy() {

                if (document.forms[0].oldPassword.value == "") {
                    alert('${carlos:forJavaScript(oldPasswordErrorMessage)}');
                    setfocus('oldPassword');
                    return false;
                }
                var pwd1 = document.forms[0].newPassword.value;
                var pwd2 = document.forms[0].confirmPassword.value;

                if (!validatePassword(pwd1)) {
                    setfocus('newPassword');
                    return false;
                }
                // Login2Action refuses a new password equal to the old one while the password
                // rules are enforced; say so here, in the server's words, before submitting.
                if (passwordRules.enforced && pwd1 === document.forms[0].oldPassword.value) {
                    alert('${carlos:forJavaScript(sameAsOldMessage)}');
                    setfocus('newPassword');
                    return false;
                }
                if (pwd1 != pwd2) {
                    alert('${carlos:forJavaScript(passwordConfirmErrorMessage)}');
                    setfocus('confirmPassword');
                    return false;
                }
                return true;
            }

            // The clinic's password rules, from PasswordPolicy.requirements(). Feedback only: the
            // server re-checks every submission with PasswordPolicy.validate().
            var passwordRules = {
                enforced: <%= !policy.ignored() %>,
                minLength: <%= passwordMinLength %>,
                minGroups: <%= passwordMinGroups %>,
                groups: [
                    "<%= SafeEncode.forJavaScript(policy.lowerChars()) %>",
                    "<%= SafeEncode.forJavaScript(policy.upperChars()) %>",
                    "<%= SafeEncode.forJavaScript(policy.digitChars()) %>",
                    "<%= SafeEncode.forJavaScript(policy.specialChars()) %>"
                ]
            };

            // Same counting as PasswordPolicy.countGroups: a group counts once any character of
            // the password belongs to it.
            function countPasswordGroups(pwd) {
                var used = 0;
                for (var g = 0; g < passwordRules.groups.length; g++) {
                    for (var i = 0; i < pwd.length; i++) {
                        if (passwordRules.groups[g].indexOf(pwd.charAt(i)) > -1) {
                            used++;
                            break;
                        }
                    }
                }
                return used;
            }

            function validatePassword(pwd) {
                if (!passwordRules.enforced) {
                    return true;
                }
                if (pwd.length < passwordRules.minLength) {
                    alert('${carlos:forJavaScript(passwordLengthErrorMessage)} ' +
                        passwordRules.minLength + ' ${carlos:forJavaScript(symbolsMessage)}');
                    return false;
                }
                if (countPasswordGroups(pwd) < passwordRules.minGroups) {
                    alert('${carlos:forJavaScript(passwordStrengthErrorMessage)} ' +
                        passwordRules.minGroups + ' ${carlos:forJavaScript(passwordGroupsMessage)}');
                    return false;
                }
                return true;
            }

            // Live checklist under the new-password fields: ticks each rule as it is met, so the
            // user sees every requirement up front instead of one alert per failed submit.
            function setPasswordRule(name, met) {
                var item = document.querySelector('[data-rule="' + name + '"]');
                if (!item) {
                    return;
                }
                item.classList.toggle('met', met);
                var stateText = document.getElementById(met ? 'ruleMetText' : 'ruleNotMetText');
                item.querySelector('.rule-state').textContent = stateText ? ' (' + stateText.content.textContent.trim() + ')' : '';
            }

            function updatePasswordRules() {
                var form = document.forms[0];
                var pwd = form.newPassword.value;
                var confirmPwd = form.confirmPassword.value;
                setPasswordRule('length', pwd.length >= passwordRules.minLength);
                setPasswordRule('groups', countPasswordGroups(pwd) >= passwordRules.minGroups);
                setPasswordRule('differs', pwd.length > 0 && pwd !== form.oldPassword.value);
                setPasswordRule('match', confirmPwd.length > 0 && pwd === confirmPwd);
            }

            document.addEventListener('DOMContentLoaded', function () {
                var form = document.forms[0];
                form.oldPassword.addEventListener('input', updatePasswordRules);
                form.newPassword.addEventListener('input', updatePasswordRules);
                form.confirmPassword.addEventListener('input', updatePasswordRules);
                updatePasswordRules();
            });

            function validatePin(pin) {

                var password_pin_min_length = <%=op.getProperty("password_pin_min_length")%>;
                var password_group_digits = "<%=SafeEncode.forJavaScript(op.getProperty("password_group_digits"))%>";

                if (pin.length < password_pin_min_length) {
                    alert('${carlos:forJavaScript(pinLengthErrorMessage)} ' +
                        password_pin_min_length + ' ${carlos:forJavaScript(digitsMessage)}');
                    return false;
                }

                for (var i = 0; i < pin.length; i++) {
                    var s = pin.charAt(i);

                    if (password_group_digits.indexOf(s) == -1) {
                        alert('${carlos:forJavaScript(pinGroupsMessage)}');
                        return false;
                    }
                }

                return true;
            }
        </script>
    </head>

    <body class="login-page" onLoad="setfocus('oldPassword')">
    <div class="login-shell">

        <%@ include file="/WEB-INF/jspf/login-brand-panel.jspf" %>

        <main class="form-panel">
            <div class="login-content">
                <div class="login-card">
                    <form method="post" action="${pageContext.request.contextPath}/forcepasswordresetSubmit" onsubmit="return checkPwdPolicy();">
                        <h1 class="login-card-title"><fmt:message key="provider.providerchangepassword.description"/></h1>
                        <p class="login-card-text">
                            <fmt:message key="provider.providerchangepassword.msgInstructions"/>
                            <b><fmt:message key="provider.providerchangepassword.msgUpdate"/></b>
                            <fmt:message key="provider.providerchangepassword.msgClickButton"/>
                        </p>

                        <% if (!errormsg.isEmpty()) { %>
                        <div class="login-error" role="alert"><carlos:encode value='<%= errormsg %>' context="html"/></div>
                        <% } %>

                        <div class="login-field">
                            <label for="oldPassword"><fmt:message key="provider.providerchangepassword.msgEnterOld"/> <fmt:message key="provider.providerchangepassword.formOldPassword"/></label>
                            <input type="password" id="oldPassword" name="oldPassword" value="" maxlength="32"
                                   autocomplete="current-password">
                        </div>

                        <div class="login-field">
                            <label for="newPassword"><fmt:message key="provider.providerchangepassword.msgChooseNew"/> <fmt:message key="provider.providerchangepassword.formNewPassword"/></label>
                            <input type="password" id="newPassword" name="newPassword" value="" maxlength="32"
                                   autocomplete="new-password"<% if (!policy.ignored()) { %> aria-describedby="newPasswordRules"<% } %>>
                            <% if (!policy.ignored()) { %>
                            <%-- Ticked by updatePasswordRules() as each rule is met. Each item's
                                 .rule-state text gives screen readers the state the tick shows.
                                 Shown only while the rules are enforced: with
                                 IGNORE_PASSWORD_REQUIREMENTS the server checks none of them. --%>
                            <ul class="password-rules" id="newPasswordRules">
                                <li data-rule="length"><fmt:message key="password.policy.checklist.minLength"><fmt:param value="${passwordMinLength}"/></fmt:message><span class="rule-state visually-hidden"></span></li>
                                <li data-rule="groups"><fmt:message key="password.policy.checklist.minGroups"><fmt:param value="${passwordMinGroups}"/></fmt:message><span class="rule-state visually-hidden"></span></li>
                                <li data-rule="differs"><fmt:message key="password.policy.checklist.differs"/><span class="rule-state visually-hidden"></span></li>
                            </ul>
                            <% } %>
                        </div>

                        <div class="login-field">
                            <label for="confirmPassword"><fmt:message key="provider.providerchangepassword.msgConfirm"/> <fmt:message key="provider.providerchangepassword.formNewPassword"/></label>
                            <input type="password" id="confirmPassword" name="confirmPassword" value="" maxlength="32"
                                   autocomplete="new-password" aria-describedby="confirmPasswordRules">
                            <ul class="password-rules" id="confirmPasswordRules">
                                <li data-rule="match"><fmt:message key="password.policy.checklist.match"/><span class="rule-state visually-hidden"></span></li>
                            </ul>
                        </div>

                        <template id="ruleMetText"><fmt:message key="password.policy.checklist.met"/></template>
                        <template id="ruleNotMetText"><fmt:message key="password.policy.checklist.notMet"/></template>

                        <input type="submit" class="login-button"
                               value='<fmt:message key="provider.providerchangepassword.btnSubmit"/>'>

                        <input type=hidden name='forcedpasswordchange' value='true'/>
                        <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
                    </form>
                </div>
            </div>
        </main>
    </div>
    </body>
</html>

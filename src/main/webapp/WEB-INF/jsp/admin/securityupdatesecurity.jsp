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

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<%
    response.setHeader("Cache-Control", "no-store");
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>"
                   objectName="_admin,_admin.userAdmin" rights="r"
                   reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin&type=_admin.userAdmin");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<%-- Messages the script shows in alert() and confirm() boxes. Each is captured here (var= writes
     nothing) and encoded for the JavaScript string it is used in, never written raw into one: a
     translation may contain a quote (French "Nom d'utilisateur"), which ended the string and
     stopped the whole script from parsing, so every check on the page was silently skipped in
     that language. --%>
<fmt:message key="admin.securityrecord.formUserName" var="userNameLabel"/>
<fmt:message key="admin.securityrecord.msgIsRequired" var="isRequiredMessage"/>
<fmt:message key="admin.securityrecord.msgAtMost" var="atMostMessage"/>
<fmt:message key="admin.securityrecord.msgAlphaNumeric" var="alphaNumericMessage"/>
<fmt:message key="admin.securityrecord.formPassword" var="passwordLabel"/>
<fmt:message key="admin.securityupdate.msgPasswordEncodingTooLong" var="passwordEncodingTooLongMessage"/>
<fmt:message key="admin.securityrecord.msgPasswordNotConfirmed" var="passwordNotConfirmedMessage"/>
<fmt:message key="admin.securityrecord.formDate" var="dateLabel"/>
<fmt:message key="admin.securityrecord.formPIN" var="pinLabel"/>
<fmt:message key="admin.securityrecord.msgPinNotConfirmed" var="pinNotConfirmedMessage"/>
<fmt:message key="admin.securityAddRecord.mfa.reset.confirm" var="mfaResetConfirmMessage"/>
<fmt:message key="admin.securityupdate.msgPasswordTooLong" var="passwordTooLongMessage"><fmt:param value="<%=SecurityUpdatePasswordValidator.MAX_PASSWORD_LENGTH%>"/></fmt:message>

<%@ page import="java.lang.*, java.util.*, io.github.carlos_emr.*" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Security" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.SecurityDao" %>
<%@ page import="io.github.carlos_emr.carlos.security.MfaActions2Action" %>
<%@ page import="io.github.carlos_emr.carlos.managers.MfaManager" %>
<%@ page import="io.github.carlos_emr.CarlosProperties" %>
<%@ page import="io.github.carlos_emr.carlos.www.admin.SecurityUpdatePasswordValidator" %>
<%@ page import="io.github.carlos_emr.carlos.admin.web.SecurityEditVersion" %>


<%!
    CarlosProperties op = CarlosProperties.getInstance();
%>


<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/checkPassword.js.jsp"></script>
        <title><fmt:message key="admin.securityupdatesecurity.title"/></title>
        <link rel="stylesheet" type="text/css" href="${pageContext.request.contextPath}/form/bcArStyle.css">
        <!-- calendar stylesheet -->
        <link rel="stylesheet" type="text/css" media="all"
              href="<%= request.getContextPath() %>/share/calendar/calendar.css" title="win2k-cold-1"/>

        <!-- main calendar program -->
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/calendar.js"></script>

        <!-- language for the calendar -->
        <script type="text/javascript"
                src="<%= request.getContextPath() %>/share/calendar/lang/<fmt:message key="global.javascript.calendar"/>"></script>

        <!-- the following script defines the Calendar.setup helper function, which makes
               adding a calendar a matter of 1 or 2 lines of code. -->
        <script type="text/javascript" src="<%= request.getContextPath() %>/share/calendar/calendar-setup.js"></script>
        <link rel="stylesheet" href="<%= request.getContextPath() %>/web.css">
        <script type="text/javascript">
            <!--
            function setfocus(el) {
                this.focus();
                document.updatearecord.elements[el].focus();
                document.updatearecord.elements[el].select();
            }

            function onsub() {
                if (document.updatearecord.user_name.value == "") {
                    alert('${carlos:forJavaScript(userNameLabel)} ${carlos:forJavaScript(isRequiredMessage)}');
                    setfocus('user_name');
                    return false;
                }
                if (document.updatearecord.user_name.value.length > 30) {
                    alert('${carlos:forJavaScript(userNameLabel)}: ${carlos:forJavaScript(atMostMessage)} 30 ${carlos:forJavaScript(alphaNumericMessage)}');
                    setfocus('user_name');
                    return false;
                }
                if (document.updatearecord.password.value == "") {
                    alert('${carlos:forJavaScript(passwordLabel)} ${carlos:forJavaScript(isRequiredMessage)}');
                    setfocus('password');
                    return false;
                }
                // Keep the full entered value; report the limit instead of silently truncating it.
                if (document.updatearecord.password.value.length > <%=SecurityUpdatePasswordValidator.MAX_PASSWORD_LENGTH%>) {
                    alert('${carlos:forJavaScript(passwordTooLongMessage)}');
                    setfocus('password');
                    return false;
                }
                if (new TextEncoder().encode(document.updatearecord.password.value).length > <%=SecurityUpdatePasswordValidator.MAX_PASSWORD_BYTES%>) {
                    alert('${carlos:forJavaScript(passwordEncodingTooLongMessage)}');
                    setfocus('password');
                    return false;
                }
                if (document.updatearecord.password.value != "*********" && !validatePassword(document.updatearecord.password.value)) {
                    setfocus('password');
                    return false;
                }
                if (document.forms[0].password.value != document.forms[0].conPassword.value) {
                    alert('${carlos:forJavaScript(passwordNotConfirmedMessage)}');
                    setfocus('conPassword');
                    return false;
                }
                if (document.updatearecord.provider_no.value == "") {
                    return false;
                }
                if (document.forms[0].b_ExpireSet.checked && document.forms[0].date_ExpireDate.value.length < 10) {
                    alert('${carlos:forJavaScript(dateLabel)} ${carlos:forJavaScript(isRequiredMessage)}');
                    setfocus('date_ExpireDate');
                    return false;
                }
                <% if (MfaManager.isOscarLegacyPinEnabled()) { %>
                if (document.forms[0].b_RemoteLockSet.checked || document.forms[0].b_LocalLockSet.checked) {
                    if (document.forms[0].pin.value == "") {
                        alert('${carlos:forJavaScript(pinLabel)} ${carlos:forJavaScript(isRequiredMessage)}');
                        setfocus('pin');
                        return false;
                    }
                }
                if (document.forms[0].pin.value != "****" && !validatePin(document.forms[0].pin.value)) {
                    setfocus('pin');
                    return false;
                }
                if (document.forms[0].pin.value != document.forms[0].conPin.value) {
                    alert('${carlos:forJavaScript(pinNotConfirmedMessage)}');
                    setfocus('conPin');
                    return false;
                }
                <% } %>
                return true;
            }


	/**
	 * Handles the change event of the MFA checkbox.
	 * @param {HTMLInputElement} checkbox - The MFA checkbox element.
	 */
	function handleMfaChange(checkbox) {
		updateMfaElementsVisibility(checkbox.checked, checkbox.checked);
	}

	function updatePinComponentsAccess(checked) {
		let pinCheckbox = document.getElementsByName('b_RemoteLockSet')
		let pinConfCheckbox = document.getElementsByName('b_LocalLockSet')
		let lockMarker = document.getElementsByName('lockFlagsEditable')
		let pinInput = document.getElementsByName('pin')
		let pinConfInput = document.getElementsByName('conPin')

		lockMarker[0].disabled = checked;
		pinCheckbox[0].disabled = checked;
		pinConfCheckbox[0].disabled = checked;
		pinInput[0].disabled = checked;
		pinConfInput[0].disabled = checked;
	}

	/**
	 * Updates the visibility of MFA-related elements based on the provided flags.
	 *
	 * @param {boolean} showMfaNote - Whether to show the MFA note.
	 * @param {boolean} showResetMfaLink - Whether to show the reset MFA link.
	 */
	function updateMfaElementsVisibility(showMfaNote, showResetMfaLink) {
		let mfaNote = document.getElementById('mfaNote');
		let resetMfa = document.getElementById('resetMfaLink');

		if (resetMfa !== null)
			resetMfa.style.display = showResetMfaLink ? 'inline' : 'none';
		if (mfaNote !== null)
			mfaNote.style.display = showMfaNote ? 'inline' : 'none';
	}

	<fmt:message key="admin.securityAddRecord.mfa.reset.failed" var="mfaResetFailedText"/>
	var mfaResetFailedMessage = "${carlos:forJavaScript(mfaResetFailedText)}";

	/**
	 * Handles the reset MFA action for a given sec ID.
	 *
	 * @param {number} securityId - The ID of the sec record.
	 */
	function handleResetMfa(securityId) {
		if (confirm("${carlos:forJavaScript(mfaResetConfirmMessage)}")) {
			var url = "${pageContext.request.contextPath}/securityRecord/mfa";
			var csrfEl = document.querySelector('input[name="CSRF-TOKEN"]');
			var csrfToken = csrfEl ? csrfEl.value : '';
			var params = 'method=<%= MfaActions2Action.METHOD_RESET_MFA %>&securityId=' + encodeURIComponent(securityId);
			fetch(url, {
				method: 'POST',
				credentials: 'same-origin',
				headers: {
					'Content-Type': 'application/x-www-form-urlencoded',
					'X-Requested-With': 'XMLHttpRequest',
					'CSRF-TOKEN': csrfToken
				},
				body: params
			}).then(function(response) {
				if (response.ok) {
					updateMfaElementsVisibility(true, false);
				} else {
					// 409: the login changed after this page loaded; any other status: the reset
					// and its grant revocation rolled back together. Either way nothing changed.
					alert(mfaResetFailedMessage);
				}
			}).catch(function() {
				alert(mfaResetFailedMessage);
			});
		}
	}

            //-->
        </script>
    </head>

    <body onLoad="setfocus('user_name')" topmargin="0" leftmargin="0" rightmargin="0">
    <center>
        <table border="0" cellspacing="0" cellpadding="0" width="100%">
            <tr bgcolor="#486ebd">

                <th align="CENTER"><font face="Helvetica" color="#FFFFFF"><fmt:message key="admin.securityupdatesecurity.description"/></font></th>
            </tr>
        </table>
        <table cellspacing="0" cellpadding="2" width="100%" border="0">
            <form method="post" action="${pageContext.request.contextPath}/admin/SecurityUpdate" name="updatearecord" onsubmit="return onsub()">
                <%
                    SecurityDao securityDao = SpringUtils.getBean(SecurityDao.class);
                    boolean isDraft = request.getAttribute("securityEditDraft") instanceof Security;
                    Security draft = isDraft ? (Security) request.getAttribute("securityEditDraft") : null;
                    // The page never reads the raw "keyword" parameter. The gate action
                    // (ViewSecurityUpdateSecurity2Action) parses it, checks the login is within this
                    // administrator's scope and publishes it as securityEditId; a refused edit
                    // re-renders its own draft, whose id the update action validated the same way.
                    Integer editId = isDraft ? draft.getId() : (Integer) request.getAttribute("securityEditId");
                    int securityId = editId != null ? editId : -1;
                    Security security = isDraft ? draft : (securityId > 0 ? securityDao.find(securityId) : null);

                    if (security == null) {
                %>
                <tr>
                    <td><fmt:message key="admin.securityupdatesecurity.msgFailed"/></td>
                </tr>
                <%
                } else {
                %>
                <% if (isDraft) { %>
                <tr><td colspan="2">
                    <h1 id="security-edit-refused" role="alert"><fmt:message key="${securityEditErrorKey}"><fmt:param value="<%=SecurityUpdatePasswordValidator.MAX_PASSWORD_LENGTH%>"/></fmt:message></h1>
                    <% if (Boolean.TRUE.equals(request.getAttribute("securityReviewAvailable"))) { %>
                    <a id="reviewCurrentSecurity" target="_blank" rel="noopener"
                       href="${pageContext.request.contextPath}/admin/ViewSecurityUpdateSecurity?keyword=<%=securityId%>"><fmt:message key="admin.securityupdate.linkReviewCurrent"/></a>
                    <% } %>
                </td></tr>
                <% } %>
                <tr>
                    <td width="50%" align="right"><label for="securityUserName"><fmt:message key="admin.securityrecord.formUserName"/>:</label>
                    </td>
                    <td><input type="text" id="securityUserName" name="user_name" maxlength="30"
                               value="<carlos:encode value='<%= security.getUserName() %>' context="htmlAttribute"/>"></td>
                </tr>
                <tr>
                    <td align="right" nowrap><label for="password"><fmt:message key="admin.securityrecord.formPassword"/>:</label>
                    </td>
                    <td><input type="password" id="password" name="password" value="<carlos:encode value='<%= isDraft ? java.util.Objects.toString(request.getParameter("password"), "") : "*********" %>' context="htmlAttribute"/>" autocomplete="new-password" aria-describedby="passwordLengthHelp"> <span
                            style="font-size: x-small">(<fmt:message key="admin.securityrecord.msgAtLeast"/>
                        <%=org.owasp.encoder.Encode.forHtml(op.getProperty("password_min_length"))%> <fmt:message key="admin.securityrecord.msgSymbols"/>)</span>
                        <div id="passwordLengthHelp"><fmt:message key="admin.securityupdate.msgMaximumCharacters"><fmt:param value="<%=SecurityUpdatePasswordValidator.MAX_PASSWORD_LENGTH%>"/></fmt:message></div></td>
                </tr>
                <tr>
                    <td align="right"><label for="conPassword"><fmt:message key="admin.securityrecord.formConfirm"/>:</label>
                    </td>
                    <td><input type="password" id="conPassword" name="conPassword" value="<carlos:encode value='<%= isDraft ? java.util.Objects.toString(request.getParameter("conPassword"), "") : "*********" %>' context="htmlAttribute"/>" autocomplete="new-password" aria-describedby="passwordLengthHelp"></td>
                </tr>
                <tr>
                    <td>
                        <div align="right"><fmt:message key="admin.securityrecord.formProviderNo"/>:
                        </div>
                    </td>
                    <td><carlos:encode value='<%= security.getProviderNo() %>' context="html"/>
                        <input type="hidden" name="provider_no"
                               value="<carlos:encode value='<%= security.getProviderNo() %>' context="htmlAttribute"/>"></td>
                </tr>
                <!-- new sec -->
                <tr>
                    <td align="right" nowrap><label for="securityExpireSet"><fmt:message key="admin.securityrecord.formExpiryDate"/>:</label>
                    </td>
                    <td><input type="checkbox" id="securityExpireSet" name="b_ExpireSet" value="1"
                            <%= security.getBExpireset()==0?"":"checked" %>> <label for="date_ExpireDate"><fmt:message key="admin.securityrecord.formDate"/>:</label> <input
                            type="text" name="date_ExpireDate" id="date_ExpireDate"
                            value="<carlos:encode value='<%= isDraft ? java.util.Objects.toString(request.getParameter("date_ExpireDate"), "") : java.util.Objects.toString(security.getDateExpiredate(), "") %>' context="htmlAttribute"/>"
                            size="10" readonly/> <img src="<%= request.getContextPath() %>/images/cal.gif"
                                                      id="date_ExpireDate_cal"/></td>
                </tr>

		<% if (MfaManager.isOscarLegacyPinEnabled()) { %>

                <tr>
                    <td align="right" nowrap>
                        <%-- Posted only while the lock checkboxes are editable (see updatePinComponentsAccess):
                             an unticked or disabled checkbox is not submitted, so the server needs this to
                             tell "cleared" from "not editable". --%>
                        <input type="hidden" name="lockFlagsEditable" value="1" <%=security.isUsingMfa() ? "disabled" : ""%>>
                        <label for="b_RemoteLockSet">
                            <fmt:message key="admin.securityrecord.formRemotePIN"/>:
                        </label>
                    </td>
                    <td>
                        <input type="checkbox" id="b_RemoteLockSet" name="b_RemoteLockSet" value="1"
                            <%=security.isUsingMfa() ? "disabled" : ""%>
                            <%= security.getBRemotelockset()==0?"":"checked" %>>
                        <label for="b_LocalLockSet">
                            <fmt:message key="admin.securityrecord.formLocalPIN"/>:
                        </label>
                        <input type="checkbox" id="b_LocalLockSet" name="b_LocalLockSet" value="1"
                                <%=security.isUsingMfa() ? "disabled" : ""%>
                                <%= security.getBLocallockset()==0?"":"checked" %>>
                    </td>
                </tr>
                <!-- new sec -->
                <%-- A disabled PIN control (MFA on) is not submitted, and an absent PIN means "unchanged",
                     so a refused draft shows the unchanged sentinel; an explicitly blank PIN stays blank. --%>
                <tr>
                    <td align="right" nowrap><label for="securityPin"><fmt:message key="admin.securityrecord.formPIN"/>:</label>
                    </td>
                    <td><input type="password" id="securityPin" name="pin" value="<carlos:encode value='<%= isDraft ? java.util.Objects.toString(request.getParameter("pin"), "****") : "****" %>' context="htmlAttribute"/>" <%=security.isUsingMfa() ? "disabled" : ""%> size="6" maxlength="6"> <small>(<fmt:message key="admin.securityrecord.msgAtLeast"/>
                        <%=op.getProperty("password_pin_min_length")%> <fmt:message key="admin.securityrecord.msgDigits"/>)</small>
                    </td>
                </tr>
                <tr>
                    <td align="right"><label for="securityPinConfirmation"><fmt:message key="admin.securityrecord.formConfirm"/>:</label>
                    </td>
                    <td><input type="password" id="securityPinConfirmation" name="conPin" value="<carlos:encode value='<%= isDraft ? java.util.Objects.toString(request.getParameter("conPin"), "****") : "****" %>' context="htmlAttribute"/>" <%=security.isUsingMfa() ? "disabled" : ""%> size="6" maxlength="6" /></td>
                </tr>

		<% } %>

                <%
                    if (!CarlosProperties.getInstance().getBooleanProperty("mandatory_password_reset", "false")) {
                %>
                <tr>
                    <td align="right"><label for="forcePasswordReset"><fmt:message key="admin.provider.forcePasswordReset"/>:</label>
                    </td>
                    <td>
                        <select id="forcePasswordReset" name="forcePasswordReset">
                            <option value="1" <% if (security != null && security.isForcePasswordReset() != null && security.isForcePasswordReset()) { %>
                                    SELECTED <%}%>>true
                            </option>
                            <option value="0" <% if (security != null && security.isForcePasswordReset() != null && !security.isForcePasswordReset()) { %>
                                    SELECTED <%}%>>false
                            </option>
                        </select>
                    </td>
                </tr>
                <%} %>

			<%--	MFA Setting   --%>
		<% if (MfaManager.isOscarMfaEnabled()) { %>
		<tr>
			<td style="text-align: right">
				<fmt:message key="admin.securityAddRecord.mfa.title"/>:
			</td>
			<td style="">
				<label>
					<input type="checkbox" name="enableMfa" value="1"
						   onchange="handleMfaChange(this);
								   <%if (MfaManager.isOscarLegacyPinEnabled()) { %>
								   updatePinComponentsAccess(this.checked);
								   <% } %>"
							<%= security.isUsingMfa() ? "checked" : "" %>/>
					<fmt:message key="admin.securityAddRecord.mfa.description"/>
				</label>
				<% if (security.isUsingMfa() && !security.isMfaRegistrationNeeded()) { %>
				<a id="resetMfaLink" onclick="handleResetMfa(<%=securityId%>)"
				   style="margin-left: 4px; font-size: small; color: blue; text-decoration:
				   underline; cursor: pointer;"><fmt:message key="admin.securityAddRecord.mfa.reset.link"/></a>
				<% } %>
			</td>
		</tr>
		<tr>
			<td></td>
			<td style="padding-left: 8px;">
			<span id="mfaNote"
				  style="font-size: x-small; color: darkslategray; vertical-align: top;
				  display: <%= (security.isUsingMfa() && security.isMfaRegistrationNeeded()) ? "inline" : "none" %>">
				<fmt:message key="admin.securityAddRecord.mfa.note"/></span>
			</td>
		</tr>
		<% } %>

                <tr>
                    <td colspan="2" align="center">
                        <%-- The version of the login this form was first rendered from (SecurityEditVersion):
                             a save from a form opened before another save changed the login is refused instead
                             of undoing it. A re-shown draft carries the posted version, not the current one.
                             Exactly one field may carry it: the browser checks read it with a strict locator. --%>
                        <input type="hidden" name="<%= SecurityEditVersion.PARAMETER %>"
                               value="<carlos:encode value='<%= isDraft ? java.util.Objects.toString(request.getParameter(SecurityEditVersion.PARAMETER), "") : SecurityEditVersion.of(security) %>' context="htmlAttribute"/>">
                        <input type="hidden" name="security_no" value="<carlos:encode value='<%= String.valueOf(security.getSecurityNo()) %>' context="htmlAttribute"/>">
                        <input type="submit" name="subbutton"
                               value='<fmt:message key="admin.securityupdatesecurity.btnSubmit"/>'>
                        <% if (!isDraft) { %>
                        <input type="button" value="<fmt:message key="admin.securityupdatesecurity.btnDelete"/>"
                               onclick="document.getElementById('deleteSecurityForm').submit()">
                        <% } %>
                    </td>
                </tr>
                <%
                    }
                %>
            </form>
            <%
                if (security != null && !isDraft) {
            %>
            <form id="deleteSecurityForm" method="post" action="${pageContext.request.contextPath}/admin/SecurityDelete" style="display:none">
                <input type="hidden" name="keyword" value="<carlos:encode value='<%= String.valueOf(security.getSecurityNo()) %>' context="htmlAttribute"/>">
            </form>
            <%
                }
            %>
        </table>

        <p></p>
    </center>
    <script type="text/javascript">
        Calendar.setup({
            inputField: "date_ExpireDate",
            ifFormat: "%Y-%m-%d",
            showsTime: false,
            button: "date_ExpireDate_cal"
        });
    </script>
    </body>
</html>

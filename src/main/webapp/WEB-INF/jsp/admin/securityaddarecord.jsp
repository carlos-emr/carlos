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
    Purpose:
        Add a Login Record form (Administration > User Management): creates a provider's login.

    Features:
        Provider dropdown limited to active providers without a login (site-scoped on multisite
        installs). Role dropdown with no preselection, listing the roles Assign Role to Provider
        would offer this administrator: every login is created with the role chosen here (#2689).
        Browser checks mirror the server's; SecurityAddSecurityHelper is authoritative.

    Parameters:
        None (posts user_name, password, conPassword, provider_no, role_name, PIN, expiry,
        forcePasswordReset and enableMfa to admin/SecurityAddSecurity).

    @since 2001 (OSCAR McMaster); role selection added 2026-10-15 (#2689)
--%>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<%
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


<%
    String curProvider_no = (String) session.getAttribute("user");

    boolean isSiteAccessPrivacy = false;
%>

<security:oscarSec objectName="_site_access_privacy" roleName="<%=roleName$%>" rights="r" reverse="false">
    <%isSiteAccessPrivacy = true; %>
</security:oscarSec>


<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<%-- Messages the script shows in alert() boxes. Each is captured here (var= writes nothing)
     and encoded for the JavaScript string it is used in, never written raw into one: a
     translation may contain a quote (French "Nom d'utilisateur"), which ended the string and
     stopped the whole script from parsing, so every check on the page was silently skipped in
     that language. --%>
<fmt:message key="admin.securityrecord.msgProviderAlreadyHasSecurityRec" var="providerHasSecurityRecordMessage"/>
<fmt:message key="admin.securityrecord.formUserName" var="userNameLabel"/>
<fmt:message key="admin.securityrecord.msgIsRequired" var="isRequiredMessage"/>
<fmt:message key="admin.securityrecord.formPassword" var="passwordLabel"/>
<fmt:message key="admin.securityrecord.msgPasswordNotConfirmed" var="passwordNotConfirmedMessage"/>
<fmt:message key="admin.securityrecord.formProviderNo" var="providerNoLabel"/>
<fmt:message key="admin.securityrecord.formRole" var="roleLabel"/>
<fmt:message key="admin.securityrecord.formDate" var="dateLabel"/>
<fmt:message key="admin.securityrecord.formPIN" var="pinLabel"/>
<fmt:message key="admin.securityrecord.msgPinNotConfirmed" var="pinNotConfirmedMessage"/>

<%@ page
        import="java.lang.*, java.util.*, io.github.carlos_emr.*"
        errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Provider" %>
<%@page import="io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Security" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.SecurityDao" %>
<%@ page import="io.github.carlos_emr.carlos.managers.MfaManager" %>
<%@ page import="io.github.carlos_emr.carlos.commn.IsPropertiesOn" %>
<%@ page import="io.github.carlos_emr.CarlosProperties" %>
<%@ page import="io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.www.admin.SecurityAddSecurityHelper" %>
<%
    ProviderDao providerDao = SpringUtils.getBean(ProviderDao.class);
    ProviderSiteDao providerSiteDao = SpringUtils.getBean(ProviderSiteDao.class);
    SecurityDao securityDao = SpringUtils.getBean(SecurityDao.class);
    UserAdminTargetValidator targetValidator = SpringUtils.getBean(UserAdminTargetValidator.class);
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

    CarlosProperties op = CarlosProperties.getInstance();
%>


<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <style type="text/css">
            /* Style for providers with sec records */
            .providerSecurity1 {
                color: gray;
            }

            /* Style for providers without sec records */
            .providerSecurity0 {
                color: black;
            }
        </style>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <script type="text/javascript" src="<%= request.getContextPath() %>/library/jquery/jquery-3.7.1.min.js"></script>
        <script src="<%= request.getContextPath() %>/library/jquery/jquery-compat.js"></script>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/checkPassword.js.jsp"></script>
        <title><fmt:message key="admin.securityaddarecord.title"/></title>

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
                document.searchprovider.elements[el].focus();
                document.searchprovider.elements[el].select();
            }

            function onsub() {
                var selectedOption = jQuery('#provider_no option:selected');
                if (selectedOption) {
                    var optionClass = selectedOption.attr("class");
                    if (optionClass == "providerSecurity1") {
                        alert('${carlos:forJavaScript(providerHasSecurityRecordMessage)}');
                        return false;
                    }
                }

                if (document.searchprovider.user_name.value == "") {
                    alert('${carlos:forJavaScript(userNameLabel)} ${carlos:forJavaScript(isRequiredMessage)}');
                    setfocus('user_name');
                    return false;
                }
                if (document.searchprovider.password.value == "") {
                    alert('${carlos:forJavaScript(passwordLabel)} ${carlos:forJavaScript(isRequiredMessage)}');
                    setfocus('password');
                    return false;
                }

                <%
                    boolean ignorePasswordReq=Boolean.parseBoolean(op.getProperty("IGNORE_PASSWORD_REQUIREMENTS"));
                    if (!ignorePasswordReq)
                    {
                        %>
                if (!validatePassword(document.searchprovider.password.value)) {
                    setfocus('password');
                    return false;
                }
                <%
            }
        %>
                if (document.forms[0].password.value != document.forms[0].conPassword.value) {
                    alert('${carlos:forJavaScript(passwordNotConfirmedMessage)}');
                    setfocus('conPassword');
                    return false;
                }
                if (document.searchprovider.provider_no.value == "") {
                    alert('${carlos:forJavaScript(providerNoLabel)} ${carlos:forJavaScript(isRequiredMessage)}');
                    return false;
                }
                // Issue #2689: a login with no role can sign in but reach nothing, so the
                // first role is chosen here. The server re-checks it against the same list.
                if (document.searchprovider.role_name.value == "") {
                    alert('${carlos:forJavaScript(roleLabel)} ${carlos:forJavaScript(isRequiredMessage)}');
                    document.searchprovider.role_name.focus();
                    return false;
                }
                if (document.forms[0].b_ExpireSet.checked && document.forms[0].date_ExpireDate.value.length < 10) {
                    alert('${carlos:forJavaScript(dateLabel)} ${carlos:forJavaScript(isRequiredMessage)}');
                    setfocus('date_ExpireDate');
                    return false;
                }
                if (document.forms[0].pinIsRequired.value == 1 || document.forms[0].b_RemoteLockSet.checked || document.forms[0].b_LocalLockSet.checked) {
                    if (document.forms[0].pin.value == "") {
                        alert('${carlos:forJavaScript(pinLabel)} ${carlos:forJavaScript(isRequiredMessage)}');
                        setfocus('pin');
                        return false;
                    }
                }
                if (document.forms[0].pin.value != "" && !validatePin(document.forms[0].pin.value)) {
                    setfocus('pin');
                    return false;
                }
                if (document.forms[0].pin.value != document.forms[0].conPin.value) {
                    alert('${carlos:forJavaScript(pinNotConfirmedMessage)}');
                    setfocus('conPin');
                    return false;
                }
                return true;
            }


	/**
	 * Handles the change event of the MFA checkbox.
	 * Shows or hides the MFA note based on the checkbox state.
	 * @param {HTMLInputElement} checkbox - The MFA checkbox element.
	 */
	function handleMfaChange(checkbox) {
		let mfaNote = document.getElementById('mfaNote');

		if (checkbox.checked) {
			mfaNote.style.display = 'inline';
		} else {
			mfaNote.style.display = 'none';
		}
	}

	function updatePinComponentsAccess(checked) {
		let pinCheckbox = document.getElementsByName('b_RemoteLockSet')
		let pinConfCheckbox = document.getElementsByName('b_LocalLockSet')
		let pinInput = document.getElementsByName('pin')
		let pinConfInput = document.getElementsByName('conPin')

		pinCheckbox[0].disabled = checked;
		pinConfCheckbox[0].disabled = checked;
		pinInput[0].disabled = checked;
		pinConfInput[0].disabled = checked;
	}

            //-->
        </script>
    </head>

    <body onLoad="setfocus('user_name')" topmargin="0" leftmargin="0" rightmargin="0">
    <center>
        <table border="0" cellspacing="0" cellpadding="0" width="100%">
            <tr bgcolor="#486ebd">
                <th align="CENTER"><font face="Helvetica" color="#FFFFFF"><fmt:message key="admin.securityaddarecord.description"/></font></th>
            </tr>
        </table>
        <form method="post" action="${pageContext.request.contextPath}/admin/SecurityAddSecurity" name="searchprovider"
              onsubmit="return onsub()">

            <table cellspacing="0" cellpadding="2" width="90%" border="0">
                <tr>
                    <td>
                        <div align="right"><label for="user_name"><fmt:message key="admin.securityrecord.formUserName"/></label>:
                        </div>
                    </td>
                    <td><input type="text" name="user_name" id="user_name" size="30" maxlength="30">
                    </td>
                </tr>
                <tr>
                    <td>
                        <div align="right"><fmt:message key="admin.securityrecord.formPassword"/>:
                        </div>
                    </td>
                    <td><input type="password" name="password" size="20" maxlength="32" autocomplete="off"> <font
                            size="-2">(<fmt:message key="admin.securityrecord.msgAtLeast"/>
                        <%=op.getProperty("password_min_length")%> <fmt:message key="admin.securityrecord.msgSymbols"/>)</font></td>
                </tr>
                <tr>
                    <td>
                        <div align="right"><fmt:message key="admin.securityrecord.formConfirm"/>:
                        </div>
                    </td>
                    <td><input type="password" name="conPassword" size="20" maxlength="32" autocomplete="off"></td>
                </tr>
                <tr>
                    <td width="50%" align="right"><fmt:message key="admin.securityrecord.formProviderNo"/>:
                    </td>
                    <td><select name="provider_no" id="provider_no">
                        <option value="">-- select one --</option>
                        <%
                            // One query for every existing login record instead of a per-provider
                            // lookup while rendering (avoids N+1 on installs with many providers).
                            Set<String> providerNosWithLogin = new HashSet<String>();
                            for (Security existingLogin : securityDao.findAllOrderBy("userName")) {
                                providerNosWithLogin.add(existingLogin.getProviderNo());
                            }

                            // Site-scoped filtering relies on providersite rows, which only exist when
                            // multisites is enabled (Add Provider writes them solely in that mode and no
                            // Flyway seed populates the table). Without the multisites gate, a standalone
                            // install where the admin holds _site_access_privacy renders an empty dropdown.
                            if (isSiteAccessPrivacy && IsPropertiesOn.isMultisitesEnable()) {
                                for (Provider p : providerSiteDao.findActiveProvidersBySharedSites(curProvider_no)) {
                                    if (!providerNosWithLogin.contains(p.getProviderNo())
                                            && targetValidator.mayAdministerProvider(loggedInInfo, p.getProviderNo())) {
                        %>
                        <option value="<carlos:encode value='<%= p.getProviderNo() %>' context="htmlAttribute"/>"><carlos:encode value='<%= p.getFormattedName() %>' context="html"/>
                        </option>
                        <%
                                }
                            }


                        } else {
                            for (Provider p : providerDao.getActiveProviders()) {
                                if (!providerNosWithLogin.contains(p.getProviderNo())
                                        && targetValidator.mayAdministerProvider(loggedInInfo, p.getProviderNo())) {
                        %>
                        <option value="<carlos:encode value='<%= p.getProviderNo() %>' context="htmlAttribute"/>"><carlos:encode value='<%= p.getFormattedName() %>' context="html"/>
                        </option>
                        <%
                                    }
                                }
                            }
                        %>
                    </select></td>
                </tr>
                <%-- No option is preselected: the administrator chooses the role explicitly,
                     and only from the roles Assign Role to Provider would let them assign. --%>
                <tr>
                    <td style="text-align: right"><label for="role_name"><fmt:message key="admin.securityrecord.formRole"/></label>:
                    </td>
                    <td><select name="role_name" id="role_name" aria-required="true">
                        <option value="">-- select one --</option>
                        <%
                            for (String roleName : new SecurityAddSecurityHelper().assignableRoleNames(pageContext)) {
                        %>
                        <option value="<carlos:encode value='<%= roleName %>' context="htmlAttribute"/>"><carlos:encode value='<%= roleName %>' context="html"/></option>
                        <%
                            }
                        %>
                    </select></td>
                </tr>
                <!-- new sec -->
                <tr>
                    <td align="right" nowrap><label for="b_ExpireSet"><fmt:message key="admin.securityrecord.formExpiryDate"/></label>:
                    </td>
                    <td><input type="checkbox" name="b_ExpireSet" id="b_ExpireSet" value="1" <%="checked" %> /> <label for="date_ExpireDate"><fmt:message key="admin.securityrecord.formDate"/></label>: <input type="text" name="date_ExpireDate"
                                                                          id="date_ExpireDate"
                                                                          value="" size="10" readonly/> <img
                            src="<%= request.getContextPath() %>/images/cal.gif"
                            id="date_ExpireDate_cal"/></td>
                </tr>
                <%
	if (MfaManager.isOscarLegacyPinEnabled()) {
                    if (op.getBooleanProperty("NEW_USER_PIN_CONTROL", "yes")) {
                %>
                <input type="hidden" name="pinIsRequired" value="0"/>
                <tr>
                    <td align="right" nowrap><fmt:message key="admin.securityrecord.formRemotePIN"/>:
                    </td>
                    <td><input type="checkbox" name="b_RemoteLockSet"
                               value="1" <%=op.getBooleanProperty("caisi", "on") ? "" : "checked" %> />
                        <fmt:message key="admin.securityrecord.formLocalPIN"/>: <input type="checkbox" name="b_LocalLockSet"
                                                                                  value="1" <%=op.getBooleanProperty("caisi", "on") ? "checked" : "" %> />
                    </td>
                </tr>
                <%
                } else {
                %>
                <input type="hidden" name="pinIsRequired" value="1"/>
                <input type="hidden" name="b_RemoteLockSet" value="1"/>
                <input type="hidden" name="b_LocalLockSet" value="1"/>
                <%
                    }
                %>
                <!-- new sec -->
                <tr>
                    <td>
                        <div align="right"><fmt:message key="admin.securityrecord.formPIN"/>:
                        </div>
                    </td>
                    <td><input type="password" name="pin" size="6" maxlength="6" autocomplete="off"/> <font
                            size="-2">(<fmt:message key="admin.securityrecord.msgAtLeast"/>
                        <%=op.getProperty("password_pin_min_length")%> <fmt:message key="admin.securityrecord.msgDigits"/>)</font>
                    </td>
                </tr>
                <tr>
                    <td>
                        <div align="right"><fmt:message key="admin.securityrecord.formConfirm"/>:
                        </div>
                    </td>
                    <td><input type="password" name="conPin" size="6" maxlength="6" autocomplete="off"/></td>
                </tr>

                <%
		}
                    if (!CarlosProperties.getInstance().getBooleanProperty("mandatory_password_reset", "false")) {
                %>
                <tr>
                    <td align="right"><fmt:message key="admin.provider.forcePasswordReset"/>:
                    </td>
                    <td>
                        <select name="forcePasswordReset">
                            <option value="1">true</option>
                            <option value="0">false</option>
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
				/>
				<fmt:message key="admin.securityAddRecord.mfa.description"/>
			</label>
		</td>
	</tr>
	<tr>
		<td></td>
		<td style="padding-left: 8px;">
			<span id="mfaNote" style="font-size: x-small; color: darkslategray; vertical-align: top; display: none"><fmt:message
					key="admin.securityAddRecord.mfa.note"/></span>
		</td>
	</tr>
	<% } %>

	<tr>
		<td colspan="2">
		<div align="center">

                            <input type="submit" name="subbutton"
                                   value='<fmt:message key="admin.securityaddarecord.btnSubmit"/>'>
                        </div>
                    </td>
                </tr>
            </table>
        </form>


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

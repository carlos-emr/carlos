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
    Stores a provider's own new password and/or PIN, posted by providerchangepassword.jsp.

    Reached only through provider/ViewProviderUpdatePassword. That gate (POST-only) has already
    refused a new password that breaks the configured password policy and a new PIN shorter than
    password_pin_min_length, so this page never sees one: the form's JavaScript check is feedback
    only. What remains here is what needs the stored record: the current password or PIN must
    match, the confirmation must match, and the new value must differ from the current one and
    from the configured number of previous passwords.
--%>
<%
    if (session.getAttribute("user") == null)
        response.sendRedirect(request.getContextPath() + "/logoutPage");
    String curUser_no = (String) session.getAttribute("user");
%>

<%@ page
        import="java.lang.*"
        errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Security" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.SecurityDao" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.managers.SecurityManager" %>
<%@ page import="io.github.carlos_emr.carlos.security.AccountAccessRevocationService" %>
<%
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
	SecurityManager securityManager = SpringUtils.getBean(SecurityManager.class);

%>
<%@ page import="io.github.carlos_emr.carlos.log.LogAction" %>
<%@ page import="io.github.carlos_emr.carlos.log.LogConst" %>

<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>

<%
    SecurityDao securityDao = SpringUtils.getBean(SecurityDao.class);
    Security signedIn = loggedInInfo == null ? null : loggedInInfo.getLoggedInSecurity();
    Security s = signedIn == null ? null : securityDao.find(signedIn.getId());
    if (s == null || !curUser_no.equals(s.getProviderNo())) {
        response.sendError(jakarta.servlet.http.HttpServletResponse.SC_FORBIDDEN);
        return;
    }
    {
        boolean pinUpdateRequired = false;
        String updatedPin = null;
        String updatedPasswordHash = null;
        String errorMsg = "";
        //check if the user will change the  PIN
        if (request.getParameter("pin") != null && request.getParameter("pin").length() > 0 &&
                request.getParameter("newpin") != null && request.getParameter("newpin").length() > 0 &&
                request.getParameter("confirmpin") != null && request.getParameter("confirmpin").length() > 0) {

            String pin = request.getParameter("pin");
            String newPin = request.getParameter("newpin");
            String confPin = request.getParameter("confirmpin");

            // PINs are stored as salted hashes, so the current PIN can only be checked through
            // SecurityManager (which still accepts not-yet-migrated legacy values), and the
            // replacement must be hashed before it is saved. A raw comparison against s.getPin()
            // would reject every correct PIN once the record has been migrated.
            if (!securityManager.validatePin(pin, s)) {
                errorMsg = "PIN Update Error: PIN doesn't match the exisitng one in the system. ";
            } else if (!newPin.equals(confPin)) {
                errorMsg = "PIN Update Error: New PIN doesn't match the Confirm PIN. ";
            } else if (securityManager.validatePin(newPin, s)) {
                errorMsg = "PIN Update Error: New PIN must be different from the existing PIN. ";
            } else {
                pinUpdateRequired = true;
                // Hash before handing it to updateOwnCredentials, which stores the value as given.
                updatedPin = securityManager.encodePin(newPin);
            }
        }

        boolean passwordUpdateRequired = false;
		 String oldPassword = request.getParameter("oldpassword");
		 String newPassword = request.getParameter("mypassword");
		 String confirmPassword = request.getParameter("confirmpassword");

        //check if the user will change the  Password
	     if (oldPassword != null && !oldPassword.isEmpty() &&
				 newPassword != null && !newPassword.isEmpty() &&
				 confirmPassword != null && !confirmPassword.isEmpty()) {

             if (securityManager.matchesPassword(oldPassword, s.getPassword()) && newPassword.equals(confirmPassword)) {
		     	if (securityManager.matchesPassword(newPassword, s.getPassword())) {
                    errorMsg = errorMsg + " Password Update Error: New Password must be different from the existing Password. ";
                } else {
		         updatedPasswordHash = securityManager.encodePassword(newPassword);
                    passwordUpdateRequired = true;
                }
            } else {
		       errorMsg = errorMsg + " Password Update Error: Password doesn't match the existing one in the system. ";
            }
        }

        //Persist it if one of them has gone thru.
        if (passwordUpdateRequired || pinUpdateRequired) {

           	 if(securityManager.checkPasswordAgainstPrevious(newPassword, s.getProviderNo())) {
                passwordUpdateRequired = false;
                pinUpdateRequired = false;
                errorMsg = errorMsg + " Password Update Error: Password cannot be one of your previous records";
            } else {
                boolean saved = SpringUtils.getBean(AccountAccessRevocationService.class)
                        .updateOwnCredentials(loggedInInfo, s, updatedPasswordHash, updatedPin, request);
                if (saved) {
                    LogAction.addLog(curUser_no, LogConst.UPDATE, "Password/PIN update.", "", request.getRemoteAddr());
                } else {
                    passwordUpdateRequired = false;
                    pinUpdateRequired = false;
                    errorMsg += " Login credentials changed. Please retry.";
                }
            }
        }


        //In case of the error for any reason go back.
        if (!errorMsg.isEmpty()) {
            if (passwordUpdateRequired) {
                errorMsg = "Password Update Sucsessful However, " + errorMsg;
            }
            if (pinUpdateRequired) {
                errorMsg = "PIN Update Sucsessfull However, " + errorMsg;
            }
            response.sendRedirect(request.getContextPath() + "/provider/ViewProviderChangePassword?errormsg=" + SafeEncode.forUriComponent(errorMsg));
        }

        out.println("<script language='javascript'>self.close();</script>");

    }
%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key='provider.updatePassword.title'/></title>
    <script language='javascript'>self.close();</script>
</head>
<body>
<h3><fmt:message key='provider.updatePassword.msgSaved'/></h3>
<br/>
<input type="button" value="<fmt:message key='provider.updatePassword.btnClose'/>" onClick="self.close();"/>
</body>
<body>

</body>
</html>

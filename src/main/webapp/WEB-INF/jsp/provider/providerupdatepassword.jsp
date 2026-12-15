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
    if (session.getAttribute("user") == null) {
        response.sendRedirect(request.getContextPath() + "/logoutPage");
        return;
    }
    String curUser_no = (String) session.getAttribute("user");
%>

<%@ page
        import="java.lang.*"
        errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@ page import="io.github.carlos_emr.carlos.security.SelfServiceCredentialService" %>
<%@ page import="io.github.carlos_emr.carlos.log.LogAction" %>
<%@ page import="io.github.carlos_emr.carlos.log.LogConst" %>

<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>

<%
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    if (loggedInInfo == null || !curUser_no.equals(loggedInInfo.getLoggedInProviderNo())) {
        response.sendError(jakarta.servlet.http.HttpServletResponse.SC_FORBIDDEN);
        return;
    }
    if (!SpringUtils.getBean(SelfServiceCredentialService.class).change(loggedInInfo, request)) {
        response.sendRedirect(request.getContextPath() + "/provider/ViewProviderChangePassword?errormsg="
                + SafeEncode.forUriComponent("Credentials unchanged. Check the current values, confirmation and password policy. "
                        + "After repeated failed checks, wait five minutes before trying again."));
        return;
    }
    LogAction.addLog(curUser_no, LogConst.UPDATE, "Password/PIN update.", "", request.getRemoteAddr());
    out.println("<script>self.close();</script>");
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

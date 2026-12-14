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
<%
    if (session.getAttribute("user") == null) response.sendRedirect(request.getContextPath() + "/logoutPage");
%>
<%@ page
        import="io.github.carlos_emr.carlos.appt.*"
        errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ page import="io.github.carlos_emr.carlos.appt.ApptUtil" %>
<%@ page import="io.github.carlos_emr.carlos.appt.AppointmentClipboardValidationException" %>
<%@ page import="io.github.carlos_emr.carlos.appt.location.AppointmentLocationUnavailableException" %>
<%@ page import="io.github.carlos_emr.carlos.utility.ErrorPageMessage" %>
<%
    try {
        ApptUtil.copyAppointmentIntoSession(request);
    } catch (AppointmentClipboardValidationException e) {
        ErrorPageMessage.sendError(request, response, jakarta.servlet.http.HttpServletResponse.SC_CONFLICT,
                AppointmentClipboardValidationException.MESSAGE_KEY);
        return;
    } catch (AppointmentLocationUnavailableException e) {
        ErrorPageMessage.sendError(request, response, jakarta.servlet.http.HttpServletResponse.SC_CONFLICT,
                AppointmentLocationUnavailableException.MESSAGE_KEY);
        return;
    } catch (IllegalArgumentException e) {
        // Resolve before writing the success page; an unavailable selection leaves the clipboard alone.
        ErrorPageMessage.sendError(request, response, jakarta.servlet.http.HttpServletResponse.SC_CONFLICT,
                "appointment.clipboard.sourceUnavailable");
        return;
    }
%>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    </head>

    <body>
    <center>
        <table border="0" cellspacing="0" cellpadding="0" width="90%">
            <tr bgcolor="#486ebd">
                <th align="CENTER"><font face="Helvetica" color="#FFFFFF">
                    <fmt:message key="appointment.appointmentupdatearecord.msgMainLabel"/></font></th>
            </tr>
        </table>
        <%
            if (true) {
        %>
        <p>
        <h1><fmt:message key="appointment.appointmentupdatearecord.msgUpdateSuccess"/></h1>
        </p>
        <script LANGUAGE="JavaScript">
            localStorage.setItem('copyPaste', '1');
            try { self.opener.refresh(); } catch (e) { /* opener may be closed or cross-origin */ }
            self.close();
        </script>
        <%
        } else {
        %>
        <p>
        <h1><fmt:message key="appointment.appointmentupdatearecord.msgUpdateFailure"/></h1>
        </p>
        <%
            }
        %>
        <p></p>
        <hr width="90%"/>
        <form>
            <input type="button" value="<fmt:message key="global.btnClose"/>" onClick="closeit()">
        </form>
    </center>
    </body>
</html>

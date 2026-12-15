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
    Hand off a BC remittance upload for processing after the billing write check.
    DocumentTeleplanReportUploadServlet supplies the request-scoped documentBean.
    Pass its stored basename to ProcessRemittance in the filename request attribute.
    This page accepts no filename URL parameter.
    @since 2026.08
--%>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin.billing" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin.billing");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>
<jsp:useBean id="documentBean" class="io.github.carlos_emr.DocumentBean" scope="request"/>
<%-- ProcessRemittance checks billing write access and parses the upload once, including C12-only files. --%>
<%
    String filename = documentBean.getFilename();
    String forwardPage = "/billing/CA/BC/ProcessRemittance";
    request.setAttribute("filename", filename);
%>
<jsp:forward page="<%=forwardPage%>"/>

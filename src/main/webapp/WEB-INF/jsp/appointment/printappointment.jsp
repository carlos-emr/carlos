<%--

    Copyright (c) 2012- Centre de Medecine Integree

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

    This software was written for
    Centre de Medecine Integree, Saint-Laurent, Quebec, Canada to be provided
    as part of the OSCAR McMaster EMR System


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>

<%@ page import="io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.UserProperty" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@ page import="io.github.carlos_emr.carlos.util.StringUtils" %>
<%
    if (session.getAttribute("userrole") == null) {
        response.sendRedirect(request.getContextPath() + "/logoutPage");
    }
    String curUser_no = (String) session.getAttribute("user");
    UserPropertyDAO propertyDao = (UserPropertyDAO) SpringUtils.getBean(UserPropertyDAO.class);
    String defaultPrinterNameAppointmentReceipt = "";
    boolean silentPrintAppointmentReceipt = false;
    UserProperty prop = null;
    prop = propertyDao.getProp(curUser_no, UserProperty.DEFAULT_PRINTER_APPOINTMENT_RECEIPT);
    if (prop != null) {
        defaultPrinterNameAppointmentReceipt = StringUtils.noNull(prop.getValue());
    }
    prop = propertyDao.getProp(curUser_no, UserProperty.DEFAULT_PRINTER_APPOINTMENT_RECEIPT_SILENT_PRINT);
    if (prop != null) {
        if ("yes".equalsIgnoreCase(prop.getValue())) {
            silentPrintAppointmentReceipt = true;
        }
    }
%>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="report.appointmentReceipt.title"/></title>
    </head>
    <body>
    <% if (!defaultPrinterNameAppointmentReceipt.isEmpty()) {
        if (silentPrintAppointmentReceipt == true) {%>
    <fmt:message key="report.appointmentReceipt.SilentlyPrintToDefaultPrinter"/>
    <%} else {%>
    <fmt:message key="report.appointmentReceipt.DefaultPrinter"/>
    <%}%>
    <carlos:encode value='<%= defaultPrinterNameAppointmentReceipt %>' context="html"/>
    <%}%>
    <br>
    <p><a id="appointmentReceiptPdf"
          href="printAppointmentReceiptAction?appointment_no=<carlos:encode value='<%= StringUtils.noNull(request.getParameter("appointment_no")) %>' context="uriComponent"/>"><fmt:message key="report.appointmentReceipt.title"/> (PDF)</a></p>
    <%-- The packaged CSP intentionally blocks object/embed. A same-origin frame
         allows the browser's PDF viewer without weakening that policy. --%>
    <iframe id="apptpdf" title="<fmt:message key="report.appointmentReceipt.title"/>"
            src="printAppointmentReceiptAction?appointment_no=<carlos:encode value='<%= StringUtils.noNull(request.getParameter("appointment_no")) %>' context="uriComponent"/>"
            style="width: 100%; height: 80vh; min-height: 240px; border: 0;"></iframe>
    </body>
</html>

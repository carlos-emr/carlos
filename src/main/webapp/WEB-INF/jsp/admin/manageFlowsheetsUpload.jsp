<%--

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
<!DOCTYPE HTML PUBLIC "-//W3C//DTD HTML 4.01 Transitional//EN"
"http://www.w3.org/TR/html4/loose.dtd">
<%-- Handles multipart flowsheet XML upload, then redirects to the flowsheet list. --%>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>"
                   objectName="_admin,_admin.misc,_admin.flowsheet" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin&type=_admin.misc&type=_admin.flowsheet");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
    if (!"POST".equalsIgnoreCase(request.getMethod())) {
        response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
        return;
    }
%>


<%@ page import="java.util.*" %>


<%@ page import="java.io.InputStream" %>
<%@ page import="java.nio.charset.StandardCharsets" %>
<%@ page import="io.github.carlos_emr.carlos.utility.MiscUtils" %>
<%@ page import="io.github.carlos_emr.carlos.admin.web.ManageFlowsheetsUpload2Action" %>
<%@ page import="jakarta.servlet.http.Part" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig" %>
<%@ page import="io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet" %>
<%@ page import="io.github.carlos_emr.carlos.commn.model.Flowsheet" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.FlowsheetDao" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>

<%
    String contentType = request.getContentType();
    boolean isMultipart = contentType != null && contentType.toLowerCase().startsWith("multipart/");

    if (isMultipart) {
        try {
            Collection<Part> parts = request.getParts();
            for (Part part : parts) {
                if (part.getSubmittedFileName() != null) {
                    String contents;
                    try (InputStream is = part.getInputStream()) {
                        contents = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                    }

                    MeasurementTemplateFlowSheetConfig registry = MeasurementTemplateFlowSheetConfig.getInstance();
                    MeasurementFlowSheet fs = registry.validateFlowsheet(contents);
                    if (fs != null) {
                        Flowsheet f = new Flowsheet();
                        f.setContent(contents);
                        f.setCreatedDate(new java.util.Date());
                        f.setEnabled(true);
                        f.setExternal(false);
                        f.setName(fs.getName());

                        FlowsheetDao flowsheetDao = (FlowsheetDao) SpringUtils.getBean(FlowsheetDao.class);
                        flowsheetDao.persist(f);
                        ManageFlowsheetsUpload2Action.refreshAfterUpload(registry, session);
                    }
                }
            }
        } catch (Exception e) {
            MiscUtils.getLogger().error("Failed to upload flowsheet definition", e);
            // Do not put e.getMessage() on screen. This page is also the "input" result for a
            // multipart rejection, where it re-reads an already-consumed request body and the
            // exception text is a raw container parse message -- internal detail the operator
            // cannot act on. The stack trace is in the log above, which is where it belongs.
            session.setAttribute("flashError",
                    "Flowsheet upload failed. The file was not accepted; see the server log for details.");
        }
    }

    response.sendRedirect(request.getContextPath() + "/admin/ManageFlowsheets");
%>

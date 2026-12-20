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
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_report,_admin.reporting" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_report&type=_admin.reporting");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%@page contentType="text/csv; charset=UTF-8" pageEncoding="UTF-8" trimDirectiveWhitespaces="true" %>
<%@page
        import="java.util.*, io.github.carlos_emr.carlos.report.ClinicalReports.*" %>
<%@ page import="io.github.carlos_emr.carlos.report.ClinicalReports.ReportEvaluator" %>
<%@ page import="java.nio.charset.StandardCharsets, org.springframework.http.ContentDisposition" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpreadsheetCsv" %>
<%


    List<ReportEvaluator> reports = (List<ReportEvaluator>) session.getAttribute("ClinicalReports");
    String key = request.getParameter("key");

    if (key != null || request.getParameter("id") != null) {
        ReportEvaluator report = reports == null || key == null ? null : reports.stream()
                .filter(item -> key.equals(item.getKey())).findFirst().orElse(null);
        if (report == null) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            response.setContentType("text/plain; charset=UTF-8");
            %>This report is no longer available.<%
            return;
        }
        String filename = report.getName().replace("/", "---").replace(" ", "_");
        response.setHeader("Content-Disposition", ContentDisposition.attachment()
                .filename(filename + ".csv", StandardCharsets.UTF_8).build().toString());
        out.write(report.getCSV());
    } else if (reports != null) {
        response.setHeader("Content-Disposition", ContentDisposition.attachment().filename("report.csv").build().toString());
        for (ReportEvaluator report : reports) {
            String filename = report.getName().replace("/", "---").replace(" ", "_");
            String reportNameCell = SpreadsheetCsv.sanitizeCell(filename);
            out.write("\"" + reportNameCell.replace("\"", "\"\"") + "\"," + report.getCSV() + '\n');
        }
    } else {
        response.setHeader("Content-Disposition", ContentDisposition.attachment().filename("error.csv").build().toString());
        out.write("ERROR:No report found.");
    }

%>

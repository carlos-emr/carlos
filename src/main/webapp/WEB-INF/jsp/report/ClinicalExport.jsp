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
<%@ page trimDirectiveWhitespaces="true" %>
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

<%@page import="io.github.carlos_emr.carlos.utility.ContentDispositionHeader,io.github.carlos_emr.carlos.utility.LoggedInInfo,io.github.carlos_emr.carlos.utility.MiscUtils" %>
<%@page import="io.github.carlos_emr.carlos.report.SpreadsheetExport,io.github.carlos_emr.carlos.report.export.ScopedExportDrafts,org.apache.commons.csv.CSVFormat,org.apache.commons.csv.CSVParser,org.apache.commons.csv.CSVRecord,java.io.StringReader,java.util.List" %>
<%
    String exportToken = request.getParameter(ScopedExportDrafts.TOKEN_PARAMETER);
    if (!ScopedExportDrafts.isValidTokenFormat(exportToken)) {
        response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Missing or invalid export token");
        return;
    }
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    String providerNo = loggedInInfo != null ? loggedInInfo.getLoggedInProviderNo() : (String) session.getAttribute("user");
    String csv = ScopedExportDrafts.getClinicalCsv(session, providerNo, exportToken).orElse(null);
    if (csv == null) {
        response.sendError(HttpServletResponse.SC_GONE, "Report export has expired; please run the report again");
        return;
    }

    String action = request.getParameter("getCSV");
    if (action != null) {
        response.setContentType("text/csv; charset=UTF-8");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Content-Disposition", ContentDispositionHeader.attachment("oscarReport.csv", "oscarReport.csv"));
        try {
            response.getWriter().write(csv);
            return;
        } catch (Exception ioe) {
            MiscUtils.getLogger().error("Error", ioe);
            return;
        }
    }
    action = request.getParameter("getXLS");
    if (action != null) {
        // Parse CSV using Apache Commons CSV
        String[][] data;
        try (CSVParser parser = CSVParser.parse(new StringReader(csv), CSVFormat.DEFAULT)) {
            List<CSVRecord> records = parser.getRecords();
            data = new String[records.size()][];
            for (int i = 0; i < records.size(); i++) {
                CSVRecord record = records.get(i);
                data[i] = new String[record.size()];
                for (int j = 0; j < record.size(); j++) {
                    String cell = record.get(j);
                    // ClinicalReports.jsp guards every CSV cell with SpreadsheetCsv.sanitizeCell, which
                    // prefixes formula-like text with one tab (issue #5846). An unguarded cell never
                    // starts with a tab, so dropping that one tab restores the original text. The XLSX
                    // writer stores strings as strings, so no guard is needed here.
                    data[i][j] = cell.startsWith("\t") ? cell.substring(1) : cell;
                }
            }
        }

        Object[][] cells = new Object[data.length][];
        for (int x = 0; x < data.length; x++) {
            cells[x] = new Object[data[x].length];
            for (int y = 0; y < data[x].length; y++) {
                try {
                    double number = Double.parseDouble(data[x][y]);
                    cells[x][y] = Double.isFinite(number) ? number : data[x][y];
                } catch (NumberFormatException invalid) {
                    cells[x][y] = data[x][y];
                }
            }
        }
        try {
            // The attachment headers are set together, only once the workbook is about to be
            // written: a CSV parse failure above must not leave a download disposition on the
            // error page. SpreadsheetExport flushes only a complete workbook, so the failure
            // branch below can still replace an uncommitted response with a 500.
            response.setContentType(SpreadsheetExport.CONTENT_TYPE);
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setHeader("Cache-Control", "no-store");
            response.setHeader("Content-Disposition", ContentDispositionHeader.attachment("oscarReport.xlsx", "oscarReport.xlsx"));
            SpreadsheetExport.write(response.getOutputStream(), cells);
            return;
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
            if (!response.isCommitted()) {
                response.resetBuffer();
                response.setHeader("Content-Disposition", null);
                response.setContentType("text/plain;charset=UTF-8");
                response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            }
        }

    }


%>

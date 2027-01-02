<%--

    Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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

    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%@ page import="io.github.carlos_emr.carlos.utility.ScreenInput" %>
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

<%
    String reportId = request.getParameter("id");
    if (ScreenInput.positiveId(reportId) == null) {
        ScreenInput.badRequest(response, out, "A positive report id is required.");
        return;
    }
    if (request.getParameter("submit") != null && request.getParameter("submit").equals("Report in CSV")) {
        if (true) {
            out.clearBuffer();
            // This JSP lives below WEB-INF; use the registered servlet name so relocation and
            // the Struts URL mapper cannot turn the authenticated CSV export into a 404.
            request.getServletContext().getNamedDispatcher("reportDownload").forward(request, response);
            return;
        }
    }
%>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp"
         import="java.util.*, io.github.carlos_emr.carlos.report.data.*" %>
<%@ page import="io.github.carlos_emr.carlos.report.pageUtil.*" %>

<%@ page import="io.github.carlos_emr.carlos.report.data.RptReportConfigData" %>
<%@ page import="io.github.carlos_emr.carlos.report.data.RptReportCreator" %>
<%@ page import="io.github.carlos_emr.carlos.report.data.RptReportItem" %>
<%@ page import="io.github.carlos_emr.carlos.report.pageUtil.RptFormQuery" %>
<%@ page import="io.github.carlos_emr.carlos.report.data.ParameterizedSql" %>
<%@ page import="java.util.ResourceBundle, io.github.carlos_emr.carlos.utility.LocaleUtils" %>
<%
    String VALUE = "value_";
    String DATE_FORMAT = "dateFormat_";
    String SAVE_AS = "default";
// get form name
    String reportName = (new RptReportItem()).getReportName(reportId);
    if (reportName == null) {
        ScreenInput.badRequest(response, out, "Select an existing report.");
        return;
    }
    ResourceBundle bundle = LocaleUtils.getBundle(request.getLocale());

    // Security note (CodeQL java/Sqli #6469 false positive):
    // getQueryStr() returns a ParameterizedSql with '?' bind placeholders for all WHERE
    // values. Table names are validated by RptFormQuery.validateTableName() against a
    // strict SQL-identifier regex. The query is executed with psql.getParamsArray() as
    // bind parameters — no user input is concatenated into the SQL string.
    RptFormQuery formQuery = new RptFormQuery();
    Vector vecFieldCaption = new Vector();
    Vector vecFieldValue;
    try {
        // One database session for the report's column, record number and row queries.
        vecFieldValue = io.github.carlos_emr.carlos.utility.ReportRun.call(() -> {
            ParameterizedSql psql = formQuery.getQueryStr(reportId, request);
            vecFieldCaption.addAll(new RptReportConfigData().getAllFieldNameValue(SAVE_AS, reportId)[1]);
            return new RptReportCreator().query(psql.getSql(), vecFieldCaption, psql.getParamsArray());
        });
    } catch (Exception reportFailure) {
        // The report still fails through the error page. When a configured_report.* limit stopped it,
        // that page names the limit, so the user can narrow the report or ask for the limit to be raised.
        io.github.carlos_emr.carlos.report.data.ReportLimitNotice.publish(request, reportFailure);
        throw reportFailure;
    }

%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ page import="io.github.carlos_emr.carlos.utility.TableSortValues" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>

<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title><fmt:message key="report.reportList.title"/></title>
        <LINK REL="StyleSheet" HREF="<%= request.getContextPath() %>/web.css" TYPE="text/css">
        <script language="JavaScript">

            <!--
            function setfocus() {
                this.focus();
                //document.forms[0].service_code.focus();
            }

            function onDelete() {
                ret = confirm("<fmt:message key='report.reportList.confirmDelete'/>");
                return ret;
            }

            function onRestore() {
                ret = confirm("<fmt:message key='report.reportList.confirmRestore'/>");
                return ret;
            }

            function onAdd() {
                if (document.baseurl.name.value.length < 2) {
                    alert("<fmt:message key='report.reportList.validName'/>");
                    return false;
                } else {
                    return true;
                }
            }

            function goPage(id) {
                self.location.href = "<%= request.getContextPath() %>/report/ViewReportFilter?id=" + id;
            }

            //-->

        </script>
        <%@ include file="/WEB-INF/jsp/common/carlosTableAssets.jspf" %>
    </head>
    <body bgcolor="ivory" onLoad="setfocus()" topmargin="0" leftmargin="0"
    rightmargin="0">
    <table BORDER="0" CELLPADDING="0" CELLSPACING="0" WIDTH="100%">
        <tr>
            <td align="left">&nbsp;</td>
        </tr>
    </table>

    <center>
        <table BORDER="1" CELLPADDING="0" CELLSPACING="0" WIDTH="80%">
            <tr BGCOLOR="#CCFFFF">
                <th><carlos:encode value='<%= reportName %>' context="html"/>
                </th>
            </tr>
        </table>
    </center>
    <table BORDER="0" CELLPADDING="0" CELLSPACING="0" WIDTH="100%">
        <tr BGCOLOR="#CCCCFF">
            <td></td>
            <td width="10%" align="right" nowrap><a
                    href="<%= request.getContextPath() %>/report/ViewReportFilter?id=<carlos:encode value='<%= reportId %>' context="uriComponent"/>"><fmt:message key="report.reportList.backToFilter"/></a></td>
        </tr>
    </table>


    <hr>
    <table BORDER="0" CELLPADDING="1" CELLSPACING="1" WIDTH="100%"
           data-carlos-table class="carlos-sort-arrows tabular_list">
        <thead>
        <tr BGCOLOR="#66CCCC">
            <% for (int i = 0; i < vecFieldCaption.size(); i++) { %>
            <th scope="col"><span data-table-sort><carlos:encode value='<%= (String) vecFieldCaption.get(i) %>' context="html"/></span></th>
            <% } %>
        </tr>
        </thead>
        <tbody>
        <% for (int i = 0; i < vecFieldValue.size(); i++) {
            String color = i % 2 == 0 ? "#EEEEFF" : "#DDDDFF";
            Properties prop = (Properties) vecFieldValue.get(i);
        %>
        <tr BGCOLOR="<%=color%>">
            <% for (int j = 0; j < vecFieldCaption.size(); j++) {
                String cell = prop.getProperty((String) vecFieldCaption.get(j), "");
                TableSortValues.Key sortKey = TableSortValues.reportKey(cell);
            %>
            <td data-sort-type="<carlos:encode value='<%= sortKey.type() %>' context="htmlAttribute"/>"
                data-sort-value="<carlos:encode value='<%= sortKey.value() %>' context="htmlAttribute"/>"><carlos:encode value='<%= cell %>' context="html"/>&nbsp;</td>
            <% } %>
        </tr>
        <% } %>
        </tbody>
    </table>

    </body>
</html>

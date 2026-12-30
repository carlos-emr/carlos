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

<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp"
         import="java.util.*, io.github.carlos_emr.carlos.report.data.*" %>


<%@ page import="io.github.carlos_emr.carlos.report.data.RptReportItem" %>
<%@ page import="io.github.carlos_emr.carlos.report.data.RptTableFieldNameCaption" %>

<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%
    String reportId = request.getParameter("id") != null ? request.getParameter("id") : "0";
    ResourceBundle bundle = io.github.carlos_emr.carlos.utility.LocaleUtils.getBundle(request.getLocale());
    String submitAdd = bundle.getString("global.btnAdd");
    String submitUpdate = bundle.getString("report.reportFormCaption.button.update");
    String tableName = request.getParameter("tableName") != null ? request.getParameter("tableName") : "";
    String formTableName = request.getParameter("formTableName") != null ? request.getParameter("formTableName") : tableName;
    String configTableName = request.getParameter("configTableName") != null ? request.getParameter("configTableName") : formTableName;

// get form name
    String reportName = (new RptReportItem()).getReportName(reportId);

// get form parameters
    RptTableFieldNameCaption tableObj = new RptTableFieldNameCaption();

    // Writes are handled exclusively in POST-only ReportFormCaptionController (#6628).

// get display data
    Vector vecTableField = new Vector();
    vecTableField = tableObj.getTableNameCaption(tableName);
%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<%@ taglib uri="carlos" prefix="carlos" %>

<fmt:setBundle basename="oscarResources"/>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title><fmt:message key="report.reportFormCaption.title"/></title>
        <LINK REL="StyleSheet" HREF="<%= request.getContextPath() %>/web.css" TYPE="text/css">
        <script language="JavaScript">

            <!--
            function setfocus() {
                this.focus();
                //document.forms[0].service_code.focus();
            }

            function onDelete() {
                ret = confirm("<%= bundle.getString("report.reportList.confirmDelete") %>");
                return ret;
            }

            function onRestore() {
                ret = confirm("<%= bundle.getString("report.reportList.confirmRestore") %>");
                return ret;
            }

            function goCaption() {
                //self.location.href = "<%= request.getContextPath() %>/report/ViewReportFormCaption?id=<carlos:encode value='<%= reportId %>' context="uriComponent"/>&tableName=<carlos:encode value='<%= tableName %>' context="uriComponent"/>";
            }

            function goPage(id) {
                self.location.href = "<%= request.getContextPath() %>/report/ViewReportFilter?id=" + id;
            }

            //-->

        </script>
    </head>
    <body bgcolor="ivory" onLoad="setfocus()" topmargin="0" leftmargin="0"
          rightmargin="0">
    <center></center>
    <table BORDER="0" CELLPADDING="0" CELLSPACING="0" WIDTH="100%">
        <tr BGCOLOR="#CCCCFF">
            <td><carlos:encode value='<%= reportName %>' context="html"/> <fmt:message key="report.reportFormCaption.heading"/></td>
            <td width="10%" align="right" nowrap>
                <% if ("demographic".equals(tableName)) {%> <a
                    href="<%= request.getContextPath() %>/report/ViewReportFormDemoConfig?id=<carlos:encode value='<%= reportId %>' context="uriComponent"/>&tableName=<carlos:encode value='<%= tableName %>' context="uriComponent"/>&formTableName=<carlos:encode value='<%= formTableName %>' context="uriComponent"/>&configTableName=<carlos:encode value='<%= configTableName %>' context="uriComponent"/>"><fmt:message key="report.reportFormCaption.backToConfiguration"/></a> <% } else {%> <a
                    href="<%= request.getContextPath() %>/report/ViewReportFormConfig?id=<carlos:encode value='<%= reportId %>' context="uriComponent"/>&tableName=<carlos:encode value='<%= tableName %>' context="uriComponent"/>"><fmt:message key="report.reportFormCaption.backToConfiguration"/></a> <% }%>
            </td>
        </tr>
    </table>

    <table width="100%" border="0" cellspacing="2" cellpadding="2">
        <tr>
            <td width="70%">

                <table width="100%" border="0" cellspacing="1" cellpadding="2">
                    <%
                        for (int i = 0; i < vecTableField.size(); i++) {
                            String color = i % 2 == 0 ? "#EEEEFF" : "";
                            String captionName = (String) vecTableField.get(i);
                            String[] strTemp = captionName.split("\\|");
            String fieldName = "";
            String fieldCaption = "";
            String action = submitAdd;
            if (strTemp.length > 1) {
                fieldName = SafeEncode.forHtml(strTemp[1]);
                fieldCaption = SafeEncode.forHtmlAttribute(strTemp[0].trim());
            }
            if (fieldCaption.length() > 1) {
                color = "gold";
                action = submitUpdate;
            }
                    %>
                    <form method="post" name="baseurl<%=i%>"
                          action="<%= request.getContextPath() %>/report/ViewReportFormCaption">
                        <tr bgcolor="<%=color%>">
                            <td width="50%"><input type="text" name="caption"
                                                   value="<%=fieldCaption%>" size="36"/></td>
                            <td width="30%" nowrap><%=fieldName%>
                            </td>
                            <td align="center"><input type="submit" name="submit"
                                                      value="<%=action%>"/></td>
                            <input type="hidden" name="name" value="<%=fieldName%>">
                            <input type="hidden" name="id" value="<carlos:encode value='<%= reportId %>' context="htmlAttribute"/>">
                            <input type="hidden" name="tableName" value="<carlos:encode value='<%= tableName %>' context="htmlAttribute"/>">
                            <input type="hidden" name="formTableName" value="<carlos:encode value='<%= formTableName %>' context="htmlAttribute"/>">
                            <input type="hidden" name="configTableName"
                                   value="<carlos:encode value='<%= configTableName %>' context="htmlAttribute"/>">
                        </tr>
                    </form>
                    <% } %>
                </table>
            </td>
            <td></td>
        </tr>
    </table>


    </body>
</html>

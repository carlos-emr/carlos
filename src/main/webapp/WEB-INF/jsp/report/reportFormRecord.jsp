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
<%@ page import="java.util.ResourceBundle, io.github.carlos_emr.carlos.utility.LocaleUtils" %>
<%
    // Writes are handled exclusively in POST-only ReportFormRecordController (#6628).
    boolean bDeletedList = "true".equals(request.getParameter("undelete"));
    ResourceBundle bundle = LocaleUtils.getBundle(request.getLocale());
    Object rawActionMsg = request.getAttribute("reportFormRecordMsg");
    String actionMsg = rawActionMsg instanceof String ? (String) rawActionMsg : "";
    String msg = actionMsg.isEmpty() ? bundle.getString("report.reportList.title") : actionMsg;
    Properties prop = new Properties();
    RptReportItem reportItem = new RptReportItem();

    // search the list
    int n = bDeletedList ? 0 : 1;
    Vector vec = reportItem.getNameList(n);
%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>

<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title><%=bDeletedList ? bundle.getString("report.reportList.deleted") + " " : ""%><%=bundle.getString("report.reportList.title")%></title>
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
                <th><carlos:encode value='<%= msg %>' context="html"/>
                </th>
            </tr>
        </table>
    </center>
    <table BORDER="0" CELLPADDING="0" CELLSPACING="0" WIDTH="100%">
        <tr BGCOLOR="#CCCCFF">
            <td align="right"><% if (bDeletedList) { %><a href="<%= request.getContextPath() %>/report/ViewReportFormRecord"><fmt:message key="report.reportList.linkReportList"/></a><% } else { %><a href="<%= request.getContextPath() %>/report/ViewReportFormRecord?undelete=true"><fmt:message key="report.reportList.linkDeletedReportList"/></a><% } %>
            </td>
        </tr>
    </table>
    <table width="100%" border="0" cellspacing="2" cellpadding="2">
        <% for (int i = 0; i < vec.size(); i++) {
            String color = i % 2 == 0 ? "#EEEEFF" : "";
            prop = (Properties) vec.get(i);
            String itemId = prop.getProperty("id");
            String reportLabel = prop.getProperty(itemId);
        %>
        <form method="post" name="baseurl<%=i+1%>"
              action="<%= request.getContextPath() %>/report/ViewReportFormRecord">
            <tr bgcolor="<%=color%>">
                <td align="right"><b><%=i + 1%>
                </b></td>
                <td
                        onMouseOver="this.style.cursor='hand';this.style.backgroundColor='pink';"
                        onMouseout="this.style.backgroundColor='<%=color%>';"
                        onClick="goPage('<carlos:encode value='<%= itemId %>' context="javaScriptAttribute"/>')"><carlos:encode value='<%= reportLabel %>' context="html"/>
                </td>
                <td width="5%" align="right"><input type="hidden" name="id"
                                                    value="<carlos:encode value='<%= itemId %>' context="htmlAttribute"/>"> <% if (!bDeletedList) { %> <input
                        type="submit" name="submit" value="<fmt:message key='report.reportList.btnDelete'/>"
                        onclick="javascript:return onDelete();"> <% } else { %> <input
                        type="submit" name="submit" value="<fmt:message key='report.reportList.btnRestore'/>"
                        onclick="javascript:return onRestore();"> <% } %>
                </td>
            </tr>
        </form>
        <% } %>
    </table>

    <hr>
    <table width="60%" border="0" cellspacing="2" cellpadding="2">
        <tr>
            <td><fmt:message key="report.reportList.addNewReport"/></td>
        </tr>
        <tr>
            <td align="center">
                <form method="post" name="baseurl" action="<%= request.getContextPath() %>/report/ViewReportFormRecord">
                    <input type="text" name="name" value="" size="60"/> <input
                        type="submit" name="submit" value="<fmt:message key='report.reportList.btnAdd'/>"
                        onclick="javascript:return onAdd();"/></form>
            </td>
        </tr>
    </table>

    </body>
</html>

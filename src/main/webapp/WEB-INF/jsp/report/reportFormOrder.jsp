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


<%@ page import="io.github.carlos_emr.carlos.report.data.RptReportConfigData" %>
<%@ page import="io.github.carlos_emr.carlos.report.data.RptReportItem" %>

<%@ page import="java.util.ResourceBundle, io.github.carlos_emr.carlos.utility.LocaleUtils" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<%
    String reportId = request.getParameter("id") != null ? request.getParameter("id") : "0";
    String tableName = request.getParameter("tableName") != null ? request.getParameter("tableName") : "";
    String formTableName = request.getParameter("formTableName") != null ? request.getParameter("formTableName") : tableName;
    String configTableName = request.getParameter("configTableName") != null ? request.getParameter("configTableName") : formTableName;
    String SAVE_AS = request.getParameter("save") != null ? request.getParameter("save") : "default";
    ResourceBundle bundle = LocaleUtils.getBundle(request.getLocale());

// get form name
    String reportName = (new RptReportItem()).getReportName(reportId);

// get form parameters
    RptReportConfigData tableObj = new RptReportConfigData();

    // Writes are handled exclusively in POST-only ReportFormOrderController (#6628).
    String submitMoveHere = bundle.getString("report.reportFormOrder.button.moveHere");
    // get display data
    Vector vecConfigObj = tableObj.getConfigObj(SAVE_AS, reportId);
%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<%@ taglib uri="carlos" prefix="carlos" %>

<fmt:setBundle basename="oscarResources"/>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title><fmt:message key="report.reportFormOrder.title"/></title>
        <LINK REL="StyleSheet" HREF="<%= request.getContextPath() %>/web.css" TYPE="text/css">
        <script language="JavaScript">

            <!--
            var n = 0;

            function setfocus() {
                this.focus();
                //document.forms[0].service_code.focus();
            }

            function onButMove(pos, target) {
                document.forms[0].position.value = pos;
                document.forms[0].target.value = target;
            }

            function checkscript() {
                if (n != 1) {
                    // something is wrong
                    alert('<fmt:message key="report.reportFormOrder.alertOneSelection"/>');
                    return false;
                }
                return true;
            }

            function onCheckbox(param, num) {
                var oTR = param.parentNode.parentNode;
                if (param.checked) {
                    n++;
                    if (n > 1) {
                        alert("<fmt:message key='report.reportFormOrder.alertMoreThanOneSelection'/>");
                        n--;
                        param.checked = false;
                    } else {
                        oTR.className = 'trSelected';
                    }
                } else {
                    n--;
                    oTR.className = num % 2 == 0 ? 'trOdd' : 'trEven';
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
    <center></center>
    <table BORDER="0" CELLPADDING="0" CELLSPACING="0" WIDTH="100%">
        <tr BGCOLOR="#CCCCFF">
            <td><carlos:encode value='<%= reportName %>' context="html"/> <fmt:message key="report.reportFormOrder.heading"/></td>
            <td width="10%" align="right" nowrap><a
                    href="<%= request.getContextPath() %>/report/ViewReportFormConfig?id=<carlos:encode value='<%= reportId %>' context="uriComponent"/>&tableName=<carlos:encode value='<%= tableName %>' context="uriComponent"/>"><fmt:message key="report.reportFormOrder.backToConfiguration"/></a></td>
        </tr>
    </table>

    <table width="100%" border="0" cellspacing="2" cellpadding="2">
        <tr>
            <td width="70%">

                <table width="100%" border="0" cellspacing="1" cellpadding="2">
                    <form method="post" name="baseurl" action="<%= request.getContextPath() %>/report/ViewReportFormOrder"
                          onsubmit="return checkscript()">
                        <%
                            for (int i = 0; i < vecConfigObj.size(); i++) {
                                String color = i % 2 == 0 ? "trOdd" : "trEven"; //"#EEEEFF" : "";
                                Properties prop = (Properties) vecConfigObj.get(i);
                                String fieldName = SafeEncode.forHtmlAttribute(prop.getProperty("name", ""));
                                String fieldCaption = SafeEncode.forHtml(prop.getProperty("caption", ""));
                                String fieldId = prop.getProperty("id", "");
                                String fieldPosition = prop.getProperty("order_no", "");
                                String action = submitMoveHere;
                        %>

                        <tr class=<%=color%>>
                            <td width="20%" align="right"><input type="checkbox"
                                                                 name="nameSelected" value="<carlos:encode value='<%= fieldId %>' context="htmlAttribute"/>"
                                                                 onClick="onCheckbox(this, <%=i%>);"/></td>
                            <td width="30%" nowrap><span title="<%=fieldName%>"><%=fieldCaption%></span></td>
                            <td align="center"><input type="submit" name="submit"
                                                      value="<fmt:message key='report.reportFormOrder.button.moveHere'/>" onClick="onButMove(<carlos:encode value='<%= fieldPosition %>' context="javaScript"/>, <carlos:encode value='<%= fieldId %>' context="javaScript"/>)"/></td>
                        </tr>
                        <% } %>
                        <input type="hidden" name="position"/>
                        <input type="hidden" name="target"/>
                        <input type="hidden" name="id" value="<carlos:encode value='<%= reportId %>' context="htmlAttribute"/>"/>
                        <input type="hidden" name="save" value="<carlos:encode value='<%= SAVE_AS %>' context="htmlAttribute"/>">
                        <input type="hidden" name="tableName" value="<carlos:encode value='<%= tableName %>' context="htmlAttribute"/>"/>
                        <input type="hidden" name="formTableName" value="<carlos:encode value='<%= formTableName %>' context="htmlAttribute"/>"/>
                        <input type="hidden" name="configTableName"
                               value="<carlos:encode value='<%= configTableName %>' context="htmlAttribute"/>"/>
                    </form>
                </table>
            </td>
            <td></td>
        </tr>
    </table>


    </body>
</html>

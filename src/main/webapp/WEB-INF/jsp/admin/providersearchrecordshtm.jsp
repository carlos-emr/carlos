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

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<%
    String curProvider_no = (String) session.getAttribute("user");
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");

    boolean isSiteAccessPrivacy = false;
    // Deny by default: read on either object admits on its own, as ViewProviderSearchRecordsHtmController
    // does before forwarding here. The former single check asked for the legacy "*" right,
    // which only full access holds, so the delegated user administrators that the gate and
    // the Administration menu admit were sent to the security error page.
    boolean authed = false;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin" rights="r">
    <%authed = true; %>
</security:oscarSec>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin.userAdmin" rights="r">
    <%authed = true; %>
</security:oscarSec>
<%
    if (!authed) {
        response.sendRedirect(request.getContextPath() + "/securityError?type=_admin&type=_admin.userAdmin");
        return;
    }
%>


<security:oscarSec objectName="_site_access_privacy" roleName="<%=roleName$%>" rights="r" reverse="false">
    <%isSiteAccessPrivacy = true; %>
</security:oscarSec>


<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title><fmt:message key="admin.providersearchrecordshtm.title"/></title>
        <link rel="stylesheet" href="<%= request.getContextPath() %>/web.css">
        <script LANGUAGE="JavaScript">
            <!--

            function setfocus() {
                document.searchprovider.keyword.focus();
                document.searchprovider.keyword.select();
            }

            function onsub() {
                // make keyword lower case
                var keyword = document.searchprovider.keyword.value;
                var keywordLowerCase = keyword.toLowerCase();
                document.searchprovider.keyword.value = keywordLowerCase;
            }

            function upCaseCtrl(ctrl) {
                ctrl.value = ctrl.value.toUpperCase();
            }

            //-->
        </script>
    </head>

    <body onLoad="setfocus()" topmargin="0" leftmargin="0" rightmargin="0">

    <center>
        <table border="0" cellspacing="0" cellpadding="0" width="100%">
            <tr bgcolor="#486ebd">
                <th align="CENTER"><font face="Helvetica" color="#FFFFFF"><fmt:message key="admin.providersearchrecordshtm.description"/></font></th>
            </tr>
        </table>

        <table cellspacing="0" cellpadding="2" width="100%" border="0"
               BGCOLOR="#C4D9E7">

            <form method="post" action="${pageContext.request.contextPath}/admin/ViewProviderSearchResults" name="searchprovider" onsubmit="return onsub()">
                <tr valign="top">
                    <td rowspan="2" align="right" valign="middle"><font face="Verdana" color="#0000FF">
                        <b><i><fmt:message key="admin.search.formSearchCriteria"/></i></b></font></td>
                    <td nowrap><font size="1" face="Verdana" color="#0000FF">
                        <input type="radio" checked name="search_mode" value="search_name"
                               onclick="document.forms['searchprovider'].keyword.focus();">
                        <fmt:message key="admin.providersearch.formLastName"/></font></td>
                    <td nowrap><font size="1" face="Verdana" color="#0000FF">
                        <input type="radio" name="search_mode" value="search_providerno"
                               onclick="document.forms['searchprovider'].keyword.focus();">
                        <fmt:message key="admin.providersearch.formNo"/></font></td>
                    <td nowrap><font size="1" face="Verdana" color="#0000FF">
                        <input type="checkbox" name="search_status" value="1">
                        <fmt:message key="admin.providersearch.formActiveStatus"/><br/>
                        <input type="checkbox" name="search_status" value="0">
                        <fmt:message key="admin.providersearch.formInactiveStatus"/> </font></td>
                    <td valign="middle" rowspan="2" ALIGN="left"><input type="text" NAME="keyword" SIZE="17"
                                                                        MAXLENGTH="100">
                        <INPUT TYPE="hidden" NAME="orderby" VALUE="last_name">

                        <INPUT TYPE="hidden" NAME="limit1" VALUE="0"> <INPUT TYPE="hidden" NAME="limit2" VALUE="10000">

                        <INPUT TYPE="SUBMIT" NAME="button" VALUE=
                            <fmt:message key="admin.search.btnSubmit"/> SIZE="17"></td>
                </tr>
            </form>
        </table>

    </center>
    </body>
</html>

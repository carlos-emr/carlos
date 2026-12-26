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

    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%
    String roleName2$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName2$%>" objectName="_form" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_form");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<%
    String curUser_no = (String) session.getAttribute("user");
    String deepcolor = "#CCCCFF";

    String fieldName = request.getParameter("fieldname") != null ? request.getParameter("fieldname") : "pg1_priCare";
%>

<%@ page  errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ page import="io.github.carlos_emr.carlos.util.StringUtils" %>

<jsp:useBean id="providerNameBean" class="java.util.Properties" scope="page"/>

<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Provider" %>
<%@page import="io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao" %>

<%
    ProviderDao providerDao = SpringUtils.getBean(ProviderDao.class);
%>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
        <title>Provider List</title>
        <link rel="stylesheet" href="<%= request.getContextPath() %>/css/receptionistapptstyle.css">
        <style>
            #provider-list { width: 100%; border: 0; background-color: silver; border-spacing: 2px; }
            #provider-list :is(td, th) { padding: 2px; }
            #provider-list tr[tabindex] { background-color: white; }
            #provider-list tr.provider-stripe { background-color: #eeeeff; }
            #provider-list tr[tabindex]:hover,
            #provider-list tr[tabindex]:focus { background-color: pink; }
        </style>
        <script language="JavaScript">
            //<!--

            function typeInData(v) {
                if (new URL(window.location.href).searchParams.get('nativeProvider') === '1') {
                    try {
                        if (window.opener?.receiveNativeProvider?.(window, v)) {
                            window.close();
                            return;
                        }
                    } catch {
                        // A closed or navigated editor cannot receive this selection.
                    }
                    window.alert('The provider could not be filled. Review the field and reopen the lookup or enter the name manually.');
                    return;
                }
                self.close();
                <% if(fieldName.equals("pg1_priCare") ) {%>
                opener.document.forms[0].pg1_priCare.value = v;
                <% } else {%>
                opener.document.forms[0]["<carlos:encode value='<%= StringUtils.noNull(fieldName) %>' context="javaScriptBlock"/>"].value = v;
                <% }%>
                opener.recheckForm();
            }

            // Preserve the lookup target when ordering the existing directory.
            document.addEventListener('DOMContentLoaded', () => {
                const current = new URL(window.location.href);
                const table = document.getElementById('provider-list');
                for (const link of table.querySelectorAll('th a')) {
                    const url = new URL(link.href);
                    for (const key of ['fieldname', 'nativeProvider', 'demographic_no', 'demographicNo']) {
                        if (current.searchParams.has(key)) url.searchParams.set(key, current.searchParams.get(key));
                    }
                    link.href = url.href;
                }
                const order = current.searchParams.get('orderby');
                if (order !== 'first_name' && order !== 'last_name') return;
                const column = order === 'last_name' ? 1 : 0;
                const collator = new Intl.Collator(undefined, {sensitivity: 'base'});
                const label = row => row.cells[column].textContent.trim();
                const rows = Array.from(table.rows).slice(1);
                rows.sort((a, b) => collator.compare(label(a), label(b)));
                table.tBodies[0].append(...rows);
            });
            //-->
        </SCRIPT>
    </head>
    <body onLoad="setfocus()" topmargin="0" leftmargin="0" rightmargin="0">

    <table border="0" cellspacing="0" cellpadding="0" width="100%">
        <tr bgcolor="<%=deepcolor%>">
            <th><font face="Helvetica">Provider List</font></th>
        </tr>
        <tr>
            <td align="right">
                <!--input type="button" name="Button" value="<fmt:message key="global.btnPrint"/>" onClick="window.print()"-->
                <input type="button" name="Button"
                       value="<fmt:message key="global.btnCancel"/>"
                       onClick="window.close()">
                </th>
        </tr>
    </table>

    <CENTER>
        <table id="provider-list">
            <tr bgcolor='<%=deepcolor%>'>
                <TH align="center" width="50%" nowrap><a
                        href="formbcarpg1namepopup?orderby=first_name">First Name</a></TH>
                <TH align="center" width="50%"><a
                        href="formbcarpg1namepopup?orderby=last_name">Last Name</a></TH>
            </tr>
            <%
                int nItems = 0;
                String lastName = null, firstName = null;
                for (Provider p : providerDao.getBillableProvidersInBC()) {

                    providerNameBean.setProperty(p.getProviderNo(), p.getFormattedName());
                    nItems++;
                    lastName = p.getLastName() != null ? p.getLastName() : "";
                    firstName = p.getFirstName() != null ? p.getFirstName() : "";
            %>
            <tr class="<%=nItems % 2 == 0 ? "provider-stripe" : ""%>" tabindex="0"
                onKeyDown="if (event.key === 'Enter' || event.key === ' ') { event.preventDefault(); this.click(); }"
                onClick='typeInData("<carlos:encode value='<%= firstName + " " + lastName %>' context="javaScriptAttribute"/>");'>
                <td nowrap><carlos:encode value='<%= firstName %>' context="html"/>
                </td>
                <td nowrap><carlos:encode value='<%= lastName %>' context="html"/>
                </td>
            </tr>
            <%
                }
            %>

        </table>
        <br>


    </body>
</html>

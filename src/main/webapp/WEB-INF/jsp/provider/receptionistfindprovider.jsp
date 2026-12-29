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
<%@page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
<%@page import="io.github.carlos_emr.carlos.utility.SessionConstants" %>
<%@ page import="io.github.carlos_emr.carlos.util.StringUtils" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<fmt:setBundle basename="oscarResources"/>




<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>

<%
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    String providerNo = loggedInInfo.getLoggedInProviderNo();

    String providername = request.getParameter("providername") != null ? request.getParameter("providername") : "";
    String year = request.getParameter("pyear") != null ? request.getParameter("pyear") : "2002";
    String month = request.getParameter("pmonth") != null ? request.getParameter("pmonth") : "5";
    String day = request.getParameter("pday") != null ? request.getParameter("pday") : "8";
%>
<%@ page import="java.util.*, java.lang.*"
         errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>

<%@page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.MyGroupDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.MyGroup" %>
<%@page import="io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.Provider" %>
<%@page import="io.github.carlos_emr.carlos.commn.dao.MyGroupAccessRestrictionDao" %>
<%@page import="io.github.carlos_emr.carlos.commn.model.MyGroupAccessRestriction" %>
<%
    MyGroupDao myGroupDao = SpringUtils.getBean(MyGroupDao.class);
    ProviderDao providerDao = SpringUtils.getBean(ProviderDao.class);
    MyGroupAccessRestrictionDao myGroupAccessRestrictionDao = SpringUtils.getBean(MyGroupAccessRestrictionDao.class);
%>

<%
    String curUser_no = (String) session.getAttribute("user");

    ProviderPreference providerPreference = (ProviderPreference) session.getAttribute(SessionConstants.LOGGED_IN_PROVIDER_PREFERENCE);
    int startHour = providerPreference.getStartHour();
    int endHour = providerPreference.getEndHour();
    int everyMin = providerPreference.getEveryMin();

    String defaultServiceType = (String) session.getAttribute("default_servicetype");
    if (defaultServiceType == null) {
        ProviderPreference providerPreferenceInDb = ProviderPreferencesUIBean.getProviderPreference(providerNo);
        if (providerPreferenceInDb != null) {
            defaultServiceType = providerPreference.getDefaultServiceType();
        }
    }

    if (defaultServiceType == null) {
        defaultServiceType = "";
    }

    String n_t_w_w = null;
    boolean caisi = Boolean.valueOf(request.getParameter("caisi")).booleanValue();

    String form = null;
    String elementName = null;
    String elementId = null;

    // Manage Contacts picks one provider here. A group is not a contact, and choosing one would change the
    // user's own schedule, so this mode neither searches nor lists groups.
    boolean custom = "true".equals(request.getParameter("custom"));
    if (custom) {
        form = request.getParameter("form");
        elementName = request.getParameter("elementName");
        elementId = request.getParameter("elementId");
    }

    List<MyGroupAccessRestriction> restrictions = myGroupAccessRestrictionDao.findByProviderNo(curUser_no);

%>

<%@page import="io.github.carlos_emr.carlos.commn.model.ProviderPreference" %>
<%@page import="io.github.carlos_emr.carlos.web.admin.ProviderPreferencesUIBean" %>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    <title><fmt:message key="receptionist.receptionistfindprovider.title"/></title>
    <link rel="stylesheet" href="<%= request.getContextPath() %>/web.css">
    <script language="JavaScript">


        <fmt:message key="receptionist.receptionistfindprovider.msgMissingSecurityToken" var="missingSecurityTokenMessage"/>

        function selectProvider(p) {
            var csrfToken = document.getElementById('providerSelectionCsrfToken');
            if (!csrfToken || !csrfToken.value) {
                // Fail closed and tell the user: a silent no-op here looks like a dead link.
                console.error('Provider selection stopped because the CSRF token is unavailable.');
                alert("${carlos:forJavaScriptBlock(missingSecurityTokenMessage)}");
                return false;
            }

            var newGroupNo = p;
            var form = document.createElement('form');
            form.method = 'post';
            form.action = '<carlos:encode value='<%= request.getContextPath() %>' context="javaScriptBlock"/>/provider/providercontrol';
            var fields = {
                provider_no: '<carlos:encode value='<%= curUser_no %>' context="javaScriptBlock"/>',
                start_hour: '<%=startHour%>',
                end_hour: '<%=endHour%>',
                every_min: '<%=everyMin%>',
                color_template: 'deepblue',
                dboperation: 'updatepreference',
                displaymode: 'updatepreference',
                default_servicetype: '<carlos:encode value='<%= defaultServiceType %>' context="javaScriptBlock"/>',
                mygroup_no: newGroupNo
            };
            fields[csrfToken.name] = csrfToken.value;
            for (var key in fields) {
                var input = document.createElement('input');
                input.type = 'hidden';
                input.name = key;
                input.value = fields[key];
                form.appendChild(input);
            }
            document.body.appendChild(form);
            form.submit();
            return false;
        }

        function selectProviderCaisi(p, pn) {
            opener.document.ticklerForm.elements['tickler.taskAssignedToName'].value = pn;
            opener.document.ticklerForm.elements['tickler.taskAssignedTo'].value = p;
            self.close();
        }

        function selectProviderCustom(p, pn) {
            <%if (form == null || form.isEmpty() || elementName == null || elementName.isEmpty() || elementId == null || elementId.isEmpty()) {%>
            alert("<fmt:message key='receptionist.receptionistfindprovider.msgMissingFormConfig'/>");
            return;
            <%} else {%>
            opener.document["<carlos:encode value='<%= form %>' context="javaScriptBlock"/>"].elements["<carlos:encode value='<%= elementName %>' context="javaScriptBlock"/>"].value = pn;
            opener.document["<carlos:encode value='<%= form %>' context="javaScriptBlock"/>"].elements["<carlos:encode value='<%= elementId %>' context="javaScriptBlock"/>"].value = p;
            self.close();
            <%}%>
        }
    </SCRIPT>
</head>
<body bgcolor="ivory" bgproperties="fixed" onLoad="setfocus()"
      topmargin="0" leftmargin="0" rightmargin="0">

<input type="hidden" id="providerSelectionCsrfToken"
       name="<csrf:tokenname/>" value="<csrf:tokenvalue/>">

<table border="0" cellspacing="0" cellpadding="0" width="100%">
    <tr>
        <th NOWRAP bgcolor="#CCCCFF"><font face="Helvetica"><fmt:message key="receptionist.receptionistfindprovider.2ndtitle"/></font></th>
    </tr>
</table>

<table width="100%" border="0">
    <tr>
        <td align="left"><i><fmt:message key="receptionist.receptionistfindprovider.keywords"/></i> <carlos:encode value='<%= StringUtils.noNull(providername) %>' context="html"/>
        </td>
        <td align="right"><INPUT TYPE="SUBMIT" NAME="displaymode"
                                 VALUE="<fmt:message key="receptionist.receptionistfindprovider.btnExit"/>"
                                 SIZE="17" onClick="window.close();"></td>
    </tr>
</table>

<CENTER>
    <table width="100%" border="1" bgcolor="#ffffff" cellspacing="1"
           cellpadding="0">
        <tr bgcolor="#CCCCFF">
            <TH width="20%"><fmt:message key="receptionist.receptionistfindprovider.no"/></TH>
            <TH width="40%"><fmt:message key="receptionist.receptionistfindprovider.lastname"/></TH>
            <TH width="40%"><fmt:message key="receptionist.receptionistfindprovider.firstname"/></TH>
        </tr>
        <%
            boolean bGrpSearch = !custom && providername.startsWith(".");
            String dboperation = bGrpSearch ? "search_providersgroup" : "search_provider";
            String field1 = bGrpSearch ? "mygroup_no" : "provider_no";
            providername = bGrpSearch ? providername.substring(1) : providername;

            String bgcolordef = "#EEEEFF";
            boolean bColor = true;
            String[] param = new String[2];
            if (providername.indexOf(",") > 0) {
                param[0] = providername.substring(0, providername.indexOf(",")).trim() + "%";
                param[1] = providername.substring(providername.indexOf(",") + 1).trim() + "%";
            } else {
                param[0] = providername.trim() + "%";
                param[1] = "%";
            }

            int nItems = 0;
            String sp = null, spnl = null, spnf = null;

            Collection results = null;
            if (bGrpSearch) {
                results = myGroupDao.search_providersgroup(param[0], param[1]);
            } else {
                results = providerDao.getActiveProviderLikeFirstLastName(param[1], param[0]);
            }

            Iterator iter = results.iterator();

            while (iter.hasNext()) {
                Object o = iter.next();
                Provider p = null;
                MyGroup g = null;
                if (bGrpSearch) {
                    g = (MyGroup) o;
                    // Before sp: the only row shown is chosen on load, so sp must not be that of a hidden one.
                    if (checkRestriction(restrictions, g.getId().getMyGroupNo())) {
                        continue;
                    }
                    sp = String.valueOf(g.getId().getMyGroupNo());
                    // Group rows carry no provider name; the legacy code dereferenced the
                    // still-null Provider here and made every "." group search throw.
                    spnl = "";
                    spnf = "";
                } else {
                    p = (Provider) o;
                    if (checkRestriction(restrictions, p.getProviderNo())) {
                        continue;
                    }
                    sp = String.valueOf(p.getProviderNo());
                    spnl = String.valueOf(p.getLastName());
                    spnf = String.valueOf(p.getFirstName());
                }
                bColor = bColor ? false : true;

        %>
        <tr bgcolor="<%=bColor?bgcolordef:"white"%>">
            <td>
                <%if (caisi) { %> <a href=#
                                     onClick="selectProviderCaisi('<carlos:encode value='<%= sp %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= spnl + ", " + spnf %>' context="javaScriptAttribute"/>')"><carlos:encode value='<%= sp %>' context="html"/>
            </a></td>
            <% } else if (custom) { %>
            <a href="#" onClick="selectProviderCustom('<carlos:encode value='<%= sp %>' context="javaScriptAttribute"/>','<carlos:encode value='<%= spnl + ", " + spnf %>' context="javaScriptAttribute"/>')"><carlos:encode value='<%= sp %>' context="html"/>
            </a></td>
            <%} else { %>
            <a href=#
               onClick="return selectProvider('<carlos:encode value='<%= sp %>' context="javaScriptAttribute"/>')"><carlos:encode value='<%= sp %>' context="html"/>
            </a>
            </td>
            <%} %>
            <td><carlos:encode value='<%= spnl %>' context="html"/>
            </td>
            <td><carlos:encode value='<%= spnf %>' context="html"/>
            </td>
        </tr>
        <%
                nItems++;
            }

            //find a group name only if there is no ',' in the search word
            if (!custom && providername.indexOf(',') == -1) {
                for (MyGroup mg : myGroupDao.search_mygroup(providername + "%")) {

                    if (checkRestriction(restrictions, mg.getId().getMyGroupNo())) {
                        continue;
                    }

                    sp = String.valueOf(mg.getId().getMyGroupNo());
        %>
        <tr bgcolor="#CCCCFF">
            <td colspan='3'>
                <%if (caisi) { %> <a href=# onClick="selectProviderCaisi('<carlos:encode value='<%= sp %>' context="javaScriptAttribute"/>','')"><carlos:encode value='<%= sp %>' context="html"/>
            </a></td>
            <%} else { %>
            <a href=# onClick="return selectProvider('<carlos:encode value='<%= sp %>' context="javaScriptAttribute"/>')"><carlos:encode value='<%= sp %>' context="html"/>
            </a>
            </td>
            <%} %>
        </tr>
        <%
                    nItems++;
                }
            }

            if (nItems == 1) { //if there is only one search result, it should go to the appoint page directly.
        %>
        <script language="JavaScript">
            // Let the appended logout listener load before submission or closing the popup.
            document.addEventListener('DOMContentLoaded', function () {
                <%if(caisi) {%>
                var nodes = document.getElementsByName("<carlos:encode value='<%= sp %>' context="javaScriptBlock"/>_name");
                var name = '';
                if (nodes.length == 1) {
                    name = nodes[0].value;
                }
                selectProviderCaisi('<carlos:encode value='<%= sp %>' context="javaScriptBlock"/>', name);
                <%} else if (custom) {%>
                selectProviderCustom('<carlos:encode value='<%= sp %>' context="javaScriptBlock"/>', '<carlos:encode value='<%= spnl + ", " + spnf %>' context="javaScriptBlock"/>');
                <%} else {%>
                selectProvider('<carlos:encode value='<%= sp %>' context="javaScriptBlock"/>');
                <%}%>
            }, { once: true });
        </SCRIPT>
        <%
            }
        %>
    </table>
    <br>

    <p><fmt:message key="receptionist.receptionistfindprovider.msgSelect"/></p>
</center>
</body>
</html>

<%!
    public boolean checkRestriction(List<MyGroupAccessRestriction> restrictions, String name) {
        for (MyGroupAccessRestriction restriction : restrictions) {
            if (restriction.getMyGroupNo().equals(name))
                return true;
        }
        return false;
    }
%>

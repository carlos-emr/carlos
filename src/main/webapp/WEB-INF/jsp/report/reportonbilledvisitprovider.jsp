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
<%@ page import="io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator" %>
<%@ page import="io.github.carlos_emr.carlos.commn.dao.BilledProviderReportDao" %>
<%@ page import="io.github.carlos_emr.carlos.report.service.ReportProviderRoleService" %>
<%@ page import="io.github.carlos_emr.carlos.utility.LoggedInInfo" %>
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

    boolean canManage = Boolean.TRUE.equals(request.getAttribute("canManageProviderRoles"));
    String[] ROLE = ReportProviderRoleService.CLINICAL_ROLES.toArray(new String[0]);
%>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ page import="java.util.*" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SpringUtils" %>

<%@ page import="java.util.ResourceBundle" %>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>

<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<%
    ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", request.getLocale());
%>
<%
    String submitUpdateRole = bundle.getString("report.reportonbilledvisitprovider.btnUpdate");

%>

<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <script type="text/javascript" src="<%= request.getContextPath() %>/js/global.js"></script>
    <title><fmt:message key="report.reportonbilledvisitprovider.title"/></title>
    <link rel="stylesheet" href="<%= request.getContextPath() %>/css/receptionistapptstyle.css">
    <style>
        .role-label {
            position: absolute;
            width: 1px;
            height: 1px;
            overflow: hidden;
            clip-path: inset(50%);
            white-space: nowrap;
        }
    </style>
    <script language="JavaScript">

        <!--
        function setfocus() {
            this.focus();
            //  document.titlesearch.keyword.select();
        }

        function submit(form) {
            form.submit();
        }

        //-->

    </script>
</head>
<body bgproperties="fixed" onLoad="setfocus()" topmargin="0"
      leftmargin="0" rightmargin="0">
<fieldset style="border:0;padding:0" <%= canManage ? "" : "disabled" %>>
<table border="0" cellspacing="0" cellpadding="0" width="100%">
    <tr bgcolor="#486ebd">
        <th align="CENTER" width="90%"><font face="Helvetica"
                                             color="#FFFFFF"><fmt:message key="report.reportonbilledvisitprovider.header.providerList"/></font></th>
        <td nowrap><font size="-1" color="#FFFFFF"><fmt:message key="report.reportonbilledvisitprovider.rolesHint"/></font></td>
    </tr>
</table>
<%
    String color = "#ccCCFF";
    Properties prop = new Properties();
    Properties oldRoleProp = new Properties();
    Vector vec = new Vector();
    Vector oldRoleList = new Vector();
    BilledProviderReportDao reportDao = SpringUtils.getBean(BilledProviderReportDao.class);
    List<BilledProviderReportDao.ProviderDetails> providers = reportDao.providers();
    Set<String> editable = new HashSet<>();
    Set<String> assignable = new HashSet<>();
    boolean superAdmin = false;
    if (canManage) {
        LoggedInInfo actor = LoggedInInfo.getLoggedInInfoFromSession(request);
        UserAdminTargetValidator targets = SpringUtils.getBean(UserAdminTargetValidator.class);
        List<String> candidates = new ArrayList<>();
        for (BilledProviderReportDao.ProviderDetails provider : providers) {
            if (provider.providerNo().matches("[0-9]+")) candidates.add(provider.providerNo());
        }
        editable.addAll(targets.filterAdministrableProviderNos(actor, candidates));
        assignable.addAll(targets.assignableRoleNames(actor));
        superAdmin = targets.isSuperAdmin(actor);
    }
    for (BilledProviderReportDao.ProviderRole provider : reportDao.providerRoles()) {
        // Update replaces all clinical rows, even when a different row's button is pressed.
        if (!superAdmin && ReportProviderRoleService.CLINICAL_ROLES.contains(provider.role())
                && !assignable.contains(provider.role())) {
            editable.remove(provider.providerNo());
        }
        oldRoleProp.setProperty(provider.providerNo(), provider.role());
        oldRoleList.add(provider.firstName());
        oldRoleList.add(provider.lastName());
        oldRoleList.add(provider.role());
        oldRoleList.add(provider.providerNo());
    }
    for (BilledProviderReportDao.ProviderDetails provider : providers) {
        if (provider.lastName().isEmpty() || oldRoleProp.containsKey(provider.providerNo())) continue;
        prop = new Properties();
        prop.setProperty("provider_no", provider.providerNo());
        prop.setProperty("first_name", provider.firstName());
        prop.setProperty("last_name", provider.lastName());
        prop.setProperty("provider_type", provider.providerType());
        prop.setProperty("specialty", provider.specialty());
        prop.setProperty("ohip_no", provider.ohipNo());
        vec.add(prop);
    }
%>
<form name="myform" action="<%= request.getContextPath() %>/report/ViewReportonbilledvisitprovider"
      method="POST">
    <table width="100%" border="0" bgcolor="ivory" cellspacing="1"
           cellpadding="1">
        <tr bgcolor="mediumaquamarine">
            <th colspan="7" align="left"><fmt:message key="report.reportonbilledvisitprovider.header.newProviderRoleList"/></th>
            <td align="right"><input type="submit" name="submit"
                                     value="<fmt:message key='report.reportonbilledvisitprovider.btnAddRoles'/>"></td>
        </tr>
        <tr bgcolor="silver">
            <th width="30%" nowrap><fmt:message key="report.reportonbilledvisitprovider.header.id"/></th>
            <th width="30%" nowrap><b><fmt:message key="report.reportonbilledvisitprovider.header.firstName"/></b></th>
            <th width="30%" nowrap><b><fmt:message key="report.reportonbilledvisitprovider.header.lastName"/></b></th>
            <!--th width="10%" nowrap>
                <b>providers type</b>
              </th>
              <th width="10%" nowrap>
                <b>specialty</b>
              </th>
              <th width="10%" nowrap>
                <b>ohip_no</b>
              </th-->
            <th width="5%" nowrap><fmt:message key="report.reportonbilledvisitprovider.role.fp"/> <br>
                <fmt:message key="report.reportonbilledvisitprovider.role.doctor"/>
            </th>
            <th width="5%" nowrap><fmt:message key="report.reportonbilledvisitprovider.role.rfp"/> <br>
                <fmt:message key="report.reportonbilledvisitprovider.role.resident"/>
            </th>
            <th width="5%" nowrap><fmt:message key="report.reportonbilledvisitprovider.role.np"/> <br>
                <fmt:message key="report.reportonbilledvisitprovider.role.nurse"/>
            </th>
            <th width="5%" nowrap><fmt:message key="report.reportonbilledvisitprovider.role.sw"/> <br>
                <fmt:message key="report.reportonbilledvisitprovider.role.socialWorker"/>
            </th>
            <th width="5%" nowrap><fmt:message key="report.reportonbilledvisitprovider.role.ot"/></th>
        </tr>
        <%
            for (int i = 0; i < vec.size(); i++) {
                // Disabled defaults are omitted from the batch posted by the browser.
                boolean canAdd = editable.contains(((Properties) vec.get(i)).getProperty("provider_no", ""));
                boolean bDoc = false;
                boolean bRes = false;
                boolean bNp = false;
                boolean bSw = false;
                boolean bOt = false;
                String providerType = ((Properties) vec.get(i)).getProperty("provider_type", "");

                if (((Properties) vec.get(i)).getProperty("ohip_no", "").length() > 3) {
                    bDoc = true;
                } else if (providerType.matches(".*[rR][eE][sS][iI][dD][eE][nN][tT].*")) {
                    bRes = true;
                } else if (providerType.matches(".*[nN][pP].*|.*[nN][uU][rR][sS][eE].*")) {
                    bNp = true;
                } else {
                    bOt = true;
                }
        %>
        <tr bgcolor="<%=i%2==0?"white":color%>">
            <td><carlos:encode value='<%= ((Properties) vec.get(i)).getProperty("provider_no", "") %>' context="html"/>
            </td>
            <td><carlos:encode value='<%= ((Properties) vec.get(i)).getProperty("first_name", "") %>' context="html"/>
            </td>
            <td><carlos:encode value='<%= ((Properties) vec.get(i)).getProperty("last_name", "") %>' context="html"/>
            </td>
            <!--td>
              <%= ((Properties)vec.get(i)).getProperty("provider_type", "") %>
            </td>
            <td>
              <%= ((Properties)vec.get(i)).getProperty("specialty", "") %>
            </td>
            <td>
              <%= ((Properties)vec.get(i)).getProperty("ohip_no", "") %>
            </td-->
            <td align="center" <%=bDoc ? "bgcolor=\"silver\"" : ""%> title="<fmt:message key='report.reportonbilledvisitprovider.role.doctor'/>">
                <input type="radio"
                       name="type<carlos:encode value='<%= ((Properties)vec.get(i)).getProperty("provider_no", "") %>' context="htmlAttribute"/>"
                       value="<%= SafeEncode.forHtmlAttribute(ROLE[0]) %>" <% if (!canAdd || !assignable.contains(ROLE[0])) { %>disabled<% } %> <%=bDoc?"checked":""%>></td>
            <td align="center" <%=bRes ? "bgcolor=\"silver\"" : ""%> title="<fmt:message key='report.reportonbilledvisitprovider.role.resident'/>">
                <input type="radio"
                       name="type<carlos:encode value='<%= ((Properties)vec.get(i)).getProperty("provider_no", "") %>' context="htmlAttribute"/>"
                       value="<%= SafeEncode.forHtmlAttribute(ROLE[1]) %>" <% if (!canAdd || !assignable.contains(ROLE[1])) { %>disabled<% } %> <%=bRes?"checked":""%>></td>
            <td align="center" <%=bNp ? "bgcolor=\"silver\"" : ""%> title="<fmt:message key='report.reportonbilledvisitprovider.role.nurse'/>">
                <input type="radio"
                       name="type<carlos:encode value='<%= ((Properties)vec.get(i)).getProperty("provider_no", "") %>' context="htmlAttribute"/>"
                       value="<%= SafeEncode.forHtmlAttribute(ROLE[2]) %>" <% if (!canAdd || !assignable.contains(ROLE[2])) { %>disabled<% } %> <%=bNp?"checked":""%>></td>
            <td align="center" <%=bSw ? "bgcolor=\"silver\"" : ""%>
                title="<fmt:message key='report.reportonbilledvisitprovider.role.socialWorker'/>"><input type="radio"
                                             name="type<carlos:encode value='<%= ((Properties)vec.get(i)).getProperty("provider_no", "") %>' context="htmlAttribute"/>"
                                             value="<%= SafeEncode.forHtmlAttribute(ROLE[3]) %>" <% if (!canAdd || !assignable.contains(ROLE[3])) { %>disabled<% } %> <%=bSw?"checked":""%>></td>
            <td align="center" <%=bOt ? "bgcolor=\"silver\"" : ""%> title="<fmt:message key='report.reportonbilledvisitprovider.role.other'/>">
                <input type="radio"
                       name="type<carlos:encode value='<%= ((Properties)vec.get(i)).getProperty("provider_no", "") %>' context="htmlAttribute"/>"
                       value="<%= SafeEncode.forHtmlAttribute(ROLE[4]) %>" <% if (!canAdd || !assignable.contains(ROLE[4])) { %>disabled<% } %> <%=bOt?"checked":""%>></td>
        </tr>
        <%
            }
            if (vec.size() > 0) {
        %>
        <tr bgcolor="A9A9A9">
            <td colspan="8" align="right"><input type="submit" name="submit"
                                                 value="<fmt:message key='report.reportonbilledvisitprovider.btnAddRoles'/>"></td>
        </tr>
        <%
            }
        %>
    </table>
</form>
<hr>
<table width="100%" border="0" bgcolor="ivory" cellspacing="1"
       cellpadding="1">
    <tr bgcolor="mediumaquamarine">
        <th colspan="5" align="left"><fmt:message key="report.reportonbilledvisitprovider.header.confirmedProviderRoleList"/></th>
    </tr>
    <tr bgcolor="silver">
        <th width="10%" nowrap><fmt:message key="report.reportonbilledvisitprovider.header.id"/></th>
        <th width="30%" nowrap><b><fmt:message key="report.reportonbilledvisitprovider.header.firstName"/></b></th>
        <th width="30%" nowrap><b><fmt:message key="report.reportonbilledvisitprovider.header.lastName"/></b></th>
        <th nowrap><fmt:message key="report.reportonbilledvisitprovider.header.role"/></th>
        <th nowrap><fmt:message key="report.reportonbilledvisitprovider.header.action"/></th>
            <%
          int k = 0;

          for (int i = 0; i < oldRoleList.size(); i += 4) {
            k++;
            String selectorId = "clinical-role-" + i;
            boolean canUpdate = editable.contains(oldRoleList.get(i + 3))
                    && ReportProviderRoleService.CLINICAL_ROLES.contains(oldRoleList.get(i + 2));
%>

    <tr bgcolor="<%=k%2==0?"white":color%>">
        <form name="mySecform<%=i%>" action="<%= request.getContextPath() %>/report/ViewReportonbilledvisitprovider"
              method="POST">
            <td><carlos:encode value='<%= oldRoleList.get(i + 3).toString() %>' context="html"/>
            </td>
            <td><carlos:encode value='<%= oldRoleList.get(i).toString() %>' context="html"/>
            </td>
            <td><carlos:encode value='<%= oldRoleList.get(i + 1).toString() %>' context="html"/>
            </td>
            <td style="text-align: center">
                <label class="role-label" for="<%= SafeEncode.forHtmlAttribute(selectorId) %>">
                    <fmt:message key="report.reportonbilledvisitprovider.header.role"/>
                    <carlos:encode value='<%= oldRoleList.get(i + 3).toString() %>' context="html"/>
                </label>
                <select id="<%= SafeEncode.forHtmlAttribute(selectorId) %>" <% if (!canUpdate) { %>disabled<% } %>
                    name="<%="name" + SafeEncode.forHtmlAttribute(oldRoleList.get(i + 3).toString())%>">
                <%
                    for (int j = 0; j < ROLE.length; j++) {
                        String roleOptionLabel = ROLE[j];
                        if ("doctor".equals(ROLE[j])) {
                            roleOptionLabel = bundle.getString("report.reportonbilledvisitprovider.role.doctor");
                        } else if ("resident".equals(ROLE[j])) {
                            roleOptionLabel = bundle.getString("report.reportonbilledvisitprovider.role.resident");
                        } else if ("nurse".equals(ROLE[j])) {
                            roleOptionLabel = bundle.getString("report.reportonbilledvisitprovider.role.nurse");
                        } else if ("social worker".equals(ROLE[j])) {
                            roleOptionLabel = bundle.getString("report.reportonbilledvisitprovider.role.socialWorker");
                        } else {
                            roleOptionLabel = bundle.getString("report.reportonbilledvisitprovider.role.other");
                        }
                %>
                <option value="<%= SafeEncode.forHtmlAttribute(ROLE[j]) %>" <% if (!assignable.contains(ROLE[j])) { %>disabled<% } %>
                        <%= ROLE[j].equals(oldRoleList.get(i + 2)) ? "selected" : "" %>>
                    <%= SafeEncode.forHtml(roleOptionLabel) %>
                </option>
                <%
                    }
                %>
            </select></td>
            <td align="center"><input type="hidden" name="providerId"
                                      value="<carlos:encode value='<%= oldRoleList.get(i + 3).toString() %>' context="htmlAttribute"/>"> <input type="submit"
                                                                                    name="buttonUpdate" value="<%= SafeEncode.forHtmlAttribute(submitUpdateRole) %>" <% if (!canUpdate) { %>disabled<% } %>>
            </td>
        </form>
    </tr>
    <%
        }
    %>
</table>
</fieldset>
</body>
</html>

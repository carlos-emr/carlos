<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="/struts-tags" prefix="s" %>
<%--
    Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

    This software was written for
    Centre for Research on Inner City Health, St. Michael's Hospital,
    Toronto, Ontario, Canada

    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<%--
    CAISI Issue Editor: add-issue form (Administration > CAISI > Issue Editor > Add Issue).

    Rendered by IssueAdmin2Action (route issueAdmin) as its "edit" result, both for
    method=edit and when a save is refused for a duplicate code. The form POSTs
    method=save (or method=cancel) back to issueAdmin.

    This page MUST stay a full HTML document (<head> and <body>). The page is loaded
    as its own document in the Administration panel's iframe, and
    CsrfGuardScriptInjectionFilter only adds the CSRFGuard client before </head> or
    </body>; a response with neither is treated as a fragment and gets nothing. Without
    the client the form posts no CSRF-TOKEN and CSRFGuard refuses every save (#6078).
    CaisicoreJspCsrfTokenRegressionUnitTest pins this.

    @since 2006-11-30
--%>


<%@ include file="/taglibs.jsp" %>
<fmt:setBundle basename="oscarResources"/>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>
<security:oscarSec roleName="<%=roleName$%>" objectName="_admin" rights="w" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>

<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <title>MyIssues ~ Issue Details</title>
    <link rel="stylesheet" type="text/css" media="all" href="<%= request.getContextPath() %>/share/css/extractedFromPages.css"/>
</head>
<body>
<p>Please fill in issue's information below:</p>
<!-- form action="/issueAdmin" focus="issueAdmin.code" onsubmit="return validateIssueAdminForm(this)" -->
<%-- Edit renders the loaded issue so Save updates it; a blank id means Add (#6649 DTO binding). --%>
<s:set var="issueForm" scope="page" value="issueAdmin"/>
<form action="${pageContext.request.contextPath}/issueAdmin" method="post" focus="issueAdmin.code">
    <input type="hidden" name="method" value="save"/>
    <input type="hidden" name="id" id="id" value="${carlos:forHtmlAttribute(issueForm.id)}"/>
    <input type="hidden" name="update_date_web" id="update_date_web"/>

    <div style="color: red">
    <%@ include file="/WEB-INF/jsp/caisicore/messages.jsp" %>
    </div>

    <table>
        <tr>
            <th><label for="issueAdmin.code"><fmt:message key="issueAdmin.code"/>:</label></th>
            <td><input type="text" name="issueAdmin.code" id="issueAdmin.code"
                       value="${carlos:forHtmlAttribute(issueForm.code)}"/></td>
        </tr>
        <tr>
            <th><label for="issueAdmin.description"><fmt:message key="issueAdmin.description"/>:</label></th>
            <td><input type="text" name="issueAdmin.description" id="issueAdmin.description"
                       value="${carlos:forHtmlAttribute(issueForm.description)}"/></td>
        </tr>
        <tr>
            <th><label for="issueAdmin.role"><fmt:message key="issueAdmin.role"/>:</label></th>
            <td>
                <%
                    String role = (String) request.getAttribute("issueRole");
                    pageContext.setAttribute("issue_role", role);
                %> <select name="issueAdmin.role" id="issueAdmin.role">
                <option value="">&nbsp;</option>
                <c:forEach var="caisiRole" items="${caisiRoles}" varStatus="status">
                    <c:choose>
                        <c:when
                                test="${caisiRole.name == issueForm.role}">
                            <option value="${carlos:forHtmlAttribute(caisiRole.name)}" selected>${carlos:forHtml(caisiRole.name)}</option>
                        </c:when>
                        <c:otherwise>
                            <option value="${carlos:forHtmlAttribute(caisiRole.name)}">${carlos:forHtml(caisiRole.name)}</option>
                        </c:otherwise>
                    </c:choose>
                </c:forEach>
            </select></td>
        </tr>
        <!--
<tr>
     <th><fmt:message key="issueAdmin.update_date"/>: </th>
     <td><input type="text" name="issueAdmin.update_date" id="issueAdmin.update_date" /></td>
</tr>
-->
        <tr>
            <td></td>
            <td><input type="submit" name="submit" value="Save" class="button" />
                <!--
       <c:if test="${not empty param.id}">
          <input type="submit" name="submit" value="Delete“ class="button"          onclick="this.form.method.value='delete'"/>
       </c:if>
       	--> <input type="submit" name="submit" value="Cancel" class="button" onclick="this.form.method.value='cancel'"/>
            </td>
        </tr>
    </table>
</form>
<!-- html:javascript formName="issueAdminForm"/ -->
</body>
</html>

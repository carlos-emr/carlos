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
<%--
    The roles of the providers. ProviderRoleController shows the page and does what its buttons ask for.
--%>
<!DOCTYPE html>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<%
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");

    boolean authed = true;
%>

<security:oscarSec roleName="<%=roleName$%>" objectName="_admin,_admin.userAdmin" rights="r" reverse="<%=true%>">
    <%authed = false; %>
    <%response.sendRedirect(request.getContextPath() + "/securityError?type=_admin&type=_admin.userAdmin");%>
</security:oscarSec>
<%
    if (!authed) {
        return;
    }
%>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>

    <link href="${ pageContext.request.contextPath }/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet" type="text/css">
    <link rel="stylesheet" href="${ pageContext.request.contextPath }/css/fontawesome-all.min.css">

    <script src="${ pageContext.request.contextPath }/library/jquery/jquery-3.7.1.min.js"></script>
    <script src="${ pageContext.request.contextPath }/library/jquery/jquery-compat.js"></script>

    <title><fmt:message key="global.update"/> <fmt:message key="admin.admin.provider"/> <fmt:message key="role"/></title>

    <script>

        function setfocus() {
            this.focus();
            document.forms[0].keyword.select();
	    window.scrollTo( 0,  '<carlos:encode value="${param.scrollPosition}" context="javaScriptBlock"/>');
        }

        var items = new Array();
        <%-- Only an active role can be made the primary role. --%>
        <c:forEach items="${roleList.entries}" var="entry"><c:if test="${entry.mayLead}">
        items.push({
            providerNo: "<carlos:encode value="${entry.providerNo}" context="javaScriptBlock"/>",
            role_id: "<carlos:encode value="${entry.roleId}" context="javaScriptBlock"/>",
            roleName: "<carlos:encode value="${entry.roleName}" context="javaScriptBlock"/>"
        });
        </c:if></c:forEach>

        document.addEventListener('DOMContentLoaded', function () {
            const provider = document.getElementById('primaryRoleProvider');
            if (provider) {
                provider.value = "";
            }
        });

        function primaryRoleChooseProvider() {
            $("#primaryRoleRole").find('option').remove();
            var provider = document.getElementById('primaryRoleProvider').value;
            for (var i = 0; i < items.length; i++) {
                    if(items[i].providerNo === provider && items[i].role_id !== "") {
                    // Built with DOM APIs so a role name stays text, whatever characters it holds.
                    $("#primaryRoleRole").append($('<option>').val(items[i].roleName).text(items[i].roleName));
                }
            }
        }

        function setPrimaryRole() {
            var providerNo = document.getElementById('primaryRoleProvider').value;
            var roleName = document.getElementById('primaryRoleRole').value;
            if(providerNo !== '' && roleName !== '') {
                return true;
            } else {
                alert('Please enter in a provider and a corresponding role');
                return false;
            }
        }

	/*
	 * allow the addition of a role only if the role selection does not
	 * equal any of the roles already selected for the target providers.
	 */
    function enableAddRoleButton(e) {
		// get the originally selected values from all the other
        // roles set for this provider.
	    const forms = document.getElementsByClassName(e.form.attributes.class.value);
	    const SELECTED_ROLE_VALUES = [];
	    for(let i=0;i<forms.length;i++) {
		    SELECTED_ROLE_VALUES.push(forms[i].elements.roleNew.dataset.org);
	    }

		// Compare the value being selected against the values already selected.
        // Unlock the add button if not already selected.
	    Array.from(e.form.elements).find(button => button.classList.contains('add-role')).disabled = SELECTED_ROLE_VALUES.includes(e.value);
	    SELECTED_ROLE_VALUES.length = 0;
    }
    </script>

</head>
<body onLoad="setfocus()">

<div id="header" class="navbar">
    <div class="container-fluid">
        <div class="navbar-brand"><i class="fa-solid fa-lock"></i>&nbsp;<fmt:message key="global.update"/>&nbsp;<fmt:message key="admin.admin.provider"/>&nbsp;<fmt:message key="role"/></div>
    </div>
</div>


<form name="myform" action="${pageContext.request.contextPath}/admin/ProviderRole" method="POST">

    <c:if test="${not empty roleResult or not empty roleList.withoutPrimary}">
    <div class="alert alert-info">
        <carlos:encode value="${roleResult}"/>
        <c:forEach items="${roleList.withoutPrimary}" var="provider">
        <br><span style="color:red;">WARNING: Provider <carlos:encode value="${provider}"/> requires a primary role assignment.</span>
        </c:forEach>
    </div>
    </c:if>
    <div class="card card-body bg-body-tertiary">

        <div>
            <div class="input-group">
                <input type="text" placeholder="<fmt:message key="admin.providerrole.formSearch"/>" name="keyword"
                       value="<carlos:encode value="${roleList.keyword}" context="htmlAttribute"/>"/>
                <input type="submit" class="btn btn-primary" name="search" value="<fmt:message key='admin.providerrole.filter'/>" >
            </div>
        </div>

    </div>
</form>

<table id="provTable" class="table table-striped table-hover table-sm">
    <thead>
    <tr>
        <th><fmt:message key="admin.admin.provider"/></th>
        <th><fmt:message key="admin.provider.formFirstName"/></th>
        <th><fmt:message key="admin.provider.formLastName"/></th>
        <th>
            <fmt:message key="role"/>
        </th>
        <c:if test="${roleList.primaryRolesUsed}">
        <th>
            <fmt:message key="demographic.demographiceditdemographic.primaryEMR"/> <fmt:message key="role"/>
        </th>
        </c:if>
        <th><fmt:message key="admin.providerrole.action"/></th>
    </tr>
    </thead>
    <tbody>
    <c:forEach items="${roleList.entries}" var="entry" varStatus="row">
      <form name="myform" class="myform myform-<carlos:encode value="${entry.providerNo}" context="htmlAttribute"/>" action="${pageContext.request.contextPath}/admin/ProviderRoleUpdate" method="POST" onSubmit="this.scrollPosition.value=window.scrollY">
        <tr>

              <td><carlos:encode value="${entry.providerNo}"/></td>
              <td><carlos:encode value="${entry.firstName}"/></td>
              <td><carlos:encode value="${entry.lastName}"/></td>
            <td>
              <%-- One role select per row, so each needs its own id to be labelled. The label is
                   visually hidden because the column header already carries the visible text. --%>
              <label class="visually-hidden" for="roleNew-${row.index}"><fmt:message key="role"/></label>
              <select id="roleNew-${row.index}" name="roleNew" onchange="enableAddRoleButton(this)" data-org="<carlos:encode value="${entry.roleName}" context="htmlAttribute"/>">
                    <option value="-">-</option>
                    <c:forEach items="${roleList.assignableRoles}" var="role">
                      <option value="<carlos:encode value="${role}" context="htmlAttribute"/>" ${role eq entry.roleName ? 'selected' : ''}><carlos:encode value="${role}"/></option>
                    </c:forEach>
                </select>
            </td>
            <c:if test="${roleList.primaryRolesUsed}">
            <td>
                <c:if test="${entry.primary}"><fmt:message key="global.yes"/></c:if>
            </td>
            </c:if>

            <td>
                <input type="hidden" name="scrollPosition" class="scrollPosition" />
                <input type="hidden" name="keyword" value="<carlos:encode value="${roleList.keyword}" context="htmlAttribute"/>"/>
              <input type="hidden" name="providerId" value="<carlos:encode value="${entry.providerNo}" context="htmlAttribute"/>">
                <input type="hidden" name="roleId" value="<carlos:encode value="${entry.roleId}" context="htmlAttribute"/>">
                <input type="hidden" name="roleOld"
                       value="<carlos:encode value="${entry.roleName}" context="htmlAttribute"/>">
                <div class="button-group">
                    <button type="submit" formaction="${pageContext.request.contextPath}/admin/ProviderRoleAdd" class="btn btn-primary add-role"
                           disabled="disabled"><fmt:message key="global.btnAdd"/></button>
                    <button type="submit" formaction="${pageContext.request.contextPath}/admin/ProviderRoleUpdate" class="btn btn-info update-role"
                           ${empty entry.roleId ? 'disabled' : ''}><fmt:message key="global.update"/></button>
                    <button type="submit" formaction="${pageContext.request.contextPath}/admin/ProviderRoleDelete" class="btn btn-link delete-role" style="color:red;"
                           ${empty entry.roleId ? 'disabled' : ''}><fmt:message key="global.btnDelete"/></button>
                </div>
            </td>
        </tr>
    </form>
    </c:forEach>
    </tbody>
</table>

<c:if test="${roleList.primaryRolesUsed}">
<div class="card card-body bg-body-tertiary">
       <form name="myform" action="${pageContext.request.contextPath}/admin/ProviderRoleSetPrimary" method="POST" onSubmit="this.scrollPosition.value=window.scrollY">
        <table>
            <tr>
                <td><fmt:message key="global.update"/>&nbsp;<fmt:message key="demographic.demographiceditdemographic.primaryEMR"/>&nbsp;<fmt:message key="role"/></td>
            </tr>
            <tr>
                <td>
                    <label class="form-label" for="primaryRoleProvider"><fmt:message key="admin.admin.provider"/>:</label>
                    <select id="primaryRoleProvider" name="primaryRoleProvider" onChange="primaryRoleChooseProvider()">
                        <option value=""><fmt:message key="admin.providerupdateprovider.selectBelow"/></option>
                        <c:forEach items="${roleList.providers}" var="provider">
                        <option value="<carlos:encode value="${provider.providerNo}" context="htmlAttribute"/>"><carlos:encode value="${provider.lastName},${provider.firstName}"/></option>
                        </c:forEach>
                    </select>
                </td>
            </tr>

            <tr>
                <td>
                    <label class="form-label" for="primaryRoleRole"><fmt:message key="role"/>:</label>
                    <select id="primaryRoleRole" name="primaryRoleRole">
                    </select>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="hidden" name="scrollPosition" class="scrollPosition" />
                    <input type="hidden" name="keyword" value="<carlos:encode value="${roleList.keyword}" context="htmlAttribute"/>"/>
                    <button type="submit" class="btn btn-primary set-primary-role" onClick="return setPrimaryRole();"><fmt:message key="global.update"/>&nbsp;<fmt:message key="demographic.demographiceditdemographic.primaryEMR"/>&nbsp;<fmt:message key="role"/></button>
                </td>
            </tr>
        </table>
    </form>
</div>
</c:if>

</body>
</html>

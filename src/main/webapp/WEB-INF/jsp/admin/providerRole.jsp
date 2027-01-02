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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.providerrole.formSearch" var="searchPlaceholder"/>
<fmt:message key="admin.providerrole.filter" var="filterLabel"/>
<c:set var="ctx" value="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${ctx}/images/favicon.ico"/>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/css/admin/providerRole.css"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/admin/providerRole.js" defer="defer"/>
    <title><fmt:message key="global.update"/> <fmt:message key="admin.admin.provider"/> <fmt:message key="role"/></title>
</head>
<body data-start="admin.providerRole" data-scroll-position="${carlos:forHtmlAttribute(param.scrollPosition)}">

<div id="primaryRoleItems" hidden>
    <%-- Only an active role can be made the primary role. --%>
    <c:forEach items="${roleList.entries}" var="entry"><c:if test="${entry.mayLead}">
        <span data-primary-role-item
              data-provider-no="${carlos:forHtmlAttribute(entry.providerNo)}"
              data-role-id="${carlos:forHtmlAttribute(entry.roleId)}"
              data-role-name="${carlos:forHtmlAttribute(entry.roleName)}"></span>
    </c:if></c:forEach>
</div>

<div id="header" class="navbar">
    <div class="container-fluid">
        <div class="navbar-brand"><i class="fa-solid fa-lock"></i>&nbsp;<fmt:message key="global.update"/>&nbsp;<fmt:message key="admin.admin.provider"/>&nbsp;<fmt:message key="role"/></div>
    </div>
</div>

<form name="myform" action="${ctx}/admin/ProviderRole" method="POST">

    <c:if test="${not empty roleResult or not empty roleList.withoutPrimary}">
    <div class="alert alert-info">
        <carlos:encode value="${roleResult}"/>
        <c:forEach items="${roleList.withoutPrimary}" var="provider">
        <br><span class="provider-role-warning">WARNING: Provider <carlos:encode value="${provider}"/> requires a primary role assignment.</span>
        </c:forEach>
    </div>
    </c:if>
    <div class="card card-body bg-body-tertiary">
        <div>
            <div class="input-group">
                <input type="text" placeholder="${carlos:forHtmlAttribute(searchPlaceholder)}" name="keyword"
                       value="${carlos:forHtmlAttribute(roleList.keyword)}"/>
                <input type="submit" class="btn btn-primary" name="search" value="${carlos:forHtmlAttribute(filterLabel)}">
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
        <th><fmt:message key="role"/></th>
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
      <form name="myform" class="myform myform-${carlos:forHtmlAttribute(entry.providerNo)}" action="${ctx}/admin/ProviderRoleUpdate" method="POST" data-on-submit="admin.providerRole.recordScroll">
        <tr>
              <td><carlos:encode value="${entry.providerNo}"/></td>
              <td><carlos:encode value="${entry.firstName}"/></td>
              <td><carlos:encode value="${entry.lastName}"/></td>
            <td>
              <%-- One role select per row, so each needs its own id to be labelled. The label is
                   visually hidden because the column header already carries the visible text. --%>
              <label class="visually-hidden" for="roleNew-${row.index}"><fmt:message key="role"/></label>
              <select id="roleNew-${row.index}" name="roleNew" data-on-change="admin.providerRole.toggleAddButton" data-org="${carlos:forHtmlAttribute(entry.roleName)}">
                    <option value="-">-</option>
                    <c:forEach items="${roleList.assignableRoles}" var="role">
                      <option value="${carlos:forHtmlAttribute(role)}" ${role eq entry.roleName ? 'selected' : ''}><carlos:encode value="${role}"/></option>
                    </c:forEach>
                </select>
            </td>
            <c:if test="${roleList.primaryRolesUsed}">
            <td>
                <c:if test="${entry.primary}"><fmt:message key="global.yes"/></c:if>
            </td>
            </c:if>

            <td>
                <input type="hidden" name="scrollPosition" class="scrollPosition"/>
                <input type="hidden" name="keyword" value="${carlos:forHtmlAttribute(roleList.keyword)}"/>
                <input type="hidden" name="providerId" value="${carlos:forHtmlAttribute(entry.providerNo)}">
                <input type="hidden" name="roleId" value="${carlos:forHtmlAttribute(entry.roleId)}">
                <input type="hidden" name="roleOld" value="${carlos:forHtmlAttribute(entry.roleName)}">
                <div class="button-group">
                    <button type="submit" formaction="${ctx}/admin/ProviderRoleAdd" class="btn btn-primary add-role"
                           disabled="disabled"><fmt:message key="global.btnAdd"/></button>
                    <button type="submit" formaction="${ctx}/admin/ProviderRoleUpdate" class="btn btn-info update-role"
                           ${empty entry.roleId ? 'disabled' : ''}><fmt:message key="global.update"/></button>
                    <button type="submit" formaction="${ctx}/admin/ProviderRoleDelete" class="btn btn-link delete-role provider-role-delete-btn"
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
       <form name="myform" action="${ctx}/admin/ProviderRoleSetPrimary" method="POST" data-on-submit="admin.providerRole.recordScroll">
        <table role="presentation">
            <tr>
                <td><fmt:message key="global.update"/>&nbsp;<fmt:message key="demographic.demographiceditdemographic.primaryEMR"/>&nbsp;<fmt:message key="role"/></td>
            </tr>
            <tr>
                <td>
                    <label class="form-label" for="primaryRoleProvider"><fmt:message key="admin.admin.provider"/>:</label>
                    <select id="primaryRoleProvider" name="primaryRoleProvider" data-on-change="admin.providerRole.chooseProvider">
                        <option value=""><fmt:message key="admin.providerupdateprovider.selectBelow"/></option>
                        <c:forEach items="${roleList.providers}" var="provider">
                        <option value="${carlos:forHtmlAttribute(provider.providerNo)}"><carlos:encode value="${provider.lastName},${provider.firstName}"/></option>
                        </c:forEach>
                    </select>
                </td>
            </tr>
            <tr>
                <td>
                    <label class="form-label" for="primaryRoleRole"><fmt:message key="role"/>:</label>
                    <select id="primaryRoleRole" name="primaryRoleRole"></select>
                </td>
            </tr>
            <tr>
                <td>
                    <input type="hidden" name="scrollPosition" class="scrollPosition"/>
                    <input type="hidden" name="keyword" value="${carlos:forHtmlAttribute(roleList.keyword)}"/>
                    <button type="submit" class="btn btn-primary set-primary-role" data-on-click="admin.providerRole.validatePrimary"><fmt:message key="global.update"/>&nbsp;<fmt:message key="demographic.demographiceditdemographic.primaryEMR"/>&nbsp;<fmt:message key="role"/></button>
                </td>
            </tr>
        </table>
    </form>
</div>
</c:if>

</body>
</html>

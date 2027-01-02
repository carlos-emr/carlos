<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  Page role: Renders `providerPrivilege.jsp` for the administration area.
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="encounter.LeftNavBar.AllLabs" var="allLabel"/>
<fmt:message key="global.i18n.datatablescode" var="dtLang"/>
<fmt:message key="admin.providerPrivilege.filter" var="filterLabel"/>
<fmt:message key="admin.providerPrivilege.update" var="updateLabel"/>
<fmt:message key="admin.providerPrivilege.delete" var="deleteLabel"/>
<fmt:message key="admin.providerPrivilege.add" var="addLabel"/>
<fmt:message key="admin.providerPrivilege.newSecurityObject" var="newObjectPlaceholder"/>
<c:set var="ctx" value="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${ctx}/images/favicon.ico"/>
    <title><fmt:message key="admin.providerPrivilege.title"/></title>
    <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/css/admin/providerPrivilege.css"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js" defer="defer"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/admin/providerPrivilege.js" defer="defer"/>
</head>
<body data-start="admin.providerPrivilege">

<form name="myform" action="${ctx}/admin/ProviderPrivilege" method="POST">
    <table class="provider-privilege-header-table" role="presentation">
        <tr>
            <th><c:if test="${not empty privilegeResults}">
                <div class="alert provider-privilege-alert">
                    <c:forEach items="${privilegeResults}" var="result" varStatus="row"><c:if test="${not row.first}"><br></c:if><carlos:encode value="${result}"/></c:forEach>
                </div>
                </c:if></th>
            <th class="provider-privilege-filter-cell"><fmt:message key="admin.providerPrivilege.objectNameRoleName"/>
                <input type="text" name="keyword" value="${carlos:forHtmlAttribute(page.keyword)}">
                <input type="submit" name="search" class="btn btn-secondary"
                       value="${carlos:forHtmlAttribute(filterLabel)}"></th>
        </tr>
    </table>
</form>

<h4><fmt:message key="admin.providerPrivilege.rolePrivilegeList"/></h4>
<div class="card card-body bg-body-tertiary">
    <table id="tblpp" class="table table-sm">
        <thead>
        <tr>
            <th class="provider-privilege-col-role"><fmt:message key="admin.providerPrivilege.role"/></th>
            <th class="provider-privilege-col-object"><fmt:message key="admin.providerPrivilege.objectId"/></th>
            <th class="provider-privilege-col-rights"><fmt:message key="admin.providerPrivilege.privilege"/></th>
            <th><fmt:message key="admin.providerPrivilege.priority"/></th>
            <th><fmt:message key="admin.providerPrivilege.action"/></th>
        </tr>
        </thead>
        <tbody>
        <c:forEach items="${page.entries}" var="entry" varStatus="row">
            <c:set var="rowClass" value="${row.index mod 2 == 0 ? 'provider-privilege-row-even' : 'provider-privilege-row-odd'}"/>
        <form name="myformrow${row.index}" action="${ctx}/admin/ProviderPrivilege" method="POST">
            <tr class="${rowClass}">
                <td><carlos:encode value="${entry.roleDisplayName}"/></td>
                <td><carlos:encode value="${entry.objectName}"/></td>
                <td class="provider-privilege-rights-cell">
                    <c:forEach items="${page.rights}" var="right">
                        <c:if test="${right.startsNewLine}"><br></c:if>
                        <input type="checkbox" name="privilege${carlos:forHtmlAttribute(right.code)}"
                               ${fn:contains(entry.privilege, right.code) ? 'checked' : ''}>
                        <carlos:encode value="${right.displayDesc}"/>
                    </c:forEach>
                </td>
                <td><select name="priority" class="input-min provider-privilege-priority-select">
                    <option value="">-</option>
                    <c:forEach items="${page.priorities}" var="priorityVal">
                    <option value="${carlos:forHtmlAttribute(priorityVal)}" ${entry.priority eq priorityVal ? 'selected' : ''}><carlos:encode value="${priorityVal}"/></option>
                    </c:forEach>
                </select></td>
                <td class="provider-privilege-action-cell">
                    <c:if test="${entry.editable}">
                        <input type="hidden" name="keyword" value="${carlos:forHtmlAttribute(page.keyword)}">
                        <input type="hidden" name="objectName" value="${carlos:forHtmlAttribute(entry.objectName)}">
                        <input type="hidden" name="roleUserGroup" value="${carlos:forHtmlAttribute(entry.roleUserGroup)}">
                        <input type="submit" formaction="${ctx}/admin/ProviderPrivilegeUpdate"
                               value="${carlos:forHtmlAttribute(updateLabel)}" class="btn btn-secondary update-privilege">
                        <input type="submit" formaction="${ctx}/admin/ProviderPrivilegeDelete"
                               value="${carlos:forHtmlAttribute(deleteLabel)}" class="btn btn-secondary delete-privilege">
                    </c:if>
                </td>
            </tr>
        </form>
        </c:forEach>
        </tbody>
    </table>
</div>

<c:if test="${page.fullAdmin}">
<h4><fmt:message key="admin.providerPrivilege.addRolePrivilege"/></h4>
<div class="card card-body bg-body-tertiary">
    <form name="myform2" action="${ctx}/admin/ProviderPrivilegeAdd" method="POST">
        <fmt:message key="admin.providerPrivilege.for"/>
        <select name="roleUserGroup" data-on-change="admin.providerPrivilege.roleChanged">
            <option value="">-</option>
            <c:forEach items="${page.roleNames}" var="roleName">
            <option value="${carlos:forHtmlAttribute(roleName)}"><carlos:encode value="${roleName}"/></option>
            </c:forEach>
        </select> <fmt:message key="admin.providerPrivilege.or"/> <select name="roleUserGroup1">
            <option value="">-</option>
            <c:forEach items="${page.providers}" var="provider">
            <option value="${carlos:forHtmlAttribute(provider.providerNo)}"><carlos:encode value="${provider.displayName}"/></option>
            </c:forEach>
            <c:if test="${page.superAdmin}">
            <option value="_principal">_principal</option>
            </c:if>
        </select>

        <table id="addtbl" class="table table-striped table-sm provider-privilege-table"
               data-all-label="${carlos:forHtmlAttribute(allLabel)}"
               data-language-url="${ctx}/library/DataTables/i18n/${carlos:forUriComponent(dtLang)}.json">
            <thead>
            <tr>
                <th class="provider-privilege-col-role"><fmt:message key="admin.providerPrivilege.role"/></th>
                <th class="provider-privilege-col-object"><fmt:message key="admin.providerPrivilege.objectId"/></th>
                <th class="provider-privilege-col-rights"><fmt:message key="admin.providerPrivilege.privilege"/></th>
                <th><fmt:message key="admin.providerPrivilege.priority"/></th>
                <th><fmt:message key="admin.providerPrivilege.action"/></th>
            </tr>
            </thead>
            <tbody>
            <c:forEach items="${page.securityObjects}" var="secObj">
            <tr>
                <td></td>
                <td>
                    <input type="checkbox" name="object$${carlos:forHtmlAttribute(secObj.name)}">
                    <carlos:encode value="${secObj.name}"/>
                    <c:if test="${not empty secObj.queueDescription}">
                        <carlos:encode value="${secObj.queueDescription}"/>
                    </c:if>
                </td>
                <td>
                    <c:forEach items="${page.rights}" var="right">
                        <c:if test="${right.startsNewLine}"><br></c:if>
                        <input type="checkbox"
                               name="privilege$${carlos:forHtmlAttribute(secObj.name)}$${carlos:forHtmlAttribute(right.code)}"/>
                        <carlos:encode value="${right.rawDesc}"/>
                    </c:forEach>
                </td>
                <td><select name="priority$${carlos:forHtmlAttribute(secObj.name)}" class="provider-privilege-priority-select">
                    <option value="">-</option>
                    <c:forEach items="${page.priorities}" var="priorityVal">
                    <option value="${carlos:forHtmlAttribute(priorityVal)}" ${priorityVal eq '0' ? 'selected' : ''}><carlos:encode value="${priorityVal}"/></option>
                    </c:forEach>
                </select></td>
                <td>
                    <input type="submit" value="${carlos:forHtmlAttribute(addLabel)}" class="btn btn-secondary add-privilege">
                </td>
            </tr>
            </c:forEach>
            </tbody>
        </table>
        <br>
        <table class="table table-sm provider-privilege-table" role="presentation">
            <tbody>
            <tr>
                <td class="provider-privilege-col-role"></td>
                <td class="provider-privilege-col-object">
                    <input type="text" name="object$Name1" value=""
                           placeholder="${carlos:forHtmlAttribute(newObjectPlaceholder)}">
                </td>
                <td class="provider-privilege-col-rights">
                    <c:forEach items="${page.rights}" var="right">
                        <c:if test="${right.startsNewLine}"><br></c:if>
                        <input type="checkbox" name="privilege$Name1$${carlos:forHtmlAttribute(right.code)}">
                        <carlos:encode value="${right.rawDesc}"/>
                    </c:forEach>
                </td>
                <td><fmt:message key="admin.providerPrivilege.priority"/>
                    <select name="priority$Name1" class="provider-privilege-priority-select">
                        <option value="">-</option>
                        <c:forEach items="${page.priorities}" var="priorityVal">
                        <option value="${carlos:forHtmlAttribute(priorityVal)}" ${priorityVal eq '0' ? 'selected' : ''}><carlos:encode value="${priorityVal}"/></option>
                        </c:forEach>
                    </select></td>
                <td><input type="submit" value="${carlos:forHtmlAttribute(addLabel)}" class="btn btn-secondary add-privilege"></td>
            </tr>
            </tbody>
        </table>
        <input type="hidden" name="keyword" value="${carlos:forHtmlAttribute(page.keyword)}">
    </form>
</div>
</c:if>

</body>
</html>

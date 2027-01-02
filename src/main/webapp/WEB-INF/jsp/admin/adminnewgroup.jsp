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
    The form of Add a Group. After the Delete of Search/Edit/Delete Groups, which ScheduleGroupController performs, it says
    that the members are gone instead (membersDeleted).
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.adminNewGroup.msgGroupIsRequired" var="groupRequiredMsg"/>
<fmt:message key="admin.adminnewgroup.msgChooseProviders" var="chooseProvidersMsg"/>
<fmt:message key="admin.adminmygroup.formGroupNo" var="groupNoPlaceholder"/>
<fmt:message key="admin.adminnewgroup.titleGroupName" var="groupNameTitle"/>
<fmt:message key="admin.adminnewgroup.btnSubmit" var="saveLabel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.adminnewgroup.title"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/css/admin/scheduleGroup.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/admin/newGroup.js" defer="defer"/>
</head>

<body>
<form name="UPDATEPRE" method="post" action="${pageContext.request.contextPath}/admin/AdminSaveMyGroup"
      data-start="admin.newGroup"
      data-on-submit="admin.newGroup.validate"
      data-group-required-msg="${carlos:forHtmlAttribute(groupRequiredMsg)}"
      data-choose-providers-msg="${carlos:forHtmlAttribute(chooseProvidersMsg)}">
    <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>">

    <c:choose>
        <c:when test="${membersDeleted}">
            <br>
            <div class="alert alert-success">
                <strong><fmt:message key="admin.adminnewgroup.msgSuccess"/></strong> <fmt:message key="admin.adminnewgroup.msgDeleteSuccess"/>
            </div>

            <a href="${pageContext.request.contextPath}/admin/ViewAdminDisplayMyGroup" class="btn btn-primary"><fmt:message key="admin.admindisplaymygroup.btnViewGroupList"/></a>

            <a href="${pageContext.request.contextPath}/admin/AdminNewGroup" class="btn btn-secondary"><fmt:message key="admin.admindisplaymygroup.btnSubmit2"/></a>
        </c:when>
        <c:otherwise>
            <h3><fmt:message key="admin.adminnewgroup.description"/></h3>

            <input type="text" name="mygroup_no" size="10" maxlength="10"
                   placeholder="${carlos:forHtmlAttribute(groupNoPlaceholder)}"
                   title="${carlos:forHtmlAttribute(groupNameTitle)}">
            <small><fmt:message key="admin.adminnewgroup.msgMaxChars"/></small>

            <table class="table table-sm table-hover">
                <thead>
                <tr class="btn-inverse">
                    <th></th>
                    <th><fmt:message key="admin.admindisplaymygroup.formProviderName"/></th>
                </tr>
                </thead>

                <tbody>
                <c:forEach var="provider" items="${page.providers}" varStatus="row">
                    <tr class="${row.count % 2 == 0 ? '' : 'table-info'}">
                        <td class="admin-group-select-col-centered">
                            <input type="checkbox" name="data" value="${row.count}"
                                   aria-label="${carlos:forHtmlAttribute(provider.lastName)}, ${carlos:forHtmlAttribute(provider.firstName)}">
                            <input type="hidden" name="provider_no${row.count}" value="${carlos:forHtmlAttribute(provider.providerNo)}">
                            <input type="hidden" name="last_name${row.count}" value="${carlos:forHtmlAttribute(provider.lastName)}">
                            <input type="hidden" name="first_name${row.count}" value="${carlos:forHtmlAttribute(provider.firstName)}">
                        </td>
                        <td><carlos:encode value="${provider.lastName}"/>, <carlos:encode value="${provider.firstName}"/></td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>

            <input type="submit" name="Submit" class="btn btn-primary"
                   value="${carlos:forHtmlAttribute(saveLabel)}">

            <a href="${pageContext.request.contextPath}/admin/ViewAdminDisplayMyGroup" class="btn btn-secondary"><fmt:message key="global.btnCancel"/></a>
        </c:otherwise>
    </c:choose>
</form>
</body>
</html>

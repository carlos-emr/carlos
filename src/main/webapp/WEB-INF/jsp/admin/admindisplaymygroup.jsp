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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.admindisplaymygroup.btnSubmit1" var="deleteLabel"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.admindisplaymygroup.title"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/css/admin/scheduleGroup.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/admin/displayMyGroup.js" defer="defer"/>
</head>

<body>
<form name="UPDATEPRE" id="groupForm" method="post" ACTION="${pageContext.request.contextPath}/admin/AdminNewGroupDeleteMembers"
      data-start="admin.displayMyGroup"
      data-on-submit="admin.displayMyGroup.validate"
      data-select-provider-msg="please select provider(s)">
    <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>">

    <h3><fmt:message key="admin.admin.btnSearchGroupNoRecords"/></h3>

    <table class="table table-sm table-hover">
        <thead>
        <tr class="btn-inverse">
            <th></th>
            <th><fmt:message key="admin.adminmygroup.formGroupNo"/></th>
            <th><fmt:message key="admin.admindisplaymygroup.formProviderName"/></th>
        </tr>
        </thead>

        <tbody>
        <c:forEach var="member" items="${page.members}">
            <tr class="${member.shaded ? 'table-info' : ''}">
                <td class="admin-group-select-col">
                    <input type="checkbox"
                           name="${carlos:forHtmlAttribute(member.checkboxName)}"
                           value="${carlos:forHtmlAttribute(member.groupNo)}"
                           aria-label="${carlos:forHtmlAttribute(member.providerName)}">
                </td>
                <td><carlos:encode value="${member.groupNo}"/></td>
                <td><carlos:encode value="${member.providerName}"/></td>
            </tr>
        </c:forEach>
        </tbody>
    </table>

    <input TYPE="submit" class="btn btn-danger"
           value="${carlos:forHtmlAttribute(deleteLabel)}"
           size="7">

    <a href="${pageContext.request.contextPath}/admin/AdminNewGroup" class="btn btn-primary"><fmt:message key="admin.admindisplaymygroup.btnSubmit2"/></a>
</form>
</body>
</html>

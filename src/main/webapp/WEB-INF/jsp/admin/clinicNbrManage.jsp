<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos

    SPDX-License-Identifier: GPL-2.0-or-later
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<security:oscarSec roleName="${sessionScope.userrole},${sessionScope.user}" objectName="_admin" rights="r" reverse="true">
    <c:redirect url="/securityError?type=_admin"/>
</security:oscarSec>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8">
    <title><fmt:message key="admin.clinicNbrManage.titlePrefix"/> <carlos:encode value="${clinicNbrModel.startTime}" context="html"/></title>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/bootstrap/5.3.8/css/bootstrap.min.css">
    <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/clinic-nbr-manage.js" defer></script>
</head>
<body class="p-3">
<%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>

<div class="container-fluid" id="clinicNbrManageApp"
     data-endpoint="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/admin/clinicNbrManage">

    <section class="mb-4">
        <h2 class="h5"><fmt:message key="admin.clinicNbrManage.removeCode"/></h2>
        <form id="removeNbrForm" method="post"
              action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/admin/clinicNbrManage">
            <div class="mb-2">
                <label class="form-label" for="xml_p_nbr">
                    <fmt:message key="admin.clinicNbrManage.currentCodes"/>
                </label>
                <select id="xml_p_nbr" name="xml_p_nbr" class="form-select">
                    <c:forEach var="entry" items="${clinicNbrModel.options}">
                        <option value="${carlos:forHtmlAttribute(entry.id)}"><carlos:encode value="${entry.nbrValue}" context="html"/> | <carlos:encode value="${entry.nbrString}" context="html"/></option>
                    </c:forEach>
                </select>
            </div>
            <fmt:message key="admin.clinicNbrManage.removeSelected" var="removeSelectedLabel"/>
            <input type="submit" name="subbutton" class="btn btn-danger btn-sm"
                   value="${carlos:forHtmlAttribute(removeSelectedLabel)}"/>
        </form>
    </section>

    <section>
        <h2 class="h5"><fmt:message key="admin.clinicNbrManage.addCode"/></h2>
        <form id="addNbrForm" method="post"
              action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/admin/clinicNbrManage">
            <div class="mb-2">
                <label class="form-label" for="nbr_value">
                    <fmt:message key="admin.clinicNbrManage.value"/>
                </label>
                <input type="text" id="nbr_value" name="nbr_value" class="form-control" maxlength="11"/>
            </div>
            <div class="mb-2">
                <label class="form-label" for="nbr_string">
                    <fmt:message key="admin.clinicNbrManage.description"/>
                </label>
                <input type="text" id="nbr_string" name="nbr_string" class="form-control"/>
            </div>
            <fmt:message key="admin.clinicNbrManage.addNewCode" var="addNewCodeLabel"/>
            <input type="submit" name="subbutton" class="btn btn-primary btn-sm"
                   value="${carlos:forHtmlAttribute(addNewCodeLabel)}"/>
        </form>
    </section>
</div>
</body>
</html>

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
<security:oscarSec roleName="${__roleName}" objectName="_admin" rights="r" reverse="true">
    <c:redirect url="${pageContext.request.contextPath}/logoutPage"/>
</security:oscarSec>
<!DOCTYPE html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
    <link href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">
    <title><fmt:message key="admin.clinicNbrManage.titlePrefix"/> <carlos:encode value="${clinicNbrModel.startTime}"/></title>
</head>
<body class="p-3">
<%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>

<div id="clinicNbrManageRoot"
     class="container-fluid"
     data-endpoint="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/admin/clinicNbrManage"
     data-context-path="${carlos:forHtmlAttribute(pageContext.request.contextPath)}">

    <h3 class="mb-4"><fmt:message key="admin.clinicNbrManage.titlePrefix"/> <carlos:encode value="${clinicNbrModel.startTime}"/></h3>

    <section class="card mb-4">
        <div class="card-header">
            <h4 class="h5 mb-0"><fmt:message key="admin.clinicNbrManage.removeCode"/></h4>
        </div>
        <div class="card-body">
            <form id="clinicNbrRemoveForm" method="post" action="">
                <div class="mb-3">
                    <label for="xml_p_nbr" class="form-label">
                        <fmt:message key="admin.clinicNbrManage.currentCodes"/>
                    </label>
                    <select id="xml_p_nbr" name="xml_p_nbr" class="form-select">
                        <c:forEach var="nbr" items="${clinicNbrModel.nbrList}">
                            <option value="${carlos:forHtmlAttribute(nbr.id)}"><carlos:encode value="${nbr.nbrValue} | ${nbr.nbrString}"/></option>
                        </c:forEach>
                    </select>
                </div>
                <input type="submit" name="subbutton" value="<fmt:message key='admin.clinicNbrManage.removeSelected'/>" class="btn btn-danger">
            </form>
        </div>
    </section>

    <section class="card">
        <div class="card-header">
            <h4 class="h5 mb-0"><fmt:message key="admin.clinicNbrManage.addCode"/></h4>
        </div>
        <div class="card-body">
            <form id="clinicNbrAddForm" method="post" action="">
                <div class="mb-3">
                    <label for="nbr_value" class="form-label">
                        <fmt:message key="admin.clinicNbrManage.value"/>
                    </label>
                    <input id="nbr_value" type="text" name="nbr_value" class="form-control"/>
                </div>
                <div class="mb-3">
                    <label for="nbr_string" class="form-label">
                        <fmt:message key="admin.clinicNbrManage.description"/>
                    </label>
                    <input id="nbr_string" type="text" name="nbr_string" class="form-control"/>
                </div>
                <input type="submit" name="subbutton" value="<fmt:message key='admin.clinicNbrManage.addNewCode'/>" class="btn btn-primary">
            </form>
        </div>
    </section>
</div>

<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/clinic-nbr-manage.js" defer></script>
</body>
</html>

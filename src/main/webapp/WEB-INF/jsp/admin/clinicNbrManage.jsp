<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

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

    SPDX-License-Identifier: GPL-3.0-or-later
--%>
<%--
  Purpose: Scriptlet-free administration page for managing clinic RMA NBR codes.
  Paired action: ViewClinicNbrManageController populates clinicNbrManageViewModel, roleName, pageLang.
  Mutation endpoint: POST /admin/clinicNbrManage via external CSP-safe script js/clinic-nbr-manage.js.
  @since 2026-12-19
--%>
<%@ page language="java" contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.clinicNbrManage.removeSelected" var="removeSelectedLabel"/>
<fmt:message key="admin.clinicNbrManage.addNewCode" var="addNewCodeLabel"/>

<security:oscarSec roleName="${roleName}" objectName="_admin" rights="r" reverse="true">
    <c:redirect url="/securityError?type=_admin"/>
</security:oscarSec>

<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(not empty pageLang ? pageLang : pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
    <title><fmt:message key="admin.clinicNbrManage.titlePrefix"/> <carlos:encode value="${clinicNbrManageViewModel.serverStartTime}" context="html"/></title>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/bootstrap/5.3.8/css/bootstrap.min.css">
</head>
<body class="bg-light">
<%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>

<main class="container py-4" id="clinicNbrManageApp"
      data-endpoint="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/admin/clinicNbrManage">
    <header class="mb-4">
        <h1 class="h4 mb-1">
            <fmt:message key="admin.clinicNbrManage.titlePrefix"/>
            <span class="text-muted fw-normal">
                <carlos:encode value="${clinicNbrManageViewModel.serverStartTime}" context="html"/>
            </span>
        </h1>
    </header>

    <div id="clinicNbrFeedback" class="alert d-none" role="alert"></div>

    <div class="row g-4">
        <section class="col-md-6">
            <div class="card shadow-sm h-100">
                <div class="card-header">
                    <h2 class="h6 mb-0"><fmt:message key="admin.clinicNbrManage.removeCode"/></h2>
                </div>
                <div class="card-body">
                    <form id="clinicNbrRemoveForm" method="post"
                          action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/admin/clinicNbrManage">
                        <div class="mb-3">
                            <label for="xml_p_nbr" class="form-label">
                                <fmt:message key="admin.clinicNbrManage.currentCodes"/>
                            </label>
                            <select id="xml_p_nbr" name="xml_p_nbr" class="form-select">
                                <c:forEach var="option" items="${clinicNbrManageViewModel.clinicNbrOptions}">
                                    <option value="${carlos:forHtmlAttribute(option.id)}"><carlos:encode value="${option.nbrValue}" context="html"/> | <carlos:encode value="${option.nbrString}" context="html"/></option>
                                </c:forEach>
                            </select>
                        </div>
                        <input type="submit" class="btn btn-outline-danger"
                               value="${carlos:forHtmlAttribute(removeSelectedLabel)}"
                               onclick="return removeCode(this);">
                    </form>
                </div>
            </div>
        </section>

        <section class="col-md-6">
            <div class="card shadow-sm h-100">
                <div class="card-header">
                    <h2 class="h6 mb-0"><fmt:message key="admin.clinicNbrManage.addCode"/></h2>
                </div>
                <div class="card-body">
                    <form id="clinicNbrAddForm" method="post"
                          action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/admin/clinicNbrManage">
                        <div class="mb-3">
                            <label for="nbr_value" class="form-label">
                                <fmt:message key="admin.clinicNbrManage.value"/>
                            </label>
                            <input type="text" id="nbr_value" name="nbr_value" maxlength="11"
                                   class="form-control" autocomplete="off">
                        </div>
                        <div class="mb-3">
                            <label for="nbr_string" class="form-label">
                                <fmt:message key="admin.clinicNbrManage.description"/>
                            </label>
                            <input type="text" id="nbr_string" name="nbr_string"
                                   class="form-control" autocomplete="off">
                        </div>
                        <input type="submit" class="btn btn-primary"
                               value="${carlos:forHtmlAttribute(addNewCodeLabel)}"
                               onclick="return addCode(this);">
                    </form>
                </div>
            </div>
        </section>
    </div>
</main>

<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/clinic-nbr-manage.js" defer></script>
</body>
</html>

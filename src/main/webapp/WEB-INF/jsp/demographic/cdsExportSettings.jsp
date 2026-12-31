<%--
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
--%>
<%--
    Administrators manage clinic chart export and delivery. The enabled and allowUnprotected
    checkboxes, namespace, clinic, contact, audit, recipient and certificate controls use
    request attributes of the same names and are posted with apiVersion.
    @since 2026-12-29
--%>
<%@ page contentType="text/html; charset=UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:setBundle basename="cdsExportMessages" var="cdsx"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.response.locale.language)}">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title><fmt:message key="settings.title" bundle="${cdsx}"/></title>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctx)}/library/bootstrap/5.3.8/css/bootstrap.min.css">
</head>
<body class="bg-body-tertiary">
<main class="container py-4">
<div class="col-lg-8 mx-auto">
    <a href="${carlos:forHtmlAttribute(ctx)}/form/cdsExport"><fmt:message key="title" bundle="${cdsx}"/></a>
    <h1 class="h3 mt-3"><fmt:message key="settings.title" bundle="${cdsx}"/></h1>
    <p><fmt:message key="settings.intro" bundle="${cdsx}"/></p>
    <form method="post" class="card card-body p-4" action="${carlos:forHtmlAttribute(ctx)}/form/cdsExportSettings">
        <input type="hidden" name="apiVersion" value="2">
        <label class="form-check form-switch mb-3">
            <input type="checkbox" class="form-check-input" name="enabled" value="yes" <c:if test="${enabled}">checked</c:if>>
            <fmt:message key="settings.enabled" bundle="${cdsx}"/>
        </label>
        <c:forTokens items="namespace,clinic,contact,audit,recipient" delims="," var="field">
            <label for="${carlos:forHtmlAttribute(field)}" class="form-label fw-semibold"><fmt:message key="settings.${field}" bundle="${cdsx}"/></label>
            <input type="text" class="form-control mb-3" name="${carlos:forHtmlAttribute(field)}" id="${carlos:forHtmlAttribute(field)}"
                   required value="${carlos:forHtmlAttribute(requestScope[field])}" maxlength="${field == 'clinic' ? 512 : (field == 'namespace' or field == 'recipient' ? 128 : 4096)}">
        </c:forTokens>
        <label for="certificate" class="form-label fw-semibold"><fmt:message key="settings.certificate" bundle="${cdsx}"/></label>
        <textarea class="form-control font-monospace mb-3" id="certificate" name="certificate" rows="3" maxlength="18000"><carlos:encode value="${certificate}"/></textarea>
        <label class="form-check mb-3">
            <input type="checkbox" class="form-check-input" name="allowUnprotected" value="yes" <c:if test="${allowUnprotected}">checked</c:if>>
            <fmt:message key="settings.allow" bundle="${cdsx}"/>
        </label>
        <div><button class="btn btn-primary" type="submit"><fmt:message key="settings.save" bundle="${cdsx}"/></button></div>
    </form>
</div>
</main>
</body>
</html>

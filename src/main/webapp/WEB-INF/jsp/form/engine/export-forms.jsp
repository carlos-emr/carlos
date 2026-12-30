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
    Export an installed form as PDF, FHIR R4 or package-defined XML. The plans and
    patientSets request attributes populate the selectors. POST sends apiVersion, choice,
    either patient or patientSet, optional includeIncompleteXml and includeSourceFhir, and acknowledged for the download.
    @since 2026-12-29
--%>
<%@ page contentType="text/html; charset=UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="cdsExportMessages"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.response.locale.language)}">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title><fmt:message key="forms.title"/></title>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctx)}/library/bootstrap/5.3.8/css/bootstrap.min.css">
    <script defer src="${carlos:forHtmlAttribute(ctx)}/js/export-forms.js" integrity="sha384-ZKkK/EepSxHo4hXFsmo9wb4oDOBSVuk+Zzw0ZCm77+eFsnYliTvTP5CmifDC+6kA"></script>
</head>
<body class="bg-body-tertiary">
<main class="container py-4">
<div class="col-lg-8 mx-auto">
    <a href="${carlos:forHtmlAttribute(ctx)}/form/cdsExport"><fmt:message key="title"/></a>
    <h1 class="h3 mt-3"><fmt:message key="forms.title"/></h1>
    <p><fmt:message key="forms.intro"/></p>
    <c:if test="${empty plans}"><p role="status" class="alert alert-info"><fmt:message key="forms.empty"/></p></c:if>
    <form class="card card-body p-4" method="post" action="${carlos:forHtmlAttribute(ctx)}/form/exportForms">
        <input type="hidden" name="apiVersion" value="1">
        <fieldset <c:if test="${empty plans}">disabled</c:if>>
            <label for="choice" class="form-label fw-semibold"><fmt:message key="forms.format"/></label>
            <select id="choice" name="choice" class="form-select mb-4" required>
                <option value=""><fmt:message key="forms.choose"/></option>
                <c:forEach items="${plans}" var="plan">
                    <optgroup label="${carlos:forHtmlAttribute(plan.title)} ${carlos:forHtmlAttribute(plan.edition)}">
                        <option value="${carlos:forHtmlAttribute(plan.id)}/pdf"><carlos:encode value="${plan.title}"/> · PDF</option>
                        <option value="${carlos:forHtmlAttribute(plan.id)}/fhir"><carlos:encode value="${plan.title}"/> · FHIR R4</option>
                        <c:forEach items="${plan.formats}" var="format">
                            <option value="${carlos:forHtmlAttribute(plan.id)}/xml-${carlos:forHtmlAttribute(format.key)}"><carlos:encode value="${plan.title}"/> · <carlos:encode value="${format.title}"/></option>
                        </c:forEach>
                    </optgroup>
                </c:forEach>
            </select>
            <div class="row g-3 mb-4 align-items-end">
                <div class="col-sm"><label for="patient" class="form-label fw-semibold"><fmt:message key="forms.patient"/></label>
                    <input id="patient" name="patient" class="form-control" inputmode="numeric" pattern="[1-9][0-9]{0,9}"></div>
                <div class="col-sm-auto pb-1"><fmt:message key="forms.or"/></div>
                <div class="col-sm"><label for="patientSet" class="form-label fw-semibold"><fmt:message key="forms.set"/></label>
                    <select id="patientSet" name="patientSet" class="form-select">
                        <option value="">—</option>
                        <c:forEach items="${patientSets}" var="group">
                            <option value="${carlos:forHtmlAttribute(group)}"><carlos:encode value="${group}"/></option>
                        </c:forEach>
                    </select></div>
            </div>
            <div id="xmlOptions" class="border rounded p-3 mb-4">
                <div class="form-check">
                    <input type="checkbox" class="form-check-input" id="includeIncompleteXml" name="includeIncompleteXml"
                           value="yes" autocomplete="off" aria-describedby="xmlHelp">
                    <label class="form-check-label fw-semibold" for="includeIncompleteXml"><fmt:message key="forms.includeIncompleteXml"/></label>
                </div>
                <p id="xmlHelp" class="form-text mb-0"><fmt:message key="forms.xmlHelp"/></p>
                <div class="form-check mt-3">
                    <input type="checkbox" class="form-check-input" id="includeSourceFhir" name="includeSourceFhir"
                           value="yes" autocomplete="off" aria-describedby="sourceHelp">
                    <label class="form-check-label fw-semibold" for="includeSourceFhir"><fmt:message key="forms.includeSourceFhir"/></label>
                </div>
                <p id="sourceHelp" class="form-text mb-0"><fmt:message key="forms.sourceHelp"/></p>
            </div>
            <div class="alert alert-warning"><label class="form-check">
                <input type="checkbox" class="form-check-input" name="acknowledged" value="yes" required>
                <fmt:message key="forms.warning"/>
            </label></div>
            <button class="btn btn-primary" type="submit"><fmt:message key="forms.download"/></button>
        </fieldset>
    </form>
    <p class="text-secondary mt-3"><fmt:message key="forms.result"/></p>
</div>
</main>
</body>
</html>

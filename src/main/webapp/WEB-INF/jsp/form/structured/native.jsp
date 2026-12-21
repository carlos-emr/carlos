<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    SPDX-License-Identifier: AGPL-3.0-only

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as
    published by the Free Software Foundation, version 3 of the License.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program. If not, see <https://www.gnu.org/licenses/>.

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<c:set var="frame" value="${requestScope.structuredForm}"/>
<!doctype html>
<html lang="${carlos:forHtmlAttribute(frame.language())}">
<head>
    <meta charset="utf-8">
    <title><carlos:encode value="${frame.title()}"/></title>
    <link rel="icon" href="${carlos:forHtmlAttribute(ctx)}/images/favicon.ico">
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctx)}/library/flatpickr/flatpickr.min.css?v=2" integrity="sha384-BsTRzV1+N+ZzEfdQXjeZEQUNpyxqNCHf21W8JNrsoc76UfjxycuiMU7atd8eMzil">
    <script defer src="${carlos:forHtmlAttribute(ctx)}/library/flatpickr/flatpickr.min.js?v=2" integrity="sha384-0DtMdCQCFL8O5lXJYl4eGBuRsCtqCfnkUr/L//e5gjGSBLG5U2ITNQ4YJq1pD1mE"></script>
    <c:if test="${frame.language().split('-')[0] eq 'es'}">
        <script defer src="${carlos:forHtmlAttribute(ctx)}/library/flatpickr/l10n/es.js?v=2" integrity="sha384-X8jiY4hkvr++s6V9ffdLyq6AzUjZTuxoi4a13od1eXCoxh40z3Ud7skAWyCbdAx9"></script>
    </c:if>
    <c:if test="${frame.language().split('-')[0] eq 'fr'}">
        <script defer src="${carlos:forHtmlAttribute(ctx)}/library/flatpickr/l10n/fr.js?v=2" integrity="sha384-f0/T54Pmc8t5I/N+9oJFQbXBAOAyEvPHfb5I5ZZLWR9JqPXDUKXCgvMG4Ta2wNwA"></script>
    </c:if>
    <c:if test="${frame.language().split('-')[0] eq 'pl'}">
        <script defer src="${carlos:forHtmlAttribute(ctx)}/library/flatpickr/l10n/pl.js?v=2" integrity="sha384-UvlbEwqoCbeeUZepHVWaswz69it+7/vc8UVLvyIqxndFlH2n1gFXEW1kq2zhFbDL"></script>
    </c:if>
    <c:if test="${frame.language().split('-')[0] eq 'pt'}">
        <script defer src="${carlos:forHtmlAttribute(ctx)}/library/flatpickr/l10n/pt.js?v=2" integrity="sha384-ZLWG4v4C8y8fgKaaWyBv9mx2aT/7MDqO1+c2ObJuZtzxJPB3PTdwUXS5bIoDLe4T"></script>
    </c:if>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctx)}/css/native-forms/screen.css" integrity="sha384-iVD5JVOIT1pdIF0LX6shuoHyjtHEDxvW1656JbnnTImZeohKPJo+vFWpL0s2dueA">
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctx)}/css/native-forms/geometry.css" integrity="sha384-VsiMpfOu3HysczH9sl/nzyQlnftH7gP2xD1oviSiMsiS9NkgcwQK5qUXMujz0jxo">
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctx)}/css/native-forms/navigation.css" integrity="sha384-pHhmv5P41cz3NWhrtO/bRGBAdlZ/I8PbEikWDs+S0pRNZUbhc1pk+koDJdvZHncJ">
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctx)}/css/native-forms/rehab.css" integrity="sha384-h1RqupwDRH5QGmBy9izz2Fdjg0HNUoY4xuUF3X8V5PgA6HB6OqYRCHPnISYUdJRM">
    <script defer src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/form/form-completion.js?v=3" integrity="sha384-vU0vntY7QfcnOlPBu5SXKj/K3ERd1w+gde/tcIlsWRuB1IJmFPKYNXUkgLKaRDrg"></script>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/js/native-forms/definition.js" integrity="sha384-khJITKeHCPTsTd1iLuRKDcRqPUehlzJyds6WeYlQfRMNaDe7rIMviAsXzQk6r95d"></script>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/js/native-forms/geometry.js" integrity="sha384-8Yvb85x7IormESZ4dSCtRK0HAIqwRiIpBfnyQHATHLwIpzhpbh2ouiAdV+XHjNd7"></script>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/js/native-forms/navigation.js" integrity="sha384-DkUquefzJUOuiHq7pX391JpiHfIHzFsqBh0rQSnYpYYIaMLGcJ+pp3VabcLUW9G0"></script>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/js/native-forms/view.js" integrity="sha384-nBG57nn5Af8B11dPNWEi26Xgw5uEd5zeuRNKCDIxXF8YZ2/6ZCagFi2qTeZwf6Rt"></script>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/js/native-forms/rules.js" integrity="sha384-bPYFb3nGi4H+bVBpd4iXZz6TutdR8+pj2fui5I3KoXW6PQqRm2rBwU8k+6yhheeC"></script>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/js/native-forms/changes.js" integrity="sha384-yyA5dG6oE+t5tpjdm5KuRxkz+kacJWPiHN8dzHCCnRmjL917eazz7JVQIC4oGLJH"></script>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/js/native-forms/rehab.js" integrity="sha384-5fvPPHElNBLMPOJCrY+b1OFwiHVlZvzZZ/xRaAi+OxUjL+H4VYs3AKiPcSF5IRGJ"></script>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/js/native-forms/calendar.js" integrity="sha384-apSceHlTrmCOsqzXfEXdxNukHM2SS+34sVLZbQnMjD9XP2rfbcAqgeWlQ/KL4lxg"></script>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/js/native-forms/tools.js?v=3" integrity="sha384-WT76bzglYGNTrCgJGpQTjoRMw2hUInGY5JQX3RI67YC/uDyCzlqUWBZGqtxUk+XL"></script>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/js/native-forms/actions.js" integrity="sha384-ecwx56R+eFcNHo3OZSCBkRAN7v7zP9l/B24w/uR3EE4vTk1H1IFtjNUeADZ9ZtiW"></script>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/js/native-forms/native.js?v=6" integrity="sha384-CBqcV99z4/NcmZsHnBHwS0v2Bi/OmxsKx8l78C7iNBfMo0py9lL1D09KRme6mWhK"></script>
</head>
<body>
<main class="container-fluid p-0" aria-labelledby="form-title">
    <h1 class="visually-hidden" id="form-title"><carlos:encode value="${frame.title()}"/></h1>
    <nav id="pages" class="nav" aria-label="Form pages" hidden></nav>
    <div id="brand" hidden></div>
    <aside id="warnings" class="alert alert-warning" aria-label="Stored answers" hidden></aside>
    <div id="status" class="alert alert-info py-1 px-2 mb-1" role="alert">Loading the form. If this message remains, reopen the form or contact support.</div>
    <noscript>This form requires JavaScript. No changes have been saved.</noscript>
    <form id="native-form" aria-labelledby="form-title" method="post" action="${carlos:forHtmlAttribute(ctx)}/form/formname" autocomplete="off" inert>
        <input type="hidden" name="demographic_no" value="${carlos:forHtmlAttribute(frame.patient())}">
        <input type="hidden" name="formCreated" value="${carlos:forHtmlAttribute(frame.created())}">
        <input type="hidden" name="form_class" value="${carlos:forHtmlAttribute(frame.formClass())}">
        <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(frame.link())}">
        <input type="hidden" name="formId" value="${carlos:forHtmlAttribute(frame.source())}">
        <input type="hidden" name="submit" value="exit">
        <input type="hidden" name="studyID" value="${carlos:forHtmlAttribute(frame.studyId())}">
        <input type="hidden" name="structuredEditor" value="${carlos:forHtmlAttribute(frame.editor())}">
        <input type="hidden" name="confirmedIncomplete" value="">
        <div id="sheet"></div>
    </form>
</main>
<div id="structured-data" hidden data-payload="${carlos:forHtmlAttribute(frame.scriptData())}"></div>
</body>
</html>

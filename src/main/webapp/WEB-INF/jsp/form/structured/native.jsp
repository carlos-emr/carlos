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
    <title><c:out value="${frame.title()}"/></title>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctx)}/library/flatpickr/flatpickr.min.css" integrity="sha384-RkASv+6KfBMW9eknReJIJ6b3UnjKOKC5bOUaNgIY778NFbQ8MtWq9Lr/khUgqtTt">
    <script defer src="${carlos:forHtmlAttribute(ctx)}/library/flatpickr/flatpickr.min.js" integrity="sha384-5JqMv4L/Xa0hfvtF06qboNdhvuYXUku9ZrhZh3bSk8VXF0A/RuSLHpLsSV9Zqhl6"></script>
    <c:if test="${frame.language().split('-')[0] eq 'es'}">
        <script defer src="${carlos:forHtmlAttribute(ctx)}/library/flatpickr/l10n/es.js" integrity="sha384-j/aEP2b+3OKmGqank2qCSosSrlrF9jpIpdgApXq2ryJYBpLSbEi63/PDdL+rKmcQ"></script>
    </c:if>
    <c:if test="${frame.language().split('-')[0] eq 'fr'}">
        <script defer src="${carlos:forHtmlAttribute(ctx)}/library/flatpickr/l10n/fr.js" integrity="sha384-G+W4MJlWkqyxrTEDGqlYx0mcjIOCc60/SvgTHEM8GSs85gMIzcJ2FERdERxhEJ88"></script>
    </c:if>
    <c:if test="${frame.language().split('-')[0] eq 'pl'}">
        <script defer src="${carlos:forHtmlAttribute(ctx)}/library/flatpickr/l10n/pl.js" integrity="sha384-W0DNcxEk6/n5JfjgytuutdTkGD5dFcAQOqDuhxNIi3obt6P07XYspdjhAFJAA5f9"></script>
    </c:if>
    <c:if test="${frame.language().split('-')[0] eq 'pt'}">
        <script defer src="${carlos:forHtmlAttribute(ctx)}/library/flatpickr/l10n/pt.js" integrity="sha384-agbVpcY312cNMSL1b3CUo060bj9FmbwUX8HUCNSE17+jOU/en4yz3w9ro9IWVusF"></script>
    </c:if>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctx)}/css/native-forms/screen.css" integrity="sha384-VaRzUaOIcS2CvLlDg6EMGJ16Mg8uF90dx79ncZHXuJPJywvWAdaKW0b6+hHZVxwp">
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctx)}/css/native-forms/geometry.css" integrity="sha384-Q4H350vD7EFQmqxhRtk05x0tdBm90ckTIimmuPgBwaDWN1bjuBJM632mtxyS7GR/">
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctx)}/css/native-forms/navigation.css" integrity="sha384-pHhmv5P41cz3NWhrtO/bRGBAdlZ/I8PbEikWDs+S0pRNZUbhc1pk+koDJdvZHncJ">
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctx)}/css/native-forms/rehab.css" integrity="sha384-h1RqupwDRH5QGmBy9izz2Fdjg0HNUoY4xuUF3X8V5PgA6HB6OqYRCHPnISYUdJRM">
    <script defer src="${carlos:forHtmlAttribute(ctx)}/js/native-forms/definition.js" integrity="sha384-z/U1sYq5jxkxN4UspLSfoalcQ4kQ3BIfKxYNscG1NJMZWbOd3o1U27hqRPg3s9PG"></script>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/js/native-forms/geometry.js" integrity="sha384-9NLl9Q9U0K9PMc3an5qpw+A4Rn76dV5nX8yS2iyALW+0VjgGghoGrXkig6nGrsWE"></script>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/js/native-forms/navigation.js" integrity="sha384-jw1lpvbsKZJ+PnOTfbgSwsM0cMx+Mnoh+lupL+TB4ZTiRMSpdDyRd7WD5jjb0BN2"></script>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/js/native-forms/view.js" integrity="sha384-pnMpD/kDs9jiW2MYypurk4OGePAoYqR9ejhdSVnDbv3VysLVkoM1f1XUkpFGxskJ"></script>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/js/native-forms/rules.js" integrity="sha384-KjolAAAWccW3HqQ9MoIu8EyaHcFMapbhLitPkNuJR34oCTTsZKKXKzIUK3Ivu2gk"></script>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/js/native-forms/changes.js" integrity="sha384-veJeM1Q1GVpnQM2SCuzapx9KhWOML4S11xlJ5ECjVoStH97UJ4xBEeqOXU84rwBE"></script>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/js/native-forms/rehab.js" integrity="sha384-FMmlImCOhewYfNWee9VA7LQJd84fEOL+ErFzeLUXVY749MWabuwxRPF5G1z3mRs3"></script>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/js/native-forms/calendar.js" integrity="sha384-PEC0FRGM8DkwV86FXLoins/EDBXyHtDip6kLeatbCcNtyuFQsXqPCGfuH3BgflIW"></script>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/js/native-forms/tools.js" integrity="sha384-Z5B5CdI7Oi+numfyxgA6hJy/eU4CwBoyymvtw2ls40mWh55da/d6NFi/+ALeTX8c"></script>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/js/native-forms/actions.js" integrity="sha384-ecwx56R+eFcNHo3OZSCBkRAN7v7zP9l/B24w/uR3EE4vTk1H1IFtjNUeADZ9ZtiW"></script>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/js/native-forms/native.js" integrity="sha384-qLKj0TskbRWRBC6+fZvCSP41teeljBPRZ+kIBCQbN/b06Z++ISe/4yWLsuWLVH1x"></script>
</head>
<body>
<main class="container-fluid p-0" aria-labelledby="form-title">
    <h1 class="visually-hidden" id="form-title"><c:out value="${frame.title()}"/></h1>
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

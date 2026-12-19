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
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctx)}/css/native-forms/screen.css" integrity="sha384-2XrPz+N5Xya2zUmjHzF6xIk+tdEZPymunGs31bw6Iq33+hAqsD30py8mZ6tjDBSH">
    <script defer src="${carlos:forHtmlAttribute(ctx)}/js/native-forms/definition.js" integrity="sha384-AMq1Dy2Zcn7Lco2izZX3Jh2wFKkWEEM4yq6WlqwmfANptqCG6W0+Rcc5hetEqoff"></script>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/js/native-forms/view.js" integrity="sha384-9NDUu74GciPxIIvVEqmoE3P1uTX6s9ijhRAO2BB2sqS/VoTsAPFxrxD0H0Lrr2JS"></script>
    <script defer src="${carlos:forHtmlAttribute(ctx)}/js/native-forms/native.js" integrity="sha384-tJLLxgUeT1fD+zImHoCBBovLh47hAhPVPaHuhB21PmM9a8qObCtlebtrtSmN5NlE"></script>
</head>
<body>
<main>
    <div id="brand" hidden></div>
    <nav id="pages" hidden></nav>
    <div id="warnings" hidden></div>
    <div id="status" role="alert" hidden></div>
    <noscript>This form requires JavaScript. No changes have been saved.</noscript>
    <form id="native-form" method="post" action="${carlos:forHtmlAttribute(ctx)}/form/formname" autocomplete="off" inert>
        <input type="hidden" name="demographic_no" value="${frame.patient()}">
        <input type="hidden" name="formCreated" value="${carlos:forHtmlAttribute(frame.created())}">
        <input type="hidden" name="form_class" value="${carlos:forHtmlAttribute(frame.formClass())}">
        <input type="hidden" name="form_link" value="${carlos:forHtmlAttribute(frame.link())}">
        <input type="hidden" name="formId" value="${frame.source()}">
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

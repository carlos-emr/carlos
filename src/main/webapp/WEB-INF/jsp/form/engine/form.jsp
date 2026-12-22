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
<%--
  The page of every native form. It knows no form: js/native-form/runtime.js builds the title bar, the pages and the
  actions in <main> from the data block. The page has no inline script or style, see the policy in NativeForm2Action.

  Request attribute: nativeForm (FormPage) from form/native. Its JSON is already escaped for a script element.

  @since 2026-12-22
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="/WEB-INF/oscar-tag.tld" prefix="oscar" %>
<!doctype html>
<html lang="${carlos:forHtmlAttribute(requestScope.nativeForm.language())}">
<head>
    <meta charset="utf-8">
    <title><carlos:encode value="${requestScope.nativeForm.title()}"/></title>
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico">
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/css/native-form/form.css">
    <script defer src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/form/form-completion.js?v=3" integrity="sha384-vU0vntY7QfcnOlPBu5SXKj/K3ERd1w+gde/tcIlsWRuB1IJmFPKYNXUkgLKaRDrg"></script>
    <script type="module" src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/runtime.js"></script>
</head>
<body class="native-form-page">
<%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>
<header class="native-form-patient" id="native-form-patient"><oscar:nameage demographicNo="${requestScope.nativeForm.patient()}"/></header>
<main id="native-form"></main>
<noscript><p class="alert alert-warning m-3"><carlos:encode value="${requestScope.nativeForm.noScript()}"/></p></noscript>
<script type="application/json" id="native-form-data">${requestScope.nativeForm.json()}</script>
</body>
</html>

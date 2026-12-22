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

  Every script is pinned to its exact content. The module links load all parts of the runtime at once and pin them too,
  because the integrity of a script does not cover what it imports. NativeFormViewsUnitTest checks the list; after a
  change of a file run it with -Dcarlos.nativeForm.writeIntegrity=true.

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
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/css/native-form/form.css" integrity="sha384-F3hB0moOShYE/qzk1G+xSrneq9Za2ca4dAG3LtnrWcW4BuMSX9CsP09T/QkzRhPC">
    <script defer src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/form/form-completion.js?v=3" integrity="sha384-vU0vntY7QfcnOlPBu5SXKj/K3ERd1w+gde/tcIlsWRuB1IJmFPKYNXUkgLKaRDrg"></script>
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/appearance.js" integrity="sha384-an/TwgHTby1eKUgNUgJbjUTp1MnzF5PS85wteARbIlq1Ot6C3XYLJFN4vqUiZgYA">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/commands.js" integrity="sha384-1BtIEk0NSHkp3R7eaKXcpY3sbzV4ymwsUIkLtVJRatdOHD1WMkYtP8W+GxQcwI0f">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/controls.js" integrity="sha384-bsDMTUocKro7jfsUIjKpR6nv5ynbpeKYCFe8PdIH7HZnysmQBuHpDA+LjvmVFoq4">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/date-picker.js" integrity="sha384-QVEkBp4gtBGvUg0/YxJnDM/gy+VXpHpt+dHsJtTKGP/ajWtvkYGdAtuXLVVrM3XS">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/dialogs.js" integrity="sha384-kE7jLwnBtenWZ1Y3ekzhiU4VfFOYslmPzdEW3nXYSJFPAEJ2lzkZSvQ8XJvYHBJ3">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/dom.js" integrity="sha384-2XBKqSt/GJj1Lj2nNJTp6l1w47hY3cTXE/afGJUODq/5wwYBcUUQAiKHlgFUsKyq">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/expression.js" integrity="sha384-xqeCK49ur6oFHtFzlNCmE2uh0/MT9K3vNBv3p+m1WoN7Di1dNfvNMAtmKEPm2gK5">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/lookup.js" integrity="sha384-A0G/OHpT9mWXRyrogNlZeACD0DK0WQxDwNAGBPUpDc2lh6JXP+r3f0jvyeRkfU11">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/messages.js" integrity="sha384-jItFojT9RjtOq+VQu3qO1ikFM85ZnQJKMPSXWAguwDWkKaw6kXi+UujoDspZj1U1">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/model.js" integrity="sha384-WuzlzRH06w85OZVnxhTWU4oUj/o2WblUX9yVwTIUPK1dNVmBtzc2PaqfjBJYrDNv">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/pages.js" integrity="sha384-45tKq+1MAEWqp29SREDsBZaljLGk3NRyZoqDvH3n0/KZjiS5ZMBRzMLKeDLX3wa7">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/plot.js" integrity="sha384-XIBj5WBUp/WDqruoWG3Qb9jeRCYFv9IeVD0BwMKFcAtBPTvhMSj/J6fV0/HcFEF4">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/server.js" integrity="sha384-b2iyscQ+C7ZT2qfcgGhJyOrV1Yd98JvpLm7pKyrlZmdTAVQDqIMD4cApKmGWUSPY">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/session.js" integrity="sha384-rZyyEz7G7j/5ox5YDXoGwp9LHFUUJpotctLezhLiUn2ouAiebm8OMbjRvljPhiHX">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/view.js" integrity="sha384-4eeJ5M0wNPhyvYm1kFY5v1lqMXZEfBzw3uae/09k+0cIt/VIetpUmlPODxPq0RjB">
    <script type="module" src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/runtime.js" integrity="sha384-UReb9kpGs6TWmbmAkYKWJiH7QoVoc+r/SobrnhSwHAlhZTvJp9yVG7/pZDfd7A+0"></script>
</head>
<body class="native-form-page">
<%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>
<header class="native-form-patient" id="native-form-patient"><oscar:nameage demographicNo="${requestScope.nativeForm.patient()}"/></header>
<main id="native-form"></main>
<noscript><p class="alert alert-warning m-3"><carlos:encode value="${requestScope.nativeForm.noScript()}"/></p></noscript>
<script type="application/json" id="native-form-data">${requestScope.nativeForm.json()}</script>
</body>
</html>

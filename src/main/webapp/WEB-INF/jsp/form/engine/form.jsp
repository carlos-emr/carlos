<%--
  Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
  SPDX-License-Identifier: AGPL-3.0-or-later

  This program is free software: you can redistribute it and/or modify
  it under the terms of the GNU Affero General Public License as
  published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.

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
  actions in <main> from the data block. The page has no inline script or style, see the policy in NativeFormController.

  Request attributes: nativeForm (FormPage) from form/native, whose JSON is already escaped for a script element, and
  confidentiality, see printed-end.jspf.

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
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/css/native-form/form.css?v=${carlos:forUriComponent(carlos:assetVersion())}" integrity="sha384-oSHLZm6U3l+F2RWD1aGR9fOYpHHy9pIZ/mV0fxH6EJziAPM61QTGjBNX5AdKygr0">
    <script defer src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/form/form-completion.js?v=${carlos:forUriComponent(carlos:assetVersion())}" integrity="sha384-vU0vntY7QfcnOlPBu5SXKj/K3ERd1w+gde/tcIlsWRuB1IJmFPKYNXUkgLKaRDrg"></script>
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/appearance.js" integrity="sha384-jE0H8q6yroHWWybi6NF85JWMNpoxwERxLOWs/P9Vf1Z8Soji638l1VDhKhLbVy2c">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/commands.js" integrity="sha384-Z0biKeSym+8FA/jua2XQNfWgh+cx5wxmKLAzHCrdc+2aNOUr5sFe7b+tIdKvyXJN">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/controls.js" integrity="sha384-TBCJg1YAaTuHKU2cqCZZnvETm0nJYdnpG2No3CWwITly3gaNCiX3jOXJwYqTXQsg">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/date-picker.js" integrity="sha384-8uEiD1iin8ewoSQXb92RKEW52BKGjPVLkWHx1u52N8jqxqZD0J/B0kAqKRyQhDob">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/dialogs.js" integrity="sha384-s+KAgv8L5ovcUH85qPdN8gi7CTx96gqhddDtr3nhk+BoDr/gsQnrKRc8UUL8R5m7">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/dom.js" integrity="sha384-WpXHOlanP7sYE8Zx6Lox88xp+yCH3uObdZS2YwhRf/VbY+w1wasSgSzLRvnPMU2y">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/entries.js" integrity="sha384-X+gBnqoXorJGC914P0nmRtQM5pBk6t95Q1+V4dt1v7y/UplflFd2AKKWBw5fXBqb">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/expression.js" integrity="sha384-+1oDpN3kgIKp7NO1nLzC7hJJ3jjs87mKCmTrOGXoDWAwnBBi1eOZcchCb5Kg2WTV">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/lookup.js" integrity="sha384-i0366LnzFrmCoNFOCNNaf3tyBiN4tVeaPNXQLRbxQxfnOvrQqDW6n2YYZK2fg9QC">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/messages.js" integrity="sha384-e/AkzcPp0Rqhn+ii3t6p81ExCGJ2V0A71JSj2Wx2ayLVw6t2YRvWRZy/9Vsmag0m">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/model.js" integrity="sha384-sGLsumfWfr4BJgQ3UB1jdilMGuoqVml9uY81O41RXITAs/1WvnfD/A5Ws3vCp6qP">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/pages.js" integrity="sha384-xaPEZzDXy9zZAm8objDZVUWzNewj4f091lmD8ahYB7N8pDHY2SgX/OUxRlcOgKO3">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/plot.js" integrity="sha384-FgvzxKQjQ5PPchPrrJ3OebyRRWZzREs9xvcuo980/3RnIgotdsZOvZJYTAstWt5i">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/server.js" integrity="sha384-Muf1J3pBGzyh2mPJQl/enn+buF8JrebgJgdcpeN8IQMg3zK5T9wZsYNRgyNc0p3p">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/session.js" integrity="sha384-fEeHz1gIaDwBuJ61Unq/q2WFIutbLpZ1oddWXYNyvdSLlCDg29oh5fgsbvwk3ppg">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/view.js" integrity="sha384-JpJdd9bZv/RzbB1PuhcoN7LugizHeKObESqta2nysoUDctZs8V5Cm5JuYGxjYRHT">
    <script type="module" src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/runtime.js" integrity="sha384-J7U/9/dlXvZ+XAj3VoKOpma+5Zkk6dBHly9a2FTA2HBSicPO9aZekxgq9TBSED0P"></script>
</head>
<body class="native-form-page">
<%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>
<header class="native-form-patient${requestScope.nativeForm.isPatientPrinted() ? '' : ' d-print-none'}" id="native-form-patient"><oscar:nameage demographicNo="${requestScope.nativeForm.patient()}"/></header>
<main id="native-form"></main>
<%@ include file="/WEB-INF/jsp/form/engine/printed-end.jspf" %>
<noscript><p class="alert alert-warning m-3"><carlos:encode value="${requestScope.nativeForm.noScript()}"/></p></noscript>
<script type="application/json" id="native-form-data">${requestScope.nativeForm.json()}</script>
</body>
</html>

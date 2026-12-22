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
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/css/native-form/form.css" integrity="sha384-8G89y/pfVnr/ss9AKF2VIocZekozu3vjyBLey42NEJTi7jYjmrK+cF37vfBWuheI">
    <script defer src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/form/form-completion.js?v=3" integrity="sha384-vU0vntY7QfcnOlPBu5SXKj/K3ERd1w+gde/tcIlsWRuB1IJmFPKYNXUkgLKaRDrg"></script>
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/appearance.js" integrity="sha384-CU/NCtRFdr4BXK5OCrsrhviOYhKWmK9+HX4mkOO1iMFLBU99Lum+cAVeNkq5+hlw">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/commands.js" integrity="sha384-nqQzfd23WA/GwkiNqSkIwar/kYqMmc+EaRMg2fb7y12+PNwtEpqIiaFUxOcSWJaS">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/controls.js" integrity="sha384-wget78geS0LJqPrqpVhNb0VKp9MBXflNBlBn6GQVs8LRxyJQO1h4sFNI7IaC41c7">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/date-picker.js" integrity="sha384-X4msJHkFjg2TTPZWYI2MwHd9S8vjV9CnwPBXC2M4N4O6MVnesUdsqq6G1p9REQsJ">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/dialogs.js" integrity="sha384-DhRTHUBsQFSO8emRYSQpftA0nhN02FGWgIY8OuOSUU24JCOePAx1X0T5VFJK+M41">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/dom.js" integrity="sha384-BfrRJot2FknhhdCM44qscr1INwk0f8rl2uIiC+g/kF75+fnY43IFsN+eg0RU1xhe">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/entries.js" integrity="sha384-cMYbznmn+Lc5Y0bBLC/pWm15lXpDdCO4aVdgn9YA6nvc30JrEb5xKI/F9AXb+ZeK">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/expression.js" integrity="sha384-PHQcMwnlvZb1ScbojwWze59LNAadcNMITxLmWvP4I6kiEEA2LgzWfKW8DUlfM75Z">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/lookup.js" integrity="sha384-PqPoavrJ77wVJbEGaRkr5KHLTkHxUmHg5Yu3x84/roTyUrqELlvua56kF+aXimBa">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/messages.js" integrity="sha384-mSJtp1hepgzf+hFV19f4VpkybhkYZhcUvHiYvFEuAW40jWtKfypVYwVjixK4QNDG">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/model.js" integrity="sha384-N0SrcNkXMJHOrWELXaFe46/Fow5h6zJClN9bxrHbq5RH/yCOcgthqrUmiCSNjHvk">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/pages.js" integrity="sha384-H18o/zZTWbPdslCgbYLHCEoVd1GhGyJekAPS3uc3ZbZtc0NimJZ8HKFgtSlPINFH">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/plot.js" integrity="sha384-q+v0Efd+3+sqDicAjQ0ccedLEHc9eJ3YahfWH0O8lstVtSOfzodHubBnvUTj8kmL">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/server.js" integrity="sha384-krvdVXwSE0TVnUYVYR/99fIscEOJukfEfx65HA9PiD6zcdWlFHEdfwRxENsFaCzO">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/session.js" integrity="sha384-UJURxvD+85lramFRdhaaKmUqQTZ+lbwi40pp/96K8la7ynJqraJejBF2i5DhugDa">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/view.js" integrity="sha384-iWuSwO5NvTggg3oCEqPDkAET59hT9TaZs2aOSh3tSmGaGvvBFYAjdzYDXcClFjny">
    <script type="module" src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/runtime.js" integrity="sha384-aaZcjPzYe21WBXGQVK7YngzrUuAvXtQqMn1O0xzFtwmYiQilz6s1xNEWSy1YkOD5"></script>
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

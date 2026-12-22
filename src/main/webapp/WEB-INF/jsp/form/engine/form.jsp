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
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/css/native-form/form.css" integrity="sha384-GpWuZ7wzsHK1SFk/wGmpOh/sXAMaPHuLPNMzqqq9TpQ3dxCsNcyyku6zVei3Uccf">
    <script defer src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/form/form-completion.js?v=3" integrity="sha384-vU0vntY7QfcnOlPBu5SXKj/K3ERd1w+gde/tcIlsWRuB1IJmFPKYNXUkgLKaRDrg"></script>
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/appearance.js" integrity="sha384-0XndKYYyskcYG4pQM5IoAHwHdakmSghhigWgXRBPPLRY7O2uFdczPC3uDiEUtJ7K">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/commands.js" integrity="sha384-/vhhe8gG4aJkTYb6jY5A45m3utSvDzrqQdlphfeXjFxam2DUrn5Jz2tPhHBP1DOx">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/controls.js" integrity="sha384-2P2kCXpMhjqPgRYW9fvxODYpoCEnH9HnvDkgwWLK5+yFt3XQh/8VQ3BPgSkD7HJS">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/date-picker.js" integrity="sha384-X4msJHkFjg2TTPZWYI2MwHd9S8vjV9CnwPBXC2M4N4O6MVnesUdsqq6G1p9REQsJ">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/dialogs.js" integrity="sha384-7urGftHnE0dy+kkrZGeCQeaE9W8Lgi2A2/UqpHi9YjKUx5qV4wvAhHdtBa9C1X/P">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/dom.js" integrity="sha384-FlokiXKBSxkjFhWQ5IWbh1Q/hHjAylW+5UKkyhiiYPthnVCoBymppWZsHV6KEFQP">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/expression.js" integrity="sha384-3baViFUVld6viWQj6MVjv8YVd878aE2UVMHGxZf/QwuZAVaiVj/qhj+sgqIN4IjV">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/lookup.js" integrity="sha384-2OFjjamytCKnV2JgS0IG32mVMDvJopOz+tVTV1R05O97t/iCIu/zFWtDTGUut2Fo">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/messages.js" integrity="sha384-T+EAaSu8vyYyRadxLxMQQW3qVarNaBlJbIxYGPJ6UzNUghHOmeDKg2rYDwTJXVXQ">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/model.js" integrity="sha384-LoK9OrEpmFbhAQAuASrM/ix3PwU9hjixwZvTwVYObVBw+XPDmxigngEsPJnjFfcl">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/pages.js" integrity="sha384-zwYHM0TDGKWRsCHngHF5N0G2VkIKWn/N9GrRXCiO8RB2ufyzRq7EGyiMg0jDV5x+">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/plot.js" integrity="sha384-RbRukg2nG/0G2hg1KHRW24/TaoPd1Aw/o/TyzL6pv5D7TTaFLC/8C2tba4xcY44b">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/server.js" integrity="sha384-2e0U5c/D4Dq9lNjiYAnQWpoVqBVgulHCmVGlf/0AQ7gdrL6PZUcQywXyhtGbEr1x">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/session.js" integrity="sha384-dR2a+8/iJjR/KO6L5xj1X4C2z2WmEFaIrjnMdVAK94e+F2HTltRjm+k65NWrvCch">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/view.js" integrity="sha384-7roJHRUwELIB3qHtpA1WmMX19rnCkWRiDobetEi2q77+Qy6ojBMAO+gnYlRR9nl8">
    <script type="module" src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/runtime.js" integrity="sha384-aaZcjPzYe21WBXGQVK7YngzrUuAvXtQqMn1O0xzFtwmYiQilz6s1xNEWSy1YkOD5"></script>
</head>
<body class="native-form-page">
<%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>
<header class="native-form-patient" id="native-form-patient"><oscar:nameage demographicNo="${requestScope.nativeForm.patient()}"/></header>
<main id="native-form"></main>
<%@ include file="/WEB-INF/jsp/form/engine/printed-end.jspf" %>
<noscript><p class="alert alert-warning m-3"><carlos:encode value="${requestScope.nativeForm.noScript()}"/></p></noscript>
<script type="application/json" id="native-form-data">${requestScope.nativeForm.json()}</script>
</body>
</html>

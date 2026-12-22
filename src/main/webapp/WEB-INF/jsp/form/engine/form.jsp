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
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/css/native-form/form.css" integrity="sha384-r1eciTzFg5Q0MVIMtoESv2Q+88fl2HAHgt2FaqdhUzg6LVMZdY443CnLDVeE1cln">
    <script defer src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/form/form-completion.js?v=3" integrity="sha384-vU0vntY7QfcnOlPBu5SXKj/K3ERd1w+gde/tcIlsWRuB1IJmFPKYNXUkgLKaRDrg"></script>
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/appearance.js" integrity="sha384-hEiTI9IyYycplUj0/us811QLkOW7IuPlAUZNnbw+9OZq9k4ocZmqSa9J3LR/bhCm">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/commands.js" integrity="sha384-FOT7AfTG/PhO2v2tFGnGYZXj3BotEXc9KXXB/tF3RnYzv6xdFLZ1xz1DBXU6a5zn">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/controls.js" integrity="sha384-+87gihcMuHmwaMvWLw/0MZgohRDswQ7/o4jf09VEt2i+wjemWXnGcu3lHF0hebws">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/date-picker.js" integrity="sha384-QVEkBp4gtBGvUg0/YxJnDM/gy+VXpHpt+dHsJtTKGP/ajWtvkYGdAtuXLVVrM3XS">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/dialogs.js" integrity="sha384-kE7jLwnBtenWZ1Y3ekzhiU4VfFOYslmPzdEW3nXYSJFPAEJ2lzkZSvQ8XJvYHBJ3">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/dom.js" integrity="sha384-FlokiXKBSxkjFhWQ5IWbh1Q/hHjAylW+5UKkyhiiYPthnVCoBymppWZsHV6KEFQP">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/expression.js" integrity="sha384-xqeCK49ur6oFHtFzlNCmE2uh0/MT9K3vNBv3p+m1WoN7Di1dNfvNMAtmKEPm2gK5">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/lookup.js" integrity="sha384-A0G/OHpT9mWXRyrogNlZeACD0DK0WQxDwNAGBPUpDc2lh6JXP+r3f0jvyeRkfU11">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/messages.js" integrity="sha384-YuIeMwhSNdheg0aawcOzce56f+Khr4tacIm5yEUFZooeXpa6ka5Pa+Eg8OQJxYNC">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/model.js" integrity="sha384-OgDWFgcR1NZssYO1/mqynkokV6I3+qw5KrUl9mupTKNg7B4a70sktFGt/VsG9tYt">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/pages.js" integrity="sha384-Jil8PkAJizYhn7wJ6v24wisqzNA3zhaynh3uCniGtMbWjwvc1/9qt9Liqa6IjhtH">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/plot.js" integrity="sha384-jAGj+RumES99s5UYjdvtf5VhN/ikaRrPvcF6YWjx45+fbc4ECPg4YNp9unvEan4C">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/server.js" integrity="sha384-2e0U5c/D4Dq9lNjiYAnQWpoVqBVgulHCmVGlf/0AQ7gdrL6PZUcQywXyhtGbEr1x">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/session.js" integrity="sha384-xBrrS15HwDV4WSCOMl3B+NlX+WHo/G7gAwGLvcjAQfjX2yKqbBgH/6QSzRv6ngyU">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/view.js" integrity="sha384-AviQEQ0Rzi4KQP7+83yyvRjLWooMhqTA7l430PDpvQX8SBL0SXpaSBC6U5M1vC18">
    <script type="module" src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/runtime.js" integrity="sha384-aaZcjPzYe21WBXGQVK7YngzrUuAvXtQqMn1O0xzFtwmYiQilz6s1xNEWSy1YkOD5"></script>
</head>
<body class="native-form-page">
<%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>
<header class="native-form-patient" id="native-form-patient"><oscar:nameage demographicNo="${requestScope.nativeForm.patient()}"/></header>
<main id="native-form"></main>
<noscript><p class="alert alert-warning m-3"><carlos:encode value="${requestScope.nativeForm.noScript()}"/></p></noscript>
<script type="application/json" id="native-form-data">${requestScope.nativeForm.json()}</script>
</body>
</html>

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
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/css/native-form/form.css?v=${carlos:forUriComponent(carlos:assetVersion())}" integrity="sha384-umnTK1WuOqEIelwZUglB64Ykxtcvwil/NOtzUM0V9GDkLfV/ZvGI1iuLgzEK+Kqk">
    <script defer src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/form/form-completion.js?v=${carlos:forUriComponent(carlos:assetVersion())}" integrity="sha384-vU0vntY7QfcnOlPBu5SXKj/K3ERd1w+gde/tcIlsWRuB1IJmFPKYNXUkgLKaRDrg"></script>
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/appearance.js" integrity="sha384-A6nqOTTuftLEhkGy3HabUtbcOV6s/yc4c8YwD2NgiSHljS7kat/BdncEYAn7HID/">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/commands.js" integrity="sha384-PtaEvuk83dKUGCumKKfV12eCVsBj2PzB+c2rlmmR7BQRe2QtdDNUffSsr2WoV4Wh">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/controls.js" integrity="sha384-nFwOsfHI0wWuG57SDr6YinuVJJtyvpa83Te6mKSUEDXl+ZeszxfjrCk3jiw7NQPr">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/date-picker.js" integrity="sha384-34AO4O/AX29lA5pyotm0tA6AkSUHL0qf7DoPeJgTjuxC2JdZL5lF/rpHhOm0gQSs">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/dialogs.js" integrity="sha384-L3Dsnyvkiyrrr6iWocoVO4zuoVXRp3tmn4m06UVodaWo85MqtWrGNpBBfNOnx0yf">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/dom.js" integrity="sha384-pnVyLG4W7fG+e1imsRimmdCalpR2QKy4FC2gWKMGXGWGbW1SDTj2tfc53hM87J+L">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/entries.js" integrity="sha384-aQkCcgkoQbttcO+XHsT1792Bls3VvYtDT6xkhPZzmp9MpgIOf8igeVfd4BBk1+Dj">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/expression.js" integrity="sha384-jZpAhHYKFG4LUK0f3s45jgKWOQPgnLkItfdmw3SkMUAJu21sllc8PRREjwtRRzCl">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/lookup.js" integrity="sha384-g7lYhHQvQtnxa3GV4mym9HjvjgztJgjFKbWKMDTEt519BS6n61ezfPW2Ddv0i63w">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/messages.js" integrity="sha384-jHDegiW6s3g+qe++odXgp/Y65dOn3krxfq6XVPXbh9jsglIV5OTmx4CNp0byFvVk">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/model.js" integrity="sha384-Lxv68vlF7dZ0lQHU0GVwhurprEP3s+6IBusCWty1vlFckZZIZgl2m7HLpxLI6g4f">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/pages.js" integrity="sha384-6TDnQdaJMeIXywY3bemJo1T3AV97lMlraYvpxIll2+U0E57P8AZoJXioQ4q1eGJT">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/plot.js" integrity="sha384-VakZwv/GReA8wct1O6/wn9N8yJWY8NPE549+fa1o2iSTBvIKxRzjkB634MLV4e8x">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/server.js" integrity="sha384-J2yMUZNOhukIeMm/8R46clgARszHMRNGFCD3rJIZWpDtH2wCcNJ+kvr+sTppxt1B">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/session.js" integrity="sha384-3ADPIrzJAbjRx51GdKI6fGWRRQ4rDLrmmpnZW8FLpp6fb8Gxjusf54deR4l7Fy4+">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/view.js" integrity="sha384-HooYUiiErQIJIvyjZj9vkIm7VQOgeQHbqJ6UEMJcaKpmq4Pdhteuw9z7buxhYhBC">
    <script type="module" src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/runtime.js" integrity="sha384-lexctdeYLU4/QJlF3EXL0fbcetgeEV2R51Qbb/HMp/Pl/I0saK5ZZ9p7QFolaumQ"></script>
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

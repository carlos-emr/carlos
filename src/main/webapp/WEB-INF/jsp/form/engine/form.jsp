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
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/css/native-form/form.css" integrity="sha384-umnTK1WuOqEIelwZUglB64Ykxtcvwil/NOtzUM0V9GDkLfV/ZvGI1iuLgzEK+Kqk">
    <script defer src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/form/form-completion.js?v=3" integrity="sha384-vU0vntY7QfcnOlPBu5SXKj/K3ERd1w+gde/tcIlsWRuB1IJmFPKYNXUkgLKaRDrg"></script>
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/appearance.js" integrity="sha384-A6nqOTTuftLEhkGy3HabUtbcOV6s/yc4c8YwD2NgiSHljS7kat/BdncEYAn7HID/">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/commands.js" integrity="sha384-PtaEvuk83dKUGCumKKfV12eCVsBj2PzB+c2rlmmR7BQRe2QtdDNUffSsr2WoV4Wh">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/controls.js" integrity="sha384-dWcE38vZG7uVN2UDOBrklTjEEkvmLkwnTnSsLQWZyLrDnbypXmF5thLrB3XJaUSq">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/date-picker.js" integrity="sha384-X4msJHkFjg2TTPZWYI2MwHd9S8vjV9CnwPBXC2M4N4O6MVnesUdsqq6G1p9REQsJ">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/dialogs.js" integrity="sha384-EbGGrvY91nM9/TZKQ+nl98ZSgmLDdwADo8upxdhp4jpOWnyWPnQG8OpOCMP4yDcu">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/dom.js" integrity="sha384-udX1dhijw8Yge8eeoIfS/hRvnUPTEsBk3JXdI1YufU6eA3eFNYWtyQf2fNNxCvnT">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/entries.js" integrity="sha384-aQkCcgkoQbttcO+XHsT1792Bls3VvYtDT6xkhPZzmp9MpgIOf8igeVfd4BBk1+Dj">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/expression.js" integrity="sha384-2V2awLrqkb8YzMWxvEQ5p7mRXyh4agv+NTuETFPKtCKhn4bfC/L05x3Hxj1nyGqE">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/lookup.js" integrity="sha384-g7lYhHQvQtnxa3GV4mym9HjvjgztJgjFKbWKMDTEt519BS6n61ezfPW2Ddv0i63w">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/messages.js" integrity="sha384-jHDegiW6s3g+qe++odXgp/Y65dOn3krxfq6XVPXbh9jsglIV5OTmx4CNp0byFvVk">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/model.js" integrity="sha384-BYMBhvZp3L3GswbGTrQQJTWcSS+tq1PyaLJ5cTLPOaJHtmSIKtuDV28TsowvKMEU">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/pages.js" integrity="sha384-H18o/zZTWbPdslCgbYLHCEoVd1GhGyJekAPS3uc3ZbZtc0NimJZ8HKFgtSlPINFH">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/plot.js" integrity="sha384-mzHtsqvpEVOeyR0TK8uNlairAByJN04/hHKgEHV/jELQHOvkwy2r38tud4xSthPt">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/server.js" integrity="sha384-nNzJMa0T0VY4obaoeL3fY2er2ctSlYJgL0veEezMQjYFTDrwvcqf4INRt7c/dBxN">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/session.js" integrity="sha384-YP86HiZ7Ka4sxWQ4JpbK/iRynLCjmxB0ExMD/lFJ4JL31IR3B3enJyq7l9ZaVxOq">
    <link rel="modulepreload" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/view.js" integrity="sha384-oMotWudLuxk9X2TBc5BCDPqoeSIEV1t70zrY71da5v/EkchnRDv1ALk3Y8dVlbga">
    <script type="module" src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/native-form/runtime.js" integrity="sha384-0PZOQRo/xuNlLnXS5fAQrfxzrVLoAeV6LJ7sGWt89GceQSVqkBozB/Q8aBOO4H1U"></script>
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

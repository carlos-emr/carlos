<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos

    SPDX-License-Identifier: GPL-2.0-or-later
--%>
<%--
  Purpose: Renders Ontario MOH "L"-series XML reports via client-side XSLT transformation.
  Paired action: OnMohLReport2Action populates mohLReportViewModel, optional mohLReportError, pageLang.
  When a server-side file-read error is present, #MOHreportSource and billing-moh-report.js are omitted
  so only one error banner renders without JavaScript null dereference.
  @since 2026-12-19
--%>
<%@ page language="java" contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>

<fmt:setBundle basename="oscarResources"/>

<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(not empty pageLang ? pageLang : pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
    <title>CARLOS Ontario MOH Report</title>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/ON/billing.css">
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/css/extractedFromPages.css">
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/css/billing-on-moh-lreport.css">
</head>
<body class="BodyStyle">
<header class="noprint mb-3 p-2 border-bottom">
    <button type="button" id="mohLReportPrintBtn" class="btn btn-secondary">
        <fmt:message key="global.btnPrint"/>
    </button>
</header>

<main class="container-fluid py-2">
    <c:choose>
        <c:when test="${not empty mohLReportError}">
            <div id="MOHreportServerError" class="alert alert-danger" role="alert">
                <carlos:encode value="${mohLReportError}" context="html"/>
            </div>
        </c:when>
        <c:otherwise>
            <div id="MOHreportError" class="alert alert-danger" role="alert" hidden>
                Unable to display this Ontario MOH XML report. The report data or stylesheet could not be processed.
            </div>
            <div id="MOHreport"></div>
            <label for="MOHreportSource" hidden>Ontario MOH XML Report Source</label>
            <textarea id="MOHreportSource" hidden
                      data-stylesheet="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/ON/${carlos:forHtmlAttribute(mohLReportViewModel.stylesheetName)}.xsl"><carlos:encode value="${mohLReportViewModel.reportXml}" context="html"/></textarea>
            <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/billing-moh-report.js" defer></script>
        </c:otherwise>
    </c:choose>
</main>

<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/billing-on-moh-lreport-print.js" defer></script>
</body>
</html>

<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 3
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

    SPDX-License-Identifier: GPL-3.0-or-later
--%>
<%--
  Purpose: Shows an Ontario MOH "L"-series XML report as the HTML that the server built from it.
  Paired action: OnMohLReportController populates mohLReportHtml, optional mohLReportError, pageLang.
  One error banner shows when the file could not be read (mohLReportError) or when no report could be
  built from it (no mohLReportHtml). The report needs no script in the browser.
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
            <c:if test="${empty mohLReportHtml}">
                <div id="MOHreportError" class="alert alert-danger" role="alert">
                    Unable to display this Ontario MOH XML report. The report data or stylesheet could not be processed.
                </div>
            </c:if>
            <%-- Markup from BillingMohReportHtmlComposer, which has escaped every value of the report. --%>
            <div id="MOHreport">${mohLReportHtml}</div>
        </c:otherwise>
    </c:choose>
</main>

<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/billing-on-moh-lreport-print.js" defer></script>
</body>
</html>

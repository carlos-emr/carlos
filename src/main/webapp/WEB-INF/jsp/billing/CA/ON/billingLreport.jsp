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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
    <link href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">
    <title><carlos:encode value="${lreportModel.filename}"/></title>
</head>
<body class="p-3">
<div class="noprint d-print-none mb-3">
    <button type="button" id="mohReportPrintButton" class="btn btn-secondary">
        <fmt:message key="global.btnPrint"/>
    </button>
</div>

<c:if test="${not empty readError}">
    <div id="MOHreportReadError" class="alert alert-danger" role="alert">
        <carlos:encode value="${readError}"/>
    </div>
</c:if>

<div id="MOHreportError" role="alert" hidden>Could not display the selected MOH report. Check that the file is a valid MOH XML report and try again.</div>
<div id="MOHreport"></div>
<label for="MOHreportSource" hidden>MOH report source</label>
<textarea id="MOHreportSource" hidden data-stylesheet="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/ON/${carlos:forHtmlAttribute(lreportModel.xslName)}.xsl"><carlos:encode value="${lreportModel.fileContents}"/></textarea>

<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/billing-moh-report.js" defer></script>
<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/billing-on-moh-report-print.js" defer></script>
</body>
</html>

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
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8">
    <title>MOH Report</title>
    <link rel="stylesheet" type="text/css" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/ON/billing.css"/>
    <link rel="stylesheet" type="text/css" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/css/extractedFromPages.css"/>
    <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/billing-moh-report.js" defer></script>
    <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/billing-on-moh-report-print.js" defer></script>
</head>
<body>
<div class="noprint">
    <button type="button" id="printMohReportButton"><fmt:message key="global.btnPrint"/></button>
</div>

<c:choose>
    <c:when test="${not empty readError}">
        <div class="alert alert-danger" role="alert"><carlos:encode value="${readError}" context="html"/></div>
    </c:when>
    <c:otherwise>
        <div id="MOHreportError" class="alert alert-danger" role="alert" hidden="hidden">
            Unable to display the MOH report because the XML content or XSLT stylesheet could not be transformed.
        </div>
    </c:otherwise>
</c:choose>

<div id="MOHreport"></div>

<label for="MOHreportSource" hidden="hidden">MOH Report XML Source</label>
<textarea id="MOHreportSource" hidden="hidden"
          data-stylesheet="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/ON/${carlos:forUriComponent(lreportModel.xslName)}.xsl"><carlos:encode value="${lreportModel.fileContents}" context="html"/></textarea>
</body>
</html>

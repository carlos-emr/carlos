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
<c:set var="sigRequestId" value="${requestScope.signatureRequestId}"/>
<c:set var="previewUrl" value="${pageContext.request.contextPath}/imageRenderingServlet?source=signature_preview&signatureRequestId=${carlos:forUriComponent(sigRequestId)}"/>
<c:set var="storedUrl" value="${pageContext.request.contextPath}/imageRenderingServlet?source=signature_stored&digitalSignatureId="/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8">
    <title>Signature Pad</title>
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico" type="image/x-icon">
    <link rel="stylesheet" type="text/css" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/css/TabletSignature.css">
    <script type="text/javascript" src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/jquery/jquery-3.7.1.min.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/jquery/jquery.form.js"></script>
    <script type="text/javascript">
        var _in_window = ${param.inWindow eq 'true' ? 'true' : 'false'};
        var requestIdKey = "${carlos:forJavaScriptBlock(sigRequestId)}";
        var previewImageUrl = "${carlos:forJavaScriptBlock(previewUrl)}";
        var storedImageUrl = "${carlos:forJavaScriptBlock(storedUrl)}";
        var contextPath = "${carlos:forJavaScriptBlock(pageContext.request.contextPath)}";
    </script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/javascript/TabletSignature.js"></script>
</head>
<body>
<div class="verticalCenterDiv">
    <div class="centerDiv">
        <canvas id="canvas"></canvas>
    </div>
    <div>
        <span id="signMessage"><fmt:message key="tabletSignature.msgSignAbove"/></span>
        <button id="clear" type="button" style="display:none"><fmt:message key="tabletSignature.btnClear"/></button>
        <button id="save" type="button" style="display:none;"><fmt:message key="tabletSignature.btnSave"/></button>
    </div>
    <form id="signatureForm" method="POST" action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/signature_pad/SaveSignatureUpload">
        <input type="hidden" id="signatureImage" name="signatureImage" value=""/>
        <input type="hidden" name="source" value="IPAD"/>
        <input type="hidden" name="signatureRequestId" value="${carlos:forHtmlAttribute(requestScope.signatureRequestId)}"/>
        <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(requestScope.capturePatient)}"/>
        <input type="hidden" name="ModuleType" value="${carlos:forHtmlAttribute(requestScope.captureModule)}"/>
        <input type="hidden" name="saveToDB" value="${param.saveToDB eq 'true' ? 'true' : 'false'}"/>
    </form>
</div>
</body>
</html>

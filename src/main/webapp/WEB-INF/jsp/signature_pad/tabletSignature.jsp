<%--
  Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

  This software is published under the GPL GNU General Public License.
  This program is free software; you can redistribute it and/or
  modify it under the terms of the GNU General Public License
  as published by the Free Software Foundation; version 3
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

  Purpose: HTML5 canvas signature capture view rendered by ViewTabletSignatureController.
  @since 2026-12-19
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no"/>
    <title><fmt:message key="RxPreview.msgSignature"/></title>
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/css/TabletSignature.css"/>
    <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/jquery/jquery-3.7.1.min.js"></script>
    <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/jquery/jquery.form.js"></script>
    <script>
        var _in_window = "${carlos:forJavaScriptBlock(param.inWindow)}" === "true";
        var contextPath = "${carlos:forJavaScriptBlock(pageContext.request.contextPath)}";
        var previewImageUrl = "${carlos:forJavaScriptBlock(pageContext.request.contextPath)}/imageRenderingServlet?source=signature_preview&signatureRequestId=${carlos:forJavaScriptBlock(carlos:forUriComponent(requestScope.signatureRequestId))}";
        var requestIdKey = "${carlos:forJavaScriptBlock(requestScope.signatureRequestId)}";
        var storedImageUrl = "${carlos:forJavaScriptBlock(pageContext.request.contextPath)}/imageRenderingServlet?source=signature_stored&digitalSignatureId=";
    </script>
    <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/javascript/TabletSignature.js"></script>
</head>
<body>
    <canvas id="canvas"></canvas>
    <div id="signatureControls">
        <span id="signMessage"><fmt:message key="tabletSignature.msgSignAbove"/></span>
        <button type="button" id="clear" style="display: none;"><fmt:message key="tabletSignature.btnClear"/></button>
        <button type="button" id="save" style="display: none;"><fmt:message key="tabletSignature.btnSave"/></button>
    </div>
    <form id="signatureForm" method="POST" action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/signature_pad/SaveSignatureUpload">
        <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
        <input type="hidden" name="ModuleType" value="${carlos:forHtmlAttribute(requestScope.captureModule)}"/>
        <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(requestScope.capturePatient)}"/>
        <input type="hidden" name="saveToDB" value="${carlos:forHtmlAttribute(param.saveToDB eq 'true' ? 'true' : 'false')}"/>
        <input type="hidden" id="signatureImage" name="signatureImage" value=""/>
        <input type="hidden" name="signatureRequestId" value="${carlos:forHtmlAttribute(requestScope.signatureRequestId)}"/>
        <input type="hidden" name="source" value="IPAD"/>
    </form>
</body>
</html>

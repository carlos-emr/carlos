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

  Purpose: HTML5 canvas signature capture view rendered by TabletSignatureController.
  @since 2026-12-19
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:url var="previewImageUrl" value="/imageRenderingServlet">
    <c:param name="source" value="signature_preview"/>
    <c:param name="signatureRequestId" value="${page.requestId}"/>
</c:url>
<c:set var="storedImageUrl" value="${pageContext.request.contextPath}/imageRenderingServlet?source=signature_stored&digitalSignatureId="/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no"/>
    <title><fmt:message key="RxPreview.msgSignature"/></title>
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
    <carlos:stylesheet href="/share/css/TabletSignature.css"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery.form.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/share/javascript/TabletSignature.js" defer="defer"/>
</head>
<body>
    <div id="signaturePad"
         data-start="signature.pad"
         data-in-window="${param.inWindow eq 'true' ? 'true' : 'false'}"
         data-context-path="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"
         data-preview-image-url="${carlos:forHtmlAttribute(previewImageUrl)}"
         data-request-id-key="${carlos:forHtmlAttribute(page.requestId)}"
         data-stored-image-url="${carlos:forHtmlAttribute(storedImageUrl)}">
        <canvas id="canvas"></canvas>
        <div id="signatureControls">
            <span id="signMessage"><fmt:message key="tabletSignature.msgSignAbove"/></span>
            <button type="button" id="clear" style="display: none;"><fmt:message key="tabletSignature.btnClear"/></button>
            <button type="button" id="save" style="display: none;"><fmt:message key="tabletSignature.btnSave"/></button>
        </div>
        <form id="signatureForm" method="POST" action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/signature_pad/SaveSignatureUpload">
            <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
            <input type="hidden" name="ModuleType" value="${carlos:forHtmlAttribute(page.module)}"/>
            <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(page.patient)}"/>
            <input type="hidden" name="saveToDB" value="${carlos:forHtmlAttribute(param.saveToDB eq 'true' ? 'true' : 'false')}"/>
            <input type="hidden" id="signatureImage" name="signatureImage" value=""/>
            <input type="hidden" name="signatureRequestId" value="${carlos:forHtmlAttribute(page.requestId)}"/>
            <input type="hidden" name="source" value="IPAD"/>
        </form>
    </div>
</body>
</html>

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
<%@ taglib prefix="csrf" uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<c:set var="encodedDocId" value="${carlos:forUriComponent(splitViewModel.documentId)}"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8">
    <title>PDF Sorter</title>
    <link rel="stylesheet" type="text/css" href="${carlos:forHtmlAttribute(ctx)}/library/jquery/jquery-ui.theme-1.14.2.min.css">
    <link rel="stylesheet" type="text/css" href="${carlos:forHtmlAttribute(ctx)}/share/css/sorter.css">
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/library/jquery/jquery-3.7.1.min.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/library/jquery/jquery-compat.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/library/jquery/jquery-ui-1.14.2.min.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/share/javascript/jquery/jquery.rotate.1-1.js"></script>
    <script type="text/javascript">
        var ctx = "${carlos:forJavaScriptBlock(ctx)}";
    </script>
    <%@ include file="/WEB-INF/jsp/documentManager/documentMutationScripts.jspf" %>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/share/javascript/sorter.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/js/documentImageLoader.js"></script>
</head>
<body>
<input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
<input type="hidden" id="document_no" name="document_no" value="${carlos:forHtmlAttribute(splitViewModel.documentId)}"/>
<input type="hidden" id="splitSourceRevision" name="splitSourceRevision" value="${carlos:forHtmlAttribute(splitViewModel.splitSourceRevision)}"/>
<input type="hidden" id="queueID" name="queueID" value="${carlos:forHtmlAttribute(splitViewModel.queueID)}"/>
<input type="hidden" id="demoName" name="demoName" value="${carlos:forHtmlAttribute(splitViewModel.demoName)}"/>

<c:if test="${empty splitViewModel.splitSourceRevision}">
    <p role="alert"><fmt:message key="documentMutation.sourceUnavailable"/></p>
</c:if>

<div id="mastercontainer">
    <div id="buildercontainer">
        <h2>Document 2</h2>
        <div id="builderContainerWindow">
            <ul id="builder"></ul>
        </div>
    </div>

    <div id="pickertoolscontainer">
        <ul id="pickertools">
            <li id="tool_add"><img src="${carlos:forHtmlAttribute(ctx)}/images/icons/103.png" alt="Add"/><span>Add</span></li>
            <li id="tool_remove"><img src="${carlos:forHtmlAttribute(ctx)}/images/icons/101.png" alt="Remove"/><span>Remove</span></li>
            <li id="tool_rotate"><img src="${carlos:forHtmlAttribute(ctx)}/images/icons/114.png" alt="Rotate"/><span>Rotate</span></li>
            <li id="tool_savecontinue"><img src="${carlos:forHtmlAttribute(ctx)}/images/icons/172.png" alt="Save &amp; Continue"/><span>Save &amp; Continue</span></li>
            <li id="tool_done"><img src="${carlos:forHtmlAttribute(ctx)}/images/icons/071.png" alt="Done"/><span>Done</span></li>
        </ul>
    </div>

    <div id="pickercontainer">
        <h2>Document 1</h2>
        <div id="pickercontainerWindow">
            <ul id="picker">
                <c:if test="${splitViewModel.pageCount > 0}">
                    <c:forEach var="pageNum" begin="1" end="${splitViewModel.pageCount}">
                        <li>
                            <img class="page"
                                 alt="Document page ${pageNum}"
                                 data-document-image-src="${carlos:forHtmlAttribute(ctx)}/documentManager/ManageDocument?method=viewDocPage&amp;doc_no=${carlos:forHtmlAttribute(encodedDocId)}&amp;curPage=${pageNum}"/>
                        </li>
                    </c:forEach>
                </c:if>
            </ul>
        </div>
    </div>
</div>
</body>
</html>

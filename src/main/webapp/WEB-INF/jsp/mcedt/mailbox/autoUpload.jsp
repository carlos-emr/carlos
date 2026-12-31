<%--

    Copyright (c) 2014-2015. KAI Innovations Inc. All Rights Reserved.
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
    
    This software was written for the
    Department of Family Medicine
    McMaster University
    Hamilton
    Ontario, Canada
    

    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>
<!DOCTYPE html>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<c:set var="upload" value="${sessionScope.mcedtAutomaticUpload}"/>
<html>
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta http-equiv="Content-Type" content="text/html; charset=UTF-8">
    <title>Uploading Claims from CARLOS to MCEDT</title>
    <link href="mailbox/css/mcedt.css" rel="stylesheet" type="text/css">
</head>
<body>
<jsp:include page="spinner.jsp"/>
<div class="greyBox">
    <div class="center">
        <h1>Uploading Claims from CARLOS to MCEDT</h1>
        <jsp:include page="/WEB-INF/jsp/mcedt/messages.jsp"/>
        <c:if test="${upload.finished}">
            <div class="alert alert-info">
                <p>Files done uploading. The files that were sent are no longer in the outbox.</p>
            </div>
        </c:if>
        <table class="whiteBox" width="100%" border="0" cellspacing="0" cellpadding="5" style="margin:5px 0 15px;">
            <tr class="greenBox">
                <th scope="col" width="20%">File Name</th>
                <th scope="col">Created on</th>
                <th scope="col">Progress</th>
                <th scope="col">Status</th>
            </tr>
            <c:forEach var="file" items="${upload.files}">
                <tr>
                    <td>${carlos:forHtml(file.name)}</td>
                    <td>${carlos:forHtml(file.created)}</td>
                    <td>
                        <c:choose>
                            <c:when test="${file ne upload.current}">${carlos:forHtml(file.state.text)}</c:when>
                            <c:when test="${file.state eq 'WAITING'}">Uploading...</c:when>
                            <c:otherwise>Submitting...</c:otherwise>
                        </c:choose>
                    </td>
                    <td>${carlos:forHtml(file.answer)}</td>
                </tr>
            </c:forEach>
        </table>
        <c:choose>
            <c:when test="${upload.current.state eq 'WAITING'}">
                <form action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/mcedt/autoUploadToMcedt" method="post" id="next"></form>
            </c:when>
            <c:when test="${upload.current.state eq 'UPLOADED'}">
                <form action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/mcedt/autoUploadSubmitToMcedt" method="post" id="next"></form>
            </c:when>
            <c:otherwise>
                <button type="button" class="noBorder blackBox flatLink font12"
                        onclick="window.location.href = '${carlos:forJavaScriptAttribute(pageContext.request.contextPath)}/mcedt/kaimcedt';">
                    Return
                </button>
            </c:otherwise>
        </c:choose>
        <c:if test="${not empty upload.current}">
            <script type="text/javascript">
                window.addEventListener('load', function () {
                    ShowSpin(true);
                    document.getElementById('next').submit();
                });
            </script>
        </c:if>
    </div>
</div>
</body>
</html>

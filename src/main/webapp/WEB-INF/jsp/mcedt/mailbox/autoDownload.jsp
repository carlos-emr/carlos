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
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<c:set var="download" value="${sessionScope.mcedtAutomaticDownload}"/>
<html>
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <jsp:include page="/WEB-INF/jsp/mcedt/mailbox/head-includes.jsp"/>
        <link href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/mcedt/mailbox/css/mcedt.css" rel="stylesheet" type="text/css">
        <title>Downloading Claims from MCEDT to CARLOS</title>

        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">
    </head>
    <body>
    <div class="greyBox">
        <div class="center">
            <h1>MCEDT Documents to Download</h1>
            <jsp:include page="/WEB-INF/jsp/mcedt/messages.jsp"/>
            <c:choose>
                <c:when test="${not empty download.files}">
                    <table class="table scrollable whiteBox" width="100%" border="0" cellspacing="0" cellpadding="5"
                           style="margin:5px 0 15px;">
                        <thead>
                        <tr class="greenBox">
                            <th>ID</th>
                            <th>Date</th>
                            <th>Type</th>
                            <th>File Name</th>
                            <th>Download Status</th>
                        </tr>
                        </thead>
                        <tbody>
                        <c:forEach var="file" items="${download.files}" varStatus="row">
                            <tr bgcolor="${row.index % 2 == 0 ? '#FFF' : '#EEE'}">
                                <td>${carlos:forHtml(file.id)}</td>
                                <td><fmt:formatDate value="${file.created}" pattern="MM/dd/yyyy hh:mm"/></td>
                                <td>${carlos:forHtml(file.type)}</td>
                                <td>${carlos:forHtml(file.name)}</td>
                                <td>
                                    <c:choose>
                                        <c:when test="${row.index lt download.fetched}">Download Completed</c:when>
                                        <c:when test="${file eq download.current}">Downloading</c:when>
                                        <c:otherwise>Waiting</c:otherwise>
                                    </c:choose>
                                </td>
                            </tr>
                        </c:forEach>
                        </tbody>
                    </table>
                    <c:if test="${empty download.current}">
                        <fmt:setBundle basename="MessageResources_mcedt" var="mcedt"/>
                        <h3>
                            <fmt:message key="resourceAction.download.saved" bundle="${mcedt}" var="saved">
                                <fmt:param value="${download.fetched}"/>
                            </fmt:message>
                            ${carlos:forHtml(saved)}
                            <c:if test="${download.remaining gt 0}">
                                <fmt:message key="resourceAction.download.remaining" bundle="${mcedt}" var="remaining">
                                    <fmt:param value="${download.remaining}"/>
                                </fmt:message>
                                ${carlos:forHtml(remaining)}
                            </c:if>
                        </h3>
                    </c:if>
                </c:when>
                <%-- After an error the Ministry may still have new documents. --%>
                <c:when test="${empty actionErrors}">
                    <h3>No new documents to download.</h3>
                </c:when>
            </c:choose>
            <c:choose>
                <c:when test="${not empty download.current}">
                    <form action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/mcedt/kaiautodlDownload" method="post" id="next"></form>
                    <script type="text/javascript">
                        window.addEventListener('load', function () {
                            document.getElementById('next').submit();
                        });
                    </script>
                </c:when>
                <c:otherwise>
                    <button type="button" id="backedthome" class="noBorder blackBox flatLink font12 rightMargin5"
                            onclick="window.location.href = '${carlos:forJavaScriptAttribute(pageContext.request.contextPath)}/mcedt/kaimcedt';">
                        Return
                    </button>
                </c:otherwise>
            </c:choose>
        </div>
    </div>
    </body>
</html>

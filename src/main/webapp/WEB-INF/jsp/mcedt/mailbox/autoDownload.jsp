<%--

    Copyright (c) 2014-2015. KAI Innovations Inc. All Rights Reserved.
    SPDX-License-Identifier: GPL-3.0-or-later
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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <jsp:include page="/WEB-INF/jsp/mcedt/mailbox/head-includes.jsp"/>
        <carlos:stylesheet href="/mcedt/mailbox/css/mcedt.css"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/mcedt/autoDownload.js" defer="defer"/>
        <title>Downloading Claims from MCEDT to CARLOS</title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
    </head>
    <body>
    <div class="greyBox">
        <div class="center">
            <h1>MCEDT Documents to Download</h1>
            <jsp:include page="/WEB-INF/jsp/mcedt/messages.jsp"/>
            <c:choose>
                <c:when test="${not empty page.files}">
                    <table class="table scrollable whiteBox" width="100%" border="0" cellspacing="0" cellpadding="5"
                           style="margin:5px 0 15px;">
                        <thead>
                        <tr class="greenBox">
                            <th scope="col">ID</th>
                            <th scope="col">Date</th>
                            <th scope="col">Type</th>
                            <th scope="col">File Name</th>
                            <th scope="col">Download Status</th>
                        </tr>
                        </thead>
                        <tbody>
                        <c:forEach var="file" items="${page.files}" varStatus="row">
                            <tr bgcolor="${row.index % 2 == 0 ? '#FFF' : '#EEE'}">
                                <td><carlos:encode value="${file.id}"/></td>
                                <td><fmt:formatDate value="${file.created}" pattern="MM/dd/yyyy hh:mm"/></td>
                                <td><carlos:encode value="${file.type}"/></td>
                                <td><carlos:encode value="${file.name}"/></td>
                                <td><carlos:encode value="${file.status}"/></td>
                            </tr>
                        </c:forEach>
                        </tbody>
                    </table>
                    <c:if test="${not page.inProgress}">
                        <fmt:setBundle basename="MessageResources_mcedt" var="mcedt"/>
                        <h3>
                            <fmt:message key="resourceAction.download.saved" bundle="${mcedt}" var="saved">
                                <fmt:param value="${page.fetched}"/>
                            </fmt:message>
                            <carlos:encode value="${saved}"/>
                            <c:if test="${page.remaining gt 0}">
                                <fmt:message key="resourceAction.download.remaining" bundle="${mcedt}" var="remaining">
                                    <fmt:param value="${page.remaining}"/>
                                </fmt:message>
                                <carlos:encode value="${remaining}"/>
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
                <c:when test="${page.inProgress}">
                    <form action="${pageContext.request.contextPath}/mcedt/kaiautodlDownload" method="post" id="next"
                          data-start="mcedt.autoDownload.next"></form>
                </c:when>
                <c:otherwise>
                    <button type="button" id="backedthome" class="noBorder blackBox flatLink font12 rightMargin5"
                            data-on-click="mcedt.autoDownload.return"
                            data-href="${pageContext.request.contextPath}/mcedt/kaimcedt">
                        Return
                    </button>
                </c:otherwise>
            </c:choose>
        </div>
    </div>
    </body>
</html>

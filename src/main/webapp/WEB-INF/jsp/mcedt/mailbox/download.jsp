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
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<jsp:include page="/WEB-INF/jsp/mcedt/messages.jsp"/>
<form action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/mcedt/downloadList" method="post"
      onsubmit="ShowSpin(true);">
    <label class="inline" for="serviceId">Billing Number:</label>
    <select id="serviceId" name="serviceId">
        <c:forEach var="id" items="${serviceIds}">
            <option value="${carlos:forHtmlAttribute(id)}" ${id eq downloadPage.filter.serviceId ? 'selected' : ''}>
                ${carlos:forHtml(id)}
            </option>
        </c:forEach>
    </select>

    <label class="inline" for="pageNo">Page #:</label>
    <select id="pageNo" name="pageNo">
        <c:forEach var="number" begin="1" end="${downloadPage.pages}">
            <option value="${number}" ${number eq downloadPage.filter.pageNo ? 'selected' : ''}>${number}</option>
        </c:forEach>
    </select>
    <button type="submit" class="noBorder blackBox flatLink font12 small">Load Page</button>
</form>
<form action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/mcedt/downloadSelected" method="post"
      onsubmit="ShowSpin(true);">
    <%-- The billing number of the files below, whatever is picked above in the meantime. --%>
    <input type="hidden" name="serviceId" value="${carlos:forHtmlAttribute(downloadPage.filter.serviceId)}"/>
    * You may select a maximum of 5 files at a time to download from MC-EDT
    <br/>** to process downloads, click
    <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/ON/moveMOHFiles">here to view MOH files</a>
    <c:choose>
        <c:when test="${not empty downloadPage.files}">
            <table class="table scrollable whiteBox" width="100%" border="0" cellspacing="0" cellpadding="5"
                   style="margin:5px 0 15px;">
                <thead>
                <tr class="greenBox">
                    <th>Select</th>
                    <th>ID</th>
                    <th>Date</th>
                    <th>Type</th>
                    <th>File Name</th>
                    <th>Status</th>
                </tr>
                </thead>
                <tbody>
                <c:forEach var="file" items="${downloadPage.files}" varStatus="row">
                    <tr bgcolor="${row.index % 2 == 0 ? '#FFF' : '#EEE'}">
                        <fmt:message key="mcedt.mailbox.selectFile" var="selectFile"><fmt:param value="${file.name}"/></fmt:message>
                        <td><input type="checkbox" aria-label="${carlos:forHtmlAttribute(selectFile)}" value="${carlos:forHtmlAttribute(file.id)}" name="resourceId"/></td>
                        <td>${carlos:forHtml(file.id)}</td>
                        <td><fmt:formatDate value="${file.created}" pattern="MM/dd/yyyy hh:mm"/></td>
                        <td>${carlos:forHtml(file.type)}</td>
                        <td>${carlos:forHtml(file.name)}</td>
                        <td>${carlos:forHtml(file.status)}</td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
        </c:when>
        <c:otherwise>
            <h3>No new documents to download.</h3>
        </c:otherwise>
    </c:choose>
    <button type="button" id="unselect" class="noBorder blackBox flatLink font12 rightMargin5 needsFile" disabled>
        Un-Select All
    </button>
    <button type="submit" class="noBorder blackBox flatLink font12 needsFile" disabled>Download</button>
</form>

<%--

    Copyright (c) 2024-2026. CARLOS EMR Project. All Rights Reserved.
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

    Maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

    Modifications by CARLOS Contributors, 2026.

--%>
<%@ page contentType="text/html; charset=UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<c:choose>
    <c:when test="${page.isHasError()}"><em>Error loading attachments</em></c:when>
    <c:when test="${page.isNoAttachments()}"><em>No attachments</em></c:when>
    <c:otherwise>
        <c:forEach items="${page.docIds}" var="id">
            <span class="doc">Doc #<carlos:encode value="${id}"/></span><br>
        </c:forEach>
        <c:forEach items="${page.labs}" var="lab">
            <span class="lab">Lab #<carlos:encode value="${lab.id}"/><c:if test="${lab.isUnresolved()}"> &mdash; source confirmation required before printing</c:if></span><br>
        </c:forEach>
        <c:forEach items="${page.hrmIds}" var="id">
            <span class="hrm">HRM #<carlos:encode value="${id}"/></span><br>
        </c:forEach>
        <c:forEach items="${page.eformIds}" var="id">
            <span class="eform">EForm #<carlos:encode value="${id}"/></span><br>
        </c:forEach>
        <c:forEach items="${page.formIds}" var="id">
            <span class="form">Form #<carlos:encode value="${id}"/></span><br>
        </c:forEach>
    </c:otherwise>
</c:choose>

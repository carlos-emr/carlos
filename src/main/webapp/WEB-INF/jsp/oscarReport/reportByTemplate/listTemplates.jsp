<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
<%@ taglib uri="carlos" prefix="carlos" %>
<c:set var="ctx" value="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"/>
<carlos:scriptPolicy/>
<div class="templatelist">
    <%-- Template changes require _admin or _admin.reporting write. --%>
    <c:if test="${rbtCanAuthor}">
        <a href="${ctx}/oscarReport/reportByTemplate/ViewAddEditTemplate" class="text-success small">Add Template</a>
    </c:if>
    <div class="templatelistHeader">Select a template:</div>
    <ul class="templatelist">
        <li><a href="${ctx}/oscarReport/reportByTemplate/ViewHomePage"><b>Main Page</b></a></li>
        <c:forEach var="curReport" items="${templateLibrary.templates}">
            <li class="${curReport.chosen ? 'selectedTemplate' : ''}"><carlos:encode value="${curReport.rowNumber}" context="html"/>. <a
                    href="${ctx}/oscarReport/reportByTemplate/ViewReportConfiguration?templateid=${carlos:forUriComponent(curReport.templateId)}"><carlos:encode value="${curReport.title}"/></a></li>
        </c:forEach>
    </ul>
</div>

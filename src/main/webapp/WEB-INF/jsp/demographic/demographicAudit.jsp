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

    SPDX-License-Identifier: GPL-3.0-or-later

--%>

<%--
demographicAudit.jsp
- provides the log entries for the passed demographic_no for audit purposes
- shows every entry; an action stored only as the name of a method is shown in words (AuditActionLabels)
- DataTables enables filtering ("search") and pagination functions
Model attribute: audit (DemographicAuditViewModel).

@since 2019
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="admin.logReport.all" var="allLabel"/>
<fmt:message key="global.i18n.datatablescode" var="datatablesCode"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.response.locale.language)}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title><fmt:message key="demographic.demographiceditdemographic.btnAuditInfo"/></title>

    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js" defer="defer"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/dataTable.js" defer="defer"/>
</head>
<body>
<h2><fmt:message key="demographic.demographiceditdemographic.btnAuditInfo"/>&nbsp;(<carlos:encode value="${audit.demographicNo}" context="html"/>)</h2>
<table style="width:100%" class="table table-striped" id="auditLog"
       data-start="data-table"
       data-searching="true"
       data-paging="true"
       data-page-length="10"
       data-length-menu="[[10,50,100,250,-1],[10,50,100,250,${carlos:forJsonAttribute(empty allLabel ? 'All' : allLabel)}]]"
       data-language-url="${pageContext.request.contextPath}/library/DataTables/i18n/${carlos:forUriComponent(datatablesCode)}.json">
    <thead>
    <tr>
        <th><fmt:message key="admin.logReport.table.time"/></th>
        <th><fmt:message key="admin.logReport.table.provider"/></th>
        <th><fmt:message key="admin.logReport.table.action"/></th>
        <th><fmt:message key="admin.logReport.table.content"/></th>
        <th><fmt:message key="admin.logReport.table.keyword"/></th>
        <th><fmt:message key="admin.logReport.table.data"/></th>
    </tr>
    </thead>
    <tbody>
    <c:forEach items="${audit.rows}" var="row">
        <tr>
            <td><carlos:encode value="${row.created}" context="html"/></td>
            <td><carlos:encode value="${row.providerName}" context="html"/></td>
            <td>
                <c:choose>
                    <c:when test="${not empty row.actionMessageKey}">
                        <fmt:message key="${row.actionMessageKey}"/>
                    </c:when>
                    <c:otherwise>
                        <carlos:encode value="${row.action}" context="html"/>
                    </c:otherwise>
                </c:choose>
            </td>
            <td><carlos:encode value="${row.content}" context="html"/></td>
            <td><carlos:encode value="${row.keyword}" context="html"/></td>
            <td><carlos:encode value="${row.detail}" context="html"/></td>
        </tr>
    </c:forEach>
    </tbody>
</table>

</body>
</html>

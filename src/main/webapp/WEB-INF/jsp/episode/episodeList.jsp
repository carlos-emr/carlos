<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
    SPDX-License-Identifier: GPL-3.0-or-later
--%>
<%--
    Lists episodes for an authorized patient.
    Model attribute: page (EpisodeListViewModel).
    EpisodeController enforces _demographic and _eChart read access.
    @since 2027-01-01
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="global.i18n.datatablescode" var="datatablesCode"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.request.locale.language}">
<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title>Episode List</title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
    <carlos:stylesheet href="/css/episode/episodeList.css"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js" defer="defer"/>
    <carlos:script src="/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/episode/episodeList.js" defer="defer"/>
</head>
<body>
<br/>
<h2 class="text-center">Episode Listing</h2>
<br/>
<div id="demo">
    <table id="episodeTable" class="table table-striped table-sm"
           data-start="episode.list"
           data-language-url="${pageContext.request.contextPath}/library/DataTables/i18n/${carlos:forUriComponent(datatablesCode)}.json">
        <thead>
        <tr>
            <th>Description</th>
            <th>Start Date</th>
            <th>End Date</th>
            <th>Code</th>
            <th>Coding System</th>
            <th>Status</th>
        </tr>
        </thead>
        <tbody>
        <c:forEach items="${page.rows}" var="row">
            <tr class="gradeB">
                <td>
                    <a href="${pageContext.request.contextPath}/EpisodeEdit?id=${carlos:forUriComponent(row.id)}"><carlos:encode value="${row.description}"/></a>
                </td>
                <td class="text-center"><carlos:encode value="${row.startDate}"/></td>
                <td class="text-center"><carlos:encode value="${row.endDate}"/></td>
                <td class="text-center"><carlos:encode value="${row.code}"/></td>
                <td class="text-center"><carlos:encode value="${row.codingSystem}"/></td>
                <td class="text-center"><carlos:encode value="${row.status}"/></td>
            </tr>
        </c:forEach>
        </tbody>
    </table>
</div>
<br/><br/>
</body>
</html>

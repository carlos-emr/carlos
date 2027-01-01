<%--

    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
    <jsp:include page="/WEB-INF/jsp/mcedt/head-includes.jsp"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/mcedt/info.js" defer="defer"/>
    <title>MCEDT: Info</title>
</head>

<body>
<div class="container-fluid">
    <div class="row">

        <h2>Resource Information</h2>

        <table class="table table-striped table-sm" role="presentation">
            <c:forEach var="d" items="${page.items}">
                <tr>
                    <td>ID</td>
                    <td><carlos:encode value="${d.resourceId}"/></td>
                </tr>
                <tr>
                    <td>Created</td>
                    <td><fmt:formatDate value="${d.created}"/></td>
                </tr>
                <tr>
                    <td>Description</td>
                    <td><carlos:encode value="${d.description}"/></td>
                </tr>
                <tr>
                    <td>Resource type</td>
                    <td><carlos:encode value="${d.resourceType}"/></td>
                </tr>
                <tr>
                    <td>Modified</td>
                    <td><fmt:formatDate value="${d.modified}"/></td>
                </tr>
                <tr>
                    <td>Result</td>
                    <td><carlos:encode value="${d.resultCode}"/> - <carlos:encode value="${d.resultMessage}"/></td>
                </tr>
                <tr>
                    <td>Status</td>
                    <td><carlos:encode value="${d.status}"/></td>
                </tr>
                <tr>
                    <td></td>
                    <td></td>
                </tr>
            </c:forEach>
        </table>

        <button type="button" class="btn btn-primary"
                data-on-click="mcedt.info.return"
                data-href="${pageContext.request.contextPath}/mcedt/mcedt">Return</button>

    </div><!-- row -->
</div><!-- container -->

</body>
</html>
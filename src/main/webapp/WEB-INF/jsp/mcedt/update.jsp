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
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <jsp:include page="head-includes.jsp"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/mcedt/update.js" defer="defer"/>
        <title>MCEDT: Updates</title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
    </head>

    <body>
    <div class="container-fluid">
        <div class="row">

            <h2>Update Resource</h2>

            <form action="${pageContext.request.contextPath}/mcedt/updateSend" method="post"
                  data-on-submit="mcedt.update.lock">

                <jsp:include page="messages.jsp"/>

                <table class="table table-striped table-sm" role="presentation">
                    <c:forEach var="d" items="${page.items}">
                        <tr>
                            <td>
                                <carlos:encode value="${d.resourceId}"/>
                                <carlos:encode value="${d.resourceType}"/>
                                <carlos:encode value="${d.description}"/>
                            </td>
                            <td><c:choose>
                                <c:when test="${d.waiting}">
                                    <button type="button" class="btn btn-secondary" disabled>Modify</button>
                                </c:when>
                                <c:otherwise>
                                    <a class="btn btn-secondary"
                                       href="${pageContext.request.contextPath}/mcedt/openUpdateUpload?resourceId=${carlos:forUriComponent(d.resourceId)}">Modify</a>
                                </c:otherwise>
                            </c:choose></td>
                        </tr>
                    </c:forEach>
                </table>

                <div>
                    <button type="submit" class="btn btn-primary">Save Changes</button>
                    <button type="submit" class="btn btn-secondary"
                            formaction="${pageContext.request.contextPath}/mcedt/updateCancel">Cancel</button>
                </div>

            </form>
        </div>
    </div>
    </body>
</html>
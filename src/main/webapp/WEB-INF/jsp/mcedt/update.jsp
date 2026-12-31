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

<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>

<!DOCTYPE html>

<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>

<html>
    <head>
    <link rel="icon" href="${ctx}/images/favicon.ico"/>

        <jsp:include page="head-includes.jsp"/>

        <title>MCEDT: Updates</title>

        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">
    </head>

    <body>
    <div class="container-fluid">
        <div class="row">

            <h2>Update Resource</h2>

            <form action="${ctx}/mcedt/updateSend" method="post" onsubmit="event.submitter.disabled = true;">

                <jsp:include page="messages.jsp"/>

                <table class="table table-striped  table-sm">
                    <c:forEach var="d" items="${mcedtUploadDetails.data}">
                        <tr>
                            <td>${carlos:forHtml(d.resourceID)} ${carlos:forHtml(d.resourceType)} ${carlos:forHtml(d.description)}
                            </td>
                            <td><c:choose>
                                <c:when test="${waitingIds.contains(d.resourceID)}">
                                    <button type="button" class="btn btn-secondary" disabled>Modify</button>
                                </c:when>
                                <c:otherwise>
                                    <a class="btn btn-secondary"
                                       href="${ctx}/mcedt/openUpdateUpload?resourceId=${d.resourceID}">Modify</a>
                                </c:otherwise>
                            </c:choose></td>
                        </tr>
                    </c:forEach>
                </table>

                <div>
                    <button type="submit" class="btn btn-primary">Save Changes</button>
                    <button type="submit" class="btn btn-secondary" formaction="${ctx}/mcedt/updateCancel">Cancel</button>
                </div>

            </form>
        </div>
    </div>
    </body>
</html>
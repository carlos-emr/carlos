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
        <title>MCEDT: Upload</title>

        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">
    </head>

    <body>
    <div class="container-fluid">
        <div class="row">

            <h2>Create New Upload</h2>

            <form action="${ctx}/mcedt/uploadsSendToMcedt" method="post" onsubmit="event.submitter.disabled = true;">

                <jsp:include page="messages.jsp"/>

                <c:choose>
                    <c:when test="${empty mcedtUploads}">
                        <p>Please add at least one file to the upload.</p>

                        <div>
                            <a class="btn btn-secondary" href="${ctx}/mcedt/openAddUploadMailbox">Add File</a>
                            <button type="submit" class="btn btn-secondary" formaction="${ctx}/mcedt/uploadsCancel">
                                Cancel
                            </button>
                        </div>

                    </c:when>
                    <c:otherwise>
                        <table class="table table-striped  table-sm">
                            <thead>
                            <tr>
                                <th></th>
                                <th>Resource Type</th>
                                <th>Description</th>
                            </tr>
                            </thead>
                            <c:forEach var="u" items="${mcedtUploads}" varStatus="i">
                                <tr>
                                    <td><input type="checkbox" value="${i.index}"
                                               name="resourceId"/></td>
                                    <td>${carlos:forHtml(u.resourceType)}</td>
                                    <td>${carlos:forHtml(u.description)}</td>
                                </tr>
                            </c:forEach>
                        </table>

                        <div>
                            <button type="submit" class="btn btn-secondary">Upload to MCEDT</button>
                            <button type="submit" class="btn btn-secondary"
                                    formaction="${ctx}/mcedt/uploadsRemoveSelected">Remove Selected Files
                            </button>
                            <a class="btn btn-secondary" href="${ctx}/mcedt/openAddUploadMailbox">Add More Files</a>
                            <button type="submit" class="btn btn-secondary" formaction="${ctx}/mcedt/uploadsCancel">
                                Cancel
                            </button>
                        </div>
                    </c:otherwise>
                </c:choose>
            </form>
        </div>
    </div>
    </body>
</html>
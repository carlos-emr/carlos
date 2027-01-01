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
        <carlos:script src="/js/mcedt/uploads.js" defer="defer"/>
        <title>MCEDT: Upload</title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
    </head>

    <body>
    <div class="container-fluid">
        <div class="row">

            <h2>Create New Upload</h2>

            <form action="${pageContext.request.contextPath}/mcedt/uploadsSendToMcedt" method="post"
                  data-on-submit="mcedt.uploads.lock">

                <jsp:include page="messages.jsp"/>

                <c:choose>
                    <c:when test="${empty page.uploads}">
                        <p>Please add at least one file to the upload.</p>

                        <div>
                            <a class="btn btn-secondary" href="${pageContext.request.contextPath}/mcedt/openAddUploadMailbox">Add File</a>
                            <button type="submit" class="btn btn-secondary"
                                    formaction="${pageContext.request.contextPath}/mcedt/uploadsCancel">
                                Cancel
                            </button>
                        </div>

                    </c:when>
                    <c:otherwise>
                        <table class="table table-striped table-sm">
                            <thead>
                            <tr>
                                <th scope="col">Select</th>
                                <th scope="col">Resource Type</th>
                                <th scope="col">Description</th>
                            </tr>
                            </thead>
                            <tbody>
                            <c:forEach var="u" items="${page.uploads}">
                                <tr>
                                    <td><input type="checkbox" value="${carlos:forHtmlAttribute(u.index)}"
                                               aria-label="Select upload ${carlos:forHtmlAttribute(u.index)}"
                                               name="resourceId"/></td>
                                    <td><carlos:encode value="${u.resourceType}"/></td>
                                    <td><carlos:encode value="${u.description}"/></td>
                                </tr>
                            </c:forEach>
                            </tbody>
                        </table>

                        <div>
                            <button type="submit" class="btn btn-secondary">Upload to MCEDT</button>
                            <button type="submit" class="btn btn-secondary"
                                    formaction="${pageContext.request.contextPath}/mcedt/uploadsRemoveSelected">Remove Selected Files
                            </button>
                            <a class="btn btn-secondary" href="${pageContext.request.contextPath}/mcedt/openAddUploadMailbox">Add More Files</a>
                            <button type="submit" class="btn btn-secondary"
                                    formaction="${pageContext.request.contextPath}/mcedt/uploadsCancel">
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
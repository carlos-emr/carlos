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
        <jsp:include page="head-includes.jsp"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/mcedt/index.js" defer="defer"/>
        <style type="text/css">
            /* limits table height */
            .scrollable {
                /*
                display: block;
                height: 500px !important;
                max-height: 500px !important;
                overflow: auto;
                */
            }

            /* needed to align elements in navbar */
            select, button {
                margin: 0px !important;
            }

            .navbar {
                line-height: 50px;
                height: 50px;
                vertical-align: middle;
                margin-bottom: 50px;
            }
        </style>
        <title>MCEDT: Index</title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
    </head>

    <body>
    <div class="container-fluid">
        <div class="row">

            <h2>MCEDT Resources</h2>

            <form action="${pageContext.request.contextPath}/mcedt/mcedtChangeDisplay" method="post"
                  data-on-submit="mcedt.index.lock">

                <jsp:include page="messages.jsp"/>

                <div class="navbar">
                    <div class="container-fluid" style="vertical-align: middle !important;">

                        <label for="resourceType">Resource Type:</label>
                        <select id="resourceType" name="resourceType" class="form-select w-auto d-inline-block">
                            <option value="" ${empty page.selectedResourceType ? 'selected' : ''}> - All - </option>
                            <c:forEach var="r" items="${page.resourceTypes}">
                                <option value="${carlos:forHtmlAttribute(r.resourceType)}"
                                    ${r.resourceType eq page.selectedResourceType ? 'selected' : ''}>
                                    <carlos:encode value="${r.resourceType}"/> -
                                    <carlos:encode value="${r.access}"/> -
                                    <carlos:encode value="${r.descriptionEn}"/>
                                </option>
                            </c:forEach>
                        </select>

                        <label for="status">Status:</label>
                        <select id="status" name="status">
                            <option value="" ${empty page.selectedStatus ? 'selected' : ''}> - All - </option>
                            <c:forEach var="i" items="${page.statuses}">
                                <option value="${carlos:forHtmlAttribute(i)}"
                                    ${i eq page.selectedStatus ? 'selected' : ''}>
                                    <carlos:encode value="${i}"/>
                                </option>
                            </c:forEach>
                        </select>

                        <label for="pageNo">Page #:</label>
                        <select id="pageNo" name="pageNo">
                            <c:if test="${page.pages gt 0}">
                                <c:forEach var="i" begin="1" end="${page.pages}">
                                    <option value="${carlos:forHtmlAttribute(i)}"
                                        ${i eq page.selectedPageNo ? 'selected' : ''}>
                                        <carlos:encode value="${i}"/>
                                    </option>
                                </c:forEach>
                            </c:if>
                        </select>

                        <button type="submit" class="btn btn-secondary">Display</button>
                    </div>
                </div>
                <!-- navbar -->

                <table class="table scrollable">
                    <thead>
                    <tr>
                        <th scope="col">Select</th>
                        <th scope="col">ID</th>
                        <th scope="col">Date</th>
                        <th scope="col">Type</th>
                        <th scope="col">Result</th>
                        <th scope="col">Status</th>
                        <th scope="col">Description</th>
                        <th scope="col">Actions</th>
                    </tr>
                    </thead>
                    <tbody>
                    <c:forEach var="r" items="${page.files}">
                        <tr>
                            <td><input type="checkbox" value="${carlos:forHtmlAttribute(r.resourceId)}"
                                       aria-label="Select resource ${carlos:forHtmlAttribute(r.resourceId)}"
                                       name="resourceId"/></td>
                            <td><carlos:encode value="${r.resourceId}"/></td>
                            <td><fmt:formatDate value="${r.created}"/></td>
                            <td><carlos:encode value="${r.resourceType}"/></td>
                            <td><carlos:encode value="${r.resultCode}"/> - <carlos:encode value="${r.resultMessage}"/></td>
                            <td><carlos:encode value="${r.status}"/></td>
                            <td><carlos:encode value="${r.description}"/></td>
                            <td>
                                <a class="btn btn-secondary"
                                   href="${pageContext.request.contextPath}/mcedt/update?resourceId=${carlos:forUriComponent(r.resourceId)}">Update</a>
                                <a class="btn btn-secondary"
                                   href="${pageContext.request.contextPath}/mcedt/info?resourceId=${carlos:forUriComponent(r.resourceId)}">Display Info</a>
                            </td>
                        </tr>
                    </c:forEach>
                    </tbody>
                </table>

                <div>
                    <button type="submit" class="btn btn-secondary"
                            formaction="${pageContext.request.contextPath}/mcedt/mcedtDelete"
                            data-on-click="mcedt.index.confirmDelete"
                            data-confirm="Please confirm that you would like to delete the selected messages">
                        Delete Selected
                    </button>
                    <button type="submit" class="btn btn-secondary"
                            formaction="${pageContext.request.contextPath}/mcedt/mcedtSubmit">
                        Submit Selected
                    </button>
                    <button type="submit" class="btn btn-secondary"
                            formaction="${pageContext.request.contextPath}/mcedt/mcedtDownload" id="download">
                        Download Selected
                    </button>
                    <a class="btn btn-secondary" href="${pageContext.request.contextPath}/mcedt/uploads">Create New Upload</a>
                </div>
            </form>
        </div>
        <!-- row -->
    </div>
    <!-- container -->
    </body>
</html>
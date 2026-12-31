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
<!DOCTYPE html>

<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>

<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="http://www.oscar-emr.com/tags/integration" prefix="i" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>

<html>
    <head>
    <link rel="icon" href="${ctx}/images/favicon.ico"/>
        <jsp:include page="head-includes.jsp"/>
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
        <script>
            // The Ministry may take a while to answer, so a button works only once. A download leaves the page as it is
            // and its button usable.
            function lock(button) {
                button.disabled = button.id !== 'download';
            }
        </script>


        <title>MCEDT: Index</title>

        <base href="<%= io.github.carlos_emr.carlos.utility.SafeEncode.forHtmlAttribute(request.getContextPath() + "/") %>">

    </head>

    <body>
    <div class="container-fluid">
        <div class="row">

            <h2>MCEDT Resources</h2>

            <form action="${ctx}/mcedt/mcedtChangeDisplay" method="post" onsubmit="lock(event.submitter);">

                <jsp:include page="messages.jsp"/>

                <div class="navbar">
                    <div class="container-fluid"
                         style="vertical-align: middle !important;">

                        Resource Type:
                        <select id="resourceType" name="resourceType" class="form-select w-auto d-inline-block">
                            <option value="" ${empty pageContext.request.getParameter('resourceType') ? 'selected' : ''}> - All - </option>
                            <c:forEach var="r" items="${mcedtTypeList.data}">
                                <option value="${r.resourceType}"
                                    ${r.resourceType == pageContext.request.getParameter('resourceType') ? 'selected' : ''}>
                                    ${carlos:forHtml(r.resourceType)} -
                                    ${carlos:forHtml(r.access)} -
                                    ${carlos:forHtml(r.descriptionEn)}
                                </option>
                            </c:forEach>
                        </select>

                        Status:
                        <select id="status" name="status">
                            <option value="" ${empty pageContext.request.getParameter('status') ? 'selected' : ''}> - All - </option>
                            <c:forEach var="i" items="${resourceStatusValues}">
                                <option value="${i}"
                                    ${i == pageContext.request.getParameter('status') ? 'selected' : ''}>
                                    ${i}
                                </option>
                            </c:forEach>
                        </select>

                        Page #:
                        <select id="pageNo" name="pageNo">
                            <c:forEach var="i" begin="1" end="${detail.resultSize}">
                                <option value="${i}"
                                    ${i == pageContext.request.getParameter('pageNo') ? 'selected' : ''}>
                                    ${i}
                                </option>
                            </c:forEach>
                        </select>

                        <button type="submit" class="btn btn-secondary">Display</button>
                    </div>
                </div>
                <!-- navbar -->

                <table class="table scrollable">
                    <thead>
                    <tr>
                        <th></th>
                        <th>ID</th>
                        <th>Date</th>
                        <th>Type</th>
                        <th>Result</th>
                        <th>Status</th>
                        <th>Description</th>
                        <th></th>
                    </tr>
                    </thead>
                    <c:forEach var="r" items="${detail.data}">
                        <tr>
                            <td><input type="checkbox" value="${r.resourceID}"
                                       name="resourceId"/></td>
                            <td>${carlos:forHtml(r.resourceID)}</td>
                            <td><fmt:formatDate value="${i:toDate(r.createTimestamp)}"/>
                            </td>
                            <td>${carlos:forHtml(r.resourceType)}</td>
                            <td>${carlos:forHtml(r.result.code)} - ${carlos:forHtml(r.result.msg)}</td>
                            <td>${carlos:forHtml(r.status)}</td>
                            <td>${carlos:forHtml(r.description)}</td>
                            <td>
                                <a class="btn btn-secondary"
                                   href="${ctx}/mcedt/update?resourceId=${r.resourceID}">Update</a>
                                <a class="btn btn-secondary"
                                   href="${ctx}/mcedt/info?resourceId=${r.resourceID}">Display Info</a>
                            </td>
                        </tr>
                    </c:forEach>
                </table>

                <div>
                    <button type="submit" class="btn btn-secondary" formaction="${ctx}/mcedt/mcedtDelete"
                            onclick="return confirm('Please confirm that you would like to delete the selected messages');">
                        Delete Selected
                    </button>
                    <button type="submit" class="btn btn-secondary" formaction="${ctx}/mcedt/mcedtSubmit">
                        Submit Selected
                    </button>
                    <button type="submit" class="btn btn-secondary" formaction="${ctx}/mcedt/mcedtDownload" id="download">
                        Download Selected
                    </button>
                    <a class="btn btn-secondary" href="${ctx}/mcedt/uploads">Create New Upload</a>
                </div>
            </form>
        </div>
        <!-- row -->
    </div>
    <!-- container -->
    </body>
</html>
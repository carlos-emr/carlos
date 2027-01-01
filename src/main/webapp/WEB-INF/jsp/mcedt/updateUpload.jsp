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
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <jsp:include page="head-includes.jsp"/>
        <title>MCEDT: Update Upload</title>
        <base href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/">
    </head>

    <body>
    <div class="container-fluid">
        <div class="row">
            <h2>Update Upload</h2>

            <form action="${pageContext.request.contextPath}/mcedt/updateAddRequest" method="post"
                  enctype="multipart/form-data">

            <jsp:include page="messages.jsp"/>

            <div class="mb-3">
                <label for="resourceId">Upload ID</label>
                <input type="text" name="resourceId" id="resourceId" readonly
                       value="${carlos:forHtmlAttribute(page.resourceId)}"/>
            </div>

            <div class="mb-3">
                <label for="content">File Upload</label>
                <input type="file" name="content" id="content"/>
            </div>

            <div class="mb-3" style="margin-top: 1em;">
                <div>
                    <button type="submit" class="btn btn-primary">Update</button>
                    <a class="btn btn-secondary" href="${pageContext.request.contextPath}/mcedt/update">Cancel</a>
                </div>
            </div>
            </form>
        </div>
    </div>
    </body>
</html>

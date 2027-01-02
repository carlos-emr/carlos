<%--

    Copyright (c) 2014-2015. KAI Innovations Inc. All Rights Reserved.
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
        <jsp:include page="/WEB-INF/jsp/mcedt/mailbox/head-includes.jsp"/>
        <carlos:stylesheet href="/mcedt/mailbox/css/mcedt.css"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/mcedt/addUpload.js" defer="defer"/>
        <title>MCEDT: Upload</title>
    </head>
    <body>
    <div class="greyBox">
        <div class="center">
            <h1>Upload Details</h1>
            <jsp:include page="/WEB-INF/jsp/mcedt/messages.jsp"/>
            <form action="${pageContext.request.contextPath}/mcedt/addUploadFile" method="post"
                  enctype="multipart/form-data">
                <label for="addUploadFile">Upload your file</label>
                <input type="file" name="addUploadFile" id="addUploadFile" style="width:95%; margin-top:5px;"/>
                <div class="row topMargin30">
                    <button type="submit" class="noBorder greenBox flatLink font12 rightMargin5">Create</button>
                    <button type="button" class="noBorder blackBox flatLink font12"
                            data-on-click="mcedt.addUpload.cancel"
                            data-href="${pageContext.request.contextPath}/mcedt/upload">
                        Cancel
                    </button>
                </div>
            </form>
        </div>
    </div>
    </body>
</html>

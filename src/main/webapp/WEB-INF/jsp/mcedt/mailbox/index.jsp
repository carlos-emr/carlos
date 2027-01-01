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
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta http-equiv="Content-type" content="text/html; charset=utf-8"/>
    <title>MCEDT</title>
    <carlos:stylesheet href="/css/carlosPage.css"/>
    <carlos:stylesheet href="/mcedt/mailbox/css/mcedt.css"/>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/mcedt/spinner.js" defer="defer"/>
    <carlos:script src="/js/mcedt/mailbox.js" defer="defer"/>
</head>
<body id="page">
<jsp:include page="spinner.jsp"/>
<div class="tabs"
     data-start="mcedt.mailbox"
     data-sent-list-address="${pageContext.request.contextPath}/mcedt/sentList"
     data-download-list-address="${pageContext.request.contextPath}/mcedt/downloadList"
     data-auto-download-address="${pageContext.request.contextPath}/mcedt/kaiautodl"
     data-auto-upload-address="${pageContext.request.contextPath}/mcedt/autoUpload"
     data-default-service-id="${carlos:forHtmlAttribute(page.defaultServiceId)}"
     data-load-error-message="This page did not finish loading. Please reload it and try again.">
    <div id="tabWrapper" class="show tabWrapper">
        <ul class="tabNavigation">
            <li><a href="${pageContext.request.contextPath}/mcedt/kaimcedt"
                   class="${page.tab eq 'first' ? 'selected' : ''}">Menu</a></li>
            <li><a href="${pageContext.request.contextPath}/mcedt/upload"
                   data-on-click="mcedt.mailbox.spin"
                   class="${page.tab eq 'upload' ? 'selected' : ''}">Upload</a></li>
            <li><a href="#sent"
                   data-on-click="mcedt.mailbox.openSent"
                   class="${page.tab eq 'sent' ? 'selected' : ''}">Sent</a></li>
            <li><a href="#download"
                   data-on-click="mcedt.mailbox.openDownload"
                   class="${page.tab eq 'download' ? 'selected' : ''}">Download</a></li>
        </ul>
    </div>
    <c:choose>
        <c:when test="${page.tab eq 'upload'}">
            <div id="upload" class="greyBox">
                <div class="center">
                    <h1>Upload</h1>
                    <jsp:include page="upload.jsp"/>
                </div>
            </div>
        </c:when>
        <c:when test="${page.tab eq 'sent'}">
            <div id="sent" class="greyBox">
                <div class="center">
                    <h1>Sent Items</h1>
                    <jsp:include page="sent.jsp"/>
                </div>
            </div>
        </c:when>
        <c:when test="${page.tab eq 'download'}">
            <div id="download" class="greyBox">
                <div class="center">
                    <h1>Download</h1>
                    <jsp:include page="download.jsp"/>
                </div>
            </div>
        </c:when>
        <c:otherwise>
            <div id="first" class="greyBox">
                <div class="center">
                    <div class="row bottomPadding20">
                        <h1>Welcome To MCEDT</h1>
                        <div style="width: 65%; float: left; padding-right:5%;">
                            <h2>Use the buttons below to automate the upload and download process, or use the tabs
                                to handle it manually.</h2>
                        </div>

                        <div class="navbar" style="width: 30%; float: right;">
                            <p class="greenText bold capital font14" style="margin-top:5px;">Other Tools</p>
                            <div class="container-fluid" style="vertical-align: middle !important;">
                                <button type="button" class="flatLink black font12 bottomMargin20"
                                        data-on-click="mcedt.mailbox.navigate"
                                        data-href="${pageContext.request.contextPath}/mcedt/kaichpass">
                                    Change Password
                                </button>
                            </div>
                            <div class="container-fluid" style="vertical-align: middle !important;">
                                <button type="button" class="flatLink black font12" disabled>Check Connection</button>
                            </div>
                        </div>
                    </div>

                    <div class="navbar">
                        <div class="container-fluid"
                             style="vertical-align: middle !important; width: 65%; float: left;">
                            <button type="button" class="green flatLink font14"
                                    style="width:45%; padding:20px; margin-right:2%;"
                                    data-on-click="mcedt.mailbox.downloadAll">
                                <img src="${pageContext.request.contextPath}/mcedt/mailbox/img/download.png" alt="" style="float:left;"/>
                                Download new files (EDT &gt;&gt; Oscar)
                            </button>
                            <button type="button" class="green flatLink font14" style="width:45%; padding:20px;"
                                    data-on-click="mcedt.mailbox.uploadAll">
                                <img src="${pageContext.request.contextPath}/mcedt/mailbox/img/upload.png" alt="" style="float:left;"/>
                                Upload new files (Oscar &gt;&gt; EDT)
                            </button>
                        </div>
                    </div>
                </div>
            </div>
        </c:otherwise>
    </c:choose>
</div>
</body>
</html>

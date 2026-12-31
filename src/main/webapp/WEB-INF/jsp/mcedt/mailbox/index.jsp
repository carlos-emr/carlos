<%--

    Copyright (c) 2014-2015. KAI Innovations Inc. All Rights Reserved.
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
<%@ page import="io.github.carlos_emr.carlos.integration.mcedt.mailbox.ActionUtils" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<c:if test="${empty tab}"><c:set var="tab" value="first"/></c:if>
<% request.setAttribute("serviceIds", ActionUtils.getServiceIds()); %>
<html lang="${pageContext.request.locale.language}">
<head>
    <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/share/javascript/carlosCsrfForm.js"></script>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <meta http-equiv="Content-type" content="text/html; charset=utf-8"/>
    <title>MCEDT</title>
    <link href="mailbox/css/mcedt.css" rel="stylesheet" type="text/css">
    <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/jquery/jquery-3.7.1.min.js"></script>
    <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/jquery/jquery-compat.js"></script>
    <script type="text/javascript">
        function openSent() {
            return post('${carlos:forJavaScript(pageContext.request.contextPath)}/mcedt/sentList',
                {serviceId: '${carlos:forJavaScript(serviceIds[0])}', status: 'UPLOADED'});
        }

        function openDownload() {
            return post('${carlos:forJavaScript(pageContext.request.contextPath)}/mcedt/downloadList',
                {serviceId: '${carlos:forJavaScript(serviceIds[0])}'});
        }

        function downloadAll() {
            return post('${carlos:forJavaScript(pageContext.request.contextPath)}/mcedt/kaiautodl', {});
        }

        function uploadAll() {
            return post('${carlos:forJavaScript(pageContext.request.contextPath)}/mcedt/autoUpload', {});
        }

        function post(address, fields) {
            // carlosPostForm attaches the CSRF token, which CSRFGuard cannot inject into a runtime-built
            // form in time. Without it the POST would only be refused (403), so say so (#4130).
            if (typeof carlosPostForm !== 'function') {
                alert('This page did not finish loading. Please reload it and try again.');
                return false;
            }
            ShowSpin(true);
            carlosPostForm(address, fields).catch(HideSpin);
            return false;
        }

        $(function () {
            // The Ministry takes at most five files at a time.
            function applyLimit() {
                var picked = $('input[type="checkbox"]:checked').length;
                $('input[type="checkbox"]').not(':checked').prop('disabled', picked >= 5);
                $('button.needsFile').prop('disabled', picked === 0);
            }

            $('input[type="checkbox"]').click(applyLimit);
            $('#unselect').click(function () {
                $('input[type="checkbox"]').prop('checked', false);
                applyLimit();
            });
        });
    </script>
</head>
<body id="page">
<jsp:include page="spinner.jsp"/>
<div class="tabs">
    <div id="tabWrapper" class="show tabWrapper">
        <ul class="tabNavigation">
            <li><a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/mcedt/kaimcedt"
                   class="${tab eq 'first' ? 'selected' : ''}">Menu</a></li>
            <li><a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/mcedt/upload" onclick="ShowSpin(true);"
                   class="${tab eq 'upload' ? 'selected' : ''}">Upload</a></li>
            <li><a href="#sent" onclick="return openSent();" class="${tab eq 'sent' ? 'selected' : ''}">Sent</a></li>
            <li><a href="#download" onclick="return openDownload();"
                   class="${tab eq 'download' ? 'selected' : ''}">Download</a></li>
        </ul>
    </div>
    <c:choose>
        <c:when test="${tab eq 'upload'}">
            <div id="upload" class="greyBox">
                <div class="center">
                    <h1>Upload</h1>
                    <jsp:include page="upload.jsp"/>
                </div>
            </div>
        </c:when>
        <c:when test="${tab eq 'sent'}">
            <div id="sent" class="greyBox">
                <div class="center">
                    <h1>Sent Items</h1>
                    <jsp:include page="sent.jsp"/>
                </div>
            </div>
        </c:when>
        <c:when test="${tab eq 'download'}">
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
                                        onclick="window.location.href = '${carlos:forJavaScriptAttribute(pageContext.request.contextPath)}/mcedt/kaichpass';">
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
                                    style="width:45%; padding:20px; margin-right:2%;" onclick="downloadAll();">
                                <img src="mailbox/img/download.png" style="float:left;"/>
                                Download new files (EDT >> Oscar)
                            </button>
                            <button type="button" class="green flatLink font14" style="width:45%; padding:20px;"
                                    onclick="uploadAll();">
                                <img src="mailbox/img/upload.png" style="float:left;"/>
                                Upload new files (Oscar >> EDT)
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

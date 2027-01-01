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
<%--
    Purpose: Legacy HTML5 multi-file inbox document uploader popup.
    Parameters: page (Html5AddDocumentsViewModel populated by DocumentEditorController#addSeveral).
    @since 2010
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="inboxmanager.document.uploadDoc"/></title>
    <carlos:stylesheet href="/share/css/OscarStandardLayout.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/share/css/noswfupload.css"/>
    <carlos:stylesheet href="/share/css/noswfupload-icons.css"/>
    <carlos:script src="/share/javascript/noswfupload.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/documentManager/html5AddDocuments.js" defer="defer"/>
    <style>
        html, body {
            height: 100%;
            margin: 0;
            padding: 0;
            background-color: #eeeeff;
        }

        .uploader-table {
            width: 100%;
            height: 100%;
            border-collapse: collapse;
        }

        .uploader-header {
            height: 28px;
            background-color: #003399;
            color: #ffffff;
            font-weight: bold;
            padding: 4px 8px;
        }

        .uploader-body {
            vertical-align: top;
            padding: 12px;
        }

        div.noswfupload {
            display: block;
            box-sizing: border-box;
            width: 100%;
        }

        #noswfuploadSubmit {
            display: block;
            margin-top: 4px;
        }

        .uploader-controls {
            margin-top: 12px;
        }

        .uploader-row {
            margin-bottom: 8px;
        }

        .uploader-label {
            display: inline-block;
            width: 110px;
            font-weight: bold;
        }
    </style>
</head>
<body>
<div data-start="documentManager.html5AddDocuments"
     data-upload-url="${pageContext.request.contextPath}/documentManager/UploadInboxDocument"
     data-queue-id="${carlos:forHtmlAttribute(page.queueId())}"
     data-provider-no="${carlos:forHtmlAttribute(page.defaultProviderNo())}">
    <input type="hidden" id="queue" value="${carlos:forHtmlAttribute(page.queueId())}"/>
    <input type="hidden" id="provider" value="${carlos:forHtmlAttribute(page.defaultProviderNo())}"/>
    <table class="uploader-table">
        <tr>
            <td class="uploader-header">
                <i class="fa-solid fa-upload" aria-hidden="true"></i>
                <fmt:message key="inboxmanager.document.uploadDoc"/>
            </td>
        </tr>
        <tr>
            <td class="uploader-body">
                <div class="uploader-controls">
                    <div class="uploader-row">
                        <label class="uploader-label" for="queueDrop"><fmt:message key="dms.addDocument.msgFunction"/></label>
                        <select id="queueDrop" name="queueDrop" data-on-change="documentManager.html5AddDocuments.queue">
                            <c:forEach items="${page.queues()}" var="queue">
                                <option value="${carlos:forHtmlAttribute(queue.id())}"<c:if test="${queue.id() eq page.queueId()}"> selected="selected"</c:if>><carlos:encode value="${queue.name()}"/></option>
                            </c:forEach>
                        </select>
                    </div>
                    <div class="uploader-row">
                        <label class="uploader-label" for="providerDrop"><fmt:message key="dms.documentReport.msgProvider"/></label>
                        <select id="providerDrop" name="providerDrop" data-on-change="documentManager.html5AddDocuments.provider">
                            <option value="${carlos:forHtmlAttribute(page.defaultProviderNo())}" selected="selected"><fmt:message key="dms.documentUploader.none"/></option>
                            <c:forEach items="${page.providers()}" var="provider">
                                <option value="${carlos:forHtmlAttribute(provider.providerNo())}"><carlos:encode value="${provider.lastName()}"/>, <carlos:encode value="${provider.firstName()}"/></option>
                            </c:forEach>
                        </select>
                    </div>
                </div>
                <form id="noswfupload_form" method="post"
                      action="${pageContext.request.contextPath}/documentManager/UploadInboxDocument"
                      enctype="multipart/form-data">
                    <div>
                        <input type="file" name="filedata" multiple="multiple"/>
                        <input id="noswfuploadSubmit" class="submit" type="submit" value="Upload File"/>
                    </div>
                </form>
            </td>
        </tr>
    </table>
</div>
</body>
</html>

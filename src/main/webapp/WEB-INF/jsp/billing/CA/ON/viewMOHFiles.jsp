<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
    of the License, or (at your option) any later version.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
    GNU General Public License for more details.

    You should have received a copy of the GNU General Public License
    along with this program; if not, write to the Free Software
    Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos

    SPDX-License-Identifier: GPL-2.0-or-later
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<security:oscarSec roleName="${__roleName}" objectName="_admin,_admin.backup,_admin.billing" rights="r" reverse="true">
    <c:redirect url="/securityError?type=_admin.billing"/>
</security:oscarSec>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8">
    <title><fmt:message key="admin.admin.viewMOHFiles"/></title>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/bootstrap/5.3.8/css/bootstrap.min.css">
    <script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/billing-on-moh-files.js" defer></script>
</head>
<body class="p-3">
<%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>

<div class="container-fluid" id="mohFilesApp"
     data-context-path="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"
     data-project-home="${carlos:forHtmlAttribute(mohModel.projectHome)}">

    <h1 class="h4 mb-3"><fmt:message key="admin.admin.viewMOHFiles"/></h1>

    <c:if test="${not empty mohModel.errorMessages}">
        <div class="alert alert-danger" role="alert">
            <ul class="mb-0">
                <c:forEach var="msg" items="${mohModel.errorMessages}">
                    <li><carlos:encode value="${msg}" context="html"/></li>
                </c:forEach>
            </ul>
        </div>
    </c:if>

    <c:if test="${not empty mohModel.infoMessages}">
        <div class="alert alert-success" role="status">
            <ul class="mb-0">
                <c:forEach var="msg" items="${mohModel.infoMessages}">
                    <li><carlos:encode value="${msg}" context="html"/></li>
                </c:forEach>
            </ul>
        </div>
    </c:if>

    <c:if test="${not empty mohModel.unzipMessage}">
        <div class="alert alert-warning" role="alert">
            <carlos:encode value="${mohModel.unzipMessage}" context="html"/>
        </div>
    </c:if>

    <form id="form" method="post"
          action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/ON/moveMOHFiles">
        <input type="hidden" id="filename" name="filename" value=""/>
        <input type="hidden" id="reportFolder" name="folder" value="${carlos:forHtmlAttribute(mohModel.selectedFolder)}"/>
    </form>

    <div class="mb-3">
        <label for="mohFolderTop" class="form-label">Folder</label>
        <select id="mohFolderTop" name="folder" class="form-select form-select-sm w-auto d-inline-block"
                data-moh-folder-select="true">
            <option value="inbox" <c:if test="${mohModel.inbox}">selected="selected"</c:if>>Inbox</option>
            <option value="outbox" <c:if test="${mohModel.outbox}">selected="selected"</c:if>>Outbox</option>
            <option value="sent" <c:if test="${mohModel.sent}">selected="selected"</c:if>>Sent</option>
            <option value="archive" <c:if test="${mohModel.archive}">selected="selected"</c:if>>Archive</option>
        </select>
    </div>

    <c:choose>
        <c:when test="${mohModel.inbox}">
            <form id="archiveMohFilesForm" method="post"
                  action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/ON/moveMOHFiles">
                <input type="hidden" name="folder" value="inbox"/>
                <div class="mb-2">
                    <input type="submit" value="Archive" class="btn btn-primary btn-sm"/>
                </div>
                <table class="table table-striped table-sm align-middle">
                    <thead>
                    <tr>
                        <th><input type="checkbox" id="selectAllMohFiles" aria-label="Select all MOH files"/></th>
                        <th>File</th>
                        <th>Date</th>
                        <th>Download</th>
                    </tr>
                    </thead>
                    <tbody>
                    <c:forEach var="file" items="${mohModel.files}">
                        <tr>
                            <td>
                                <input type="checkbox" name="mohFile"
                                       value="${carlos:forHtmlAttribute(file.displayName)}"/>
                            </td>
                            <td>
                                <a href="#" class="moh-file-view-link"
                                   data-filename="${carlos:forHtmlAttribute(file.urlEncodedName)}"><carlos:encode value="${file.displayName}" context="html"/></a>
                                <c:if test="${not empty file.unzipMessage}">
                                    <span class="ms-2 text-muted"><carlos:encode value="${file.unzipMessage}" context="html"/></span>
                                </c:if>
                            </td>
                            <td><carlos:encode value="${file.date}" context="html"/></td>
                            <td>
                                <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/ON/moveMOHFiles?folder=${carlos:forUriComponent(mohModel.selectedFolder)}&amp;download=${carlos:forUriComponent(file.displayName)}">Download</a>
                            </td>
                        </tr>
                    </c:forEach>
                    </tbody>
                </table>
            </form>
        </c:when>
        <c:otherwise>
            <table class="table table-striped table-sm align-middle">
                <thead>
                <tr>
                    <th>File</th>
                    <th>Date</th>
                    <c:if test="${mohModel.providesAccessToFiles}">
                        <th>Download</th>
                    </c:if>
                </tr>
                </thead>
                <tbody>
                <c:forEach var="file" items="${mohModel.files}">
                    <tr>
                        <td>
                            <c:choose>
                                <c:when test="${mohModel.providesAccessToFiles}">
                                    <a href="#" class="moh-file-view-link"
                                       data-filename="${carlos:forHtmlAttribute(file.urlEncodedName)}"><carlos:encode value="${file.displayName}" context="html"/></a>
                                    <c:if test="${not empty file.unzipMessage}">
                                        <span class="ms-2 text-muted"><carlos:encode value="${file.unzipMessage}" context="html"/></span>
                                    </c:if>
                                </c:when>
                                <c:otherwise>
                                    <carlos:encode value="${file.displayName}" context="html"/>
                                </c:otherwise>
                            </c:choose>
                        </td>
                        <td><carlos:encode value="${file.date}" context="html"/></td>
                        <c:if test="${mohModel.providesAccessToFiles}">
                            <td>
                                <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/ON/moveMOHFiles?folder=${carlos:forUriComponent(mohModel.selectedFolder)}&amp;download=${carlos:forUriComponent(file.displayName)}">Download</a>
                            </td>
                        </c:if>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
        </c:otherwise>
    </c:choose>

    <c:if test="${fn:length(mohModel.files) > 20}">
        <div class="mt-3">
            <label for="mohFolderBottom" class="form-label">Folder</label>
            <select id="mohFolderBottom" name="folder" class="form-select form-select-sm w-auto d-inline-block"
                    data-moh-folder-select="true">
                <option value="inbox" <c:if test="${mohModel.inbox}">selected="selected"</c:if>>Inbox</option>
                <option value="outbox" <c:if test="${mohModel.outbox}">selected="selected"</c:if>>Outbox</option>
                <option value="sent" <c:if test="${mohModel.sent}">selected="selected"</c:if>>Sent</option>
                <option value="archive" <c:if test="${mohModel.archive}">selected="selected"</c:if>>Archive</option>
            </select>
        </div>
    </c:if>
</div>
</body>
</html>

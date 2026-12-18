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
    <c:redirect url="${pageContext.request.contextPath}/logoutPage"/>
</security:oscarSec>
<!DOCTYPE html>
<html lang="en">
<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
    <link href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">
    <title><fmt:message key="admin.admin.viewMOHFiles"/></title>
</head>
<body class="p-3">
<%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>

<div id="mohFilesRoot"
     class="container-fluid"
     data-context-path="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"
     data-project-home="${carlos:forHtmlAttribute(mohModel.projectHome)}">

    <h3 class="mb-3"><fmt:message key="admin.admin.viewMOHFiles"/></h3>

    <c:set var="mohErrorMessages" value="${sessionScope['io.github.carlos_emr.carlos.utility.WebUtils.ERROR_MESSAGE_SESSION_KEY']}"/>
    <c:if test="${not empty mohErrorMessages}">
        <div class="alert alert-danger" role="alert">
            <ul class="mb-0">
                <c:forEach var="errMsg" items="${mohErrorMessages}">
                    <li><carlos:encode value="${errMsg}"/></li>
                </c:forEach>
            </ul>
        </div>
        <c:remove var="io.github.carlos_emr.carlos.utility.WebUtils.ERROR_MESSAGE_SESSION_KEY" scope="session"/>
    </c:if>

    <c:set var="mohInfoMessages" value="${sessionScope['io.github.carlos_emr.carlos.utility.WebUtils.INFO_MESSAGE_SESSION_KEY']}"/>
    <c:if test="${not empty mohInfoMessages}">
        <div class="alert alert-success" role="status">
            <ul class="mb-0">
                <c:forEach var="infoMsg" items="${mohInfoMessages}">
                    <li><carlos:encode value="${infoMsg}"/></li>
                </c:forEach>
            </ul>
        </div>
        <c:remove var="io.github.carlos_emr.carlos.utility.WebUtils.INFO_MESSAGE_SESSION_KEY" scope="session"/>
    </c:if>

    <form id="form" method="POST" action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/ON/moveMOHFiles">
        <input type="hidden" id="filename" name="filename" value="">
        <input type="hidden" id="reportFolder" name="folder" value="">
    </form>

    <div class="mb-3 d-flex align-items-center gap-2">
        <label for="mohFolderTop" class="form-label mb-0 fw-semibold">Folder:</label>
        <select id="mohFolderTop" name="folder" class="form-select form-select-sm w-auto js-moh-folder-select">
            <option value="inbox"<c:if test="${mohModel.inbox}"> selected="selected"</c:if>>Inbox</option>
            <option value="outbox"<c:if test="${mohModel.outbox}"> selected="selected"</c:if>>Outbox</option>
            <option value="sent"<c:if test="${mohModel.sent}"> selected="selected"</c:if>>Sent</option>
            <option value="archive"<c:if test="${mohModel.archive}"> selected="selected"</c:if>>Archive</option>
        </select>
    </div>

    <c:choose>
        <c:when test="${mohModel.inbox}">
            <form id="mohArchiveForm" method="POST" action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/ON/moveMOHFiles">
                <input type="hidden" name="folder" value="inbox">
                <div class="mb-2">
                    <input type="submit" value="Archive" class="btn btn-secondary">
                </div>
                <table class="table table-sm table-striped table-hover align-middle">
                    <thead>
                    <tr>
                        <th scope="col">
                            <input type="checkbox" id="mohSelectAll" aria-label="Select all">
                        </th>
                        <th scope="col">View File</th>
                        <th scope="col">Download</th>
                        <th scope="col">Date</th>
                    </tr>
                    </thead>
                    <tbody>
                    <c:forEach var="file" items="${mohModel.files}">
                        <tr>
                            <td>
                                <input type="checkbox"
                                       name="mohFile"
                                       value="${carlos:forHtmlAttribute(file.urlEncodedName)}"
                                       title="select to archive"/>
                            </td>
                            <td>
                                <a href="#"
                                   class="js-moh-view-file"
                                   data-filename="${carlos:forHtmlAttribute(file.urlEncodedName)}"><carlos:encode value="${file.displayName}"/></a><c:if test="${not empty file.unzipMessage}"> <span class="text-danger"><carlos:encode value="${file.unzipMessage}"/></span></c:if>
                            </td>
                            <td>
                                <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/ON/moveMOHFiles?folder=${carlos:forUriComponent(fn:toLowerCase(mohModel.selectedFolder))}&amp;download=${carlos:forUriComponent(file.displayName)}">Download</a>
                            </td>
                            <td><carlos:encode value="${file.date}"/></td>
                        </tr>
                    </c:forEach>
                    </tbody>
                </table>
                <c:if test="${fn:length(mohModel.files) > 20}">
                    <div class="mt-2">
                        <input type="submit" value="Archive" class="btn btn-secondary">
                    </div>
                </c:if>
            </form>
        </c:when>
        <c:otherwise>
            <table class="table table-sm table-striped table-hover align-middle">
                <thead>
                <tr>
                    <th scope="col">File</th>
                    <c:if test="${mohModel.providesAccessToFiles}">
                        <th scope="col">Download</th>
                    </c:if>
                    <th scope="col">Date</th>
                </tr>
                </thead>
                <tbody>
                <c:forEach var="file" items="${mohModel.files}">
                    <tr>
                        <td>
                            <c:choose>
                                <c:when test="${mohModel.providesAccessToFiles}">
                                    <a href="#"
                                       class="js-moh-view-file"
                                       data-filename="${carlos:forHtmlAttribute(file.urlEncodedName)}"><carlos:encode value="${file.displayName}"/></a><c:if test="${not empty file.unzipMessage}"> <span class="text-danger"><carlos:encode value="${file.unzipMessage}"/></span></c:if>
                                </c:when>
                                <c:otherwise>
                                    <carlos:encode value="${file.displayName}"/>
                                </c:otherwise>
                            </c:choose>
                        </td>
                        <c:if test="${mohModel.providesAccessToFiles}">
                            <td>
                                <a href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/ON/moveMOHFiles?folder=${carlos:forUriComponent(fn:toLowerCase(mohModel.selectedFolder))}&amp;download=${carlos:forUriComponent(file.displayName)}">Download</a>
                            </td>
                        </c:if>
                        <td><carlos:encode value="${file.date}"/></td>
                    </tr>
                </c:forEach>
                </tbody>
            </table>
        </c:otherwise>
    </c:choose>

    <c:if test="${fn:length(mohModel.files) > 20}">
        <div class="mt-3 d-flex align-items-center gap-2">
            <label for="mohFolderBottom" class="form-label mb-0 fw-semibold">Folder:</label>
            <select id="mohFolderBottom" name="folder" class="form-select form-select-sm w-auto js-moh-folder-select">
                <option value="inbox"<c:if test="${mohModel.inbox}"> selected="selected"</c:if>>Inbox</option>
                <option value="outbox"<c:if test="${mohModel.outbox}"> selected="selected"</c:if>>Outbox</option>
                <option value="sent"<c:if test="${mohModel.sent}"> selected="selected"</c:if>>Sent</option>
                <option value="archive"<c:if test="${mohModel.archive}"> selected="selected"</c:if>>Archive</option>
            </select>
        </div>
    </c:if>
</div>

<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/billing-on-moh-files.js" defer></script>
</body>
</html>

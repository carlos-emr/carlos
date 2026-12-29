<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos

    SPDX-License-Identifier: GPL-3.0-or-later
--%>
<%--
  Purpose: Scriptlet-free administration view for browsing, downloading, and archiving Ontario MOH EDT files.
  Paired action: OnMohFilesController populates mohFilesViewModel, roleName, pageLang.
  Client interactions are handled exclusively by external script js/billing-on-moh-files.js.
  @since 2026-12-19
--%>
<%@ page language="java" contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>

<fmt:setBundle basename="oscarResources"/>

<security:oscarSec roleName="${roleName}" objectName="_admin,_admin.backup,_admin.billing" rights="r" reverse="true">
    <c:redirect url="/securityError?type=_admin.billing"/>
</security:oscarSec>

<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(not empty pageLang ? pageLang : pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <link rel="icon" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/images/favicon.ico"/>
    <title><fmt:message key="admin.admin.viewMOHFiles"/></title>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/library/bootstrap/5.3.8/css/bootstrap.min.css">
</head>
<body class="bg-light">
<%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>

<main class="container-fluid py-4" id="mohFilesApp"
      data-context-path="${carlos:forHtmlAttribute(pageContext.request.contextPath)}">
    <header class="d-flex flex-wrap align-items-center justify-content-between gap-3 mb-3">
        <h1 class="h4 mb-0"><fmt:message key="admin.admin.viewMOHFiles"/></h1>
        <div class="d-flex align-items-center gap-2">
            <label for="mohFolderSelect" class="form-label mb-0 fw-semibold">Folder</label>
            <select id="mohFolderSelect" name="folder" class="form-select form-select-sm w-auto"
                    data-context-path="${carlos:forHtmlAttribute(pageContext.request.contextPath)}">
                <option value="inbox" <c:if test="${mohFilesViewModel.inboxSelected}">selected</c:if>>Inbox</option>
                <option value="outbox" <c:if test="${mohFilesViewModel.outboxSelected}">selected</c:if>>Outbox</option>
                <option value="sent" <c:if test="${mohFilesViewModel.sentSelected}">selected</c:if>>Sent</option>
                <option value="archive" <c:if test="${mohFilesViewModel.archiveSelected}">selected</c:if>>Archive</option>
            </select>
        </div>
    </header>

    <div id="mohClientNotice" class="alert alert-warning d-none" role="alert"></div>

    <c:if test="${not empty mohFilesViewModel.errorMessages}">
        <div class="alert alert-danger" role="alert">
            <ul class="mb-0">
                <c:forEach var="errMsg" items="${mohFilesViewModel.errorMessages}">
                    <li><carlos:encode value="${errMsg}" context="html"/></li>
                </c:forEach>
            </ul>
        </div>
    </c:if>

    <c:if test="${not empty mohFilesViewModel.infoMessages}">
        <div class="alert alert-success" role="status">
            <ul class="mb-0">
                <c:forEach var="infoMsg" items="${mohFilesViewModel.infoMessages}">
                    <li><carlos:encode value="${infoMsg}" context="html"/></li>
                </c:forEach>
            </ul>
        </div>
    </c:if>

    <c:if test="${not empty mohFilesViewModel.unzipMessage}">
        <div class="alert alert-warning" role="alert">
            <carlos:encode value="${mohFilesViewModel.unzipMessage}" context="html"/>
        </div>
    </c:if>

    <form id="mohViewDispatchForm" method="post"
          action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/ON/moveMOHFiles"
          data-context-path="${carlos:forHtmlAttribute(pageContext.request.contextPath)}">
        <input type="hidden" id="filename" name="filename" value="">
        <input type="hidden" id="reportFolder" name="folder"
               value="${carlos:forHtmlAttribute(mohFilesViewModel.selectedFolder)}">
    </form>

    <form id="mohUnzipForm" method="post"
          action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/ON/moveMOHFiles">
        <input type="hidden" id="unzipFilename" name="unzipfile" value="">
        <input type="hidden" id="unzipFolder" name="folder"
               value="${carlos:forHtmlAttribute(mohFilesViewModel.selectedFolder)}">
    </form>

    <c:choose>
        <c:when test="${mohFilesViewModel.inboxSelected}">
            <form id="mohArchiveForm" method="post"
                  action="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/ON/moveMOHFiles">
                <input type="hidden" name="folder"
                       value="${carlos:forHtmlAttribute(mohFilesViewModel.selectedFolder)}">
                <div class="mb-3">
                    <input type="submit" class="btn btn-primary btn-sm" value="Archive">
                </div>
                <div class="table-responsive bg-white border rounded shadow-sm">
                    <table class="table table-striped table-hover align-middle mb-0">
                        <thead class="table-light">
                            <tr>
                                <th scope="col" class="w-auto">
                                    <input type="checkbox" id="mohSelectAll" class="form-check-input"
                                           aria-label="Select all MOH files">
                                </th>
                                <th scope="col">File Name</th>
                                <th scope="col">Modified</th>
                                <th scope="col">Actions</th>
                            </tr>
                        </thead>
                        <tbody>
                            <c:forEach var="file" items="${mohFilesViewModel.files}">
                                <tr>
                                    <td>
                                        <input type="checkbox" class="form-check-input" name="mohFile"
                                               value="${carlos:forHtmlAttribute(file.displayName)}">
                                    </td>
                                    <td>
                                        <a href="#" class="moh-file-view-link"
                                           data-filename="${carlos:forHtmlAttribute(file.urlEncodedName)}"><carlos:encode value="${file.displayName}" context="html"/></a>
                                    </td>
                                    <td><carlos:encode value="${file.lastModifiedDate}" context="html"/></td>
                                    <td>
                                        <a class="btn btn-sm btn-outline-secondary"
                                           href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/ON/moveMOHFiles?folder=${carlos:forUriComponent(mohFilesViewModel.selectedFolder)}&amp;download=${carlos:forUriComponent(file.displayName)}">Download</a>
                                    </td>
                                </tr>
                            </c:forEach>
                            <c:if test="${mohFilesViewModel.listed and empty mohFilesViewModel.files}">
                                <tr>
                                    <td colspan="4" class="text-muted text-center py-3">No files found in this folder.</td>
                                </tr>
                            </c:if>
                        </tbody>
                    </table>
                </div>
            </form>
        </c:when>
        <c:otherwise>
            <div class="table-responsive bg-white border rounded shadow-sm">
                <table class="table table-striped table-hover align-middle mb-0">
                    <thead class="table-light">
                        <tr>
                            <th scope="col">File Name</th>
                            <th scope="col">Modified</th>
                            <c:if test="${mohFilesViewModel.directAccessPermitted}">
                                <th scope="col">Actions</th>
                            </c:if>
                        </tr>
                    </thead>
                    <tbody>
                        <c:forEach var="file" items="${mohFilesViewModel.files}">
                            <tr>
                                <td>
                                    <c:choose>
                                        <c:when test="${mohFilesViewModel.directAccessPermitted}">
                                            <a href="#" class="moh-file-view-link"
                                               data-filename="${carlos:forHtmlAttribute(file.urlEncodedName)}"><carlos:encode value="${file.displayName}" context="html"/></a>
                                        </c:when>
                                        <c:otherwise>
                                            <carlos:encode value="${file.displayName}" context="html"/>
                                        </c:otherwise>
                                    </c:choose>
                                </td>
                                <td><carlos:encode value="${file.lastModifiedDate}" context="html"/></td>
                                <c:if test="${mohFilesViewModel.directAccessPermitted}">
                                    <td>
                                        <a class="btn btn-sm btn-outline-secondary"
                                           href="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/ON/moveMOHFiles?folder=${carlos:forUriComponent(mohFilesViewModel.selectedFolder)}&amp;download=${carlos:forUriComponent(file.displayName)}">Download</a>
                                    </td>
                                </c:if>
                            </tr>
                        </c:forEach>
                        <c:if test="${mohFilesViewModel.listed and empty mohFilesViewModel.files}">
                            <tr>
                                <td colspan="${mohFilesViewModel.directAccessPermitted ? 3 : 2}"
                                    class="text-muted text-center py-3">No files found in this folder.</td>
                            </tr>
                        </c:if>
                    </tbody>
                </table>
            </div>
        </c:otherwise>
    </c:choose>
</main>

<script src="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/js/billing-on-moh-files.js" defer></script>
</body>
</html>

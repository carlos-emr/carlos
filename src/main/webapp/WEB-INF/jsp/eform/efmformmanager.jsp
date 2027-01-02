<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  Purpose: Manage installed eForm templates from the administration interface.
  Features: Ordering, upload/import controls, token-aware deletion and support for
  full-page or AJAX-fragment rendering without replacing the shell's jQuery.
  @since 2026-09-17
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="eform.uploadhtml.editform" var="editFormLabel"/>
<fmt:message key="eform.uploadhtml.editHtmlSource" var="editHtmlSourceLabel"/>
<fmt:message key="eform.uploadhtml.openInVisualEditor" var="openInVisualLabel"/>
<fmt:message key="eform.uploadhtml.btnExport" var="exportLabel"/>
<fmt:message key="eform.uploadhtml.btnDelete" var="deleteLabel"/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title>E-Form Manager</title>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
        <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
        <carlos:stylesheet href="/css/eform/eformManager.css"/>
        <c:if test="${not page.isAjaxFragment()}">
            <carlos:script src="/library/jquery/jquery-3.7.1.min.js"/>
            <carlos:script src="/library/jquery/jquery-compat.js"/>
        </c:if>
        <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js"/>
        <carlos:script src="/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js"/>
        <%@ include file="/WEB-INF/jsp/eform/eformBootstrapScript.jspf" %>
        <carlos:script src="/js/global.js"/>
        <carlos:script src="/js/carlosPage.js"/>
        <carlos:script src="/js/eform/eformFormManager.js"/>
    </head>
    <body>
    <div data-start="eform.manager" data-settings="${carlos:forJsonAttribute(page.settings)}">
    <%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>
    <%@ include file="efmTopNav.jspf" %>

    <h3 class="eform-library-heading"><fmt:message key="eform.uploadhtml.msgLibrary"/></h3>
    <a href="${pageContext.request.contextPath}/eform/efmformmanagerdeleted" class="contentLink">View Deleted</a>

    <ul class="nav nav-pills" id="eformOptions">
        <li class="nav-item"><a class="nav-link active" data-bs-toggle="pill" href="#upload">Upload</a></li>
        <li class="nav-item"><a class="nav-link" data-bs-toggle="pill" href="#import">Import</a></li>
    </ul>

    <div class="tab-content">
        <div class="tab-pane show active" id="upload">
            <div class="row">
                <div class="card card-body bg-body-tertiary">
                    <iframe id="uploadFrame" name="uploadFrame" frameborder="0" width="100%" height="auto"
                            scrolling="no" src="${pageContext.request.contextPath}/eform/partials/upload${param.scheduleNav eq '1' ? '?scheduleNav=1' : ''}"></iframe>
                </div>
            </div>
        </div>

        <div class="tab-pane" id="import">
            <div class="row">
                <div class="card card-body bg-body-tertiary">
                    <iframe id="importFrame" name="importFrame" frameborder="0" width="100%" height="auto"
                            src="${pageContext.request.contextPath}/eform/partials/import${param.scheduleNav eq '1' ? '?scheduleNav=1' : ''}"></iframe>
                </div>
            </div>
        </div>
    </div>

    <div class="row eform-table-scroll">
        <table class="table table-sm table-striped" id="eformTbl">
            <thead>
            <tr>
                <th></th>
                <th><a href="${pageContext.request.contextPath}/eform/efmformmanager?orderby=form_name"
                       class="contentLink"><fmt:message key="eform.uploadhtml.btnFormName"/></a></th>
                <th><a href="${pageContext.request.contextPath}/eform/efmformmanager?orderby=form_subject"
                       class="contentLink"><fmt:message key="eform.uploadhtml.btnSubject"/></a></th>
                <th><a href="${pageContext.request.contextPath}/eform/efmformmanager?"
                       class="contentLink"><fmt:message key="eform.uploadhtml.btnDate"/></a></th>
                <th><fmt:message key="eform.uploadhtml.btnTime"/></th>
                <th><fmt:message key="eform.uploadhtml.btnRoleType"/></th>
                <th><fmt:message key="eform.uploadhtml.msgAction"/></th>
            </tr>
            </thead>
            <tbody>
            <c:forEach items="${page.forms}" var="curForm" varStatus="loop">
            <tr>
                <td><c:if test="${curForm.isHasFileName()}"><i class="fa-solid fa-file" title="${carlos:forHtmlAttribute(curForm.formFileName)}"></i></c:if></td>
                <td title="${carlos:forHtmlAttribute(curForm.formName)}">
                    <c:choose>
                        <c:when test="${curForm.isCanRead()}">
                            <a href="${pageContext.request.contextPath}/eform/efmshowform_data?fid=${carlos:forUriComponent(curForm.fid)}"
                               data-on-click="eform.preview" data-window="Form${loop.index}" data-window-width="900" data-window-height="600"><carlos:encode value="${curForm.formName}"/></a>
                        </c:when>
                        <c:otherwise>
                            <carlos:encode value="${curForm.formName}"/>
                        </c:otherwise>
                    </c:choose>
                </td>
                <td><carlos:encode value="${curForm.formSubject}"/></td>
                <td><carlos:encode value="${curForm.formDate}"/></td>
                <td><carlos:encode value="${curForm.formTime}"/></td>
                <td><carlos:encode value="${curForm.roleType}"/></td>
                <td>
                    <div class="btn-group">
                        <c:choose>
                            <c:when test="${curForm.isVisual()}">
                                <a class="btn btn-link eformVisualEditorLink"
                                   href="${pageContext.request.contextPath}/eform/visualEformEditor?fid=${carlos:forUriComponent(curForm.fid)}"
                                   data-editor="visual"
                                   title="${carlos:forHtmlAttribute(editFormLabel)} ${carlos:forHtmlAttribute(curForm.formName)}"><i
                                        class="fa-solid fa-pencil" title="${carlos:forHtmlAttribute(editFormLabel)}"></i></a>
                                <a class="btn btn-link contentLink"
                                   href="${pageContext.request.contextPath}/eform/efmformmanageredit?fid=${carlos:forUriComponent(curForm.fid)}"
                                   data-editor="html"
                                   title="${carlos:forHtmlAttribute(editHtmlSourceLabel)} ${carlos:forHtmlAttribute(curForm.formName)}"><i
                                        class="fa-solid fa-code" title="${carlos:forHtmlAttribute(editHtmlSourceLabel)}"></i></a>
                            </c:when>
                            <c:otherwise>
                                <a class="btn btn-link contentLink"
                                   href="${pageContext.request.contextPath}/eform/efmformmanageredit?fid=${carlos:forUriComponent(curForm.fid)}"
                                   data-editor="html"
                                   title="${carlos:forHtmlAttribute(editFormLabel)} ${carlos:forHtmlAttribute(curForm.formName)}"><i
                                        class="fa-solid fa-pencil" title="${carlos:forHtmlAttribute(editFormLabel)}"></i></a>
                                <c:if test="${curForm.isConvertible()}">
                                    <a class="btn btn-link eformVisualEditorLink"
                                       href="${pageContext.request.contextPath}/eform/visualEformEditor?fid=${carlos:forUriComponent(curForm.fid)}"
                                       data-editor="visual-convert"
                                       title="${carlos:forHtmlAttribute(openInVisualLabel)} ${carlos:forHtmlAttribute(curForm.formName)}"><i
                                            class="fa-solid fa-object-group" title="${carlos:forHtmlAttribute(openInVisualLabel)}"></i></a>
                                </c:if>
                            </c:otherwise>
                        </c:choose>

                        <c:if test="${curForm.isCanRead()}">
                            <a class="btn btn-link"
                               href="${pageContext.request.contextPath}/eform/exportEForm?fid=${carlos:forUriComponent(curForm.fid)}"
                               title="${carlos:forHtmlAttribute(exportLabel)} ${carlos:forHtmlAttribute(curForm.formName)}"><i
                                    class="fa-solid fa-download" title="${carlos:forHtmlAttribute(exportLabel)}"></i></a>
                        </c:if>

                        <c:if test="${curForm.isCanDelete()}">
                            <button type="button" class="btn btn-link contentLink"
                                    data-on-click="eform.deleteTemplate" data-fid="${carlos:forHtmlAttribute(curForm.fid)}"
                                    title="${carlos:forHtmlAttribute(deleteLabel)} ${carlos:forHtmlAttribute(curForm.formName)}"><i
                                    class="fa-solid fa-trash" title="${carlos:forHtmlAttribute(deleteLabel)}"></i></button>
                        </c:if>
                    </div>
                </td>
            </tr>
            </c:forEach>
            </tbody>
        </table>
    </div>
    <%@ include file="efmFooter.jspf" %>
    </div>
    </body>
</html>

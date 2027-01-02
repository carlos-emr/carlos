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
  Page role: Renders `addEditTemplate.jsp` for the reporting workflow.
  Access checks and view attributes are supplied by ReportTemplateLibraryController.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<c:set var="ctx" value="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${ctx}/images/favicon.ico"/>
        <title>Add / Edit Template</title>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/oscarReport/reportByTemplate/reportByTemplateLayout.css"/>
        <carlos:stylesheet href="/css/report/reportByTemplate.css"/>
        <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/report/reportTemplateEditor.js" defer="defer"/>
    </head>

    <body class="rbt-page">
<%-- Why the upload itself was refused: an empty file, more than 50 MB, too many
     files or fields, a body that cannot be read. Nothing was done with it then,
     so nothing else on this page says so, and without this block the user would
     see the form again as after a reload. --%>
<c:if test="${not empty actionErrors}">
    <div class="alert alert-danger" role="alert">
        <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
    </div>
</c:if>

    <%@ include file="rbtTopNav.jspf" %>

    <%-- ReportTemplateLibraryController says in "action" whether this is an existing template ("edit") or a new one. --%>
    <h3>
        <c:if test="${ action ne 'edit' }">
            Add Template
        </c:if>
        <c:if test="${ action eq 'edit' }">
            Edit : ${carlos:forHtml(curreport.title)}<br/>
            <small>${carlos:forHtml(curreport.description)}</small>
        </c:if>
    </h3>

    <c:if test="${ not empty message }">
        <c:choose>
            <c:when test="${ not fn:startsWith(fn:toLowerCase(message), 'error') and not fn:startsWith(fn:toLowerCase(message), 'exception')}">
                <div class="alert alert-success">
                    <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
                    ${carlos:forHtml(message)}
                </div>
            </c:when>
            <c:otherwise>
                <div class="alert alert-danger">
                    <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
                    ${carlos:forHtml(message)}
                </div>
            </c:otherwise>
        </c:choose>
    </c:if>
    <c:if test="${rbtCanAuthor}">
        <c:if test="${ empty opentext }">
            <form action="${ctx}/oscarReport/reportByTemplate/${action eq 'edit' ? 'uploadChangedTemplate' : 'uploadNewTemplate'}"
                  method="post" enctype="multipart/form-data"
                  data-start="rbt.editor.upload-form"
                  data-on-submit="rbt.editor.validate-upload">
                <div class="row">
                    <div class="card card-body bg-body-tertiary">
                        <div class="mb-3">
                            <label class="form-label" for="uploadReportXml">Select template</label>
                            <div>
                                <input type="file" id="uploadReportXml" class="input-file" name="templateFile"
                                       title="Upload a formatted template file. The extension is usually xml or txt">
                            </div>
                        </div>
                        <c:if test="${ action eq 'edit' }">
                            <input type="hidden" name="templateid" value="${carlos:forHtmlAttribute(templateid)}">
                        </c:if>
                        <div class="mb-3">
                            <div>
                                <input type="submit" class="btn btn-primary float-end"
                                       value="Upload &amp; ${action eq 'edit' ? 'Edit' : 'Add'}">
                            </div>
                        </div>
                    </div>
                </div>
            </form>
        </c:if>
        <c:if test="${ opentext eq '1' }">
            <form class="form" action="${ctx}/oscarReport/reportByTemplate/${action eq 'edit' ? 'updateTemplate' : 'addTemplate'}" method="post">
                <div class="row">
                    <div class="card card-body bg-body-tertiary">
                        <textarea id="xmltext" name="xmltext" class="rbt-xml-textarea"
                                  data-on-keyup="rbt.editor.hide-alerts">${carlos:forHtmlContent(templatexml)}</textarea>
                        <input type="hidden" name="opentext" value="${carlos:forHtmlAttribute(opentext)}">
                        <input type="hidden" name="templateid" value="${carlos:forHtmlAttribute(templateid)}">
                        <input type="hidden" name="uuid" value="${carlos:forHtmlAttribute(curreport.uuid)}">
                    </div>

                    <div class="form-actions">
                        <input type="submit" class="btn float-end" value="Save">

                        <c:if test="${ action eq 'edit' }">
                            <input type="submit" class="btn btn-primary float-end" name="done" value="Done">
                        </c:if>
                        <c:if test="${ action ne 'edit' }">
                            <input type="button" class="btn float-end" name="cancel" value="Cancel"
                                   data-on-click="rbt.editor.cancel"
                                   data-href="${ctx}/oscarReport/reportByTemplate/ViewHomePage">
                        </c:if>
                    </div>
                </div>
            </form>
        </c:if>
    </c:if>
    <c:if test="${not rbtCanAuthor}">
        <div class="alert alert-warning">Only users with _admin or _admin.reporting write access can add or change report templates.</div>
    </c:if>

    </body>
</html>
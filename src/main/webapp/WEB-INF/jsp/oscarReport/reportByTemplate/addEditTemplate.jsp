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
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%
    if (session.getAttribute("user") == null) {
        response.sendRedirect(request.getContextPath() + "/logoutPage");
        return;
    }
    String roleName$ = (String) session.getAttribute("userrole") + "," + (String) session.getAttribute("user");
    boolean authed = true;
%>

<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>

<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="carlos" prefix="carlos" %>

<%@ include file="rbtAuthoring.jspf" %>
<% if (!rbtCanAuthor) { %>
<security:oscarSec roleName="<%=roleName$%>"
                   objectName="_admin,_report" rights="r" reverse="<%=true%>">
    <%
        authed = false;
        response.sendRedirect(request.getContextPath() + "/logoutPage");
    %>
</security:oscarSec>
<%
    }
    if (!authed) {
        return;
    }
%>
<!DOCTYPE html>

<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>

        <link href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet" type="text/css">
        <link href="${pageContext.request.contextPath}/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css" rel="stylesheet" type="text/css">
        <script src="${pageContext.request.contextPath}/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"></script>

        <link href="${pageContext.request.contextPath}/oscarReport/reportByTemplate/reportByTemplateLayout.css" rel="stylesheet">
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
    <% if (rbtCanAuthor) { %>
    <c:if test="${ empty opentext }">
        <form class="" action="${pageContext.request.contextPath}/oscarReport/reportByTemplate/${action eq 'edit' ? 'uploadChangedTemplate' : 'uploadNewTemplate'}"
                   method="post" enctype="multipart/form-data" onsubmit="return validateFileUpload()">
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
                                   value="Upload & ${action eq 'edit' ? 'Edit' : 'Add'}">
                        </div>
                    </div>
                </div>
            </div>
        </form>
    </c:if>
    <c:if test="${ opentext eq '1' }">

        <form class="form" action="${pageContext.request.contextPath}/oscarReport/reportByTemplate/${action eq 'edit' ? 'updateTemplate' : 'addTemplate'}" method="post">
            <div class="row">
                <div class="card card-body bg-body-tertiary">
                    <textarea id="xmltext" name="xmltext"
                              style="width:99%;height:300px;overflow-y:scroll;">${carlos:forHtmlContent(templatexml)}</textarea>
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
                               onclick="document.location='<%= request.getContextPath() %>/oscarReport/reportByTemplate/ViewHomePage'">
                    </c:if>
                </div>
            </div>
        </form>

    </c:if>

    <% } %>
    <% if (!rbtCanAuthor) { %>
        <div class="alert alert-warning">Only users with _admin or _admin.reporting write access can add or change report templates.</div>
    <% } %>

    <script type="text/javascript">
        document.getElementById('xmltext')?.addEventListener('keyup', function () {
            document.querySelectorAll('.alert').forEach(function (el) { el.style.display = 'none'; });
        });
    </script>

    <script type="text/javascript">
        // The report title comes from the XML. Keep local filenames out of the request:
        // even a training file ending in "local.xml" is a restricted filename in CRS (#7838).
        document.getElementById('uploadReportXml')?.form.addEventListener('formdata', function (event) {
            const file = event.formData.get('templateFile');
            if (file instanceof File && /\.xml$/i.test(file.name)) {
                event.formData.set('templateFile', file, 'report-template.xml');
            }
        });

        function validateFileUpload() {
            var fileUpload = document.getElementById('uploadReportXml');
            if (fileUpload.files.length == 0) {
                alert('Please upload a file before submitting the form.');
                return false;
            }
            return true;
        }

        document.getElementById('xmltext')?.addEventListener('keyup', function () {
            document.querySelectorAll('.alert').forEach(function (el) { el.style.display = 'none'; });
        });
    </script>

    </body>
</html>
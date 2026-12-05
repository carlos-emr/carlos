<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.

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
--%>
<%--
  Page role: Renders `templateGroups.jsp` for the reporting workflow.
  Keep request setup in the paired action and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>




<%@ taglib uri="jakarta.tags.core" prefix="c" %>


<%@ taglib uri="carlos" prefix="carlos" %>
<!DOCTYPE html>
<html>
    <head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title>Report by Template Groups</title>

        <link href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css" rel="stylesheet">
        <link href="${pageContext.request.contextPath}/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css" rel="stylesheet">
        <link href="${pageContext.request.contextPath}/library/jquery/jquery-ui.theme-1.14.2.min.css" rel="stylesheet">
        <link href="${pageContext.request.contextPath}/library/jquery/jquery-ui.structure-1.14.2.min.css"
              rel="stylesheet">
        <link rel="stylesheet" href="${pageContext.request.contextPath}/css/fontawesome-all.min.css">

        <script src="${pageContext.servletContext.contextPath}/library/jquery/jquery-3.7.1.min.js"></script>
        <script src="${pageContext.servletContext.contextPath}/library/jquery/jquery-compat.js"></script>

        <script src="${pageContext.request.contextPath}/library/jquery/jquery-ui-1.14.2.min.js"></script>

        <script src="${pageContext.request.contextPath}/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"></script>


        <link href="${pageContext.request.contextPath}/oscarReport/reportByTemplate/reportByTemplateLayout.css" rel="stylesheet">
    </head>

    <body class="rbt-page">

    <%@ include file="rbtAuthoring.jspf" %>
    <%@ include file="rbtTopNav.jspf" %>

    <h3>Template Groups</h3>

    <c:if test="${not empty errormsg}">
        <div class="alert alert-danger" role="alert">${carlos:forHtml(errormsg)}</div>
    </c:if>

    <c:choose>
        <c:when test="${ empty templatesInGroup }">
            <div class="row">
                <div class="card card-body bg-body-tertiary col-md-12" id=manageGroups>

                    <div class="row">
                        <!--ADD GROUP-->
                        <form action="${pageContext.request.contextPath}/oscarReport/reportByTemplate/actions/addGroup"
                              method="post" id="addGroupTemplate" class="d-flex flex-wrap align-items-center gap-2">
                            <input type="text" name="groupName" class="check" placeholder="Group Name">
                            <input type="submit" name="subm" class="btn groupAdd" value="Add Group" disabled>
                        </form>

                        <div class="alert alert-danger textExists" style="display:none;">
                            <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
                            <strong>Error!</strong> the group name you selected already exists.
                        </div>
                    </div>
                    <div class="row">
                        <!--GROUP LIST-->
                        <table class="table table-sm table-striped" id="groupListTbl">
                            <thead>
                            <tr>
                                <th colspan="2">Group Name</th>
                            </tr>
                            </thead>

                            <tbody>
                            <c:choose>
                                <c:when test="${ not empty rbtGroups }">
                                    <c:forEach items="${ rbtGroups }" var="groupName">
                                        <tr class="">
                                            <td title="${carlos:forHtmlAttribute(groupName)}">
                                                <a href="${pageContext.request.contextPath}/oscarReport/reportByTemplate/actions/tempInGroup?groupName=${carlos:forUriComponent(groupName)}">
                                                    ${carlos:forHtml(groupName)}
                                                </a>
                                            </td>
                                            <td>
                                                <form method="post" action="${pageContext.request.contextPath}/oscarReport/reportByTemplate/actions/delGroup" style="display:inline;">
                                                    <input type="hidden" name="groupName" value="${carlos:forHtmlAttribute(groupName)}"/>
                                                    <a class="float-end" href="javascript:void(0);"
                                                       onclick="if(confirm('Are you sure you want to delete this group?')){this.closest('form').submit();}"
                                                       title="delete group">
                                                        <i style="color:red;" class="fa-solid fa-xmark"></i>
                                                    </a>
                                                </form>
                                                <span>&nbsp;</span>
                                                <a class="float-end"
                                                   href="${pageContext.request.contextPath}/oscarReport/reportByTemplate/actions/tempInGroup?groupName=${carlos:forUriComponent(groupName)}"
                                                   title="edit group">
                                                    <i style="color:blue;" class="fa-solid fa-pen-to-square"></i>
                                                </a>
                                            </td>
                                        </tr>
                                    </c:forEach>
                                </c:when>
                                <c:otherwise>
                                    <tr>
                                        <td></td>
                                        <td>No template groups created. Add a group to proceed.</td>
                                    </tr>
                                </c:otherwise>
                            </c:choose>
                            </tbody>
                        </table>
                    </div>
                </div>
            </div>
        </c:when>
        <c:otherwise>
            <div class="row">
                <!--TEMPLATES IN GROUP-->
                <div class="card card-body bg-body-tertiary col-md-12">
                    <div class="row">
                        <c:choose>
                            <c:when test="${ not empty templatesInGroup }">
                                <h4>Templates in Group: ${carlos:forHtml(templatesInGroup[0].groupName)}</h4>
                            </c:when>
                            <c:otherwise>
                                <h4>Templates in Group:</h4>
                            </c:otherwise>
                        </c:choose>
                    </div>
                    <div class="row">
                        <table class="table table-sm table-striped" id="groupData">
                            <thead>
                            <tr>
                                <th>
                                    <a href="#" class="contentLink">
                                        Template Name
                                    </a>
                                </th>

                                <th colspan="2">
                                    <a href="#" class="contentLink">
                                        Description
                                    </a>
                                </th>
                            </tr>
                            </thead>

                            <tbody>
                            <c:choose>
                                <c:when test="${ templatesInGroup.size() gt 1 }">
                                    <c:forEach items="${ templatesInGroup }" var="temp">
                                        <c:set var="template" value="${ temp.templateId }"/>
                                        <tr class="">
                                            <c:choose>
                                                <c:when test="${ not empty templates }">

                                                    <c:if test="${ template ne '0'}">
                                                        <td title="">
                                                            <a href="${pageContext.request.contextPath}/oscarReport/reportByTemplate/ViewReportConfiguration?templateid=${ template }"
                                                               class="contentLink"> ${carlos:forHtml(templates[template].title)} </a>
                                                        </td>
                                                        <td>
                                                            ${carlos:forHtml(templates[template].description)}
                                                        </td>

                                                        <td>
                                                            <form method="post" action="${pageContext.request.contextPath}/oscarReport/reportByTemplate/actions/remFromGroup" style="display:inline;">
                                                                <input type="hidden" name="tid" value="${template}"/>
                                                                <input type="hidden" name="groupName" value="${carlos:forHtmlAttribute(temp.groupName)}"/>
                                                                <a href="javascript:void(0);"
                                                                   onclick="if(confirm('Remove template from group?')){this.closest('form').submit();}"
                                                                   class="float-end" title="delete template from group">
                                                                    <i style="color:red;" class="fa-solid fa-xmark"></i>
                                                                </a>
                                                            </form>
                                                        </td>
                                                    </c:if>

                                                </c:when>
                                                <c:otherwise>
                                                    <td title="">
                                                        Error in retrieving template.
                                                    </td>

                                                    <td colspan="2">
                                                        The template may have been deleted.
                                                    </td>
                                                </c:otherwise>
                                            </c:choose>
                                        </tr>
                                    </c:forEach>
                                </c:when>
                                <c:otherwise>
                                    <tr>
                                        <td>No templates in this group</td>
                                        <td colspan="2">Click "Select Templates"</td>
                                    </tr>

                                </c:otherwise>
                            </c:choose>
                            </tbody>
                        </table>
                    </div>
                    <div class="row actions">
                        <form class="d-flex flex-wrap align-items-center gap-2"
                              action="${pageContext.request.contextPath}/oscarReport/reportByTemplate/rbtGroup"
                              id="goBack">
                            <button type="submit" name="back-btn" id="back-btn"
                                    title="return to template group page" class="btn btn-secondary float-end">Back
                            </button>

                            <button type="button" style="margin-right:5px;" name="selectRbtTemplatesBtn"
                                    id="selectRbtTemplatesBtn"
                                    title="add template to this group" data-bs-toggle="modal"
                                    data-bs-target="#selectTemplatesModal" class="btn btn-primary float-end">
                                Select Templates
                            </button>

                        </form>
                    </div>
                </div>
            </div>
        </c:otherwise>
    </c:choose>

    <!-- MODAL for template group selection -->
    <div id="selectTemplatesModal" class="modal fade" tabindex="-1"
         aria-labelledby="selectTemplatesModalLabel" aria-hidden="true">
        <div class="modal-dialog">
            <div class="modal-content">
                <div class="modal-header">
                    <h3 class="modal-title" id="selectTemplatesModalLabel">Select templates for group: ${carlos:forHtml(templatesInGroup[0].groupName)}</h3>
                    <button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button>
                </div>
                <div class="modal-body">
                    <form action="${pageContext.request.contextPath}/oscarReport/reportByTemplate/actions/rbtAddToGroup"
                          method="post" id="templateToGroupForm">
                        <div>
                            <select style="width:100%;height:400px;outline:none;" name="tid" id="templateSelect"
                                    multiple>
                                <c:if test="${ not empty templatesNotInGroup}">
                                    <c:forEach var="template" items="${ templatesNotInGroup }">
                                        <option value="${template.templateId}">${carlos:forHtml(template.title)}</option>
                                    </c:forEach>
                                </c:if>
                            </select>
                            <input type="hidden" name="groupName" value="${carlos:forHtmlAttribute(templatesInGroup[0].groupName)}">
                        </div>
                    </form>
                </div>

                <div class="modal-footer">
                    <button type="button" class="btn btn-secondary" data-bs-dismiss="modal">Cancel</button>
                    <button type="button" id="templateToGroup-btn" class="btn btn-primary">
                        Add Selected Template(s) to ${carlos:forHtmlContent(templatesInGroup[0].groupName)}
                    </button>
                </div>
            </div>
        </div>
    </div>

    <script type="text/javascript">

        document.addEventListener('DOMContentLoaded', function () {

            document.getElementById('templateToGroup-btn').addEventListener('click', function () {
                document.getElementById('templateToGroupForm').submit();
                bootstrap.Modal.getOrCreateInstance(document.getElementById('selectTemplatesModal')).hide();
            });

            document.querySelectorAll('.check').forEach(function (el) {
                el.addEventListener('change', validate);
                el.addEventListener('keyup', validate);
            });

        });


        // Function ensures that no duplicate groups can be added
        // Variable v - user entered group name to be compared
        function validate() {
            var value = this.value;
            value = value.trim();
            var id = this.getAttribute("id");
            var inputCheck = checkRow(value);
            // The column holds 255 characters (code points), which is not what maxlength counts (UTF-16
            // units), so the limit is checked here and the server enforces the same count.
            var tooLong = Array.from(value).length > 255;
            this.classList.toggle("is-invalid", tooLong);

            if (value != "" && inputCheck == "" && !tooLong) {
                document.querySelectorAll('.groupAdd').forEach(function (el) { el.removeAttribute("disabled"); });
                document.querySelectorAll('.groupAdd').forEach(function (el) { el.classList.add("btn-success"); });
                document.querySelectorAll('.textExists').forEach(function (el) { el.style.display = 'none'; });
            } else if (inputCheck == "exists") {
                document.querySelectorAll('.groupAdd').forEach(function (el) { el.setAttribute("disabled", "disabled"); });
                document.querySelectorAll('.groupAdd').forEach(function (el) { el.classList.remove("btn-success"); });
                document.querySelectorAll('.textExists').forEach(function (el) { el.style.display = ''; });
            } else {
                document.querySelectorAll('.groupAdd').forEach(function (el) { el.setAttribute("disabled", "disabled"); });
                document.querySelectorAll('.groupAdd').forEach(function (el) { el.classList.remove("btn-success"); });
                document.querySelectorAll('.textExists').forEach(function (el) { el.style.display = 'none'; });
            }
        }

        // The database compares group names case- and accent-insensitively (utf8mb4_general_ci), so the
        // page folds both the same way to warn about duplicates before the server refuses them. Lower
        // case, not upper case: toUpperCase() expands "ß" to "SS", which would block a name such as
        // "Strassé" next to "Straße" that the database treats as a different group. This is feedback
        // only; the server-side duplicate check in RBTGroupManager stays authoritative.
        function foldName(text) {
            return text.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();
        }

        function checkRow(textInput) {
            var result = "";
            $('#groupListTbl tbody').find('tr').each(function () {

                if ($("td:eq(0)", $(this)).attr("title") && foldName($("td:eq(0)", $(this)).attr("title").trim()) === foldName(textInput)) {
                    result = "exists";
                    return false;
                }
            });

            return result
        }

    </script>
    </body>
</html>

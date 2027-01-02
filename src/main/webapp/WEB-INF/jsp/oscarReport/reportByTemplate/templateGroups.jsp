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
  Page role: Renders `templateGroups.jsp` for the reporting workflow.
  All data and navigation access flags are supplied by ReportTemplateGroupsController.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<c:set var="ctx" value="${carlos:forHtmlAttribute(pageContext.request.contextPath)}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${ctx}/images/favicon.ico"/>
        <title>Report by Template Groups</title>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
        <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
        <carlos:stylesheet href="/oscarReport/reportByTemplate/reportByTemplateLayout.css"/>
        <carlos:stylesheet href="/css/report/reportByTemplate.css"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
        <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/report/reportTemplateGroups.js" defer="defer"/>
    </head>

    <body class="rbt-page">

    <%@ include file="rbtTopNav.jspf" %>

    <h3>Template Groups</h3>

    <c:if test="${not empty errormsg}">
        <div class="alert alert-danger" role="alert">${carlos:forHtml(errormsg)}</div>
    </c:if>

    <c:choose>
        <c:when test="${ empty templatesInGroup }">
            <div class="row">
                <div class="card card-body bg-body-tertiary col-md-12" id="manageGroups">

                    <div class="row">
                        <!--ADD GROUP-->
                        <form action="${ctx}/oscarReport/reportByTemplate/actions/addGroup"
                              method="post" id="addGroupTemplate" class="d-flex flex-wrap align-items-center gap-2">
                            <input type="text" name="groupName" class="check" placeholder="Group Name"
                                   data-on-change="rbt.groups.validate"
                                   data-on-keyup="rbt.groups.validate">
                            <input type="submit" name="subm" class="btn groupAdd" value="Add Group" disabled>
                        </form>

                        <div class="alert alert-danger textExists rbt-initially-hidden">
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
                                        <tr>
                                            <td title="${carlos:forHtmlAttribute(groupName)}">
                                                <a href="${ctx}/oscarReport/reportByTemplate/actions/tempInGroup?groupName=${carlos:forUriComponent(groupName)}">
                                                    ${carlos:forHtml(groupName)}
                                                </a>
                                            </td>
                                            <td>
                                                <form method="post" action="${ctx}/oscarReport/reportByTemplate/actions/delGroup" class="rbt-inline-form">
                                                    <input type="hidden" name="groupName" value="${carlos:forHtmlAttribute(groupName)}"/>
                                                    <a class="float-end" href="#"
                                                       data-on-click="rbt.groups.confirm-submit"
                                                       data-confirm-message="Are you sure you want to delete this group?"
                                                       title="delete group">
                                                        <i class="fa-solid fa-xmark text-danger"></i>
                                                    </a>
                                                </form>
                                                <span>&nbsp;</span>
                                                <a class="float-end"
                                                   href="${ctx}/oscarReport/reportByTemplate/actions/tempInGroup?groupName=${carlos:forUriComponent(groupName)}"
                                                   title="edit group">
                                                    <i class="fa-solid fa-pen-to-square text-primary"></i>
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
                            <c:set var="hasTemplates" value="${ false }"/>
                            <c:forEach items="${ templatesInGroup }" var="temp">
                                <%-- The row with the number 0 stands for the group itself. --%>
                                <c:if test="${ temp.templateId ne 0 }">
                                    <c:set var="hasTemplates" value="${ true }"/>
                                    <c:set var="template" value="${ templates[temp.templateId] }"/>
                                    <tr>
                                        <c:choose>
                                            <c:when test="${ not empty template }">
                                                <td title="">
                                                    <a href="${ctx}/oscarReport/reportByTemplate/ViewReportConfiguration?templateid=${carlos:forUriComponent(temp.templateId)}"
                                                       class="contentLink"> ${carlos:forHtml(template.title)} </a>
                                                </td>
                                                <td>
                                                    ${carlos:forHtml(template.description)}
                                                </td>
                                            </c:when>
                                            <c:otherwise>
                                                <td title="">
                                                    Error in retrieving template.
                                                </td>
                                                <td>
                                                    The template may have been deleted.
                                                </td>
                                            </c:otherwise>
                                        </c:choose>
                                        <td>
                                            <form method="post" action="${ctx}/oscarReport/reportByTemplate/actions/remFromGroup" class="rbt-inline-form">
                                                <input type="hidden" name="tid" value="${carlos:forHtmlAttribute(temp.templateId)}"/>
                                                <input type="hidden" name="groupName" value="${carlos:forHtmlAttribute(temp.groupName)}"/>
                                                <a href="#"
                                                   data-on-click="rbt.groups.confirm-submit"
                                                   data-confirm-message="Remove template from group?"
                                                   class="float-end" title="delete template from group">
                                                    <i class="fa-solid fa-xmark text-danger"></i>
                                                </a>
                                            </form>
                                        </td>
                                    </tr>
                                </c:if>
                            </c:forEach>
                            <c:if test="${ not hasTemplates }">
                                <tr>
                                    <td>No templates in this group</td>
                                    <td colspan="2">Click "Select Templates"</td>
                                </tr>
                            </c:if>
                            </tbody>
                        </table>
                    </div>
                    <div class="row actions">
                        <form class="d-flex flex-wrap align-items-center gap-2"
                              action="${ctx}/oscarReport/reportByTemplate/rbtGroup"
                              id="goBack">
                            <button type="submit" name="back-btn" id="back-btn"
                                    title="return to template group page" class="btn btn-secondary float-end">Back
                            </button>

                            <button type="button" name="selectRbtTemplatesBtn"
                                    id="selectRbtTemplatesBtn"
                                    title="add template to this group" data-bs-toggle="modal"
                                    data-bs-target="#selectTemplatesModal"
                                    class="btn btn-primary float-end rbt-select-templates-btn">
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
                    <form action="${ctx}/oscarReport/reportByTemplate/actions/rbtAddToGroup"
                          method="post" id="templateToGroupForm">
                        <div>
                            <select class="rbt-template-select" name="tid" id="templateSelect" multiple>
                                <c:if test="${ not empty templatesNotInGroup}">
                                    <c:forEach var="template" items="${ templatesNotInGroup }">
                                        <option value="${carlos:forHtmlAttribute(template.templateId)}">${carlos:forHtml(template.title)}</option>
                                    </c:forEach>
                                </c:if>
                            </select>
                            <input type="hidden" name="groupName" value="${carlos:forHtmlAttribute(templatesInGroup[0].groupName)}">
                        </div>
                    </form>
                </div>

                <div class="modal-footer">
                    <button type="button" class="btn btn-secondary" data-bs-dismiss="modal">Cancel</button>
                    <button type="button" id="templateToGroup-btn" class="btn btn-primary"
                            data-on-click="rbt.groups.add-selected">
                        Add Selected Template(s) to ${carlos:forHtmlContent(templatesInGroup[0].groupName)}
                    </button>
                </div>
            </div>
        </div>
    </div>

    </body>
</html>

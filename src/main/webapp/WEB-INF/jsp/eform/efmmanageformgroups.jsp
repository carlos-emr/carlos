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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<fmt:setBundle basename="oscarResources"/>
<fmt:message key="eform.groups.addGroup" var="addGroupLabel"/>
<fmt:message key="eform.uploadhtml.btnSubject" var="subjectLabel"/>
<fmt:message key="eform.uploadhtml.btnFile" var="fileLabel"/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="admin.admin.frmGroups"/></title>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
        <carlos:stylesheet href="/css/eform/eformManageFormGroups.css"/>
        <c:if test="${not page.isAjaxFragment()}">
            <carlos:script src="/library/jquery/jquery-3.7.1.min.js"/>
            <carlos:script src="/library/jquery/jquery-compat.js"/>
        </c:if>
        <%@ include file="eformBootstrapScript.jspf" %>
        <carlos:script src="/js/carlosPage.js"/>
        <carlos:script src="/js/eform/eformManageFormGroups.js"/>
    </head>
    <body>
    <div data-start="eform.manageGroups">
    <%@ include file="efmTopNav.jspf" %>

    <h3><fmt:message key="admin.admin.frmGroups"/></h3>
    <div class="row">
        <div class="card card-body bg-body-tertiary col-md-6">

            <form action="${pageContext.request.contextPath}/eform/addGroup" method="post" id="addGroupForm"
                  class="d-flex flex-wrap align-items-center gap-2">
                <c:if test="${page.isHasOrderByKey()}">
                    <input type="hidden" name="orderby" value="${carlos:forHtmlAttribute(page.orderByKey)}">
                </c:if>
                <c:if test="${page.isScheduleNavActive()}">
                    <input type="hidden" name="scheduleNav" value="1">
                </c:if>
                <div>
                    <div class="input-group">
                        <input type="text" name="groupName" class="check"
                               data-on-input="eform.validateGroupName"
                               data-on-change="eform.validateGroupName"
                               data-on-keyup="eform.validateGroupName"
                               aria-describedby="groupNameRequired groupNameTooLong" data-max-codepoints="${carlos:forHtmlAttribute(page.groupNameLimit)}"
                               placeholder="${carlos:forHtmlAttribute(addGroupLabel)}">
                        <input type="submit" name="subm" class="btn btn-primary groupAdd"
                               value="${carlos:forHtmlAttribute(addGroupLabel)}" disabled>
                    </div>
                    <div id="groupNameRequired" role="alert" class="text-danger d-none">
                        <fmt:message key="eform.groups.errors.blankGroupName"/>
                    </div>
                    <div id="groupNameTooLong" role="alert" class="text-danger d-none">
                        <fmt:message key="admin.securityupdate.msgMaximumCharacters" var="maxCharsMsg">
                            <fmt:param value="${page.groupNameLimit}"/>
                        </fmt:message>
                        <carlos:encode value="${maxCharsMsg}"/>
                    </div>
                </div>
            </form>

            <div class="alert alert-danger textExists d-none">
                <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
                <strong>Error!</strong> the group name you selected already exists.
            </div>

            <table class="table table-sm table-striped" id="groupListTbl">
                <thead>
                <tr>
                    <th></th>
                    <th>Group Name</th>
                    <th>eForms</th>
                </tr>
                </thead>
                <tbody>
                <c:forEach items="${page.groups}" var="group">
                <tr class="${group.isSelected() ? 'table-success' : ''}">
                    <td>
                        <form method="post" action="${pageContext.request.contextPath}/eforms/delGroup" class="eform-inline-form">
                            <c:if test="${page.isHasOrderByKey()}">
                                <input type="hidden" name="orderby" value="${carlos:forHtmlAttribute(page.orderByKey)}">
                            </c:if>
                            <c:if test="${page.isScheduleNavActive()}">
                                <input type="hidden" name="scheduleNav" value="1">
                            </c:if>
                            <input type="hidden" name="group_name" value="${carlos:forHtmlAttribute(group.groupName)}"/>
                            <a href="#" class="btn btn-sm btn-secondary" title="delete this group"
                               data-confirm-icon="warning"
                               data-confirm-message="Are you sure you would like to delete group: "
                               data-confirm-subject="${carlos:forHtmlAttribute(group.groupName)}"
                               data-confirm-suffix="?"><i class="fa-solid fa-trash"></i></a>
                        </form>
                    </td>
                    <td title="${carlos:forHtmlAttribute(group.groupName)}"><a
                            href="${pageContext.request.contextPath}/eform/efmmanageformgroups?orderby=form_name&amp;group_view=${carlos:forUriComponent(group.groupName)}${page.isScheduleNavActive() ? '&amp;scheduleNav=1' : ''}"
                            class="contentLink"><carlos:encode value="${group.groupName}"/></a></td>
                    <td><carlos:encode value="${group.count}"/></td>
                </tr>
                </c:forEach>
                </tbody>
            </table>
        </div>

        <div class="card card-body bg-body-tertiary col-md-6">
            <h4><fmt:message key="eform.groups.contents"/>: <carlos:encode value="${page.groupView}"/></h4>

            <table class="table table-sm table-striped">
                <thead>
                <tr>
                    <th></th>
                    <th>
                        <a href="${pageContext.request.contextPath}/eform/efmmanageformgroups?orderby=form_name&amp;group_view=${carlos:forUriComponent(page.groupView)}${page.isScheduleNavActive() ? '&amp;scheduleNav=1' : ''}"
                           class="contentLink"><fmt:message key="eform.uploadhtml.btnFormName"/></a>
                    </th>
                    <th>
                        <a href="${pageContext.request.contextPath}/eform/efmmanageformgroups?group_view=${carlos:forUriComponent(page.groupView)}${page.isScheduleNavActive() ? '&amp;scheduleNav=1' : ''}"
                           class="contentLink"><fmt:message key="eform.uploadhtml.btnDate"/></a>
                    </th>
                </tr>
                </thead>
                <tbody>
                <c:choose>
                    <c:when test="${not page.isHasGroupView()}">
                        <tr class="text-center">
                            <td colspan="5"><fmt:message key="eform.groups.noGroupMsg"/></td>
                        </tr>
                    </c:when>
                    <c:when test="${empty page.groupForms}">
                        <tr class="text-center">
                            <td colspan="5"><fmt:message key="eform.groups.noFormsInGroup"/></td>
                        </tr>
                    </c:when>
                    <c:otherwise>
                        <c:forEach items="${page.groupForms}" var="curForm" varStatus="loop">
                        <tr data-bs-toggle="popover" data-bs-html="true"
                            data-bs-title="${carlos:forHtmlAttribute(carlos:forHtmlContent(curForm.formName))}"
                            data-bs-content="&lt;strong&gt;${carlos:forHtmlAttribute(carlos:forHtmlContent(subjectLabel))}:&lt;/strong&gt;&lt;br&gt; ${carlos:forHtmlAttribute(carlos:forHtmlContent(curForm.formSubject))} &lt;br&gt; &lt;small&gt;${carlos:forHtmlAttribute(carlos:forHtmlContent(fileLabel))}: ${carlos:forHtmlAttribute(carlos:forHtmlContent(curForm.formFileName))}&lt;/small&gt;"
                            data-bs-trigger="hover" data-bs-placement="bottom">
                            <td>
                                <form method="post" action="${pageContext.request.contextPath}/eforms/removeFromGroup" class="eform-inline-form">
                                    <c:if test="${page.isHasOrderByKey()}">
                                        <input type="hidden" name="orderby" value="${carlos:forHtmlAttribute(page.orderByKey)}">
                                    </c:if>
                                    <c:if test="${page.isScheduleNavActive()}">
                                        <input type="hidden" name="scheduleNav" value="1">
                                    </c:if>
                                    <input type="hidden" name="fid" value="${carlos:forHtmlAttribute(curForm.fid)}"/>
                                    <input type="hidden" name="groupName" value="${carlos:forHtmlAttribute(page.groupView)}"/>
                                    <a href="#" title="remove from group" class="btn btn-sm btn-secondary"
                                       data-confirm-icon="warning"
                                       data-confirm-message="Are you sure you would like to remove this eform from this group?"><i class="fa-solid fa-trash"></i></a>
                                </form>
                            </td>
                            <td><a href="${pageContext.request.contextPath}/eform/efmshowform_data?fid=${carlos:forUriComponent(curForm.fid)}"
                                   data-on-click="eform.previewGroupForm" data-window="FormG${loop.index}"><carlos:encode value="${curForm.formName}"/></a></td>
                            <td class="text-center"><carlos:encode value="${curForm.formDate}"/></td>
                        </tr>
                        </c:forEach>
                    </c:otherwise>
                </c:choose>
                </tbody>
            </table>

            <div class="row">
                <button type="button" name="addEform-btn" id="addEform-btn" title="add eform to this group"
                        data-on-click="eform.toggleGroupModal"
                        class="btn btn-primary modalShow float-end">Add eForm
                </button>
            </div>
        </div>

        <c:if test="${page.isHasGroupView()}">
        <form action="${pageContext.request.contextPath}/eform/addToGroup" method="post" id="eformToGroupForm">
            <c:if test="${page.isHasOrderByKey()}">
                <input type="hidden" name="orderby" value="${carlos:forHtmlAttribute(page.orderByKey)}">
            </c:if>
            <c:if test="${page.isScheduleNavActive()}">
                <input type="hidden" name="scheduleNav" value="1">
            </c:if>
            <div id="myModal" class="modal fade" tabindex="-1" aria-labelledby="myModalLabel" aria-hidden="true">
                <div class="modal-dialog"><div class="modal-content">
                    <div class="modal-header">
                        <h3 id="myModalLabel"><fmt:message key="eform.groups.addToGroup"/> <carlos:encode value="${page.groupView}"/></h3>
                        <button type="button" class="btn-close" data-bs-dismiss="modal" aria-label="Close"></button>
                    </div>
                    <div class="modal-body">
                        <div class="eform-modal-center">
                            <select name="fid" id="eformSelect">
                                <c:forEach items="${page.allForms}" var="curhash">
                                    <option value="${carlos:forHtmlAttribute(curhash.fid)}"><carlos:encode value="${curhash.formName}"/> | <carlos:encode value="${curhash.formDate}"/></option>
                                </c:forEach>
                            </select>
                            <input type="hidden" name="groupName" value="${carlos:forHtmlAttribute(page.groupView)}">
                        </div>
                    </div>
                    <div class="modal-footer">
                        <button class="btn btn-secondary" data-bs-dismiss="modal" aria-hidden="true">Cancel</button>
                        <input type="submit" name="subm" id="eformToGroup-btn" class="btn btn-primary" value="Add eForm to Group">
                    </div>
                </div></div>
            </div>
        </form>
        </c:if>

        <%@ include file="efmFooter.jspf" %>
    </div>
    </div>
    </body>
</html>

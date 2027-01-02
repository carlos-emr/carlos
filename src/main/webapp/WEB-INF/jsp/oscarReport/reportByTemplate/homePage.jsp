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
  Page role: Renders `homePage.jsp` for the reporting workflow.
  All data and access flags are populated by ReportTemplateLibraryController.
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
        <title>Report by Template</title>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/oscarReport/reportByTemplate/reportByTemplateLayout.css"/>
        <carlos:stylesheet href="/css/report/reportByTemplate.css"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
        <carlos:script src="/library/jquery/jquery-compat.js" defer="defer"/>
        <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
        <carlos:script src="/js/global.js" defer="defer"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/report/reportTemplateLibrary.js" defer="defer"/>
    </head>

    <body class="rbt-page">

    <%@ include file="rbtTopNav.jspf" %>

    <h3>Template Library</h3>  <!-- add to oscarResources_en.properties? -->
    <c:if test="${not empty refusedReportTemplates}">
        <div class="alert alert-warning" id="refusedReportTemplates">
            These report templates will not run until an administrator corrects them:
            <ul>
                <c:forEach var="template" items="${refusedReportTemplates}">
                    <li><a href="ViewAddEditTemplate?templateid=<carlos:encode value="${template.templateId()}" context="uriComponent"/>&amp;opentext=1"><carlos:encode value="${template.title()}"/></a>
                        <carlos:encode value="${template.refusal()}"/></li>
                </c:forEach>
            </ul>
        </div>
    </c:if>

    <div class="row">
        <form class="d-flex flex-wrap align-items-center gap-2">
            <div class="input-group">
                <span class="input-group-text">Group</span>
                <select name="templates" id="viewSelect" data-on-change="rbt.library.filter">
                    <option value="all">All Templates</option>
                    <c:forEach var="groupOption" items="${templateLibrary.groupOptions}">
                        <option value="${carlos:forHtmlAttribute(groupOption.templateIdsCsv)}">${carlos:forHtmlContent(groupOption.groupName)}</option>
                    </c:forEach>
                </select>
            </div>
            <input type="text" id="userSearch" placeholder="Search" data-on-keyup="rbt.library.search"/>
        </form>
    </div>

    <div class="row">
        <table class="table table-sm table-striped table-hover rbt-table" id="rbtTable">
            <thead>
            <tr>
                <th><a href="#" class="contentLink" data-on-click="rbt.library.sort" data-sort-col="0">#</a></th>
                <th><a href="#" class="contentLink" data-on-click="rbt.library.sort" data-sort-col="1">Template Name</a></th>
                <th><a href="#" class="contentLink" data-on-click="rbt.library.sort" data-sort-col="2">Description</a></th>
            </tr>
            </thead>

            <tbody id="tableData">
            <c:forEach var="curReport" items="${templateLibrary.templates}">
                <tr id="t${carlos:forHtmlAttribute(curReport.rowIndex)}">
                    <td align="center"><carlos:encode value="${curReport.rowNumber}" context="html"/></td>
                    <td><a class="rbt-template-link"
                           href="${ctx}/oscarReport/reportByTemplate/${rbtEditorOnly ? 'ViewAddEditTemplate' : 'ViewReportConfiguration'}?templateid=${carlos:forUriComponent(curReport.templateId)}"><carlos:encode value="${curReport.title}"/></a></td>
                    <td><carlos:encode value="${curReport.description}"/></td>
                    <td class="d-none" data-template-id="${carlos:forHtmlAttribute(curReport.templateId)}" id="${carlos:forHtmlAttribute(curReport.templateId)}"></td>
                </tr>
            </c:forEach>
            <c:if test="${empty templateLibrary.templates}">
                <tr>
                    <td align="center">0</td>
                    <td>No Templates</td>
                    <td>No report templates are available.</td>
                </tr>
            </c:if>
            </tbody>
        </table>
    </div>

    </body>
</html>

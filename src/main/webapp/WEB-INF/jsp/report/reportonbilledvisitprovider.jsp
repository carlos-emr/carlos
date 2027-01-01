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

    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8"/>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="report.reportonbilledvisitprovider.title"/></title>
    <carlos:stylesheet href="/css/receptionistapptstyle.css"/>
    <carlos:script src="/js/global.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/report/reportonbilledvisitprovider.js" defer="defer"/>
    <style>
        body {
            margin: 0;
        }
        .role-label {
            position: absolute;
            width: 1px;
            height: 1px;
            overflow: hidden;
            clip-path: inset(50%);
            white-space: nowrap;
        }
        .role-banner {
            background-color: #486ebd;
            color: #ffffff;
            width: 100%;
            border-collapse: collapse;
        }
        .role-banner th {
            font-family: Helvetica, Arial, sans-serif;
            text-align: center;
            width: 90%;
        }
        .role-banner td {
            font-size: smaller;
            white-space: nowrap;
        }
        .role-table {
            width: 100%;
            border: 0;
            background-color: ivory;
            border-collapse: separate;
            border-spacing: 1px;
        }
        .role-table th,
        .role-table td {
            padding: 1px;
        }
        .role-table-header {
            background-color: mediumaquamarine;
        }
        .role-table-header th {
            text-align: left;
        }
        .role-table-columns {
            background-color: silver;
        }
        .role-table-columns th {
            white-space: nowrap;
        }
        .role-row-even {
            background-color: #ffffff;
        }
        .role-row-odd {
            background-color: #ccCCFF;
        }
        .role-default-cell {
            background-color: silver;
        }
        .role-actions-footer {
            background-color: #A9A9A9;
            text-align: right;
        }
        .role-center {
            text-align: center;
        }
        .role-right {
            text-align: right;
        }
        .role-fieldset {
            border: 0;
            padding: 0;
        }
    </style>
</head>
<body>
<fieldset class="role-fieldset" data-start="report.providerRoles" <c:if test="${not page.canManage}">disabled</c:if>>
    <table class="role-banner" role="presentation">
        <tr>
            <th><fmt:message key="report.reportonbilledvisitprovider.header.providerList"/></th>
            <td><fmt:message key="report.reportonbilledvisitprovider.rolesHint"/></td>
        </tr>
    </table>

    <fmt:message key="report.reportonbilledvisitprovider.btnAddRoles" var="addRolesLabel"/>

    <form name="myform" action="${pageContext.request.contextPath}/report/ProviderRoleAdd" method="post">
        <table class="role-table">
            <thead>
            <tr class="role-table-header">
                <th scope="colgroup" colspan="7"><fmt:message key="report.reportonbilledvisitprovider.header.newProviderRoleList"/></th>
                <td class="role-right"><input type="submit" value="${carlos:forHtmlAttribute(addRolesLabel)}"/></td>
            </tr>
            <tr class="role-table-columns">
                <th scope="col" style="width: 30%;"><fmt:message key="report.reportonbilledvisitprovider.header.id"/></th>
                <th scope="col" style="width: 30%;"><fmt:message key="report.reportonbilledvisitprovider.header.firstName"/></th>
                <th scope="col" style="width: 30%;"><fmt:message key="report.reportonbilledvisitprovider.header.lastName"/></th>
                <th scope="col" style="width: 5%;"><fmt:message key="report.reportonbilledvisitprovider.role.fp"/><br/><fmt:message key="report.reportonbilledvisitprovider.role.doctor"/></th>
                <th scope="col" style="width: 5%;"><fmt:message key="report.reportonbilledvisitprovider.role.rfp"/><br/><fmt:message key="report.reportonbilledvisitprovider.role.resident"/></th>
                <th scope="col" style="width: 5%;"><fmt:message key="report.reportonbilledvisitprovider.role.np"/><br/><fmt:message key="report.reportonbilledvisitprovider.role.nurse"/></th>
                <th scope="col" style="width: 5%;"><fmt:message key="report.reportonbilledvisitprovider.role.sw"/><br/><fmt:message key="report.reportonbilledvisitprovider.role.socialWorker"/></th>
                <th scope="col" style="width: 5%;"><fmt:message key="report.reportonbilledvisitprovider.role.ot"/></th>
            </tr>
            </thead>
            <tbody>
            <c:forEach items="${page.newRows}" var="row">
                <tr class="${row.shaded ? 'role-row-odd' : 'role-row-even'}">
                    <td><carlos:encode value="${row.providerNo}"/></td>
                    <td><carlos:encode value="${row.firstName}"/></td>
                    <td><carlos:encode value="${row.lastName}"/></td>
                    <c:forEach items="${row.choices}" var="choice">
                        <td class="role-center${choice.selected ? ' role-default-cell' : ''}" title="${carlos:forHtmlAttribute(choice.label)}">
                            <input type="radio"
                                   aria-label="${carlos:forHtmlAttribute(choice.label)}"
                                   name="type${carlos:forHtmlAttribute(row.providerNo)}"
                                   value="${carlos:forHtmlAttribute(choice.value)}"
                                   <c:if test="${choice.disabled}">disabled</c:if>
                                   <c:if test="${choice.selected}">checked</c:if>/>
                        </td>
                    </c:forEach>
                </tr>
            </c:forEach>
            <c:if test="${not empty page.newRows}">
                <tr class="role-actions-footer">
                    <td colspan="8"><input type="submit" value="${carlos:forHtmlAttribute(addRolesLabel)}"/></td>
                </tr>
            </c:if>
            </tbody>
        </table>
    </form>

    <hr/>

    <c:forEach items="${page.confirmedRows}" var="row">
        <form id="${carlos:forHtmlAttribute(row.formName)}"
              name="${carlos:forHtmlAttribute(row.formName)}"
              action="${pageContext.request.contextPath}/report/ProviderRoleUpdate"
              method="post"></form>
    </c:forEach>

    <table class="role-table">
        <thead>
        <tr class="role-table-header">
            <th scope="colgroup" colspan="5"><fmt:message key="report.reportonbilledvisitprovider.header.confirmedProviderRoleList"/></th>
        </tr>
        <tr class="role-table-columns">
            <th scope="col" style="width: 10%;"><fmt:message key="report.reportonbilledvisitprovider.header.id"/></th>
            <th scope="col" style="width: 30%;"><fmt:message key="report.reportonbilledvisitprovider.header.firstName"/></th>
            <th scope="col" style="width: 30%;"><fmt:message key="report.reportonbilledvisitprovider.header.lastName"/></th>
            <th scope="col"><fmt:message key="report.reportonbilledvisitprovider.header.role"/></th>
            <th scope="col"><fmt:message key="report.reportonbilledvisitprovider.header.action"/></th>
        </tr>
        </thead>
        <tbody>
        <c:forEach items="${page.confirmedRows}" var="row">
            <tr class="${row.shaded ? 'role-row-odd' : 'role-row-even'}">
                <td><carlos:encode value="${row.providerNo}"/></td>
                <td><carlos:encode value="${row.firstName}"/></td>
                <td><carlos:encode value="${row.lastName}"/></td>
                <td class="role-center">
                    <label class="role-label" for="${carlos:forHtmlAttribute(row.selectorId)}">
                        <fmt:message key="report.reportonbilledvisitprovider.header.role"/>
                        <carlos:encode value="${row.providerNo}"/>
                    </label>
                    <select id="${carlos:forHtmlAttribute(row.selectorId)}"
                            form="${carlos:forHtmlAttribute(row.formName)}"
                            <c:if test="${not row.canUpdate}">disabled</c:if>
                            name="role">
                        <c:forEach items="${row.options}" var="option">
                            <option value="${carlos:forHtmlAttribute(option.value)}"
                                    <c:if test="${option.disabled}">disabled</c:if>
                                    <c:if test="${option.selected}">selected</c:if>><carlos:encode value="${option.label}"/></option>
                        </c:forEach>
                    </select>
                </td>
                <td class="role-center">
                    <input type="hidden" name="providerId" form="${carlos:forHtmlAttribute(row.formName)}"
                           value="${carlos:forHtmlAttribute(row.providerNo)}"/>
                    <input type="submit" form="${carlos:forHtmlAttribute(row.formName)}"
                           value="${carlos:forHtmlAttribute(page.updateLabel)}"
                           <c:if test="${not row.canUpdate}">disabled</c:if>/>
                </td>
            </tr>
        </c:forEach>
        </tbody>
    </table>
</fieldset>
</body>
</html>

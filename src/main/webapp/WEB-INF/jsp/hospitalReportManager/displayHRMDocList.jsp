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
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="roleName$" value="${sessionScope.userrole},${sessionScope.user}"/>
<security:oscarSec roleName="${roleName$}" objectName="_hrm" rights="r" reverse="true">
    <c:redirect url="/logoutPage"/>
</security:oscarSec>
<c:set var="vm" value="${requestScope.hrmDocListViewModel}"/>
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8">
    <title><fmt:message key="hrm.displayHRMDocList.displaydocs"/></title>
    <link rel="stylesheet" type="text/css" href="${carlos:forHtmlAttribute(ctx)}/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css">
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/library/jquery/jquery-3.7.1.min.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js"></script>
    <script type="text/javascript" src="${carlos:forHtmlAttribute(ctx)}/share/javascript/Oscar.js"></script>
    <script type="text/javascript">
        function hrmDocListOpenPopup(url) {
            window.open(url, "HRMReportPopup", "height=700,width=900,scrollbars=yes,resizable=yes");
            return false;
        }
        jQuery(document).ready(function () {
            if (jQuery("#tblHRM").length && jQuery.fn.DataTable) {
                jQuery("#tblHRM").DataTable({
                    "order": [],
                    "language": {
                        "url": "${carlos:forJavaScriptBlock(ctx)}/library/DataTables/i18n/<fmt:message key='global.i18n.datatablescode'/>.json"
                    }
                });
            }
        });
    </script>
</head>
<body>
<div class="hrm-doc-list-container">
    <h3><fmt:message key="hrm.displayHRMDocList.displaydocs"/></h3>
    <table id="tblHRM" class="table table-striped table-bordered">
        <thead>
            <tr>
                <th><fmt:message key="hrm.displayHRMDocList.reportType"/></th>
                <th><fmt:message key="hrm.displayHRMDocList.description"/></th>
                <th><fmt:message key="hrm.displayHRMDocList.reportStatus"/></th>
                <th>Report Date</th>
                <th><fmt:message key="hrm.displayHRMDocList.timeReceived"/></th>
                <th><fmt:message key="hrm.displayHRMDocList.category"/></th>
                <th>Class/Subclass/Accompanying Subclass</th>
            </tr>
        </thead>
        <tbody>
            <c:choose>
                <c:when test="${empty vm or empty vm.rows}">
                    <tr>
                        <td><fmt:message key="eform.showmyform.msgNoData"/></td>
                        <td></td>
                        <td></td>
                        <td></td>
                        <td></td>
                        <td></td>
                        <td></td>
                    </tr>
                </c:when>
                <c:otherwise>
                    <c:forEach var="row" items="${vm.rows}">
                        <c:set var="reportUrl" value="${ctx}/hospitalReportManager/Display?id=${carlos:forUriComponent(row.id)}&amp;demographicNo=${carlos:forUriComponent(vm.demographicNo)}&amp;duplicateLabIds=${carlos:forUriComponent(row.duplicateLabIds)}"/>
                        <tr>
                            <td>
                                <a href="${carlos:forHtmlAttribute(reportUrl)}"
                                   onclick="return hrmDocListOpenPopup('${carlos:forJavaScriptAttribute(ctx)}/hospitalReportManager/Display?id=${carlos:forUriComponent(row.id)}&amp;demographicNo=${carlos:forUriComponent(vm.demographicNo)}&amp;duplicateLabIds=${carlos:forUriComponent(row.duplicateLabIds)}');">
                                    ${carlos:forHtml(row.reportType)}
                                </a>
                            </td>
                            <td>${carlos:forHtml(row.description)}</td>
                            <td>${carlos:forHtml(row.reportStatus)}</td>
                            <td>${carlos:forHtml(row.reportDate)}</td>
                            <td>${carlos:forHtml(row.timeReceived)}</td>
                            <td>${carlos:forHtml(row.categoryName)}</td>
                            <td>${carlos:forHtml(row.classSubClass)}</td>
                        </tr>
                    </c:forEach>
                </c:otherwise>
            </c:choose>
        </tbody>
    </table>
</div>
</body>
</html>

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
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="/WEB-INF/security.tld" prefix="security" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="secRoleName" value="${sessionScope.userrole},${sessionScope.user}"/>
<security:oscarSec roleName="${secRoleName}" objectName="_hrm" rights="r" reverse="true">
    <c:redirect url="/securityError?type=_hrm"/>
</security:oscarSec>
<!DOCTYPE html>
<html>
<head>
    <meta charset="UTF-8"/>
    <title>HRM Documents</title>
    <link rel="stylesheet" type="text/css" href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <link rel="stylesheet" type="text/css" href="${pageContext.request.contextPath}/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
    <script type="text/javascript" src="${pageContext.request.contextPath}/library/jquery/jquery-3.7.1.min.js"></script>
    <script type="text/javascript" src="${pageContext.request.contextPath}/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js"></script>
    <script type="text/javascript">
        function popupPage(vheight, vwidth, varpage) {
            var windowprops = "height=" + vheight + ",width=" + vwidth
                + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0";
            var popup = window.open(varpage, "hrmReport", windowprops);
            if (popup != null) {
                if (popup.opener == null) {
                    popup.opener = self;
                }
                popup.focus();
            }
        }

        jQuery(document).ready(function () {
            if (jQuery("#tblHRM tbody tr").length > 0 && jQuery("#tblHRM").DataTable) {
                jQuery("#tblHRM").DataTable({
                    "order": [],
                    "language": {
                        "url": "${pageContext.request.contextPath}/library/DataTables/i18n/<fmt:message key='global.i18n.datatablescode'/>.json"
                    }
                });
            }
        });
    </script>
</head>
<body class="p-3">
<div id="scrollNumber1">
    <h4>HRM Documents</h4>
    <table id="tblHRM" class="table table-striped table-bordered table-sm">
        <thead>
            <tr>
                <th>Report Type</th>
                <th>Description</th>
                <th>Report Status</th>
                <th>Report Date</th>
                <th>Time Received</th>
                <th>Category</th>
                <th>Class/Subclass/Accompanying Subclass</th>
            </tr>
        </thead>
        <tbody>
            <c:choose>
                <c:when test="${empty hrmDocListViewModel.rows}">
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
                    <c:forEach var="row" items="${hrmDocListViewModel.rows}">
                        <tr>
                            <td>
                                <a href="${pageContext.request.contextPath}/hospitalReportManager/Display?id=${carlos:forUriComponent(row.id)}&amp;demographicNo=${carlos:forUriComponent(hrmDocListViewModel.demographicNo)}&amp;duplicateLabIds=${carlos:forUriComponent(row.duplicateLabIds)}"
                                   onclick="popupPage(700, 900, '${pageContext.request.contextPath}/hospitalReportManager/Display?id=${carlos:forJavaScriptAttribute(row.id)}&amp;demographicNo=${carlos:forJavaScriptAttribute(hrmDocListViewModel.demographicNo)}&amp;duplicateLabIds=${carlos:forJavaScriptAttribute(row.duplicateLabIds)}'); return false;"><carlos:encode value="${row.reportType}" context="html"/></a>
                            </td>
                            <td><carlos:encode value="${row.description}" context="html"/></td>
                            <td><carlos:encode value="${row.reportStatus}" context="html"/></td>
                            <td><carlos:encode value="${row.reportDate}" context="html"/></td>
                            <td><carlos:encode value="${row.timeReceived}" context="html"/></td>
                            <td><carlos:encode value="${row.categoryName}" context="html"/></td>
                            <td><carlos:encode value="${row.classSubclass}" context="html"/></td>
                        </tr>
                    </c:forEach>
                </c:otherwise>
            </c:choose>
        </tbody>
    </table>
</div>
</body>
</html>

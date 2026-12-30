<%--

    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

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

    SPDX-License-Identifier: GPL-3.0-or-later

--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="/oscarSecuritytag" prefix="security" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="hasHrmAccess" value="true"/>
<security:oscarSec roleName="${sessionScope.userrole},${sessionScope.user}" objectName="_hrm" rights="r" reverse="true">
    <c:set var="hasHrmAccess" value="false"/>
    <c:redirect url="/securityError?type=_hrm"/>
</security:oscarSec>
<c:if test="${hasHrmAccess}">
<c:set var="vm" value="${requestScope.hrmDocListViewModel}"/>
<c:set var="ctxPath" value="${pageContext.request.contextPath}"/>
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <title><fmt:message key="hrm.displayHRMDocList.displaydocs"/></title>
    <link rel="stylesheet" type="text/css" href="${ctxPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <link rel="stylesheet" type="text/css" href="${ctxPath}/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
    <script src="${ctxPath}/library/jquery/jquery-3.7.1.min.js"></script>
    <script src="${ctxPath}/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js"></script>
    <script src="${ctxPath}/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js"></script>
    <script>
        function openHrmReportWindow(url) {
            var popupWidth = Math.min(1100, Math.max(820, window.screen.availWidth - 80));
            var popupHeight = Math.min(820, Math.max(620, window.screen.availHeight - 100));
            var win = window.open(url, "hrmReportPopup",
                "width=" + popupWidth + ",height=" + popupHeight + ",resizable=yes,scrollbars=yes");
            if (win) {
                win.focus();
            }
            return false;
        }
        jQuery(function () {
            jQuery("#tblHRM").DataTable({
                order: [],
                language: {
                    url: "${carlos:forJavaScriptBlock(ctxPath)}/library/DataTables/i18n/<fmt:message key='global.i18n.datatablescode'/>.json"
                }
            });
        });
    </script>
</head>
<body class="p-3">
<div class="container-fluid">
    <h1 class="h4 mb-3"><fmt:message key="hrm.displayHRMDocList.displaydocs"/></h1>
    <table id="tblHRM" class="table table-striped table-bordered table-sm w-100">
        <thead>
            <tr>
                <th><fmt:message key="hrm.displayHRMDocList.reportType"/></th>
                <th><fmt:message key="hrm.displayHRMDocList.description"/></th>
                <th><fmt:message key="hrm.displayHRMDocList.reportStatus"/></th>
                <th>Report Date</th>
                <th><fmt:message key="hrm.displayHRMDocList.timeReceived"/></th>
                <th><fmt:message key="hrm.displayHRMDocList.category"/></th>
                <th>Class / Subclass</th>
            </tr>
        </thead>
        <tbody>
            <c:forEach var="doc" items="${vm.documents}">
                <c:set var="reportUrl" value="${ctxPath}/hospitalReportManager/Display?id=${carlos:forUriComponent(doc.id)}&demographicNo=${carlos:forUriComponent(vm.demographicNo)}"/>
                <c:if test="${not empty doc.duplicateLabIds}">
                    <c:set var="reportUrl" value="${reportUrl}&duplicateLabIds=${carlos:forUriComponent(doc.duplicateLabIds)}"/>
                </c:if>
                <tr>
                    <td>
                        <a href="${carlos:forHtmlAttribute(reportUrl)}"
                           onclick="return openHrmReportWindow('${carlos:forJavaScriptAttribute(reportUrl)}');">
                            ${carlos:forHtml(doc.reportType)}
                            <c:if test="${requestScope.hrmUnreadableIds.contains(doc.id)}">
                                <span class="badge text-bg-warning ms-1"><fmt:message key="${requestScope.hrmTooLargeIds.contains(doc.id) ? 'hrm.tooLarge' : 'hrm.unreadable'}"/></span>
                            </c:if>
                            <c:if test="${requestScope.hrmVersionCancelledIds.contains(doc.id)}">
                                <span class="badge text-bg-warning ms-1"><fmt:message key="hrm.versionCancelled"/></span>
                            </c:if>
                        </a>
                        <c:set var="eNotif" value="${requestScope.hrmENotificationsById[doc.id]}"/>
                        <c:if test="${not empty eNotif && eNotif.eNotification()}">
                            <span class="badge text-bg-info ms-1"><fmt:message key="hrm.enotification.badge"/></span>
                        </c:if>
                    </td>
                    <td>${carlos:forHtml(doc.description)}</td>
                    <td>
                        <fmt:message key="${doc.statusLabelKey()}" var="reportStatusLabel">
                            <fmt:param value="${doc.reportStatus}"/>
                        </fmt:message>
                        ${carlos:forHtml(reportStatusLabel)}
                    </td>
                    <td>${carlos:forHtml(doc.reportDate)}</td>
                    <td>${carlos:forHtml(doc.timeReceived)}</td>
                    <td>${carlos:forHtml(doc.category)}</td>
                    <td>${carlos:forHtml(doc.classSubClass)}</td>
                </tr>
            </c:forEach>
        </tbody>
    </table>
</div>
</body>
</html>
</c:if>

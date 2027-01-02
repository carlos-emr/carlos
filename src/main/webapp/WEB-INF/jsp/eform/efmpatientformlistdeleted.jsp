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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<fmt:setBundle basename="oscarResources"/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="eform.showmyform.title"/></title>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
        <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
        <carlos:stylesheet href="/css/eform/eformList.css"/>
        <carlos:script src="/js/global.js"/>
        <carlos:script src="/library/jquery/jquery-3.7.1.min.js"/>
        <carlos:script src="/library/jquery/jquery-compat.js"/>
        <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js"/>
        <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js"/>
        <carlos:script src="/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js"/>
        <carlos:script src="/share/javascript/Oscar.js"/>
        <carlos:script src="/share/javascript/carlosCsrfForm.js"/>
        <carlos:script src="/js/carlosPage.js"/>
        <carlos:script src="/js/eform/eformList.js"/>
    </head>
    <body>
    <%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>
    <div class="container" data-start="eform.patientFormListDeleted" data-settings="${carlos:forJsonAttribute(page.settings)}">
        <div id="heading">
            <h2>
                <svg class="bi bi-file-earmark-excel eform-deleted-icon" xmlns="http://www.w3.org/2000/svg" width="16" height="16" fill="currentColor" viewBox="0 0 16 16">
                    <path d="M5.884 6.68a.5.5 0 1 0-.768.64L7.349 10l-2.233 2.68a.5.5 0 0 0 .768.64L8 10.781l2.116 2.54a.5.5 0 0 0 .768-.641L8.651 10l2.233-2.68a.5.5 0 0 0-.768-.64L8 9.219l-2.116-2.54z"></path>
                    <path d="M14 14V4.5L9.5 0H4a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h8a2 2 0 0 0 2-2M9.5 3A1.5 1.5 0 0 0 11 4.5h2V14a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V2a1 1 0 0 1 1-1h5.5z"></path>
                </svg>
                <fmt:message key="eform.independent.btnDeleted"/>
            </h2>
            <span><carlos:encode value="${page.patientDisplayName}"/></span>
        </div>
        <div class="menu-columns">
            <div class="left-column">
                <a href="${pageContext.request.contextPath}/demographic/DemographicEdit?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;appointment=${carlos:forUriComponent(page.appointment)}"><fmt:message key="demographic.demographiceditdemographic.btnMasterFile"/></a>
                <a href="efmformslistadd?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;appointment=${carlos:forUriComponent(page.appointment)}&amp;parentAjaxId=${carlos:forUriComponent(page.parentAjaxId)}" class="current">
                    <fmt:message key="eform.showmyform.btnAddEForm"/></a>
                <a href="efmpatientformlist?demographic_no=${carlos:forUriComponent(page.demographicNo)}&amp;appointment=${carlos:forUriComponent(page.appointment)}&amp;parentAjaxId=${carlos:forUriComponent(page.parentAjaxId)}">
                    <fmt:message key="eform.calldeletedformdata.btnGoToForm"/></a>
                <c:if test="${page.isCanWriteLibrary()}">
                    <a href="${pageContext.request.contextPath}/administration?show=Forms"
                       data-on-click="eform.openAdminPopup" data-window="manageeforms"
                       class="eform-manage-link"><fmt:message key="eform.showmyform.msgManageEFrm"/></a>
                </c:if>
            </div>
            <div class="right-column">
                <table id="efmTable" class="table table-striped table-sm dataTable no-footer">
                    <thead>
                    <tr>
                        <th><fmt:message key="eform.showmyform.btnFormName"/></th>
                        <th><fmt:message key="eform.showmyform.btnSubject"/></th>
                        <th><fmt:message key="eform.showmyform.formDate"/></th>
                        <th><fmt:message key="eform.showmyform.msgAction"/></th>
                    </tr>
                    </thead>
                    <tbody>
                    <c:forEach items="${page.forms}" var="curform" varStatus="loop">
                    <tr>
                        <td><a href="efmshowform_data?fdid=${carlos:forUriComponent(curform.fdid)}"
                               data-on-click="eform.openForm" data-window="FormPD${loop.index}"
                               title="View Form"><carlos:encode value="${curform.formName}"/></a></td>
                        <td><carlos:encode value="${curform.formSubject}"/></td>
                        <td><carlos:encode value="${curform.formDate}"/></td>
                        <td>
                            <c:choose>
                                <c:when test="${curform.isReplaced()}">
                                    <fmt:message key="eform.history.replaced"/>
                                </c:when>
                                <c:otherwise>
                                    <button type="button" class="btn btn-link p-0 border-0 align-baseline"
                                            data-on-click="eform.confirmRestoreForm"
                                            data-fdid="${carlos:forHtmlAttribute(curform.fdid)}"
                                            data-demographic-no="${carlos:forHtmlAttribute(page.demographicNo)}"
                                            data-parent-ajax-id="${carlos:forHtmlAttribute(page.parentAjaxId)}"><fmt:message key="global.btnRestore"/></button>
                                </c:otherwise>
                            </c:choose>
                        </td>
                    </tr>
                    </c:forEach>
                    </tbody>
                </table>
            </div>
        </div>
    </div>
    </body>
</html>

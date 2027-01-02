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
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/encounter/carlosConsultationConfig.js" defer="defer"/>
        <title>Edit Institutions</title>
    </head>

    <body>
    <div class="container-fluid">
        <div class="page-header-bar">
            <h5 class="page-header-title">Edit Institutions</h5>
        </div>

        <c:if test="${not empty actionErrors}">
            <div class="action-errors">
                <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
            </div>
        </c:if>

        <div class="row">
            <div class="col-md-3 consult-sidebar">
                <nav class="nav nav-pills flex-column">
                    <c:forEach items="${page.navItems}" var="item">
                        <a href="${carlos:forHtmlAttribute(item.href)}" class="nav-link${item.active ? ' active' : ''}"<c:if test="${item.active}"> aria-current="page"</c:if>><fmt:message key="${item.labelKey}"/></a>
                    </c:forEach>
                </nav>
            </div>

            <div class="col-md-9">
                <p><fmt:message key="encounter.oscarConsultationRequest.config.EditInstitutions.msgClickOn"/></p>

                <form action="${pageContext.request.contextPath}/encounter/DeleteInstitutions" method="post">
                    <button type="submit" class="btn btn-danger mb-3"
                            data-on-click="encounter.config.confirmDelete"
                            data-confirm-message="Are you sure you want to delete the selected institutions?"><fmt:message key="encounter.oscarConsultationRequest.config.EditInstitutions.btnDeleteInstitution"/></button>
                    <table class="table table-sm table-hover table-bordered">
                        <thead>
                            <tr>
                                <th class="col-checkbox">&nbsp;</th>
                                <th>Name</th>
                                <th>Phone</th>
                                <th>Fax</th>
                            </tr>
                        </thead>
                        <tbody>
                            <c:forEach items="${page.institutions}" var="institution">
                                <tr>
                                    <td><input type="checkbox" name="institutions" value="${carlos:forHtmlAttribute(institution.id)}"></td>
                                    <td><a href="${carlos:forHtmlAttribute(institution.editUrl)}"><carlos:encode value="${institution.name}"/></a></td>
                                    <td><carlos:encode value="${institution.phone}"/></td>
                                    <td><carlos:encode value="${institution.fax}"/></td>
                                </tr>
                            </c:forEach>
                        </tbody>
                    </table>
                </form>
            </div>
        </div>
    </div>
    </body>
</html>

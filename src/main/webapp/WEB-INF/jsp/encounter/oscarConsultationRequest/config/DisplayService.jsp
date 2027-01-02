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
<fmt:message key="encounter.oscarConsultationRequest.config.DisplayService.btnUpdateServices" var="btnUpdateServicesLabel"/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <title><fmt:message key="encounter.oscarConsultationRequest.config.DisplayService.title"/></title>
    </head>

    <body>
    <div class="container-fluid">
        <div class="page-header-bar">
            <h5 class="page-header-title">
                <fmt:message key="encounter.oscarConsultationRequest.config.DisplayService.title"/>
            </h5>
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
                <p>
                    <fmt:message key="encounter.oscarConsultationRequest.config.DisplayService.msgCheckOff" var="msgCheckOff">
                        <fmt:param value="${page.serviceDesc}"/>
                    </fmt:message>
                    <carlos:encode value="${msgCheckOff}"/>
                </p>

                <form action="${pageContext.request.contextPath}/encounter/UpdateServiceSpecialists" method="post">
                    <input type="hidden" name="serviceId" value="${carlos:forHtmlAttribute(page.serviceId)}">
                    <%-- Says that the list is complete when no box is ticked. --%>
                    <input type="hidden" name="specialists" value="">
                    <input type="submit" class="btn btn-primary mb-3" value="${carlos:forHtmlAttribute(btnUpdateServicesLabel)}">

                    <table class="table table-sm table-hover table-bordered">
                        <thead>
                            <tr>
                                <th class="col-checkbox">&nbsp;</th>
                                <th><fmt:message key="encounter.oscarConsultationRequest.config.DisplayService.specialist"/></th>
                                <th><fmt:message key="encounter.oscarConsultationRequest.config.DisplayService.address"/></th>
                                <th><fmt:message key="encounter.oscarConsultationRequest.config.DisplayService.phone"/></th>
                                <th><fmt:message key="encounter.oscarConsultationRequest.config.DisplayService.fax"/></th>
                            </tr>
                        </thead>
                        <tbody>
                            <c:forEach items="${page.specialists}" var="specialist" varStatus="line">
                                <tr>
                                    <td><input type="checkbox" id="specialist_${line.index}" name="specialists" value="${carlos:forHtmlAttribute(specialist.id)}" ${specialist.assigned ? 'checked' : ''}></td>
                                    <td><label for="specialist_${line.index}" class="mb-0"><carlos:encode value="${specialist.displayName}"/></label></td>
                                    <td><carlos:encode value="${specialist.address}"/></td>
                                    <td><carlos:encode value="${specialist.phone}"/></td>
                                    <td><carlos:encode value="${specialist.fax}"/></td>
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

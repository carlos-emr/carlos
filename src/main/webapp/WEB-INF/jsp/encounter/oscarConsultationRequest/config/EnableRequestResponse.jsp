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
<fmt:message key="encounter.oscarConsultationRequest.config.EnableRequestResponse.btnUpdate" var="btnUpdateLabel"/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <title><fmt:message key="encounter.oscarConsultationRequest.config.EnableRequestResponse.title"/></title>
    </head>

    <body>
    <div class="container-fluid">
        <div class="page-header-bar">
            <h5 class="page-header-title">
                <fmt:message key="encounter.oscarConsultationRequest.config.EnableRequestResponse.title"/>
            </h5>
        </div>

        <div class="row">
            <div class="col-md-3 consult-sidebar">
                <nav class="nav nav-pills flex-column">
                    <c:forEach items="${page.navItems}" var="item">
                        <a href="${carlos:forHtmlAttribute(item.href)}" class="nav-link${item.active ? ' active' : ''}"<c:if test="${item.active}"> aria-current="page"</c:if>><fmt:message key="${item.labelKey}"/></a>
                    </c:forEach>
                </nav>
            </div>

            <div class="col-md-9">
                <c:if test="${page.updated}">
                    <div class="alert alert-success">
                        <fmt:message key="encounter.oscarConsultationRequest.config.EnableRequestResponse.msgUpdated"/>
                    </div>
                </c:if>

                <form action="${pageContext.request.contextPath}/encounter/EnableConRequestResponse" method="post">
                    <div class="mb-3">
                        <div class="form-check">
                            <input class="form-check-input" type="checkbox"
                                   name="consultRequestEnabled" value="true" id="reqEnabled" ${page.consultRequestEnabled ? 'checked' : ''}/>
                            <label class="form-check-label" for="reqEnabled">
                                <fmt:message key="encounter.oscarConsultationRequest.config.EnableRequestResponse.enableRequest"/>
                            </label>
                        </div>
                        <div class="form-check">
                            <input class="form-check-input" type="checkbox"
                                   name="consultResponseEnabled" value="true" id="respEnabled" ${page.consultResponseEnabled ? 'checked' : ''}/>
                            <label class="form-check-label" for="respEnabled">
                                <fmt:message key="encounter.oscarConsultationRequest.config.EnableRequestResponse.enableResponse"/>
                            </label>
                        </div>
                    </div>
                    <input type="submit" class="btn btn-primary" value="${carlos:forHtmlAttribute(btnUpdateLabel)}"/>
                </form>
            </div>
        </div>
    </div>
    </body>
</html>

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
<fmt:message key="eform.showmyform.msgViewFrm" var="viewFormTitle"/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="eform.showmyform.title"/></title>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
        <carlos:stylesheet href="/css/eform/eformList.css"/>
        <%@ include file="eformBootstrapScript.jspf" %>
        <carlos:script src="/js/carlosPage.js"/>
        <carlos:script src="/js/eform/eformList.js"/>
    </head>
    <body>
    <div data-start="eform.independentList" data-settings="${carlos:forJsonAttribute(page.settings)}">
    <%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>
    <%@ include file="efmTopNav.jspf" %>

    <div class="card card-body bg-body-tertiary">
        <h3><fmt:message key="admin.admin.frmIndependent"/>s <i class="fa-solid fa-circle-question"></i></h3>

        <p>View: <a href="${pageContext.request.contextPath}/eform/efmmanageindependent"
                    class="contentLink"><fmt:message key="eform.independent.btnCurrent"/></a> | <fmt:message key="eform.independent.btnDeleted"/></p>

        <table id="scrollNumber1" name="encounterTable" class="table table-sm table-striped">
            <thead>
            <tr>
                <th><a href="${pageContext.request.contextPath}/eform/efmmanageindependent?orderby=form_name"
                       class="contentLink"><fmt:message key="eform.showmyform.btnFormName"/></a></th>
                <th><a href="${pageContext.request.contextPath}/eform/efmmanageindependent?orderby=subject"
                       class="contentLink"><fmt:message key="eform.showmyform.btnSubject"/></a></th>
                <th><a href="${pageContext.request.contextPath}/eform/efmmanageindependent?orderby=form_provider"
                       class="contentLink"><fmt:message key="eform.showmyform.btnFormProvider"/></a></th>
                <th><a href="${pageContext.request.contextPath}/eform/efmmanageindependent"
                       class="contentLink"><fmt:message key="eform.showmyform.formDate"/></a></th>
                <th><fmt:message key="eform.showmyform.msgAction"/></th>
            </tr>
            </thead>
            <tbody>
            <c:choose>
                <c:when test="${empty page.forms}">
                    <tr>
                        <td align="center" colspan="5"><fmt:message key="eform.showmyform.msgNoData"/></td>
                    </tr>
                </c:when>
                <c:otherwise>
                    <c:forEach items="${page.forms}" var="curform" varStatus="loop">
                    <tr class="${loop.index % 2 eq 1 ? 'eform-row-alt' : 'eform-row-plain'}">
                        <td><a href="${pageContext.request.contextPath}/eform/efmshowform_data?fdid=${carlos:forUriComponent(curform.fdid)}"
                               data-on-click="eform.openForm" data-window="FormP${loop.index}"
                               title="${carlos:forHtmlAttribute(viewFormTitle)}"><carlos:encode value="${curform.formName}"/></a></td>
                        <td><carlos:encode value="${curform.formSubject}"/></td>
                        <td align="center"><carlos:encode value="${curform.providerName}"/></td>
                        <td align="center"><carlos:encode value="${curform.formDate}"/></td>
                        <td align="center">
                            <button type="button" class="btn btn-link p-0 border-0 align-baseline contentLink"
                                    data-on-click="eform.confirmRestoreIndependent"
                                    data-fdid="${carlos:forHtmlAttribute(curform.fdid)}"><fmt:message key="global.btnRestore"/></button>
                        </td>
                    </tr>
                    </c:forEach>
                </c:otherwise>
            </c:choose>
            </tbody>
        </table>

        <%@ include file="efmFooter.jspf" %>
    </div>
    </div>
    </body>
</html>

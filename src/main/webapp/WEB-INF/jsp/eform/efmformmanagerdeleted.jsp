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
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
        <%@ include file="eformBootstrapScript.jspf" %>
        <carlos:script src="/js/global.js"/>
        <carlos:script src="/js/carlosPage.js"/>
        <carlos:script src="/js/eform/eformFormManager.js"/>
        <title><fmt:message key="eform.uploadhtml.title"/></title>
    </head>
    <body>
    <div data-start="eform.managerDeleted" data-settings="${carlos:forJsonAttribute(page.settings)}">
    <%@ include file="efmTopNav.jspf" %>
    <%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>

    <h3><fmt:message key="eform.calldeletedformdata.title"/></h3>

    <table class="table table-sm table-striped table-hover" id="tblDeletedEforms">
        <thead>
        <tr>
            <th><a href="${pageContext.request.contextPath}/eform/efmformmanagerdeleted?orderby=form_name"
                   class="contentLink"><fmt:message key="eform.uploadhtml.btnFormName"/></a></th>
            <th><a href="${pageContext.request.contextPath}/eform/efmformmanagerdeleted?orderby=form_subject"
                   class="contentLink"><fmt:message key="eform.uploadhtml.btnSubject"/></a></th>
            <th><a href="${pageContext.request.contextPath}/eform/efmformmanagerdeleted?orderby=file_name"
                   class="contentLink"><fmt:message key="eform.uploadhtml.btnFile"/></a></th>
            <th><a href="${pageContext.request.contextPath}/eform/efmformmanagerdeleted?"
                   class="contentLink"><fmt:message key="eform.uploadhtml.btnDate"/></a></th>
            <th><fmt:message key="eform.uploadhtml.btnTime"/></th>
            <th><fmt:message key="eform.uploadhtml.msgAction"/></th>
        </tr>
        </thead>
        <tbody>
        <c:forEach items="${page.forms}" var="curForm" varStatus="loop">
        <tr>
            <td><a href="${pageContext.request.contextPath}/eform/efmshowform_data?fid=${carlos:forUriComponent(curForm.fid)}"
                   class="viewEform" data-on-click="eform.preview" data-window="FormD${loop.index}"
                   data-window-width="700" data-window-height="600"><carlos:encode value="${curForm.formName}"/></a></td>
            <td><carlos:encode value="${curForm.formSubject}"/>&nbsp;</td>
            <td><carlos:encode value="${curForm.formFileName}"/></td>
            <td><carlos:encode value="${curForm.formDate}"/></td>
            <td><carlos:encode value="${curForm.formTime}"/></td>
            <td><button type="button" class="btn btn-link p-0 border-0 align-baseline contentLink"
                        data-on-click="eform.restoreTemplate" data-fid="${carlos:forHtmlAttribute(curForm.fid)}"><fmt:message key="eform.calldeletedformdata.btnRestore"/></button></td>
        </tr>
        </c:forEach>
        </tbody>
    </table>

    <%@ include file="efmFooter.jspf" %>
    </div>
    </body>
</html>

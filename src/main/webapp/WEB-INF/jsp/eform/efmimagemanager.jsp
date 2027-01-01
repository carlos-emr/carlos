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

<%--
  Purpose: Display and manage images used by eForm templates.
  Features: Image previews, upload/delete controls and full-page or fragment
  rendering that preserves the administration shell's jQuery and plugins.
  @since 2026-09-17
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
        <title><fmt:message key="eform.uploadimages.msgImageLibrary"/></title>
        <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        <carlos:stylesheet href="/library/DataTables/DataTables-1.13.11/css/dataTables.bootstrap5.min.css"/>
        <c:if test="${not page.isAjaxFragment()}">
            <carlos:script src="/library/jquery/jquery-3.7.1.min.js"/>
            <carlos:script src="/library/jquery/jquery-compat.js"/>
        </c:if>
        <carlos:script src="/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js"/>
        <carlos:script src="/library/DataTables/DataTables-1.13.11/js/dataTables.bootstrap5.min.js"/>
        <%@ include file="eformBootstrapScript.jspf" %>
        <carlos:script src="/js/global.js"/>
        <carlos:script src="/js/carlosPage.js"/>
        <carlos:script src="/js/eform/eformImageManager.js"/>
    </head>
    <body>
    <div data-start="eform.imageManager" data-settings="${carlos:forJsonAttribute(page.settings)}">
    <%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>
    <%@ include file="efmTopNav.jspf" %>

    <h3>Image Library</h3>

    <iframe id="uploadFrame" name="uploadFrame" frameborder="0" width="100%" height="auto" scrolling="no"
            src="${pageContext.request.contextPath}/eform/partials/upload_image${param.scheduleNav eq '1' ? '?scheduleNav=1' : ''}"></iframe>

    <table class="table table-sm table-striped table-hover" id="tblImage">
        <thead>
        <tr>
            <th><fmt:message key="eform.uploadimages.msgimgName"/></th>
            <th><fmt:message key="eform.uploadimages.msgImgAction"/></th>
        </tr>
        </thead>
        <tbody>
        <c:forEach items="${page.images}" var="img" varStatus="loop">
        <tr>
            <td title="${carlos:forHtmlAttribute(img.name)}">
                <a href="${carlos:forHtmlAttribute(img.fileUrl)}" class="viewImage"
                   data-on-click="eform.showImage" data-window="image${loop.index}"><carlos:encode value="${img.name}"/></a>
            </td>
            <td>
                <button type="button" data-on-click="eform.deleteImage" data-filename="${carlos:forHtmlAttribute(img.name)}"
                        class="btn btn-link p-0 border-0 align-baseline contentLink"><fmt:message key="eform.uploadimages.btnDelete"/></button>
            </td>
        </tr>
        </c:forEach>
        </tbody>
    </table>

    <%@ include file="efmFooter.jspf" %>
    </div>
    </body>
</html>

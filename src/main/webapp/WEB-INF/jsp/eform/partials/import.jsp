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
    <carlos:stylesheet href="/css/eform/eformPartials.css"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/eform/eformImportPartial.js" defer="defer"/>
</head>

<body class="eform-partial-body">

<c:if test="${not empty status}">
    <div class="alert alert-success"
         data-start="eform.import.redirect"
         data-redirect-url="${pageContext.request.contextPath}/administration?show=Forms${param.scheduleNav eq '1' ? '&amp;scheduleNav=1' : ''}">
        <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
        <strong>Success!</strong> Your eform was imported.
    </div>
</c:if>
<form action="${pageContext.request.contextPath}/eform/importEForm" method="POST" enctype="multipart/form-data"
      id="eformImportForm" data-start="eform.import.form">

    <c:if test="${param.scheduleNav eq '1'}">
        <input type="hidden" name="scheduleNav" value="1"/>
    </c:if>

    <%--
        Why the upload itself was refused (an empty file, more than 50 MB, a body
        that cannot be read). The import has not begun then, so "importErrors"
        below is not set, and without this block the page would say nothing. The
        messages can hold the submitted file name, so they are encoded.
    --%>
    <c:if test="${not empty actionErrors}">
        <div class="alert alert-danger" role="alert">
            <carlos:messages value="${actionErrors}" cssClass="action-errors mb-0"/>
        </div>
    </c:if>

    <c:if test="${not empty importErrors}">
        <%-- What the import found. The list of actionErrors stands above and is not repeated here. --%>
        <div class="row">
            <ul>
                <c:forEach var="importError" items="${importErrors}">
                    <li class="text-danger"><carlos:encode value="${importError}"/></li>
                </c:forEach>
            </ul>
        </div>
    </c:if>

    <div class="mb-3">
        <div>
            <label class="form-label" for="zippedForm">Import eForm:</label>
            <input type="file" class="input-file" id="zippedForm" name="zippedForm" size="50"
                   data-on-change="eform.import.validate" data-on-keyup="eform.import.validate" required/>
            <span class="eform-upload-warning">
                <i class="fa-solid fa-triangle-exclamation" title="<fmt:message key="global.uploadWarningBody"/>"></i>
            </span>
            <input type="submit" name="subm" value="Import" class="btn btn-primary upload" disabled>
        </div>
    </div>

    <div class="row">
        <span class="badge bg-info">Info: </span>
        <span>Zip file format only</span>
    </div>

</form>

</body>
</html>

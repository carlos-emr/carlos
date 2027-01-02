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
    <carlos:script src="/js/eform/eformUploadImagePartial.js" defer="defer"/>
</head>

<body class="eform-partial-body eform-upload-image-body">

<c:if test="${not empty status}">
    <%--
        This panel lives in an iframe inside the Image Library, which itself is AJAX-loaded into
        the administration shell, so the only way back to a usable page is a top-level
        navigation. scheduleNav=1 is what makes that page render its top nav bar.
    --%>
    <div class="alert alert-success"
         data-start="eform.uploadImage.redirect"
         data-redirect-url="${pageContext.request.contextPath}/administration?show=ImageUpload${param.scheduleNav eq '1' ? '&amp;scheduleNav=1' : ''}"
         data-redirect-delay="${not empty sanitizedFileName ? '2500' : '0'}">
        <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
        <strong>Success!</strong> Your image was uploaded.
        <c:if test="${not empty sanitizedFileName}">
            <br/>Saved as: <strong>${carlos:forHtmlContent(sanitizedFileName)}</strong>
        </c:if>
    </div>
</c:if>

<div class="row">
    <div class="card card-body bg-body-tertiary">
        <form action="${pageContext.request.contextPath}/eform/imageUpload" enctype="multipart/form-data"
              method="post" data-start="eform.uploadImage.form">
            <%-- The success branch above is rendered by the POST response, so the flag has to
                 survive the round trip as a form field. --%>
            <c:if test="${param.scheduleNav eq '1'}">
                <input type="hidden" name="scheduleNav" value="1"/>
            </c:if>

            <c:if test="${not empty actionErrors}">
                <div class="alert alert-danger">
                    <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
                </div>
            </c:if>
            <c:if test="${not empty actionMessages}">
                <div class="alert alert-info">
                    <carlos:messages value="${actionMessages}" cssClass="actionMessage"/>
                </div>
            </c:if>
            <div class="mb-3">
                <div>
                    <label class="form-label" for="image"><fmt:message key="eform.uploadimages.msgFileName"/></label>
                    <input type="file" name="image" id="image" class="check" size="40"
                           data-on-change="eform.uploadImage.validate" data-on-keyup="eform.uploadImage.validate" required>
                    <span class="eform-upload-warning">
                        <i class="fa-solid fa-triangle-exclamation" title="<fmt:message key="global.uploadWarningBody"/>"></i>
                    </span>
                    <input type="submit" class="btn btn-primary upload" name="subm"
                           value="<fmt:message key="eform.uploadimages.btnUpload"/>" disabled>
                </div>
            </div>
        </form>
    </div>
</div>

</body>
</html>
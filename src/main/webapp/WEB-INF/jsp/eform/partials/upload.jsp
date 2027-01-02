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
<fmt:message key="eform.uploadhtml.msgFileMissing" var="fileMissingMsg"/>
<fmt:message key="eform.uploadimages.processing" var="processingMsg"/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">

<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/css/eform/eformPartials.css"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/eform/eformUploadPartial.js" defer="defer"/>
</head>

<body class="eform-partial-body">

<c:if test="${not empty status}">
    <div class="alert alert-success"
         data-start="eform.upload.redirect"
         data-redirect-url="${pageContext.request.contextPath}/administration?show=Forms${param.scheduleNav eq '1' ? '&amp;scheduleNav=1' : ''}">
        <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
        <strong>Success!</strong> Your eform was uploaded.
    </div>
</c:if>

<form action="${pageContext.request.contextPath}/eform/uploadHtml" method="POST"
      enctype="multipart/form-data"
      data-on-submit="eform.upload.submit"
      data-file-missing-msg="${carlos:forHtmlAttribute(fileMissingMsg)}"
      data-processing-msg="${carlos:forHtmlAttribute(processingMsg)}">
    <c:if test="${param.scheduleNav eq '1'}">
        <input type="hidden" name="scheduleNav" value="1"/>
    </c:if>
    <%--
        Why the upload was refused. No other place says it, so the alert must never
        be hidden while it holds a message.

        The messages can hold the submitted file name, so they are encoded.
    --%>
    <c:if test="${not empty actionErrors}">
        <div class="alert alert-danger" role="alert">
            <carlos:messages value="${actionErrors}" cssClass="action-errors mb-0"/>
        </div>
    </c:if>

    <div class="uploadEformTitle">
        <fmt:message key="eform.uploadhtml.formName"/> <span class="text-danger textExists eform-name-exists">Name already exists</span><br>
        <input type="text" name="formName" size="30" class="check"
               value="${carlos:forHtmlAttribute(uploadForm.formName())}"
               data-on-change="eform.upload.validate" data-on-keyup="eform.upload.validate" required>
    </div>

    <div class="uploadEformTitle">
        <fmt:message key="eform.uploadhtml.formSubject"/><br>
        <input type="text" name="formSubject" size="30" value="${carlos:forHtmlAttribute(uploadForm.formSubject())}">
    </div>

    <div class="uploadEformTitle">
        <fmt:message key="eform.uploadhtml.btnRoleType"/><br>
        <select name="roleType">
            <option value="" ${empty uploadForm or empty uploadForm.roleType() ? 'selected' : ''}>- select one -</option>
            <c:forEach items="${page.roles}" var="role">
                <%-- Role names are administrator-entered text: encode them for each context (#4184). --%>
                <option value="${carlos:forHtmlAttribute(role)}" ${not empty uploadForm and uploadForm.roleType() eq role ? 'selected' : ''}><carlos:encode value="${role}"/></option>
            </c:forEach>
        </select>
    </div>

    <div class="uploadEformTitle">
        <div class="form-check">
            <input type="checkbox" class="form-check-input" name="showLatestFormOnly" id="showLatestFormOnly"
                   value="true" ${not empty uploadForm and uploadForm.showLatestFormOnly() ? 'checked' : ''}/>
            <label class="form-check-label" for="showLatestFormOnly"><fmt:message key="eform.uploadhtml.showLatestFormOnly"/></label>
        </div>
        <div class="form-check">
            <input type="checkbox" class="form-check-input" name="patientIndependent" id="patientIndependent"
                   value="true" ${not empty uploadForm and uploadForm.patientIndependent() ? 'checked' : ''}/>
            <label class="form-check-label" for="patientIndependent"><fmt:message key="eform.uploadhtml.patientIndependent"/></label>
        </div>
    </div>

    <input type="file" name="formHtml" id="formHtml" class="check" size="50"
           data-on-change="eform.upload.validate" data-on-keyup="eform.upload.validate" required>
    <span class="eform-upload-warning">
        <i class="fa-solid fa-triangle-exclamation" title="<fmt:message key="global.uploadWarningBody"/>"></i>
    </span>

    <input type="submit" name="subm" class="btn btn-primary upload"
           value="<fmt:message key="eform.uploadhtml.btnUpload"/>" disabled>

</form>

<div class="eform-partial-spacer">&nbsp;</div>

</body>
</html>

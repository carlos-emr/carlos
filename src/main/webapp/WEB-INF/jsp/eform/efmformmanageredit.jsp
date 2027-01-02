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
<fmt:message key="eform.edithtml.msgPreviewLast" var="previewLastLabel"/>
<fmt:message key="eform.edithtml.msgSave" var="saveLabel"/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <title><fmt:message key="eform.edithtml.msgEditEform"/></title>
        <c:if test="${not page.isAjaxFragment()}">
            <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
        </c:if>
        <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
        <carlos:stylesheet href="/css/eform/eformManagerEdit.css"/>
        <%@ include file="eformBootstrapScript.jspf" %>
        <carlos:script src="/js/global.js"/>
        <carlos:script src="/js/carlosPage.js"/>
        <carlos:script src="/js/eform/eformFormManagerEdit.js"/>
    </head>
    <body id="eformBody">
    <div data-start="eform.editor" data-settings="${carlos:forJsonAttribute(page.settings)}">
    <%@ include file="efmTopNav.jspf" %>

    <div class="d-flex align-items-center gap-3 mb-2">
        <c:choose>
            <c:when test="${page.isEditingExisting()}">
                <h3 class="mb-0"><fmt:message key="eform.edithtml.msgEditEform"/></h3>
            </c:when>
            <c:otherwise>
                <h3 class="mb-0">Create New eForm</h3>
            </c:otherwise>
        </c:choose>
        <a href="${pageContext.request.contextPath}/eform/efmformmanager" class="btn contentLink" id="backToLibraryTop">
            <i class="fa-solid fa-circle-arrow-left"></i> Back to eForm Library
        </a>
    </div>

    <form action="${pageContext.request.contextPath}/eform/editForm" method="POST" enctype="multipart/form-data"
          id="editform" name="eFormEdit">

        <div class="card card-body bg-body-tertiary eform-editor-card">

            <c:if test="${page.isSaved()}">
                <div class="alert alert-success">
                    <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
                    <fmt:message key="eform.edithtml.msgChangesSaved"/>.
                </div>
            </c:if>

            <c:if test="${not empty actionErrors}">
                <div class="alert alert-danger" role="alert">
                    <carlos:messages value="${actionErrors}" cssClass="action-errors mb-0"/>
                </div>
            </c:if>

            <c:if test="${page.isHasFormNameError()}">
                <div class="alert alert-danger">
                    <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
                    <fmt:message key="${page.formNameErrorKey}"/>
                </div>
            </c:if>

            <input type="hidden" name="fid" id="fid" value="${carlos:forHtmlAttribute(page.fid)}">

            <div class="eform-editor-last-saved">
                <em><fmt:message key="eform.edithtml.msgLastModified"/>: <carlos:encode value="${page.formDate}"/>&nbsp;<carlos:encode value="${page.formTime}"/></em>
            </div>

            <div class="eform-editor-field">
                <fmt:message key="eform.uploadhtml.formName"/>:<br/>
                <input type="text" name="formName" value="${carlos:forHtmlAttribute(page.formName)}"
                       class="${page.isHasFormNameError() ? 'input-error' : ''}"
                       size="30"/><br/>
            </div>

            <div class="eform-editor-field">
                <fmt:message key="eform.uploadhtml.formSubject"/>:<br/>
                <input type="text" name="formSubject" value="${carlos:forHtmlAttribute(page.formSubject)}" size="30"/><br/>
            </div>

            <div class="eform-editor-field">
                <fmt:message key="eform.uploadhtml.btnRoleType"/><br/>
                <select name="roleType">
                    <option value="">- select one -</option>
                    <c:forEach items="${page.roleList}" var="role">
                        <option value="${carlos:forHtmlAttribute(role)}" ${role eq page.roleType ? 'selected' : ''}><carlos:encode value="${role}"/></option>
                    </c:forEach>
                </select><br/>
            </div>

            <div class="eform-editor-field">
                <fmt:message key="eform.uploadhtml.showLatestFormOnly"/>
                <input type="checkbox" name="showLatestFormOnly" value="true" ${page.isShowLatestFormOnly() ? 'checked' : ''} /><br/>
                <fmt:message key="eform.uploadhtml.patientIndependent"/>
                <input type="checkbox" name="patientIndependent" value="true" ${page.isPatientIndependent() ? 'checked' : ''} /><br/>
            </div>

            <br/>
            <fmt:message key="eform.edithtml.msgEditHtml"/>:<br/>
            <textarea wrap="off" name="formHtml" class="form-control" rows="40"><carlos:encode value="${page.formHtml}"/></textarea><br/>

            <p>
            <div id="panelDisplay">
                <a href="${pageContext.request.contextPath}/eform/efmformmanager" class="btn contentLink">
                    <i class="fa-solid fa-circle-arrow-left"></i> Back to eForm Library
                </a>
                <input type="button" class="btn btn-secondary"
                       value="${carlos:forHtmlAttribute(previewLastLabel)}" ${page.isHasFid() ? '' : 'disabled'}
                       name="previewlast" data-on-click="eform.previewLastSaved">
                <a href="${pageContext.request.contextPath}/eform/efmformmanageredit?fid=${carlos:forUriComponent(page.fid)}"
                   class="btn contentLink"><fmt:message key="eform.edithtml.cancelChanges"/></a>
            </div>

            <a href="#" class="btn btn-secondary" id="popupDisplay" data-on-click="close-window">
                <i class="fa-solid fa-circle-arrow-left"></i> Back to eForm Library
            </a>

            <input type="submit" class="btn btn-primary" value="${carlos:forHtmlAttribute(saveLabel)}"
                   data-bs-loading-text="Saving..." name="savebtn" id="savebtn">
            </p>
        </div>
    </form>

    <%@ include file="efmFooter.jspf" %>
    </div>
    </body>
</html>

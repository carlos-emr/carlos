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
<c:set var="ctx" value="${pageContext.request.contextPath}"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${ctx}/images/favicon.ico"/>
    <title><fmt:message key="lab.ca.all.testUploader.labUploadUtility"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:stylesheet href="/share/css/global.css"/>
    <carlos:stylesheet href="/css/fontawesome-all.min.css"/>
    <carlos:stylesheet href="/library/jquery/jquery-ui-1.14.2.min.css"/>
    <carlos:stylesheet href="/css/lab/testUploader.css"/>
    <carlos:script src="/library/jquery/jquery-3.7.1.min.js" defer="defer"/>
    <carlos:script src="/library/bootstrap/5.3.8/js/bootstrap.bundle.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery.validate-1.21.0.min.js" defer="defer"/>
    <carlos:script src="/library/jquery/jquery-ui-1.14.2.min.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/lab/testUploader.js" defer="defer"/>
</head>
<body>
<c:if test="${not empty actionErrors}">
    <div class="alert alert-danger" role="alert">
        <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
    </div>
</c:if>

<div class="container" data-start="lab.testUploader" data-settings="${carlos:forJsonAttribute(page.settings)}">
    <div class="page-header-bar">
        <h4 class="page-header-title">HL7 Lab Upload</h4>
        <button type="button" class="btn btn-secondary btn-sm" data-on-click="close-window">Back</button>
    </div>
    <div class="loading-screen">
        <div class="loading-bar progress" role="progressbar" aria-valuenow="100" aria-valuemin="0" aria-valuemax="100">
            <div class="progress-bar w-100"></div>
        </div>
        <div class="loading-message">
            Please be patient. Uploading a large number of HL7 labs may take some time. Do not close this window while
            uploading...
        </div>
    </div>

    <div id="uploadCard" class="card card-body bg-body-tertiary">
        <div class="alert d-none">
            <button type="button" class="btn-close" data-bs-dismiss="alert" aria-label="Close"></button>
            <div id="errorMsg"></div>
        </div>

        <form method="POST" name="UPLOAD" id="uploadForm" enctype="multipart/form-data"
              data-on-submit="lab.validateUpload"
              action="${ctx}/lab/CA/ALL/insideLabUpload">
            <fmt:message key="lab.ca.all.testUploader.pleaseSelectTheLabfile"/>: <i class="fa-solid fa-circle-question"></i>

            <div class="upload-file-wrap">
                <label class="btn" for="importFiles">
                    Choose File...
                    <input type="file" name="importFiles" id="importFiles" accept=".xml,.hl7" multiple
                           class="upload-file-input" data-on-change="lab.fileList" size="40"/>
                </label>
            </div>
            <fmt:message key="global.uploadWarningBody" var="uploadWarningTitle"/>
            <span title="${carlos:forHtmlAttribute(uploadWarningTitle)}" class="upload-warning-icon">
                <img alt="alert" src="${ctx}/images/icon_alertsml.gif"/>
            </span>

            <br/><br/>
            <label for="type"><fmt:message key="lab.ca.all.testUploader.labType"/></label><br/>
            <select name="type" id="type" data-on-change="lab.selectType">
                <option value="0">Select Lab Type:</option>
                <c:forEach items="${page.labTypes}" var="labType">
                    <option value="${carlos:forHtmlAttribute(labType)}"><carlos:encode value="${labType}"/></option>
                </c:forEach>
                <option value="OTHER">Other</option>
            </select>
            <br/>
            <div id="OTHER" class="d-none">
                <label for="otherType"><fmt:message key="lab.ca.all.testUploader.pleaseSpecifyTheOtherLabType"/>:</label><br/>
                <input type="text" name="otherType" id="otherType"/>
            </div>

            <br/>
            <fmt:message key="lab.ca.all.testUploader.warnings"/>
            <br/><br/>
            <button type="submit" class="btn btn-primary"><i class="fa-solid fa-upload"></i> Upload</button>

            <div id="file-list"></div>
        </form>
    </div>
</div>
</body>
</html>
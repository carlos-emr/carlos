<%--

    Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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

    This software was written for
    Centre for Research on Inner City Health, St. Michael's Hospital,
    Toronto, Ontario, Canada


    Now maintained by the CARLOS EMR Project (2026+).
    https://github.com/carlos-emr/carlos
    CARLOS has no affiliation with OSCAR or McMaster University.

--%>

<%--
    Client Image Manager - Upload patient photo.
    Allows uploading GIF/JPG images for patient identification.

    Parameters:
      demographicNo - the patient whose photo this popup manages (the chart's photo opens it
                      through casemgmt/ViewUploadimage). Both forms post it back to ClientImage,
                      which acts on that patient only. It is not stored in the session: a
                      session-wide value belongs to whichever popup was opened last, so two
                      patients' popups would share one target (issue #4546). When a photo is
                      refused, this page takes the patient from the refused POST.

    @since 2005 (original), modernized 2026-02-22
--%>

<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
    <title>Client Image Manager</title>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/casemgmt/uploadimage.js" defer="defer"/>
</head>
<body data-start="casemgmt.uploadimage" data-upload-success="${success ? 'true' : 'false'}">
<%-- Why the photo was refused, also when the upload itself was: an empty file,
     more than 50 MB, too many files or fields, a body that cannot be read. --%>
<c:if test="${not empty actionErrors}">
    <div class="alert alert-danger" role="alert">
        <carlos:messages value="${actionErrors}" cssClass="errorMessage"/>
    </div>
</c:if>


<div class="page-header-bar">
    <h4 class="page-header-title">
        <i class="fas fa-camera page-header-icon"></i> Client Image Manager
    </h4>
</div>

<div class="container-fluid mt-3">
    <c:choose>
    <c:when test="${empty photoDemographicNo}">
    <div class="alert alert-warning" role="alert">
        No patient was selected. Close this window and open the photo manager from the patient's chart.
    </div>
    <button type="button" class="btn btn-secondary btn-sm" data-on-click="casemgmt.closeWindow">Cancel</button>
    </c:when>
    <c:otherwise>
    <form action="${pageContext.request.contextPath}/ClientImageSave" enctype="multipart/form-data"
          method="post" data-on-submit="casemgmt.validatePhotoUpload"
          data-empty-message="Please specify a picture path and name for the upload.">
        <%-- Ahead of the file part, so the patient is read before the image bytes. --%>
        <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(photoDemographicNo)}"/>
        <div class="row align-items-center mb-3">
            <div class="col-auto">
                <input type="file" name="clientImage" id="clientImage" class="form-control form-control-sm"
                       accept=".gif,.jpg,.jpeg"/>
            </div>
            <div class="col-auto">
                <button type="submit" class="btn btn-primary btn-sm">Upload</button>
            </div>
        </div>
    </form>

    <div class="alert alert-info py-2" role="alert">
        <small>Only GIF and JPG image types are allowed for the client photo.</small>
    </div>

    <div class="d-flex gap-2">
        <form action="${pageContext.request.contextPath}/ClientImageDelete" method="post"
              data-on-submit="casemgmt.confirmClearPhoto"
              data-confirm-message="Are you sure you want to remove the client photo?">
            <input type="hidden" name="demographicNo" value="${carlos:forHtmlAttribute(photoDemographicNo)}"/>
            <button type="submit" class="btn btn-danger btn-sm">Clear Photo</button>
        </form>
        <button type="button" class="btn btn-secondary btn-sm" data-on-click="casemgmt.closeWindow">Cancel</button>
    </div>
    </c:otherwise>
    </c:choose>
</div>

</body>
</html>

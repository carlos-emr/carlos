<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
    Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.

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

    CARLOS EMR Project
    https://github.com/carlos-emr/carlos
--%>
<%--
  Purpose: Supports billingONUpload in the Ontario billing workflow.
  Keep request setup in the controller and use CARLOS encoding helpers
  for dynamic output rendered by the page.
--%>
<%--
    The form's submit handler sends the file to the endpoint for its kind
    (RaUpload for a remittance advice, DocumentErrorReportUpload
    for error reports), so this page does not post to its own address.
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ page errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <meta charset="UTF-8">
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="admin.admin.uploadMOHFile"/></title>
    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/billing/CA/ON/billingONUpload.js" defer="defer"/>
</head>

<body>
<%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>
<h3><fmt:message key="admin.admin.uploadMOHFile"/></h3>
<div class="container-fluid card card-body bg-body-tertiary">
    <form id="form1" name="form1" method="post"
          action="${pageContext.request.contextPath}/oscarBilling/DocumentErrorReportUpload"
          enctype="multipart/form-data"
          data-on-submit="billing.upload.submit"
          data-ra-action="${pageContext.request.contextPath}/billing/CA/ON/RaUpload"
          data-error-action="${pageContext.request.contextPath}/oscarBilling/DocumentErrorReportUpload">
        Select diskette<input style="margin-left:40px;" type="file" name="file1" value="" required>
        <input class="btn btn-primary" type="submit" name="Submit" value="Create Report">
    </form>
    *Select a file downloaded from EDT.
</div>
</body>
</html>

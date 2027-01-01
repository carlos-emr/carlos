<%--
    Copyright (c) 2025. Magenta Health. All Rights Reserved.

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
    Magenta Health
    Toronto, Ontario, Canada

    SPDX-License-Identifier: GPL-3.0-or-later
--%>
<%@ page language="java" contentType="text/html; charset=UTF-8" pageEncoding="UTF-8"%>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>

<fmt:setBundle basename="oscarResources"/>
<fmt:message key="provider.setHl7LabResultPrefs.error" var="preferenceSaveError"/>
<carlos:scriptPolicy/>

<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
<head>
    <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
    <title><fmt:message key="provider.setHl7LabResultPrefs.title"/></title>

    <carlos:stylesheet href="/library/bootstrap/5.3.8/css/bootstrap.min.css" media="screen"/>
    <carlos:script src="/share/javascript/carlosCsrfForm.js" defer="defer"/>
    <carlos:script src="/js/carlosPage.js" defer="defer"/>
    <carlos:script src="/js/provider/setHl7LabResultPrefs.js" defer="defer"/>
</head>
<body>
<%@ include file="/WEB-INF/jspf/csrf-token.jspf" %>
<jsp:include page="/WEB-INF/jsp/includes/spinner.jspf" flush="true"/>

<div class="container py-5" data-save-error="${carlos:forHtmlAttribute(preferenceSaveError)}">
    <div class="card shadow-sm">
        <div class="card-header bg-primary text-white">
            <h5 class="mb-0"><fmt:message key="provider.setHl7LabResultPrefs.header"/></h5>
        </div>
        <div class="card-body">

            <div class="form-check form-switch mb-3">
                <input class="form-check-input" type="checkbox" id="offerFileForOthers"
                       data-on-change="provider.hl7PrefToggle"
                       data-address="${pageContext.request.contextPath}/saveOfferFileForOthers"
                       <c:if test="${offerFileForOthers}">checked</c:if>>
                <label class="form-check-label" for="offerFileForOthers">
                    <fmt:message key="provider.setHl7LabResultPrefs.offerFileForOthers"/>
                </label>
                <div class="form-text text-muted"><fmt:message key="provider.setHl7LabResultPrefs.defaultNo"/></div>
            </div>

            <div class="form-check form-switch mb-3">
                <input class="form-check-input" type="checkbox" id="allowOthersFileForYou"
                       data-on-change="provider.hl7PrefToggle"
                       data-address="${pageContext.request.contextPath}/saveAllowOthersFileForYou"
                       <c:if test="${allowOthersFileForYou}">checked</c:if>>
                <label class="form-check-label" for="allowOthersFileForYou">
                    <fmt:message key="provider.setHl7LabResultPrefs.allowOthersFileForYou"/>
                </label>
                <div class="form-text text-muted"><fmt:message key="provider.setHl7LabResultPrefs.defaultNo"/></div>
            </div>

            <div id="successMessage" class="alert alert-success d-none" role="alert">
                <fmt:message key="provider.setHl7LabResultPrefs.success"/>
            </div>
            <output id="hl7LabResultPrefsStatus" class="text-danger small d-block mt-2" role="status"></output>

        </div>
    </div>
</div>

</body>
</html>

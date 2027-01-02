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
    ConfirmConsultationRequest.jsp

    Renders ${page} (CarlosConfirmConsultationViewModel) prepared by
    ConsultationWindowController, ConsultationRequestController, or
    ConsultationFaxSubmitController via CarlosConfirmConsultationViewModelAssembler.
    Client behavior lives in js/encounter/carlosConfirmConsultation.js.

    @since CARLOS EMR 2026
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<carlos:scriptPolicy/>
<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
    <head>
        <link rel="icon" href="${pageContext.request.contextPath}/images/favicon.ico"/>
        <%@ include file="/WEB-INF/jsp/includes/global-head.jspf" %>
        <title><fmt:message key="encounter.oscarConsultationRequest.ConfirmConsultationRequest.title"/></title>
        <carlos:stylesheet href="/css/encounter/carlosConfirmConsultation.css"/>
        <carlos:script src="/js/carlosPage.js" defer="defer"/>
        <carlos:script src="/js/encounter/carlosConfirmConsultation.js" defer="defer"/>
    </head>

    <body class="d-flex align-items-center justify-content-center consult-confirm-body">

        <div class="text-center p-4 consult-confirm-card"
             data-start="encounter.confirmConsultation"
             data-fallback-url="${carlos:forHtmlAttribute(page.fallbackUrl)}"
             data-download-preview="${page.downloadPreview ? 'true' : 'false'}"
             data-consult-pdf-name="${carlos:forHtmlAttribute(page.previewPdfName)}"
             data-consult-pdf="${carlos:forHtmlAttribute(page.previewPdf)}">
            <div class="mb-3">
                <i class="fa-solid fa-circle-check consult-confirm-icon"></i>
            </div>

            <h5 class="fw-semibold mb-2">
                <c:choose>
                    <c:when test="${page.transType eq '1'}">
                        <fmt:message key="encounter.oscarConsultationRequest.ConfirmConsultationRequest.msgConsReq"/>
                        <fmt:message key="encounter.oscarConsultationRequest.ConfirmConsultationRequest.msgUpdated"/>
                    </c:when>
                    <c:when test="${page.transType eq '2'}">
                        <fmt:message key="encounter.oscarConsultationRequest.ConfirmConsultationRequest.msgConsReq"/>
                        <fmt:message key="encounter.oscarConsultationRequest.ConfirmConsultationRequest.msgCreated"/>
                    </c:when>
                </c:choose>
            </h5>

            <%-- Set as a request attribute on same-request paths and query parameter across the 302 save redirect. --%>
            <c:if test="${page.signatureNotApplied}">
                <div class="alert alert-warning py-2 px-3 mb-3 consult-confirm-warning" role="alert">
                    <i class="fa-solid fa-triangle-exclamation me-1"></i>
                    <fmt:message key="encounter.oscarConsultationRequest.ConfirmConsultationRequest.signatureNotApplied"/>
                </div>
            </c:if>

            <c:if test="${not empty page.infoMessages}">
                <ul class="consult-confirm-info-messages">
                    <c:forEach items="${page.infoMessages}" var="infoMessage">
                        <li><carlos:encode value="${infoMessage}"/></li>
                    </c:forEach>
                </ul>
            </c:if>

            <%-- Issue #4693: the attached labs and items the print or fax could not include. --%>
            <%@ include file="/WEB-INF/jsp/encounter/oscarConsultationRequest/labsNotIncludedNotice.jspf" %>
            <%@ include file="/WEB-INF/jsp/encounter/oscarConsultationRequest/attachmentsNotIncludedNotice.jspf" %>

            <c:if test="${page.previewReady}">
                <p class="text-muted mb-2 consult-confirm-preview">Printing Consultation form...</p>
            </c:if>

            <%-- A page naming labs or attachments that were left out waits for the user instead of closing itself. --%>
            <c:if test="${not page.previewReady and empty consultLabsNotIncluded and empty consultAttachmentsNotIncluded}">
                <p class="text-muted mb-3 consult-confirm-countdown">
                    <fmt:message key="encounter.oscarConsultationRequest.ConfirmConsultationRequest.msgClose5Sec"/>
                    <br>
                    <span id="countdown" class="fw-semibold">5</span>s
                </p>
            </c:if>

            <button type="button" id="closeButton" class="btn btn-sm btn-outline-secondary"
                    data-on-click="encounter.confirmConsultation.close">
                <i class="fa-solid fa-xmark me-1"></i><fmt:message key="global.btnClose"/>
            </button>
        </div>

    </body>
</html>

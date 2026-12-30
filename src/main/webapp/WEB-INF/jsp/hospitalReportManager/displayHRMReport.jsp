<%--
    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; version 3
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

    SPDX-License-Identifier: GPL-3.0-or-later

    Purpose:
        Scriptlet-free MVC display view for Hospital Report Manager (HRM) reports,
        supporting both standalone windows and multi-card inline inbox previews.

    @since 2026-12-19
--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="vm" value="${not empty requestScope.hrmReportViewModel ? requestScope.hrmReportViewModel : requestScope.hrmDisplayViewModel}"/>
<c:set var="ctxPath" value="${pageContext.request.contextPath}"/>
<fmt:message key="oscarMDS.segmentDisplay.labResults" var="labResultsReason"/>
<fmt:message key="dms.error.descriptionTooLong" var="descTooLongFallback"/>
<fmt:message key="hrm.version.unknownDate" var="unknownDateLabel"/>

<c:if test="${vm != null && !vm.inboxInline()}">
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <title><fmt:message key="hrm.displayHRMDocList.reportTitle"/></title>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctxPath)}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctxPath)}/library/jquery/jquery-ui-1.14.2.min.css"/>
    <link rel="stylesheet" href="${carlos:forHtmlAttribute(ctxPath)}/hospitalReportManager/inbox.css"/>
    <script>
        var contextpath = "${carlos:forJavaScriptBlock(ctxPath)}";
    </script>
    <script src="${carlos:forHtmlAttribute(ctxPath)}/library/jquery/jquery-3.7.1.min.js"></script>
    <script src="${carlos:forHtmlAttribute(ctxPath)}/library/jquery/jquery-compat.js"></script>
    <script src="${carlos:forHtmlAttribute(ctxPath)}/library/jquery/jquery-ui-1.14.2.min.js"></script>
    <script src="${carlos:forHtmlAttribute(ctxPath)}/share/javascript/csrfTokenFetch.js"></script>
    <script src="${carlos:forHtmlAttribute(ctxPath)}/share/javascript/Oscar.js"></script>
    <script src="${carlos:forHtmlAttribute(ctxPath)}/js/demographicProviderAutocomplete.js"></script>
    <script src="${carlos:forHtmlAttribute(ctxPath)}/js/carlosAutocomplete.js"></script>
    <script src="${carlos:forHtmlAttribute(ctxPath)}/hospitalReportManager/hrmActions.js"></script>
</head>
<body class="p-2">
</c:if>

<c:choose>
    <c:when test="${vm == null || vm.accessRefused()}">
        <div class="hrm-report-refused" role="alert"><fmt:message key="demographic.demographiceditdemographic.accessDenied"/></div>
    </c:when>
    <c:when test="${vm.reportUnparseable()}">
        <div id="hrmdoc_${vm.reportId()}"
             data-inbox-inline="${vm.inboxInline() ? 'true' : 'false'}"
             data-inbox-window="${vm.inWindow() ? 'true' : 'false'}">
            <div class="alert alert-warning" role="alert">
                <fmt:message key="${requestScope.hrmReportTooLarge ? 'hrm.tooLarge.explanation' : 'oscarMDS.segmentDisplay.msgUnreadable'}"/>
            </div>
        </div>
    </c:when>
    <c:otherwise>
        <div id="hrmdoc_${vm.reportId()}"
             data-inbox-inline="${vm.inboxInline() ? 'true' : 'false'}"
             data-inbox-window="${vm.inWindow() ? 'true' : 'false'}">

            <div id="carlos-hrm-action-bar" class="d-flex flex-wrap align-items-center gap-2 mb-2">
                <c:choose>
                    <%-- An attachment CARLOS cannot print is offered for download below instead. --%>
                    <c:when test="${!vm.printable()}"></c:when>
                    <c:when test="${!vm.inboxInline()}">
                        <form method="post" action="${carlos:forHtmlAttribute(ctxPath)}/hospitalReportManager/PrintHRMReport" class="d-inline">
                            <input type="hidden" name="CSRF-TOKEN" value=""/>
                            <input type="hidden" name="segmentId" value="${vm.reportId()}"/>
                            <input type="hidden" name="hrmReportId" value="${vm.reportId()}"/>
                            <input type="submit" class="btn btn-sm btn-secondary" value="Print"/>
                        </form>
                    </c:when>
                    <c:otherwise>
                        <input type="button" class="btn btn-sm btn-secondary" value="Print"
                               onclick="carlosHrmPrintReport('${vm.reportId()}'); return false;"/>
                    </c:otherwise>
                </c:choose>

                <input type="button" id="msgBtn_${vm.reportId()}" class="btn btn-sm btn-outline-primary"
                       value="Msg"
                       <c:if test="${!vm.patientLinked()}">disabled="disabled"</c:if>
                       onclick="return carlosHrmOpenPatientPopup('${vm.reportId()}', '${carlos:forJavaScriptAttribute(vm.linkedDemographicNo())}', '${carlos:forJavaScriptAttribute(ctxPath)}/messenger/SendDemoMessage?demographic_no=', 'msgWindow', 700, 960);"/>
                <input type="button" id="mainTickler_${vm.reportId()}" class="btn btn-sm btn-outline-primary"
                       value="Tickler"
                       <c:if test="${!vm.patientLinked()}">disabled="disabled"</c:if>
                       onclick="return carlosHrmOpenPatientPopup('${vm.reportId()}', '${carlos:forJavaScriptAttribute(vm.linkedDemographicNo())}', '${carlos:forJavaScriptAttribute(ctxPath)}/tickler/ForwardDemographicTickler?docType=HRM&amp;docId=${vm.reportId()}&amp;demographic_no=', 'ticklerWindow', 500, 700);"/>
                <input type="button" id="mainEchart_${vm.reportId()}" class="btn btn-sm btn-outline-primary"
                       value="E-Chart"
                       <c:if test="${!vm.patientLinked()}">disabled="disabled"</c:if>
                       onclick="return carlosHrmOpenPatientPopup('${vm.reportId()}', '${carlos:forJavaScriptAttribute(vm.linkedDemographicNo())}', '${carlos:forJavaScriptAttribute(ctxPath)}/encounter/IncomingEncounter?updateParent=false&amp;reason=${carlos:forUriComponent(labResultsReason)}&amp;curDate=${carlos:forUriComponent(vm.todayIsoDate())}&amp;appointmentNo=&amp;appointmentDate=&amp;startTime=&amp;status=&amp;demographicNo=', 'echartWindow', 750, 1100);"/>
                <input type="button" id="mainMaster_${vm.reportId()}" class="btn btn-sm btn-outline-primary"
                       value="Master"
                       <c:if test="${!vm.patientLinked()}">disabled="disabled"</c:if>
                       onclick="return carlosHrmOpenPatientPopup('${vm.reportId()}', '${carlos:forJavaScriptAttribute(vm.linkedDemographicNo())}', '${carlos:forJavaScriptAttribute(ctxPath)}/demographic/DemographicEdit?demographic_no=', 'masterWindow', 700, 1000);"/>
                <input type="button" id="mainApptHistory_${vm.reportId()}" class="btn btn-sm btn-outline-primary"
                       value="Appt History"
                       <c:if test="${!vm.patientLinked()}">disabled="disabled"</c:if>
                       onclick="return carlosHrmOpenPatientPopup('${vm.reportId()}', '${carlos:forJavaScriptAttribute(vm.linkedDemographicNo())}', '${carlos:forJavaScriptAttribute(ctxPath)}/demographic/DemographicApptHistory?orderby=appttime&amp;dboperation=appt_history&amp;limit1=0&amp;limit2=25&amp;demographic_no=', 'apptHistoryWindow', 700, 960);"/>
            </div>

            <div id="carlos-hrm-header" class="card mb-2">
                <div class="card-body py-2">
                    <h5 class="card-title mb-1">
                        <fmt:message key="hrm.displayHRMDocList.reportTitle"/>
                        <c:if test="${not empty vm.reportClass()}">
                            — ${carlos:forHtml(vm.reportClass())}
                        </c:if>
                        <c:if test="${not empty vm.reportSubClass()}">
                            (${carlos:forHtml(vm.reportSubClass())})
                        </c:if>
                        <c:if test="${not empty requestScope.hrmENotification && requestScope.hrmENotification.eNotification()}">
                            <span id="carlos-hrm-enotif-badge" class="badge text-bg-info ms-2">
                                <fmt:message key="hrm.enotification.badge"/><c:if test="${not empty requestScope.hrmENotification.eventTypeLabel()}">: ${carlos:forHtml(requestScope.hrmENotification.eventTypeLabel())}</c:if>
                            </span>
                        </c:if>
                    </h5>
                    <div class="small text-muted">
                        <strong>Patient:</strong> ${carlos:forHtml(vm.patientLegalName())}
                        <c:if test="${not empty vm.patientDob()}"> | <strong>DOB:</strong> ${carlos:forHtml(vm.patientDob())}</c:if>
                        <c:if test="${not empty vm.patientGender()}"> | <strong>Sex:</strong> ${carlos:forHtml(vm.patientGender())}</c:if>
                        <c:if test="${not empty vm.patientHcn()}"> | <strong>HCN:</strong> ${carlos:forHtml(vm.patientHcn())}<c:if test="${not empty vm.patientHcnVersion()}"> ${carlos:forHtml(vm.patientHcnVersion())}</c:if></c:if>
                    </div>
                </div>
            </div>

            <div id="carlos-hrm-notice">
                <c:if test="${not empty requestScope.hrmStatusBanner && requestScope.hrmStatusBanner.bannerRequired()}">
                    <c:choose>
                        <c:when test="${requestScope.hrmStatusBanner.kind().name() eq 'CANCELLED'}">
                            <div id="carlos-hrm-status-banner" class="alert alert-danger mb-2" role="alert">
                                <fmt:message key="hrm.status.banner.cancelled"/>
                            </div>
                        </c:when>
                        <c:when test="${requestScope.hrmStatusBanner.kind().name() eq 'AMENDED'}">
                            <div id="carlos-hrm-status-banner" class="alert alert-warning mb-2" role="alert">
                                <fmt:message key="hrm.status.banner.amended"/>
                            </div>
                        </c:when>
                        <c:when test="${requestScope.hrmStatusBanner.kind().name() eq 'PRELIMINARY'}">
                            <div id="carlos-hrm-status-banner" class="alert alert-info mb-2" role="alert">
                                <fmt:message key="hrm.status.banner.preliminary"/>
                            </div>
                        </c:when>
                        <c:when test="${requestScope.hrmStatusBanner.kind().name() eq 'UNDEFINED'}">
                            <fmt:message key="hrm.status.banner.undefined" var="undefinedStatusText">
                                <fmt:param value="${requestScope.hrmStatusBanner.rawCode()}"/>
                            </fmt:message>
                            <div id="carlos-hrm-status-banner" class="alert alert-info mb-2" role="alert">
                                ${carlos:forHtml(undefinedStatusText)}
                            </div>
                        </c:when>
                    </c:choose>
                </c:if>
                <c:if test="${vm.reportCount() > 1}">
                    <fmt:message key="hrm.moreReportsInFile" var="moreReportsText">
                        <fmt:param value="${vm.reportCount()}"/>
                    </fmt:message>
                    <div class="alert alert-warning mb-2" role="alert">${carlos:forHtml(moreReportsText)}</div>
                </c:if>
                <c:if test="${not empty vm.unknownRecipients()}">
                    <fmt:message key="hrm.unknownRecipient.notice" var="unknownRecipientText">
                        <fmt:param value="${vm.unknownRecipients()}"/>
                    </fmt:message>
                    <div id="carlos-hrm-unknown-recipient${vm.reportId()}" class="alert alert-warning mb-2" role="alert">
                        <div>${carlos:forHtml(unknownRecipientText)}</div>
                        <button type="button" class="btn btn-sm btn-outline-secondary mt-1"
                                <c:if test="${empty vm.assignedProviders()}">hidden="hidden"</c:if>
                                onclick="carlosHrmDismissUnknownRecipient('${vm.reportId()}'); return false;">
                            <fmt:message key="hrm.unknownRecipient.dismiss"/>
                        </button>
                        <div id="unknownrecipientstatus${vm.reportId()}" class="small"></div>
                    </div>
                </c:if>
                <c:if test="${vm.chartCorrection() != null}">
                    <c:set var="otherChart" value="${vm.chartCorrection()}"/>
                    <div id="carlos-hrm-chart-correction${vm.reportId()}" class="alert alert-warning mb-2" role="alert">
                        <c:choose>
                            <c:when test="${!otherChart.moved()}"><fmt:message key="hrm.chartCorrection.removed"/></c:when>
                            <c:when test="${empty otherChart.demographicNo()}"><fmt:message key="hrm.chartCorrection.movedUnnamed"/></c:when>
                            <c:otherwise>
                                <fmt:message key="hrm.chartCorrection.moved" var="chartCorrectionText">
                                    <fmt:param value="${otherChart.demographicName()}"/>
                                </fmt:message>
                                <div>${carlos:forHtml(chartCorrectionText)}</div>
                                <button type="button" class="btn btn-sm btn-outline-secondary mt-1"
                                        data-demographic-no="${carlos:forHtmlAttribute(otherChart.demographicNo())}"
                                        data-demographic-name="${carlos:forHtmlAttribute(otherChart.demographicName())}"
                                        onclick="carlosHrmFileWithOtherVersion('${vm.reportId()}', this); return false;">
                                    <fmt:message key="hrm.chartCorrection.fileThere"/>
                                </button>
                                <div id="chartcorrectionstatus${vm.reportId()}" class="small"></div>
                            </c:otherwise>
                        </c:choose>
                    </div>
                </c:if>
                <c:if test="${vm.notLatestVersion()}">
                    <div class="alert alert-warning mb-2" role="alert">
                        This is not the most current version of this report.
                    </div>
                </c:if>
            </div>

            <c:if test="${not empty vm.relatedReports()}">
                <div id="carlos-hrm-similar-notice${vm.reportId()}" class="alert alert-info mb-2">
                    <div>
                        <strong>Related Reports:</strong>
                        <ul class="mb-1">
                            <c:forEach var="rel" items="${vm.relatedReports()}">
                                <li>
                                    <c:choose>
                                        <c:when test="${rel.currentReport()}">
                                            <span>${carlos:forHtml(not empty rel.reportDateDisplay() ? rel.reportDateDisplay() : unknownDateLabel)}
                                                <c:if test="${not empty rel.description()}"> — ${carlos:forHtml(rel.description())}</c:if> (<fmt:message key="hrm.version.thisReport"/>)</span>
                                        </c:when>
                                        <c:otherwise>
                                            <%-- Sign-off closes only an inbox window. The report page keeps the patient when the related report is filed to them, else uses its own. --%>
                                            <c:url var="relatedUrl" value="/hospitalReportManager/Display">
                                                <c:param name="id" value="${rel.id()}"/>
                                                <c:if test="${vm.inWindow()}">
                                                    <c:param name="inWindow" value="true"/>
                                                </c:if>
                                                <c:if test="${not empty vm.linkedDemographicNo()}">
                                                    <c:param name="demographicNo" value="${vm.linkedDemographicNo()}"/>
                                                </c:if>
                                            </c:url>
                                            <a href="${carlos:forHtmlAttribute(relatedUrl)}">
                                                ${carlos:forHtml(not empty rel.reportDateDisplay() ? rel.reportDateDisplay() : unknownDateLabel)}
                                                <c:if test="${not empty rel.description()}"> — ${carlos:forHtml(rel.description())}</c:if>
                                            </a>
                                        </c:otherwise>
                                    </c:choose>
                                </li>
                            </c:forEach>
                        </ul>
                        <button type="button" class="btn btn-sm btn-outline-secondary"
                                onclick="carlosHrmDetachReport('${vm.reportId()}'); return false;">
                            Mark as Independent Report
                        </button>
                    </div>
                </div>
            </c:if>
            <div id="similarstatus${vm.reportId()}" class="small text-muted mb-1"></div>

            <div class="row g-3">
                <div class="col-lg-8">
                    <div id="hrmReportContent" class="border rounded p-3 bg-white mb-3">
                        <c:if test="${!vm.printable()}">
                            <p class="small text-muted mb-2"><fmt:message key="hrm.print.attachmentNotPrintable"/></p>
                        </c:if>
                        <%-- The report number names the row: two stored copies share one checksum, and an older row can have none. --%>
                        <c:url var="attachmentUrl" value="/hospitalReportManager/HRMDownloadFile">
                            <c:param name="hrmDocumentId" value="${vm.reportId()}"/>
                            <c:if test="${not empty vm.downloadHash()}">
                                <c:param name="hash" value="${vm.downloadHash()}"/>
                            </c:if>
                        </c:url>
                        <c:choose>
                            <c:when test="${vm.binaryPreviewKind().name() eq 'PDF'}">
                                <div class="mb-2">
                                    <a href="${carlos:forHtmlAttribute(attachmentUrl)}">
                                        Download Attachment (${carlos:forHtml(vm.fileExtension())})
                                    </a>
                                </div>
                                <iframe src="${carlos:forHtmlAttribute(attachmentUrl)}&amp;disposition=inline"
                                        title="HRM PDF Report"
                                        style="width: 100%; height: 700px; border: 1px solid #ccc;"></iframe>
                            </c:when>
                            <c:when test="${vm.binaryPreviewKind().name() eq 'IMAGE'}">
                                <div class="mb-2">
                                    <a href="${carlos:forHtmlAttribute(attachmentUrl)}">
                                        Download Attachment (${carlos:forHtml(vm.fileExtension())})
                                    </a>
                                </div>
                                <img src="${carlos:forHtmlAttribute(attachmentUrl)}&amp;disposition=inline"
                                     alt="HRM Binary Report" class="img-fluid"/>
                            </c:when>
                            <c:when test="${vm.binaryPreviewKind().name() eq 'DOWNLOAD_ONLY'}">
                                <div class="mb-2">
                                    <a href="${carlos:forHtmlAttribute(attachmentUrl)}">
                                        Download Attachment (${carlos:forHtml(vm.fileExtension())})
                                    </a>
                                </div>
                            </c:when>
                            <c:otherwise>
                                <div class="hrm-text-body" style="white-space: pre-wrap;">${carlos:forHtml(vm.reportTextContent())}</div>
                            </c:otherwise>
                        </c:choose>
                    </div>

                    <c:if test="${not empty vm.versionHistory() || vm.versionHistoryIncomplete()}">
                        <div id="duplicatesMessage" class="border rounded p-2 mb-3 bg-light">
                            <h6><fmt:message key="hrm.version.history"/></h6>
                            <c:if test="${vm.versionHistoryIncomplete()}">
                                <div role="alert" class="alert alert-warning py-1 mb-2">
                                    <fmt:message key="hrm.version.unavailable"/>
                                </div>
                            </c:if>
                            <c:if test="${not empty vm.versionHistory()}">
                                <table class="table table-sm table-bordered mb-0">
                                    <thead>
                                    <tr>
                                        <th>ID</th>
                                        <th>Report Date</th>
                                        <th><fmt:message key="hrm.displayHRMDocList.timeReceived"/></th>
                                        <th>Version</th>
                                    </tr>
                                    </thead>
                                    <tbody>
                                    <c:forEach var="ver" items="${vm.versionHistory()}">
                                        <c:url var="verUrl" value="/hospitalReportManager/Display">
                                            <c:param name="id" value="${ver.id()}"/>
                                            <c:param name="segmentId" value="${ver.id()}"/>
                                            <c:if test="${not empty vm.inboxProviderNo()}">
                                                <c:param name="providerNo" value="${vm.inboxProviderNo()}"/>
                                            </c:if>
                                            <c:if test="${not empty vm.inboxStatus()}">
                                                <c:param name="status" value="${vm.inboxStatus()}"/>
                                            </c:if>
                                            <c:if test="${not empty vm.linkedDemographicNo()}">
                                                <c:param name="demographicNo" value="${vm.linkedDemographicNo()}"/>
                                            </c:if>
                                        </c:url>
                                        <tr>
                                            <td><a href="${carlos:forHtmlAttribute(verUrl)}" onclick="return carlosHrmOpenVersionPopup(this.href);">${carlos:forHtml(ver.id())}</a></td>
                                            <td>${carlos:forHtml(not empty ver.reportDate() ? ver.reportDate() : unknownDateLabel)}</td>
                                            <td>${carlos:forHtml(not empty ver.received() ? ver.received() : unknownDateLabel)}</td>
                                            <td>${carlos:forHtml(ver.label())}</td>
                                        </tr>
                                    </c:forEach>
                                    </tbody>
                                </table>
                                <%-- Grouped by the report number alone: the notice above is shown only for a stored link. --%>
                                <c:if test="${empty vm.relatedReports()}">
                                    <div id="carlos-hrm-similar-notice${vm.reportId()}" class="mt-2">
                                        <button type="button" class="btn btn-sm btn-outline-secondary"
                                                onclick="carlosHrmDetachReport('${vm.reportId()}'); return false;">
                                            Mark as Independent Report
                                        </button>
                                    </div>
                                </c:if>
                            </c:if>
                        </div>
                    </c:if>

                    <div id="descriptionBox" class="border rounded p-2 mb-3 bg-light">
                        <label for="descriptionField_${vm.reportId()}_hrm" class="form-label fw-bold mb-1">
                            <fmt:message key="hrm.displayHRMDocList.description"/>
                        </label>
                        <div class="d-flex gap-2">
                            <input type="text"
                                   id="descriptionField_${vm.reportId()}_hrm"
                                   class="form-control form-control-sm"
                                   value="${carlos:forHtmlAttribute(vm.description())}"
                                   data-max-code-points="${vm.descriptionMaxCodePoints()}"
                                   data-too-long-message="${carlos:forHtmlAttribute(not empty vm.descriptionTooLongMessage() ? vm.descriptionTooLongMessage() : descTooLongFallback)}"/>
                            <input type="button" class="btn btn-sm btn-secondary" value="Set Description"
                                   onclick="setDescription('${vm.reportId()}'); return false;"/>
                        </div>
                        <div id="descriptionstatus${vm.reportId()}" class="small mt-1"></div>
                    </div>

                    <div id="commentBox" class="border rounded p-2 mb-3 bg-light">
                        <div class="fw-bold mb-1">
                            Displaying ${vm.comments().size()} ${vm.comments().size() == 1 ? 'comment' : 'comments'}
                        </div>
                        <c:forEach var="cmt" items="${vm.comments()}">
                            <div id="comment_${cmt.id()}" class="documentComment border-bottom py-1 mb-1">
                                <div>${carlos:forHtml(cmt.commentText())}</div>
                                <div class="small text-muted">
                                    ${carlos:forHtml(cmt.providerName())}
                                    <c:if test="${not empty cmt.commentTimeDisplay()}"> (${carlos:forHtml(cmt.commentTimeDisplay())})</c:if>
                                    <a href="#" onclick="deleteComment('${cmt.id()}', '${vm.reportId()}'); return false;">(Delete this comment)</a>
                                </div>
                            </div>
                        </c:forEach>
                        <div class="mt-2">
                            <textarea id="commentField_${vm.reportId()}_hrm" class="form-control form-control-sm mb-1" rows="3"></textarea>
                            <input type="button" class="btn btn-sm btn-secondary" value="Add Comment"
                                   onclick="addComment('${vm.reportId()}'); return false;"/>
                            <div id="commentstatus${vm.reportId()}" class="small mt-1"></div>
                        </div>
                    </div>
                </div>

                <div class="col-lg-4">
                    <div id="carlos-hrm-info-panel" class="border rounded p-2 mb-3 bg-light">
                        <h6 class="border-bottom pb-1">Clinical Information</h6>
                        <dl class="row small mb-2">
                            <dt class="col-5">Report Date</dt>
                            <dd class="col-7">${carlos:forHtml(not empty vm.reportDateDisplay() ? vm.reportDateDisplay() : unknownDateLabel)}</dd>
                            <dt class="col-5">Demographic Info</dt>
                            <dd class="col-7">
                                <div>${carlos:forHtml(vm.patientLegalName())}</div>
                                <c:if test="${not empty vm.patientAddress()}"><div>${carlos:forHtml(vm.patientAddress())}</div></c:if>
                                <c:if test="${not empty vm.patientPhone()}"><div>${carlos:forHtml(vm.patientPhone())}</div></c:if>
                            </dd>
                            <dt class="col-5">Report Class</dt>
                            <dd class="col-7">${carlos:forHtml(vm.reportClass())}</dd>
                            <dt class="col-5">Subclass</dt>
                            <dd class="col-7">
                                <c:if test="${not empty vm.reportSubClass()}">
                                    <div>${carlos:forHtml(vm.reportSubClass())}</div>
                                </c:if>
                                <c:forEach var="sub" items="${vm.subClasses()}">
                                    <div>
                                        ${carlos:forHtml(sub.subClass())}
                                        <c:if test="${not empty sub.mnemonic()}"> (${carlos:forHtml(sub.mnemonic())})</c:if>
                                        <c:if test="${!sub.active()}">
                                            <a href="#" onclick="carlosHrmActivateSubClass('${vm.reportId()}', '${sub.id()}'); return false;">(make active)</a>
                                        </c:if>
                                    </div>
                                </c:forEach>
                                <c:forEach var="obs" items="${vm.accompanyingObservations()}">
                                    <div class="text-muted">
                                        ${carlos:forHtml(obs.subClass())}
                                        <c:if test="${not empty obs.description()}"> — ${carlos:forHtml(obs.description())}</c:if>
                                    </div>
                                </c:forEach>
                                <div id="carlos-hrm-subclass-status${vm.reportId()}" class="small"></div>
                            </dd>
                            <dt class="col-5">Source Authors</dt>
                            <dd class="col-7">${carlos:forHtml(vm.sendingAuthor())}</dd>
                        </dl>

                        <div class="mb-2">
                            <div class="fw-bold small">Linked Demographic</div>
                            <div id="demostatus${vm.reportId()}" class="small mb-1">
                                <c:choose>
                                    <c:when test="${vm.patientLinked()}">
                                        ${carlos:forHtml(vm.linkedDemographicName())}
                                        <a href="#" onclick="carlosHrmUnlinkPatient('${vm.reportId()}'); return false;">(remove)</a>
                                    </c:when>
                                    <c:otherwise>
                                        Not currently linked
                                    </c:otherwise>
                                </c:choose>
                            </div>
                            <input type="hidden" id="demofind${vm.reportId()}hrm" value="${carlos:forHtmlAttribute(vm.linkedDemographicNo())}"/>
                            <input type="hidden" id="save${vm.reportId()}hrm" value="${vm.patientLinked() ? 'true' : 'false'}"/>
                            <div class="form-check form-check-inline small">
                                <input type="checkbox" class="form-check-input" id="activeOnly${vm.reportId()}hrm"
                                       checked="checked" onclick="carlosHrmInitPatientSearch('${vm.reportId()}')"/>
                                <label class="form-check-label" for="activeOnly${vm.reportId()}hrm">Active Only</label>
                            </div>
                            <input type="text" id="autocompletedemo${vm.reportId()}hrm"
                                   class="form-control form-control-sm mt-1"
                                   placeholder="Search patient..."
                                   <c:if test="${vm.patientLinked()}">style="display:none;"</c:if>/>
                        </div>

                        <div class="mb-2">
                            <div class="fw-bold small">Assigned Providers</div>
                            <div id="provstatus${vm.reportId()}" class="small"></div>
                            <div id="assignedProviders${vm.reportId()}" class="small mb-1">
                                <c:choose>
                                    <c:when test="${empty vm.assignedProviders()}">
                                        No providers currently assigned
                                    </c:when>
                                    <c:otherwise>
                                        <c:forEach var="prov" items="${vm.assignedProviders()}">
                                            <div>
                                                ${carlos:forHtml(prov.providerName())}
                                                <c:if test="${prov.signedOff()}">
                                                    <abbr title="${carlos:forHtmlAttribute(prov.signedOffTimestamp())}">(Signed-Off ${carlos:forHtml(prov.signedOffTimestamp())})</abbr>
                                                </c:if>
                                                <a href="#" onclick="removeProvFromHrm('${prov.mappingId()}', '${vm.reportId()}'); return false;">(remove)</a>
                                            </div>
                                        </c:forEach>
                                    </c:otherwise>
                                </c:choose>
                            </div>
                            <div id="providerList${vm.reportId()}hrm"></div>
                            <input type="hidden" id="provfind${vm.reportId()}hrm" value=""/>
                            <input type="text" id="autocompleteprov${vm.reportId()}hrm"
                                   class="form-control form-control-sm"
                                   placeholder="Assign provider..."/>
                            <div id="autocomplete_choicesprov${vm.reportId()}hrm"></div>
                        </div>

                        <div class="mb-2">
                            <div class="fw-bold small"><fmt:message key="hrm.displayHRMDocList.category"/></div>
                            <div id="carlos-hrm-category-picker_${vm.reportId()}" style="display:none;">
                                <select id="selectedCategory_${vm.reportId()}" class="form-select form-select-sm"
                                        onchange="updateCategory('${vm.reportId()}')">
                                    <option value="">-- Select Category --</option>
                                    <c:forEach var="cat" items="${vm.categories()}">
                                        <option value="${cat.id()}"<c:if test="${vm.assignedCategoryId() != null && vm.assignedCategoryId() == cat.id()}"> selected="selected"</c:if>>
                                            ${carlos:forHtml(cat.categoryName())}
                                        </option>
                                    </c:forEach>
                                </select>
                            </div>
                            <div id="showCategory_${vm.reportId()}" class="small">
                                <span id="hrmCategory_${vm.reportId()}">${carlos:forHtml(not empty vm.assignedCategoryName() ? vm.assignedCategoryName() : 'Uncategorized')}</span>
                                <a href="#" onclick="carlosHrmOpenCategoryPicker('${vm.reportId()}'); return false;">(edit)</a>
                            </div>
                            <div id="categorystatus${vm.reportId()}" class="small"></div>
                        </div>

                        <div class="mb-1">
                            <input type="button" id="signoff${vm.reportId()}" class="btn btn-sm btn-primary"
                                   value="${vm.currentProviderSignedOff() ? 'Revoke Sign-Off' : 'Sign-Off'}"
                                   onclick="doSignOff('${vm.reportId()}', ${vm.currentProviderSignedOff() ? 'false' : 'true'}); return false;"/>
                            <div id="signoffstatus${vm.reportId()}" class="small mt-1"></div>
                        </div>
                    </div>

                    <div id="carlos-hrm-metadata-panel" class="border rounded p-2 bg-light small">
                        <h6 class="border-bottom pb-1">Technical Metadata</h6>
                        <dl class="row mb-0">
                            <dt class="col-5">Source Facility</dt>
                            <dd class="col-7">${carlos:forHtml(vm.sourceFacility())}</dd>
                            <dt class="col-5">Facility Report #</dt>
                            <dd class="col-7">${carlos:forHtml(vm.sourceFacilityReportNo())}</dd>
                            <dt class="col-5">Message ID</dt>
                            <dd class="col-7">${carlos:forHtml(vm.messageUniqueId())}</dd>
                            <dt class="col-5"><fmt:message key="hrm.displayHRMDocList.timeReceived"/></dt>
                            <dd class="col-7">${carlos:forHtml(vm.timeReceivedDisplay())}</dd>
                            <dt class="col-5"><fmt:message key="hrm.displayHRMDocList.reportStatus"/></dt>
                            <dd class="col-7">
                                <fmt:message key="${vm.statusLabelKey()}" var="reportStatusLabel">
                                    <fmt:param value="${vm.reportStatus()}"/>
                                </fmt:message>
                                ${carlos:forHtml(reportStatusLabel)}
                            </dd>
                            <c:if test="${not empty vm.unmatchedProviders()}">
                                <dt class="col-5">Unmatched Providers</dt>
                                <dd class="col-7">${carlos:forHtml(vm.unmatchedProviders())}</dd>
                            </c:if>
                        </dl>
                    </div>
                </div>
            </div>

            <script>
                (function () {
                    var reportId = "${vm.reportId()}";
                    var initCard = function () {
                        if (typeof fetchCsrfToken === "function" && ${!vm.inboxInline() ? "true" : "false"}) {
                            fetchCsrfToken("${carlos:forJavaScriptBlock(ctxPath)}").catch(function () {
                                // Handled inside csrfTokenFetch.js.
                            });
                        }
                        if (typeof carlosHrmInitPatientSearch === "function") {
                            carlosHrmInitPatientSearch(reportId);
                        }
                        if (typeof initProviderAutocomplete === "function") {
                            initProviderAutocomplete(
                                "#autocompleteprov" + reportId + "hrm",
                                typeof contextpath === "string" ? contextpath : "${carlos:forJavaScriptBlock(ctxPath)}",
                                function (providerNo, firstName, lastName, item) {
                                    if (typeof carlosHrmAssignProvider === "function") {
                                        carlosHrmAssignProvider(reportId, providerNo);
                                    }
                                }
                            );
                        }
                    };
                    if (document.readyState === "loading") {
                        document.addEventListener("DOMContentLoaded", initCard);
                    } else {
                        initCard();
                    }
                })();
            </script>
        </div>
    </c:otherwise>
</c:choose>

<c:if test="${vm != null && !vm.inboxInline()}">
</body>
</html>
</c:if>

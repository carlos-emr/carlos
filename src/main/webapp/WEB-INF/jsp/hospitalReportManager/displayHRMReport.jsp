<%--

    Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

    This software is published under the GPL GNU General Public License.
    This program is free software; you can redistribute it and/or
    modify it under the terms of the GNU General Public License
    as published by the Free Software Foundation; either version 2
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

    SPDX-License-Identifier: GPL-2.0-or-later

--%>
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" errorPage="/WEB-INF/jsp/error/errorpage.jsp" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="jakarta.tags.functions" prefix="fn" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<%@ taglib uri="https://owasp.org/www-project-csrfguard/Owasp.CsrfGuard.tld" prefix="csrf" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="vm" value="${requestScope.hrmReportViewModel}"/>
<c:set var="ctxPath" value="${pageContext.request.contextPath}"/>
<fmt:message key="oscarMDS.segmentDisplay.labResults" var="echartReasonLabel"/>
<c:choose>
    <c:when test="${vm.accessRefused}">
        <div class="hrm-report-refused alert alert-danger" role="alert">
            <fmt:message key="demographic.demographiceditdemographic.accessDenied"/>
        </div>
    </c:when>
    <c:otherwise>
        <c:if test="${not vm.inboxInline}">
<!DOCTYPE html>
<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">
<head>
    <meta charset="UTF-8"/>
    <title><fmt:message key="hrm.displayHRMDocList.reportTitle"/></title>
    <link rel="stylesheet" type="text/css" href="${ctxPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <link rel="stylesheet" type="text/css" href="${ctxPath}/library/jquery/jquery-ui-1.14.2.min.css"/>
    <script src="${ctxPath}/library/jquery/jquery-3.7.1.min.js"></script>
    <script src="${ctxPath}/library/jquery/jquery-compat.js"></script>
    <script src="${ctxPath}/library/jquery/jquery-ui-1.14.2.min.js"></script>
    <script src="${ctxPath}/share/javascript/csrfTokenFetch.js"></script>
    <script src="${ctxPath}/share/javascript/Oscar.js"></script>
    <script src="${ctxPath}/js/demographicProviderAutocomplete.js"></script>
    <script src="${ctxPath}/js/carlosAutocomplete.js"></script>
    <script src="${ctxPath}/hospitalReportManager/hrmActions.js"></script>
    <style>
        .hrm-report-text {
            white-space: pre-wrap;
            font-family: monospace;
            background-color: #ffffff;
            border: 1px solid #d0d7de;
            padding: 12px;
        }
        .hrm-description-input {
            width: 100%;
            max-width: 36rem;
        }
    </style>
</head>
<body class="p-3">
        </c:if>

<script>
    var contextpath = "${carlos:forJavaScriptBlock(ctxPath)}";
    if (typeof window.carlosHrmPopupPatient !== "function") {
        window.carlosHrmPopupPatient = function (height, width, baseUrl, windowName, reportId, fallbackDemoNo) {
            var liveField = document.getElementById("demofind" + reportId + "hrm");
            var demoNo = "";
            if (liveField) {
                var trimmed = String(liveField.value || "").trim();
                if (trimmed === "" || trimmed === "-1" || trimmed === "null") {
                    return false;
                }
                demoNo = trimmed;
            } else {
                var fallback = String(fallbackDemoNo || "").trim();
                if (fallback === "" || fallback === "-1" || fallback === "null") {
                    return false;
                }
                demoNo = fallback;
            }
            var targetUrl = baseUrl + encodeURIComponent(demoNo);
            if (typeof popup2 === "function") {
                popup2(height, width, 0, 0, targetUrl, windowName);
            } else {
                window.open(targetUrl, windowName, "height=" + height + ",width=" + width + ",resizable=yes,scrollbars=yes");
            }
            return false;
        };
    }
    if (typeof window.carlosHrmOpenVersion !== "function") {
        window.carlosHrmOpenVersion = function (url, versionId) {
            var popupWidth = Math.min(1100, Math.max(820, window.screen.availWidth - 80));
            var popupHeight = Math.min(820, Math.max(620, window.screen.availHeight - 100));
            var win = window.open(url, "hrmVersion_" + String(versionId),
                "width=" + popupWidth + ",height=" + popupHeight + ",resizable=yes,scrollbars=yes");
            if (win) {
                win.focus();
            }
            return false;
        };
    }
</script>

<c:choose>
    <c:when test="${vm.reportUnparseable}">
        <div id="hrmdoc_${carlos:forHtmlAttribute(vm.reportId)}"
             data-inbox-inline="${vm.inboxInline ? 'true' : 'false'}"
             data-inbox-window="${vm.inWindow ? 'true' : 'false'}"
             class="alert alert-warning" role="alert">
            <h3>HRM report could not be loaded</h3>
        </div>
    </c:when>
    <c:otherwise>
        <div id="hrmdoc_${carlos:forHtmlAttribute(vm.reportId)}"
             data-inbox-inline="${vm.inboxInline ? 'true' : 'false'}"
             data-inbox-window="${vm.inWindow ? 'true' : 'false'}"
             class="container-fluid border rounded p-2 mb-3 bg-light">

            <div id="buttonBox" class="d-flex flex-wrap gap-2 mb-2">
                <input type="button"
                       id="msgBtn_${carlos:forHtmlAttribute(vm.reportId)}"
                       class="btn btn-sm btn-outline-secondary"
                       value="Msg"
                       <c:if test="${not vm.patientLinked}">disabled="disabled"</c:if>
                       onclick="return window.carlosHrmPopupPatient(700, 960, '${carlos:forJavaScriptAttribute(ctxPath)}/messenger/SendDemoMessage?demographic_no=', 'msg', '${carlos:forJavaScriptAttribute(vm.reportId)}', '${carlos:forJavaScriptAttribute(vm.linkedDemographicNo)}');"/>
                <input type="button"
                       id="mainTickler_${carlos:forHtmlAttribute(vm.reportId)}"
                       class="btn btn-sm btn-outline-secondary"
                       value="Tickler"
                       <c:if test="${not vm.patientLinked}">disabled="disabled"</c:if>
                       onclick="return window.carlosHrmPopupPatient(550, 750, '${carlos:forJavaScriptAttribute(ctxPath)}/tickler/ForwardDemographicTickler?docType=HRM&amp;docId=${carlos:forUriComponent(vm.reportId)}&amp;demographic_no=', 'tickler', '${carlos:forJavaScriptAttribute(vm.reportId)}', '${carlos:forJavaScriptAttribute(vm.linkedDemographicNo)}');"/>
                <input type="button"
                       id="mainEchart_${carlos:forHtmlAttribute(vm.reportId)}"
                       class="btn btn-sm btn-outline-secondary"
                       value="E-Chart"
                       <c:if test="${not vm.patientLinked}">disabled="disabled"</c:if>
                       onclick="return window.carlosHrmPopupPatient(710, 1024, '${carlos:forJavaScriptAttribute(ctxPath)}/encounter/IncomingEncounter?updateParent=false&amp;reason=${carlos:forUriComponent(echartReasonLabel)}&amp;curDate=${carlos:forUriComponent(vm.todayIsoDate)}&amp;appointmentNo=&amp;appointmentDate=&amp;startTime=&amp;status=&amp;demographicNo=', 'encounter', '${carlos:forJavaScriptAttribute(vm.reportId)}', '${carlos:forJavaScriptAttribute(vm.linkedDemographicNo)}');"/>
                <input type="button"
                       id="mainMaster_${carlos:forHtmlAttribute(vm.reportId)}"
                       class="btn btn-sm btn-outline-secondary"
                       value="Master"
                       <c:if test="${not vm.patientLinked}">disabled="disabled"</c:if>
                       onclick="return window.carlosHrmPopupPatient(710, 1024, '${carlos:forJavaScriptAttribute(ctxPath)}/demographic/DemographicEdit?demographic_no=', 'master', '${carlos:forJavaScriptAttribute(vm.reportId)}', '${carlos:forJavaScriptAttribute(vm.linkedDemographicNo)}');"/>
                <input type="button"
                       id="mainApptHistory_${carlos:forHtmlAttribute(vm.reportId)}"
                       class="btn btn-sm btn-outline-secondary"
                       value="Appt Hist"
                       <c:if test="${not vm.patientLinked}">disabled="disabled"</c:if>
                       onclick="return window.carlosHrmPopupPatient(710, 1024, '${carlos:forJavaScriptAttribute(ctxPath)}/demographic/DemographicApptHistory?orderby=appttime&amp;dboperation=appt_history&amp;limit1=0&amp;limit2=25&amp;demographic_no=', 'apptHistory', '${carlos:forJavaScriptAttribute(vm.reportId)}', '${carlos:forJavaScriptAttribute(vm.linkedDemographicNo)}');"/>
            </div>

            <div class="row g-3">
                <div class="col-lg-8">
                    <div id="hrmReportContent" class="card p-3 bg-white">
                        <div id="hrmHeader" class="border-bottom pb-2 mb-2">
                            <h2 class="h5 mb-1">${carlos:forHtml(vm.reportClass)}</h2>
                            <div class="small text-muted">
                                <span><strong>Patient:</strong> ${carlos:forHtml(vm.patientLegalName)}</span>
                                <c:if test="${not empty vm.patientDob}">
                                    <span class="ms-2"><strong>DOB:</strong> ${carlos:forHtml(vm.patientDob)}</span>
                                </c:if>
                                <c:if test="${not empty vm.patientGender}">
                                    <span class="ms-2"><strong>Sex:</strong> ${carlos:forHtml(vm.patientGender)}</span>
                                </c:if>
                                <c:if test="${not empty vm.patientHcn}">
                                    <span class="ms-2"><strong>HCN:</strong> ${carlos:forHtml(vm.patientHcn)} ${carlos:forHtml(vm.patientHcnVersion)}</span>
                                </c:if>
                            </div>
                        </div>

                        <div id="hrmNotice">
                            <c:if test="${vm.notLatestVersion}">
                                <div class="alert alert-warning py-1 px-2 mb-2" role="alert">
                                    This is not the most current version of this report.
                                </div>
                            </c:if>
                            <div id="similarNotice${carlos:forHtmlAttribute(vm.reportId)}">
                                <c:if test="${fn:length(vm.relatedReports) gt 1}">
                                    <div class="alert alert-info py-1 px-2 mb-2">
                                        <span>Related reports: </span>
                                        <c:forEach var="rel" items="${vm.relatedReports}" varStatus="relStatus">
                                            <c:if test="${not relStatus.first}">, </c:if>
                                            <c:choose>
                                                <c:when test="${rel.currentReport}">
                                                    <span>#${carlos:forHtml(rel.id)}</span>
                                                </c:when>
                                                <c:otherwise>
                                                    <a href="${ctxPath}/hospitalReportManager/Display?id=${carlos:forUriComponent(rel.id)}">#${carlos:forHtml(rel.id)}</a>
                                                </c:otherwise>
                                            </c:choose>
                                        </c:forEach>
                                        <a href="#" class="ms-2" onclick="makeIndependent('${carlos:forJavaScriptAttribute(vm.reportId)}'); return false;">(Make Independent)</a>
                                    </div>
                                </c:if>
                            </div>
                            <span id="similarstatus${carlos:forHtmlAttribute(vm.reportId)}" class="text-danger small"></span>
                        </div>

                        <c:choose>
                            <c:when test="${vm.binaryPreviewKind.name() eq 'PDF'}">
                                <div class="mb-2">
                                    <a href="${ctxPath}/hospitalReportManager/HRMDownloadFile?hash=${carlos:forUriComponent(vm.downloadHash)}">Download PDF Attachment</a>
                                </div>
                                <iframe src="${ctxPath}/hospitalReportManager/HRMDownloadFile?hash=${carlos:forUriComponent(vm.downloadHash)}&amp;disposition=inline"
                                        title="HRM PDF preview"
                                        style="width:100%;height:700px;border:0;"></iframe>
                            </c:when>
                            <c:when test="${vm.binaryPreviewKind.name() eq 'IMAGE'}">
                                <div class="mb-2">
                                    <a href="${ctxPath}/hospitalReportManager/HRMDownloadFile?hash=${carlos:forUriComponent(vm.downloadHash)}">Download Image Attachment</a>
                                </div>
                                <img src="${ctxPath}/hospitalReportManager/HRMDownloadFile?hash=${carlos:forUriComponent(vm.downloadHash)}&amp;disposition=inline"
                                     alt="HRM report image"
                                     class="img-fluid"/>
                            </c:when>
                            <c:when test="${vm.binaryPreviewKind.name() eq 'DOWNLOAD_ONLY'}">
                                <div class="alert alert-secondary">
                                    <a href="${ctxPath}/hospitalReportManager/HRMDownloadFile?hash=${carlos:forUriComponent(vm.downloadHash)}">Download Attachment (${carlos:forHtml(vm.fileExtension)})</a>
                                </div>
                            </c:when>
                            <c:otherwise>
                                <div class="hrm-report-text">${carlos:forHtml(vm.reportTextContent)}</div>
                            </c:otherwise>
                        </c:choose>
                    </div>
                </div>

                <div class="col-lg-4">
                    <div id="infoBox" class="card p-3 bg-white">
                        <dl class="row small mb-2">
                            <dt class="col-sm-5">Report Date</dt>
                            <dd class="col-sm-7">${carlos:forHtml(vm.reportDateDisplay)}</dd>

                            <dt class="col-sm-5">Demographic Info</dt>
                            <dd class="col-sm-7">
                                <div>${carlos:forHtml(vm.patientLegalName)}</div>
                                <c:if test="${not empty vm.patientAddress}"><div>${carlos:forHtml(vm.patientAddress)}</div></c:if>
                                <c:if test="${not empty vm.patientPhone}"><div>${carlos:forHtml(vm.patientPhone)}</div></c:if>
                            </dd>

                            <dt class="col-sm-5">Report Class</dt>
                            <dd class="col-sm-7">${carlos:forHtml(vm.reportClass)}</dd>

                            <dt class="col-sm-5">Subclass</dt>
                            <dd class="col-sm-7">
                                <c:if test="${not empty vm.reportSubClass}">
                                    <div>${carlos:forHtml(vm.reportSubClass)}</div>
                                </c:if>
                                <c:forEach var="sc" items="${vm.subClasses}">
                                    <div>
                                        <span>${carlos:forHtml(sc.subClass)}</span>
                                        <c:if test="${not empty sc.description}"> - ${carlos:forHtml(sc.description)}</c:if>
                                        <c:if test="${not empty sc.dateTimeDisplay}"> (${carlos:forHtml(sc.dateTimeDisplay)})</c:if>
                                        <c:if test="${not sc.active}">
                                            <a href="#" onclick="makeActiveSubClass('${carlos:forJavaScriptAttribute(vm.reportId)}', '${carlos:forJavaScriptAttribute(sc.id)}'); return false;">(make active)</a>
                                        </c:if>
                                    </div>
                                </c:forEach>
                                <c:forEach var="obs" items="${vm.accompanyingObservations}">
                                    <div class="text-muted">
                                        ${carlos:forHtml(obs.subClass)} ${carlos:forHtml(obs.description)}
                                        <c:if test="${not empty obs.observationTimeDisplay}"> (${carlos:forHtml(obs.observationTimeDisplay)})</c:if>
                                    </div>
                                </c:forEach>
                                <span id="subclassstatus${carlos:forHtmlAttribute(vm.reportId)}" class="small text-info"></span>
                            </dd>

                            <dt class="col-sm-5">Source Author</dt>
                            <dd class="col-sm-7">${carlos:forHtml(vm.sendingAuthor)}</dd>
                        </dl>

                        <hr class="my-2"/>
                        <div class="mb-2">
                            <strong class="d-block small">Linked Demographic</strong>
                            <div id="demostatus${carlos:forHtmlAttribute(vm.reportId)}" class="small mb-1">
                                <c:choose>
                                    <c:when test="${vm.patientLinked}">
                                        ${carlos:forHtml(vm.linkedDemographicName)}
                                        <a href="#" onclick="removeDemoFromHrm('${carlos:forJavaScriptAttribute(vm.reportId)}'); return false;">(remove)</a>
                                    </c:when>
                                    <c:otherwise>
                                        Not currently linked
                                    </c:otherwise>
                                </c:choose>
                            </div>
                            <input type="hidden" id="demofind${carlos:forHtmlAttribute(vm.reportId)}hrm"
                                   value="${carlos:forHtmlAttribute(vm.linkedDemographicNo)}"/>
                            <label class="small d-block">
                                <input type="checkbox"
                                       id="activeOnly${carlos:forHtmlAttribute(vm.reportId)}hrm"
                                       checked="checked"
                                       onclick="setupHrmDemoAutoCompletion('${carlos:forJavaScriptAttribute(vm.reportId)}');"/>
                                Active only
                            </label>
                            <input type="text"
                                   id="autocompletedemo${carlos:forHtmlAttribute(vm.reportId)}hrm"
                                   class="form-control form-control-sm mt-1"
                                   placeholder="Search patient..."
                                   <c:if test="${vm.patientLinked}">style="display:none;"</c:if>/>
                        </div>

                        <hr class="my-2"/>
                        <div class="mb-2">
                            <strong class="d-block small">Assigned Providers</strong>
                            <span id="provstatus${carlos:forHtmlAttribute(vm.reportId)}" class="small text-info d-block"></span>
                            <div id="assignedProviders${carlos:forHtmlAttribute(vm.reportId)}" class="small mb-1">
                                <c:choose>
                                    <c:when test="${empty vm.assignedProviders}">
                                        <div>No providers currently assigned</div>
                                    </c:when>
                                    <c:otherwise>
                                        <c:forEach var="prov" items="${vm.assignedProviders}">
                                            <div>
                                                ${carlos:forHtml(prov.providerName)}
                                                <c:if test="${prov.signedOff}">
                                                    <abbr title="${carlos:forHtmlAttribute(prov.signedOffTimestamp)}">(Signed-Off ${carlos:forHtml(prov.signedOffTimestamp)})</abbr>
                                                </c:if>
                                                <a href="#" onclick="removeProvFromHrm('${carlos:forJavaScriptAttribute(prov.mappingId)}', '${carlos:forJavaScriptAttribute(vm.reportId)}'); return false;">(remove)</a>
                                            </div>
                                        </c:forEach>
                                    </c:otherwise>
                                </c:choose>
                            </div>
                            <c:if test="${not empty vm.unmatchedProviders}">
                                <div class="small text-muted">Unmatched: ${carlos:forHtml(vm.unmatchedProviders)}</div>
                            </c:if>
                            <div id="providerList${carlos:forHtmlAttribute(vm.reportId)}hrm"></div>
                            <input type="hidden" id="provfind${carlos:forHtmlAttribute(vm.reportId)}hrm" value=""/>
                            <input type="text"
                                   id="autocompleteprov${carlos:forHtmlAttribute(vm.reportId)}hrm"
                                   class="form-control form-control-sm mt-1"
                                   placeholder="Assign provider..."/>
                            <div id="autocomplete_choicesprov${carlos:forHtmlAttribute(vm.reportId)}hrm"></div>
                        </div>

                        <hr class="my-2"/>
                        <div class="mb-2">
                            <strong class="d-block small">Categorization</strong>
                            <div id="chooseCategory_${carlos:forHtmlAttribute(vm.reportId)}" style="display:none;">
                                <select id="selectedCategory_${carlos:forHtmlAttribute(vm.reportId)}"
                                        class="form-select form-select-sm"
                                        onchange="updateCategory('${carlos:forJavaScriptAttribute(vm.reportId)}');">
                                    <option value="">-- Select Category --</option>
                                    <c:forEach var="cat" items="${vm.categories}">
                                        <option value="${carlos:forHtmlAttribute(cat.id)}"
                                                <c:if test="${vm.assignedCategoryId eq cat.id}">selected="selected"</c:if>>${carlos:forHtml(cat.categoryName)}</option>
                                    </c:forEach>
                                </select>
                            </div>
                            <div id="showCategory_${carlos:forHtmlAttribute(vm.reportId)}" class="small">
                                <span id="hrmCategory_${carlos:forHtmlAttribute(vm.reportId)}">${carlos:forHtml(vm.assignedCategoryName)}</span>
                                <a href="#" onclick="editCategory('${carlos:forJavaScriptAttribute(vm.reportId)}'); return false;">(edit)</a>
                            </div>
                            <span id="categorystatus${carlos:forHtmlAttribute(vm.reportId)}" class="small text-danger d-block"></span>
                        </div>

                        <hr class="my-2"/>
                        <div class="d-flex flex-wrap align-items-center gap-2">
                            <c:choose>
                                <c:when test="${not vm.inboxInline}">
                                    <form method="post" action="${ctxPath}/hospitalReportManager/PrintHRMReport" class="d-inline">
                                        <input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>
                                        <input type="hidden" name="hrmReportId" value="${carlos:forHtmlAttribute(vm.reportId)}"/>
                                        <input type="hidden" name="segmentId" value="${carlos:forHtmlAttribute(vm.reportId)}"/>
                                        <input type="submit" value="Print" class="btn btn-sm btn-secondary"/>
                                    </form>
                                </c:when>
                                <c:otherwise>
                                    <input type="button" value="Print" class="btn btn-sm btn-secondary"
                                           onclick="printHrm('${carlos:forJavaScriptAttribute(vm.reportId)}');"/>
                                </c:otherwise>
                            </c:choose>
                            <input type="hidden" id="save${carlos:forHtmlAttribute(vm.reportId)}hrm" value=""/>
                            <c:choose>
                                <c:when test="${vm.currentProviderSignedOff}">
                                    <input type="button"
                                           id="signoff${carlos:forHtmlAttribute(vm.reportId)}"
                                           class="btn btn-sm btn-primary"
                                           value="Revoke Sign-Off"
                                           onclick="revokeSignOffHrm('${carlos:forJavaScriptAttribute(vm.reportId)}');"/>
                                </c:when>
                                <c:otherwise>
                                    <input type="button"
                                           id="signoff${carlos:forHtmlAttribute(vm.reportId)}"
                                           class="btn btn-sm btn-primary"
                                           value="Sign-Off"
                                           onclick="signOffHrm('${carlos:forJavaScriptAttribute(vm.reportId)}');"/>
                                </c:otherwise>
                            </c:choose>
                            <span id="signoffstatus${carlos:forHtmlAttribute(vm.reportId)}" class="small text-danger"></span>
                        </div>
                    </div>
                </div>
            </div>

            <div id="duplicateAndSimilarBox" class="mt-3"></div>

            <div id="descriptionBox" class="card p-2 mt-2 bg-white">
                <div class="d-flex flex-wrap align-items-center gap-2">
                    <label for="descriptionField_${carlos:forHtmlAttribute(vm.reportId)}_hrm" class="small fw-bold mb-0">
                        <fmt:message key="hrm.displayHRMDocList.description"/>:
                    </label>
                    <input type="text"
                           id="descriptionField_${carlos:forHtmlAttribute(vm.reportId)}_hrm"
                           class="form-control form-control-sm hrm-description-input"
                           data-max-code-points="${carlos:forHtmlAttribute(vm.descriptionMaxCodePoints)}"
                           data-too-long-message="${carlos:forHtmlAttribute(vm.descriptionTooLongMessage)}"
                           value="${carlos:forHtmlAttribute(vm.description)}"/>
                    <input type="button" value="Set Description" class="btn btn-sm btn-outline-primary"
                           onclick="setDescription('${carlos:forJavaScriptAttribute(vm.reportId)}');"/>
                    <span id="descriptionstatus${carlos:forHtmlAttribute(vm.reportId)}" class="small text-info"></span>
                </div>
            </div>

            <div id="commentBox" class="card p-2 mt-2 bg-white">
                <div class="small fw-bold mb-1">
                    <c:set var="commentCount" value="${fn:length(vm.comments)}"/>
                    Displaying ${carlos:forHtml(commentCount)} <c:choose><c:when test="${commentCount eq 1}">comment</c:when><c:otherwise>comments</c:otherwise></c:choose>
                </div>
                <c:forEach var="cmt" items="${vm.comments}">
                    <div class="documentComment border-top pt-1 mt-1 small">
                        <div>
                            <strong>${carlos:forHtml(cmt.providerName)}</strong>
                            <c:if test="${not empty cmt.commentTimeDisplay}"> (${carlos:forHtml(cmt.commentTimeDisplay)})</c:if>
                            <a href="#" class="ms-2"
                               onclick="deleteComment('${carlos:forJavaScriptAttribute(cmt.id)}', '${carlos:forJavaScriptAttribute(vm.reportId)}'); return false;">(Delete this comment)</a>
                        </div>
                        <div>${carlos:forHtml(cmt.commentText)}</div>
                    </div>
                </c:forEach>
                <div class="d-flex flex-wrap align-items-center gap-2 mt-2">
                    <input type="text"
                           id="commentField_${carlos:forHtmlAttribute(vm.reportId)}_hrm"
                           class="form-control form-control-sm hrm-description-input"
                           placeholder="Add a comment..."/>
                    <input type="button" value="Add Comment" class="btn btn-sm btn-outline-primary"
                           onclick="addComment('${carlos:forJavaScriptAttribute(vm.reportId)}');"/>
                    <span id="commentstatus${carlos:forHtmlAttribute(vm.reportId)}" class="small text-info"></span>
                </div>
            </div>

            <div id="metadataBox" class="card p-2 mt-2 bg-white small text-muted">
                <span><strong>Source Facility:</strong> ${carlos:forHtml(vm.sourceFacility)}</span>
                <span class="ms-3"><strong>Facility Report #:</strong> ${carlos:forHtml(vm.sourceFacilityReportNo)}</span>
                <span class="ms-3"><strong>Received:</strong> ${carlos:forHtml(vm.timeReceivedDisplay)}</span>
                <c:if test="${not empty vm.messageUniqueId}">
                    <span class="ms-3"><strong>Message ID:</strong> ${carlos:forHtml(vm.messageUniqueId)}</span>
                </c:if>
            </div>

            <div id="duplicatesMessage" class="card p-2 mt-2 bg-white">
                <c:if test="${vm.versionHistoryIncomplete}">
                    <div class="alert alert-warning py-1 px-2 mb-2" role="alert">
                        <fmt:message key="hrm.version.unavailable"/>
                    </div>
                </c:if>
                <c:if test="${not empty vm.versionHistory}">
                    <div class="small fw-bold mb-1"><fmt:message key="hrm.version.history"/></div>
                    <table class="table table-sm table-bordered mb-0 small">
                        <thead>
                            <tr>
                                <th>Report ID</th>
                                <th>Report Date</th>
                                <th>Received</th>
                            </tr>
                        </thead>
                        <tbody>
                            <c:forEach var="ver" items="${vm.versionHistory}">
                                <c:set var="verUrl" value="${ctxPath}/hospitalReportManager/Display?id=${carlos:forUriComponent(ver.id)}&segmentId=${carlos:forUriComponent(ver.id)}"/>
                                <c:if test="${not empty vm.inboxProviderNo}">
                                    <c:set var="verUrl" value="${verUrl}&providerNo=${carlos:forUriComponent(vm.inboxProviderNo)}"/>
                                </c:if>
                                <c:if test="${not empty vm.inboxStatus}">
                                    <c:set var="verUrl" value="${verUrl}&status=${carlos:forUriComponent(vm.inboxStatus)}"/>
                                </c:if>
                                <c:if test="${vm.patientLinked}">
                                    <c:set var="verUrl" value="${verUrl}&demographicNo=${carlos:forUriComponent(vm.linkedDemographicNo)}"/>
                                </c:if>
                                <tr>
                                    <td>
                                        <a href="${carlos:forHtmlAttribute(verUrl)}"
                                           onclick="return window.carlosHrmOpenVersion(this.href, '${carlos:forJavaScriptAttribute(ver.id)}');">${carlos:forHtml(ver.id)}</a>
                                    </td>
                                    <td>${carlos:forHtml(ver.reportDate)}</td>
                                    <td>${carlos:forHtml(ver.received)}</td>
                                </tr>
                            </c:forEach>
                        </tbody>
                    </table>
                </c:if>
            </div>
        </div>

        <script>
            jQuery(function () {
                var reportId = "${carlos:forJavaScriptBlock(vm.reportId)}";
                if (typeof initProviderAutocomplete === "function") {
                    initProviderAutocomplete(
                        "#autocompleteprov" + reportId + "hrm",
                        contextpath,
                        function (providerNo, firstName, lastName, item) {
                            var provField = document.getElementById("provfind" + reportId + "hrm");
                            if (provField) {
                                provField.value = providerNo || "";
                            }
                            var provInput = document.getElementById("autocompleteprov" + reportId + "hrm");
                            if (provInput) {
                                provInput.value = "";
                            }
                            if (typeof addProvToHrm === "function") {
                                addProvToHrm(reportId, providerNo);
                            }
                        }
                    );
                }
                if (typeof setupHrmDemoAutoCompletion === "function") {
                    setupHrmDemoAutoCompletion(reportId);
                }
            });
        </script>
    </c:otherwise>
</c:choose>

        <c:if test="${not vm.inboxInline}">
</body>
</html>
        </c:if>
    </c:otherwise>
</c:choose>

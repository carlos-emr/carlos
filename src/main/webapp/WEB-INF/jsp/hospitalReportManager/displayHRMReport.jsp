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
<%@ page contentType="text/html; charset=UTF-8" pageEncoding="UTF-8" %>
<%@ taglib uri="jakarta.tags.core" prefix="c" %>
<%@ taglib uri="jakarta.tags.fmt" prefix="fmt" %>
<%@ taglib uri="carlos" prefix="carlos" %>
<fmt:setBundle basename="oscarResources"/>
<c:set var="vm" value="${hrmDisplayViewModel}"/>
<c:choose>
    <c:when test="${vm.accessDenied}">
        <div class="hrm-report-refused" role="alert"><fmt:message key="demographic.demographiceditdemographic.accessDenied"/></div>
    </c:when>
    <c:when test="${vm.reportNotFound}">
        <h1>HRM report not found! Please check the file location.</h1>
    </c:when>
    <c:otherwise>
        <c:if test="${not vm.inboxInline}">
<!DOCTYPE html>
<html>
<head>
    <meta charset="UTF-8"/>
    <title>HRM Report</title>
    <link rel="stylesheet" type="text/css" href="${pageContext.request.contextPath}/library/jquery/jquery-ui.theme-1.14.2.min.css"/>
    <link rel="stylesheet" type="text/css" href="${pageContext.request.contextPath}/library/jquery/jquery-ui.structure-1.14.2.min.css"/>
    <link rel="stylesheet" type="text/css" href="${pageContext.request.contextPath}/library/bootstrap/5.3.8/css/bootstrap.min.css"/>
    <script type="text/javascript" src="${pageContext.request.contextPath}/library/jquery/jquery-3.7.1.min.js"></script>
    <script type="text/javascript" src="${pageContext.request.contextPath}/library/jquery/jquery-ui-1.14.2.min.js"></script>
    <script type="text/javascript" src="${pageContext.request.contextPath}/hospitalReportManager/hrmActions.js"></script>
</head>
<body class="p-3">
        </c:if>

        <script type="text/javascript">
            var contextpath = "<carlos:encode value='${pageContext.request.contextPath}' context='javaScriptBlock'/>";
            window.contextpath = contextpath;

            function hrmLinkedDemographic(docId, renderedDemographicNo) {
                var hidden = document.getElementById("demofind" + docId + "hrm");
                if (hidden && hidden.value && hidden.value !== "-1" && hidden.value !== "null") {
                    return hidden.value;
                }
                return renderedDemographicNo || "";
            }

            function popupPage(vheight, vwidth, varpage, windowName) {
                var name = windowName || "hrmPopup";
                var props = "height=" + vheight + ",width=" + vwidth
                    + ",location=no,scrollbars=yes,menubars=no,toolbars=no,resizable=yes,screenX=0,screenY=0,top=0,left=0";
                var popup = window.open(varpage, name, props);
                if (popup != null) {
                    if (popup.opener == null) {
                        popup.opener = self;
                    }
                    popup.focus();
                }
            }

            function popupPatient(height, width, baseUrl, windowName, docId, renderedDemographicNo) {
                var demoNo = hrmLinkedDemographic(docId, renderedDemographicNo);
                if (!demoNo) {
                    return;
                }
                popupPage(height, width, baseUrl + encodeURIComponent(demoNo), windowName);
            }

            function popupPatientTickler(height, width, baseUrl, windowName, docId, renderedDemographicNo) {
                var demoNo = hrmLinkedDemographic(docId, renderedDemographicNo);
                if (!demoNo) {
                    return;
                }
                var url = baseUrl + "docType=HRM&docId=" + encodeURIComponent(docId)
                    + "&demographic_no=" + encodeURIComponent(demoNo);
                popupPage(height, width, url, windowName);
            }

            function openReport(id) {
                popupPage(700, 900, contextpath + "/hospitalReportManager/Display?id=" + encodeURIComponent(id), "hrmReport");
            }
        </script>

        <c:set var="rid" value="${vm.reportId}"/>
        <fmt:message key="dms.error.descriptionTooLong" var="descTooLongMsg"/>

        <div id="hrmdoc_<carlos:encode value='${rid}' context='htmlAttribute'/>"
             data-inbox-inline="${vm.inboxInline ? 'true' : 'false'}"
             data-inbox-window="${vm.inWindow ? 'true' : 'false'}"
             class="card mb-3">
            <div id="buttonBox" class="card-header d-flex flex-wrap gap-2 align-items-center">
                <input type="button" class="btn btn-outline-secondary btn-sm"
                       id="msgBtn_<carlos:encode value='${rid}' context='htmlAttribute'/>"
                       value="Msg"
                       onclick="popupPatient(700, 960, '${pageContext.request.contextPath}/messenger/SendDemoMessage?demographic_no=', 'msg', '${carlos:forJavaScriptAttribute(rid)}', '${carlos:forJavaScriptAttribute(vm.demographicNo)}');"
                       <c:if test="${not vm.linkedPatientPresent}">disabled="disabled"</c:if>/>
                <input type="button" class="btn btn-outline-secondary btn-sm"
                       id="mainTickler_<carlos:encode value='${rid}' context='htmlAttribute'/>"
                       value="Tickler"
                       onclick="popupPatientTickler(450, 600, '${pageContext.request.contextPath}/tickler/ForwardDemographicTickler?', 'tickler', '${carlos:forJavaScriptAttribute(rid)}', '${carlos:forJavaScriptAttribute(vm.demographicNo)}');"
                       <c:if test="${not vm.linkedPatientPresent}">disabled="disabled"</c:if>/>
                <input type="button" class="btn btn-outline-secondary btn-sm"
                       id="mainEchart_<carlos:encode value='${rid}' context='htmlAttribute'/>"
                       value="E-Chart"
                       onclick="popupPatient(710, 1024, '${pageContext.request.contextPath}/encounter/IncomingEncounter?reason=HRM&amp;curDate=${carlos:forUriComponent(vm.currentDate)}&amp;appointmentNo=&amp;appointmentDate=&amp;startTime=&amp;status=&amp;demographicNo=', 'encounter', '${carlos:forJavaScriptAttribute(rid)}', '${carlos:forJavaScriptAttribute(vm.demographicNo)}');"
                       <c:if test="${not vm.linkedPatientPresent}">disabled="disabled"</c:if>/>
                <input type="button" class="btn btn-outline-secondary btn-sm"
                       id="mainMaster_<carlos:encode value='${rid}' context='htmlAttribute'/>"
                       value="Master"
                       onclick="popupPatient(710, 1024, '${pageContext.request.contextPath}/demographic/DemographicEdit?demographic_no=', 'master', '${carlos:forJavaScriptAttribute(rid)}', '${carlos:forJavaScriptAttribute(vm.demographicNo)}');"
                       <c:if test="${not vm.linkedPatientPresent}">disabled="disabled"</c:if>/>
                <input type="button" class="btn btn-outline-secondary btn-sm"
                       id="mainApptHistory_<carlos:encode value='${rid}' context='htmlAttribute'/>"
                       value="Appt Hist"
                       onclick="popupPatient(710, 1024, '${pageContext.request.contextPath}/demographic/DemographicApptHistory?orderby=appttime&amp;dboperation=appt_history&amp;limit1=0&amp;limit2=25&amp;demographic_no=', 'ApptHist', '${carlos:forJavaScriptAttribute(rid)}', '${carlos:forJavaScriptAttribute(vm.demographicNo)}');"
                       <c:if test="${not vm.linkedPatientPresent}">disabled="disabled"</c:if>/>
            </div>

            <div class="card-body">
                <div class="row">
                    <div id="hrmReportContent" class="col-md-8">
                        <div id="hrmHeader" class="mb-2">
                            <strong><carlos:encode value="${vm.reportClass}" context="html"/></strong>
                            <c:if test="${not empty vm.reportSubClass}">
                                &mdash; <carlos:encode value="${vm.reportSubClass}" context="html"/>
                            </c:if>
                        </div>
                        <div id="hrmNotice" class="mb-2 text-muted small">
                            <c:if test="${not empty vm.sourceFacility}">
                                Source Facility: <carlos:encode value="${vm.sourceFacility}" context="html"/>
                            </c:if>
                            <c:if test="${not empty vm.reportStatus}">
                                | Status: <carlos:encode value="${vm.reportStatus}" context="html"/>
                            </c:if>
                        </div>

                        <c:if test="${vm.hasSimilarDocuments}">
                            <div class="alert alert-info py-1 px-2">
                                <span id="similarNotice<carlos:encode value='${rid}' context='htmlAttribute'/>">
                                    Similar reports linked (<carlos:encode value="${vm.relatedDocuments.size()}" context="html"/>):
                                    <c:forEach var="rel" items="${vm.relatedDocuments}">
                                        <a href="#" onclick="openReport('${carlos:forJavaScriptAttribute(rel.id)}'); return false;">#<carlos:encode value="${rel.id}" context="html"/></a>
                                    </c:forEach>
                                    <a href="#" onclick="makeIndependent('${carlos:forJavaScriptAttribute(rid)}'); return false;">(Make Independent)</a>
                                </span>
                                <span id="similarstatus<carlos:encode value='${rid}' context='htmlAttribute'/>" class="ms-2"></span>
                            </div>
                        </c:if>

                        <c:choose>
                            <c:when test="${vm.binary}">
                                <div class="mb-2">
                                    <a href="${pageContext.request.contextPath}/hospitalReportManager/HRMDownloadFile?hash=${carlos:forUriComponent(vm.reportHash)}"
                                       class="btn btn-sm btn-outline-primary">
                                        Download Attachment (<carlos:encode value="${vm.fileExtension}" context="html"/>)
                                    </a>
                                </div>
                                <c:choose>
                                    <c:when test="${vm.imageAttachment}">
                                        <img src="${pageContext.request.contextPath}/hospitalReportManager/HRMDownloadFile?hash=${carlos:forUriComponent(vm.reportHash)}&amp;disposition=inline"
                                             alt="HRM Report Attachment" class="img-fluid"/>
                                    </c:when>
                                    <c:when test="${vm.pdfAttachment}">
                                        <iframe src="${pageContext.request.contextPath}/hospitalReportManager/HRMDownloadFile?hash=${carlos:forUriComponent(vm.reportHash)}&amp;disposition=inline"
                                                width="100%" height="700" title="HRM PDF Report" style="border: 1px solid #ccc;"></iframe>
                                    </c:when>
                                </c:choose>
                            </c:when>
                            <c:otherwise>
                                <div class="border p-2 bg-light" style="white-space: pre-wrap; font-family: monospace;">
                                    <c:forEach var="line" items="${vm.reportTextLines}"><carlos:encode value="${line}" context="html"/><br /></c:forEach>
                                </div>
                            </c:otherwise>
                        </c:choose>
                    </div>

                    <div id="infoBox" class="col-md-4 border-start">
                        <div class="mb-2">
                            <strong>Report Date:</strong> <carlos:encode value="${vm.reportDate}" context="html"/><br/>
                            <strong>Received:</strong> <carlos:encode value="${vm.timeReceived}" context="html"/>
                        </div>
                        <div class="mb-2">
                            <strong>Demographic Info:</strong><br/>
                            Name: <carlos:encode value="${vm.patientLegalName}" context="html"/><br/>
                            DOB: <carlos:encode value="${vm.patientDob}" context="html"/> |
                            Gender: <carlos:encode value="${vm.patientGender}" context="html"/><br/>
                            HCN: <carlos:encode value="${vm.patientHcn}" context="html"/><br/>
                            <c:if test="${not empty vm.patientAddress}">
                                Address: <carlos:encode value="${vm.patientAddress}" context="html"/><br/>
                            </c:if>
                            <c:if test="${not empty vm.patientPhone}">
                                Phone: <carlos:encode value="${vm.patientPhone}" context="html"/>
                            </c:if>
                        </div>
                        <div class="mb-2">
                            <strong>Report Class:</strong> <carlos:encode value="${vm.reportClass}" context="html"/><br/>
                            <strong>Subclass:</strong> <carlos:encode value="${vm.reportSubClass}" context="html"/>
                            <span id="subclassstatus<carlos:encode value='${rid}' context='htmlAttribute'/>"></span>
                            <c:if test="${not empty vm.subClasses}">
                                <ul class="list-unstyled mb-1">
                                    <c:forEach var="sc" items="${vm.subClasses}">
                                        <li>
                                            <c:choose>
                                                <c:when test="${sc.active}">
                                                    <strong><carlos:encode value="${sc.subClass}" context="html"/></strong>
                                                </c:when>
                                                <c:otherwise>
                                                    <a href="#" onclick="makeActiveSubClass('${carlos:forJavaScriptAttribute(rid)}', '${carlos:forJavaScriptAttribute(sc.id)}'); return false;"><carlos:encode value="${sc.subClass}" context="html"/></a>
                                                </c:otherwise>
                                            </c:choose>
                                            <c:if test="${not empty sc.mnemonic}"> (<carlos:encode value="${sc.mnemonic}" context="html"/>)</c:if>
                                            <c:if test="${not empty sc.description}"> &mdash; <carlos:encode value="${sc.description}" context="html"/></c:if>
                                            <c:if test="${not empty sc.dateTime}"> [<carlos:encode value="${sc.dateTime}" context="html"/>]</c:if>
                                        </li>
                                    </c:forEach>
                                </ul>
                            </c:if>
                            <c:if test="${not empty vm.accompanyingSubClasses}">
                                <div class="small">
                                    <strong>Accompanying Subclasses:</strong>
                                    <ul class="list-unstyled mb-0">
                                        <c:forEach var="asc" items="${vm.accompanyingSubClasses}">
                                            <li>
                                                <carlos:encode value="${asc.subClass}" context="html"/>
                                                <c:if test="${not empty asc.mnemonic}"> (<carlos:encode value="${asc.mnemonic}" context="html"/>)</c:if>
                                                <c:if test="${not empty asc.description}"> &mdash; <carlos:encode value="${asc.description}" context="html"/></c:if>
                                                <c:if test="${not empty asc.observationDateTime}"> [<carlos:encode value="${asc.observationDateTime}" context="html"/>]</c:if>
                                            </li>
                                        </c:forEach>
                                    </ul>
                                </div>
                            </c:if>
                        </div>
                        <div class="mb-2">
                            <strong>Source Author(s):</strong> <carlos:encode value="${vm.sendingAuthor}" context="html"/>
                        </div>

                        <div class="mb-2">
                            <strong>Linked Demographic:</strong>
                            <div id="demostatus<carlos:encode value='${rid}' context='htmlAttribute'/>">
                                <c:choose>
                                    <c:when test="${vm.linkedPatientPresent}">
                                        <carlos:encode value="${vm.linkedPatientName}" context="html"/>
                                        <a href="#" onclick="removeDemoFromHrm('${carlos:forJavaScriptAttribute(rid)}'); return false;">(remove)</a>
                                    </c:when>
                                    <c:otherwise>
                                        <i>Not currently linked</i>
                                    </c:otherwise>
                                </c:choose>
                            </div>
                            <input type="hidden" id="demofind<carlos:encode value='${rid}' context='htmlAttribute'/>hrm"
                                   value="<carlos:encode value='${vm.demographicNo}' context='htmlAttribute'/>"/>
                            <label class="small">
                                <input type="checkbox" id="activeOnly<carlos:encode value='${rid}' context='htmlAttribute'/>hrm" checked="checked"/>
                                Active only
                            </label>
                            <input type="text"
                                   id="autocompletedemo<carlos:encode value='${rid}' context='htmlAttribute'/>hrm"
                                   class="form-control form-control-sm"
                                   placeholder="Search patient..."
                                   <c:if test="${vm.linkedPatientPresent}">style="display:none;"</c:if>/>
                        </div>

                        <div class="mb-2">
                            <strong>Assigned Providers:</strong>
                            <span id="provstatus<carlos:encode value='${rid}' context='htmlAttribute'/>"></span>
                            <div id="assignedProviders<carlos:encode value='${rid}' context='htmlAttribute'/>">
                                <c:choose>
                                    <c:when test="${empty vm.assignedProviders}">
                                        <i>No providers currently assigned</i>
                                    </c:when>
                                    <c:otherwise>
                                        <c:forEach var="prov" items="${vm.assignedProviders}">
                                            <carlos:encode value="${prov.providerName}" context="html"/>
                                            <c:if test="${prov.signedOff}">
                                                <abbr title="<carlos:encode value='${prov.signedOffTimestamp}' context='htmlAttribute'/>">
                                                    (Signed-Off <carlos:encode value="${prov.signedOffTimestamp}" context="html"/>)
                                                </abbr>
                                            </c:if>
                                            <a href="#" onclick="removeProvFromHrm('${carlos:forJavaScriptAttribute(prov.mappingId)}', '${carlos:forJavaScriptAttribute(rid)}'); return false;">(remove)</a><br/>
                                        </c:forEach>
                                    </c:otherwise>
                                </c:choose>
                            </div>
                            <c:if test="${not empty vm.unmatchedProviders}">
                                <div class="small text-muted">
                                    Unmatched Providers: <carlos:encode value="${vm.unmatchedProviders}" context="html"/>
                                </div>
                            </c:if>
                            <div id="providerList<carlos:encode value='${rid}' context='htmlAttribute'/>hrm">
                                <input type="hidden" id="provfind<carlos:encode value='${rid}' context='htmlAttribute'/>hrm" value=""/>
                                <input type="text" id="autocompleteprov<carlos:encode value='${rid}' context='htmlAttribute'/>hrm"
                                       class="form-control form-control-sm" placeholder="Assign provider..."/>
                                <div id="autocomplete_choicesprov<carlos:encode value='${rid}' context='htmlAttribute'/>hrm" class="autocomplete"></div>
                            </div>
                        </div>

                        <div class="mb-2">
                            <strong>Category:</strong>
                            <div id="chooseCategory_<carlos:encode value='${rid}' context='htmlAttribute'/>" style="display:none;">
                                <select id="selectedCategory_<carlos:encode value='${rid}' context='htmlAttribute'/>" class="form-select form-select-sm d-inline w-auto">
                                    <c:forEach var="cat" items="${vm.categories}">
                                        <option value="<carlos:encode value='${cat.id}' context='htmlAttribute'/>"
                                                <c:if test="${vm.currentCategoryId != null and vm.currentCategoryId eq cat.id}">selected="selected"</c:if>>
                                            <carlos:encode value="${cat.name}" context="html"/>
                                        </option>
                                    </c:forEach>
                                </select>
                                <input type="button" class="btn btn-sm btn-primary" value="Save"
                                       onclick="updateCategory('${carlos:forJavaScriptAttribute(rid)}');"/>
                            </div>
                            <div id="showCategory_<carlos:encode value='${rid}' context='htmlAttribute'/>">
                                <span id="hrmCategory_<carlos:encode value='${rid}' context='htmlAttribute'/>"><carlos:encode value="${vm.currentCategoryName}" context="html"/></span>
                                <a href="#" onclick="editCategory('${carlos:forJavaScriptAttribute(rid)}'); return false;">(edit)</a>
                            </div>
                            <div id="categorystatus<carlos:encode value='${rid}' context='htmlAttribute'/>" class="small text-danger"></div>
                        </div>

                        <div class="mb-2 d-flex flex-wrap gap-2 align-items-center">
                            <form action="${pageContext.request.contextPath}/hospitalReportManager/PrintHRMReport" method="get" style="display:inline;">
                                <input type="hidden" name="segmentId" value="<carlos:encode value='${rid}' context='htmlAttribute'/>"/>
                                <input type="hidden" name="hrmReportId" value="<carlos:encode value='${rid}' context='htmlAttribute'/>"/>
                                <c:choose>
                                    <c:when test="${vm.inboxInline}">
                                        <input type="button" class="btn btn-sm btn-outline-secondary" value="Print"
                                               onclick="printHrm('${carlos:forJavaScriptAttribute(rid)}');"/>
                                    </c:when>
                                    <c:otherwise>
                                        <input type="submit" class="btn btn-sm btn-outline-secondary" value="Print"/>
                                    </c:otherwise>
                                </c:choose>
                            </form>
                            <input type="hidden" id="save<carlos:encode value='${rid}' context='htmlAttribute'/>hrm" value=""/>
                            <c:choose>
                                <c:when test="${vm.currentUserSignedOff}">
                                    <input type="button" class="btn btn-sm btn-warning"
                                           id="signoff<carlos:encode value='${rid}' context='htmlAttribute'/>"
                                           value="Revoke Sign-Off"
                                           onclick="revokeSignOffHrm('${carlos:forJavaScriptAttribute(rid)}');"/>
                                </c:when>
                                <c:otherwise>
                                    <input type="button" class="btn btn-sm btn-success"
                                           id="signoff<carlos:encode value='${rid}' context='htmlAttribute'/>"
                                           value="Sign-Off"
                                           onclick="signOffHrm('${carlos:forJavaScriptAttribute(rid)}');"/>
                                </c:otherwise>
                            </c:choose>
                            <span id="signoffstatus<carlos:encode value='${rid}' context='htmlAttribute'/>" class="small"></span>
                        </div>
                    </div>
                </div>

                <div id="duplicateAndSimilarBox" class="mt-3">
                    <c:if test="${vm.numDuplicatesReceived > 0}">
                        <div class="small text-muted">
                            Duplicates received: <carlos:encode value="${vm.numDuplicatesReceived}" context="html"/>
                        </div>
                    </c:if>
                </div>

                <div id="descriptionBox" class="mt-3">
                    <label for="descriptionField_<carlos:encode value='${rid}' context='htmlAttribute'/>_hrm" class="form-label fw-bold">Description</label>
                    <div class="d-flex gap-2 align-items-center">
                        <input type="text"
                               id="descriptionField_<carlos:encode value='${rid}' context='htmlAttribute'/>_hrm"
                               size="100"
                               class="form-control form-control-sm"
                               data-max-code-points="<carlos:encode value='${vm.descriptionMaxCodePoints}' context='htmlAttribute'/>"
                               data-too-long-message="<carlos:encode value='${descTooLongMsg}' context='htmlAttribute'/>"
                               value="<carlos:encode value='${vm.description}' context='htmlAttribute'/>"/>
                        <input type="button" class="btn btn-sm btn-outline-primary" value="Set Description"
                               onclick="setDescription('${carlos:forJavaScriptAttribute(rid)}');"/>
                    </div>
                    <span id="descriptionstatus<carlos:encode value='${rid}' context='htmlAttribute'/>" class="small"></span>
                </div>

                <div id="commentBox" class="mt-3">
                    <label for="commentField_<carlos:encode value='${rid}' context='htmlAttribute'/>_hrm" class="form-label fw-bold">Comments</label>
                    <div class="d-flex gap-2 align-items-start">
                        <textarea id="commentField_<carlos:encode value='${rid}' context='htmlAttribute'/>_hrm"
                                  class="form-control form-control-sm" rows="2"></textarea>
                        <input type="button" class="btn btn-sm btn-outline-primary" value="Add Comment"
                               onclick="addComment('${carlos:forJavaScriptAttribute(rid)}');"/>
                    </div>
                    <span id="commentstatus<carlos:encode value='${rid}' context='htmlAttribute'/>" class="small"></span>
                    <div class="mt-2">
                        <c:forEach var="cmt" items="${vm.comments}">
                            <div class="documentComment border rounded p-2 mb-1 small">
                                <strong><carlos:encode value="${cmt.providerName}" context="html"/></strong>
                                (<carlos:encode value="${cmt.commentTime}" context="html"/>):
                                <carlos:encode value="${cmt.comment}" context="html"/>
                                <a href="#" class="ms-2"
                                   onclick="deleteComment('${carlos:forJavaScriptAttribute(cmt.id)}', '${carlos:forJavaScriptAttribute(rid)}'); return false;">(delete)</a>
                            </div>
                        </c:forEach>
                    </div>
                </div>

                <div id="metadataBox" class="mt-3 small text-muted">
                    <strong>Metadata:</strong>
                    Facility Report #: <carlos:encode value="${vm.sourceFacilityReportNo}" context="html"/> |
                    Deliver To: <carlos:encode value="${vm.deliverToUserName}" context="html"/> (<carlos:encode value="${vm.deliverToUserId}" context="html"/>)
                    <c:if test="${not empty vm.messageUniqueId}">
                        | Message ID: <carlos:encode value="${vm.messageUniqueId}" context="html"/>
                    </c:if>
                </div>

                <div id="duplicatesMessage" class="mt-3">
                    <c:if test="${not empty vm.versionHistory}">
                        <h6><fmt:message key="hrm.version.history"/></h6>
                        <table class="table table-sm table-bordered">
                            <tbody>
                                <c:forEach var="ver" items="${vm.versionHistory}">
                                    <tr>
                                        <td>
                                            <c:choose>
                                                <c:when test="${vm.linkedPatientPresent}">
                                                    <a href="${pageContext.request.contextPath}/hospitalReportManager/Display?id=${carlos:forUriComponent(ver.id)}&amp;demographicNo=${carlos:forUriComponent(vm.demographicNo)}"
                                                       onclick="popupPage(700, 900, this.href, 'hrmVersion'); return false;"><carlos:encode value="${ver.label}" context="html"/></a>
                                                </c:when>
                                                <c:otherwise>
                                                    <a href="${pageContext.request.contextPath}/hospitalReportManager/Display?id=${carlos:forUriComponent(ver.id)}"
                                                       onclick="popupPage(700, 900, this.href, 'hrmVersion'); return false;"><carlos:encode value="${ver.label}" context="html"/></a>
                                                </c:otherwise>
                                            </c:choose>
                                        </td>
                                    </tr>
                                </c:forEach>
                            </tbody>
                        </table>
                    </c:if>
                    <c:if test="${vm.versionHistoryIncomplete}">
                        <div class="alert alert-warning py-1 px-2" role="alert">
                            <fmt:message key="hrm.version.unavailable"/>
                        </div>
                    </c:if>
                </div>
            </div>
        </div>

        <script type="text/javascript">
            jQuery(function () {
                var docId = "<carlos:encode value='${rid}' context='javaScriptBlock'/>";
                if (typeof setupHrmDemoAutoCompletion === "function") {
                    setupHrmDemoAutoCompletion(docId);
                }
                var provInput = jQuery("#autocompleteprov" + docId + "hrm");
                if (provInput.length && provInput.autocomplete) {
                    provInput.autocomplete({
                        source: contextpath + "/provider/SearchProvider?method=labSearch",
                        minLength: 2,
                        select: function (event, ui) {
                            provInput.val(ui.item.label);
                            jQuery("#provfind" + docId + "hrm").val(ui.item.value);
                            addProvToHrm(docId, ui.item.value);
                            return false;
                        }
                    });
                }
            });
        </script>

        <c:if test="${not vm.inboxInline}">
</body>
</html>
        </c:if>
    </c:otherwise>
</c:choose>
